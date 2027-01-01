package com.arjun.hotdrop_backend.service.impl;

import com.arjun.hotdrop_backend.config.TimeConfig;
import com.arjun.hotdrop_backend.dto.*;
import com.arjun.hotdrop_backend.entity.*;
import com.arjun.hotdrop_backend.enums.NotificationType;
import com.arjun.hotdrop_backend.mapper.PostMapper;
import com.arjun.hotdrop_backend.mapper.CommentMapper;

import com.arjun.hotdrop_backend.repository.*;
import com.arjun.hotdrop_backend.service.*;
import com.arjun.hotdrop_backend.utils.MaskUtils;
import com.arjun.hotdrop_backend.utils.SlugifyUtil;
import com.arjun.hotdrop_backend.utils.UserAgentProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;

import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.net.URI;
import java.time.Duration;
import java.util.*;

import com.arjun.hotdrop_backend.security.ssrf.LinkCheckResult;
import com.arjun.hotdrop_backend.security.ssrf.SafeOutboundHttpService;
import com.arjun.hotdrop_backend.security.ssrf.UrlSecurityValidator;
import com.arjun.hotdrop_backend.security.ssrf.UrlValidationResult;
import com.arjun.hotdrop_backend.utils.RedisEvictionHelper;
import org.springframework.security.access.AccessDeniedException;
import com.arjun.hotdrop_backend.error.AccountBannedException;
import com.arjun.hotdrop_backend.error.ResourceNotFoundException;
import org.springframework.transaction.support.TransactionSynchronization;

@Service
@RequiredArgsConstructor
@Slf4j
public class PostServiceImpl implements PostService {
    private final LikeRepo likeRepo;
    private final SavedPostRepo savedPostRepo;
    private final UserRepo userRepo;
    private final PostRepo postRepo;
    private final CloudinaryService cloudinaryService;
    private final NotificationService notificationService;
    private final TechStackDetectorService techStackDetectorService;
    private final UserAgentProvider userAgentProvider;
    private final CommentRepo commentRepo;
    private final PostAsyncService postAsyncService;
    private final PostMapper postMapper;
    private final CommentMapper commentMapper;
    private final UserImageHistoryRepo userImageHistoryRepo;
    private final RedisEvictionHelper redisEvictionHelper;
    private final SafeOutboundHttpService safeOutboundHttpService;
    private final UrlSecurityValidator urlSecurityValidator;
    private final RedisTemplate<String, String> redisTemplate;

    private static final String VERIFIED_LINK_PREFIX = "verified_link:";
    private static final Duration VERIFIED_LINK_TTL = Duration.ofMinutes(10);
    private static final int MAX_TITLE_LENGTH = 255;
    private static final int MAX_DESCRIPTION_LENGTH = 5000;
    private static final int MAX_URL_LENGTH = 512;
    private static final int MAX_TAG_LENGTH = 50;
    private static final int MAX_TAGS_COUNT = 20;
    private static final int MAX_IMAGES_PER_POST = 4;
    private static final long MAX_SINGLE_POST_IMAGE_SIZE_BYTES = 5L * 1024 * 1024;
    private static final long MAX_POST_TOTAL_IMAGE_SIZE_BYTES = 20L * 1024 * 1024;

    private String buildVerifiedLinkKey(String hotdropId, String normalizedUrl) {
        return VERIFIED_LINK_PREFIX + hotdropId.toLowerCase(Locale.ROOT) + ":" + normalizedUrl.toLowerCase(Locale.ROOT);
    }

    private String normalizeUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return "";
        }
        String url = rawUrl.trim();
        if (!url.toLowerCase(Locale.ROOT).startsWith("http://") && !url.toLowerCase(Locale.ROOT).startsWith("https://")) {
            url = "https://" + url;
        }
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        return url;
    }
    private PostResponseDto mapToPostResponseDto(Post post, String viewerId) {
        return mapToPostResponseDto(post, viewerId, null, null);
    }

    private PostResponseDto mapToPostResponseDto(Post post, String viewerId, Boolean knownIsLiked) {
        return mapToPostResponseDto(post, viewerId, knownIsLiked, null);
    }

    private PostResponseDto mapToPostResponseDto(Post post, String viewerId, Boolean knownIsLiked, Boolean knownIsSaved) {
        User currentUser = null;
        if ((knownIsLiked == null || knownIsSaved == null) && viewerId != null && !viewerId.equalsIgnoreCase("guest")) {
            currentUser = userRepo.findByHotdropId(viewerId).orElse(null);
        }

        boolean isLiked;
        if (knownIsLiked != null) {
            isLiked = knownIsLiked;
        } else {
            isLiked = currentUser != null && likeRepo.existsByUserAndPost(currentUser, post);
        }

        boolean isSaved;
        if (knownIsSaved != null) {
            isSaved = knownIsSaved;
        } else if (currentUser != null) {
            Set<UUID> savedIds = savedPostRepo.findSavedPostIdsByUserIdAndPostIds(currentUser.getId(), List.of(post.getId()));
            isSaved = savedIds != null && savedIds.contains(post.getId());
        } else {
            isSaved = false;
        }

        List<UUID> postIds = List.of(post.getId());
        Map<UUID, Long> activeLikeCounts = fetchActiveLikeCounts(postIds);
        Map<UUID, Long> activeCommentCounts = fetchActiveCommentCounts(postIds);

        PostResponseDto.UserSummaryDto creator = postMapper.toUserSummaryDto(post.getUser());
        PostResponseDto dto = postMapper.toResponseDto(post, isLiked, isSaved, creator);
        applyActiveCounts(dto, post.getId(), activeLikeCounts, activeCommentCounts);
        return dto;
    }

    private List<PostResponseDto> mapToPostResponseDtos(List<Post> posts, String viewerId) {
        return mapToPostResponseDtos(posts, viewerId, null);
    }

    private List<PostResponseDto> mapToPostResponseDtos(List<Post> posts, String viewerId, Boolean knownIsSaved) {
        if (posts == null || posts.isEmpty()) {
            return Collections.emptyList();
        }
        List<UUID> postIds = posts.stream().map(Post::getId).toList();
        Map<UUID, Long> activeLikeCounts = fetchActiveLikeCounts(postIds);
        Map<UUID, Long> activeCommentCounts = fetchActiveCommentCounts(postIds);

        Set<UUID> likedPostIds = Collections.emptySet();
        Set<UUID> savedPostIds = Collections.emptySet();
        if (viewerId != null && !viewerId.equalsIgnoreCase("guest")) {
            User currentUser = userRepo.findByHotdropId(viewerId).orElse(null);
            if (currentUser != null) {
                Set<UUID> fetchedLikes = likeRepo.findLikedPostIdsByUserIdAndPostIds(currentUser.getId(), postIds);
                if (fetchedLikes != null) {
                    likedPostIds = fetchedLikes;
                }
                if (knownIsSaved == null) {
                    Set<UUID> fetchedSaved = savedPostRepo.findSavedPostIdsByUserIdAndPostIds(currentUser.getId(), postIds);
                    if (fetchedSaved != null) {
                        savedPostIds = fetchedSaved;
                    }
                }
            }
        }

        final Set<UUID> resolvedLikedPostIds = likedPostIds;
        final Set<UUID> resolvedSavedPostIds = savedPostIds;
        return posts.stream().map(post -> {
            boolean isLiked = resolvedLikedPostIds.contains(post.getId());
            boolean isSaved = knownIsSaved != null ? knownIsSaved : resolvedSavedPostIds.contains(post.getId());
            PostResponseDto.UserSummaryDto creator = postMapper.toUserSummaryDto(post.getUser());
            PostResponseDto dto = postMapper.toResponseDto(post, isLiked, isSaved, creator);
            applyActiveCounts(dto, post.getId(), activeLikeCounts, activeCommentCounts);
            return dto;
        }).toList();
    }

    private Map<UUID, Long> fetchActiveLikeCounts(Collection<UUID> postIds) {
        if (postIds == null || postIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return toCountMap(likeRepo.countActiveLikesByPostIds(postIds));
    }

    private Map<UUID, Long> fetchActiveCommentCounts(Collection<UUID> postIds) {
        if (postIds == null || postIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return toCountMap(commentRepo.countActiveCommentsByPostIds(postIds));
    }

    private Map<UUID, Long> toCountMap(List<Object[]> rows) {
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<UUID, Long> map = new HashMap<>(rows.size());
        for (Object[] row : rows) {
            if (row != null && row.length >= 2 && row[0] instanceof UUID id && row[1] instanceof Number count) {
                map.put(id, count.longValue());
            }
        }
        return map;
    }

    private void applyActiveCounts(
            PostResponseDto dto,
            UUID postId,
            Map<UUID, Long> activeLikeCounts,
            Map<UUID, Long> activeCommentCounts) {
        if (dto == null || postId == null) {
            return;
        }
        dto.setLikeCount(toSafeInt(activeLikeCounts.getOrDefault(postId, 0L)));
        dto.setCommentCount(toSafeInt(activeCommentCounts.getOrDefault(postId, 0L)));
    }

    private int toSafeInt(long count) {
        if (count <= 0L) {
            return 0;
        }
        return count > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) count;
    }

    @Override
    public LinkVerificationResponseDto verifyProjectLink(String inputUrl, String hotdropId) {
        if (hotdropId == null || hotdropId.isBlank()) {
            log.warn("Link check rejected because authenticated user is missing");
            throw new IllegalArgumentException("Authenticated user is required to verify a link.");
        }

        log.info("Checking link: {}", inputUrl);
        if (inputUrl == null || inputUrl.isBlank()) {
            log.warn("Link check skipped because the URL is empty");
            return postMapper.toLinkVerificationResponseDto(false, inputUrl, "URL cannot be empty!", null);
        }

        String cleanUrl = normalizeUrl(inputUrl);

        UrlValidationResult validation = urlSecurityValidator.validate(cleanUrl);
        if (!validation.isValid()) {
            log.warn("Link check rejected for invalid or prohibited destination: {}", validation.errorMessage());
            return postMapper.toLinkVerificationResponseDto(
                    false,
                    cleanUrl,
                    "URL verification failed: Destination is not permitted.",
                    Collections.emptyList()
            );
        }

        LinkCheckResult checkResult = safeOutboundHttpService.checkLink(cleanUrl);
        if (checkResult.isLive()) {

            String targetForDetection = (checkResult.finalUri() != null)
                    ? checkResult.finalUri().toString()
                    : cleanUrl;
            String redisKey = buildVerifiedLinkKey(hotdropId, cleanUrl);
            redisTemplate.opsForValue().set(redisKey, "LIVE", VERIFIED_LINK_TTL);
            Set<String> detectedTags = techStackDetectorService.detectTechStack(targetForDetection);
            log.info("Link is active: {}", cleanUrl);
            String verificationMethod = checkResult.verifiedViaGet() ? "GET" : "HEAD";
            return postMapper.toLinkVerificationResponseDto(
                    true,
                    cleanUrl,
                    "Link is Live! 🔥 (Verified via " + verificationMethod + ")",
                    new ArrayList<>(detectedTags)
            );
        }

        if (checkResult.statusCode() > 0) {
            log.info("Link {} returned non-2xx status code: {}", cleanUrl, checkResult.statusCode());
            return postMapper.toLinkVerificationResponseDto(
                    false,
                    cleanUrl,
                    "Link returned bad status code: " + checkResult.statusCode(),
                    Collections.emptyList()
            );
        }

        log.info("Link is unreachable: {}", cleanUrl);
        return postMapper.toLinkVerificationResponseDto(
                false,
                cleanUrl,
                "Link is dead or completely unreachable.",
                Collections.emptyList()
        );
    }

    private String sanitizeInput(String input) {
        if (input == null) return null;

        if (input.startsWith("\"") && input.endsWith("\"")) {
            return input.substring(1, input.length() - 1).replace("\\\"", "\"");
        }
        return input.replace("\"", "");
    }

    @Override
    @Transactional
    
    public PostResponseDto createNewPost(CreatePostDto dto, MultipartFile[] files, String hotdropId) {
        log.info("Creating post '{}' for user: {}", dto.getTitle(), MaskUtils.maskIdentifier(hotdropId));

        if (files == null || files.length == 0 || files[0].isEmpty()) {
            log.warn("Cannot create post without images");
            throw new IllegalArgumentException("At least 1 image must be uploaded.");
        }
        User authenticatedUser = userRepo.findByHotdropId(String.valueOf(hotdropId))
                .orElseThrow(() -> {
                    log.warn("User not found with id: {}", MaskUtils.maskIdentifier(hotdropId));
                    return new ResourceNotFoundException("User not found ");
                });

        if (authenticatedUser.isBanned()) {
            log.warn("Post creation blocked: user {} is banned.", authenticatedUser.getHotdropId());
            throw new IllegalStateException("Your account has been banned.");
        }

        String cleanTitle = sanitizeInput(dto.getTitle());
        String cleanDescription = sanitizeInput(dto.getDescription());
        String cleanProjectUrl = normalizeUrl(sanitizeInput(dto.getProjectUrl()));
        if (cleanProjectUrl.isBlank()) {
            log.warn("Post creation blocked: project URL is empty for user {}", MaskUtils.maskIdentifier(hotdropId));
            throw new IllegalArgumentException("Project URL is mandatory.");
        }

        UrlValidationResult projectUrlValidation = urlSecurityValidator.validate(cleanProjectUrl);
        if (!projectUrlValidation.isValid()) {
            throw new IllegalArgumentException("Invalid or prohibited project URL: Destination is not permitted.");
        }

        String verifiedKey = buildVerifiedLinkKey(hotdropId, cleanProjectUrl);
        Boolean isVerified = redisTemplate.hasKey(verifiedKey);
        if (!Boolean.TRUE.equals(isVerified)) {
            log.warn("Post creation blocked: URL '{}' not verified for user {}", cleanProjectUrl, MaskUtils.maskIdentifier(hotdropId));
            throw new IllegalArgumentException("Please verify your project link before creating a post.");
        }

        List<MultipartFile> validatedFiles = extractAndValidateNewImageFiles(files);
        if (validatedFiles.isEmpty()) {
            log.warn("Cannot create post without valid images");
            throw new IllegalArgumentException("At least 1 image must be uploaded.");
        }
        if (validatedFiles.size() > MAX_IMAGES_PER_POST) {
            log.warn("Post creation blocked: {} images exceeds max {}", validatedFiles.size(), MAX_IMAGES_PER_POST);
            throw new IllegalArgumentException("A post cannot have more than " + MAX_IMAGES_PER_POST + " images.");
        }

        String uniqueShareUrl = SlugifyUtil.generateSlug(dto.getTitle()) + "-" + System.currentTimeMillis();
        Set<String> finalTagsSet = new LinkedHashSet<>();
        if (dto.getTags() != null && !dto.getTags().isBlank()) {
            Arrays.stream(dto.getTags().split(","))
                    .map(tag -> sanitizeInput(tag.trim().toLowerCase()))
                    .filter(tag -> !tag.isEmpty())
                    .forEach(finalTagsSet::add);
        }

        List<String> cleanedTags = new ArrayList<>(finalTagsSet);
        Post post = Post.builder()
                .title(cleanTitle)
                .description(cleanDescription)
                .projectUrl(cleanProjectUrl)
                .shareUrl(uniqueShareUrl)
                .tags(cleanedTags)
                .user(authenticatedUser)
                .build();

        List<PostImage> postImages = new ArrayList<>();
        List<String> uploadedPublicIds = new ArrayList<>();
        try {
            for (MultipartFile file : validatedFiles) {
                postImages.add(uploadSinglePostImage(file, post, uploadedPublicIds));
            }

            post.setImages(postImages);

            Post savedPost = postRepo.save(post);
            log.info("Created post {} with id: {}", savedPost.getTitle(), savedPost.getId().toString());

            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            redisTemplate.delete(verifiedKey);
                            postAsyncService.processTechStackAndStatusAsync(savedPost.getId(), cleanProjectUrl);

                            redisEvictionHelper.evictCacheEntriesByPrefix("userPostsPaged", "user:" + authenticatedUser.getId().toString());
                            redisEvictionHelper.evictEntireCache("compiledFeed");
                        }
                    }
            );

            return mapToPostResponseDto(savedPost, hotdropId);
        } catch (RuntimeException uploadEx) {
            cleanupUploadedImages(uploadedPublicIds, uploadEx, hotdropId);
            throw uploadEx;
        } catch (Exception uploadEx) {
            cleanupUploadedImages(uploadedPublicIds, uploadEx, hotdropId);
            throw new RuntimeException("Unexpected error during post creation", uploadEx);
        }
    }

    @Override
    @Transactional
    public PostResponseDto editPost(UUID postId, EditPostDto dto, MultipartFile[] files, String currentHotdropId) {
        if (postId == null) {
            throw new IllegalArgumentException("Post ID is required.");
        }
        if (currentHotdropId == null || currentHotdropId.isBlank()) {
            throw new AccessDeniedException("Authenticated user session data not found");
        }

        log.info("Editing post {} for user: {}", postId, MaskUtils.maskIdentifier(currentHotdropId));

        Post post = postRepo.findById(postId)
                .orElseThrow(() -> {
                    log.warn("Post not found with id: {}", postId);
                    return new ResourceNotFoundException("Post not found!");
                });

        User currentUser = userRepo.findByHotdropId(currentHotdropId)
                .orElseThrow(() -> {
                    log.warn("User not found with id: {}", MaskUtils.maskIdentifier(currentHotdropId));
                    return new AccessDeniedException("Authenticated user session data not found");
                });

        if (currentUser.isBanned()) {
            log.warn("Post edit blocked: user {} is banned.", MaskUtils.maskIdentifier(currentUser.getHotdropId()));
            throw new AccountBannedException("Your account has been banned.");
        }

        if (!isPostOwner(post, currentUser, currentHotdropId)) {
            log.warn("User {} cannot edit post {} owned by {}",
                    MaskUtils.maskIdentifier(currentHotdropId),
                    postId,
                    post.getUser() != null ? MaskUtils.maskIdentifier(post.getUser().getHotdropId()) : "unknown");
            throw new AccessDeniedException("Access Denied: You can only edit your own post!!");
        }

        EditPostDto effectiveDto = dto != null ? dto : new EditPostDto();

        String updatedTitle = resolveUpdatedTitle(effectiveDto.getTitle());
        String updatedDescription = resolveUpdatedDescription(effectiveDto.getDescription());
        List<String> updatedTags = parseAndValidateTags(effectiveDto.getTags());
        LinkUpdatePlan linkPlan = resolveLinkUpdatePlan(effectiveDto.getProjectUrl(), post, currentHotdropId);
        ImageUpdatePlan imagePlan = resolveImageUpdatePlan(effectiveDto, files, post);

        List<String> uploadedPublicIds = new ArrayList<>();
        try {
            List<PostImage> newlyUploadedImages = new ArrayList<>(imagePlan.newFiles().size());
            for (MultipartFile newFile : imagePlan.newFiles()) {
                newlyUploadedImages.add(uploadSinglePostImage(newFile, post, uploadedPublicIds));
            }

            if (updatedTitle != null) {
                post.setTitle(updatedTitle);
            }
            if (updatedDescription != null) {
                post.setDescription(updatedDescription);
            }
            if (updatedTags != null) {
                post.setTags(updatedTags);
            }
            if (linkPlan.updatedProjectUrl() != null) {
                if (linkPlan.urlChanged()) {
                    post.setProjectUrl(linkPlan.updatedProjectUrl());
                }
                if (linkPlan.urlChanged() || linkPlan.verifiedInRedis()) {
                    post.setLinkDead(false);
                    post.setLastChecked(TimeConfig.nowIst());
                }
            }

            if (!imagePlan.removedImages().isEmpty()) {
                archivePostImages(imagePlan.removedImages(), currentUser);
            }

            if (imagePlan.shouldUpdateImageList()) {
                if (post.getImages() == null) {
                    post.setImages(new ArrayList<>());
                }
                post.getImages().clear();
                post.getImages().addAll(imagePlan.keptImages());
                post.getImages().addAll(newlyUploadedImages);
            }

            Post savedPost = postRepo.save(post);
            log.info("Updated post {} successfully for user: {}", savedPost.getId(), MaskUtils.maskIdentifier(currentHotdropId));

            runAfterCommit(() -> {
                if (linkPlan.verifiedKeyToConsume() != null) {
                    redisTemplate.delete(linkPlan.verifiedKeyToConsume());
                }
                if (linkPlan.urlChanged() || linkPlan.verifiedInRedis()) {
                    postAsyncService.processTechStackAndStatusAsync(savedPost.getId(), savedPost.getProjectUrl());
                }
                evictPostCaches(savedPost, false);
            });

            return mapToPostResponseDto(savedPost, currentHotdropId);
        } catch (RuntimeException ex) {
            cleanupUploadedImages(uploadedPublicIds, ex, currentHotdropId);
            throw ex;
        } catch (Exception ex) {
            cleanupUploadedImages(uploadedPublicIds, ex, currentHotdropId);
            throw new RuntimeException("Unexpected error during post update", ex);
        }
    }

    private PostImage uploadSinglePostImage(MultipartFile file, Post post, List<String> uploadedPublicIds) {
        Map<String, String> cloudMeta = cloudinaryService.uploadImageForPost(file);
        if (cloudMeta == null) {
            throw new IllegalStateException("Cloudinary upload returned null metadata.");
        }

        String url = cloudMeta.get("url");
        String publicId = cloudMeta.get("publicId");

        if (url == null || url.isBlank() || publicId == null || publicId.isBlank()) {
            throw new IllegalStateException("Cloudinary response missing required secure_url or public_id.");
        }

        uploadedPublicIds.add(publicId);

        return PostImage.builder()
                .url(url)
                .publicId(publicId)
                .post(post)
                .build();
    }

    private boolean isPostOwner(Post post, User currentUser, String currentHotdropId) {
        if (post.getUser() == null) {
            return false;
        }
        if (post.getUser().getId() != null && currentUser.getId() != null) {
            return post.getUser().getId().equals(currentUser.getId());
        }
        return currentHotdropId.equals(post.getUser().getHotdropId());
    }

    private String resolveUpdatedTitle(String rawTitle) {
        if (rawTitle == null) {
            return null;
        }
        String sanitized = sanitizeInput(rawTitle);
        String cleaned = sanitized != null ? sanitized.trim() : "";
        if (cleaned.isEmpty()) {
            throw new IllegalArgumentException("Title cannot be empty.");
        }
        if (cleaned.length() > MAX_TITLE_LENGTH) {
            throw new IllegalArgumentException("Title cannot exceed " + MAX_TITLE_LENGTH + " characters.");
        }
        return cleaned;
    }

    private String resolveUpdatedDescription(String rawDescription) {
        if (rawDescription == null) {
            return null;
        }
        String sanitized = sanitizeInput(rawDescription);
        String cleaned = sanitized != null ? sanitized.trim() : "";
        if (cleaned.isEmpty()) {
            throw new IllegalArgumentException("Description cannot be empty.");
        }
        if (cleaned.length() > MAX_DESCRIPTION_LENGTH) {
            throw new IllegalArgumentException("Description cannot exceed " + MAX_DESCRIPTION_LENGTH + " characters.");
        }
        return cleaned;
    }

    private List<String> parseAndValidateTags(String rawTags) {
        if (rawTags == null) {
            return null;
        }
        if (rawTags.isBlank()) {
            return new ArrayList<>();
        }
        Set<String> finalTagsSet = new LinkedHashSet<>();
        for (String rawPart : rawTags.split(",")) {
            String cleanedTag = sanitizeInput(rawPart.trim().toLowerCase(Locale.ROOT)).trim();
            if (cleanedTag.isEmpty()) {
                continue;
            }
            if (cleanedTag.length() > MAX_TAG_LENGTH) {
                throw new IllegalArgumentException("Each tag cannot exceed " + MAX_TAG_LENGTH + " characters.");
            }
            finalTagsSet.add(cleanedTag);
            if (finalTagsSet.size() > MAX_TAGS_COUNT) {
                throw new IllegalArgumentException("A post cannot have more than " + MAX_TAGS_COUNT + " tags.");
            }
        }
        return new ArrayList<>(finalTagsSet);
    }

    private LinkUpdatePlan resolveLinkUpdatePlan(String rawProjectUrl, Post existingPost, String currentHotdropId) {
        if (rawProjectUrl == null) {
            return new LinkUpdatePlan(null, false, false, null);
        }

        String sanitized = sanitizeInput(rawProjectUrl);
        if (sanitized == null || sanitized.isBlank()) {
            throw new IllegalArgumentException("Project URL cannot be empty.");
        }

        validateExplicitScheme(sanitized);

        String cleanProjectUrl = normalizeUrl(sanitized);
        if (cleanProjectUrl.isBlank()) {
            throw new IllegalArgumentException("Project URL cannot be empty.");
        }
        if (cleanProjectUrl.length() > MAX_URL_LENGTH) {
            throw new IllegalArgumentException("URL size exceeds limits.");
        }

        UrlValidationResult validation = urlSecurityValidator.validate(cleanProjectUrl);
        if (validation == null || !validation.isValid()) {
            throw new IllegalArgumentException("Invalid or prohibited project URL: Destination is not permitted.");
        }

        boolean urlChanged = !urlsMatch(cleanProjectUrl, existingPost.getProjectUrl());
        String verifiedKey = buildVerifiedLinkKey(currentHotdropId, cleanProjectUrl);
        boolean verifiedInRedis = Boolean.TRUE.equals(redisTemplate.hasKey(verifiedKey));

        if (urlChanged && !verifiedInRedis) {
            log.warn("Post edit blocked: changed URL '{}' not verified for user {}",
                    cleanProjectUrl, MaskUtils.maskIdentifier(currentHotdropId));
            throw new IllegalArgumentException("Please verify your project link before updating the post.");
        }

        return new LinkUpdatePlan(
                cleanProjectUrl,
                urlChanged,
                verifiedInRedis,
                verifiedInRedis ? verifiedKey : null
        );
    }

    private void validateExplicitScheme(String rawUrl) {
        String trimmed = rawUrl.trim().toLowerCase(Locale.ROOT);
        if (trimmed.startsWith("javascript:")
                || trimmed.startsWith("data:")
                || trimmed.startsWith("vbscript:")
                || trimmed.startsWith("file:")) {
            throw new IllegalArgumentException("Invalid or prohibited project URL: Destination is not permitted.");
        }
        int schemeSep = trimmed.indexOf("://");
        if (schemeSep > 0) {
            String scheme = trimmed.substring(0, schemeSep);
            if (!"http".equals(scheme) && !"https".equals(scheme)) {
                throw new IllegalArgumentException("Invalid or prohibited project URL: Destination is not permitted.");
            }
        }
    }

    private boolean urlsMatch(String candidateUrl, String existingUrl) {
        if (existingUrl == null) {
            return false;
        }
        return canonicalizeUrlForCompare(candidateUrl).equals(canonicalizeUrlForCompare(existingUrl));
    }

    private String canonicalizeUrlForCompare(String rawOrNormalizedUrl) {
        String normalized = normalizeUrl(rawOrNormalizedUrl);
        if (normalized.isBlank()) {
            return "";
        }
        try {
            URI uri = new URI(normalized);
            String scheme = uri.getScheme() != null ? uri.getScheme().toLowerCase(Locale.ROOT) : "";
            String host = uri.getHost() != null ? uri.getHost().toLowerCase(Locale.ROOT) : "";
            int port = uri.getPort();
            boolean isDefaultPort = ("https".equals(scheme) && port == 443) || ("http".equals(scheme) && port == 80);
            String effectivePort = (port == -1 || isDefaultPort) ? "" : ":" + port;
            String path = uri.getRawPath() != null ? uri.getRawPath() : "";
            while (path.endsWith("/")) {
                path = path.substring(0, path.length() - 1);
            }
            String query = uri.getRawQuery() != null ? "?" + uri.getRawQuery() : "";
            return scheme + "://" + host + effectivePort + path + query;
        } catch (Exception e) {
            return normalized;
        }
    }

    private ImageUpdatePlan resolveImageUpdatePlan(EditPostDto dto, MultipartFile[] files, Post post) {
        if (dto.getKeepImageUrls() != null && dto.getRemoveImageUrls() != null) {
            throw new IllegalArgumentException("Cannot specify both keepImageUrls and removeImageUrls in the same request.");
        }
        if (dto.isReplaceImages() && (dto.getKeepImageUrls() != null || dto.getRemoveImageUrls() != null)) {
            throw new IllegalArgumentException("Cannot combine replaceImages=true with keepImageUrls or removeImageUrls.");
        }

        List<MultipartFile> newFiles = extractAndValidateNewImageFiles(files);
        List<PostImage> currentImages = post.getImages() != null ? post.getImages() : Collections.emptyList();

        Map<String, PostImage> existingByUrl = new LinkedHashMap<>();
        for (PostImage img : currentImages) {
            if (img != null && img.getUrl() != null && !img.getUrl().isBlank()) {
                existingByUrl.putIfAbsent(img.getUrl().trim(), img);
            }
        }

        List<PostImage> keptImages;
        List<PostImage> removedImages;
        boolean explicitListProvided = false;

        if (dto.isReplaceImages()) {
            explicitListProvided = true;
            keptImages = Collections.emptyList();
            removedImages = new ArrayList<>(currentImages);
        } else if (dto.getKeepImageUrls() != null) {
            explicitListProvided = true;
            Set<PostImage> keptUnique = Collections.newSetFromMap(new IdentityHashMap<>());
            List<PostImage> orderedKept = new ArrayList<>();
            for (String rawUrl : dto.getKeepImageUrls()) {
                if (rawUrl == null || rawUrl.isBlank()) {
                    continue;
                }
                PostImage matched = existingByUrl.get(rawUrl.trim());
                if (matched == null) {
                    throw new IllegalArgumentException("One or more kept image URLs do not belong to this post.");
                }
                if (keptUnique.add(matched)) {
                    orderedKept.add(matched);
                }
            }
            keptImages = orderedKept;
            removedImages = currentImages.stream()
                    .filter(img -> !keptUnique.contains(img))
                    .toList();
        } else if (dto.getRemoveImageUrls() != null) {
            explicitListProvided = true;
            Set<String> urlsToRemove = new LinkedHashSet<>();
            for (String rawUrl : dto.getRemoveImageUrls()) {
                if (rawUrl == null || rawUrl.isBlank()) {
                    continue;
                }
                String trimmed = rawUrl.trim();
                if (!existingByUrl.containsKey(trimmed)) {
                    throw new IllegalArgumentException("One or more image URLs to remove do not belong to this post.");
                }
                urlsToRemove.add(trimmed);
            }
            keptImages = new ArrayList<>();
            removedImages = new ArrayList<>();
            for (PostImage img : currentImages) {
                String imgUrl = img != null && img.getUrl() != null ? img.getUrl().trim() : "";
                if (urlsToRemove.contains(imgUrl)) {
                    removedImages.add(img);
                } else {
                    keptImages.add(img);
                }
            }
        } else {
            keptImages = new ArrayList<>(currentImages);
            removedImages = Collections.emptyList();
        }

        int finalImageCount = keptImages.size() + newFiles.size();
        if (finalImageCount < 1) {
            throw new IllegalArgumentException("At least 1 image must remain on the post.");
        }
        if (finalImageCount > MAX_IMAGES_PER_POST) {
            throw new IllegalArgumentException("A post cannot have more than " + MAX_IMAGES_PER_POST + " images.");
        }

        boolean reordered = explicitListProvided
                && removedImages.isEmpty()
                && newFiles.isEmpty()
                && !keptImages.equals(currentImages);
        boolean shouldUpdateList = !removedImages.isEmpty() || !newFiles.isEmpty() || reordered;

        return new ImageUpdatePlan(keptImages, removedImages, newFiles, shouldUpdateList);
    }

    private List<MultipartFile> extractAndValidateNewImageFiles(MultipartFile[] files) {
        if (files == null || files.length == 0) {
            return Collections.emptyList();
        }
        List<MultipartFile> validFiles = new ArrayList<>();
        long totalBytes = 0L;
        for (MultipartFile file : files) {
            if (file == null) {
                continue;
            }
            if (file.isEmpty()) {
                String filename = file.getOriginalFilename();
                if (filename != null && !filename.isBlank()) {
                    throw new IllegalArgumentException("Uploaded image file cannot be empty.");
                }
                continue;
            }
            long fileSize = Math.max(0L, file.getSize());
            if (fileSize > MAX_SINGLE_POST_IMAGE_SIZE_BYTES) {
                throw new IllegalArgumentException("Each uploaded image cannot exceed 5 MB.");
            }
            totalBytes += fileSize;
            if (totalBytes > MAX_POST_TOTAL_IMAGE_SIZE_BYTES) {
                throw new IllegalArgumentException("Total uploaded images size cannot exceed 20 MB.");
            }
            String contentType = file.getContentType();
            if (contentType != null && !contentType.isBlank()) {
                String lowerType = contentType.toLowerCase(Locale.ROOT).trim();
                if (!lowerType.startsWith("image/") || lowerType.equals("image/svg+xml")) {
                    throw new IllegalArgumentException("Unsupported image format. Please upload PNG, JPG, WEBP, or GIF images.");
                }
            }
            validFiles.add(file);
        }
        return validFiles;
    }

    private void archivePostImages(List<PostImage> images, User user) {
        if (images == null || images.isEmpty()) {
            return;
        }
        List<UserImageHistory> archives = new ArrayList<>();
        for (PostImage img : images) {
            if (img != null && img.getUrl() != null && !img.getUrl().isBlank()) {
                String historyPublicId = (img.getPublicId() != null) ? img.getPublicId() : "";
                archives.add(UserImageHistory.builder()
                        .user(user)
                        .imageUrl(img.getUrl())
                        .publicId(historyPublicId)
                        .changedAt(TimeConfig.nowIst())
                        .build());
            }
        }
        if (!archives.isEmpty()) {
            userImageHistoryRepo.saveAll(archives);
            log.info("Archived {} post image(s) for user: {}", archives.size(), MaskUtils.maskIdentifier(user.getHotdropId()));
        }
    }

    private void evictPostCaches(Post post, boolean includeSocialCaches) {
        String postIdStr = post.getId().toString();
        redisEvictionHelper.evictCacheEntryExact("postDetails", postIdStr);
        if (post.getShareUrl() != null && !post.getShareUrl().isBlank()) {
            redisEvictionHelper.evictCacheEntriesByPrefix("postByShareUrl", "url:" + post.getShareUrl());
        }
        redisEvictionHelper.evictCacheEntriesByPrefix("postByShareUrl", "url:" + postIdStr);
        if (post.getUser() != null && post.getUser().getId() != null) {
            redisEvictionHelper.evictCacheEntriesByPrefix("userPostsPaged", "user:" + post.getUser().getId().toString());
        }
        if (includeSocialCaches) {
            redisEvictionHelper.evictCacheEntriesByPrefix("postComments", "post:" + postIdStr);
            redisEvictionHelper.evictCacheEntriesByPrefix("postLikedUsers", "post:" + postIdStr);
        }
        redisEvictionHelper.evictEntireCache("compiledFeed");
    }

    private void runAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    private record LinkUpdatePlan(
            String updatedProjectUrl,
            boolean urlChanged,
            boolean verifiedInRedis,
            String verifiedKeyToConsume
    ) {}

    private record ImageUpdatePlan(
            List<PostImage> keptImages,
            List<PostImage> removedImages,
            List<MultipartFile> newFiles,
            boolean shouldUpdateImageList
    ) {}

    private void cleanupUploadedImages(List<String> uploadedPublicIds, Exception parentEx, String hotdropId) {
        if (uploadedPublicIds == null || uploadedPublicIds.isEmpty()) {
            return;
        }
        log.warn("Post creation aborted for user: {}. Cleaning up {} uploaded Cloudinary image(s)...",
                MaskUtils.maskIdentifier(hotdropId), uploadedPublicIds.size());

        for (int i = uploadedPublicIds.size() - 1; i >= 0; i--) {
            String publicId = uploadedPublicIds.get(i);
            try {
                boolean deleted = cloudinaryService.deleteImage(publicId);
                if (!deleted) {
                    String cleanupErrorMsg = "Failed to clean up orphaned Cloudinary image with public ID: " + publicId;
                    log.error(cleanupErrorMsg);
                    parentEx.addSuppressed(new RuntimeException(cleanupErrorMsg));
                } else {
                    log.info("Successfully cleaned up orphaned Cloudinary image with public ID: {}", publicId);
                }
            } catch (Exception cleanupEx) {
                log.error("Exception occurred while deleting orphaned Cloudinary image with public ID: {}", publicId, cleanupEx);
                parentEx.addSuppressed(cleanupEx);
            }
        }
    }

    @Override
    @Transactional
    
    public void deleteExistingPost(UUID postId, String currentHotdropId) {
        log.info("Deleting post {} for user: {}", postId, MaskUtils.maskIdentifier(currentHotdropId));

        Post post = postRepo.findById(postId)
                .orElseThrow(() -> {
                    log.warn("Post not found with id: {}", postId);
                    return new ResourceNotFoundException("Post not found!");
                });

        User user = userRepo.findByHotdropId(currentHotdropId)
                .orElseThrow(() -> {
                    log.warn("User not found with id: {}", MaskUtils.maskIdentifier(currentHotdropId));
                    return new AccessDeniedException("Authenticated user session data not found");
                });

        if (user.isBanned()) {
            log.warn("Post delete blocked: user {} is banned.", user.getHotdropId());
            throw new IllegalStateException("Your account has been banned.");
        }

        if (!post.getUser().getHotdropId().equals(currentHotdropId)) {
            log.warn("User {} cannot delete post {} owned by {}", MaskUtils.maskIdentifier(currentHotdropId), postId, post.getUser().getHotdropId());
            throw new AccessDeniedException("Access Denied: You can only delete your own post!!");
        }

        archivePostImages(post.getImages(), user);

        postRepo.delete(post);
        log.info("Deleted post {} for user: {}", postId, currentHotdropId);

        evictPostCaches(post, true);
    }

    @Override
    @Cacheable(
            value = "compiledFeed",
            key = "'page:' + #page + ':size:' + #size + ':sort:' + #sortBy + ':dir:' + #direction + ':search:' + (#search != null ? #search.trim().toLowerCase() : '') + ':viewer:' + (#currentHotdropId != null ? #currentHotdropId : 'guest')",
            unless = "#result == null"
    )
    public PostListResponseDto getAllPostsCompiledFeed(int page, int size, String sortBy, String direction, String search, String currentHotdropId) {
        log.info("Getting feed page {} with size {}, sort by {}, direction {}, search {}", page, size, sortBy, direction, search);
        String dbSortColumn = "created_at";
        if (sortBy != null) {
            if (sortBy.equalsIgnoreCase("createdAt") || sortBy.equalsIgnoreCase("created_at")) {
                dbSortColumn = "created_at";
            } else if (sortBy.equalsIgnoreCase("likeCount") || sortBy.equalsIgnoreCase("like_count") || sortBy.equalsIgnoreCase("likes")) {
                dbSortColumn = "like_count";
            } else if (sortBy.equalsIgnoreCase("commentCount") || sortBy.equalsIgnoreCase("comment_count") || sortBy.equalsIgnoreCase("comments")) {
                dbSortColumn = "comment_count";
            } else if (sortBy.equalsIgnoreCase("title")) {
                dbSortColumn = "title";
            }
        }

        Sort sort = direction != null && direction.equalsIgnoreCase(Sort.Direction.ASC.name())
                ? Sort.by(dbSortColumn).ascending()
                : Sort.by(dbSortColumn).descending();
        Pageable pageable = PageRequest.of(page, size, sort);

        String cleanedKeyword = (search == null || search.isBlank()) ? null : search.trim();
        Page<Post> postPage = postRepo.searchFeedEngine(cleanedKeyword, pageable);

        List<PostResponseDto> postResponseDto = mapToPostResponseDtos(postPage.getContent(), currentHotdropId);

        log.info("Found {} posts for feed", postResponseDto.size());

        return postMapper.toPostListResponseDto(postResponseDto, postPage.getNumber(), postPage.getSize(), postPage.getTotalElements(), postPage.getTotalPages(), postPage.isLast());
    }

    private static @NonNull String getString(String sortBy) {
        String validSortProperty = "createdAt";
        if (sortBy != null) {
            if (sortBy.equalsIgnoreCase("created_at") || sortBy.equalsIgnoreCase("createdAt")) {
                validSortProperty = "createdAt";
            } else if (sortBy.equalsIgnoreCase("like_count") || sortBy.equalsIgnoreCase("likeCount") || sortBy.equalsIgnoreCase("likes")) {
                validSortProperty = "likeCount";
            } else if (sortBy.equalsIgnoreCase("comment_count") || sortBy.equalsIgnoreCase("commentCount") || sortBy.equalsIgnoreCase("comments")) {
                validSortProperty = "commentCount";
            } else if (sortBy.equalsIgnoreCase("title")) {
                validSortProperty = "title";
            }
        }
        return validSortProperty;
    }

    @Override
    @Cacheable(value = "postDetails", key = "#postId.toString()", unless = "#result == null")
    public PostResponseDto getPostByPostId(UUID postId) {
        log.info("Finding post with id: {}", postId);

        Post post = postRepo.findById(postId).orElse(null);
        if (post == null || (post.getUser() != null && post.getUser().isBanned())) {
            log.warn("Post not found or author banned for id: {}", postId);
            return null;
        }

        log.info("Found post {} with id: {}", post.getTitle(), postId);
        return mapToPostResponseDto(post, null);
    }

    @Override
    @Transactional
    public PostResponseDto toggleLike(UUID postId, String hotdropId) {
        log.info("User {} is liking or unliking post: {}", MaskUtils.maskIdentifier(hotdropId), postId);

        Post post = postRepo.findById(postId).orElseThrow(() -> {
            log.warn("Post not found with id: {}", postId);
            return new ResourceNotFoundException("Post not found");
        });

        User user = userRepo.findByHotdropId(hotdropId).orElseThrow(() -> {
            log.warn("User not found with id: {}", MaskUtils.maskIdentifier(hotdropId));
            return new AccessDeniedException("User not found");
        });

        if (user.isBanned()) {
            log.warn("Like action blocked: user {} is banned.", user.getHotdropId());
            throw new IllegalStateException("Your account has been banned.");
        }

        Optional<Like> existingLike = likeRepo.findByUserAndPost(user, post);
        boolean likedNow;

        if (existingLike.isPresent()) {
            likeRepo.delete(existingLike.get());
            likeRepo.flush();
            likedNow = false;
            post.setLikeCount(Math.max(0, post.getLikeCount() - 1));
            log.info("User {} removed like from post {}. Total likes: {}", hotdropId, postId, post.getLikeCount());
        } else {
            likeRepo.save(Like.builder().user(user).post(post).build());
            likeRepo.flush();
            likedNow = true;
            post.setLikeCount(post.getLikeCount() + 1);
            notificationService.sendNotification(
                    user,
                    post.getUser(),
                    NotificationType.LIKE,
                    " liked your post '" + post.getTitle() + "'",
                    post.getId()
            );
            log.info("User {} liked post {}. Total likes: {}", hotdropId, postId, post.getLikeCount());
        }

        postRepo.save(post);
        final String shareUrl = post.getShareUrl();
        final UUID ownerId = post.getUser().getId();
        runAfterCommit(() -> {
            redisEvictionHelper.evictCacheEntryExact("postDetails", postId.toString());
            redisEvictionHelper.evictCacheEntriesByPrefix("postLikedUsers", "post:" + postId.toString());
            if (shareUrl != null) {
                redisEvictionHelper.evictCacheEntriesByPrefix("postByShareUrl", "url:" + shareUrl);
            }
            redisEvictionHelper.evictCacheEntriesByPrefix("userPostsPaged", "user:" + ownerId.toString());
            redisEvictionHelper.evictEntireCache("compiledFeed");
        });
        return mapToPostResponseDto(post, hotdropId, likedNow);
    }

    @Override
    @Transactional
    public PostResponseDto savePost(UUID postId, String hotdropId) {
        if (postId == null) {
            throw new IllegalArgumentException("Post ID is required.");
        }
        if (hotdropId == null || hotdropId.isBlank()) {
            throw new AccessDeniedException("Please sign in to save posts.");
        }

        User user = userRepo.findByHotdropId(hotdropId)
                .orElseThrow(() -> new AccessDeniedException("User not found."));

        if (user.isBanned()) {
            throw new IllegalStateException("Your account has been banned.");
        }

        Post post = postRepo.findById(postId)
                .orElseThrow(() -> new ResourceNotFoundException("Post not found."));

        if (post.getUser() != null && post.getUser().isBanned()) {
            throw new ResourceNotFoundException("Post not found.");
        }

        savedPostRepo.insertIfAbsent(UUID.randomUUID(), user.getId(), post.getId(), TimeConfig.nowIst());

        runAfterCommit(() -> evictPostCaches(post, false));
        return mapToPostResponseDto(post, hotdropId, null, true);
    }

    @Override
    @Transactional
    public PostResponseDto unsavePost(UUID postId, String hotdropId) {
        if (postId == null) {
            throw new IllegalArgumentException("Post ID is required.");
        }
        if (hotdropId == null || hotdropId.isBlank()) {
            throw new AccessDeniedException("Please sign in to update saved posts.");
        }

        User user = userRepo.findByHotdropId(hotdropId)
                .orElseThrow(() -> new AccessDeniedException("User not found."));

        if (user.isBanned()) {
            throw new IllegalStateException("Your account has been banned.");
        }

        savedPostRepo.deleteByUserIdAndPostId(user.getId(), postId);

        Optional<Post> postOpt = postRepo.findById(postId);
        if (postOpt.isEmpty()) {
            return null;
        }

        Post post = postOpt.get();
        runAfterCommit(() -> evictPostCaches(post, false));
        return mapToPostResponseDto(post, hotdropId, null, false);
    }

    @Override
    @Transactional(readOnly = true)
    public PagedResponse<PostResponseDto> getSavedPosts(String hotdropId, int page, int size) {
        if (hotdropId == null || hotdropId.isBlank()) {
            throw new AccessDeniedException("Please sign in to view saved posts.");
        }
        if (page < 0) {
            throw new IllegalArgumentException("Page must not be negative.");
        }
        if (size < 1 || size > 50) {
            throw new IllegalArgumentException("Page size must be between 1 and 50.");
        }

        User user = userRepo.findByHotdropId(hotdropId)
                .orElseThrow(() -> new AccessDeniedException("User not found."));

        if (user.isBanned()) {
            throw new IllegalStateException("Your account has been banned.");
        }

        Pageable pageable = PageRequest.of(page, size);
        Page<SavedPost> savedPage = savedPostRepo.findActiveByUserOrderByCreatedAtDesc(user, pageable);
        List<Post> posts = savedPage.getContent().stream()
                .map(SavedPost::getPost)
                .toList();

        List<PostResponseDto> dtos = mapToPostResponseDtos(posts, hotdropId, true);
        return PagedResponse.from(savedPage, dtos);
    }

    @Override
    @Transactional
    public CommentResponseDto addCommentToPost(UUID postId, String hotdropId, String text) {
        log.info("Adding comment to post {} from user: {}", postId, MaskUtils.maskIdentifier(hotdropId));

        if (text == null || text.isBlank()) {
            log.warn("Comment text cannot be empty");
            throw new IllegalArgumentException("Comment text cannot be empty");
        }

        Post post = postRepo.findById(postId)
                .orElseThrow(() -> {
                    log.warn("Post not found with id: {}", postId);
                    return new ResourceNotFoundException("Post not found");
                });

        User user = userRepo.findByHotdropId(hotdropId)
                .orElseThrow(() -> {
                    log.warn("User not found with id: {}", MaskUtils.maskIdentifier(hotdropId));
                    return new AccessDeniedException("User not found");
                });

        if (user.isBanned()) {
            log.warn("Comment action blocked: user {} is banned.", user.getHotdropId());
            throw new IllegalStateException("Your account has been banned.");
        }

        Comment comment = Comment.builder()
                .text(text.trim())
                .user(user)
                .post(post)
                .build();
        Comment savedComment = commentRepo.save(comment);

        post.setCommentCount(post.getCommentCount() + 1);

        notificationService.sendNotification(
                user,
                post.getUser(),
                NotificationType.COMMENT,
                " commented: " + text.trim(),
                post.getId()
        );
        postRepo.save(post);
        log.info("Added comment to post {} from user {}. Total comments: {}", postId, MaskUtils.maskIdentifier(hotdropId), post.getCommentCount());

        var userSummary = postMapper.toUserSummaryDto(user);

        redisEvictionHelper.evictCacheEntryExact("postDetails", postId.toString());
        redisEvictionHelper.evictCacheEntriesByPrefix("postComments", "post:" + postId.toString());
        if (post.getShareUrl() != null) {
            redisEvictionHelper.evictCacheEntriesByPrefix("postByShareUrl", "url:" + post.getShareUrl());
        }
        redisEvictionHelper.evictEntireCache("compiledFeed");
        return commentMapper.toResponseDto(savedComment, userSummary);
    }

    @Override
    @Transactional
    public void deleteComment(UUID commentId, String hotdropId) {
        log.info("Deleting comment {} for user: {}", commentId, MaskUtils.maskIdentifier(hotdropId));

        Comment comment = commentRepo.findById(commentId)
                .orElseThrow(() -> {
                    log.warn("Comment not found with id: {}", commentId);
                    return new ResourceNotFoundException("Comment not found");
                });
        User currentUser = userRepo.findByHotdropId(hotdropId)
                .orElseThrow(() -> {
                    log.warn("User not found with id: {}", MaskUtils.maskIdentifier(hotdropId));
                    return new AccessDeniedException("User not found");
                });

        if (currentUser.isBanned()) {
            log.warn("Comment delete blocked: user {} is banned.", currentUser.getHotdropId());
            throw new IllegalStateException("Your account has been banned.");
        }
        Post post = comment.getPost();
        boolean isCommentOwner = comment.getUser().getId().equals(currentUser.getId());
        boolean isPostOwner = post.getUser().getId().equals(currentUser.getId());

        if (!isCommentOwner && !isPostOwner) {
            log.warn("User {} is not allowed to delete this comment", MaskUtils.maskIdentifier(hotdropId));
            throw new AccessDeniedException("You are not authorized to delete this comment");
        }
        comment.setDeleted(true);
        commentRepo.save(comment);

        post.setCommentCount(Math.max(0, post.getCommentCount() - 1));
        postRepo.save(post);
        log.info("Deleted comment {} for user: {}", commentId, MaskUtils.maskIdentifier(hotdropId));

        redisEvictionHelper.evictCacheEntryExact("postDetails", post.getId().toString());
        redisEvictionHelper.evictCacheEntriesByPrefix("postComments", "post:" + post.getId().toString());
        if (post.getShareUrl() != null) {
            redisEvictionHelper.evictCacheEntriesByPrefix("postByShareUrl", "url:" + post.getShareUrl());
        }
        redisEvictionHelper.evictEntireCache("compiledFeed");
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(
            value = "userPostsPaged",
            key = "'user:' + #userId.toString() + ':viewer:' + (#currentHotdropId != null ? #currentHotdropId : 'guest') + ':page:' + #page + ':size:' + #size",
            unless = "#result == null"
    )
    public PagedResponse<PostResponseDto> getPostsByUserIdPaged(UUID userId, int page, int size, String currentHotdropId) {
        log.info("Getting posts for user {} with page {} and size {}", userId, page, size);

        if (!userRepo.existsByIdAndBannedFalse(userId)) {
            log.warn("User not found or banned with id: {}", userId);
            throw new ResourceNotFoundException("Target user not found");
        }

        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Post> postPage = postRepo.findByUserId(userId, pageable);

        List<PostResponseDto> postResponseDtos = mapToPostResponseDtos(postPage.getContent(), currentHotdropId);

        log.info("Found {} posts for user: {}", postResponseDtos.size(), userId);

        return PagedResponse.from(postPage, postResponseDtos);
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(
            value = "postByShareUrl",
            key = "'url:' + #shareUrl + ':viewer:' + (#hotdropId != null ? #hotdropId : 'guest')",
            unless = "#result == null"
    )
    public PostResponseDto getPostByShareUrl(String shareUrl, String hotdropId) {
        log.info("Finding post by share link: {}", shareUrl);

        Post post = postRepo.findByShareUrl(shareUrl)
                .or(() -> {
                    try {
                        UUID uuid = UUID.fromString(shareUrl);
                        return postRepo.findById(uuid);
                    } catch (Exception e) {
                        return java.util.Optional.empty();
                    }
                })
                .orElseThrow(() -> {
                    log.warn("Post not found with link: {}", shareUrl);
                    return new ResourceNotFoundException("Post not found with shareUrl / id: " + shareUrl);
                });

        if (post.getUser() != null && post.getUser().isBanned()) {
            log.warn("Share post blocked because author is banned for link: {}", shareUrl);
            throw new ResourceNotFoundException("Post not found with shareUrl / id: " + shareUrl);
        }

        log.info("Found post {} with link: {}", post.getTitle(), shareUrl);
        return mapToPostResponseDto(post, hotdropId);
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(
            value = "postComments",
            key = "'post:' + #postId.toString() + ':page:' + #page + ':size:' + #size",
            unless = "#result == null"
    )
    public PagedResponse<CommentResponseDto> getCommentsByPostId(UUID postId, int page, int size) {
        log.info("Getting comments for post: {}, page: {}, size: {}", postId, page, size);

        Post post = postRepo.findById(postId)
                .orElseThrow(() -> {
                    log.warn("Post not found with id: {}", postId);
                    return new ResourceNotFoundException("Post not found with ID: " + postId);
                });

        if (post.getUser() != null && post.getUser().isBanned()) {
            log.warn("Comments blocked because post author is banned for post id: {}", postId);
            throw new ResourceNotFoundException("Post not found with ID: " + postId);
        }

        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Comment> commentPage = commentRepo.findByPostIdAndDeletedFalseAndUserBannedFalse(postId, pageable);
        log.info("Found {} comments for post: {}", commentPage.getNumberOfElements(), postId);

        List<CommentResponseDto> commentDtos = commentPage.getContent().stream()
                .map(comment -> {
                    User commenter = comment.getUser();
                    var userSummary = postMapper.toUserSummaryDto(commenter);

                    return commentMapper.toResponseDto(comment, userSummary);
                })
                .toList();

        return PagedResponse.from(commentPage, commentDtos);
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(
            value = "postLikedUsers",
            key = "'post:' + #postId.toString() + ':page:' + #page + ':size:' + #size",
            unless = "#result == null"
    )
    public PagedResponse<PostResponseDto.UserSummaryDto> getUsersWhoLikedPost(UUID postId, int page, int size) {
        log.info("Getting users who liked post: {}, page: {}, size: {}", postId, page, size);

        Post post = postRepo.findById(postId)
                .orElseThrow(() -> {
                    log.warn("Post not found with id: {}", postId);
                    return new ResourceNotFoundException("Post not found with ID: " + postId);
                });

        if (post.getUser() != null && post.getUser().isBanned()) {
            log.warn("Likes list blocked because post author is banned for post id: {}", postId);
            throw new ResourceNotFoundException("Post not found with ID: " + postId);
        }

        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "id"));
        Page<Like> likePage = likeRepo.findByPostAndUserBannedFalse(post, pageable);
        log.info("Found {} users who liked post: {}", likePage.getNumberOfElements(), postId);

        List<PostResponseDto.UserSummaryDto> likedUsers = likePage.getContent().stream()
                .map(like -> {
                    User user = like.getUser();
                    return postMapper.toUserSummaryDto(user);
                })
                .toList();

        return PagedResponse.from(likePage, likedUsers);
    }
}








