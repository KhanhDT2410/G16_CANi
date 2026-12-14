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
        when(shiftAssignmentRepository.findById(assignment.getAssignmentId())).thenReturn(Optional.of(assignment));
        when(workerRepository.findByUser_UserId(workerUserId)).thenReturn(Optional.of(worker));
        when(disputeRepository.existsByAssignmentIdAndStatusIn(eq(assignment.getAssignmentId()), anyList()))
                .thenReturn(false);
        when(paymentRepository.findByAssignmentId(assignment.getAssignmentId())).thenReturn(Optional.of(payment));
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
        when(shiftAssignmentRepository.findById(assignment.getAssignmentId())).thenReturn(Optional.of(assignment));
        when(workerRepository.findByUser_UserId(workerUserId)).thenReturn(Optional.of(worker));
        when(disputeRepository.existsByAssignmentIdAndStatusIn(eq(assignment.getAssignmentId()), anyList()))
                .thenReturn(true);

        assertThatThrownBy(() -> disputeService.createDispute(workerUserId, paymentDisputeRequest()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("trùng lặp");
    }

    @Test
    @DisplayName("BR-52: Quá cửa sổ 14 ngày kể từ ca kết thúc → 400")
    void shouldRejectDisputeOutsideWindow() {
        shift.setEndTime(Instant.now().minus(20, ChronoUnit.DAYS));
        when(shiftAssignmentRepository.findById(assignment.getAssignmentId())).thenReturn(Optional.of(assignment));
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
        when(disputeRepository.findById(dispute.getDisputeId())).thenReturn(Optional.of(dispute));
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

        when(disputeRepository.findById(dispute.getDisputeId())).thenReturn(Optional.of(dispute));
        when(userRepository.findById(ccUserId)).thenReturn(
                Optional.of(User.builder().userId(ccUserId).role(UserRole.CUSTOMER_CARE).build()));
        when(workerRepository.findByUser_UserId(workerUserId)).thenReturn(Optional.of(worker));
        when(disputeRepository.save(any(Dispute.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.findByAssignmentId(assignment.getAssignmentId())).thenReturn(Optional.of(disputedPayment));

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
        when(disputeRepository.findById(dispute.getDisputeId())).thenReturn(Optional.of(dispute));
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
        when(disputeRepository.findById(dispute.getDisputeId())).thenReturn(Optional.of(dispute));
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
        when(disputeRepository.findById(dispute.getDisputeId())).thenReturn(Optional.of(dispute));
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
        when(disputeRepository.findById(expired.getDisputeId())).thenReturn(Optional.of(expired));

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
        when(disputeRepository.findById(dispute.getDisputeId())).thenReturn(Optional.of(dispute));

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

        when(disputeRepository.findById(dispute.getDisputeId())).thenReturn(Optional.of(dispute));
        when(userRepository.findById(adminUserId)).thenReturn(
                Optional.of(User.builder().userId(adminUserId).role(UserRole.ADMIN).fullName("Admin Root").build()));
        when(disputeRepository.save(any(Dispute.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.findByAssignmentId(assignment.getAssignmentId())).thenReturn(Optional.of(payment));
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
        when(disputeRepository.findById(payDispute.getDisputeId())).thenReturn(Optional.of(payDispute));
        when(paymentRepository.findByAssignmentId(assignment.getAssignmentId())).thenReturn(Optional.of(payment));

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
        when(disputeRepository.findById(conductDispute.getDisputeId())).thenReturn(Optional.of(conductDispute));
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

        when(disputeRepository.findById(payDispute.getDisputeId())).thenReturn(Optional.of(payDispute));
        when(disputeRepository.save(any(Dispute.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.findByAssignmentId(assignment.getAssignmentId())).thenReturn(Optional.of(payment));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.findByEventId(evId)).thenReturn(List.of(payment));
        when(eventRepo.findById(evId)).thenReturn(Optional.of(event));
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
    @DisplayName("Regression: Chặn tạo DisputeType.PAYMENT cho ca PENDING / NO_SHOW / CANCELLED hoặc CONFIRMED chưa check-in")
    void shouldRejectPaymentDisputeForNonAttendedAssignments() {
        AttendanceLogRepository attRepo = mock(AttendanceLogRepository.class);
        org.springframework.test.util.ReflectionTestUtils.setField(disputeService, "attendanceLogRepository", attRepo);

        when(shiftAssignmentRepository.findById(assignment.getAssignmentId())).thenReturn(Optional.of(assignment));
        when(workerRepository.findByUser_UserId(workerUserId)).thenReturn(Optional.of(worker));
        when(paymentRepository.findByAssignmentId(assignment.getAssignmentId())).thenReturn(Optional.empty());
        when(attRepo.findByShiftAssignment_AssignmentId(assignment.getAssignmentId())).thenReturn(Optional.empty());

        for (AssignmentStatus blocked : new AssignmentStatus[]{
                AssignmentStatus.PENDING, AssignmentStatus.NO_SHOW, AssignmentStatus.CANCELLED, AssignmentStatus.CONFIRMED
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

        when(disputeRepository.findById(dispute.getDisputeId())).thenReturn(Optional.of(dispute));
        when(userRepository.findById(ccUserId)).thenReturn(
                Optional.of(User.builder().userId(ccUserId).role(UserRole.CUSTOMER_CARE).build()));
        when(workerRepository.findByUser_UserId(workerUserId)).thenReturn(Optional.of(worker));
        when(disputeRepository.save(any(Dispute.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.findByAssignmentId(assignment.getAssignmentId())).thenReturn(Optional.of(unpaidDisputedPayment));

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
