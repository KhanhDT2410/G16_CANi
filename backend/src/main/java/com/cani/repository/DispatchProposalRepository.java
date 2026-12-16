package com.cani.repository;

import com.cani.entity.DispatchProposal;
import com.cani.entity.enums.AssignmentSource;
import com.cani.entity.enums.ProposalStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface DispatchProposalRepository extends JpaRepository<DispatchProposal, UUID> {
    interface ShiftProposalCountProjection {
        UUID getShiftId();
        long getProposalCount();
    }

    interface GroupProposalOutcomeProjection {
        UUID getGroupId();
        ProposalStatus getStatus();
    }

    List<DispatchProposal> findByShift_ShiftId(UUID shiftId);

    @EntityGraph(attributePaths = {
            "shift",
            "shift.event",
            "shift.event.eventOrganizer",
            "shift.event.eventOrganizer.user",
            "worker"
    })
    List<DispatchProposal> findByWorker_WorkerIdAndStatusOrderByCreatedAtDesc(
            UUID workerId,
            ProposalStatus status
    );

    @EntityGraph(attributePaths = {
            "shift",
            "shift.event",
            "shift.event.eventOrganizer",
            "shift.event.eventOrganizer.user",
            "worker"
    })
    List<DispatchProposal> findByWorker_WorkerIdAndStatusAndGroupIdIsNullOrderByCreatedAtDesc(
            UUID workerId,
            ProposalStatus status
    );

    List<DispatchProposal> findByWorker_WorkerIdOrderByCreatedAtDesc(UUID workerId);

    Optional<DispatchProposal> findByShift_ShiftIdAndWorker_WorkerId(UUID shiftId, UUID workerId);

    boolean existsByShift_ShiftIdAndWorker_WorkerId(UUID shiftId, UUID workerId);

    boolean existsByShift_ShiftIdAndWorker_WorkerIdAndStatusIn(
            UUID shiftId,
            UUID workerId,
            List<ProposalStatus> statuses
    );

    long countByShift_ShiftIdAndStatusIn(UUID shiftId, List<ProposalStatus> statuses);

    @Query("SELECT dp.shift.shiftId AS shiftId, COUNT(dp) AS proposalCount "
            + "FROM DispatchProposal dp "
            + "WHERE dp.shift.shiftId IN :shiftIds AND dp.status IN :statuses "
            + "GROUP BY dp.shift.shiftId")
    List<ShiftProposalCountProjection> countProposalsByShiftIdsAndStatusIn(
            @Param("shiftIds") Collection<UUID> shiftIds,
            @Param("statuses") Collection<ProposalStatus> statuses
    );

    List<DispatchProposal> findByStatusAndExpiresAtBefore(ProposalStatus status, Instant expiresAt);

    List<DispatchProposal> findByStatus(ProposalStatus status);

    List<DispatchProposal> findByStatusAndGroupIdIsNotNullAndCreatedAtAfter(
            ProposalStatus status,
            Instant after
    );

    List<DispatchProposal> findByShift_ShiftIdAndGroupIdAndStatusIn(
            UUID shiftId,
            UUID groupId,
            List<ProposalStatus> statuses
    );

    List<DispatchProposal> findByGroupIdAndStatus(UUID groupId, ProposalStatus status);

    List<DispatchProposal> findByShift_ShiftIdAndSourceAndStatus(
            UUID shiftId,
            AssignmentSource source,
            ProposalStatus status
    );

    List<DispatchProposal> findByShift_ShiftIdAndWorker_WorkerIdInAndStatus(
            UUID shiftId,
            Collection<UUID> workerIds,
            ProposalStatus status
    );

    List<DispatchProposal> findByWorker_WorkerIdAndStatusAndSource(
            UUID workerId,
            ProposalStatus status,
            AssignmentSource source
    );

    @Query("SELECT DISTINCT dp.worker.workerId "
            + "FROM DispatchProposal dp "
            + "WHERE dp.shift.shiftId = :shiftId "
            + "AND dp.worker IS NOT NULL "
            + "AND dp.status IN :statuses")
    List<UUID> findWorkerIdsByShiftIdAndStatusIn(
            @Param("shiftId") UUID shiftId,
            @Param("statuses") Collection<ProposalStatus> statuses
    );

    @Query("SELECT DISTINCT dp.groupId "
            + "FROM DispatchProposal dp "
            + "WHERE dp.shift.shiftId = :shiftId "
            + "AND dp.groupId IS NOT NULL "
            + "AND dp.status IN :statuses")
    List<UUID> findGroupIdsByShiftIdAndStatusIn(
            @Param("shiftId") UUID shiftId,
            @Param("statuses") Collection<ProposalStatus> statuses
    );

    @Query("SELECT dp.groupId AS groupId, dp.status AS status "
            + "FROM DispatchProposal dp "
            + "WHERE dp.groupId IN :groupIds "
            + "AND dp.source = :source "
            + "AND dp.status IN :statuses "
            + "AND dp.createdAt >= :since "
            + "ORDER BY dp.createdAt DESC")
    List<GroupProposalOutcomeProjection> findRecentGroupProposalOutcomes(
            @Param("groupIds") Collection<UUID> groupIds,
            @Param("source") AssignmentSource source,
            @Param("statuses") Collection<ProposalStatus> statuses,
            @Param("since") Instant since
    );
}
