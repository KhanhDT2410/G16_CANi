package com.cani.repository;

import com.cani.entity.DisputeDecision;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Repository
public interface DisputeDecisionRepository extends JpaRepository<DisputeDecision, UUID> {
    List<DisputeDecision> findByDisputeIdOrderByCreatedAtAsc(UUID disputeId);
    List<DisputeDecision> findByDisputeIdInOrderByCreatedAtAsc(Collection<UUID> disputeIds);
}
