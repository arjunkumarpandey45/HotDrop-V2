package com.arjun.hotdrop_backend.service.impl;



import com.arjun.hotdrop_backend.entity.Post;
import com.arjun.hotdrop_backend.repository.PostRepo;
import com.arjun.hotdrop_backend.security.ssrf.UrlSecurityValidator;
import com.arjun.hotdrop_backend.security.ssrf.UrlValidationResult;
import com.arjun.hotdrop_backend.service.PostAsyncService;
import com.arjun.hotdrop_backend.service.TechStackDetectorService;
import com.arjun.hotdrop_backend.utils.RedisEvictionHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class PostAsyncServiceImpl implements PostAsyncService {

    private final TechStackDetectorService techStackDetectorService;
    private final PostRepo postRepo;
    private final RedisEvictionHelper redisEvictionHelper;
    private final UrlSecurityValidator urlSecurityValidator;

    @Async("linkVerificationTaskExecutor")
    @Transactional
    @Override
    public void processTechStackAndStatusAsync(UUID postId, String projectUrl) {
        log.info("Starting tech stack detection for post: {}", postId);

        if (projectUrl == null || projectUrl.isBlank()) {
            return;
        }

        try {
            String urlToValidate = projectUrl.trim();
            if (!urlToValidate.toLowerCase().startsWith("http://") && !urlToValidate.toLowerCase().startsWith("https://")) {
                urlToValidate = "https://" + urlToValidate;
            }

            UrlValidationResult validation = urlSecurityValidator.validate(urlToValidate);
            if (!validation.isValid()) {
                log.warn("Skipping tech detection for unsafe URL '{}': {}",
                        projectUrl, validation.errorMessage());
                return;
            }

            Set<String> autoTags = techStackDetectorService.detectTechStack(projectUrl);
            if (autoTags == null || autoTags.isEmpty()) {
                log.info("No tags detected for post: {}", postId);
                return;
            }

            Post post = postRepo.findById(postId).orElse(null);
            if (post == null) {
                log.warn("Post not found for tech detection: {}", postId);
                return;
            }


            Set<String> updatedTags = post.getTags() != null
                    ? new LinkedHashSet<>(post.getTags())
                    : new LinkedHashSet<>();
            autoTags.forEach(tag -> {
                if (tag != null && !tag.isBlank()) {
                    updatedTags.add(tag.trim().toLowerCase());
                }
            });
            post.setTags(new java.util.ArrayList<>(updatedTags));

            postRepo.save(post);
            log.info("Updated post {} with tags: {}", postId, updatedTags);


            redisEvictionHelper.evictCacheEntryExact("postDetails", postId.toString());
            if (post.getShareUrl() != null) {
                redisEvictionHelper.evictCacheEntriesByPrefix("postByShareUrl", "url:" + post.getShareUrl());
            }
            redisEvictionHelper.evictCacheEntriesByPrefix("userPostsPaged", "user:" + post.getUser().getId());
            redisEvictionHelper.evictEntireCache("compiledFeed");

        } catch (Exception e) {
            log.warn("Background tech stack detection failed for post {}: {}", postId, e.getMessage());
        }
    }
}
