package com.cani.repository;

import com.cani.entity.SupportTicketMessage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface SupportTicketMessageRepository extends JpaRepository<SupportTicketMessage, UUID> {

    List<SupportTicketMessage> findByTicketIdOrderByCreatedAtAsc(UUID ticketId);

    Optional<SupportTicketMessage> findFirstByTicketIdOrderByCreatedAtDesc(UUID ticketId);

    @Query("""
            SELECT COUNT(m) > 0 FROM SupportTicketMessage m, SupportTicket t
            WHERE m.ticketId = t.id
              AND t.userId = :userId
              AND m.isInternal = false
              AND m.attachmentUrl = :ref
            """)
    boolean existsVisibleTicketAttachmentForUser(@Param("ref") String ref, @Param("userId") UUID userId);
}

