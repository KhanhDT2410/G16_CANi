package com.cani.service;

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
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("h2")
@DisplayName("BUG-05 Concurrency Integration Test — Suspend Shift vs Publish Event & Join Invite trên H2")
class SuspendShiftConcurrencyIntegrationTest {

    @Autowired
    private EoEventService eoEventService;

    @Autowired
    private AdminShiftService adminShiftService;

    @Autowired
    private InviteService inviteService;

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
    private InviteRepository inviteRepository;

    @Autowired
    private ShiftAssignmentRepository shiftAssignmentRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    @DisplayName("BUG-05: Concurrent publishEvent() & suspendShift() -> không ghi đè SUSPENDED, không deadlock")
    void concurrentPublishEventAndSuspendShift_DoesNotOverwriteSuspended() throws Exception {
        UUID adminId = UUID.randomUUID();
        UUID eoUserId = UUID.randomUUID();

        List<UUID> ids = transactionTemplate.execute(status -> {
            userRepository.save(User.builder()
                    .userId(adminId).email("admin_sus1_" + adminId + "@cani.vn").fullName("Admin Sus 1")
                    .role(UserRole.ADMIN).status(UserStatus.ACTIVE).build());
            User eoUser = userRepository.save(User.builder()
                    .userId(eoUserId).email("eo_sus1_" + eoUserId + "@cani.vn").fullName("EO Sus 1")
                    .role(UserRole.EVENT_ORGANIZER).status(UserStatus.ACTIVE).build());
            EventOrganizer eo = eoRepository.save(EventOrganizer.builder()
                    .user(eoUser).companyName("EO Sus 1").verificationStatus(VerificationStatus.APPROVED).build());

            Instant start = Instant.now().plus(2, ChronoUnit.DAYS);
            Instant end = start.plus(4, ChronoUnit.HOURS);
            Event ev = eventRepository.save(Event.builder()
                    .eventOrganizer(eo).name("Concurrent Publish Event").venueAddress("HCM")
                    .mode(EventMode.INVITE)
                    .startTime(start).endTime(end)
                    .status(EventStatus.DRAFT).build());
            Shift shift = shiftRepository.save(Shift.builder()
                    .event(ev).jobType("Lễ tân").startTime(start).endTime(end)
                    .requiredWorkers(3).confirmedWorkers(0).remainingWorkers(3)
                    .hourlyWage(new BigDecimal("60000")).status(ShiftStatus.DRAFT).build());
            return List.of(ev.getEventId(), shift.getShiftId());
        });

        UUID eventId = ids.get(0);
        UUID shiftId = ids.get(1);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger publishSucceeded = new AtomicInteger(0);
        AtomicInteger publishRejected = new AtomicInteger(0);
        AtomicInteger suspendSucceeded = new AtomicInteger(0);
        AtomicReference<Throwable> unexpectedError = new AtomicReference<>();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        Callable<Void> taskPublish = () -> {
            ready.countDown();
            start.await(5, TimeUnit.SECONDS);
            try {
                eoEventService.publishEvent(eoUserId, eventId);
                publishSucceeded.incrementAndGet();
            } catch (BadRequestException ex) {
                publishRejected.incrementAndGet();
            } catch (Throwable t) {
                unexpectedError.compareAndSet(null, t);
            }
            return null;
        };
        Callable<Void> taskSuspend = () -> {
            ready.countDown();
            start.await(5, TimeUnit.SECONDS);
            try {
                adminShiftService.suspendShift(adminId, shiftId, "Vi phạm quy định vận hành trong kiểm thử đồng thời");
                suspendSucceeded.incrementAndGet();
            } catch (Throwable t) {
                unexpectedError.compareAndSet(null, t);
            }
            return null;
        };

        Future<Void> f1 = pool.submit(taskPublish);
        Future<Void> f2 = pool.submit(taskSuspend);
        ready.await(5, TimeUnit.SECONDS);
        start.countDown();
        f1.get(15, TimeUnit.SECONDS);
        f2.get(15, TimeUnit.SECONDS);
        pool.shutdown();

        assertThat(unexpectedError.get()).isNull();
        assertThat(suspendSucceeded.get()).isEqualTo(1);
        assertThat(publishSucceeded.get() + publishRejected.get()).isEqualTo(1);

        Shift finalShift = shiftRepository.findById(shiftId).orElseThrow();
        assertThat(finalShift.getStatus()).isEqualTo(ShiftStatus.SUSPENDED);
    }

    @Test
    @DisplayName("BUG-05: Concurrent suspendShift() & joinViaInviteCode() -> không tạo assignment sau khi đình chỉ, không ghi đè SUSPENDED")
    void concurrentSuspendShiftAndJoinViaInviteCode_ConsistentState() throws Exception {
        UUID adminId = UUID.randomUUID();
        UUID eoUserId = UUID.randomUUID();
        UUID workerUserId = UUID.randomUUID();
        String inviteCode = ("SUS" + UUID.randomUUID().toString().replace("-", "").substring(0, 8)).toUpperCase();

        List<UUID> ids = transactionTemplate.execute(status -> {
            userRepository.save(User.builder()
                    .userId(adminId).email("admin_sus2_" + adminId + "@cani.vn").fullName("Admin Sus 2")
                    .role(UserRole.ADMIN).status(UserStatus.ACTIVE).build());
            User eoUser = userRepository.save(User.builder()
                    .userId(eoUserId).email("eo_sus2_" + eoUserId + "@cani.vn").fullName("EO Sus 2")
                    .role(UserRole.EVENT_ORGANIZER).status(UserStatus.ACTIVE).build());
            User wUser = userRepository.save(User.builder()
                    .userId(workerUserId).email("w_sus2_" + workerUserId + "@cani.vn").fullName("Worker Sus 2")
                    .role(UserRole.WORKER).status(UserStatus.ACTIVE).build());

            EventOrganizer eo = eoRepository.save(EventOrganizer.builder()
                    .user(eoUser).companyName("EO Sus 2").verificationStatus(VerificationStatus.APPROVED).build());
            Instant start = Instant.now().plus(2, ChronoUnit.DAYS);
            Instant end = start.plus(4, ChronoUnit.HOURS);
            Event ev = eventRepository.save(Event.builder()
                    .eventOrganizer(eo).name("Concurrent Invite Event").venueAddress("HCM")
                    .mode(EventMode.INVITE)
                    .startTime(start).endTime(end)
                    .status(EventStatus.ACTIVE).build());
            Shift shift = shiftRepository.save(Shift.builder()
                    .event(ev).jobType("Check-in").startTime(start).endTime(end)
                    .requiredWorkers(2).confirmedWorkers(0).remainingWorkers(2)
                    .hourlyWage(new BigDecimal("60000")).status(ShiftStatus.ACTIVE).build());
            Worker worker = workerRepository.save(Worker.builder()
                    .user(wUser).fullName("Worker Sus 2").kycStatus(KycStatus.APPROVED).reliabilityScore(90).build());
            Invite invite = inviteRepository.save(Invite.builder()
                    .event(ev).shift(shift).code(inviteCode).targetType(InviteTargetType.SHIFT)
                    .maxUses(5).usedCount(0).isActive(true)
                    .expiresAt(Instant.now().plus(1, ChronoUnit.DAYS))
                    .build());
            return List.of(shift.getShiftId(), invite.getInviteId(), worker.getWorkerId());
        });

        UUID shiftId = ids.get(0);
        UUID inviteId = ids.get(1);
        UUID workerId = ids.get(2);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger joinSucceeded = new AtomicInteger(0);
        AtomicInteger joinRejected = new AtomicInteger(0);
        AtomicInteger suspendSucceeded = new AtomicInteger(0);
        AtomicReference<Throwable> unexpectedError = new AtomicReference<>();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        Callable<Void> taskJoin = () -> {
            ready.countDown();
            start.await(5, TimeUnit.SECONDS);
            try {
                inviteService.joinViaInviteCode(workerUserId, inviteCode);
                joinSucceeded.incrementAndGet();
            } catch (BadRequestException ex) {
                joinRejected.incrementAndGet();
            } catch (Throwable t) {
                unexpectedError.compareAndSet(null, t);
            }
            return null;
        };
        Callable<Void> taskSuspend = () -> {
            ready.countDown();
            start.await(5, TimeUnit.SECONDS);
            try {
                adminShiftService.suspendShift(adminId, shiftId, "Đình chỉ ca trong lúc worker quét mã mời");
                suspendSucceeded.incrementAndGet();
            } catch (Throwable t) {
                unexpectedError.compareAndSet(null, t);
            }
            return null;
        };

        Future<Void> f1 = pool.submit(taskJoin);
        Future<Void> f2 = pool.submit(taskSuspend);
        ready.await(5, TimeUnit.SECONDS);
        start.countDown();
        f1.get(15, TimeUnit.SECONDS);
        f2.get(15, TimeUnit.SECONDS);
        pool.shutdown();

        assertThat(unexpectedError.get()).isNull();
        assertThat(suspendSucceeded.get()).isEqualTo(1);
        assertThat(joinSucceeded.get() + joinRejected.get()).isEqualTo(1);

        Shift finalShift = shiftRepository.findById(shiftId).orElseThrow();
        Invite finalInvite = inviteRepository.findById(inviteId).orElseThrow();
        boolean hasAssignment = shiftAssignmentRepository
                .findByShift_ShiftIdAndWorker_WorkerId(shiftId, workerId)
                .isPresent();

        assertThat(finalShift.getStatus()).isEqualTo(ShiftStatus.SUSPENDED);
        if (joinRejected.get() == 1) {
            // Suspend hoàn thành trước -> Join bị từ chối sạch
            assertThat(hasAssignment).isFalse();
            assertThat(finalInvite.getUsedCount()).isZero();
            assertThat(finalShift.getConfirmedWorkers()).isZero();
        } else {
            // Join hoàn thành trước -> Admin vẫn đình chỉ được ca
            assertThat(hasAssignment).isTrue();
            assertThat(finalInvite.getUsedCount()).isEqualTo(1);
            assertThat(finalShift.getConfirmedWorkers()).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("BUG-05: Hai Worker cùng joinViaInviteCode() trên mã mời maxUses=1 -> chỉ 1 thành công, usedCount=1")
    void concurrentJoinViaInviteCode_SingleUseInvite_OnlyOneSucceeds() throws Exception {
        UUID eoUserId = UUID.randomUUID();
        UUID w1UserId = UUID.randomUUID();
        UUID w2UserId = UUID.randomUUID();
        String inviteCode = ("ONE" + UUID.randomUUID().toString().replace("-", "").substring(0, 8)).toUpperCase();

        List<UUID> ids = transactionTemplate.execute(status -> {
            User eoUser = userRepository.save(User.builder()
                    .userId(eoUserId).email("eo_one_" + eoUserId + "@cani.vn").fullName("EO One")
                    .role(UserRole.EVENT_ORGANIZER).status(UserStatus.ACTIVE).build());
            User w1User = userRepository.save(User.builder()
                    .userId(w1UserId).email("w1_one_" + w1UserId + "@cani.vn").fullName("Worker One 1")
                    .role(UserRole.WORKER).status(UserStatus.ACTIVE).build());
            User w2User = userRepository.save(User.builder()
                    .userId(w2UserId).email("w2_one_" + w2UserId + "@cani.vn").fullName("Worker One 2")
                    .role(UserRole.WORKER).status(UserStatus.ACTIVE).build());

            EventOrganizer eo = eoRepository.save(EventOrganizer.builder()
                    .user(eoUser).companyName("EO One").verificationStatus(VerificationStatus.APPROVED).build());
            Instant start = Instant.now().plus(2, ChronoUnit.DAYS);
            Instant end = start.plus(4, ChronoUnit.HOURS);
            Event ev = eventRepository.save(Event.builder()
                    .eventOrganizer(eo).name("Single Use Invite Event").venueAddress("HCM")
                    .mode(EventMode.INVITE)
                    .startTime(start).endTime(end)
                    .status(EventStatus.ACTIVE).build());
            Shift shift = shiftRepository.save(Shift.builder()
                    .event(ev).jobType("Check-in").startTime(start).endTime(end)
                    .requiredWorkers(3).confirmedWorkers(0).remainingWorkers(3)
                    .hourlyWage(new BigDecimal("60000")).status(ShiftStatus.ACTIVE).build());
            workerRepository.save(Worker.builder()
                    .user(w1User).fullName("Worker One 1").kycStatus(KycStatus.APPROVED).reliabilityScore(90).build());
            workerRepository.save(Worker.builder()
                    .user(w2User).fullName("Worker One 2").kycStatus(KycStatus.APPROVED).reliabilityScore(90).build());
            Invite invite = inviteRepository.save(Invite.builder()
                    .event(ev).shift(shift).code(inviteCode).targetType(InviteTargetType.SHIFT)
                    .maxUses(1).usedCount(0).isActive(true)
                    .expiresAt(Instant.now().plus(1, ChronoUnit.DAYS))
                    .build());
            return List.of(shift.getShiftId(), invite.getInviteId());
        });

        UUID shiftId = ids.get(0);
        UUID inviteId = ids.get(1);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger rejectedCount = new AtomicInteger(0);
        AtomicReference<Throwable> unexpectedError = new AtomicReference<>();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        Callable<Void> task1 = () -> {
            ready.countDown();
            start.await(5, TimeUnit.SECONDS);
            try {
                inviteService.joinViaInviteCode(w1UserId, inviteCode);
                successCount.incrementAndGet();
            } catch (BadRequestException ex) {
                rejectedCount.incrementAndGet();
            } catch (Throwable t) {
                unexpectedError.compareAndSet(null, t);
            }
            return null;
        };
        Callable<Void> task2 = () -> {
            ready.countDown();
            start.await(5, TimeUnit.SECONDS);
            try {
                inviteService.joinViaInviteCode(w2UserId, inviteCode);
                successCount.incrementAndGet();
            } catch (BadRequestException ex) {
                rejectedCount.incrementAndGet();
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
        assertThat(successCount.get()).isEqualTo(1);
        assertThat(rejectedCount.get()).isEqualTo(1);

        Invite finalInvite = inviteRepository.findById(inviteId).orElseThrow();
        Shift finalShift = shiftRepository.findById(shiftId).orElseThrow();
        assertThat(finalInvite.getUsedCount()).isEqualTo(1);
        assertThat(finalInvite.getIsActive()).isFalse();
        assertThat(finalShift.getConfirmedWorkers()).isEqualTo(1);
    }
}
