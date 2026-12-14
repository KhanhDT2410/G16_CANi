package com.cani.repository;

import com.cani.entity.SupportMessage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface SupportMessageRepository extends JpaRepository<SupportMessage, UUID> {

    List<SupportMessage> findByConversationIdOrderByCreatedAtAsc(UUID conversationId);

    List<SupportMessage> findByConversationIdAndIsReadFalseAndSenderRole(
            UUID conversationId,
            String senderRole
    );

    Optional<SupportMessage> findFirstByConversationIdAndShiftIdIsNotNullOrderByCreatedAtDesc(
            UUID conversationId
    );

    List<SupportMessage> findByShiftIdOrderByCreatedAtAsc(UUID shiftId);

    @Query("""
            SELECT m FROM SupportMessage m, SupportConversation c
            WHERE m.conversationId = c.id
              AND m.shiftId = :shiftId
              AND c.disputeId IS NULL
            ORDER BY m.createdAt ASC
            """)
    List<SupportMessage> findSupportMessagesByShiftId(@Param("shiftId") UUID shiftId);

    @Query("""
            SELECT m FROM SupportMessage m, SupportConversation c
            WHERE m.conversationId = c.id
              AND m.shiftId = :shiftId
              AND c.disputeId IS NULL
              AND c.userId = :userId
            ORDER BY m.createdAt ASC
            """)
    List<SupportMessage> findSupportMessagesByShiftIdAndUserId(
            @Param("shiftId") UUID shiftId,
            @Param("userId") UUID userId
    );

    @Query("SELECT m "
            + "FROM SupportMessage m "
            + "WHERE m.shiftId IS NOT NULL "
            + "AND m.conversationId IN :convIds "
            + "ORDER BY m.createdAt DESC")
    List<SupportMessage> findShiftMessagesForConversations(@Param("convIds") Collection<UUID> convIds);

    @Modifying
    @Query("DELETE FROM SupportMessage m WHERE m.conversationId IN :conversationIds")
    int deleteByConversationIdIn(@Param("conversationIds") Collection<UUID> conversationIds);

    @Query("""
            SELECT COUNT(m) > 0 FROM SupportMessage m, SupportConversation c
            WHERE m.conversationId = c.id
              AND c.userId = :userId
              AND m.attachmentUrl = :ref
            """)
    boolean existsSupportChatAttachmentForUser(@Param("ref") String ref, @Param("userId") UUID userId);

    @Query("""
            SELECT COUNT(m) > 0 FROM SupportMessage m, SupportConversation c, Dispute d
            WHERE m.conversationId = c.id
              AND c.disputeId = d.disputeId
              AND m.attachmentUrl = :ref
              AND (d.complainantId = :userId OR d.respondentId = :userId)
            """)
    boolean existsDisputeChatAttachmentForParticipant(@Param("ref") String ref, @Param("userId") UUID userId);
}
