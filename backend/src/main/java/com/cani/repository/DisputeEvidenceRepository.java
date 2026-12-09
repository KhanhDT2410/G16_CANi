package com.cani.repository;

import com.cani.entity.DisputeEvidence;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Repository
public interface DisputeEvidenceRepository extends JpaRepository<DisputeEvidence, UUID> {

    List<DisputeEvidence> findByDisputeIdOrderByCreatedAtAsc(UUID disputeId);

    List<DisputeEvidence> findByDisputeIdInOrderByCreatedAtAsc(Collection<UUID> disputeIds);

    @Query("""
            SELECT COUNT(e) > 0 FROM DisputeEvidence e, Dispute d
            WHERE e.disputeId = d.disputeId
              AND e.fileUrl LIKE CONCAT('%', :ref, '%')
              AND (d.complainantId = :userId OR d.respondentId = :userId)
            """)
    boolean isUserParticipantInEvidence(@Param("ref") String ref, @Param("userId") UUID userId);
}
