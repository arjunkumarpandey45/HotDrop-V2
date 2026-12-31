package com.arjun.hotdrop_backend.scheduler;

import com.arjun.hotdrop_backend.config.TimeConfig;
import com.arjun.hotdrop_backend.entity.Post;
import com.arjun.hotdrop_backend.enums.NotificationType;
import com.arjun.hotdrop_backend.repository.PostRepo;
import com.arjun.hotdrop_backend.service.EmailService;
import com.arjun.hotdrop_backend.service.NotificationService;
import com.arjun.hotdrop_backend.security.ssrf.SafeOutboundHttpService;
import com.arjun.hotdrop_backend.security.ssrf.UrlSecurityValidator;
import com.arjun.hotdrop_backend.security.ssrf.UrlValidationResult;
import com.arjun.hotdrop_backend.utils.UserAgentProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class LinkTrackingScheduler {
    private final UserAgentProvider userAgentProvider;
    private final PostRepo postRepo;
    private final TransactionTemplate transactionTemplate;
    private final NotificationService notificationService;
    private final EmailService emailService;
    private final SafeOutboundHttpService safeOutboundHttpService;
    private final UrlSecurityValidator urlSecurityValidator;

    private final ExecutorService ioExecutor = Executors.newFixedThreadPool(15, r -> {
        Thread t = new Thread(r);
        t.setName("link-tracker-io-");
        t.setDaemon(true);
        return t;
    });

    @Scheduled(fixedDelay = 600000)
    public void startLiveTracking() {
        log.info("Started checking project links at {}", TimeConfig.nowIst());

        try {
            List<Post> allPosts = transactionTemplate.execute(status -> postRepo.findAllWithActiveProjectLinks());

            if (allPosts == null || allPosts.isEmpty()) {
                log.info("No active project links to check.");
                return;
            }

            List<String> uniqueLinks = allPosts.stream()
                    .map(Post::getProjectUrl)
                    .distinct()
                    .toList();

            Map<String, Boolean> trackingResults = new ConcurrentHashMap<>();
            log.info("Checking {} unique project links...", uniqueLinks.size());

            int batchSize = 5;
            for (int i = 0; i < uniqueLinks.size(); i += batchSize) {
                int end = Math.min(i + batchSize, uniqueLinks.size());
                List<String> batch = uniqueLinks.subList(i, end);

                List<CompletableFuture<Void>> futures = batch.stream()
                        .map(link -> CompletableFuture.runAsync(() -> pingUrl(link, trackingResults), ioExecutor))
                        .toList();

                CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();

                if (end < uniqueLinks.size()) {
                    log.info("Finished checking batch of links.");
                    TimeUnit.SECONDS.sleep(3);
                }
            }

            log.info("Saving link status updates to database...");
            transactionTemplate.executeWithoutResult(status -> {
                for (Post post : allPosts) {
                    String ownerEmail = post.getUser().getEmail();
                    boolean previouslyDead = post.isLinkDead();
                    boolean currentlyDead = trackingResults.getOrDefault(post.getProjectUrl(), false);
                    if (!previouslyDead && currentlyDead) {
                        try {
                            notificationService.sendNotification(
                                    post.getUser(), // sender
                                    post.getUser(), // recipient
                                    NotificationType.PROJECT_DEAD,
                                    "🚨 Alert: Your project '" + post.getTitle() + "' is unreachable!",
                                    post.getId()
                            );

                            if (ownerEmail != null && !ownerEmail.isBlank()) {
                                emailService.sendProjectDownAlert(ownerEmail, post.getTitle(), post.getProjectUrl());
                            }
                            log.warn("Sent project down notification for post ID: {}", post.getId());
                        } catch (Exception e) {
                            log.error("Could not send project down notification for post ID: {}", post.getId(), e);
                        }
                    }

                    if (previouslyDead && !currentlyDead) {
                        try {
                            notificationService.sendNotification(
                                    post.getUser(),
                                    post.getUser(),
                                    NotificationType.PROJECT_LIVE,
                                    "🔥 Great news! Your project '" + post.getTitle() + "' is back online and live!",
                                    post.getId()
                            );
                            if (ownerEmail != null && !ownerEmail.isBlank()) {
                                emailService.sendProjectUpAlert(ownerEmail, post.getTitle(), post.getProjectUrl());
                            }
                            log.info("Sent project up notification for post ID: {}", post.getId());
                        } catch (Exception e) {
                            log.error("Could not send project up notification for post ID: {}", post.getId(), e);
                        }
                    }
                    post.setLinkDead(currentlyDead);
                    post.setLastChecked(TimeConfig.nowIst());


                }
                postRepo.saveAll(allPosts);
            });

            log.info("Saved all link status updates successfully.");

        } catch (InterruptedException ie) {
            log.warn("Link check was interrupted: {}", ie.getMessage());
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.error("Failed to check project links", e);
        }
    }

    private void pingUrl(String link, Map<String, Boolean> results) {
        long startTime = System.nanoTime();

        try {
            UrlValidationResult validation = urlSecurityValidator.validate(link);
            if (!validation.isValid()) {
                results.put(link, true);
                log.warn("Link tracking skipped prohibited link: {}", validation.errorMessage());
                return;
            }

            boolean isUp = safeOutboundHttpService.ping(link);
            long durationNs = System.nanoTime() - startTime;
            double durationSec = durationNs / 1_000_000_000.0;

            if (isUp) {
                results.put(link, false);
                log.info("Link is up: {} (took {}s)", link, String.format("%.2f", durationSec));
            } else {
                results.put(link, true);
                log.info("Link returned down status: {}", link);
            }
        } catch (Exception err) {
            results.put(link, true);
            log.info("Link is unreachable: {} ({})", link, err.getMessage());
        }
    }
}