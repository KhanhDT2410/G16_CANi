package com.cani.repository;

import com.cani.entity.ShiftAssignment;
import com.cani.entity.enums.AssignmentStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ShiftAssignmentRepository extends JpaRepository<ShiftAssignment, UUID> {
    boolean existsByWorker_User_UserIdAndShift_Event_EventOrganizer_User_UserId(UUID workerUserId, UUID eoUserId);

    @Query("""
            SELECT sa.checklistProgress FROM ShiftAssignment sa
            WHERE sa.shift.event.eventOrganizer.user.userId = :eoUserId
              AND sa.checklistProgress IS NOT NULL
            """)
    List<String> findNonNullChecklistProgressByEoUserId(@Param("eoUserId") UUID eoUserId);

    default boolean existsEoAssignmentWithChecklistEvidence(String ref, UUID eoUserId) {
        if (ref == null || ref.isBlank() || eoUserId == null) {
            return false;
        }
        List<String> entries = findNonNullChecklistProgressByEoUserId(eoUserId);
        if (entries == null || entries.isEmpty()) {
            return false;
        }
        for (String progress : entries) {
            if (progress != null && progress.contains(ref)) {
                return true;
            }
        }
        return false;
    }
    interface ShiftAssignmentCountProjection {
        UUID getShiftId();
        long getTotalCount();
        long getConfirmedCount();
        long getCheckedInCount();
    }

    interface WorkerLastActivityProjection {
        UUID getWorkerId();
        Instant getLastActivity();
    }

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT sa FROM ShiftAssignment sa WHERE sa.assignmentId = :assignmentId")
    Optional<ShiftAssignment> findByIdForUpdate(@Param("assignmentId") UUID assignmentId);

    @EntityGraph(attributePaths = {"worker", "worker.user", "shift"})
    List<ShiftAssignment> findByShift_ShiftId(UUID shiftId);

    @EntityGraph(attributePaths = {"worker", "worker.user", "shift"})
    List<ShiftAssignment> findByShift_ShiftIdIn(Collection<UUID> shiftIds);

    List<ShiftAssignment> findByGroupId(UUID groupId);

    @EntityGraph(attributePaths = {
            "worker",
            "worker.user",
            "shift",
            "shift.event",
            "shift.event.eventOrganizer",
            "shift.event.eventOrganizer.user"
    })
    List<ShiftAssignment> findByWorker_WorkerIdOrderByCreatedAtDesc(UUID workerId);

    @EntityGraph(attributePaths = {
            "worker",
            "worker.user",
            "shift",
            "shift.event",
            "shift.event.eventOrganizer",
            "shift.event.eventOrganizer.user"
    })
    Optional<ShiftAssignment> findWithDetailsByAssignmentId(UUID assignmentId);

    @EntityGraph(attributePaths = {
            "worker",
            "worker.user",
            "shift",
            "shift.event",
            "shift.event.eventOrganizer",
            "shift.event.eventOrganizer.user"
    })
    List<ShiftAssignment> findByAssignmentIdIn(Collection<UUID> assignmentIds);

    @EntityGraph(attributePaths = {"shift"})
    List<ShiftAssignment> findByWorker_WorkerIdAndStatusIn(UUID workerId, List<AssignmentStatus> statuses);

    Optional<ShiftAssignment> findByShift_ShiftIdAndWorker_WorkerId(UUID shiftId, UUID workerId);

    boolean existsByShift_ShiftId(UUID shiftId);

    boolean existsByWorker_WorkerId(UUID workerId);

    long countByShift_ShiftIdAndStatusIn(UUID shiftId, List<AssignmentStatus> statuses);

    boolean existsByShift_ShiftIdAndWorker_WorkerId(UUID shiftId, UUID workerId);

    boolean existsByShift_ShiftIdAndWorker_WorkerIdAndStatusIn(
            UUID shiftId,
            UUID workerId,
            Collection<AssignmentStatus> statuses
    );

    @Query("SELECT sa.shift.shiftId FROM ShiftAssignment sa WHERE sa.worker.workerId = :workerId")
    List<UUID> findShiftIdsByWorkerId(@Param("workerId") UUID workerId);

    @Query(value = "SELECT sa.shift_id AS shiftId, " +
                   "COUNT(*) AS totalCount, " +
                   "COUNT(CASE WHEN CAST(sa.status AS VARCHAR) IN (:validStatuses) THEN sa.assignment_id END) AS confirmedCount, " +
                   "COUNT(CASE WHEN CAST(sa.status AS VARCHAR) = 'CHECKED_IN' THEN sa.assignment_id END) AS checkedInCount " +
                   "FROM shift_assignments sa " +
                   "WHERE sa.shift_id IN (:shiftIds) " +
                   "GROUP BY sa.shift_id",
           nativeQuery = true)
    List<ShiftAssignmentCountProjection> countAssignmentsByShiftIdsNative(
            @Param("shiftIds") Collection<UUID> shiftIds,
            @Param("validStatuses") Collection<String> validStatuses
    );

    default List<ShiftAssignmentCountProjection> countAssignmentsByShiftIds(
            Collection<UUID> shiftIds,
            Collection<AssignmentStatus> validStatuses
    ) {
        if (shiftIds == null || shiftIds.isEmpty()) {
            return List.of();
        }
        List<String> statusNames = validStatuses == null
                ? List.of()
                : validStatuses.stream().filter(Objects::nonNull).map(Enum::name).toList();
        return countAssignmentsByShiftIdsNative(
                shiftIds,
                statusNames.isEmpty() ? List.of("__NONE__") : statusNames
        );
    }

    @Query(value = "SELECT sa FROM ShiftAssignment sa " +
                   "JOIN FETCH sa.shift s " +
                   "LEFT JOIN FETCH s.event e " +
                   "WHERE sa.worker.workerId = :workerId " +
                   "AND (:status IS NULL OR sa.status = :status) " +
                   "AND sa.status IN :historyStatuses",
           countQuery = "SELECT COUNT(sa) FROM ShiftAssignment sa " +
                        "WHERE sa.worker.workerId = :workerId " +
                        "AND (:status IS NULL OR sa.status = :status) " +
                        "AND sa.status IN :historyStatuses")
    Page<ShiftAssignment> findHistoryAssignments(
            @Param("workerId") UUID workerId,
            @Param("status") AssignmentStatus status,
            @Param("historyStatuses") List<AssignmentStatus> historyStatuses,
            Pageable pageable
    );

    @Query("SELECT sa "
            + "FROM ShiftAssignment sa "
            + "JOIN sa.shift s "
            + "WHERE sa.worker.workerId = :workerId "
            + "AND sa.status IN :activeStatuses "
            + "AND s.startTime < :endTime "
            + "AND s.endTime > :startTime")
    List<ShiftAssignment> findConflictingAssignments(
            @Param("workerId") UUID workerId,
            @Param("startTime") Instant startTime,
            @Param("endTime") Instant endTime,
            @Param("activeStatuses") List<AssignmentStatus> activeStatuses
    );

    @Query("SELECT sa "
            + "FROM ShiftAssignment sa "
            + "JOIN sa.shift s "
            + "WHERE sa.worker.workerId IN :workerIds "
            + "AND sa.status IN :activeStatuses "
            + "AND s.startTime < :endTime "
            + "AND s.endTime > :startTime")
    List<ShiftAssignment> findConflictingAssignmentsForWorkers(
            @Param("workerIds") Collection<UUID> workerIds,
            @Param("startTime") Instant startTime,
            @Param("endTime") Instant endTime,
            @Param("activeStatuses") List<AssignmentStatus> activeStatuses
    );

    @Query("SELECT sa.worker.workerId AS workerId, MAX(COALESCE(s.endTime, sa.createdAt)) AS lastActivity " +
           "FROM ShiftAssignment sa LEFT JOIN sa.shift s " +
           "WHERE sa.worker.workerId IN :workerIds GROUP BY sa.worker.workerId")
    List<WorkerLastActivityProjection> findLastActivityByWorkerIds(@Param("workerIds") Collection<UUID> workerIds);

    @Query("SELECT sa FROM ShiftAssignment sa " +
           "JOIN FETCH sa.shift s " +
           "LEFT JOIN FETCH s.event e " +
           "JOIN FETCH sa.worker w " +
           "JOIN FETCH w.user u " +
           "WHERE sa.status = :status " +
           "ORDER BY s.startTime DESC")
    List<ShiftAssignment> findAllWithDetailsByStatus(@Param("status") AssignmentStatus status);

    @Query("SELECT sa FROM ShiftAssignment sa " +
           "JOIN FETCH sa.shift s " +
           "JOIN FETCH sa.worker w " +
           "JOIN FETCH w.user u " +
           "WHERE sa.status = :status " +
           "AND s.startTime <= :thresholdTime")
    List<ShiftAssignment> findPotentialNoShows(
            @Param("status") AssignmentStatus status,
            @Param("thresholdTime") Instant thresholdTime
    );

    // shortcut: dùng updatedAt của ShiftAssignment để xác định thời điểm no-show trong 20 phút qua;
    // nâng cấp thêm trường noShowAt riêng khi có yêu cầu audit sâu hơn.
    @Query("SELECT DISTINCT sa.worker.workerId "
            + "FROM ShiftAssignment sa "
            + "WHERE sa.status = :status "
            + "AND sa.updatedAt >= :since")
    List<UUID> findWorkerIdsByStatusAndUpdatedAtAfter(
            @Param("status") AssignmentStatus status,
            @Param("since") Instant since
    );

    @Query("SELECT sa FROM ShiftAssignment sa " +
           "JOIN FETCH sa.worker w " +
           "JOIN FETCH w.user u " +
           "JOIN FETCH sa.shift s " +
           "JOIN FETCH s.event e " +
           "WHERE e.eventOrganizer.eoId = :eoId " +
           "AND sa.status IN :statuses " +
           "ORDER BY sa.createdAt DESC")
    List<ShiftAssignment> findCollaboratedWorkersByEoId(
            @Param("eoId") UUID eoId,
            @Param("statuses") List<AssignmentStatus> statuses
    );

    @Query("SELECT sa FROM ShiftAssignment sa " +
           "JOIN FETCH sa.worker w " +
           "LEFT JOIN FETCH w.user wu " +
           "JOIN FETCH sa.shift s " +
           "JOIN FETCH s.event e " +
           "JOIN FETCH e.eventOrganizer eo " +
           "LEFT JOIN FETCH eo.user eu " +
           "WHERE eo.eoId = :eoId " +
           "ORDER BY s.startTime DESC")
    List<ShiftAssignment> findAllWithDetailsByEoId(@Param("eoId") UUID eoId);

    @Query("SELECT sa FROM ShiftAssignment sa " +
           "JOIN FETCH sa.worker w " +
           "LEFT JOIN FETCH w.user wu " +
           "JOIN FETCH sa.shift s " +
           "JOIN FETCH s.event e " +
           "JOIN FETCH e.eventOrganizer eo " +
           "LEFT JOIN FETCH eo.user eu " +
           "WHERE w.workerId = :workerId " +
           "ORDER BY s.startTime DESC")
    List<ShiftAssignment> findAllWithDetailsByWorkerId(@Param("workerId") UUID workerId);

    /**
     * Tìm các phân công đã COMPLETED (Worker đã check-out) nhưng EO chưa xác nhận công
     * và chưa được cộng SP_experience để quét tự động ghi nhận SP sau grace period (24h).
     */
    @Query("SELECT sa FROM ShiftAssignment sa " +
           "JOIN FETCH sa.worker w " +
           "LEFT JOIN FETCH w.user wu " +
           "JOIN FETCH sa.shift s " +
           "LEFT JOIN FETCH s.event e " +
           "WHERE CAST(sa.status AS string) = 'COMPLETED' " +
           "AND (sa.eoConfirmed = false OR sa.eoConfirmed IS NULL) " +
           "AND (sa.spExperienceAwarded = false OR sa.spExperienceAwarded IS NULL)")
    List<ShiftAssignment> findCompletedPendingSpAutoConfirm();
}
