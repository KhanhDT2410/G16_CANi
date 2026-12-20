package com.cani.repository;

import com.cani.entity.AuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface AuditLogRepository extends JpaRepository<AuditLog, UUID> {

    List<AuditLog> findTop10ByOrderByCreatedAtDesc();

    Page<AuditLog> findAllByOrderByCreatedAtDesc(Pageable pageable);

    List<AuditLog> findTop100ByEntityTypeOrderByCreatedAtDesc(String entityType);

    Optional<AuditLog> findTopByEntityTypeAndEntityIdAndActionOrderByCreatedAtDesc(
            String entityType,
            UUID entityId,
            String action
    );

    @Query("SELECT a "
            + "FROM AuditLog a "
            + "WHERE (a.entityId = :userId OR a.userId = :userId) "
            + "AND a.action LIKE %:actionPattern% "
            + "AND a.createdAt >= :since "
            + "ORDER BY a.createdAt DESC")
    List<AuditLog> findViolationsByUserId(
            @Param("userId") UUID userId,
            @Param("actionPattern") String actionPattern,
            @Param("since") Instant since
    );
}
