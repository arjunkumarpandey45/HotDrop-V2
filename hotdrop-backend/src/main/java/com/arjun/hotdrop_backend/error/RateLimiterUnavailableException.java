package com.arjun.hotdrop_backend.error;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Thrown when the rate limiting infrastructure (Redis / Bucket4j) is unavailable or encounters an error,
 * preventing a reliable rate limit decision from being made.
 */
@ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
public class RateLimiterUnavailableException extends RuntimeException {

    public RateLimiterUnavailableException(String message) {
        super(message);
    }

    public RateLimiterUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
