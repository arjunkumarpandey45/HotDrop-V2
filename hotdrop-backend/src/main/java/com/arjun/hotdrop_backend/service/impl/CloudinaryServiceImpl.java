package com.arjun.hotdrop_backend.service.impl;

import com.arjun.hotdrop_backend.error.ExternalServiceException;
import com.arjun.hotdrop_backend.service.CloudinaryService;
import com.cloudinary.Cloudinary;
import com.cloudinary.Transformation;
import com.cloudinary.utils.ObjectUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Slf4j
public class CloudinaryServiceImpl implements CloudinaryService {

    public static final int MAX_ATTEMPTS = 3;
    public static final long INITIAL_BACKOFF_MS = 300L;
    public static final double BACKOFF_MULTIPLIER = 2.0;
    public static final long JITTER_RANGE_MS = 60L;
    public static final long MAX_BACKOFF_MS = 3000L;

    private static final Pattern STATUS_CODE_PATTERN =
            Pattern.compile("Server returned unexpected status code - (\\d{3})");
    private static final Pattern RETRY_AFTER_PATTERN =
            Pattern.compile("(?i)retry-after[:=]\\s*(\\d+)");

    private final Cloudinary cloudinary;

    @FunctionalInterface
    public interface Sleeper {
        void sleep(long millis) throws InterruptedException;
    }

    private Sleeper sleeper = Thread::sleep;

    // Setter for unit tests to avoid real thread sleeps
    public void setSleeper(Sleeper sleeper) {
        this.sleeper = sleeper != null ? sleeper : Thread::sleep;
    }

    @Override
    public Map<String, String> uploadImageForPost(MultipartFile file) {
        return uploadWithRetry(file, "hotdrop_posts", "post image");
    }

    @Override
    public Map<String, String> uploadImageForProfileImage(MultipartFile file) {
        return uploadWithRetry(file, "hotdrop_profile_picture", "profile picture");
    }

    @Override
    public boolean deleteImage(String publicId) {
        if (publicId == null || publicId.isBlank()) {
            log.warn("Cannot delete image: publicId is null or empty.");
            return false;
        }

        log.info("Deleting image with public ID: {}", publicId);
        try {
            Map<?, ?> result = cloudinary.uploader().destroy(publicId, ObjectUtils.emptyMap());
            String status = result != null ? (String) result.get("result") : null;

            if ("ok".equalsIgnoreCase(status) || "not found".equalsIgnoreCase(status)) {
                log.info("Successfully deleted (or confirmed absent) image with public ID: {}, status: {}", publicId, status);
                return true;
            } else {
                log.warn("Cloudinary delete returned unexpected status: {} for public ID: {}", status, publicId);
                return false;
            }
        } catch (Exception e) {
            log.error("Failed to delete image with public ID: {} due to error: {}", publicId, sanitizeMessage(e.getMessage()));
            return false;
        }
    }

    private Map<String, String> uploadWithRetry(MultipartFile file, String folder, String contextDescription) {
        if (file == null || file.isEmpty()) {
            log.warn("Cannot upload {}: file is empty or null.", contextDescription);
            throw new IllegalArgumentException("Cannot upload empty file.");
        }

        byte[] fileBytes;
        try {
            fileBytes = file.getBytes();
        } catch (IOException e) {
            log.error("Failed to read bytes for {}: {}", contextDescription, sanitizeMessage(e.getMessage()));
            throw new RuntimeException("Failed to read image file data.", e);
        }

        if (fileBytes == null || fileBytes.length == 0) {
            log.warn("Cannot upload {}: file bytes array is empty.", contextDescription);
            throw new IllegalArgumentException("Cannot upload empty file.");
        }

        Map<?, ?> options = ObjectUtils.asMap(
                "folder", folder,
                "resource_type", "image",
                "transformation", new Transformation<>()
                        .width(1080).height(1080).crop("limit")
                        .quality("auto:good")
                        .fetchFormat("auto")
        );

        Exception lastException = null;

        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                log.info("Uploading {} ({} bytes, attempt {}/{})...", contextDescription, fileBytes.length, attempt, MAX_ATTEMPTS);
                Map<?, ?> uploadResult = cloudinary.uploader().upload(fileBytes, options);

                if (uploadResult == null) {
                    throw new ExternalServiceException("Cloudinary returned an empty response.");
                }

                String url = (String) uploadResult.get("secure_url");
                String publicId = (String) uploadResult.get("public_id");

                if (url == null || url.isBlank() || publicId == null || publicId.isBlank()) {
                    throw new IllegalStateException("Cloudinary response missing required secure_url or public_id.");
                }

                log.info("Successfully uploaded {} with ID: {}", contextDescription, publicId);
                return Map.of("url", url, "publicId", publicId);

            } catch (Exception ex) {
                lastException = ex;
                boolean transientError = isTransientFailure(ex);
                String failureCategory = classifyFailure(ex);

                if (!transientError) {
                    log.error("Non-transient failure during {} upload on attempt {}/{}: {}",
                            contextDescription, attempt, MAX_ATTEMPTS, failureCategory);
                    if (ex instanceof IllegalArgumentException) {
                        throw (IllegalArgumentException) ex;
                    }
                    if (ex instanceof IllegalStateException) {
                        throw (IllegalStateException) ex;
                    }
                    throw new RuntimeException("Image upload failed due to an external service error: " + failureCategory, ex);
                }

                if (attempt >= MAX_ATTEMPTS) {
                    log.error("Exhausted all {} attempts for {} upload due to transient errors. Last failure: {}",
                            MAX_ATTEMPTS, contextDescription, failureCategory);
                    throw new ExternalServiceException(
                            "Image upload failed after " + MAX_ATTEMPTS + " attempts due to external service unavailability.",
                            lastException
                    );
                }

                long delay = calculateBackoffDelay(attempt, ex);
                log.warn("Upload attempt {}/{} failed for {} due to transient error [{}]. Retrying in {} ms...",
                        attempt, MAX_ATTEMPTS, contextDescription, failureCategory, delay);

                try {
                    sleeper.sleep(delay);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new ExternalServiceException("Image upload interrupted during retry backoff", ie);
                }
            }
        }

        throw new ExternalServiceException(
                "Image upload failed after " + MAX_ATTEMPTS + " attempts due to external service unavailability.",
                lastException
        );
    }

    public boolean isTransientFailure(Throwable ex) {
        if (ex == null) {
            return false;
        }

        Throwable current = ex;
        while (current != null) {
            if (current instanceof SocketTimeoutException
                    || current instanceof ConnectException
                    || current.getClass().getName().contains("ConnectTimeoutException")
                    || current.getClass().getName().contains("NoHttpResponseException")) {
                return true;
            }

            String msg = current.getMessage();
            if (msg != null) {
                Matcher matcher = STATUS_CODE_PATTERN.matcher(msg);
                if (matcher.find()) {
                    try {
                        int code = Integer.parseInt(matcher.group(1));
                        if (code == 502 || code == 503 || code == 504 || code == 429) {
                            return true;
                        }
                    } catch (NumberFormatException ignored) {
                    }
                }

                String lower = msg.toLowerCase();
                if (lower.contains("502 bad gateway")
                        || lower.contains("503 service unavailable")
                        || lower.contains("504 gateway timeout")
                        || lower.contains("connection reset")
                        || lower.contains("broken pipe")
                        || lower.contains("connection refused")
                        || lower.contains("timed out")
                        || lower.contains("timeout")) {
                    return true;
                }
            }

            current = current.getCause();
        }

        return false;
    }

    public String classifyFailure(Throwable ex) {
        if (ex == null) return "Unknown Error";

        Throwable current = ex;
        while (current != null) {
            String msg = current.getMessage();
            if (msg != null) {
                Matcher matcher = STATUS_CODE_PATTERN.matcher(msg);
                if (matcher.find()) {
                    try {
                        int code = Integer.parseInt(matcher.group(1));
                        return switch (code) {
                            case 400 -> "Cloudinary HTTP 400 (Bad Request)";
                            case 401 -> "Cloudinary HTTP 401 (Unauthorized)";
                            case 403 -> "Cloudinary HTTP 403 (Forbidden)";
                            case 404 -> "Cloudinary HTTP 404 (Not Found)";
                            case 420, 429 -> "Cloudinary HTTP 429 (Rate Limited)";
                            case 500 -> "Cloudinary HTTP 500 (Internal Server Error)";
                            case 502 -> "Cloudinary HTTP 502 (Bad Gateway)";
                            case 503 -> "Cloudinary HTTP 503 (Service Unavailable)";
                            case 504 -> "Cloudinary HTTP 504 (Gateway Timeout)";
                            default -> "Cloudinary HTTP " + code;
                        };
                    } catch (NumberFormatException ignored) {
                    }
                }

                String lower = msg.toLowerCase();
                if (lower.contains("502 bad gateway")) return "Cloudinary HTTP 502 (Bad Gateway)";
                if (lower.contains("503 service unavailable")) return "Cloudinary HTTP 503 (Service Unavailable)";
                if (lower.contains("504 gateway timeout")) return "Cloudinary HTTP 504 (Gateway Timeout)";
                if (lower.contains("connection reset")) return "Network Connection Reset";
                if (lower.contains("broken pipe")) return "Network Broken Pipe";
                if (lower.contains("connection refused")) return "Network Connection Refused";
                if (lower.contains("timed out") || lower.contains("timeout")) return "Network Timeout";
            }

            if (current instanceof SocketTimeoutException) return "Network Socket Timeout";
            if (current instanceof ConnectException) return "Network Connection Refused";
            if (current.getClass().getName().contains("ConnectTimeoutException")) return "Network Connection Timeout";
            if (current.getClass().getName().contains("NoHttpResponseException")) return "No HTTP Response";

            current = current.getCause();
        }

        return ex.getClass().getSimpleName() + ": " + sanitizeMessage(ex.getMessage());
    }

    public long calculateBackoffDelay(int attempt, Throwable ex) {
        long exponential = (long) (INITIAL_BACKOFF_MS * Math.pow(BACKOFF_MULTIPLIER, attempt - 1));
        long jitter = ThreadLocalRandom.current().nextLong(0, JITTER_RANGE_MS + 1);
        long delay = exponential + jitter;

        Long retryAfterMs = extractRetryAfterMs(ex);
        if (retryAfterMs != null && retryAfterMs > 0) {
            delay = Math.max(delay, retryAfterMs);
        }

        return Math.min(delay, MAX_BACKOFF_MS);
    }

    private Long extractRetryAfterMs(Throwable ex) {
        if (ex == null) return null;
        Throwable current = ex;
        while (current != null) {
            String msg = current.getMessage();
            if (msg != null) {
                Matcher matcher = RETRY_AFTER_PATTERN.matcher(msg);
                if (matcher.find()) {
                    try {
                        long seconds = Long.parseLong(matcher.group(1));
                        return seconds * 1000L;
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
            current = current.getCause();
        }
        return null;
    }

    private String sanitizeMessage(String msg) {
        if (msg == null) return "";
        String clean = msg.replaceAll("<[^>]*>", " ").replaceAll("\\s+", " ").trim();
        if (clean.length() > 200) {
            clean = clean.substring(0, 200) + "...";
        }
        return clean;
    }
}
