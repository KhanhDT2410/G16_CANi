package com.cani.repository;

import com.cani.entity.Dispute;
import com.cani.entity.enums.DisputeStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface DisputeRepository extends JpaRepository<Dispute, UUID>, JpaSpecificationExecutor<Dispute> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM Dispute d WHERE d.disputeId = :disputeId")
    Optional<Dispute> findByIdForUpdate(@Param("disputeId") UUID disputeId);

    boolean existsByAssignmentIdAndStatusIn(UUID assignmentId, List<DisputeStatus> openStatuses);

    List<Dispute> findByAssignmentIdInAndStatusIn(Collection<UUID> assignmentIds, List<DisputeStatus> openStatuses);

    List<Dispute> findByComplainantIdOrRespondentIdOrderByCreatedAtDesc(UUID complainantId, UUID respondentId);

    List<Dispute> findByAssignmentIdOrderByCreatedAtDesc(UUID assignmentId);

    List<Dispute> findByAssignmentIdInOrderByCreatedAtDesc(Collection<UUID> assignmentIds);

    List<Dispute> findByStatusIn(List<DisputeStatus> statuses);

    List<Dispute> findByStatusInAndAssignedTo(List<DisputeStatus> statuses, UUID assignedTo);

    long countByStatus(DisputeStatus status);

    List<Dispute> findByStatusInAndSlaDeadlineBefore(List<DisputeStatus> statuses, java.time.Instant now);
}
