package com.cani.service;

import com.cani.dto.dispute.DisputeDetailResponseDto.ShiftProofDto;
import com.cani.entity.*;
import com.cani.entity.enums.UserRole;
import com.cani.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DisputeShiftProofCollectorTest {

    @Mock private AttendanceLogRepository attendanceLogRepository;
    @Mock private PaymentRepository paymentRepository;
    @Mock private ChatConversationRepository chatConversationRepository;
    @Mock private ChatParticipantRepository chatParticipantRepository;
    @Mock private ChatMessageRepository chatMessageRepository;
    @Mock private UserRepository userRepository;
    @Spy private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks
    private DisputeShiftProofCollector collector;

    @Test
    void collect_gathersAttendanceChecklistPaymentAndChatProofs() {
        UUID workerUid = UUID.randomUUID();
        UUID eoUid = UUID.randomUUID();
        UUID shiftId = UUID.randomUUID();
        UUID assignmentId = UUID.randomUUID();
        UUID shiftConvId = UUID.randomUUID();
        UUID directConvId = UUID.randomUUID();

        User workerUser = User.builder().userId(workerUid).fullName("Dương Trọng Khánh").role(UserRole.WORKER).build();
        User eoUser = User.builder().userId(eoUid).fullName("Phạm Duy Hưng").role(UserRole.EVENT_ORGANIZER).build();
        Worker worker = Worker.builder().workerId(UUID.randomUUID()).user(workerUser).build();
        EventOrganizer eo = EventOrganizer.builder().eoId(UUID.randomUUID()).user(eoUser).companyName("Công ty Sự kiện ABC").build();
        Event event = Event.builder().eventId(UUID.randomUUID()).eventOrganizer(eo).build();
        Shift shift = Shift.builder()
                .shiftId(shiftId)
                .event(event)
                .checklist("[{\"id\":\"chk_1\",\"title\":\"Check-in quầy lễ tân\"}]")
                .build();
        ShiftAssignment assignment = ShiftAssignment.builder()
                .assignmentId(assignmentId)
                .shift(shift)
                .worker(worker)
                .checklistProgress("{\"chk_1\":{\"isCompleted\":true,\"evidenceImageUrl\":\"https://cdn.test/chk1.jpg\",\"evidenceSubmittedAt\":\"2026-11-29T10:15:00Z\"}}")
                .build();
        Dispute dispute = Dispute.builder()
                .disputeId(UUID.randomUUID())
                .assignmentId(assignmentId)
                .complainantId(workerUid)
                .respondentId(eoUid)
                .build();

        AttendanceLog att = AttendanceLog.builder()
                .attendanceId(UUID.randomUUID())
                .proofImageUrl("https://cdn.test/att.jpg")
                .proofSubmittedAt(Instant.parse("2026-11-29T09:00:00Z"))
                .build();
        Payment payment = Payment.builder()
                .paymentId(UUID.randomUUID())
                .paymentProofUrl("https://cdn.test/pay.jpg")
                .declaredAmount(BigDecimal.valueOf(300000))
                .paymentMethod("BANK_TRANSFER")
                .declaredAt(Instant.parse("2026-11-29T12:00:00Z"))
                .build();
        ChatConversation shiftConv = ChatConversation.builder().id(shiftConvId).type("SHIFT").shiftId(shiftId).build();
        ChatMessage shiftMsg = ChatMessage.builder()
                .id(UUID.randomUUID())
                .conversationId(shiftConvId)
                .senderId(eoUid)
                .messageText("Ảnh sơ đồ quầy")
                .attachmentUrl("https://cdn.test/shift-chat.jpg")
                .createdAt(Instant.parse("2026-11-29T09:30:00Z"))
                .build();
        ChatMessage directMsg = ChatMessage.builder()
                .id(UUID.randomUUID())
                .conversationId(directConvId)
                .senderId(workerUid)
                .messageText("Em gửi lại ảnh bàn giao")
                .attachmentUrl("https://cdn.test/direct-chat.jpg")
                .createdAt(Instant.parse("2026-11-29T11:30:00Z"))
                .build();

        when(attendanceLogRepository.findByShiftAssignment_AssignmentId(assignmentId)).thenReturn(Optional.of(att));
        when(paymentRepository.findByAssignmentId(assignmentId)).thenReturn(Optional.of(payment));
        when(chatConversationRepository.findByTypeAndShiftId("SHIFT", shiftId)).thenReturn(Optional.of(shiftConv));
        when(chatMessageRepository.findByConversationIdOrderByCreatedAtAsc(shiftConvId)).thenReturn(List.of(shiftMsg));
        when(chatParticipantRepository.findDirectConversationIds(workerUid, eoUid)).thenReturn(List.of(directConvId));
        when(chatMessageRepository.findByConversationIdOrderByCreatedAtAsc(directConvId)).thenReturn(List.of(directMsg));

        List<ShiftProofDto> result = collector.collect(dispute, assignment, Map.of(workerUid, workerUser, eoUid, eoUser));

        assertThat(result).hasSize(5);
        assertThat(result).extracting(ShiftProofDto::getSource)
                .containsExactly("ATTENDANCE", "SHIFT_CHAT", "CHECKLIST", "DIRECT_CHAT", "PAYMENT");
        assertThat(result.get(2).getTitle()).isEqualTo("Check-in quầy lễ tân");
        assertThat(result.get(4).getSubmittedByRole()).isEqualTo("EVENT_ORGANIZER");
    }

    @Test
    void extractEvidenceUrls_parsesJsonProofUrlsFromEoReport() {
        String json = "{\"proofUrls\":[\"https://cdn.test/a.jpg\",\"https://cdn.test/b.jpg\"],\"incompleteChecklistItems\":[\"chk_1\"]}";
        List<String> urls = collector.extractEvidenceUrls(json);
        assertThat(urls).containsExactly("https://cdn.test/a.jpg", "https://cdn.test/b.jpg");
    }
}
