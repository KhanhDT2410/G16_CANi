package com.cani.repository;

import com.cani.entity.Shift;
import com.cani.entity.enums.ShiftStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ShiftRepository extends JpaRepository<Shift, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Shift s WHERE s.shiftId = :shiftId")
    Optional<Shift> findByIdForUpdate(@Param("shiftId") UUID shiftId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Shift s WHERE s.event.eventId = :eventId ORDER BY s.shiftId ASC")
    List<Shift> findAllForUpdateByEventId(@Param("eventId") UUID eventId);

    @EntityGraph(attributePaths = {"event", "event.eventOrganizer", "event.eventOrganizer.user"})
    Optional<Shift> findWithEventDetailsByShiftId(UUID shiftId);

    @EntityGraph(attributePaths = {"event", "event.eventOrganizer", "event.eventOrganizer.user"})
    @Query(value = "SELECT s FROM Shift s ORDER BY COALESCE(s.startTime, s.createdAt) DESC",
               countQuery = "SELECT COUNT(s) FROM Shift s")
    Page<Shift> findAllPageWithEventDetails(Pageable pageable);

    @EntityGraph(attributePaths = {"event", "event.eventOrganizer", "event.eventOrganizer.user"})
    @Query("SELECT s FROM Shift s ORDER BY COALESCE(s.startTime, s.createdAt) DESC")
    List<Shift> findAllWithEventDetails();

    List<Shift> findByEvent_EventId(UUID eventId);

    List<Shift> findByEvent_EventIdIn(Collection<UUID> eventIds);

    List<Shift> findByEvent_EventIdAndStatus(UUID eventId, ShiftStatus status);

    List<Shift> findByEvent_EventIdAndStatusNot(UUID eventId, ShiftStatus status);

    List<Shift> findByStatus(ShiftStatus status);

    long countByStatus(ShiftStatus status);

    @Query("SELECT s FROM Shift s " +
            "LEFT JOIN FETCH s.event e " +
            "LEFT JOIN FETCH e.eventOrganizer eo " +
            "LEFT JOIN FETCH eo.user " +
            "WHERE s.status IS NOT NULL AND s.status NOT IN :excludedStatuses")
    List<Shift> findByStatusNotInWithEvent(@Param("excludedStatuses") Collection<ShiftStatus> excludedStatuses);

    @Query("SELECT s FROM Shift s " +
            "LEFT JOIN FETCH s.event e " +
            "LEFT JOIN FETCH e.eventOrganizer eo " +
            "LEFT JOIN FETCH eo.user " +
            "WHERE (s.status = :activeStatus " +
            "       OR (s.status = :inProgressStatus AND s.emergency = true)) " +
            "AND (s.endTime IS NULL OR s.endTime >= :now)")

    List<Shift> findNearbyCandidateShifts(
            @Param("now") Instant now,
            @Param("activeStatus") ShiftStatus activeStatus,
            @Param("inProgressStatus") ShiftStatus inProgressStatus);

    default List<Shift> findNearbyCandidateShifts(Instant now) {
        return findNearbyCandidateShifts(now, ShiftStatus.ACTIVE, ShiftStatus.IN_PROGRESS);
    }

    @Query("SELECT s.hourlyWage "
            + "FROM Shift s "
            + "WHERE LOWER(TRIM(s.jobType)) = LOWER(TRIM(:jobType)) "
            + "AND s.status <> :cancelledStatus "
            + "AND s.hourlyWage IS NOT NULL")
    List<java.math.BigDecimal> findHourlyWagesByJobTypeExcludingStatus(
            @Param("jobType") String jobType,
            @Param("cancelledStatus") ShiftStatus cancelledStatus
    );

    @Query("SELECT s.hourlyWage "
            + "FROM Shift s "
            + "WHERE LOWER(TRIM(s.jobType)) = LOWER(TRIM(:jobType)) "
            + "AND s.status <> :cancelledStatus "
            + "AND s.hourlyWage IS NOT NULL "
            + "AND s.createdAt >= :since")
    List<java.math.BigDecimal> findRecentHourlyWagesByJobTypeExcludingStatus(
            @Param("jobType") String jobType,
            @Param("cancelledStatus") ShiftStatus cancelledStatus,
            @Param("since") Instant since
    );

    @Modifying
    @Query("UPDATE Shift s "
            + "SET s.confirmedWorkers = s.confirmedWorkers + 1, "
            + "s.remainingWorkers = CASE WHEN (s.remainingWorkers > 0) "
            + "THEN s.remainingWorkers - 1 ELSE 0 END, "
            + "s.status = CASE WHEN (s.confirmedWorkers + 1 >= s.requiredWorkers "
            + "AND s.status = :activeStatus) THEN :fullStatus ELSE s.status END, "
            + "s.emergency = CASE WHEN (s.confirmedWorkers + 1 >= s.requiredWorkers) "
            + "THEN false ELSE s.emergency END, "
            + "s.understaffedAlertSent = CASE WHEN (s.confirmedWorkers + 1 >= s.requiredWorkers) "
            + "THEN false ELSE s.understaffedAlertSent END "
            + "WHERE s.shiftId = :shiftId "
            + "AND s.status IN :eligibleStatuses "
            + "AND s.confirmedWorkers < s.requiredWorkers")
    int incrementConfirmedWorkersAtomic(
            @Param("shiftId") UUID shiftId,
            @Param("eligibleStatuses") List<ShiftStatus> eligibleStatuses,
            @Param("activeStatus") ShiftStatus activeStatus,
            @Param("fullStatus") ShiftStatus fullStatus
    );

    default int incrementConfirmedWorkersAtomic(UUID shiftId) {
        return incrementConfirmedWorkersAtomic(
                shiftId,
                List.of(ShiftStatus.ACTIVE, ShiftStatus.IN_PROGRESS),
                ShiftStatus.ACTIVE,
                ShiftStatus.FULLY_STAFFED
        );
    }

    @Modifying
    @Query("UPDATE Shift s "
            + "SET s.confirmedWorkers = CASE WHEN (s.confirmedWorkers > 0) "
            + "THEN s.confirmedWorkers - 1 ELSE 0 END, "
            + "s.remainingWorkers = s.remainingWorkers + 1, "
            + "s.status = CASE WHEN (s.status = :fullStatus) THEN :activeStatus ELSE s.status END "
            + "WHERE s.shiftId = :shiftId")
    int decrementConfirmedWorkersAtomic(
            @Param("shiftId") UUID shiftId,
            @Param("activeStatus") ShiftStatus activeStatus,
            @Param("fullStatus") ShiftStatus fullStatus
    );

    default int decrementConfirmedWorkersAtomic(UUID shiftId) {
        return decrementConfirmedWorkersAtomic(shiftId, ShiftStatus.ACTIVE, ShiftStatus.FULLY_STAFFED);
    }

    @Modifying
    @Query("UPDATE Shift s "
            + "SET s.confirmedWorkers = s.confirmedWorkers + :n, "
            + "s.remainingWorkers = CASE WHEN (s.remainingWorkers >= :n) "
            + "THEN s.remainingWorkers - :n ELSE 0 END, "
            + "s.status = CASE WHEN (s.confirmedWorkers + :n >= s.requiredWorkers "
            + "AND s.status = :activeStatus) THEN :fullStatus ELSE s.status END, "
            + "s.emergency = CASE WHEN (s.confirmedWorkers + :n >= s.requiredWorkers) "
            + "THEN false ELSE s.emergency END, "
            + "s.understaffedAlertSent = CASE WHEN (s.confirmedWorkers + :n >= s.requiredWorkers) "
            + "THEN false ELSE s.understaffedAlertSent END "
            + "WHERE s.shiftId = :shiftId "
            + "AND s.status IN :eligibleStatuses "
            + "AND s.confirmedWorkers + :n <= s.requiredWorkers")
    int incrementConfirmedWorkersAtomicBy(
            @Param("shiftId") UUID shiftId,
            @Param("n") int n,
            @Param("eligibleStatuses") List<ShiftStatus> eligibleStatuses,
            @Param("activeStatus") ShiftStatus activeStatus,
            @Param("fullStatus") ShiftStatus fullStatus
    );

    default int incrementConfirmedWorkersAtomicBy(UUID shiftId, int n) {
        return incrementConfirmedWorkersAtomicBy(
                shiftId,
                n,
                List.of(ShiftStatus.ACTIVE, ShiftStatus.IN_PROGRESS),
                ShiftStatus.ACTIVE,
                ShiftStatus.FULLY_STAFFED
        );
    }

    @Query(
            value = "SELECT s.* FROM shifts s "
                    + "JOIN events e ON e.id = s.event_id "
                    + "JOIN event_organizers eo ON eo.id = e.eo_id "
                    + "JOIN users u ON u.id = eo.user_id "
                    + "WHERE s.wage_review IS NOT NULL "
                    + "AND e.deleted_at IS NULL "
                    + "AND s.status <> 'CANCELLED' "
                    + "AND (:status IS NULL OR s.wage_review ->> 'status' = :status) "
                    + "AND (:keyword IS NULL OR ("
                    + "LOWER(e.name) LIKE LOWER(CONCAT('%', :keyword, '%')) "
                    + "OR LOWER(s.job_type) LIKE LOWER(CONCAT('%', :keyword, '%')) "
                    + "OR LOWER(u.full_name) LIKE LOWER(CONCAT('%', :keyword, '%')) "
                    + "OR LOWER(COALESCE(eo.company_name, '')) LIKE LOWER(CONCAT('%', :keyword, '%'))"
                    + ")) "
                    + "ORDER BY COALESCE(s.wage_review ->> 'requestedAt', CAST(s.updated_at AS TEXT)) DESC",
            countQuery = "SELECT COUNT(*) FROM shifts s "
                    + "JOIN events e ON e.id = s.event_id "
                    + "JOIN event_organizers eo ON eo.id = e.eo_id "
                    + "JOIN users u ON u.id = eo.user_id "
                    + "WHERE s.wage_review IS NOT NULL "
                    + "AND e.deleted_at IS NULL "
                    + "AND s.status <> 'CANCELLED' "
                    + "AND (:status IS NULL OR s.wage_review ->> 'status' = :status) "
                    + "AND (:keyword IS NULL OR ("
                    + "LOWER(e.name) LIKE LOWER(CONCAT('%', :keyword, '%')) "
                    + "OR LOWER(s.job_type) LIKE LOWER(CONCAT('%', :keyword, '%')) "
                    + "OR LOWER(u.full_name) LIKE LOWER(CONCAT('%', :keyword, '%')) "
                    + "OR LOWER(COALESCE(eo.company_name, '')) LIKE LOWER(CONCAT('%', :keyword, '%'))"
                    + "))",
            nativeQuery = true
    )
    Page<Shift> findWageReviewsPage(
            @Param("status") String status,
            @Param("keyword") String keyword,
            Pageable pageable
    );

    @Query(
            value = "SELECT COUNT(*) FROM shifts s "
                    + "JOIN events e ON e.id = s.event_id "
                    + "WHERE s.wage_review IS NOT NULL "
                    + "AND s.wage_review ->> 'status' = 'PENDING' "
                    + "AND e.deleted_at IS NULL "
                    + "AND s.status <> 'CANCELLED'",
            nativeQuery = true
    )
    long countPendingWageReviews();
}
