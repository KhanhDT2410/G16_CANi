package com.cani.repository;

import com.cani.entity.Notification;
import com.cani.entity.enums.NotificationType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
public interface NotificationRepository extends JpaRepository<Notification, UUID> {

    List<Notification> findByUser_UserIdOrderByCreatedAtDesc(UUID userId);

    Page<Notification> findByUser_UserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

    long countByUser_UserIdAndIsReadFalse(UUID userId);

    long countByUser_UserIdAndIsReadFalseAndTypeNot(UUID userId, NotificationType excludedType);

    @Query("""
            SELECT COUNT(n) FROM Notification n
            WHERE n.user.userId = :userId
              AND n.isRead = false
              AND (
                CAST(n.type AS string) <> 'PROPOSAL'
                OR NOT EXISTS (
                  SELECT 1 FROM Worker w
                  WHERE w.user.userId = :userId AND (w.isOnline = false OR w.isOnline IS NULL)
                )
              )
            """)
    long countVisibleUnreadByUserId(@Param("userId") UUID userId);

    @Modifying
    @Query("UPDATE Notification n SET n.isRead = true WHERE n.user.userId = :userId")
    void markAllAsRead(@Param("userId") UUID userId);

    @Modifying
    @Query("UPDATE Notification n SET n.isRead = true WHERE n.notificationId = :id AND n.user.userId = :userId")
    int markAsRead(@Param("id") UUID id, @Param("userId") UUID userId);

    @Modifying
    @Query("DELETE FROM Notification n WHERE n.createdAt < :cutoff")
    int deleteOlderThan(@Param("cutoff") Instant cutoff);
}
