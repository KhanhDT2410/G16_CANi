package com.cani.service;

import com.cani.dto.notification.NotificationResponseDto;
import com.cani.entity.Notification;
import com.cani.entity.User;
import com.cani.entity.Worker;
import com.cani.entity.enums.NotificationType;
import com.cani.entity.enums.UserRole;
import com.cani.entity.enums.UserStatus;
import com.cani.repository.NotificationRepository;
import com.cani.repository.UserRepository;
import com.cani.repository.WorkerRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final FcmService fcmService;
    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private WorkerRepository workerRepository;

    private boolean isWorkerJobReceivingDisabled(UUID userId) {
        if (workerRepository == null || userId == null) {
            return false;
        }
        return workerRepository.findByUser_UserId(userId)
                .map(w -> !Boolean.TRUE.equals(w.getIsOnline()))
                .orElse(false);
    }

    private boolean shouldSuppressForOfflineWorker(UUID userId, NotificationType type) {
        return type == NotificationType.PROPOSAL && isWorkerJobReceivingDisabled(userId);
    }

    /**
     * Tạo thông báo lưu vào Database (In-App) và đồng thời bắn Push Notification (FCM) đến điện thoại
     */
    @Transactional
    public Notification createAndSend(
            UUID targetUserId,
            String title,
            String body,
            NotificationType type,
            String referenceType,
            UUID referenceId,
            Map<String, String> dataPayload
    ) {
        if (shouldSuppressForOfflineWorker(targetUserId, type)) {
            log.debug(
                    "[NotificationService] Bỏ qua thông báo nhận việc {} vì Worker {} đang tắt Nhận việc.",
                    type,
                    targetUserId
            );
            return null;
        }

        User user = userRepository.findById(targetUserId)
                .orElseThrow(() -> new com.cani.exception.ResourceNotFoundException(
                        "Người dùng",
                        "id",
                        targetUserId
                ));

        // Chuẩn hóa JSON hợp lệ cho cột PostgreSQL jsonb
        String jsonData = null;
        if (dataPayload != null) {
            try {
                jsonData = objectMapper.writeValueAsString(dataPayload);
            } catch (Exception ex) {
                log.warn("[NotificationService] Không thể chuyển đổi dataPayload sang JSON: {}", ex.getMessage());
                jsonData = "{}";
            }
        }

        // 1. Lưu vào Database (Kênh In-App Notification vĩnh viễn)
        Notification notification = Notification.builder()
                .user(user)
                .title(title)
                .body(body)
                .type(type)
                .referenceType(referenceType)
                .referenceId(referenceId)
                .isRead(false)
                .data(jsonData)
                .build();

        Notification saved = notificationRepository.save(notification);
        log.info("[NotificationService] In-App Notification saved for user {}: {}", targetUserId, title);

        Map<String, String> fcmData = dataPayload != null
                ? new java.util.HashMap<>(dataPayload)
                : new java.util.HashMap<>();
        if (saved != null && saved.getNotificationId() != null) {
            fcmData.putIfAbsent("notificationId", saved.getNotificationId().toString());
        }

        // 2. Bắn Push Notification qua Firebase (Kênh tức thời - Lockscreen) sau khi transaction commit
        dispatchPushAfterCommit(targetUserId, title, body, fcmData);

        return saved;
    }

    /**
     * Gửi thông báo đến 1 User (Lưu DB In-App và bắn FCM)
     */
    @Transactional
    public Notification sendNotification(
            User user,
            String title,
            String body,
            NotificationType type,
            String refType,
            UUID refId
    ) {
        if (user == null) {
            log.warn("Bỏ qua gửi notification vì user null [title={}]", title);
            return null;
        }
        if (shouldSuppressForOfflineWorker(user.getUserId(), type)) {
            log.debug(
                    "[NotificationService] Bỏ qua gửi thông báo nhận việc {} vì Worker {} đang tắt Nhận việc.",
                    type,
                    user.getUserId()
            );
            return null;
        }
        try {
            Notification notification = Notification.builder()
                    .user(user)
                    .title(title)
                    .body(body)
                    .type(type)
                    .referenceType(refType)
                    .referenceId(refId)
                    .isRead(false)
                    .build();

            Notification saved = notificationRepository.save(notification);
            log.info("[NotificationService] In-App Notification saved for user {}: {}", user.getUserId(), title);

            dispatchPushAfterCommit(user.getUserId(), title, body, null);

            return saved;
        } catch (Exception e) {
            log.error("Lỗi khi lưu thông báo cho user {}: {}", user.getUserId(), e.getMessage(), e);
            return null;
        }
    }

    private void dispatchPushAfterCommit(UUID userId, String title, String body, Map<String, String> data) {
        if (fcmService == null || userId == null) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    try {
                        fcmService.sendPushToUser(userId, title, body, data);
                    } catch (Exception ex) {
                        log.warn("Lỗi khi gửi FCM push sau commit cho user {}: {}", userId, ex.getMessage());
                    }
                }
            });
        } else {
            try {
                fcmService.sendPushToUser(userId, title, body, data);
            } catch (Exception ex) {
                log.warn("Lỗi khi gửi FCM push cho user {}: {}", userId, ex.getMessage());
            }
        }
    }

    /**
     * Gửi thông báo đến User theo UUID
     */
    @Transactional
    public Notification sendNotification(
            UUID userId,
            String title,
            String body,
            NotificationType type,
            String refType,
            UUID refId
    ) {
        if (userId == null) {
            return null;
        }
        return userRepository.findById(userId)
                .map(user -> sendNotification(user, title, body, type, refType, refId))
                .orElse(null);
    }

    /**
     * Gửi thông báo đến tất cả User thuộc một Role cụ thể đang ACTIVE
     */
    @Transactional
    public void notifyRole(
            UserRole role,
            String title,
            String body,
            NotificationType type,
            String refType,
            UUID refId
    ) {
        try {
            List<User> targetUsers = userRepository.findByRoleAndStatus(role, UserStatus.ACTIVE);
            if (targetUsers == null || targetUsers.isEmpty()) {
                return;
            }
            List<Notification> batch = targetUsers.stream()
                    .filter(u -> u != null && (type != NotificationType.PROPOSAL || !isWorkerJobReceivingDisabled(u.getUserId())))
                    .map(u -> Notification.builder()
                            .user(u)
                            .title(title)
                            .body(body)
                            .type(type)
                            .referenceType(refType)
                            .referenceId(refId)
                            .isRead(false)
                            .build())
                    .toList();
            if (!batch.isEmpty()) {
                notificationRepository.saveAll(batch);
                for (Notification n : batch) {
                    dispatchPushAfterCommit(n.getUser().getUserId(), title, body, null);
                }
            }
        } catch (Exception e) {
            log.error("Lỗi khi gửi thông báo đến nhóm role {}: {}", role, e.getMessage(), e);
        }
    }

    @Transactional(readOnly = true)
    public List<NotificationResponseDto> getMyNotifications(UUID userId) {
        return getMyNotifications(userId, null);
    }

    @Transactional(readOnly = true)
    public List<NotificationResponseDto> getMyNotifications(UUID userId, Integer limit) {
        List<Notification> rows = (limit != null && limit > 0)
                ? notificationRepository.findByUser_UserIdOrderByCreatedAtDesc(
                        userId,
                        org.springframework.data.domain.PageRequest.of(0, Math.min(limit, 200))
                ).getContent()
                : notificationRepository.findByUser_UserIdOrderByCreatedAtDesc(userId);
        Instant retentionCutoff = Instant.now().minus(14, java.time.temporal.ChronoUnit.DAYS);
        boolean hasProposal = rows.stream().anyMatch(n -> n.getType() == NotificationType.PROPOSAL);
        boolean hideProposals = hasProposal && isWorkerJobReceivingDisabled(userId);
        return rows.stream()
                .filter(n -> n.getCreatedAt() == null || !n.getCreatedAt().isBefore(retentionCutoff))
                .filter(n -> !hideProposals || n.getType() != NotificationType.PROPOSAL)
                .map(this::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public long getUnreadCount(UUID userId) {
        return notificationRepository.countVisibleUnreadByUserId(userId);
    }

    @Transactional
    public void markAsRead(UUID userId, UUID notificationId) {
        int updated = notificationRepository.markAsRead(notificationId, userId);
        if (updated == 0) {
            Notification existing = notificationRepository.findById(notificationId)
                    .orElseThrow(() -> new com.cani.exception.ResourceNotFoundException(
                            "Thông báo", "id", notificationId));
            if (existing.getUser() == null || !userId.equals(existing.getUser().getUserId())) {
                throw new org.springframework.security.access.AccessDeniedException(
                        "Bạn không có quyền đánh dấu thông báo của người khác");
            }
        }
    }

    @Transactional
    public void markAllAsRead(UUID userId) {
        notificationRepository.markAllAsRead(userId);
    }

    /**
     * Tự động xóa các thông báo cũ hơn 14 ngày (chạy lúc 03:00 sáng mỗi ngày).
     */
    @org.springframework.scheduling.annotation.Scheduled(cron = "0 0 3 * * *")
    @Transactional
    public void cleanupExpiredNotifications() {
        Instant cutoff = Instant.now().minus(14, java.time.temporal.ChronoUnit.DAYS);
        int deleted = notificationRepository.deleteOlderThan(cutoff);
        if (deleted > 0) {
            log.info("Đã tự động xóa {} thông báo cũ hơn 14 ngày (trước {})", deleted, cutoff);
        }
    }

    private NotificationResponseDto toDto(Notification n) {
        return NotificationResponseDto.builder()
                .notificationId(n.getNotificationId())
                .title(n.getTitle())
                .body(n.getBody())
                .type(n.getType())
                .isRead(n.getIsRead())
                .referenceType(n.getReferenceType())
                .referenceId(n.getReferenceId())
                .data(n.getData())
                .createdAt(n.getCreatedAt())
                .build();
    }
}
