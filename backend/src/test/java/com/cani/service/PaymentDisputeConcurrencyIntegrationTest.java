package com.cani.service;

import com.cani.dto.dispute.CreateDisputeRequestDto;
import com.cani.dto.payment.ConfirmPaymentRequestDto;
import com.cani.entity.*;
import com.cani.entity.enums.*;
import com.cani.exception.BadRequestException;
import com.cani.repository.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("h2")
@DisplayName("BUG-10 Concurrency Integration Test — Payment Confirm vs Dispute & Event TotalPaid trên H2")
class PaymentDisputeConcurrencyIntegrationTest {

    @Autowired
    private DirectPaymentService directPaymentService;

    @Autowired
    private DisputeService disputeService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EventOrganizerRepository eoRepository;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private ShiftRepository shiftRepository;

    @Autowired
    private WorkerRepository workerRepository;

    @Autowired
    private ShiftAssignmentRepository assignmentRepository;

    @Autowired
    private AttendanceLogRepository attendanceLogRepository;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private PaymentTransactionRepository paymentTransactionRepository;

    @Autowired
    private DisputeRepository disputeRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    @DisplayName("BUG-10: Worker confirm NOT_RECEIVED đồng thời với createDispute() -> không deadlock, chỉ có 1 Dispute mở")
    void concurrentConfirmNotReceivedAndCreateDispute_NoDeadlockAndSingleDispute() throws Exception {
        UUID eoUserId = UUID.randomUUID();
        UUID wUserId = UUID.randomUUID();

        List<UUID> ids = transactionTemplate.execute(status -> {
            User eoUser = userRepository.save(User.builder()
                    .userId(eoUserId).email("eo_pay1_" + eoUserId + "@cani.vn").fullName("EO Pay 1")
                    .role(UserRole.EVENT_ORGANIZER).status(UserStatus.ACTIVE).build());
            User wUser = userRepository.save(User.builder()
                    .userId(wUserId).email("w_pay1_" + wUserId + "@cani.vn").fullName("Worker Pay 1")
                    .role(UserRole.WORKER).status(UserStatus.ACTIVE).build());

            EventOrganizer eo = eoRepository.save(EventOrganizer.builder()
                    .user(eoUser).companyName("EO Pay 1").verificationStatus(VerificationStatus.APPROVED).build());
            Instant start = Instant.now().minus(1, ChronoUnit.DAYS);
            Instant end = Instant.now().minus(12, ChronoUnit.HOURS);
            Event ev = eventRepository.save(Event.builder()
                    .eventOrganizer(eo).name("Concurrent Pay Event 1").venueAddress("HCM")
                    .startTime(start).endTime(end).status(EventStatus.ACTIVE).build());
            Shift shift = shiftRepository.save(Shift.builder()
                    .event(ev).jobType("MC").startTime(start).endTime(end).requiredWorkers(1)
                    .hourlyWage(new BigDecimal("100000")).status(ShiftStatus.COMPLETED).build());
            Worker w = workerRepository.save(Worker.builder()
                    .user(wUser).fullName("Worker Pay 1").kycStatus(KycStatus.APPROVED).build());
            ShiftAssignment sa = assignmentRepository.save(ShiftAssignment.builder()
                    .shift(shift).worker(w).status(AssignmentStatus.COMPLETED).eoConfirmed(true).build());
            attendanceLogRepository.save(AttendanceLog.builder()
                    .shiftAssignment(sa).worker(w).checkinTime(start).checkoutTime(end)
                    .attendanceStatus(AttendanceStatus.CHECKED_OUT).build());
            Payment payment = paymentRepository.save(Payment.builder()
                    .assignmentId(sa.getAssignmentId())
                    .shiftId(shift.getShiftId())
                    .eventId(ev.getEventId())
                    .eventOrganizer(eo)
                    .worker(w)
                    .agreedAmount(new BigDecimal("300000"))
                    .declaredAmount(new BigDecimal("300000"))
                    .confirmedReceivedAmount(BigDecimal.ZERO)
                    .remainingAmount(new BigDecimal("300000"))
                    .status(PaymentStatus.DECLARED_PENDING_WORKER)
                    .paymentMethod("BANK_TRANSFER")
                    .build());
            paymentTransactionRepository.save(PaymentTransaction.builder()
                    .payment(payment)
                    .assignmentId(sa.getAssignmentId())
                    .sequenceNo(1)
                    .declaredAmount(new BigDecimal("300000"))
                    .paymentMethod("BANK_TRANSFER")
                    .declaredAt(Instant.now().minus(1, ChronoUnit.HOURS))
                    .build());
            return List.of(sa.getAssignmentId(), w.getWorkerId());
        });

        UUID assignmentId = ids.get(0);
        UUID workerId = ids.get(1);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicReference<Throwable> unexpectedError = new AtomicReference<>();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        Callable<Void> taskConfirm = () -> {
            ready.countDown();
            start.await(5, TimeUnit.SECONDS);
            try {
                directPaymentService.confirmPayment(workerId, assignmentId, ConfirmPaymentRequestDto.builder()
                        .confirmStatus("NOT_RECEIVED")
                        .comment("Tôi vẫn chưa nhận được tiền chuyển khoản từ Ban tổ chức cho ca làm việc này.")
                        .build());
            } catch (BadRequestException ignored) {
                // Hợp lệ nếu Dispute được tạo trước và Payment chuyển DISPUTED
            } catch (Throwable t) {
                unexpectedError.compareAndSet(null, t);
            }
            return null;
        };
        Callable<Void> taskDispute = () -> {
            ready.countDown();
            start.await(5, TimeUnit.SECONDS);
            try {
                disputeService.createDispute(eoUserId, CreateDisputeRequestDto.builder()
                        .assignmentId(assignmentId)
                        .type(DisputeType.PAYMENT)
                        .title("EO tạo khiếu nại đối soát đồng thời")
                        .description("EO đã chuyển khoản nhưng hai bên chưa khớp chứng từ thanh toán cho ca làm việc này.")
                        .build());
            } catch (BadRequestException ignored) {
                // Hợp lệ nếu confirmPayment() đã tạo Dispute trước
            } catch (Throwable t) {
                unexpectedError.compareAndSet(null, t);
            }
            return null;
        };

        Future<Void> f1 = pool.submit(taskConfirm);
        Future<Void> f2 = pool.submit(taskDispute);
        ready.await(5, TimeUnit.SECONDS);
        start.countDown();
        f1.get(15, TimeUnit.SECONDS);
        f2.get(15, TimeUnit.SECONDS);
        pool.shutdown();

        assertThat(unexpectedError.get()).isNull();
        List<Dispute> disputes = disputeRepository.findByAssignmentIdOrderByCreatedAtDesc(assignmentId);
        assertThat(disputes).hasSize(1);
    }

    @Test
    @DisplayName("BUG-10: Hai Payment thuộc cùng Event được confirm đồng thời -> Event.totalPaid tính đúng tổng cả 2")
    void concurrentConfirmTwoPaymentsSameEvent_CalculatesExactTotalPaid() throws Exception {
        UUID eoUserId = UUID.randomUUID();
        UUID w1UserId = UUID.randomUUID();
        UUID w2UserId = UUID.randomUUID();

        List<UUID> ids = transactionTemplate.execute(status -> {
            User eoUser = userRepository.save(User.builder()
                    .userId(eoUserId).email("eo_pay2_" + eoUserId + "@cani.vn").fullName("EO Pay 2")
                    .role(UserRole.EVENT_ORGANIZER).status(UserStatus.ACTIVE).build());
            User w1User = userRepository.save(User.builder()
                    .userId(w1UserId).email("w1_pay2_" + w1UserId + "@cani.vn").fullName("Worker Pay 2a")
                    .role(UserRole.WORKER).status(UserStatus.ACTIVE).build());
            User w2User = userRepository.save(User.builder()
                    .userId(w2UserId).email("w2_pay2_" + w2UserId + "@cani.vn").fullName("Worker Pay 2b")
                    .role(UserRole.WORKER).status(UserStatus.ACTIVE).build());

            EventOrganizer eo = eoRepository.save(EventOrganizer.builder()
                    .user(eoUser).companyName("EO Pay 2").verificationStatus(VerificationStatus.APPROVED).build());
            Instant start = Instant.now().minus(1, ChronoUnit.DAYS);
            Instant end = Instant.now().minus(12, ChronoUnit.HOURS);
            Event ev = eventRepository.save(Event.builder()
                    .eventOrganizer(eo).name("Concurrent Pay Event 2").venueAddress("HCM")
                    .totalPaid(BigDecimal.ZERO)
                    .startTime(start).endTime(end).status(EventStatus.ACTIVE).build());
            Shift shift = shiftRepository.save(Shift.builder()
                    .event(ev).jobType("MC").startTime(start).endTime(end).requiredWorkers(2)
                    .hourlyWage(new BigDecimal("100000")).status(ShiftStatus.COMPLETED).build());
            Worker w1 = workerRepository.save(Worker.builder()
                    .user(w1User).fullName("Worker Pay 2a").kycStatus(KycStatus.APPROVED).build());
            Worker w2 = workerRepository.save(Worker.builder()
                    .user(w2User).fullName("Worker Pay 2b").kycStatus(KycStatus.APPROVED).build());

            ShiftAssignment sa1 = assignmentRepository.save(ShiftAssignment.builder()
                    .shift(shift).worker(w1).status(AssignmentStatus.COMPLETED).eoConfirmed(true).build());
            ShiftAssignment sa2 = assignmentRepository.save(ShiftAssignment.builder()
                    .shift(shift).worker(w2).status(AssignmentStatus.COMPLETED).eoConfirmed(true).build());
            attendanceLogRepository.save(AttendanceLog.builder()
                    .shiftAssignment(sa1).worker(w1).checkinTime(start).checkoutTime(end)
                    .attendanceStatus(AttendanceStatus.CHECKED_OUT).build());
            attendanceLogRepository.save(AttendanceLog.builder()
                    .shiftAssignment(sa2).worker(w2).checkinTime(start).checkoutTime(end)
                    .attendanceStatus(AttendanceStatus.CHECKED_OUT).build());

            Payment p1 = paymentRepository.save(Payment.builder()
                    .assignmentId(sa1.getAssignmentId()).shiftId(shift.getShiftId()).eventId(ev.getEventId())
                    .eventOrganizer(eo).worker(w1)
                    .agreedAmount(new BigDecimal("200000")).declaredAmount(new BigDecimal("200000"))
                    .confirmedReceivedAmount(BigDecimal.ZERO).remainingAmount(new BigDecimal("200000"))
                    .status(PaymentStatus.DECLARED_PENDING_WORKER).paymentMethod("BANK_TRANSFER").build());
            paymentTransactionRepository.save(PaymentTransaction.builder()
                    .payment(p1).assignmentId(sa1.getAssignmentId()).sequenceNo(1)
                    .declaredAmount(new BigDecimal("200000")).paymentMethod("BANK_TRANSFER")
                    .declaredAt(Instant.now().minus(1, ChronoUnit.HOURS)).build());

            Payment p2 = paymentRepository.save(Payment.builder()
                    .assignmentId(sa2.getAssignmentId()).shiftId(shift.getShiftId()).eventId(ev.getEventId())
                    .eventOrganizer(eo).worker(w2)
                    .agreedAmount(new BigDecimal("350000")).declaredAmount(new BigDecimal("350000"))
                    .confirmedReceivedAmount(BigDecimal.ZERO).remainingAmount(new BigDecimal("350000"))
                    .status(PaymentStatus.DECLARED_PENDING_WORKER).paymentMethod("BANK_TRANSFER").build());
            paymentTransactionRepository.save(PaymentTransaction.builder()
                    .payment(p2).assignmentId(sa2.getAssignmentId()).sequenceNo(1)
                    .declaredAmount(new BigDecimal("350000")).paymentMethod("BANK_TRANSFER")
                    .declaredAt(Instant.now().minus(1, ChronoUnit.HOURS)).build());

            return List.of(ev.getEventId(), sa1.getAssignmentId(), w1.getWorkerId(), sa2.getAssignmentId(), w2.getWorkerId());
        });

        UUID eventId = ids.get(0);
        UUID sa1Id = ids.get(1);
        UUID w1Id = ids.get(2);
        UUID sa2Id = ids.get(3);
        UUID w2Id = ids.get(4);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicReference<Throwable> unexpectedError = new AtomicReference<>();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        Callable<Void> task1 = () -> {
            ready.countDown();
            start.await(5, TimeUnit.SECONDS);
            try {
                directPaymentService.confirmPayment(w1Id, sa1Id, ConfirmPaymentRequestDto.builder()
                        .confirmStatus("RECEIVED_FULL").build());
            } catch (Throwable t) {
                unexpectedError.compareAndSet(null, t);
            }
            return null;
        };
        Callable<Void> task2 = () -> {
            ready.countDown();
            start.await(5, TimeUnit.SECONDS);
            try {
                directPaymentService.confirmPayment(w2Id, sa2Id, ConfirmPaymentRequestDto.builder()
                        .confirmStatus("RECEIVED_FULL").build());
            } catch (Throwable t) {
                unexpectedError.compareAndSet(null, t);
            }
            return null;
        };

        Future<Void> f1 = pool.submit(task1);
        Future<Void> f2 = pool.submit(task2);
        ready.await(5, TimeUnit.SECONDS);
        start.countDown();
        f1.get(15, TimeUnit.SECONDS);
        f2.get(15, TimeUnit.SECONDS);
        pool.shutdown();

        assertThat(unexpectedError.get()).isNull();
        Event updatedEvent = eventRepository.findById(eventId).orElseThrow();
        assertThat(updatedEvent.getTotalPaid()).isEqualByComparingTo(new BigDecimal("550000"));
    }
}
