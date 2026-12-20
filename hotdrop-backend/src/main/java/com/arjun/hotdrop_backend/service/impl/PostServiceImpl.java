package com.arjun.hotdrop_backend.service.impl;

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
import java.time.LocalDateTime;
import java.util.*;

import com.arjun.hotdrop_backend.security.ssrf.LinkCheckResult;
import com.arjun.hotdrop_backend.security.ssrf.SafeOutboundHttpService;
import com.arjun.hotdrop_backend.security.ssrf.UrlSecurityValidator;
import com.arjun.hotdrop_backend.security.ssrf.UrlValidationResult;
import com.arjun.hotdrop_backend.utils.RedisEvictionHelper;
import org.springframework.security.access.AccessDeniedException;
import com.arjun.hotdrop_backend.error.ResourceNotFoundException;

@Service
@RequiredArgsConstructor
@Slf4j
public class PostServiceImpl implements PostService {
    private final LikeRepo likeRepo;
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
        boolean isLiked = false;
        if (viewerId != null && !viewerId.equalsIgnoreCase("guest")) {
            User currentUser = userRepo.findByHotdropId(viewerId).orElse(null);
            if (currentUser != null) {
                isLiked = likeRepo.existsByUserAndPost(currentUser, post);
            }
        }
        PostResponseDto.UserSummaryDto creator = postMapper.toUserSummaryDto(post.getUser());
        return postMapper.toResponseDto(post, isLiked, creator);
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
            for (MultipartFile file : files) {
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

                PostImage imageEntity = PostImage.builder()
                        .url(url)
                        .publicId(publicId)
                        .post(post)
                        .build();

                postImages.add(imageEntity);
            }

            post.setImages(postImages);

            Post savedPost = postRepo.save(post);
            log.info("Created post {} with id: {}", savedPost.getTitle(), savedPost.getId().toString());

            TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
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

        if (post.getImages() != null && !post.getImages().isEmpty()) {
            List<UserImageHistory> archives = new ArrayList<>();

            for (PostImage img : post.getImages()) {
                if (img.getUrl() != null && !img.getUrl().isBlank()) {
                    String historyPublicId = (img.getPublicId() != null) ? img.getPublicId() : "";

                    UserImageHistory historyRecord = UserImageHistory.builder()
                            .user(user)
                            .imageUrl(img.getUrl())
                            .publicId(historyPublicId)
                            .changedAt(LocalDateTime.now())
                            .build();

                    archives.add(historyRecord);
                }
            }

            if (!archives.isEmpty()) {
                userImageHistoryRepo.saveAll(archives);
                log.info("Saved {} images from deleted post: {}", archives.size(), postId);
            }
        }

        postRepo.delete(post);
        log.info("Deleted post {} for user: {}", postId, currentHotdropId);

        redisEvictionHelper.evictCacheEntryExact("postDetails", postId.toString());
        if (post.getShareUrl() != null) {
            redisEvictionHelper.evictCacheEntriesByPrefix("postByShareUrl", "url:" + post.getShareUrl());
        }
        redisEvictionHelper.evictCacheEntriesByPrefix("userPostsPaged", "user:" + post.getUser().getId().toString());
        redisEvictionHelper.evictCacheEntriesByPrefix("postComments", "post:" + postId.toString());
        redisEvictionHelper.evictCacheEntriesByPrefix("postLikedUsers", "post:" + postId.toString());
        redisEvictionHelper.evictEntireCache("compiledFeed");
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

        List<PostResponseDto> postResponseDto = postPage.getContent().stream()
                .map(post -> mapToPostResponseDto(post, currentHotdropId))
                .toList();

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
        if (post == null) {
            log.warn("Post not found with id: {}", postId);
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

        if (existingLike.isPresent()) {
            likeRepo.delete(existingLike.get());
            post.setLikeCount(Math.max(0, post.getLikeCount() - 1));
            log.info("User {} removed like from post {}. Total likes: {}", hotdropId, postId, post.getLikeCount());
        } else {
            likeRepo.save(Like.builder().user(user).post(post).build());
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
        redisEvictionHelper.evictCacheEntryExact("postDetails", postId.toString());
        redisEvictionHelper.evictCacheEntriesByPrefix("postLikedUsers", "post:" + postId.toString());
        redisEvictionHelper.evictEntireCache("compiledFeed");
        if (post.getShareUrl() != null) {
            redisEvictionHelper.evictCacheEntriesByPrefix("postByShareUrl", "url:" + post.getShareUrl());
        }
        redisEvictionHelper.evictCacheEntriesByPrefix("userPostsPaged", "user:" + post.getUser().getId().toString());
        redisEvictionHelper.evictEntireCache("compiledFeed");
        return mapToPostResponseDto(post, hotdropId);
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

        if (!userRepo.existsById(userId)) {
            log.warn("User not found with id: {}", userId);
            throw new ResourceNotFoundException("Target user not found");
        }

        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Post> postPage = postRepo.findByUserId(userId, pageable);

        List<PostResponseDto> postResponseDtos = postPage.getContent().stream()
                .map(post -> mapToPostResponseDto(post, currentHotdropId))
                .toList();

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

        postRepo.findById(postId)
                .orElseThrow(() -> {
                    log.warn("Post not found with id: {}", postId);
                    return new ResourceNotFoundException("Post not found with ID: " + postId);
                });

        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Comment> commentPage = commentRepo.findByPostIdAndDeletedFalse(postId, pageable);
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

        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "id"));
        Page<Like> likePage = likeRepo.findByPost(post, pageable);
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








