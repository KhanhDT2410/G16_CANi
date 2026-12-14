package com.cani.service;

import com.cani.dto.dispute.CreateDisputeRequestDto;
import com.cani.dto.dispute.EscalateDisputeRequestDto;
import com.cani.dto.dispute.IssueDecisionRequestDto;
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
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("h2")
@DisplayName("BUG-02 & BUG-03 Concurrency Integration Test — Kiểm chứng PESSIMISTIC_WRITE trên H2")
class DisputeConcurrencyIntegrationTest {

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
    private DisputeRepository disputeRepository;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    @DisplayName("BUG-02: Hai luồng EO & Worker cùng escalateDispute() đồng thời -> chỉ 1 thành công, không gửi trùng Notification cho Admin")
    void concurrentEscalateDispute_OnlyOneSucceedsAndNotifiesOnce() throws Exception {
        UUID adminId = UUID.randomUUID();
        UUID eoUserId = UUID.randomUUID();
        UUID workerUserId = UUID.randomUUID();

        UUID disputeId = transactionTemplate.execute(status -> {
            userRepository.save(User.builder()
                    .userId(adminId).email("adm_" + adminId + "@cani.vn").fullName("Admin Test")
                    .role(UserRole.ADMIN).status(UserStatus.ACTIVE).build());
            User eoUser = userRepository.save(User.builder()
                    .userId(eoUserId).email("eo_" + eoUserId + "@cani.vn").fullName("EO Test")
                    .role(UserRole.EVENT_ORGANIZER).status(UserStatus.ACTIVE).build());
            User wUser = userRepository.save(User.builder()
                    .userId(workerUserId).email("w_" + workerUserId + "@cani.vn").fullName("Worker Test")
                    .role(UserRole.WORKER).status(UserStatus.ACTIVE).build());

            EventOrganizer eo = eoRepository.save(EventOrganizer.builder()
                    .user(eoUser).companyName("Concurrent EO").verificationStatus(VerificationStatus.APPROVED).build());
            Event ev = eventRepository.save(Event.builder()
                    .eventOrganizer(eo).name("Concurrent Event").venueAddress("HCM")
                    .startTime(Instant.now().minus(2, ChronoUnit.DAYS)).endTime(Instant.now().minus(1, ChronoUnit.DAYS))
                    .status(EventStatus.ACTIVE).build());
            Shift shift = shiftRepository.save(Shift.builder()
                    .event(ev).jobType("MC").startTime(Instant.now().minus(2, ChronoUnit.DAYS))
                    .endTime(Instant.now().minus(1, ChronoUnit.DAYS)).requiredWorkers(1)
                    .hourlyWage(new BigDecimal("50000")).status(ShiftStatus.COMPLETED).build());
            Worker w = workerRepository.save(Worker.builder()
                    .user(wUser).fullName("Worker Test").kycStatus(KycStatus.APPROVED).build());
            ShiftAssignment sa = assignmentRepository.save(ShiftAssignment.builder()
                    .shift(shift).worker(w).status(AssignmentStatus.COMPLETED).build());

            Dispute d = disputeRepository.save(Dispute.builder()
                    .assignmentId(sa.getAssignmentId())
                    .complainantId(workerUserId)
                    .respondentId(eoUserId)
                    .type(DisputeType.PAYMENT)
                    .title("Tranh chấp đồng thời")
                    .description("Mô tả tranh chấp đủ 50 ký tự cho kiểm thử đồng thời PESSIMISTIC_WRITE.")
                    .status(DisputeStatus.RESOLVED)
                    .resolvedAt(Instant.now().minus(1, ChronoUnit.HOURS))
                    .slaDeadline(Instant.now().plus(6, ChronoUnit.DAYS))
                    .build());
            return d.getDisputeId();
        });

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger badRequestCount = new AtomicInteger(0);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        Callable<Void> taskEo = () -> {
            ready.countDown();
            start.await(5, TimeUnit.SECONDS);
            try {
                disputeService.escalateDispute(disputeId, eoUserId,
                        EscalateDisputeRequestDto.builder().reason("EO kháng nghị đồng thời.").build());
                successCount.incrementAndGet();
            } catch (BadRequestException ex) {
                badRequestCount.incrementAndGet();
            }
            return null;
        };
        Callable<Void> taskWorker = () -> {
            ready.countDown();
            start.await(5, TimeUnit.SECONDS);
            try {
                disputeService.escalateDispute(disputeId, workerUserId,
                        EscalateDisputeRequestDto.builder().reason("Worker kháng nghị đồng thời.").build());
                successCount.incrementAndGet();
            } catch (BadRequestException ex) {
                badRequestCount.incrementAndGet();
            }
            return null;
        };

        Future<Void> f1 = pool.submit(taskEo);
        Future<Void> f2 = pool.submit(taskWorker);
        ready.await(5, TimeUnit.SECONDS);
        start.countDown();
        f1.get(15, TimeUnit.SECONDS);
        f2.get(15, TimeUnit.SECONDS);
        pool.shutdown();

        assertThat(successCount.get()).isEqualTo(1);
        assertThat(badRequestCount.get()).isEqualTo(1);

        long adminNotifCount = notificationRepository.findAll().stream()
                .filter(n -> n.getUser() != null && adminId.equals(n.getUser().getUserId())
                        && disputeId.equals(n.getReferenceId()))
                .count();
        assertThat(adminNotifCount).isEqualTo(1L);
    }

    @Test
    @DisplayName("BUG-03: Hai luồng EO & Worker cùng createDispute() trên 1 Assignment -> chỉ 1 thành công")
    void concurrentCreateDispute_OnlyOneSucceeds() throws Exception {
        UUID eoUserId = UUID.randomUUID();
        UUID workerUserId = UUID.randomUUID();

        UUID assignmentId = transactionTemplate.execute(status -> {
            User eoUser = userRepository.save(User.builder()
                    .userId(eoUserId).email("eo2_" + eoUserId + "@cani.vn").fullName("EO Test 2")
                    .role(UserRole.EVENT_ORGANIZER).status(UserStatus.ACTIVE).build());
            User wUser = userRepository.save(User.builder()
                    .userId(workerUserId).email("w2_" + workerUserId + "@cani.vn").fullName("Worker Test 2")
                    .role(UserRole.WORKER).status(UserStatus.ACTIVE).build());

            EventOrganizer eo = eoRepository.save(EventOrganizer.builder()
                    .user(eoUser).companyName("Concurrent EO 2").verificationStatus(VerificationStatus.APPROVED).build());
            Event ev = eventRepository.save(Event.builder()
                    .eventOrganizer(eo).name("Concurrent Event 2").venueAddress("HCM")
                    .startTime(Instant.now().minus(2, ChronoUnit.DAYS)).endTime(Instant.now().minus(1, ChronoUnit.DAYS))
                    .status(EventStatus.ACTIVE).build());
            Shift shift = shiftRepository.save(Shift.builder()
                    .event(ev).jobType("MC").startTime(Instant.now().minus(2, ChronoUnit.DAYS))
                    .endTime(Instant.now().minus(1, ChronoUnit.DAYS)).requiredWorkers(1)
                    .hourlyWage(new BigDecimal("50000")).status(ShiftStatus.COMPLETED).build());
            Worker w = workerRepository.save(Worker.builder()
                    .user(wUser).fullName("Worker Test 2").kycStatus(KycStatus.APPROVED).build());
            return assignmentRepository.save(ShiftAssignment.builder()
                    .shift(shift).worker(w).status(AssignmentStatus.COMPLETED).build()).getAssignmentId();
        });

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger badRequestCount = new AtomicInteger(0);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        Callable<Void> taskEo = () -> {
            ready.countDown();
            start.await(5, TimeUnit.SECONDS);
            try {
                disputeService.createDispute(eoUserId, CreateDisputeRequestDto.builder()
                        .assignmentId(assignmentId).type(DisputeType.WORK_QUALITY)
                        .title("EO tạo tranh chấp đồng thời")
                        .description("Mô tả tranh chấp từ EO đủ 50 ký tự để kiểm thử tạo đồng thời.")
                        .build());
                successCount.incrementAndGet();
            } catch (BadRequestException ex) {
                badRequestCount.incrementAndGet();
            }
            return null;
        };
        Callable<Void> taskWorker = () -> {
            ready.countDown();
            start.await(5, TimeUnit.SECONDS);
            try {
                disputeService.createDispute(workerUserId, CreateDisputeRequestDto.builder()
                        .assignmentId(assignmentId).type(DisputeType.PAYMENT)
                        .title("Worker tạo tranh chấp đồng thời")
                        .description("Mô tả tranh chấp từ Worker đủ 50 ký tự để kiểm thử tạo đồng thời.")
                        .build());
                successCount.incrementAndGet();
            } catch (BadRequestException ex) {
                badRequestCount.incrementAndGet();
            }
            return null;
        };

        Future<Void> f1 = pool.submit(taskEo);
        Future<Void> f2 = pool.submit(taskWorker);
        ready.await(5, TimeUnit.SECONDS);
        start.countDown();
        f1.get(15, TimeUnit.SECONDS);
        f2.get(15, TimeUnit.SECONDS);
        pool.shutdown();

        assertThat(successCount.get()).isEqualTo(1);
        assertThat(badRequestCount.get()).isEqualTo(1);
        List<Dispute> created = disputeRepository.findByAssignmentIdOrderByCreatedAtDesc(assignmentId);
        assertThat(created).hasSize(1);
    }

    @Test
    @DisplayName("BUG-04: Hai CC cùng issueDecision() đồng thời trên 1 Dispute -> chỉ 1 thành công và trừ RS 1 lần")
    void concurrentIssueDecision_OnlyOneSucceedsAndAppliesPenaltyOnce() throws Exception {
        UUID cc1Id = UUID.randomUUID();
        UUID cc2Id = UUID.randomUUID();
        UUID eoUserId = UUID.randomUUID();
        UUID workerUserId = UUID.randomUUID();

        var ids = transactionTemplate.execute(status -> {
            userRepository.save(User.builder()
                    .userId(cc1Id).email("cc1_" + cc1Id + "@cani.vn").fullName("CC 1")
                    .role(UserRole.CUSTOMER_CARE).status(UserStatus.ACTIVE).build());
            userRepository.save(User.builder()
                    .userId(cc2Id).email("cc2_" + cc2Id + "@cani.vn").fullName("CC 2")
                    .role(UserRole.CUSTOMER_CARE).status(UserStatus.ACTIVE).build());
            User eoUser = userRepository.save(User.builder()
                    .userId(eoUserId).email("eo3_" + eoUserId + "@cani.vn").fullName("EO Test 3")
                    .role(UserRole.EVENT_ORGANIZER).status(UserStatus.ACTIVE).build());
            User wUser = userRepository.save(User.builder()
                    .userId(workerUserId).email("w3_" + workerUserId + "@cani.vn").fullName("Worker Test 3")
                    .role(UserRole.WORKER).status(UserStatus.ACTIVE).build());

            EventOrganizer eo = eoRepository.save(EventOrganizer.builder()
                    .user(eoUser).companyName("Concurrent EO 3").verificationStatus(VerificationStatus.APPROVED).build());
            Event ev = eventRepository.save(Event.builder()
                    .eventOrganizer(eo).name("Concurrent Event 3").venueAddress("HCM")
                    .startTime(Instant.now().minus(2, ChronoUnit.DAYS)).endTime(Instant.now().minus(1, ChronoUnit.DAYS))
                    .status(EventStatus.ACTIVE).build());
            Shift shift = shiftRepository.save(Shift.builder()
                    .event(ev).jobType("MC").startTime(Instant.now().minus(2, ChronoUnit.DAYS))
                    .endTime(Instant.now().minus(1, ChronoUnit.DAYS)).requiredWorkers(1)
                    .hourlyWage(new BigDecimal("50000")).status(ShiftStatus.COMPLETED).build());
            Worker w = workerRepository.save(Worker.builder()
                    .user(wUser).fullName("Worker Test 3").kycStatus(KycStatus.APPROVED).reliabilityScore(80).build());
            ShiftAssignment sa = assignmentRepository.save(ShiftAssignment.builder()
                    .shift(shift).worker(w).status(AssignmentStatus.COMPLETED).build());

            Dispute d = disputeRepository.save(Dispute.builder()
                    .assignmentId(sa.getAssignmentId())
                    .complainantId(eoUserId)
                    .respondentId(workerUserId)
                    .type(DisputeType.WORK_QUALITY)
                    .title("Tranh chấp ra quyết định đồng thời")
                    .description("Mô tả tranh chấp đủ 50 ký tự cho kiểm thử issueDecision đồng thời.")
                    .status(DisputeStatus.INVESTIGATING)
                    .assignedTo(cc1Id)
                    .slaDeadline(Instant.now().plus(2, ChronoUnit.DAYS))
                    .build());
            return List.of(d.getDisputeId(), w.getWorkerId());
        });

        UUID disputeId = ids.get(0);
        UUID workerId = ids.get(1);
        String validRationale = "Quyết định xử lý tranh chấp hợp lệ dựa trên bằng chứng và lịch sử điểm danh của các bên liên quan trong ca làm việc.";

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger badRequestCount = new AtomicInteger(0);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        Callable<Void> taskCc1 = () -> {
            ready.countDown();
            start.await(5, TimeUnit.SECONDS);
            try {
                disputeService.issueDecision(cc1Id, disputeId, IssueDecisionRequestDto.builder()
                        .outcome(DisputeOutcome.WORKER_FAULT)
                        .rationale(validRationale)
                        .build());
                successCount.incrementAndGet();
            } catch (BadRequestException ex) {
                badRequestCount.incrementAndGet();
            }
            return null;
        };
        Callable<Void> taskCc2 = () -> {
            ready.countDown();
            start.await(5, TimeUnit.SECONDS);
            try {
                disputeService.issueDecision(cc2Id, disputeId, IssueDecisionRequestDto.builder()
                        .outcome(DisputeOutcome.WORKER_FAULT)
                        .rationale(validRationale)
                        .build());
                successCount.incrementAndGet();
            } catch (BadRequestException ex) {
                badRequestCount.incrementAndGet();
            }
            return null;
        };

        Future<Void> f1 = pool.submit(taskCc1);
        Future<Void> f2 = pool.submit(taskCc2);
        ready.await(5, TimeUnit.SECONDS);
        start.countDown();
        f1.get(15, TimeUnit.SECONDS);
        f2.get(15, TimeUnit.SECONDS);
        pool.shutdown();

        assertThat(successCount.get()).isEqualTo(1);
        assertThat(badRequestCount.get()).isEqualTo(1);

        Worker updatedWorker = workerRepository.findById(workerId).orElseThrow();
        assertThat(updatedWorker.getReliabilityScore()).isEqualTo(70);
    }
}
