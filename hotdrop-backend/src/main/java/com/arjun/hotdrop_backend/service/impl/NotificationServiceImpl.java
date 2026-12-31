package com.arjun.hotdrop_backend.service.impl;

import com.arjun.hotdrop_backend.config.TimeConfig;
import com.arjun.hotdrop_backend.dto.NotificationResponseDto;
import com.arjun.hotdrop_backend.mapper.NotificationMapper;
import com.arjun.hotdrop_backend.entity.Notification;
import com.arjun.hotdrop_backend.entity.Post;
import com.arjun.hotdrop_backend.entity.User;
import com.arjun.hotdrop_backend.enums.NotificationType;
import com.arjun.hotdrop_backend.repository.NotificationRepo;
import com.arjun.hotdrop_backend.service.NotificationService;
import com.arjun.hotdrop_backend.utils.MaskUtils;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationServiceImpl implements NotificationService {
    private final NotificationRepo notificationRepo;
    private final SimpMessagingTemplate messagingTemplate;
    private final com.arjun.hotdrop_backend.repository.UserRepo userRepo;
    private final com.arjun.hotdrop_backend.repository.PostRepo postRepo;
    private final com.arjun.hotdrop_backend.mapper.NotificationMapper notificationMapper;

    @Transactional
    public void sendNotification(User sender, User recipient, NotificationType type, String message, UUID referenceId) {
        if (sender != null && recipient != null && sender.getId().equals(recipient.getId())
                && type != NotificationType.PROJECT_DEAD
                && type != NotificationType.PROJECT_LIVE) {
            log.info("Skipping notification because sender and recipient are the same ({}).", sender.getHotdropId());
            return;
        }

        log.info("Creating {} notification for user: {}", type, recipient != null ? recipient.getHotdropId() : "unknown");

        Notification notification = Notification.builder()
                .sender(sender)
                .recipient(recipient)
                .type(type)
                .message(message)
                .referenceId(referenceId)
                .isRead(false)
                .createdAt(TimeConfig.nowIst())
                .build();

        Notification saved = notificationRepo.save(notification);

        String postShareUrl = null;
        if (referenceId != null && (type == NotificationType.LIKE || type == NotificationType.COMMENT
                || type == NotificationType.PROJECT_DEAD || type == NotificationType.PROJECT_LIVE)) {
            postShareUrl = postRepo.findById(referenceId)
                    .map(Post::getShareUrl)
                    .orElse(null);
        }

        NotificationResponseDto payload = notificationMapper.toResponseDto(saved, postShareUrl);

        messagingTemplate.convertAndSendToUser(
                recipient.getHotdropId(),
                "/queue/notifications",
                payload
        );

        log.info("Sent notification to user: @{}", recipient.getHotdropId());
    }

    @Override
    public org.springframework.data.domain.Page<NotificationResponseDto> getUserNotifications(String hotdropId, org.springframework.data.domain.Pageable pageable) {
        log.info("Getting notifications for user: {}", MaskUtils.maskIdentifier(hotdropId));

        User user = userRepo.findByHotdropId(hotdropId)
                .or(() -> userRepo.findByEmail(hotdropId))
                .orElseThrow(() -> {
                    log.warn("Cannot get notifications: user not found for {}", MaskUtils.maskIdentifier(hotdropId));
                    return new RuntimeException("User not found: " + hotdropId);
                });

        org.springframework.data.domain.Page<NotificationResponseDto> result = notificationRepo.findByRecipientAndDismissedFalseOrderByCreatedAtDesc(user, pageable)
                .map(n -> {
                    String postShareUrl = null;
                    if (n.getReferenceId() != null && (n.getType() == NotificationType.LIKE || n.getType() == NotificationType.COMMENT
                            || n.getType() == NotificationType.PROJECT_DEAD || n.getType() == NotificationType.PROJECT_LIVE)) {
                        postShareUrl = postRepo.findById(n.getReferenceId())
                                .map(com.arjun.hotdrop_backend.entity.Post::getShareUrl)
                                .orElse(null);
                    }
                    return notificationMapper.toResponseDto(n, postShareUrl);
                });

        log.info("Loaded {} notifications for user: {}", result.getNumberOfElements(), MaskUtils.maskIdentifier(hotdropId));
        return result;
    }

    @Override
    public long getUnreadCount(String hotdropId) {
        log.info("Getting unread notification count for user: {}", MaskUtils.maskIdentifier(hotdropId));

        User user = userRepo.findByHotdropId(hotdropId)
                .or(() -> userRepo.findByEmail(hotdropId))
                .orElseThrow(() -> {
                    log.warn("Cannot get unread count: user not found for {}", MaskUtils.maskIdentifier(hotdropId));
                    return new RuntimeException("User not found: " + hotdropId);
                });

        long count = notificationRepo.countByRecipientAndIsReadFalseAndDismissedFalse(user);
        log.info("User {} has {} unread notifications.", MaskUtils.maskIdentifier(hotdropId), count);
        return count;
    }

    @Override
    @Transactional
    public void markAsRead(UUID notificationId, String hotdropId) {
        log.info("Marking notification {} as read for user: {}", notificationId, MaskUtils.maskIdentifier(hotdropId));

        Notification notification = notificationRepo.findById(notificationId)
                .orElseThrow(() -> {
                    log.warn("Cannot mark as read: notification {} was not found.", notificationId);
                    return new com.arjun.hotdrop_backend.error.ResourceNotFoundException("Notification not found");
                });

        if (!notification.getRecipient().getHotdropId().equalsIgnoreCase(hotdropId) &&
            !notification.getRecipient().getEmail().equalsIgnoreCase(hotdropId)) {
            log.warn("User {} cannot mark notification {} of another user.", MaskUtils.maskIdentifier(hotdropId), notificationId);
            throw new org.springframework.security.access.AccessDeniedException("Unauthorized to modify this notification");
        }

        notification.setRead(true);
        notificationRepo.save(notification);
        log.info("Marked notification {} as read for user: {}", notificationId, MaskUtils.maskIdentifier(hotdropId));
    }

    @Override
    @Transactional
    public void markAllAsRead(String hotdropId) {
        log.info("Marking all notifications as read for user: {}", MaskUtils.maskIdentifier(hotdropId));

        User user = userRepo.findByHotdropId(hotdropId)
                .or(() -> userRepo.findByEmail(hotdropId))
                .orElseThrow(() -> {
                    log.warn("Cannot mark all as read: user not found for {}", MaskUtils.maskIdentifier(hotdropId));
                    return new com.arjun.hotdrop_backend.error.ResourceNotFoundException("User not found: " + hotdropId);
                });

        org.springframework.data.domain.Page<Notification> page = notificationRepo.findByRecipientAndDismissedFalseOrderByCreatedAtDesc(user, org.springframework.data.domain.Pageable.unpaged());
        java.util.List<Notification> unread = page.getContent().stream()
                .filter(n -> !n.isRead())
                .toList();

        unread.forEach(n -> n.setRead(true));
        notificationRepo.saveAll(unread);
        log.info("Marked {} notifications as read for user: {}", unread.size(), MaskUtils.maskIdentifier(hotdropId));
    }

    @Override
    @Transactional
    public void dismissNotification(UUID notificationId, String hotdropId) {
        log.info("Dismissing notification {} for user: {}", notificationId, MaskUtils.maskIdentifier(hotdropId));

        Notification notification = notificationRepo.findById(notificationId)
                .orElseThrow(() -> {
                    log.warn("Cannot dismiss: notification {} was not found.", notificationId);
                    return new com.arjun.hotdrop_backend.error.ResourceNotFoundException("Notification not found");
                });

        if (!notification.getRecipient().getHotdropId().equalsIgnoreCase(hotdropId) &&
            !notification.getRecipient().getEmail().equalsIgnoreCase(hotdropId)) {
            log.warn("User {} cannot dismiss notification {} of another user.", MaskUtils.maskIdentifier(hotdropId), notificationId);
            throw new org.springframework.security.access.AccessDeniedException("Unauthorized to dismiss this notification");
        }

        notification.setDismissed(true);
        notification.setRead(true);
        notificationRepo.save(notification);
        log.info("Dismissed notification {} for user: {}", notificationId, MaskUtils.maskIdentifier(hotdropId));
    }

    @Override
    @Transactional
    public void dismissAllNotifications(String hotdropId) {
        log.info("Dismissing all notifications for user: {}", MaskUtils.maskIdentifier(hotdropId));

        User user = userRepo.findByHotdropId(hotdropId)
                .or(() -> userRepo.findByEmail(hotdropId))
                .orElseThrow(() -> {
                    log.warn("Cannot dismiss all: user not found for {}", MaskUtils.maskIdentifier(hotdropId));
                    return new com.arjun.hotdrop_backend.error.ResourceNotFoundException("User not found: " + hotdropId);
                });

        org.springframework.data.domain.Page<Notification> page = notificationRepo.findByRecipientAndDismissedFalseOrderByCreatedAtDesc(user, org.springframework.data.domain.Pageable.unpaged());
        java.util.List<Notification> activeNotifications = page.getContent();

        activeNotifications.forEach(n -> {
            n.setDismissed(true);
            n.setRead(true);
        });
        notificationRepo.saveAll(activeNotifications);
        log.info("Dismissed all {} notifications for user: {}", activeNotifications.size(), MaskUtils.maskIdentifier(hotdropId));
    }
}


