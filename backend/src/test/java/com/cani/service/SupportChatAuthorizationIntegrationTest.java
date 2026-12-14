package com.cani.service;

import com.cani.dto.chat.ChatMessageResponseDto;
import com.cani.entity.*;
import com.cani.entity.enums.*;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("h2")
@Transactional
@DisplayName("BUG-01 Integration Test — Kiểm chứng JPQL phân quyền Support Chat & cách ly Dispute Dual Chat")
class SupportChatAuthorizationIntegrationTest {

    @Autowired
    private EntityManager em;

    @Autowired
    private SupportChatService supportChatService;

    @Test
    @DisplayName("H2 JPA: Worker/EO chỉ đọc Support Chat của chính mình, không đọc được của bên khác hoặc Dispute Dual Chat")
    void shouldIsolateSupportChatAndDisputeDualChatOnRealQueries() {
        User eoUser = persistUser("eo_" + UUID.randomUUID() + "@cani.vn", "EO Owner", UserRole.EVENT_ORGANIZER);
        User otherEoUser = persistUser("eo2_" + UUID.randomUUID() + "@cani.vn", "Other EO", UserRole.EVENT_ORGANIZER);
        User worker1User = persistUser("w1_" + UUID.randomUUID() + "@cani.vn", "Worker 1", UserRole.WORKER);
        User worker2User = persistUser("w2_" + UUID.randomUUID() + "@cani.vn", "Worker 2", UserRole.WORKER);
        User ccUser = persistUser("cc_" + UUID.randomUUID() + "@cani.vn", "CSKH", UserRole.CUSTOMER_CARE);

        EventOrganizer eo = EventOrganizer.builder()
                .user(eoUser)
                .companyName("Test EO Co")
                .verificationStatus(VerificationStatus.APPROVED)
                .build();
        em.persist(eo);

        Event event = Event.builder()
                .eventOrganizer(eo)
                .name("Integration Event")
                .venueAddress("123 Test St")
                .startTime(Instant.now())
                .endTime(Instant.now().plus(1, ChronoUnit.DAYS))
                .status(EventStatus.ACTIVE)
                .build();
        em.persist(event);

        Shift shift = Shift.builder()
                .event(event)
                .jobType("Lễ tân")
                .startTime(Instant.now().minus(4, ChronoUnit.HOURS))
                .endTime(Instant.now().minus(1, ChronoUnit.HOURS))
                .requiredWorkers(2)
                .hourlyWage(new BigDecimal("50000"))
                .status(ShiftStatus.COMPLETED)
                .build();
        em.persist(shift);

        Worker worker1 = Worker.builder()
                .user(worker1User)
                .fullName("Worker 1")
                .kycStatus(KycStatus.APPROVED)
                .build();
        em.persist(worker1);

        ShiftAssignment sa1 = ShiftAssignment.builder()
                .shift(shift)
                .worker(worker1)
                .status(AssignmentStatus.COMPLETED)
                .build();
        em.persist(sa1);

        // 1. Support Chat riêng của Worker 1 gắn với shiftId
        SupportConversation w1SupportConv = SupportConversation.builder()
                .userId(worker1User.getUserId())
                .status("ACTIVE")
                .build();
        em.persist(w1SupportConv);

        SupportMessage w1SupportMsg = SupportMessage.builder()
                .conversationId(w1SupportConv.getId())
                .senderId(worker1User.getUserId())
                .senderRole("WORKER")
                .senderName("Worker 1")
                .messageText("Worker 1 hỏi hỗ trợ ca này")
                .shiftId(shift.getShiftId())
                .isRead(false)
                .build();
        em.persist(w1SupportMsg);

        // 2. Dispute Dual Chat riêng tư của EO gắn cùng shiftId
        Dispute dispute = Dispute.builder()
                .assignmentId(sa1.getAssignmentId())
                .complainantId(worker1User.getUserId())
                .respondentId(eoUser.getUserId())
                .type(DisputeType.PAYMENT)
                .title("Tranh chấp test")
                .description("Mô tả chi tiết tranh chấp đủ 50 ký tự để kiểm thử tích hợp.")
                .status(DisputeStatus.OPEN)
                .slaDeadline(Instant.now().plus(7, ChronoUnit.DAYS))
                .build();
        em.persist(dispute);

        SupportConversation eoDisputeConv = SupportConversation.builder()
                .userId(eoUser.getUserId())
                .disputeId(dispute.getDisputeId())
                .disputeParty("EO")
                .status("ACTIVE")
                .build();
        em.persist(eoDisputeConv);

        SupportMessage eoDisputeMsg = SupportMessage.builder()
                .conversationId(eoDisputeConv.getId())
                .senderId(eoUser.getUserId())
                .senderRole("EVENT_ORGANIZER")
                .senderName("EO Owner")
                .messageText("Tin nhắn Dual Chat bí mật của EO")
                .shiftId(shift.getShiftId())
                .isRead(false)
                .build();
        em.persist(eoDisputeMsg);

        em.flush();
        em.clear();

        // Worker 1 (được phân công): chỉ thấy tin nhắn Support Chat của chính mình, không thấy Dual Chat của EO
        List<ChatMessageResponseDto> w1Msgs = supportChatService.getShiftMessages(shift.getShiftId(), worker1User.getUserId());
        assertThat(w1Msgs).hasSize(1);
        assertThat(w1Msgs.get(0).getMessageText()).isEqualTo("Worker 1 hỏi hỗ trợ ca này");

        // Worker 2 (không thuộc ca): bị chặn 403 AccessDeniedException
        assertThatThrownBy(() -> supportChatService.getShiftMessages(shift.getShiftId(), worker2User.getUserId()))
                .isInstanceOf(AccessDeniedException.class);

        // EO (chủ ca): chỉ thấy Support Chat của chính EO (hiện 0 tin), không thấy Support Chat của Worker 1 hay Dual Chat
        List<ChatMessageResponseDto> eoMsgs = supportChatService.getShiftMessages(shift.getShiftId(), eoUser.getUserId());
        assertThat(eoMsgs).isEmpty();

        // EO khác (không sở hữu ca): bị chặn 403 AccessDeniedException
        assertThatThrownBy(() -> supportChatService.getShiftMessages(shift.getShiftId(), otherEoUser.getUserId()))
                .isInstanceOf(AccessDeniedException.class);

        // CSKH: thấy Support Chat của Worker 1, không lẫn Dispute Dual Chat
        List<ChatMessageResponseDto> ccMsgs = supportChatService.getShiftMessages(shift.getShiftId(), ccUser.getUserId());
        assertThat(ccMsgs).hasSize(1);
        assertThat(ccMsgs.get(0).getMessageText()).isEqualTo("Worker 1 hỏi hỗ trợ ca này");
    }

    private User persistUser(String email, String fullName, UserRole role) {
        User u = User.builder()
                .userId(UUID.randomUUID())
                .email(email)
                .fullName(fullName)
                .role(role)
                .status(UserStatus.ACTIVE)
                .build();
        em.persist(u);
        return u;
    }
}
