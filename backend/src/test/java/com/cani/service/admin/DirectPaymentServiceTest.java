package com.cani.service.admin;

import com.cani.service.*;

import com.cani.dto.payment.ConfirmPaymentRequestDto;
import com.cani.dto.payment.DeclarePaymentRequestDto;
import com.cani.dto.payment.PaymentResponseDto;
import com.cani.entity.*;
import com.cani.entity.enums.AssignmentStatus;
import com.cani.entity.enums.DisputeOutcome;
import com.cani.entity.enums.DisputeStatus;
import com.cani.entity.enums.PaymentStatus;
import com.cani.exception.AppException;
import com.cani.exception.BadRequestException;
import com.cani.exception.ResourceNotFoundException;
import com.cani.repository.AttendanceLogRepository;
import com.cani.repository.DisputeRepository;
import com.cani.repository.PaymentRepository;
import com.cani.repository.PaymentTransactionRepository;
import com.cani.repository.ShiftAssignmentRepository;
import com.cani.repository.ShiftRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DirectPaymentServiceTest {

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private ShiftAssignmentRepository assignmentRepository;

    @Mock
    private DisputeService disputeService;

    @Mock
    private NotificationService notificationService;

    @Mock
    private EmailService emailService;

    @InjectMocks
    private DirectPaymentService directPaymentService;

    private EventOrganizer eo;
    private Worker worker;
    private Shift shift;
    private ShiftAssignment assignment;
    private Payment initialPayment;

    @BeforeEach
    void setUp() {
        eo = EventOrganizer.builder()
                .eoId(UUID.randomUUID())
                .companyName("Công ty Sự kiện Sao Mai")
                .build();

        Event event = Event.builder()
                .eventId(UUID.randomUUID())
                .name("Triển lãm Tech Fair 2026")
                .eventOrganizer(eo)
                .build();

        worker = Worker.builder()
                .workerId(UUID.randomUUID())
                .fullName("Nguyễn Văn An")
                .build();

        shift = Shift.builder()
                .shiftId(UUID.randomUUID())
                .event(event)
                .jobType("Lễ tân (Receptionist)")
                .startTime(Instant.now().plus(1, ChronoUnit.DAYS))
                .endTime(Instant.now().plus(1, ChronoUnit.DAYS).plus(4, ChronoUnit.HOURS))
                .hourlyWage(new BigDecimal("50000"))
                .allowance(new BigDecimal("20000"))
                .build();

        assignment = ShiftAssignment.builder()
                .assignmentId(UUID.randomUUID())
                .shift(shift)
                .worker(worker)
                .status(AssignmentStatus.COMPLETED)
                .eoConfirmed(true)
                .build();

        initialPayment = Payment.builder()
                .paymentId(UUID.randomUUID())
                .eventId(event.getEventId())
                .shiftId(shift.getShiftId())
                .assignmentId(assignment.getAssignmentId())
                .eventOrganizer(eo)
                .worker(worker)
                .agreedAmount(new BigDecimal("220000"))
                .status(PaymentStatus.NOT_DECLARED)
                .build();
    }

    @Test
    @DisplayName("Khởi tạo bản ghi Payment thành công khi nhận ca làm việc")
    void shouldCreateInitialPaymentSuccessfully() {
        when(paymentRepository.save(any(Payment.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Payment result = directPaymentService.createInitialPayment(assignment);

        assertThat(result).isNotNull();
        assertThat(result.getAgreedAmount()).isEqualByComparingTo(new BigDecimal("220000"));
        assertThat(result.getStatus()).isEqualTo(PaymentStatus.NOT_DECLARED);
        verify(paymentRepository, times(1)).save(any(Payment.class));
    }

    @Test
    @DisplayName("EO khai báo đã thanh toán trực tiếp cho Worker thành công")
    void shouldDeclarePaymentSuccessfully() {
        DeclarePaymentRequestDto request = DeclarePaymentRequestDto.builder()
                .assignmentId(assignment.getAssignmentId())
                .declaredAmount(new BigDecimal("220000"))
                .paymentMethod("BANK_TRANSFER")
                .externalRef("VCB123456789")
                .paymentProofUrl("https://storage.cani.vn/proofs/bill.jpg")
                .build();

        when(assignmentRepository.findByIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(assignment));
        when(paymentRepository.findByAssignmentIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(initialPayment));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(invocation -> invocation.getArgument(0));

        PaymentResponseDto response = directPaymentService.declarePayment(eo.getEoId(), request);

        assertThat(response).isNotNull();
        assertThat(response.getStatus()).isEqualTo(PaymentStatus.DECLARED_PENDING_WORKER);
        assertThat(response.getDeclaredAmount()).isEqualByComparingTo(new BigDecimal("220000"));
        assertThat(response.getPaymentMethod()).isEqualTo("BANK_TRANSFER");
        assertThat(response.getExternalRef()).isEqualTo("VCB123456789");
    }

    @Test
    void shouldUpdatePendingDeclarationWithoutDoublingWage() {
        PaymentTransactionRepository txRepo = mock(PaymentTransactionRepository.class);
        org.springframework.test.util.ReflectionTestUtils.setField(directPaymentService, "paymentTransactionRepository", txRepo);
        BigDecimal wage = new BigDecimal("25000");
        initialPayment.setAgreedAmount(wage);
        initialPayment.setDeclaredAmount(wage);
        initialPayment.setStatus(PaymentStatus.DECLARED_PENDING_WORKER);
        PaymentTransaction pending = PaymentTransaction.builder()
                .transactionId(UUID.randomUUID())
                .sequenceNo(1)
                .declaredAmount(wage)
                .paymentMethod("BANK_TRANSFER")
                .externalRef("VCB-079901")
                .build();
        when(assignmentRepository.findByIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(assignment));
        when(paymentRepository.findByAssignmentIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(initialPayment));
        when(paymentRepository.save(initialPayment)).thenReturn(initialPayment);
        when(txRepo.findTopByPayment_PaymentIdOrderBySequenceNoDesc(initialPayment.getPaymentId()))
                .thenReturn(Optional.of(pending));
        when(txRepo.findByPayment_PaymentIdOrderBySequenceNoAsc(initialPayment.getPaymentId()))
                .thenReturn(java.util.List.of(pending));

        DeclarePaymentRequestDto request = DeclarePaymentRequestDto.builder()
                .assignmentId(assignment.getAssignmentId())
                .declaredAmount(wage)
                .paymentMethod("BANK_TRANSFER")
                .externalRef("VCB-079901")
                .paymentProofUrl("https://storage.cani.vn/proofs/updated.jpg")
                .build();

        PaymentResponseDto response = directPaymentService.declarePayment(eo.getEoId(), request);

        assertThat(initialPayment.getDeclaredAmount()).isEqualByComparingTo(wage);
        assertThat(response.getDeclaredAmount()).isEqualByComparingTo(wage);
        assertThat(response.getTransactions()).hasSize(1);
        assertThat(pending.getPaymentProofUrl()).isEqualTo(request.getPaymentProofUrl());
        verify(txRepo).save(same(pending));
    }

    @Test
    @DisplayName("Worker xác nhận đã nhận đủ tiền thành công")
    void shouldConfirmPaymentReceivedFull() {
        initialPayment.setStatus(PaymentStatus.DECLARED_PENDING_WORKER);
        initialPayment.setDeclaredAmount(new BigDecimal("220000"));

        ConfirmPaymentRequestDto request = ConfirmPaymentRequestDto.builder()
                .confirmStatus("RECEIVED_FULL")
                .comment("Đã nhận đủ tiền từ EO, cảm ơn.")
                .build();

        when(paymentRepository.findByAssignmentIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(initialPayment));
        when(assignmentRepository.findByIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(assignment));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(invocation -> invocation.getArgument(0));

        PaymentResponseDto response = directPaymentService.confirmPayment(worker.getWorkerId(), assignment.getAssignmentId(), request);

        assertThat(response).isNotNull();
        assertThat(response.getStatus()).isEqualTo(PaymentStatus.CONFIRMED_FULL);
        assertThat(response.getWorkerConfirmStatus()).isEqualTo("RECEIVED_FULL");
        assertThat(response.getWorkerComment()).contains("Đã nhận đủ tiền");
    }

    @Test
    @DisplayName("Worker báo chưa nhận được tiền -> Chuyển sang DISPUTED và tự động tạo Dispute thanh toán")
    void shouldConfirmPaymentNotReceivedDispute() {
        org.springframework.test.util.ReflectionTestUtils.setField(directPaymentService, "disputeService", disputeService);
        User workerUser = User.builder().userId(UUID.randomUUID()).fullName("Nguyễn Văn An").build();
        worker.setUser(workerUser);
        initialPayment.setStatus(PaymentStatus.DECLARED_PENDING_WORKER);

        ConfirmPaymentRequestDto request = ConfirmPaymentRequestDto.builder()
                .confirmStatus("NOT_RECEIVED")
                .comment("EO chưa chuyển khoản, đã qua 24h.")
                .build();

        when(paymentRepository.findByAssignmentIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(initialPayment));
        when(assignmentRepository.findByIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(assignment));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(invocation -> invocation.getArgument(0));

        PaymentResponseDto response = directPaymentService.confirmPayment(worker.getWorkerId(), assignment.getAssignmentId(), request);

        assertThat(response).isNotNull();
        assertThat(response.getStatus()).isEqualTo(PaymentStatus.DISPUTED);
        assertThat(response.getWorkerConfirmStatus()).isEqualTo("NOT_RECEIVED");
        verify(disputeService, times(1)).createDispute(
                eq(workerUser.getUserId()),
                argThat(req -> req.getAssignmentId().equals(assignment.getAssignmentId())
                        && req.getType() == com.cani.entity.enums.DisputeType.PAYMENT)
        );
    }

    @Test
    @DisplayName("Không cho Worker xác nhận thanh toán khi EO chưa khai báo (NOT_DECLARED)")
    void shouldThrowWhenPaymentNotDeclaredYet() {
        ConfirmPaymentRequestDto request = ConfirmPaymentRequestDto.builder()
                .confirmStatus("RECEIVED_FULL")
                .build();

        when(paymentRepository.findByAssignmentIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(initialPayment));

        assertThatThrownBy(() -> directPaymentService.confirmPayment(worker.getWorkerId(), assignment.getAssignmentId(), request))
                .isInstanceOf(com.cani.exception.BadRequestException.class)
                .hasMessageContaining("chưa khai báo thanh toán");
    }

    @Test
    @DisplayName("Không cho Worker xác nhận thanh toán khi đang CHECKED_IN nhưng EO chưa Duyệt công (Bước 3)")
    void shouldThrowWhenWorkerConfirmsBeforeEoApprovedWork() {
        initialPayment.setStatus(PaymentStatus.DECLARED_PENDING_WORKER);
        assignment.setStatus(com.cani.entity.enums.AssignmentStatus.CHECKED_IN);
        assignment.setEoConfirmed(false);

        ConfirmPaymentRequestDto request = ConfirmPaymentRequestDto.builder()
                .confirmStatus("RECEIVED_FULL")
                .build();

        when(paymentRepository.findByAssignmentIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(initialPayment));
        when(assignmentRepository.findByIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(assignment));

        assertThatThrownBy(() -> directPaymentService.confirmPayment(worker.getWorkerId(), assignment.getAssignmentId(), request))
                .isInstanceOf(com.cani.exception.BadRequestException.class)
                .hasMessageContaining("Duyệt công hoàn thành");
    }

    @Test
    @DisplayName("Worker khác không thể xác nhận thanh toán của Worker trong ca")
    void shouldThrowWhenUnauthorizedWorkerConfirms() {
        UUID strangerWorkerId = UUID.randomUUID();
        ConfirmPaymentRequestDto request = ConfirmPaymentRequestDto.builder()
                .confirmStatus("RECEIVED_FULL")
                .build();

        when(paymentRepository.findByAssignmentIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(initialPayment));

        assertThatThrownBy(() -> directPaymentService.confirmPayment(strangerWorkerId, assignment.getAssignmentId(), request))
                .isInstanceOf(com.cani.exception.AppException.class)
                .hasMessageContaining("Bạn không có quyền xác nhận thanh toán này");
    }

    @Test
    @DisplayName("W2: Worker hoặc EO chủ sở hữu xem được thanh toán của Assignment")
    void shouldReturnPaymentWhenOwnerWorkerOrEoRequests() {
        User workerUser = User.builder().userId(UUID.randomUUID()).fullName("Nguyễn Văn An").build();
        User eoUser = User.builder().userId(UUID.randomUUID()).fullName("CEO Sao Mai").build();
        worker.setUser(workerUser);
        eo.setUser(eoUser);

        when(paymentRepository.findByAssignmentId(assignment.getAssignmentId())).thenReturn(Optional.of(initialPayment));
        when(assignmentRepository.findById(assignment.getAssignmentId())).thenReturn(Optional.of(assignment));

        PaymentResponseDto byWorker = directPaymentService.getPaymentByAssignment(
                assignment.getAssignmentId(), workerUser.getUserId(), false);
        PaymentResponseDto byEo = directPaymentService.getPaymentByAssignment(
                assignment.getAssignmentId(), eoUser.getUserId(), false);

        assertThat(byWorker).isNotNull();
        assertThat(byWorker.getAssignmentId()).isEqualTo(assignment.getAssignmentId());
        assertThat(byEo).isNotNull();
        assertThat(byEo.getEoId()).isEqualTo(eo.getEoId());
    }

    @Test
    @DisplayName("W2: Worker/EO lạ dò UUID của Assignment khác sẽ nhận 404 NOT_FOUND (chống IDOR)")
    void shouldThrow404WhenStrangerRequestsAssignmentPayment() {
        User workerUser = User.builder().userId(UUID.randomUUID()).fullName("Nguyễn Văn An").build();
        User eoUser = User.builder().userId(UUID.randomUUID()).fullName("CEO Sao Mai").build();
        worker.setUser(workerUser);
        eo.setUser(eoUser);
        UUID strangerUserId = UUID.randomUUID();

        when(paymentRepository.findByAssignmentId(assignment.getAssignmentId())).thenReturn(Optional.of(initialPayment));

        assertThatThrownBy(() -> directPaymentService.getPaymentByAssignment(
                assignment.getAssignmentId(), strangerUserId, false))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    @DisplayName("EO khai báo thanh toán gửi đồng thời thông báo thiết bị (In-App/FCM) và Email kèm chứng từ tới Worker")
    void shouldSendNotificationAndEmailWhenEoDeclaresPayment() {
        org.springframework.test.util.ReflectionTestUtils.setField(directPaymentService, "notificationService", notificationService);
        org.springframework.test.util.ReflectionTestUtils.setField(directPaymentService, "emailService", emailService);

        User workerUser = User.builder()
                .userId(UUID.randomUUID())
                .fullName("Nguyễn Văn An")
                .email("worker@cani.vn")
                .build();
        worker.setUser(workerUser);

        DeclarePaymentRequestDto request = DeclarePaymentRequestDto.builder()
                .assignmentId(assignment.getAssignmentId())
                .declaredAmount(new BigDecimal("220000"))
                .paymentMethod("BANK_TRANSFER")
                .externalRef("VCB-999888")
                .paymentProofUrl("/api/v1/eo/events/images/receipt_1.jpg")
                .build();

        when(assignmentRepository.findByIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(assignment));
        when(paymentRepository.findByAssignmentIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(initialPayment));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(invocation -> invocation.getArgument(0));

        directPaymentService.declarePayment(eo.getEoId(), request);

        verify(notificationService, times(1)).createAndSend(
                eq(workerUser.getUserId()),
                anyString(),
                contains("220.000 VNĐ"),
                eq(com.cani.entity.enums.NotificationType.PAYMENT),
                eq("ASSIGNMENT"),
                eq(assignment.getAssignmentId()),
                argThat(map -> "PAYMENT_DECLARED".equals(map.get("type")))
        );
        verify(emailService, times(1)).sendPaymentEmail(
                eq("worker@cani.vn"),
                contains("Lễ tân"),
                anyString(),
                anyString(),
                argThat(details -> "VCB-999888".equals(details.get("Mã giao dịch"))),
                eq("/api/v1/eo/events/images/receipt_1.jpg"),
                anyString()
        );
    }

    @Test
    @DisplayName("Worker phản hồi thanh toán gửi đồng thời thông báo và Email chứng từ tới EO")
    void shouldSendNotificationAndEmailToEoWhenWorkerConfirmsPayment() {
        org.springframework.test.util.ReflectionTestUtils.setField(directPaymentService, "notificationService", notificationService);
        org.springframework.test.util.ReflectionTestUtils.setField(directPaymentService, "emailService", emailService);

        User eoUser = User.builder()
                .userId(UUID.randomUUID())
                .fullName("EO Sao Mai")
                .email("eo@cani.vn")
                .build();
        eo.setUser(eoUser);
        assignment.setStatus(com.cani.entity.enums.AssignmentStatus.CHECKED_IN);
        assignment.setEoConfirmed(true);
        initialPayment.setStatus(PaymentStatus.DECLARED_PENDING_WORKER);
        initialPayment.setDeclaredAmount(new BigDecimal("220000"));
        initialPayment.setPaymentMethod("BANK_TRANSFER");
        initialPayment.setExternalRef("VCB-999888");
        initialPayment.setPaymentProofUrl("/api/v1/eo/events/images/receipt_1.jpg");

        ConfirmPaymentRequestDto request = ConfirmPaymentRequestDto.builder()
                .confirmStatus("RECEIVED_FULL")
                .comment("Đã nhận đủ")
                .build();

        when(paymentRepository.findByAssignmentIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(initialPayment));
        when(assignmentRepository.findByIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(assignment));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(invocation -> invocation.getArgument(0));

        directPaymentService.confirmPayment(worker.getWorkerId(), assignment.getAssignmentId(), request);

        verify(notificationService, times(1)).createAndSend(
                eq(eoUser.getUserId()),
                contains("đã nhận đủ"),
                anyString(),
                eq(com.cani.entity.enums.NotificationType.PAYMENT),
                eq("SHIFT"),
                eq(shift.getShiftId()),
                anyMap()
        );
        verify(emailService, times(1)).sendPaymentEmail(
                eq("eo@cani.vn"),
                contains("đã nhận đủ"),
                anyString(),
                anyString(),
                argThat(details -> "Đã nhận đủ".equals(details.get("Trạng thái phản hồi"))),
                eq("/api/v1/eo/events/images/receipt_1.jpg"),
                anyString()
        );
    }

    @Test
    @DisplayName("getPaymentsByEo batch-enriches jobType, eventName, workerName và workerCccd")
    void getPaymentsByEo_EnrichesShiftAndEventMetadata() {
        com.cani.repository.ShiftRepository shiftRepo = mock(com.cani.repository.ShiftRepository.class);
        com.cani.repository.EventRepository eventRepo = mock(com.cani.repository.EventRepository.class);
        org.springframework.test.util.ReflectionTestUtils.setField(directPaymentService, "shiftRepository", shiftRepo);
        org.springframework.test.util.ReflectionTestUtils.setField(directPaymentService, "eventRepository", eventRepo);

        worker.setCccdNumber("********2345");
        when(paymentRepository.findByEventOrganizer_EoIdOrderByCreatedAtDesc(eo.getEoId()))
                .thenReturn(java.util.List.of(initialPayment));
        when(assignmentRepository.findAllById(anyCollection())).thenReturn(java.util.List.of(assignment));
        when(shiftRepo.findAllById(anyCollection())).thenReturn(java.util.List.of(shift));
        when(eventRepo.findAllById(anyCollection())).thenReturn(java.util.List.of(shift.getEvent()));

        java.util.List<PaymentResponseDto> result = directPaymentService.getPaymentsByEo(eo.getEoId());

        assertThat(result).hasSize(1);
        PaymentResponseDto dto = result.get(0);
        assertThat(dto.getJobType()).isEqualTo("Lễ tân (Receptionist)");
        assertThat(dto.getEventName()).isEqualTo("Triển lãm Tech Fair 2026");
        assertThat(dto.getWorkerName()).isEqualTo("Nguyễn Văn An");
        assertThat(dto.getWorkerCccd()).isEqualTo("********2345");
        verify(shiftRepo, times(1)).findAllById(anyCollection());
        verify(eventRepo, times(1)).findAllById(anyCollection());
    }

    @Test
    @DisplayName("Worker xác nhận RECEIVED_PARTIAL kèm số tiền thực nhận -> lưu PaymentTransaction, cập nhật confirmedReceivedAmount và remainingAmount")
    void shouldConfirmPartialPaymentAndTrackRemainingBalance() {
        PaymentTransactionRepository txRepo = mock(PaymentTransactionRepository.class);
        org.springframework.test.util.ReflectionTestUtils.setField(directPaymentService, "paymentTransactionRepository", txRepo);

        PaymentTransaction tx1 = PaymentTransaction.builder()
                .transactionId(UUID.randomUUID())
                .payment(initialPayment)
                .assignmentId(assignment.getAssignmentId())
                .sequenceNo(1)
                .declaredAmount(new BigDecimal("220000"))
                .paymentMethod("BANK_TRANSFER")
                .declaredAt(Instant.now())
                .build();

        initialPayment.setStatus(PaymentStatus.DECLARED_PENDING_WORKER);
        initialPayment.setDeclaredAmount(new BigDecimal("220000"));
        initialPayment.setRemainingAmount(new BigDecimal("220000"));

        ConfirmPaymentRequestDto request = ConfirmPaymentRequestDto.builder()
                .confirmStatus("RECEIVED_PARTIAL")
                .receivedAmount(new BigDecimal("100000"))
                .comment("Mới nhận 100.000đ tiền mặt, còn thiếu 120.000đ")
                .build();

        when(paymentRepository.findByAssignmentIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(initialPayment));
        when(assignmentRepository.findByIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(assignment));
        when(txRepo.findTopByPayment_PaymentIdOrderBySequenceNoDesc(initialPayment.getPaymentId())).thenReturn(Optional.of(tx1));
        when(txRepo.findByPayment_PaymentIdOrderBySequenceNoAsc(initialPayment.getPaymentId())).thenReturn(java.util.List.of(tx1));
        when(txRepo.save(any(PaymentTransaction.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        PaymentResponseDto response = directPaymentService.confirmPayment(worker.getWorkerId(), assignment.getAssignmentId(), request);

        assertThat(response.getStatus()).isEqualTo(PaymentStatus.CONFIRMED_PARTIAL);
        assertThat(response.getWorkerConfirmStatus()).isEqualTo("RECEIVED_PARTIAL");
        assertThat(response.getConfirmedReceivedAmount()).isEqualByComparingTo(new BigDecimal("100000"));
        assertThat(response.getRemainingAmount()).isEqualByComparingTo(new BigDecimal("120000"));
        assertThat(tx1.getWorkerReceivedAmount()).isEqualByComparingTo(new BigDecimal("100000"));
        verify(txRepo).save(tx1);
    }

    @Test
    @DisplayName("EO khai báo chuyển khoản bổ sung lần 2 và Worker xác nhận đủ -> cộng dồn PaymentTransaction và tự chuyển CONFIRMED_FULL")
    void shouldSupportSupplementalTransferAfterPartialAndAutoCompleteWhenFull() {
        PaymentTransactionRepository txRepo = mock(PaymentTransactionRepository.class);
        org.springframework.test.util.ReflectionTestUtils.setField(directPaymentService, "paymentTransactionRepository", txRepo);

        PaymentTransaction tx1 = PaymentTransaction.builder()
                .transactionId(UUID.randomUUID())
                .payment(initialPayment)
                .assignmentId(assignment.getAssignmentId())
                .sequenceNo(1)
                .declaredAmount(new BigDecimal("100000"))
                .workerReceivedAmount(new BigDecimal("100000"))
                .workerConfirmStatus("RECEIVED_PARTIAL")
                .paymentMethod("CASH")
                .declaredAt(Instant.now().minus(1, ChronoUnit.HOURS))
                .build();

        initialPayment.setStatus(PaymentStatus.CONFIRMED_PARTIAL);
        initialPayment.setDeclaredAmount(new BigDecimal("100000"));
        initialPayment.setConfirmedReceivedAmount(new BigDecimal("100000"));
        initialPayment.setRemainingAmount(new BigDecimal("120000"));
        assignment.setStatus(com.cani.entity.enums.AssignmentStatus.COMPLETED);

        java.util.List<PaymentTransaction> txList = new java.util.ArrayList<>();
        txList.add(tx1);

        when(assignmentRepository.findByIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(assignment));
        when(paymentRepository.findByAssignmentIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(initialPayment));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(txRepo.findTopByPayment_PaymentIdOrderBySequenceNoDesc(initialPayment.getPaymentId()))
                .thenAnswer(inv -> Optional.of(txList.get(txList.size() - 1)));
        when(txRepo.findByPayment_PaymentIdOrderBySequenceNoAsc(initialPayment.getPaymentId()))
                .thenAnswer(inv -> txList);
        when(txRepo.save(any(PaymentTransaction.class))).thenAnswer(inv -> {
            PaymentTransaction savedTx = inv.getArgument(0);
            if (savedTx.getTransactionId() == null) {
                savedTx.setTransactionId(UUID.randomUUID());
                txList.add(savedTx);
            }
            return savedTx;
        });

        DeclarePaymentRequestDto declare2 = DeclarePaymentRequestDto.builder()
                .assignmentId(assignment.getAssignmentId())
                .declaredAmount(new BigDecimal("120000"))
                .paymentMethod("BANK_TRANSFER")
                .externalRef("VCB-SUPPLEMENT-2")
                .build();
        PaymentResponseDto declaredDto = directPaymentService.declarePayment(eo.getEoId(), declare2);

        assertThat(declaredDto.getStatus()).isEqualTo(PaymentStatus.DECLARED_PENDING_WORKER);
        assertThat(declaredDto.getDeclaredAmount()).isEqualByComparingTo(new BigDecimal("220000"));
        assertThat(txList).hasSize(2);
        assertThat(txList.get(1).getSequenceNo()).isEqualTo(2);

        PaymentResponseDto retry = directPaymentService.declarePayment(eo.getEoId(), declare2);
        assertThat(retry.getDeclaredAmount()).isEqualByComparingTo(new BigDecimal("220000"));
        assertThat(retry.getLatestDeclaredAmount()).isEqualByComparingTo(new BigDecimal("120000"));
        assertThat(txList).hasSize(2);

        ConfirmPaymentRequestDto confirm2 = ConfirmPaymentRequestDto.builder()
                .confirmStatus("RECEIVED_PARTIAL")
                .receivedAmount(new BigDecimal("120000"))
                .comment("Đã nhận nốt phần còn thiếu")
                .build();
        PaymentResponseDto finalDto = directPaymentService.confirmPayment(worker.getWorkerId(), assignment.getAssignmentId(), confirm2);

        assertThat(finalDto.getStatus()).isEqualTo(PaymentStatus.CONFIRMED_FULL);
        assertThat(finalDto.getConfirmedReceivedAmount()).isEqualByComparingTo(new BigDecimal("220000"));
        assertThat(finalDto.getRemainingAmount()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("Chặn RECEIVED_PARTIAL khi không nhập số tiền thực nhận (> 0)")
    void shouldRejectPartialConfirmationWithoutReceivedAmount() {
        initialPayment.setStatus(PaymentStatus.DECLARED_PENDING_WORKER);
        ConfirmPaymentRequestDto request = ConfirmPaymentRequestDto.builder()
                .confirmStatus("RECEIVED_PARTIAL")
                .comment("Thiếu tiền nhưng không nhập số tiền")
                .build();
        when(paymentRepository.findByAssignmentIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(initialPayment));
        when(assignmentRepository.findByIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(assignment));

        assertThatThrownBy(() -> directPaymentService.confirmPayment(worker.getWorkerId(), assignment.getAssignmentId(), request))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("số tiền thực nhận");
    }

    @Test
    @DisplayName("Chặn ghi đè CONFIRMED_FULL hoặc DISPUTED đang mở; chỉ cho Trả Lương Bổ Sung khi dispute kết luận EO_FAULT")
    void shouldEnforcePaymentDeclareStateMachineGuards() {
        when(assignmentRepository.findByIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(assignment));
        when(paymentRepository.findByAssignmentIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(initialPayment));

        DeclarePaymentRequestDto req = DeclarePaymentRequestDto.builder()
                .assignmentId(assignment.getAssignmentId())
                .declaredAmount(new BigDecimal("100000"))
                .paymentMethod("CASH")
                .build();

        // 1. CONFIRMED_FULL bị chặn tuyệt đối
        initialPayment.setStatus(PaymentStatus.CONFIRMED_FULL);
        assertThatThrownBy(() -> directPaymentService.declarePayment(eo.getEoId(), req))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("CONFIRMED_FULL");

        // 2. DISPUTED khi dispute đang OPEN bị chặn
        DisputeRepository dRepo = mock(DisputeRepository.class);
        org.springframework.test.util.ReflectionTestUtils.setField(directPaymentService, "disputeRepository", dRepo);
        initialPayment.setStatus(PaymentStatus.DISPUTED);
        when(dRepo.findByAssignmentIdOrderByCreatedAtDesc(assignment.getAssignmentId()))
                .thenReturn(java.util.List.of(Dispute.builder().status(DisputeStatus.OPEN).outcome(null).build()));
        assertThatThrownBy(() -> directPaymentService.declarePayment(eo.getEoId(), req))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("tranh chấp chưa phân xử xong");

        // 3. DISPUTED sau khi phân xử EO_FAULT được phép khai báo trả bổ sung
        when(dRepo.findByAssignmentIdOrderByCreatedAtDesc(assignment.getAssignmentId()))
                .thenReturn(java.util.List.of(Dispute.builder().status(DisputeStatus.RESOLVED).outcome(DisputeOutcome.EO_FAULT).build()));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        PaymentResponseDto res = directPaymentService.declarePayment(eo.getEoId(), req);
        assertThat(res.getStatus()).isEqualTo(PaymentStatus.DECLARED_PENDING_WORKER);
    }

    @Test
    @DisplayName("UC-87 / DBR-13: Tự động chuyển NOT_DECLARED quá 7 ngày sau khi ca kết thúc sang UNVERIFIED")
    void shouldMarkOverduePaymentsUnverifiedAfter7Days() {
        ShiftRepository shiftRepo = mock(ShiftRepository.class);
        AuditLogService auditSvc = mock(AuditLogService.class);
        org.springframework.test.util.ReflectionTestUtils.setField(directPaymentService, "shiftRepository", shiftRepo);
        org.springframework.test.util.ReflectionTestUtils.setField(directPaymentService, "auditLogService", auditSvc);

        Instant now = Instant.now();
        Shift oldShift = Shift.builder().shiftId(UUID.randomUUID()).endTime(now.minus(8, ChronoUnit.DAYS)).build();
        Shift recentShift = Shift.builder().shiftId(UUID.randomUUID()).endTime(now.minus(3, ChronoUnit.DAYS)).build();

        UUID overdueAssignmentId = UUID.randomUUID();
        UUID freshAssignmentId = UUID.randomUUID();
        ShiftAssignment overdueSa = ShiftAssignment.builder()
                .assignmentId(overdueAssignmentId).status(AssignmentStatus.COMPLETED).build();
        ShiftAssignment freshSa = ShiftAssignment.builder()
                .assignmentId(freshAssignmentId).status(AssignmentStatus.COMPLETED).build();

        Payment overduePayment = Payment.builder()
                .paymentId(UUID.randomUUID()).shiftId(oldShift.getShiftId()).assignmentId(overdueAssignmentId)
                .eventOrganizer(eo).worker(worker).agreedAmount(new BigDecimal("200000"))
                .status(PaymentStatus.NOT_DECLARED).build();
        Payment freshPayment = Payment.builder()
                .paymentId(UUID.randomUUID()).shiftId(recentShift.getShiftId()).assignmentId(freshAssignmentId)
                .eventOrganizer(eo).worker(worker).agreedAmount(new BigDecimal("200000"))
                .status(PaymentStatus.NOT_DECLARED).build();

        when(paymentRepository.findByStatus(PaymentStatus.NOT_DECLARED))
                .thenReturn(java.util.List.of(overduePayment, freshPayment));
        when(shiftRepo.findAllById(anyCollection())).thenReturn(java.util.List.of(oldShift, recentShift));
        when(assignmentRepository.findAllById(anyCollection())).thenReturn(java.util.List.of(overdueSa, freshSa));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        int updated = directPaymentService.markOverduePaymentsUnverifiedAt(now);

        assertThat(updated).isEqualTo(1);
        assertThat(overduePayment.getStatus()).isEqualTo(PaymentStatus.UNVERIFIED);
        assertThat(freshPayment.getStatus()).isEqualTo(PaymentStatus.NOT_DECLARED);
        verify(auditSvc, times(1)).logAction(any(AuditLog.class));
    }

    @Test
    @DisplayName("Chặn Worker xác nhận lại khi đợt mới nhất đã CONFIRMED_PARTIAL và EO chưa khai báo đợt tiếp theo")
    void shouldRejectDoubleConfirmWhenPartialTrancheAlreadyConfirmed() {
        PaymentTransactionRepository txRepo = mock(PaymentTransactionRepository.class);
        org.springframework.test.util.ReflectionTestUtils.setField(directPaymentService, "paymentTransactionRepository", txRepo);

        PaymentTransaction tx1 = PaymentTransaction.builder()
                .transactionId(UUID.randomUUID())
                .payment(initialPayment)
                .assignmentId(assignment.getAssignmentId())
                .sequenceNo(1)
                .declaredAmount(new BigDecimal("100000"))
                .workerConfirmStatus("RECEIVED_PARTIAL")
                .workerReceivedAmount(new BigDecimal("100000"))
                .build();

        initialPayment.setStatus(PaymentStatus.CONFIRMED_PARTIAL);
        initialPayment.setDeclaredAmount(new BigDecimal("100000"));
        initialPayment.setConfirmedReceivedAmount(new BigDecimal("100000"));
        initialPayment.setRemainingAmount(new BigDecimal("120000"));

        when(paymentRepository.findByAssignmentIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(initialPayment));
        when(assignmentRepository.findByIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(assignment));
        when(txRepo.findTopByPayment_PaymentIdOrderBySequenceNoDesc(initialPayment.getPaymentId())).thenReturn(Optional.of(tx1));

        ConfirmPaymentRequestDto request = ConfirmPaymentRequestDto.builder()
                .confirmStatus("RECEIVED_FULL")
                .build();

        assertThatThrownBy(() -> directPaymentService.confirmPayment(worker.getWorkerId(), assignment.getAssignmentId(), request))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("chờ Ban tổ chức khai báo đợt chuyển khoản bổ sung");
    }

    @Test
    @DisplayName("RECEIVED_FULL không tự thổi phồng confirmedReceivedAmount vượt quá số tiền EO đã khai báo")
    void shouldNotInflateConfirmedAmountBeyondDeclaredOnReceivedFull() {
        PaymentTransactionRepository txRepo = mock(PaymentTransactionRepository.class);
        org.springframework.test.util.ReflectionTestUtils.setField(directPaymentService, "paymentTransactionRepository", txRepo);

        PaymentTransaction tx1 = PaymentTransaction.builder()
                .transactionId(UUID.randomUUID())
                .payment(initialPayment)
                .assignmentId(assignment.getAssignmentId())
                .sequenceNo(1)
                .declaredAmount(new BigDecimal("100000"))
                .build();

        initialPayment.setStatus(PaymentStatus.DECLARED_PENDING_WORKER);
        initialPayment.setAgreedAmount(new BigDecimal("220000"));
        initialPayment.setDeclaredAmount(new BigDecimal("100000"));

        when(paymentRepository.findByAssignmentIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(initialPayment));
        when(assignmentRepository.findByIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(assignment));
        when(txRepo.findTopByPayment_PaymentIdOrderBySequenceNoDesc(initialPayment.getPaymentId())).thenReturn(Optional.of(tx1));
        when(txRepo.findByPayment_PaymentIdOrderBySequenceNoAsc(initialPayment.getPaymentId())).thenReturn(java.util.List.of(tx1));
        when(txRepo.save(any(PaymentTransaction.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        PaymentResponseDto res = directPaymentService.confirmPayment(
                worker.getWorkerId(),
                assignment.getAssignmentId(),
                ConfirmPaymentRequestDto.builder().confirmStatus("RECEIVED_FULL").build()
        );

        assertThat(res.getStatus()).isEqualTo(PaymentStatus.CONFIRMED_FULL);
        assertThat(res.getConfirmedReceivedAmount()).isEqualByComparingTo(new BigDecimal("100000"));
        assertThat(res.getRemainingAmount()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(tx1.getWorkerReceivedAmount()).isEqualByComparingTo(new BigDecimal("100000"));
    }

    @Test
    @DisplayName("BUG-09: Chặn EO khai báo thanh toán khi Assignment ở trạng thái PENDING / CONFIRMED / CANCELLED / NO_SHOW")
    void shouldRejectDeclarePaymentForIneligibleAssignmentStatuses() {
        DeclarePaymentRequestDto req = DeclarePaymentRequestDto.builder()
                .assignmentId(assignment.getAssignmentId())
                .declaredAmount(new BigDecimal("220000"))
                .paymentMethod("BANK_TRANSFER")
                .build();
        when(assignmentRepository.findByIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(assignment));

        for (com.cani.entity.enums.AssignmentStatus badStatus : java.util.List.of(
                com.cani.entity.enums.AssignmentStatus.PENDING,
                com.cani.entity.enums.AssignmentStatus.CONFIRMED,
                com.cani.entity.enums.AssignmentStatus.CANCELLED,
                com.cani.entity.enums.AssignmentStatus.NO_SHOW
        )) {
            assignment.setStatus(badStatus);
            assertThatThrownBy(() -> directPaymentService.declarePayment(eo.getEoId(), req))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("chưa đủ điều kiện");
        }

        verify(paymentRepository, never()).save(any());
    }

    @Test
    @DisplayName("BUG-09: Chặn EO khai báo thanh toán khi CHECKED_IN nhưng chưa eoConfirmed; cho phép khi eoConfirmed = true")
    void shouldRequireEoConfirmedForCheckedInAssignment() {
        assignment.setStatus(com.cani.entity.enums.AssignmentStatus.CHECKED_IN);
        assignment.setEoConfirmed(false);

        DeclarePaymentRequestDto req = DeclarePaymentRequestDto.builder()
                .assignmentId(assignment.getAssignmentId())
                .declaredAmount(new BigDecimal("220000"))
                .paymentMethod("BANK_TRANSFER")
                .build();

        when(assignmentRepository.findByIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(assignment));

        assertThatThrownBy(() -> directPaymentService.declarePayment(eo.getEoId(), req))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Duyệt công");
        verify(paymentRepository, never()).save(any());

        assignment.setEoConfirmed(true);
        when(paymentRepository.findByAssignmentIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(initialPayment));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        PaymentResponseDto res = directPaymentService.declarePayment(eo.getEoId(), req);
        assertThat(res.getStatus()).isEqualTo(PaymentStatus.DECLARED_PENDING_WORKER);
    }

    @Test
    @DisplayName("BUG-09: Chặn EO khác khai báo thanh toán trước khi tạo Payment")
    void shouldRejectDeclarePaymentFromAnotherEoBeforeCreatingPayment() {
        UUID otherEoId = UUID.randomUUID();
        DeclarePaymentRequestDto req = DeclarePaymentRequestDto.builder()
                .assignmentId(assignment.getAssignmentId())
                .declaredAmount(new BigDecimal("220000"))
                .paymentMethod("BANK_TRANSFER")
                .build();

        when(assignmentRepository.findByIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(assignment));

        assertThatThrownBy(() -> directPaymentService.declarePayment(otherEoId, req))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        verify(paymentRepository, never()).save(any());
    }

    @Test
    @DisplayName("Regression: createInitialPayment bỏ qua phân công chưa điểm danh (CONFIRMED/NO_SHOW/CANCELLED hoặc thiếu checkinTime)")
    void shouldSkipCreateInitialPaymentWhenNotAttendedOrMissingCheckin() {
        AttendanceLogRepository attRepo = mock(AttendanceLogRepository.class);
        org.springframework.test.util.ReflectionTestUtils.setField(directPaymentService, "attendanceLogRepository", attRepo);

        assignment.setStatus(AssignmentStatus.CONFIRMED);
        assertThat(directPaymentService.createInitialPayment(assignment)).isNull();

        assignment.setStatus(AssignmentStatus.NO_SHOW);
        assertThat(directPaymentService.createInitialPayment(assignment)).isNull();

        assignment.setStatus(AssignmentStatus.CANCELLED);
        assertThat(directPaymentService.createInitialPayment(assignment)).isNull();

        assignment.setStatus(AssignmentStatus.CHECKED_IN);
        when(attRepo.findByShiftAssignment_AssignmentId(assignment.getAssignmentId())).thenReturn(Optional.empty());
        assertThat(directPaymentService.createInitialPayment(assignment)).isNull();

        verify(paymentRepository, never()).save(any());
    }

    @Test
    @DisplayName("Regression: deleteUndeclaredPaymentForAssignment chỉ xóa NOT_DECLARED chưa có tiền và chưa có giao dịch")
    void shouldDeleteOnlyUndeclaredEmptyPaymentOnNoShowOrCancel() {
        PaymentTransactionRepository txRepo = mock(PaymentTransactionRepository.class);
        org.springframework.test.util.ReflectionTestUtils.setField(directPaymentService, "paymentTransactionRepository", txRepo);

        initialPayment.setStatus(PaymentStatus.NOT_DECLARED);
        initialPayment.setDeclaredAmount(null);
        initialPayment.setConfirmedReceivedAmount(BigDecimal.ZERO);
        when(paymentRepository.findByAssignmentId(assignment.getAssignmentId())).thenReturn(Optional.of(initialPayment));
        when(txRepo.findByPayment_PaymentIdOrderBySequenceNoAsc(initialPayment.getPaymentId())).thenReturn(java.util.List.of());

        directPaymentService.deleteUndeclaredPaymentForAssignment(assignment.getAssignmentId());
        verify(paymentRepository, times(1)).delete(initialPayment);

        initialPayment.setStatus(PaymentStatus.DECLARED_PENDING_WORKER);
        initialPayment.setDeclaredAmount(new BigDecimal("220000"));
        directPaymentService.deleteUndeclaredPaymentForAssignment(assignment.getAssignmentId());
        verify(paymentRepository, times(1)).delete(initialPayment);
    }

    @Test
    @DisplayName("Regression: declarePayment chặn CONFIRMED/PENDING/NO_SHOW/CANCELLED, thiếu checkinTime, và thiếu eoConfirmed (kể cả COMPLETED)")
    void shouldRejectDeclarePaymentForNonAttendedOrUnconfirmedAssignments() {
        AttendanceLogRepository attRepo = mock(AttendanceLogRepository.class);
        org.springframework.test.util.ReflectionTestUtils.setField(directPaymentService, "attendanceLogRepository", attRepo);

        DeclarePaymentRequestDto req = DeclarePaymentRequestDto.builder()
                .assignmentId(assignment.getAssignmentId())
                .declaredAmount(new BigDecimal("220000"))
                .paymentMethod("CASH")
                .build();
        when(assignmentRepository.findByIdForUpdate(assignment.getAssignmentId())).thenReturn(Optional.of(assignment));

        for (AssignmentStatus blocked : new AssignmentStatus[]{
                AssignmentStatus.CONFIRMED, AssignmentStatus.PENDING, AssignmentStatus.NO_SHOW, AssignmentStatus.CANCELLED
        }) {
            assignment.setStatus(blocked);
            assignment.setEoConfirmed(true);
            assertThatThrownBy(() -> directPaymentService.declarePayment(eo.getEoId(), req))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("chưa điểm danh vào ca hoặc đã hủy/vắng mặt");
        }

        assignment.setStatus(AssignmentStatus.CHECKED_IN);
        assignment.setEoConfirmed(true);
        when(attRepo.findByShiftAssignment_AssignmentId(assignment.getAssignmentId())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> directPaymentService.declarePayment(eo.getEoId(), req))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("chưa điểm danh vào ca");

        AttendanceLog validLog = AttendanceLog.builder()
                .shiftAssignment(assignment)
                .checkinTime(Instant.now().minus(3, ChronoUnit.HOURS))
                .build();
        when(attRepo.findByShiftAssignment_AssignmentId(assignment.getAssignmentId())).thenReturn(Optional.of(validLog));

        assignment.setStatus(AssignmentStatus.CHECKED_IN);
        assignment.setEoConfirmed(false);
        assertThatThrownBy(() -> directPaymentService.declarePayment(eo.getEoId(), req))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Duyệt công");

        assignment.setStatus(AssignmentStatus.COMPLETED);
        assignment.setEoConfirmed(false);
        assertThatThrownBy(() -> directPaymentService.declarePayment(eo.getEoId(), req))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Duyệt công");

        verify(paymentRepository, never()).save(any());
    }

    @Test
    @DisplayName("Regression: markOverduePaymentsUnverifiedAt bỏ qua các khoản NOT_DECLARED của ca chưa điểm danh / NO_SHOW / CANCELLED")
    void shouldSkipNonAttendedPaymentsInOverdueUnverifiedJob() {
        ShiftRepository shiftRepo = mock(ShiftRepository.class);
        AttendanceLogRepository attRepo = mock(AttendanceLogRepository.class);
        org.springframework.test.util.ReflectionTestUtils.setField(directPaymentService, "shiftRepository", shiftRepo);
        org.springframework.test.util.ReflectionTestUtils.setField(directPaymentService, "attendanceLogRepository", attRepo);

        Instant now = Instant.now();
        Shift oldShift = Shift.builder().shiftId(UUID.randomUUID()).endTime(now.minus(10, ChronoUnit.DAYS)).build();

        UUID attendedId = UUID.randomUUID();
        UUID zeroObligationId = UUID.randomUUID();
        UUID noShowId = UUID.randomUUID();
        UUID cancelledId = UUID.randomUUID();
        UUID confirmedId = UUID.randomUUID();

        ShiftAssignment attendedSa = ShiftAssignment.builder().assignmentId(attendedId).status(AssignmentStatus.COMPLETED).build();
        ShiftAssignment zeroObligationSa = ShiftAssignment.builder().assignmentId(zeroObligationId).status(AssignmentStatus.COMPLETED).build();
        ShiftAssignment noShowSa = ShiftAssignment.builder().assignmentId(noShowId).status(AssignmentStatus.NO_SHOW).build();
        ShiftAssignment cancelledSa = ShiftAssignment.builder().assignmentId(cancelledId).status(AssignmentStatus.CANCELLED).build();
        ShiftAssignment confirmedSa = ShiftAssignment.builder().assignmentId(confirmedId).status(AssignmentStatus.CONFIRMED).build();

        Payment attendedPay = Payment.builder().paymentId(UUID.randomUUID()).shiftId(oldShift.getShiftId())
                .assignmentId(attendedId).eventOrganizer(eo).worker(worker)
                .agreedAmount(new BigDecimal("220000")).status(PaymentStatus.NOT_DECLARED).build();
        Payment zeroObligationPay = Payment.builder().paymentId(UUID.randomUUID()).shiftId(oldShift.getShiftId())
                .assignmentId(zeroObligationId).eventOrganizer(eo).worker(worker)
                .agreedAmount(BigDecimal.ZERO).status(PaymentStatus.NOT_DECLARED).build();
        Payment noShowPay = Payment.builder().paymentId(UUID.randomUUID()).shiftId(oldShift.getShiftId())
                .assignmentId(noShowId).eventOrganizer(eo).worker(worker)
                .agreedAmount(new BigDecimal("220000")).status(PaymentStatus.NOT_DECLARED).build();
        Payment cancelledPay = Payment.builder().paymentId(UUID.randomUUID()).shiftId(oldShift.getShiftId())
                .assignmentId(cancelledId).eventOrganizer(eo).worker(worker)
                .agreedAmount(new BigDecimal("220000")).status(PaymentStatus.NOT_DECLARED).build();
        Payment confirmedPay = Payment.builder().paymentId(UUID.randomUUID()).shiftId(oldShift.getShiftId())
                .assignmentId(confirmedId).eventOrganizer(eo).worker(worker)
                .agreedAmount(new BigDecimal("220000")).status(PaymentStatus.NOT_DECLARED).build();

        AttendanceLog attendedLog = AttendanceLog.builder()
                .shiftAssignment(attendedSa).checkinTime(now.minus(10, ChronoUnit.DAYS)).build();
        AttendanceLog zeroObligationLog = AttendanceLog.builder()
                .shiftAssignment(zeroObligationSa).checkinTime(now.minus(10, ChronoUnit.DAYS)).build();

        when(paymentRepository.findByStatus(PaymentStatus.NOT_DECLARED))
                .thenReturn(java.util.List.of(attendedPay, zeroObligationPay, noShowPay, cancelledPay, confirmedPay));
        when(shiftRepo.findAllById(anyCollection())).thenReturn(java.util.List.of(oldShift));
        when(assignmentRepository.findAllById(anyCollection()))
                .thenReturn(java.util.List.of(attendedSa, zeroObligationSa, noShowSa, cancelledSa, confirmedSa));
        when(attRepo.findByShiftAssignment_AssignmentIdIn(anyCollection()))
                .thenReturn(java.util.List.of(attendedLog, zeroObligationLog));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        int updated = directPaymentService.markOverduePaymentsUnverifiedAt(now);

        assertThat(updated).isEqualTo(1);
        assertThat(attendedPay.getStatus()).isEqualTo(PaymentStatus.UNVERIFIED);
        assertThat(zeroObligationPay.getStatus()).isEqualTo(PaymentStatus.NOT_DECLARED);
        assertThat(noShowPay.getStatus()).isEqualTo(PaymentStatus.NOT_DECLARED);
        assertThat(cancelledPay.getStatus()).isEqualTo(PaymentStatus.NOT_DECLARED);
        assertThat(confirmedPay.getStatus()).isEqualTo(PaymentStatus.NOT_DECLARED);
    }

    @Test
    @DisplayName("Regression: getPaymentsByEo & getPaymentByAssignment lọc bỏ bản ghi Payment ảo (unpaid non-attended) và gắn metadata điểm danh")
    void shouldFilterPhantomPaymentsAndEnrichAttendanceMetadata() {
        AttendanceLogRepository attRepo = mock(AttendanceLogRepository.class);
        org.springframework.test.util.ReflectionTestUtils.setField(directPaymentService, "attendanceLogRepository", attRepo);

        UUID phantomAssignmentId = UUID.randomUUID();
        ShiftAssignment phantomSa = ShiftAssignment.builder()
                .assignmentId(phantomAssignmentId).shift(shift).worker(worker).status(AssignmentStatus.NO_SHOW).eoConfirmed(false).build();
        Payment phantomPay = Payment.builder()
                .paymentId(UUID.randomUUID()).shiftId(shift.getShiftId()).assignmentId(phantomAssignmentId)
                .eventOrganizer(eo).worker(worker).agreedAmount(new BigDecimal("220000"))
                .status(PaymentStatus.NOT_DECLARED).build();

        Instant checkinTs = Instant.now().minus(4, ChronoUnit.HOURS);
        Instant checkoutTs = Instant.now().minus(1, ChronoUnit.HOURS);
        AttendanceLog validAtt = AttendanceLog.builder()
                .shiftAssignment(assignment).checkinTime(checkinTs).checkoutTime(checkoutTs).build();

        when(paymentRepository.findByEventOrganizer_EoIdOrderByCreatedAtDesc(eo.getEoId()))
                .thenReturn(java.util.List.of(initialPayment, phantomPay));
        when(assignmentRepository.findAllById(anyCollection())).thenReturn(java.util.List.of(assignment, phantomSa));
        when(attRepo.findByShiftAssignment_AssignmentIdIn(anyCollection())).thenReturn(java.util.List.of(validAtt));

        java.util.List<PaymentResponseDto> list = directPaymentService.getPaymentsByEo(eo.getEoId());
        assertThat(list).hasSize(1);
        assertThat(list.get(0).getAssignmentId()).isEqualTo(assignment.getAssignmentId());
        assertThat(list.get(0).getAssignmentStatus()).isEqualTo("COMPLETED");
        assertThat(list.get(0).getCheckinTime()).isEqualTo(checkinTs);
        assertThat(list.get(0).getCheckoutTime()).isEqualTo(checkoutTs);
        assertThat(list.get(0).getEoConfirmed()).isTrue();

        when(paymentRepository.findByAssignmentId(phantomAssignmentId)).thenReturn(Optional.of(phantomPay));
        when(assignmentRepository.findById(phantomAssignmentId)).thenReturn(Optional.of(phantomSa));
        when(attRepo.findByShiftAssignment_AssignmentId(phantomAssignmentId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> directPaymentService.getPaymentByAssignment(phantomAssignmentId, eo.getEoId(), false))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
