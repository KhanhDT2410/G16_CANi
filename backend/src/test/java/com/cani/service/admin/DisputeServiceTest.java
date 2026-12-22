package com.cani.service.admin;

import com.cani.service.*;

import com.cani.dto.dispute.*;
import com.cani.entity.*;
import com.cani.entity.enums.*;
import com.cani.exception.BadRequestException;
import com.cani.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DisputeServiceTest {

    @Mock private DisputeRepository disputeRepository;
    @Mock private DisputeEvidenceRepository evidenceRepository;
    @Mock private ShiftAssignmentRepository shiftAssignmentRepository;
    @Mock private PaymentRepository paymentRepository;
    @Mock private WorkerRepository workerRepository;
    @Mock private EventOrganizerRepository eventOrganizerRepository;
    @Mock private UserRepository userRepository;
    @Mock private ReliabilityLogRepository reliabilityLogRepository;
    @Mock private com.cani.repository.EoStrikeRepository eoStrikeRepository;
    @Mock private NotificationRepository notificationRepository;
    @Mock private AuditLogService auditLogService;
    @Mock private SupportConversationRepository supportConversationRepository;
    @Spy private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks
    private DisputeService disputeService;

    private UUID workerUserId;
    private UUID eoUserId;
    private Worker worker;
    private EventOrganizer eo;
    private Event event;
    private Shift shift;
    private ShiftAssignment assignment;
    private Payment payment;

    @BeforeEach
    void setUp() {
        workerUserId = UUID.randomUUID();
        eoUserId = UUID.randomUUID();

        User workerUser = User.builder().userId(workerUserId).role(UserRole.WORKER).build();
        User eoUser = User.builder().userId(eoUserId).role(UserRole.EVENT_ORGANIZER).build();

        worker = Worker.builder().workerId(UUID.randomUUID()).user(workerUser).reliabilityScore(80).build();
        eo = EventOrganizer.builder().eoId(UUID.randomUUID()).user(eoUser).build();
        event = Event.builder().eventId(UUID.randomUUID()).eventOrganizer(eo).build();
        shift = Shift.builder().shiftId(UUID.randomUUID()).event(event)
                .startTime(Instant.now().minus(1, ChronoUnit.DAYS))
                .endTime(Instant.now()) // vừa kết thúc → nằm trong cửa sổ 14 ngày (BR-52)
                .build();
        assignment = ShiftAssignment.builder()
                .assignmentId(UUID.randomUUID())
                .shift(shift)
                .worker(worker)
                .status(AssignmentStatus.COMPLETED)
                .build();
        payment = Payment.builder().paymentId(UUID.randomUUID()).assignmentId(assignment.getAssignmentId())
                .status(PaymentStatus.NOT_DECLARED).build();
    }

    private CreateDisputeRequestDto paymentDisputeRequest() {
        return CreateDisputeRequestDto.builder()
                .assignmentId(assignment.getAssignmentId())
                .type(DisputeType.PAYMENT)
                .title("Chưa nhận tiền công ca Lễ tân")
                .description("Nhà tổ chức chưa thanh toán tiền công và phụ cấp sau khi ca kết thúc (mô tả đủ 50 ký tự).")
                .build();
    }

    @Test
    @DisplayName("UC-96: Worker nộp tranh chấp loại PAYMENT → dispute OPEN, payment chuyển DISPUTED")
    void shouldCreateDisputeAndMarkPaymentDisputed() {
        when(shiftAssignmentRepository.findByIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(assignment));
        when(workerRepository.findByUser_UserId(workerUserId)).thenReturn(Optional.of(worker));
        when(disputeRepository.existsByAssignmentIdAndStatusIn(eq(assignment.getAssignmentId()), anyList()))
                .thenReturn(false);
        when(paymentRepository.findByAssignmentIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(payment));
        when(disputeRepository.save(any(Dispute.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findById(workerUserId)).thenReturn(Optional.of(User.builder().userId(workerUserId).build()));
        when(userRepository.findById(eoUserId)).thenReturn(Optional.of(User.builder().userId(eoUserId).build()));
        when(userRepository.findByRole(UserRole.CUSTOMER_CARE)).thenReturn(List.of());

        DisputeDetailResponseDto result = disputeService.createDispute(workerUserId, paymentDisputeRequest());

        assertThat(result.getStatus()).isEqualTo(DisputeStatus.OPEN);
        assertThat(result.getComplainantId()).isEqualTo(workerUserId);
        assertThat(result.getRespondentId()).isEqualTo(eoUserId);
        assertThat(result.getSlaDeadline()).isAfter(Instant.now());
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.DISPUTED);
        verify(disputeRepository).save(any(Dispute.class));
    }

    @Test
    @DisplayName("UC-96: Tranh chấp trùng lặp chưa xử lý → 400")
    void shouldRejectDuplicateOpenDispute() {
        when(shiftAssignmentRepository.findByIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(assignment));
        when(workerRepository.findByUser_UserId(workerUserId)).thenReturn(Optional.of(worker));
        when(disputeRepository.existsByAssignmentIdAndStatusIn(eq(assignment.getAssignmentId()), anyList()))
                .thenReturn(true);

        assertThatThrownBy(() -> disputeService.createDispute(workerUserId, paymentDisputeRequest()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("hồ sơ tranh chấp đang được xử lý");
    }

    @Test
    @DisplayName("BR-52: Quá cửa sổ 14 ngày kể từ ca kết thúc → 400")
    void shouldRejectDisputeOutsideWindow() {
        shift.setEndTime(Instant.now().minus(20, ChronoUnit.DAYS));
        when(shiftAssignmentRepository.findByIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(assignment));
        when(workerRepository.findByUser_UserId(workerUserId)).thenReturn(Optional.of(worker));

        assertThatThrownBy(() -> disputeService.createDispute(workerUserId, paymentDisputeRequest()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("14 ngày");
    }

    @Test
    @DisplayName("UC-99: CC tự nhận đơn OPEN → chuyển INVESTIGATING, gán assignedTo = CC")
    void shouldAssignDisputeToCc() {
        UUID ccUserId = UUID.randomUUID();
        Dispute dispute = openDispute();
        when(disputeRepository.findById(dispute.getDisputeId())).thenReturn(Optional.of(dispute));
        when(userRepository.findById(ccUserId)).thenReturn(
                Optional.of(User.builder().userId(ccUserId).role(UserRole.CUSTOMER_CARE).build()));
        when(disputeRepository.save(any(Dispute.class))).thenAnswer(inv -> inv.getArgument(0));

        disputeService.assignDispute(ccUserId, dispute.getDisputeId(), null);

        assertThat(dispute.getStatus()).isEqualTo(DisputeStatus.INVESTIGATING);
        assertThat(dispute.getAssignedTo()).isEqualTo(ccUserId);
    }

    @Test
    @DisplayName("UC-100: CC quyết định WORKER_FAULT → RESOLVED, −10 RS + ReliabilityLog (BR-55)")
    void shouldApplyRsPenaltyOnWorkerFault() {
        UUID ccUserId = UUID.randomUUID();
        Dispute dispute = openDispute();
        dispute.setStatus(DisputeStatus.INVESTIGATING);
        dispute.setAssignedTo(ccUserId);
        when(disputeRepository.findByIdForUpdate(dispute.getDisputeId())).thenReturn(Optional.of(dispute));
        when(userRepository.findById(ccUserId)).thenReturn(
                Optional.of(User.builder().userId(ccUserId).role(UserRole.CUSTOMER_CARE).build()));
        when(workerRepository.findByUser_UserId(workerUserId)).thenReturn(Optional.of(worker));
        when(workerRepository.save(any(Worker.class))).thenAnswer(inv -> inv.getArgument(0));
        when(disputeRepository.save(any(Dispute.class))).thenAnswer(inv -> inv.getArgument(0));

        IssueDecisionRequestDto request = IssueDecisionRequestDto.builder()
                .outcome(DisputeOutcome.WORKER_FAULT)
                .rationale("Qua đối chiếu nhật ký điểm danh QR và bằng chứng thanh toán, xác nhận worker bỏ ca không thông báo, lý do quyết định đã đủ 100 ký tự theo quy định của hệ thống.")
                .build();

        disputeService.issueDecision(ccUserId, dispute.getDisputeId(), request);

        assertThat(dispute.getStatus()).isEqualTo(DisputeStatus.RESOLVED);
        assertThat(dispute.getOutcome()).isEqualTo(DisputeOutcome.WORKER_FAULT);
        assertThat(dispute.getResolvedBy()).isEqualTo(ccUserId);
        assertThat(dispute.getRsPenaltyApplied()).isTrue();
        assertThat(worker.getReliabilityScore()).isEqualTo(70);

        ArgumentCaptor<ReliabilityLog> logCaptor = ArgumentCaptor.forClass(ReliabilityLog.class);
        verify(reliabilityLogRepository).save(logCaptor.capture());
        assertThat(logCaptor.getValue().getChangeAmount()).isEqualTo(-10);
        assertThat(logCaptor.getValue().getReferenceType()).isEqualTo("DISPUTE");
    }

    @Test
    @DisplayName("SRS FE-09 ↔ FE-11: Phán quyết WORKER_FAULT -> Đồng bộ Payment sang CONFIRMED_FULL")
    void shouldSyncPaymentStatusOnWorkerFaultDecision() {
        UUID ccUserId = UUID.randomUUID();
        Dispute dispute = openDispute();
        dispute.setStatus(DisputeStatus.INVESTIGATING);
        dispute.setAssignmentId(assignment.getAssignmentId());

        Payment disputedPayment = Payment.builder()
                .paymentId(UUID.randomUUID())
                .assignmentId(assignment.getAssignmentId())
                .agreedAmount(new BigDecimal("220000"))
                .declaredAmount(new BigDecimal("220000"))
                .status(PaymentStatus.DISPUTED)
                .build();

        when(disputeRepository.findByIdForUpdate(dispute.getDisputeId())).thenReturn(Optional.of(dispute));
        when(userRepository.findById(ccUserId)).thenReturn(
                Optional.of(User.builder().userId(ccUserId).role(UserRole.CUSTOMER_CARE).build()));
        when(workerRepository.findByUser_UserId(workerUserId)).thenReturn(Optional.of(worker));
        when(disputeRepository.save(any(Dispute.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.findByAssignmentIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(disputedPayment));

        IssueDecisionRequestDto request = IssueDecisionRequestDto.builder()
                .outcome(DisputeOutcome.WORKER_FAULT)
                .rationale("Qua đối chiếu nhật ký điểm danh QR và bằng chứng thanh toán, xác nhận worker bỏ ca không thông báo, lý do quyết định đã đủ 100 ký tự theo quy định của hệ thống.")
                .build();

        disputeService.issueDecision(ccUserId, dispute.getDisputeId(), request);

        assertThat(disputedPayment.getStatus()).isEqualTo(PaymentStatus.CONFIRMED_FULL);
        verify(paymentRepository).save(disputedPayment);
    }

    @Test
    @DisplayName("UC-102: Admin quyết định cuối cho đơn ESCALATED → FINAL_RESOLVED (BR-68)")
    void shouldIssueAdminFinalDecision() {
        UUID adminUserId = UUID.randomUUID();
        Dispute dispute = openDispute();
        dispute.setStatus(DisputeStatus.ESCALATED);
        when(disputeRepository.findByIdForUpdate(dispute.getDisputeId())).thenReturn(Optional.of(dispute));
        when(userRepository.findById(adminUserId)).thenReturn(
                Optional.of(User.builder().userId(adminUserId).role(UserRole.ADMIN).build()));
        when(disputeRepository.save(any(Dispute.class))).thenAnswer(inv -> inv.getArgument(0));

        IssueDecisionRequestDto request = IssueDecisionRequestDto.builder()
                .outcome(DisputeOutcome.UPHOLD)
                .rationale("Quản trị viên đã xem xét toàn bộ hồ sơ, bằng chứng của hai bên và quyết định của CSCĐ trước đó, giữ nguyên kết quả (lý do đủ 100 ký tự như yêu cầu nghiệp vụ).")
                .build();

        disputeService.issueDecision(adminUserId, dispute.getDisputeId(), request);

        assertThat(dispute.getStatus()).isEqualTo(DisputeStatus.FINAL_RESOLVED);
        assertThat(dispute.getFinalDecidedBy()).isEqualTo(adminUserId);
        assertThat(dispute.getFinalDecidedAt()).isNotNull();
    }

    @Test
    @DisplayName("UC-100: CC ra quyết định khi đơn chưa INVESTIGATING → 400")
    void shouldRejectDecisionAtWrongStatus() {
        UUID ccUserId = UUID.randomUUID();
        Dispute dispute = openDispute(); // vẫn OPEN
        when(disputeRepository.findByIdForUpdate(dispute.getDisputeId())).thenReturn(Optional.of(dispute));
        when(userRepository.findById(ccUserId)).thenReturn(
                Optional.of(User.builder().userId(ccUserId).role(UserRole.CUSTOMER_CARE).build()));

        IssueDecisionRequestDto request = IssueDecisionRequestDto.builder()
                .outcome(DisputeOutcome.EO_FAULT)
                .rationale("Lý do quyết định đã đủ độ dài tối thiểu 100 ký tự theo quy định để kiểm thử luồng trạng thái không hợp lệ của hệ thống.")
                .build();

        assertThatThrownBy(() -> disputeService.issueDecision(ccUserId, dispute.getDisputeId(), request))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    @DisplayName("UC-101: Kháng nghị trong 7 ngày → ESCALATED; quá hạn → 400 (BR-54)")
    void shouldEscalateWithinWindowAndRejectExpired() {
        Dispute dispute = openDispute();
        dispute.setStatus(DisputeStatus.RESOLVED);
        dispute.setResolvedAt(Instant.now().minus(2, ChronoUnit.DAYS));
        when(disputeRepository.findByIdForUpdate(dispute.getDisputeId())).thenReturn(Optional.of(dispute));
        when(disputeRepository.save(any(Dispute.class))).thenAnswer(inv -> inv.getArgument(0));

        EscalateDisputeRequestDto escalate = EscalateDisputeRequestDto.builder()
                .reason("Không đồng ý với kết quả quyết định của bộ phận chăm sóc khách hàng.")
                .build();

        disputeService.escalateDispute(dispute.getDisputeId(), workerUserId, escalate);
        assertThat(dispute.getStatus()).isEqualTo(DisputeStatus.ESCALATED);
        assertThat(dispute.getEscalatedBy()).isEqualTo(workerUserId);

        // Đơn thứ hai: đã quá 7 ngày kể từ quyết định
        Dispute expired = openDispute();
        expired.setStatus(DisputeStatus.RESOLVED);
        expired.setResolvedAt(Instant.now().minus(8, ChronoUnit.DAYS));
        when(disputeRepository.findByIdForUpdate(expired.getDisputeId())).thenReturn(Optional.of(expired));

        assertThatThrownBy(() -> disputeService.escalateDispute(expired.getDisputeId(), workerUserId, escalate))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("7 ngày");
    }

    @Test
    @DisplayName("UC-109: Hàng đợi CC — đơn sắp quá SLA xếp trước đơn nộp cũ hơn (BR-57)")
    void shouldOrderQueueBySlaRiskThenAge() {
        Dispute urgent = openDispute();
        urgent.setCreatedAt(Instant.now().plus(1, ChronoUnit.HOURS)); // nộp mới
        urgent.setSlaDeadline(Instant.now().plus(1, ChronoUnit.HOURS)); // sắp quá SLA

        Dispute older = openDispute();
        older.setCreatedAt(Instant.now().minus(30, ChronoUnit.DAYS)); // nộp rất cũ
        older.setSlaDeadline(Instant.now().plus(5, ChronoUnit.DAYS));

        when(disputeRepository.findByStatusIn(anyList())).thenReturn(List.of(older, urgent));

        List<DisputeQueueItemDto> queue = disputeService.getDisputeQueue();

        assertThat(queue).hasSize(2);
        assertThat(queue.get(0).getId()).isEqualTo(urgent.getDisputeId());
        assertThat(queue.get(0).isSlaAtRisk()).isTrue();
        assertThat(queue.get(1).getId()).isEqualTo(older.getDisputeId());
    }

    @Test
    @DisplayName("UC-109/102: Đơn ESCALATED phải nằm trong hàng đợi để Admin ra quyết định cuối")
    void shouldIncludeEscalatedDisputesInQueue() {
        Dispute escalated = openDispute();
        escalated.setStatus(DisputeStatus.ESCALATED);

        when(disputeRepository.findByStatusIn(anyList())).thenReturn(List.of(escalated));

        List<DisputeQueueItemDto> queue = disputeService.getDisputeQueue();

        assertThat(queue).hasSize(1);
        assertThat(queue.get(0).getStatus()).isEqualTo(DisputeStatus.ESCALATED);
        assertThat(queue.get(0).isEscalated()).isTrue();
    }

    @Test
    @DisplayName("UC-109 (phân tầng CC): Hàng đợi riêng chỉ gồm đơn được giao cho CC này")
    void shouldReturnQueueAssignedToCc() {
        UUID ccUserId = UUID.randomUUID();
        Dispute mine = openDispute();
        mine.setAssignedTo(ccUserId);
        mine.setStatus(DisputeStatus.INVESTIGATING);

        when(disputeRepository.findByStatusInAndAssignedTo(anyList(), eq(ccUserId)))
                .thenReturn(List.of(mine));

        List<DisputeQueueItemDto> queue = disputeService.getDisputeQueueForCc(ccUserId);

        assertThat(queue).hasSize(1);
        assertThat(queue.get(0).getAssignedTo()).isEqualTo(ccUserId);
        verify(disputeRepository).findByStatusInAndAssignedTo(anyList(), eq(ccUserId));
    }

    @Test
    @DisplayName("UC-99: Danh sách CC kèm số đơn đang giao — phục vụ chuyển đơn")
    void shouldListCustomerCareStaffWithAssignedCount() {
        UUID ccUserId = UUID.randomUUID();
        User cc = User.builder().userId(ccUserId).fullName("Lê Thị Hồng").email("hong@cani.vn")
                .role(UserRole.CUSTOMER_CARE).build();

        when(userRepository.findByRole(UserRole.CUSTOMER_CARE)).thenReturn(List.of(cc));
        when(disputeRepository.findByStatusInAndAssignedTo(anyList(), eq(ccUserId)))
                .thenReturn(List.of(openDispute(), openDispute()));

        List<CustomerCareStaffDto> staff = disputeService.getCustomerCareStaff();

        assertThat(staff).hasSize(1);
        assertThat(staff.get(0).getUserId()).isEqualTo(ccUserId);
        assertThat(staff.get(0).getFullName()).isEqualTo("Lê Thị Hồng");
        assertThat(staff.get(0).getAssignedCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("issueDecision - Outcome EO_FAULT ghi nhận 1 EoStrike cho EO liên quan")
    void testIssueDecision_EoFault_RecordsStrike() {
        Dispute dispute = openDispute();
        dispute.setStatus(DisputeStatus.INVESTIGATING);
        when(disputeRepository.findByIdForUpdate(dispute.getDisputeId())).thenReturn(Optional.of(dispute));

        UUID ccUserId = UUID.randomUUID();
        User cc = User.builder().userId(ccUserId).role(UserRole.CUSTOMER_CARE).build();
        when(userRepository.findById(ccUserId)).thenReturn(Optional.of(cc));

        when(eventOrganizerRepository.findByUser_UserId(workerUserId)).thenReturn(Optional.empty());
        when(eventOrganizerRepository.findByUser_UserId(eoUserId)).thenReturn(Optional.of(eo));
        when(eoStrikeRepository.existsByDispute_DisputeId(dispute.getDisputeId())).thenReturn(false);
        when(disputeRepository.save(any(Dispute.class))).thenAnswer(inv -> inv.getArgument(0));

        IssueDecisionRequestDto request = IssueDecisionRequestDto.builder()
                .outcome(DisputeOutcome.EO_FAULT)
                .rationale("Nhà tổ chức không trả thù lao đúng hẹn, không có lý do chính đáng sau 48h.")
                .build();

        disputeService.issueDecision(ccUserId, dispute.getDisputeId(), request);

        verify(eoStrikeRepository, times(1)).save(any(com.cani.entity.EoStrike.class));
    }

    @Test
    @DisplayName("getEoStrikesForDispute - Đếm chính xác 2 strike của EO trong 90 ngày")
    void testGetEoStrikesForDispute_CountsCorrectly() {
        Dispute dispute = openDispute();
        when(disputeRepository.findById(dispute.getDisputeId())).thenReturn(Optional.of(dispute));

        when(eventOrganizerRepository.findByUser_UserId(workerUserId)).thenReturn(Optional.empty());
        when(eventOrganizerRepository.findByUser_UserId(eoUserId)).thenReturn(Optional.of(eo));

        when(eoStrikeRepository.countByEo_EoIdAndCreatedAtAfter(eq(eo.getEoId()), any())).thenReturn(2L);
        when(eoStrikeRepository.findByEo_EoIdAndCreatedAtAfterOrderByCreatedAtDesc(eq(eo.getEoId()), any()))
                .thenReturn(List.of(
                        com.cani.entity.EoStrike.builder().strikeId(UUID.randomUUID()).dispute(dispute).reason("Vi phạm 1").createdAt(Instant.now()).build(),
                        com.cani.entity.EoStrike.builder().strikeId(UUID.randomUUID()).dispute(dispute).reason("Vi phạm 2").createdAt(Instant.now()).build()
                ));

        var summary = disputeService.getEoStrikesForDispute(dispute.getDisputeId());

        assertThat(summary.getStrikeCount90d()).isEqualTo(2L);
        assertThat(summary.getStrikes()).hasSize(2);
    }

    @Test
    @DisplayName("UC-104: getMyDisputes() - Trả đầy đủ chi tiết & unreadCount bằng batch query an toàn")
    void testGetMyDisputes_BatchedMappingAndUserUnreadCount() {
        Dispute dispute = openDispute();
        event.setName("Festival Âm Nhạc");
        shift.setJobType("Hậu cần / Setup");

        when(disputeRepository.findByComplainantIdOrRespondentIdOrderByCreatedAtDesc(eoUserId, eoUserId))
                .thenReturn(List.of(dispute));
        when(evidenceRepository.findByDisputeIdInOrderByCreatedAtAsc(List.of(dispute.getDisputeId())))
                .thenReturn(List.of());
        when(shiftAssignmentRepository.findByAssignmentIdIn(any()))
                .thenReturn(List.of(assignment));
        when(userRepository.findAllById(any()))
                .thenReturn(List.of(
                        User.builder().userId(workerUserId).fullName("Worker A").role(UserRole.WORKER).build(),
                        User.builder().userId(eoUserId).fullName("EO Quy").role(UserRole.EVENT_ORGANIZER).build()
                ));
        when(supportConversationRepository.findByDisputeIdIn(List.of(dispute.getDisputeId())))
                .thenReturn(List.of(
                        SupportConversation.builder()
                                .id(UUID.randomUUID())
                                .disputeId(dispute.getDisputeId())
                                .disputeParty("EO")
                                .userId(eoUserId)
                                .unreadUserCount(3)
                                .unreadStaffCount(1)
                                .build()
                ));
        when(eventOrganizerRepository.findByUser_UserIdIn(any())).thenReturn(List.of(eo));
        when(eoStrikeRepository.countByEo_EoIdAndCreatedAtAfter(eq(eo.getEoId()), any())).thenReturn(1L);

        List<DisputeDetailResponseDto> result = disputeService.getMyDisputes(eoUserId);

        assertThat(result).hasSize(1);
        DisputeDetailResponseDto dto = result.get(0);
        assertThat(dto.getEventName()).isEqualTo("Festival Âm Nhạc");
        assertThat(dto.getJobType()).isEqualTo("Hậu cần / Setup");
        assertThat(dto.getComplainantName()).isEqualTo("Worker A");
        assertThat(dto.getRespondentName()).isEqualTo("EO Quy");
        assertThat(dto.getUnreadCount()).isEqualTo(3);
        assertThat(dto.getEoStrikeCount90d()).isEqualTo(1L);
    }

    @Test
    @DisplayName("UC-102: Admin phán quyết Level-2 KHÔNG ghi đè outcome/rationale của CC Level-1 và lưu lịch sử DisputeDecision")
    void shouldPreserveLevel1OutcomeAndAppendDecisionHistoryWhenAdminFinalDecides() {
        DisputeDecisionRepository decisionRepo = mock(DisputeDecisionRepository.class);
        org.springframework.test.util.ReflectionTestUtils.setField(disputeService, "disputeDecisionRepository", decisionRepo);

        UUID ccUserId = UUID.randomUUID();
        UUID adminUserId = UUID.randomUUID();
        Dispute dispute = openDispute();
        dispute.setStatus(DisputeStatus.ESCALATED);
        dispute.setOutcome(DisputeOutcome.EO_FAULT);
        dispute.setDecisionRationale("Phán quyết Level-1 của CC: Ban tổ chức chưa chuyển đủ tiền công theo cam kết ban đầu.");
        dispute.setResolvedBy(ccUserId);
        dispute.setResolvedAt(Instant.now().minus(1, ChronoUnit.DAYS));

        payment.setStatus(PaymentStatus.DISPUTED);
        payment.setAgreedAmount(new java.math.BigDecimal("200000"));
        payment.setConfirmedReceivedAmount(new java.math.BigDecimal("100000"));
        payment.setWorkerConfirmedAt(Instant.now().minus(1, ChronoUnit.DAYS));

        when(disputeRepository.findByIdForUpdate(dispute.getDisputeId())).thenReturn(Optional.of(dispute));
        when(userRepository.findById(adminUserId)).thenReturn(
                Optional.of(User.builder().userId(adminUserId).role(UserRole.ADMIN).fullName("Admin Root").build()));
        when(disputeRepository.save(any(Dispute.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.findByAssignmentIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(payment));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(decisionRepo.save(any(DisputeDecision.class))).thenAnswer(inv -> inv.getArgument(0));

        IssueDecisionRequestDto adminReq = IssueDecisionRequestDto.builder()
                .outcome(DisputeOutcome.PARTIAL)
                .adjustedAmount(new java.math.BigDecimal("150000"))
                .rationale("Quản trị viên rà soát lại chứng từ 2 bên, chốt mức thù lao điều chỉnh 150.000đ do nhân sự về sớm một phần ca.")
                .build();

        disputeService.issueDecision(adminUserId, dispute.getDisputeId(), adminReq);

        // Quyết định Level-1 CC được bảo toàn nguyên vẹn
        assertThat(dispute.getOutcome()).isEqualTo(DisputeOutcome.EO_FAULT);
        assertThat(dispute.getDecisionRationale()).contains("Phán quyết Level-1 của CC");
        // Quyết định Level-2 Admin tách riêng
        assertThat(dispute.getFinalOutcome()).isEqualTo(DisputeOutcome.PARTIAL);
        assertThat(dispute.getAdjustedAmount()).isEqualByComparingTo(new java.math.BigDecimal("150000"));
        assertThat(dispute.getStatus()).isEqualTo(DisputeStatus.FINAL_RESOLVED);
        // Payment cập nhật số dư theo adjustedAmount
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.CONFIRMED_PARTIAL);
        assertThat(payment.getAgreedAmount()).isEqualByComparingTo(new java.math.BigDecimal("150000"));
        assertThat(payment.getRemainingAmount()).isEqualByComparingTo(new java.math.BigDecimal("50000"));

        ArgumentCaptor<DisputeDecision> decCaptor = ArgumentCaptor.forClass(DisputeDecision.class);
        verify(decisionRepo).save(decCaptor.capture());
        assertThat(decCaptor.getValue().getDecisionLevel()).isEqualTo(DisputeDecisionLevel.LEVEL_2_FINAL);
        assertThat(decCaptor.getValue().getPaymentStatusBefore()).isEqualTo(PaymentStatus.DISPUTED);
        assertThat(decCaptor.getValue().getPaymentStatusAfter()).isEqualTo(PaymentStatus.CONFIRMED_PARTIAL);
    }

    @Test
    @DisplayName("UC-100: Outcome UNVERIFIED đồng bộ Payment sang UNVERIFIED; dispute CONDUCT không ghi đè Payment đã CONFIRMED_FULL")
    void shouldSyncUnverifiedPaymentAndProtectNonPaymentConfirmedFull() {
        UUID ccUserId = UUID.randomUUID();
        User cc = User.builder().userId(ccUserId).role(UserRole.CUSTOMER_CARE).build();
        when(userRepository.findById(ccUserId)).thenReturn(Optional.of(cc));
        when(disputeRepository.save(any(Dispute.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        // 1. PAYMENT dispute -> UNVERIFIED
        Dispute payDispute = openDispute();
        payDispute.setStatus(DisputeStatus.INVESTIGATING);
        payment.setStatus(PaymentStatus.DISPUTED);
        when(disputeRepository.findByIdForUpdate(payDispute.getDisputeId())).thenReturn(Optional.of(payDispute));
        when(paymentRepository.findByAssignmentIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(payment));

        disputeService.issueDecision(ccUserId, payDispute.getDisputeId(), IssueDecisionRequestDto.builder()
                .outcome(DisputeOutcome.UNVERIFIED)
                .rationale("Hai bên không cung cấp đủ chứng từ chuyển khoản hợp lệ trong thời hạn điều tra để xác minh thanh toán.")
                .build());
        assertThat(payDispute.getStatus()).isEqualTo(DisputeStatus.UNVERIFIED);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.UNVERIFIED);

        // 2. CONDUCT dispute -> EO_FAULT không được phá trạng thái CONFIRMED_FULL của Payment
        Dispute conductDispute = openDispute();
        conductDispute.setType(DisputeType.CONDUCT);
        conductDispute.setStatus(DisputeStatus.INVESTIGATING);
        payment.setStatus(PaymentStatus.CONFIRMED_FULL);
        when(disputeRepository.findByIdForUpdate(conductDispute.getDisputeId())).thenReturn(Optional.of(conductDispute));
        when(eventOrganizerRepository.findByUser_UserId(workerUserId)).thenReturn(Optional.empty());
        when(eventOrganizerRepository.findByUser_UserId(eoUserId)).thenReturn(Optional.of(eo));

        disputeService.issueDecision(ccUserId, conductDispute.getDisputeId(), IssueDecisionRequestDto.builder()
                .outcome(DisputeOutcome.EO_FAULT)
                .rationale("Ban tổ chức có thái độ ứng xử không đúng mực tại hiện trường sự kiện theo tường trình nhân chứng.")
                .build());
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.CONFIRMED_FULL);
    }

    @Test
    @DisplayName("UC-102: WORKER_FAULT kèm adjustedAmount đồng bộ agreedAmount/confirmedReceivedAmount về CONFIRMED_FULL và cập nhật event.totalPaid")
    void shouldSyncWorkerFaultWithAdjustedAmountAndRecalculateEventTotalPaid() {
        com.cani.repository.EventRepository eventRepo = mock(com.cani.repository.EventRepository.class);
        org.springframework.test.util.ReflectionTestUtils.setField(disputeService, "eventRepository", eventRepo);

        UUID adminId = UUID.randomUUID();
        when(userRepository.findById(adminId)).thenReturn(
                Optional.of(User.builder().userId(adminId).role(UserRole.ADMIN).fullName("Admin").build()));

        Dispute payDispute = openDispute();
        payDispute.setStatus(DisputeStatus.ESCALATED);
        payDispute.setOutcome(DisputeOutcome.EO_FAULT);
        payDispute.setResolvedBy(UUID.randomUUID());
        payDispute.setResolvedAt(Instant.now().minus(1, ChronoUnit.DAYS));

        UUID evId = UUID.randomUUID();
        event.setEventId(evId);
        event.setTotalPaid(BigDecimal.ZERO);
        payment.setEventId(evId);
        payment.setStatus(PaymentStatus.DISPUTED);
        payment.setAgreedAmount(new BigDecimal("220000"));
        payment.setDeclaredAmount(new BigDecimal("220000"));

        when(disputeRepository.findByIdForUpdate(payDispute.getDisputeId())).thenReturn(Optional.of(payDispute));
        when(disputeRepository.save(any(Dispute.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.findByAssignmentIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(payment));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.findByEventId(evId)).thenReturn(List.of(payment));
        when(eventRepo.findByIdForUpdate(evId)).thenReturn(Optional.of(event));
        when(eventRepo.save(any(Event.class))).thenAnswer(inv -> inv.getArgument(0));

        disputeService.issueDecision(adminId, payDispute.getDisputeId(), IssueDecisionRequestDto.builder()
                .outcome(DisputeOutcome.WORKER_FAULT)
                .adjustedAmount(new BigDecimal("180000"))
                .penaltyWaiverReason("Không trừ điểm để giữ chứng từ kế toán")
                .rationale("Đối chiếu chứng từ ngân hàng cho thấy EO đã chi trả đủ theo mức 180.000đ thỏa thuận lại.")
                .build());

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.CONFIRMED_FULL);
        assertThat(payment.getAgreedAmount()).isEqualByComparingTo(new BigDecimal("180000"));
        assertThat(payment.getConfirmedReceivedAmount()).isEqualByComparingTo(new BigDecimal("180000"));
        assertThat(payment.getRemainingAmount()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(event.getTotalPaid()).isEqualByComparingTo(new BigDecimal("180000"));
    }

    @Test
    @DisplayName("BUG-02: Kháng nghị lên Level 2 gửi thông báo cho Admin ACTIVE và không gửi trùng khi gửi lại")
    void shouldNotifyActiveAdminsOnEscalationAndNotDuplicateOnRetry() {
        Dispute dispute = openDispute();
        dispute.setStatus(DisputeStatus.RESOLVED);
        dispute.setResolvedAt(Instant.now().minus(1, ChronoUnit.DAYS));

        User activeAdmin = User.builder()
                .userId(UUID.randomUUID())
                .role(UserRole.ADMIN)
                .status(com.cani.entity.enums.UserStatus.ACTIVE)
                .build();
        User lockedAdmin = User.builder()
                .userId(UUID.randomUUID())
                .role(UserRole.ADMIN)
                .status(com.cani.entity.enums.UserStatus.LOCKED)
                .build();

        when(disputeRepository.findByIdForUpdate(dispute.getDisputeId())).thenReturn(Optional.of(dispute));
        when(disputeRepository.save(any(Dispute.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findByRole(UserRole.ADMIN)).thenReturn(List.of(activeAdmin, lockedAdmin));

        EscalateDisputeRequestDto escalate = EscalateDisputeRequestDto.builder()
                .reason("Đề nghị Quản trị viên xem xét lại bằng chứng thanh toán.")
                .build();

        disputeService.escalateDispute(dispute.getDisputeId(), eoUserId, escalate);

        verify(notificationRepository, times(1)).save(argThat(n ->
                n.getUser() != null
                        && n.getUser().getUserId().equals(activeAdmin.getUserId())
                        && n.getType() == NotificationType.DISPUTE
                        && dispute.getDisputeId().equals(n.getReferenceId())
        ));
        verify(notificationRepository, never()).save(argThat(n ->
                n.getUser() != null && n.getUser().getUserId().equals(lockedAdmin.getUserId())
        ));

        // Gửi lại lần 2 khi đã ESCALATED -> bị chặn trước khi gửi thông báo
        assertThatThrownBy(() -> disputeService.escalateDispute(dispute.getDisputeId(), eoUserId, escalate))
                .isInstanceOf(BadRequestException.class);
        verify(userRepository, times(1)).findByRole(UserRole.ADMIN);
    }

    @Test
    @DisplayName("BUG-03: getEligibleAssignmentsForDispute lọc bỏ ca quá 14 ngày, không thuộc user, đang có Dispute (kể cả ESCALATED)")
    void shouldFilterEligibleAssignmentsConsistentlyWithCreateDispute() {
        User workerUser = User.builder().userId(workerUserId).role(UserRole.WORKER).build();
        when(userRepository.findById(workerUserId)).thenReturn(Optional.of(workerUser));
        when(workerRepository.findByUser_UserId(workerUserId)).thenReturn(Optional.of(worker));

        // 1. Hợp lệ (hoàn thành hôm qua)
        ShiftAssignment validSa = ShiftAssignment.builder()
                .assignmentId(UUID.randomUUID())
                .shift(shift)
                .worker(worker)
                .status(AssignmentStatus.COMPLETED)
                .build();

        // 2. Quá hạn 14 ngày
        Shift expiredShift = Shift.builder()
                .shiftId(UUID.randomUUID())
                .event(event)
                .endTime(Instant.now().minus(15, ChronoUnit.DAYS))
                .build();
        ShiftAssignment expiredSa = ShiftAssignment.builder()
                .assignmentId(UUID.randomUUID())
                .shift(expiredShift)
                .worker(worker)
                .status(AssignmentStatus.COMPLETED)
                .build();

        // 3. Không thuộc Worker hiện tại
        Worker otherWorker = Worker.builder()
                .workerId(UUID.randomUUID())
                .user(User.builder().userId(UUID.randomUUID()).role(UserRole.WORKER).build())
                .build();
        ShiftAssignment otherUserSa = ShiftAssignment.builder()
                .assignmentId(UUID.randomUUID())
                .shift(shift)
                .worker(otherWorker)
                .status(AssignmentStatus.COMPLETED)
                .build();

        // 4. Đang có Dispute ở trạng thái ESCALATED
        ShiftAssignment busyEscalatedSa = ShiftAssignment.builder()
                .assignmentId(UUID.randomUUID())
                .shift(shift)
                .worker(worker)
                .status(AssignmentStatus.COMPLETED)
                .build();

        when(shiftAssignmentRepository.findAllWithDetailsByWorkerId(worker.getWorkerId()))
                .thenReturn(List.of(validSa, expiredSa, otherUserSa, busyEscalatedSa));
        when(disputeRepository.findByAssignmentIdInAndStatusIn(anyList(), anyList()))
                .thenReturn(List.of(Dispute.builder()
                        .assignmentId(busyEscalatedSa.getAssignmentId())
                        .status(DisputeStatus.ESCALATED)
                        .build()));

        List<DisputeEligibleAssignmentDto> eligible = disputeService.getEligibleAssignmentsForDispute(workerUserId);

        assertThat(eligible).hasSize(1);
        assertThat(eligible.get(0).getAssignmentId()).isEqualTo(validSa.getAssignmentId());

        // createDispute cũng phải chặn nếu có Dispute đang ESCALATED
        when(shiftAssignmentRepository.findByIdForUpdate(busyEscalatedSa.getAssignmentId()))
                .thenReturn(Optional.of(busyEscalatedSa));
        when(disputeRepository.existsByAssignmentIdAndStatusIn(eq(busyEscalatedSa.getAssignmentId()), anyList()))
                .thenReturn(true);

        CreateDisputeRequestDto dupReq = CreateDisputeRequestDto.builder()
                .assignmentId(busyEscalatedSa.getAssignmentId())
                .type(DisputeType.PAYMENT)
                .title("Tranh chấp trùng lặp")
                .description("Mô tả chi tiết tranh chấp (đủ 50 ký tự cho kiểm thử tạo trùng).")
                .build();

        assertThatThrownBy(() -> disputeService.createDispute(workerUserId, dupReq))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("tranh chấp đang được xử lý");
    }

    @Test
    @DisplayName("BUG-03: createDispute chặn AssignmentStatus.PENDING và không tạo Dispute/Payment/Notification/AuditLog")
    void shouldRejectCreateDisputeForPendingAssignment() {
        assignment.setStatus(AssignmentStatus.PENDING);
        when(shiftAssignmentRepository.findByIdForUpdate(assignment.getAssignmentId()))
                .thenReturn(Optional.of(assignment));
        when(workerRepository.findByUser_UserId(workerUserId)).thenReturn(Optional.of(worker));

        assertThatThrownBy(() -> disputeService.createDispute(workerUserId, paymentDisputeRequest()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("PENDING");

        verify(disputeRepository, never()).save(any());
        verify(paymentRepository, never()).save(any());
        verify(notificationRepository, never()).save(any());
        verify(auditLogService, never()).logAction(any());
    }

    @Test
    @DisplayName("Regression: Chặn tạo DisputeType.PAYMENT cho ca PENDING / NO_SHOW / CANCELLED hoặc CONFIRMED chưa check-in")
    void shouldRejectPaymentDisputeForNonAttendedAssignments() {
        AttendanceLogRepository attRepo = mock(AttendanceLogRepository.class);
        org.springframework.test.util.ReflectionTestUtils.setField(disputeService, "attendanceLogRepository", attRepo);

        when(shiftAssignmentRepository.findByIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(assignment));
        when(workerRepository.findByUser_UserId(workerUserId)).thenReturn(Optional.of(worker));
        when(paymentRepository.findByAssignmentId(assignment.getAssignmentId())).thenReturn(Optional.empty());
        when(attRepo.findByShiftAssignment_AssignmentId(assignment.getAssignmentId())).thenReturn(Optional.empty());

        assignment.setStatus(AssignmentStatus.PENDING);
        assertThatThrownBy(() -> disputeService.createDispute(workerUserId, paymentDisputeRequest()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("PENDING");

        for (AssignmentStatus blocked : new AssignmentStatus[]{
                AssignmentStatus.NO_SHOW, AssignmentStatus.CANCELLED, AssignmentStatus.CONFIRMED
        }) {
            assignment.setStatus(blocked);
            assertThatThrownBy(() -> disputeService.createDispute(workerUserId, paymentDisputeRequest()))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("Không thể tạo khiếu nại thanh toán");
        }
        verify(disputeRepository, never()).save(any());
    }

    @Test
    @DisplayName("Regression: WORKER_FAULT khi EO chưa khai báo thanh toán & không có adjustedAmount KHÔNG được gán CONFIRMED_FULL theo agreedAmount")
    void shouldNotAwardAgreedAmountWhenWorkerFaultWithNoDeclaredPayment() {
        UUID ccUserId = UUID.randomUUID();
        Dispute dispute = openDispute();
        dispute.setStatus(DisputeStatus.INVESTIGATING);
        dispute.setAssignmentId(assignment.getAssignmentId());

        Payment unpaidDisputedPayment = Payment.builder()
                .paymentId(UUID.randomUUID())
                .assignmentId(assignment.getAssignmentId())
                .agreedAmount(new BigDecimal("220000"))
                .declaredAmount(null)
                .confirmedReceivedAmount(BigDecimal.ZERO)
                .remainingAmount(new BigDecimal("220000"))
                .status(PaymentStatus.DISPUTED)
                .build();

        when(disputeRepository.findByIdForUpdate(dispute.getDisputeId())).thenReturn(Optional.of(dispute));
        when(userRepository.findById(ccUserId)).thenReturn(
                Optional.of(User.builder().userId(ccUserId).role(UserRole.CUSTOMER_CARE).build()));
        when(workerRepository.findByUser_UserId(workerUserId)).thenReturn(Optional.of(worker));
        when(disputeRepository.save(any(Dispute.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.findByAssignmentIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(unpaidDisputedPayment));

        IssueDecisionRequestDto request = IssueDecisionRequestDto.builder()
                .outcome(DisputeOutcome.WORKER_FAULT)
                .rationale("Qua đối chiếu nhật ký điểm danh QR xác nhận nhân sự không tham gia làm việc, không đủ cơ sở nhận thù lao ca làm việc này.")
                .build();

        disputeService.issueDecision(ccUserId, dispute.getDisputeId(), request);

        assertThat(unpaidDisputedPayment.getStatus()).isEqualTo(PaymentStatus.NOT_DECLARED);
        assertThat(unpaidDisputedPayment.getConfirmedReceivedAmount()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(unpaidDisputedPayment.getAgreedAmount()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(unpaidDisputedPayment.getRemainingAmount()).isEqualByComparingTo(BigDecimal.ZERO);
        verify(paymentRepository).save(unpaidDisputedPayment);
    }

    @Test
    @DisplayName("Regression: getEligibleAssignmentsForDispute(PAYMENT) lọc bỏ ca NO_SHOW / CANCELLED / CONFIRMED chưa check-in")
    void shouldFilterNonAttendedAssignmentsWhenRequestingPaymentDisputeEligibleList() {
        AttendanceLogRepository attRepo = mock(AttendanceLogRepository.class);
        org.springframework.test.util.ReflectionTestUtils.setField(disputeService, "attendanceLogRepository", attRepo);

        UUID attendedId = UUID.randomUUID();
        UUID noShowId = UUID.randomUUID();
        UUID confirmedId = UUID.randomUUID();

        ShiftAssignment attendedSa = ShiftAssignment.builder()
                .assignmentId(attendedId).shift(shift).worker(worker).status(AssignmentStatus.COMPLETED).build();
        ShiftAssignment noShowSa = ShiftAssignment.builder()
                .assignmentId(noShowId).shift(shift).worker(worker).status(AssignmentStatus.NO_SHOW).build();
        ShiftAssignment confirmedSa = ShiftAssignment.builder()
                .assignmentId(confirmedId).shift(shift).worker(worker).status(AssignmentStatus.CONFIRMED).build();

        AttendanceLog attendedLog = AttendanceLog.builder()
                .shiftAssignment(attendedSa).checkinTime(Instant.now().minus(5, ChronoUnit.HOURS)).build();

        when(userRepository.findById(workerUserId)).thenReturn(Optional.of(worker.getUser()));
        when(workerRepository.findByUser_UserId(workerUserId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findAllWithDetailsByWorkerId(worker.getWorkerId()))
                .thenReturn(List.of(attendedSa, noShowSa, confirmedSa));
        when(attRepo.findByShiftAssignment_AssignmentIdIn(anyCollection())).thenReturn(List.of(attendedLog));
        when(paymentRepository.findByAssignmentIdIn(anyCollection())).thenReturn(List.of());

        List<DisputeEligibleAssignmentDto> paymentOnly =
                disputeService.getEligibleAssignmentsForDispute(workerUserId, DisputeType.PAYMENT);

        assertThat(paymentOnly).hasSize(1);
        assertThat(paymentOnly.get(0).getAssignmentId()).isEqualTo(attendedId);
        assertThat(paymentOnly.get(0).getPaymentDisputeEligible()).isTrue();
    }

    // ------------------------------------------------------------------

    @Test
    @DisplayName("BUG-10: WORKER_FAULT với Declared < Agreed & adjustedAmount=null đồng bộ Agreed = ConfirmedReceived = Declared, Remaining = 0")
    void bug10_WorkerFaultAlignsAgreedAndConfirmedWhenDeclaredLessThanAgreed() {
        UUID ccUserId = UUID.randomUUID();
        Dispute dispute = openDispute();
        dispute.setStatus(DisputeStatus.INVESTIGATING);
        Payment disputedPayment = Payment.builder()
                .paymentId(UUID.randomUUID())
                .assignmentId(assignment.getAssignmentId())
                .agreedAmount(new BigDecimal("500000"))
                .declaredAmount(new BigDecimal("300000"))
                .confirmedReceivedAmount(BigDecimal.ZERO)
                .remainingAmount(new BigDecimal("500000"))
                .status(PaymentStatus.DISPUTED)
                .build();

        when(disputeRepository.findByIdForUpdate(dispute.getDisputeId())).thenReturn(Optional.of(dispute));
        when(userRepository.findById(ccUserId)).thenReturn(
                Optional.of(User.builder().userId(ccUserId).role(UserRole.CUSTOMER_CARE).build()));
        when(workerRepository.findByUser_UserId(workerUserId)).thenReturn(Optional.of(worker));
        when(disputeRepository.save(any(Dispute.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.findByAssignmentIdForUpdate(assignment.getAssignmentId()))
                .thenReturn(Optional.of(disputedPayment));

        disputeService.issueDecision(ccUserId, dispute.getDisputeId(), IssueDecisionRequestDto.builder()
                .outcome(DisputeOutcome.WORKER_FAULT)
                .rationale("Đối chiếu lịch sử điểm danh và chứng từ cho thấy mức công thực tế tương ứng 300.000đ đã khai báo, chốt đủ công.")
                .build());

        assertThat(disputedPayment.getStatus()).isEqualTo(PaymentStatus.CONFIRMED_FULL);
        assertThat(disputedPayment.getAgreedAmount()).isEqualByComparingTo(new BigDecimal("300000"));
        assertThat(disputedPayment.getConfirmedReceivedAmount()).isEqualByComparingTo(new BigDecimal("300000"));
        assertThat(disputedPayment.getRemainingAmount()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("BUG-10: adjustedAmount nhỏ hơn số tiền Worker đã xác nhận thực nhận -> chặn BadRequestException")
    void bug10_AdjustedAmountLessThanConfirmed_ThrowsBadRequest() {
        UUID ccUserId = UUID.randomUUID();
        Dispute dispute = openDispute();
        dispute.setStatus(DisputeStatus.INVESTIGATING);
        Payment disputedPayment = Payment.builder()
                .paymentId(UUID.randomUUID())
                .assignmentId(assignment.getAssignmentId())
                .agreedAmount(new BigDecimal("500000"))
                .declaredAmount(new BigDecimal("300000"))
                .confirmedReceivedAmount(new BigDecimal("300000"))
                .remainingAmount(new BigDecimal("200000"))
                .workerConfirmedAt(Instant.now().minus(1, ChronoUnit.HOURS))
                .status(PaymentStatus.DISPUTED)
                .build();

        when(disputeRepository.findByIdForUpdate(dispute.getDisputeId())).thenReturn(Optional.of(dispute));
        when(userRepository.findById(ccUserId)).thenReturn(
                Optional.of(User.builder().userId(ccUserId).role(UserRole.CUSTOMER_CARE).build()));
        when(workerRepository.findByUser_UserId(workerUserId)).thenReturn(Optional.of(worker));
        when(disputeRepository.save(any(Dispute.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.findByAssignmentIdForUpdate(assignment.getAssignmentId()))
                .thenReturn(Optional.of(disputedPayment));

        assertThatThrownBy(() -> disputeService.issueDecision(ccUserId, dispute.getDisputeId(),
                IssueDecisionRequestDto.builder()
                        .outcome(DisputeOutcome.WORKER_FAULT)
                        .adjustedAmount(new BigDecimal("200000"))
                        .rationale("Thử điều chỉnh giảm xuống thấp hơn số tiền worker đã xác nhận nhận trước đó trong hệ thống.")
                        .build()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("nhỏ hơn số tiền nhân sự đã xác nhận thực nhận");
        assertThat(disputedPayment.getConfirmedReceivedAmount()).isEqualByComparingTo(new BigDecimal("300000"));
    }

    @Test
    @DisplayName("BUG-10: adjustedAmount âm -> chặn BadRequestException")
    void bug10_NegativeAdjustedAmount_ThrowsBadRequest() {
        UUID ccUserId = UUID.randomUUID();
        Dispute dispute = openDispute();
        dispute.setStatus(DisputeStatus.INVESTIGATING);

        when(disputeRepository.findByIdForUpdate(dispute.getDisputeId())).thenReturn(Optional.of(dispute));
        when(userRepository.findById(ccUserId)).thenReturn(
                Optional.of(User.builder().userId(ccUserId).role(UserRole.CUSTOMER_CARE).build()));
        when(workerRepository.findByUser_UserId(workerUserId)).thenReturn(Optional.of(worker));
        when(disputeRepository.save(any(Dispute.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThatThrownBy(() -> disputeService.issueDecision(ccUserId, dispute.getDisputeId(),
                IssueDecisionRequestDto.builder()
                        .outcome(DisputeOutcome.WORKER_FAULT)
                        .adjustedAmount(new BigDecimal("-1000"))
                        .rationale("Kiểm thử từ chối số tiền điều chỉnh âm ở tầng service khi gọi trực tiếp không qua DTO validation.")
                        .build()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("không được âm");
    }

    @Test
    @DisplayName("BUG-10: PARTIAL với remaining=0 và confirmed>0 (không có adjustedAmount) chuyển sang CONFIRMED_FULL")
    void bug10_PartialWithZeroRemainingAndNullAdjustedAmount_MarksConfirmedFull() {
        UUID ccUserId = UUID.randomUUID();
        Dispute dispute = openDispute();
        dispute.setStatus(DisputeStatus.INVESTIGATING);
        Payment disputedPayment = Payment.builder()
                .paymentId(UUID.randomUUID())
                .assignmentId(assignment.getAssignmentId())
                .agreedAmount(new BigDecimal("300000"))
                .declaredAmount(new BigDecimal("300000"))
                .confirmedReceivedAmount(new BigDecimal("300000"))
                .remainingAmount(BigDecimal.ZERO)
                .workerConfirmedAt(Instant.now().minus(1, ChronoUnit.HOURS))
                .status(PaymentStatus.DISPUTED)
                .build();

        when(disputeRepository.findByIdForUpdate(dispute.getDisputeId())).thenReturn(Optional.of(dispute));
        when(userRepository.findById(ccUserId)).thenReturn(
                Optional.of(User.builder().userId(ccUserId).role(UserRole.CUSTOMER_CARE).build()));
        when(disputeRepository.save(any(Dispute.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.findByAssignmentIdForUpdate(assignment.getAssignmentId()))
                .thenReturn(Optional.of(disputedPayment));

        disputeService.issueDecision(ccUserId, dispute.getDisputeId(), IssueDecisionRequestDto.builder()
                .outcome(DisputeOutcome.PARTIAL)
                .rationale("Hai bên cùng có phần thiếu sót, tuy nhiên toàn bộ 300.000đ thù lao đã được chi trả và xác nhận đủ.")
                .build());

        assertThat(disputedPayment.getStatus()).isEqualTo(PaymentStatus.CONFIRMED_FULL);
        assertThat(disputedPayment.getRemainingAmount()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("BUG-10: Admin UPHOLD không nhập adjustedAmount phải bảo toàn số tiền Level 1 (200k), không tính lại theo declaredAmount (300k)")
    void bug10_AdminUpholdWithoutAdjustedAmount_PreservesLevel1PaymentAmount() {
        UUID adminId = UUID.randomUUID();
        Dispute dispute = openDispute();
        dispute.setStatus(DisputeStatus.ESCALATED);
        dispute.setOutcome(DisputeOutcome.WORKER_FAULT);
        dispute.setAdjustedAmount(new BigDecimal("200000"));
        dispute.setRsPenaltyApplied(true);

        Payment settledAtLevel1 = Payment.builder()
                .paymentId(UUID.randomUUID())
                .assignmentId(assignment.getAssignmentId())
                .agreedAmount(new BigDecimal("200000"))
                .declaredAmount(new BigDecimal("300000"))
                .confirmedReceivedAmount(new BigDecimal("200000"))
                .remainingAmount(BigDecimal.ZERO)
                .status(PaymentStatus.CONFIRMED_FULL)
                .build();

        when(disputeRepository.findByIdForUpdate(dispute.getDisputeId())).thenReturn(Optional.of(dispute));
        when(userRepository.findById(adminId)).thenReturn(
                Optional.of(User.builder().userId(adminId).role(UserRole.ADMIN).build()));
        when(disputeRepository.save(any(Dispute.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.findByAssignmentIdForUpdate(assignment.getAssignmentId()))
                .thenReturn(Optional.of(settledAtLevel1));

        disputeService.issueDecision(adminId, dispute.getDisputeId(), IssueDecisionRequestDto.builder()
                .outcome(DisputeOutcome.UPHOLD)
                .rationale("Giữ nguyên phán quyết Level 1 của bộ phận Chăm sóc khách hàng sau khi xem xét đầy đủ bằng chứng kháng nghị.")
                .build());

        assertThat(settledAtLevel1.getAgreedAmount()).isEqualByComparingTo(new BigDecimal("200000"));
        assertThat(settledAtLevel1.getConfirmedReceivedAmount()).isEqualByComparingTo(new BigDecimal("200000"));
        assertThat(settledAtLevel1.getRemainingAmount()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(settledAtLevel1.getStatus()).isEqualTo(PaymentStatus.CONFIRMED_FULL);
    }

    @Test
    @DisplayName("BUG-10: Level 2 điều chỉnh giảm từ mức Level 1 (300k) xuống 200k vẫn hợp lệ khi Worker thực nhận 100k qua PaymentTransaction")
    void bug10_Level2AdjustsDownBelowDisputeConfirmedButAboveActualTxReceived_Allowed() {
        com.cani.repository.PaymentTransactionRepository txRepo =
                mock(com.cani.repository.PaymentTransactionRepository.class);
        org.springframework.test.util.ReflectionTestUtils.setField(
                disputeService, "paymentTransactionRepository", txRepo);

        UUID adminId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        Dispute dispute = openDispute();
        dispute.setStatus(DisputeStatus.ESCALATED);
        dispute.setOutcome(DisputeOutcome.WORKER_FAULT);

        Payment p = Payment.builder()
                .paymentId(paymentId)
                .assignmentId(assignment.getAssignmentId())
                .agreedAmount(new BigDecimal("300000"))
                .declaredAmount(new BigDecimal("300000"))
                .confirmedReceivedAmount(new BigDecimal("300000"))
                .remainingAmount(BigDecimal.ZERO)
                .status(PaymentStatus.CONFIRMED_FULL)
                .build();

        com.cani.entity.PaymentTransaction tx1 = com.cani.entity.PaymentTransaction.builder()
                .payment(p)
                .sequenceNo(1)
                .declaredAmount(new BigDecimal("100000"))
                .workerConfirmStatus("RECEIVED_PARTIAL")
                .workerReceivedAmount(new BigDecimal("100000"))
                .build();

        when(disputeRepository.findByIdForUpdate(dispute.getDisputeId())).thenReturn(Optional.of(dispute));
        when(userRepository.findById(adminId)).thenReturn(
                Optional.of(User.builder().userId(adminId).role(UserRole.ADMIN).build()));
        when(disputeRepository.save(any(Dispute.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.findByAssignmentIdForUpdate(assignment.getAssignmentId()))
                .thenReturn(Optional.of(p));
        when(txRepo.findByPayment_PaymentIdOrderBySequenceNoAsc(paymentId)).thenReturn(List.of(tx1));

        disputeService.issueDecision(adminId, dispute.getDisputeId(), IssueDecisionRequestDto.builder()
                .outcome(DisputeOutcome.EO_FAULT)
                .adjustedAmount(new BigDecimal("200000"))
                .rationale("Worker thực nhận 100.000đ qua chứng từ ngân hàng, phán quyết cuối chốt mức công 200.000đ nên EO còn thiếu 100.000đ.")
                .build());

        assertThat(p.getAgreedAmount()).isEqualByComparingTo(new BigDecimal("200000"));
        assertThat(p.getConfirmedReceivedAmount()).isEqualByComparingTo(new BigDecimal("100000"));
        assertThat(p.getRemainingAmount()).isEqualByComparingTo(new BigDecimal("100000"));
        assertThat(p.getStatus()).isEqualTo(PaymentStatus.DISPUTED);
    }

    @Test
    @DisplayName("BUG-11: Admin UPHOLD phán quyết Level 1 đã miễn phạt (kể cả khi gửi whitespace) không NPE, không trừ lại RS, bảo toàn lý do miễn phạt")
    void bug11_AdminUpholdPreservesLevel1PenaltyWaiver() {
        DisputeDecisionRepository decisionRepo = mock(DisputeDecisionRepository.class);
        org.springframework.test.util.ReflectionTestUtils.setField(disputeService, "disputeDecisionRepository", decisionRepo);

        UUID adminId = UUID.randomUUID();
        Dispute dispute = openDispute();
        dispute.setStatus(DisputeStatus.ESCALATED);
        dispute.setOutcome(DisputeOutcome.WORKER_FAULT);
        dispute.setRsPenaltyApplied(false);
        dispute.setResolution("Miễn trừ phạt điểm uy tín: Worker đã bị trừ phạt No-show trước đó");

        DisputeDecision level1Decision = DisputeDecision.builder()
                .decisionId(UUID.randomUUID())
                .disputeId(dispute.getDisputeId())
                .decisionLevel(DisputeDecisionLevel.LEVEL_1)
                .outcome(DisputeOutcome.WORKER_FAULT)
                .effectiveOutcome(DisputeOutcome.WORKER_FAULT)
                .penaltyWaiverReason("Worker đã bị trừ phạt No-show trước đó")
                .rationale("Phán quyết Level 1 giữ nguyên miễn trừ phạt để tránh phạt kép No-show.")
                .build();

        when(disputeRepository.findByIdForUpdate(dispute.getDisputeId())).thenReturn(Optional.of(dispute));
        when(userRepository.findById(adminId)).thenReturn(
                Optional.of(User.builder().userId(adminId).role(UserRole.ADMIN).build()));
        when(decisionRepo.findByDisputeIdOrderByCreatedAtAsc(dispute.getDisputeId()))
                .thenReturn(List.of(level1Decision));
        when(disputeRepository.save(any(Dispute.class))).thenAnswer(inv -> inv.getArgument(0));
        when(decisionRepo.save(any(DisputeDecision.class))).thenAnswer(inv -> inv.getArgument(0));

        disputeService.issueDecision(adminId, dispute.getDisputeId(), IssueDecisionRequestDto.builder()
                .outcome(DisputeOutcome.UPHOLD)
                .penaltyWaiverReason("   ")
                .rationale("Giữ nguyên phán quyết Level 1 của bộ phận Chăm sóc khách hàng bao gồm việc miễn trừ phạt điểm uy tín.")
                .build());

        verify(reliabilityLogRepository, never()).save(any());
        assertThat(dispute.getStatus()).isEqualTo(DisputeStatus.FINAL_RESOLVED);
        assertThat(dispute.getRsPenaltyApplied()).isFalse();
        assertThat(dispute.getResolution()).contains("Worker đã bị trừ phạt No-show trước đó");
        assertThat(dispute.getResolution()).doesNotContain("null");
        assertThat(level1Decision.getPenaltyWaiverReason()).isEqualTo("Worker đã bị trừ phạt No-show trước đó");
        verify(decisionRepo).save(argThat(saved ->
                saved.getDecisionLevel() == DisputeDecisionLevel.LEVEL_2_FINAL
                        && "Worker đã bị trừ phạt No-show trước đó".equals(saved.getPenaltyWaiverReason())));
    }

    @Test
    @DisplayName("Batch queue mapping: getDisputeQueue gom batch SupportConversation, ShiftAssignment và User (không N+1)")
    void shouldBatchLoadQueueRelationsWithoutNPlusOneQueries() {
        Dispute d1 = openDispute();
        Dispute d2 = openDispute();
        when(disputeRepository.findByStatusIn(anyList())).thenReturn(List.of(d1, d2));
        when(supportConversationRepository.findByDisputeIdIn(anyList())).thenReturn(List.of(
                SupportConversation.builder()
                        .id(UUID.randomUUID())
                        .disputeId(d1.getDisputeId())
                        .disputeParty("WORKER")
                        .unreadStaffCount(2)
                        .lastMessageAt(Instant.now())
                        .build()
        ));
        when(shiftAssignmentRepository.findByAssignmentIdIn(any())).thenReturn(List.of(assignment));
        when(userRepository.findAllById(any())).thenReturn(List.of(
                User.builder().userId(workerUserId).fullName("Worker Batch").role(UserRole.WORKER).build(),
                User.builder().userId(eoUserId).fullName("EO Batch").role(UserRole.EVENT_ORGANIZER).build()
        ));

        List<DisputeQueueItemDto> result = disputeService.getDisputeQueue();

        assertThat(result).hasSize(2);
        assertThat(result.get(0).getId()).isEqualTo(d1.getDisputeId());
        assertThat(result.get(0).getUnreadCount()).isEqualTo(2);
        assertThat(result.get(0).getComplainantName()).isEqualTo("Worker Batch");
        verify(supportConversationRepository, times(1)).findByDisputeIdIn(anyList());
        verify(supportConversationRepository, never()).findByDisputeId(any());
        verify(shiftAssignmentRepository, times(1)).findByAssignmentIdIn(any());
        verify(shiftAssignmentRepository, never()).findById(any());
        verify(userRepository, times(1)).findAllById(any());
        verify(userRepository, never()).findById(any());
    }

    @Test
    @DisplayName("BR-53 & BR-54: EO xem danh sách/chi tiết chỉ thấy unread của riêng EO, ẩn kênh Worker và trả resolvedAt")
    void shouldIsolateChatUnreadMetricsAndExposeResolvedAtForEo() {
        Dispute resolved = openDispute();
        resolved.setStatus(DisputeStatus.RESOLVED);
        Instant resolvedAt = Instant.now().minus(2, ChronoUnit.DAYS);
        resolved.setResolvedAt(resolvedAt);

        SupportConversation workerConv = SupportConversation.builder()
                .id(UUID.randomUUID())
                .disputeId(resolved.getDisputeId())
                .userId(workerUserId)
                .disputeParty("WORKER")
                .unreadStaffCount(4)
                .unreadUserCount(2)
                .lastMessageAt(Instant.now())
                .build();
        SupportConversation eoConv = SupportConversation.builder()
                .id(UUID.randomUUID())
                .disputeId(resolved.getDisputeId())
                .userId(eoUserId)
                .disputeParty("EO")
                .unreadStaffCount(3)
                .unreadUserCount(1)
                .lastMessageAt(Instant.now().minus(1, ChronoUnit.HOURS))
                .build();

        when(disputeRepository.findByComplainantIdOrRespondentIdOrderByCreatedAtDesc(eoUserId, eoUserId))
                .thenReturn(List.of(resolved));
        when(supportConversationRepository.findByDisputeIdIn(List.of(resolved.getDisputeId())))
                .thenReturn(List.of(workerConv, eoConv));
        when(shiftAssignmentRepository.findByAssignmentIdIn(any())).thenReturn(List.of(assignment));
        when(userRepository.findAllById(any())).thenReturn(List.of(
                User.builder().userId(workerUserId).fullName("Worker").role(UserRole.WORKER).build(),
                User.builder().userId(eoUserId).fullName("EO").role(UserRole.EVENT_ORGANIZER).build()
        ));

        List<DisputeDetailResponseDto> eoDisputes = disputeService.getMyDisputes(eoUserId, 50);

        assertThat(eoDisputes).hasSize(1);
        DisputeDetailResponseDto dto = eoDisputes.get(0);
        assertThat(dto.getResolvedAt()).isEqualTo(resolvedAt);
        assertThat(dto.getUnreadCount()).isEqualTo(1);
        assertThat(dto.getWorkerUnreadCount()).isNull();
        assertThat(dto.getEoUnreadCount()).isNull();
        assertThat(dto.getLastMessageSenderParty()).isNull();
        assertThat(dto.getLastMessageAt()).isEqualTo(eoConv.getLastMessageAt());
    }

    @Test
    @DisplayName("UC-96 / BR-76: createDispute chặn Base64 ở evidence và suy luận đúng loại DOCUMENT cho tệp PDF")
    void shouldRejectBase64AndInferDocumentEvidenceTypeOnCreateDispute() {
        CreateDisputeRequestDto base64Req = CreateDisputeRequestDto.builder()
                .assignmentId(assignment.getAssignmentId())
                .type(DisputeType.WORK_QUALITY)
                .title("Báo cáo thiếu đầu việc")
                .description("Nhân sự không hoàn thành đầy đủ các đầu việc được giao trong ca sự kiện (đủ 50 ký tự).")
                .evidence("data:image/png;base64,iVBORw0KGgo=")
                .build();

        when(shiftAssignmentRepository.findByIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(assignment));
        when(eventOrganizerRepository.findByUser_UserId(eoUserId)).thenReturn(Optional.of(eo));

        assertThatThrownBy(() -> disputeService.createDispute(eoUserId, base64Req))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Base64");

        CreateDisputeRequestDto pdfReq = CreateDisputeRequestDto.builder()
                .assignmentId(assignment.getAssignmentId())
                .type(DisputeType.WORK_QUALITY)
                .title("Báo cáo thiếu đầu việc kèm biên bản")
                .description("Nhân sự không hoàn thành đầy đủ các đầu việc được giao trong ca sự kiện (đủ 50 ký tự).")
                .evidence("priv:evidence/disputes/report.pdf")
                .build();

        when(disputeRepository.existsByAssignmentIdAndStatusIn(eq(assignment.getAssignmentId()), anyList()))
                .thenReturn(false);
        when(disputeRepository.save(any(Dispute.class))).thenAnswer(inv -> {
            Dispute saved = inv.getArgument(0);
            if (saved.getDisputeId() == null) saved.setDisputeId(UUID.randomUUID());
            return saved;
        });
        when(userRepository.findByRole(UserRole.CUSTOMER_CARE)).thenReturn(List.of());

        disputeService.createDispute(eoUserId, pdfReq);

        ArgumentCaptor<DisputeEvidence> evCaptor = ArgumentCaptor.forClass(DisputeEvidence.class);
        verify(evidenceRepository).save(evCaptor.capture());
        assertThat(evCaptor.getValue().getFileType()).isEqualTo(DisputeEvidenceType.DOCUMENT);
        assertThat(evCaptor.getValue().getFileUrl()).isEqualTo("priv:evidence/disputes/report.pdf");
    }

    @Test
    @DisplayName("Admin chọn điều khoản tạm khóa 14 ngày trong Dispute -> tự động SUSPENDED + set lockUntil")
    void shouldAutoSuspendTargetUserWhenAdminSelectsTempLockRule() {
        UUID adminId = UUID.randomUUID();
        UUID ruleId = UUID.randomUUID();
        DisputeRuleRepository ruleRepo = mock(DisputeRuleRepository.class);
        org.springframework.test.util.ReflectionTestUtils.setField(disputeService, "disputeRuleRepository", ruleRepo);

        Dispute dispute = openDispute();
        dispute.setStatus(DisputeStatus.INVESTIGATING);

        User targetWorkerUser = User.builder()
                .userId(workerUserId)
                .role(UserRole.WORKER)
                .status(UserStatus.ACTIVE)
                .build();

        DisputeRule tempLockRule = DisputeRule.builder()
                .id(ruleId)
                .code("RULE_ATTENDANCE_FRAUD")
                .violatingParty("WORKER")
                .sanctionForm("Hủy công ca + Khấu trừ điểm + Tạm khóa tài khoản")
                .specificPenalty("Hủy công ca, khấu trừ 25 điểm uy tín và tạm khóa tài khoản 14 ngày")
                .sanctionText("Lần 1: Hủy công ca, khấu trừ 25 điểm uy tín và tạm khóa tài khoản 14 ngày.")
                .faultOutcome(DisputeOutcome.WORKER_FAULT)
                .build();

        when(disputeRepository.findByIdForUpdate(dispute.getDisputeId())).thenReturn(Optional.of(dispute));
        when(userRepository.findById(adminId)).thenReturn(
                Optional.of(User.builder().userId(adminId).role(UserRole.ADMIN).build()));
        when(userRepository.findById(workerUserId)).thenReturn(Optional.of(targetWorkerUser));
        when(workerRepository.findByUser_UserId(workerUserId)).thenReturn(Optional.of(worker));
        when(ruleRepo.findById(ruleId)).thenReturn(Optional.of(tempLockRule));
        when(disputeRepository.save(any(Dispute.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.findByAssignmentIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.empty());

        IssueDecisionRequestDto request = IssueDecisionRequestDto.builder()
                .outcome(DisputeOutcome.WORKER_FAULT)
                .ruleId(ruleId)
                .rationale("Đối chiếu nhật ký GPS và ảnh check-in cho thấy nhân sự gian lận chấm công từ xa, áp dụng chế tài tạm khóa 14 ngày theo quy định.")
                .build();

        disputeService.issueDecision(adminId, dispute.getDisputeId(), request);

        assertThat(targetWorkerUser.getStatus()).isEqualTo(UserStatus.SUSPENDED);
        assertThat(targetWorkerUser.getLockUntil()).isAfter(Instant.now().plus(13, ChronoUnit.DAYS));
        verify(userRepository).save(targetWorkerUser);
    }

    @Test
    @DisplayName("Admin chọn điều khoản khóa vĩnh viễn trong Dispute -> tự động LOCKED với lockUntil=null")
    void shouldAutoLockPermanentlyWhenAdminSelectsPermanentLockRule() {
        UUID adminId = UUID.randomUUID();
        UUID ruleId = UUID.randomUUID();
        DisputeRuleRepository ruleRepo = mock(DisputeRuleRepository.class);
        org.springframework.test.util.ReflectionTestUtils.setField(disputeService, "disputeRuleRepository", ruleRepo);

        Dispute dispute = openDispute();
        dispute.setStatus(DisputeStatus.ESCALATED);
        dispute.setOutcome(DisputeOutcome.EO_FAULT);

        User targetEoUser = User.builder()
                .userId(eoUserId)
                .role(UserRole.EVENT_ORGANIZER)
                .status(UserStatus.ACTIVE)
                .lockUntil(Instant.now().plus(3, ChronoUnit.DAYS))
                .build();

        DisputeRule permLockRule = DisputeRule.builder()
                .id(ruleId)
                .code("RULE_FORGED_EVIDENCE")
                .violatingParty("BOTH")
                .sanctionForm("Khóa tài khoản vĩnh viễn + Đưa vào Danh sách đen")
                .specificPenalty("Khóa vĩnh viễn tài khoản ngay lập tức và đưa thông tin định danh vào Danh sách đen")
                .sanctionText("Làm giả chứng cứ, tài liệu: Khóa vĩnh viễn tài khoản.")
                .faultOutcome(DisputeOutcome.UPHOLD)
                .build();

        when(disputeRepository.findByIdForUpdate(dispute.getDisputeId())).thenReturn(Optional.of(dispute));
        when(userRepository.findById(adminId)).thenReturn(
                Optional.of(User.builder().userId(adminId).role(UserRole.ADMIN).build()));
        when(userRepository.findById(eoUserId)).thenReturn(Optional.of(targetEoUser));
        when(eventOrganizerRepository.findByUser_UserId(workerUserId)).thenReturn(Optional.empty());
        when(eventOrganizerRepository.findByUser_UserId(eoUserId)).thenReturn(Optional.of(eo));
        when(ruleRepo.findById(ruleId)).thenReturn(Optional.of(permLockRule));
        when(disputeRepository.save(any(Dispute.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.findByAssignmentIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.empty());

        IssueDecisionRequestDto request = IssueDecisionRequestDto.builder()
                .outcome(DisputeOutcome.UPHOLD)
                .ruleId(ruleId)
                .rationale("Xác minh hồ sơ cho thấy Ban tổ chức đã làm giả chứng từ chuyển khoản để đối phó trong quá trình giải quyết tranh chấp.")
                .build();

        disputeService.issueDecision(adminId, dispute.getDisputeId(), request);

        assertThat(targetEoUser.getStatus()).isEqualTo(UserStatus.LOCKED);
        assertThat(targetEoUser.getLockUntil()).isNull();
        verify(userRepository).save(targetEoUser);
    }

    private Dispute openDispute() {
        return Dispute.builder()
                .disputeId(UUID.randomUUID())
                .assignmentId(assignment.getAssignmentId())
                .complainantId(workerUserId)
                .respondentId(eoUserId)
                .type(DisputeType.PAYMENT)
                .title("Tranh chấp thanh toán")
                .description("Mô tả chi tiết tranh chấp (đủ 50 ký tự cho kiểm thử).")
                .status(DisputeStatus.OPEN)
                .createdAt(Instant.now())
                .build();
    }
}
