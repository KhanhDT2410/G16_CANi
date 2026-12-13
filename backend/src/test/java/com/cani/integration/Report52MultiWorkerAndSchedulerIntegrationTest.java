package com.cani.integration;

import com.cani.entity.*;
import com.cani.entity.enums.*;
import com.cani.repository.*;
import com.cani.service.*;
import com.cani.service.ekyc.storage.EkycImageRetentionService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests covering multi-worker UCs (UC57-1, UC71-1)
 * and scheduler/fairness/SLA/push/retention UCs (UC58-1, UC60-1, UC95-1, UC109-1, UC117-2, UC118-2)
 * against real H2 JPA persistence and Spring Security HTTP filters.
 */
@SpringBootTest
@ActiveProfiles("h2")
@AutoConfigureMockMvc
@DisplayName("Report 5.2 Multi-Worker, Fairness & Scheduler Integration Suite")
class Report52MultiWorkerAndSchedulerIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;

    @Autowired private UserRepository userRepository;
    @Autowired private WorkerRepository workerRepository;
    @Autowired private EventOrganizerRepository eoRepository;
    @Autowired private EventRepository eventRepository;
    @Autowired private ShiftRepository shiftRepository;
    @Autowired private ShiftAssignmentRepository assignmentRepository;
    @Autowired private DispatchProposalRepository proposalRepository;
    @Autowired private WorkerEkycVerificationRepository workerEkycRepository;
    @Autowired private SupportTicketRepository ticketRepository;
    @Autowired private SlaAlertLogRepository slaAlertLogRepository;
    @Autowired private ChatMessageRepository chatMessageRepository;
    @Autowired private SupportConversationRepository supportConversationRepository;
    @Autowired private DisputeRepository disputeRepository;
    @Autowired private NotificationRepository notificationRepository;

    @Autowired private MatchingDispatchService matchingDispatchService;
    @Autowired private ShiftLifecycleService shiftLifecycleService;
    @Autowired private UserUnlockScheduler userUnlockScheduler;
    @Autowired private SlaMonitoringService slaMonitoringService;
    @Autowired private NotificationService notificationService;
    @Autowired private ChatRetentionScheduler chatRetentionScheduler;
    @Autowired private EkycImageRetentionService ekycImageRetentionService;

    @MockitoBean private FcmService fcmService;

    @Test
    @DisplayName("UC57-1: Rank two eligible candidates using documented matchScore and breakdown via proposals API")
    void uc57_1_rankTwoEligibleCandidatesUsingDocumentedScore() throws Exception {
        String tag = shortTag();
        EventOrganizer eo = createEo("eo57-" + tag);
        // Same RS/rating/experience, different distances -> Worker1 (0 km) must outrank Worker2 (~5.5 km)
        Worker worker1 = createOnlineWorker("wk57a-" + tag, 10.7769, 106.7009, 5, 95, new BigDecimal("4.90"));
        Worker worker2 = createOnlineWorker("wk57b-" + tag, 10.8260, 106.7009, 5, 95, new BigDecimal("4.90"));

        Shift shift = createMatchingShift(eo, "UC57 Rank " + tag,
                Instant.now().plus(2, ChronoUnit.DAYS),
                Instant.now().plus(2, ChronoUnit.DAYS).plus(4, ChronoUnit.HOURS),
                10.7769, 106.7009, 10);

        int dispatched = matchingDispatchService.dispatchForShift(shift.getShiftId());
        assertThat(dispatched).isGreaterThanOrEqualTo(2);

        double score1 = readProposalScoreForShift(worker1.getUser(), shift.getShiftId());
        double score2 = readProposalScoreForShift(worker2.getUser(), shift.getShiftId());
        assertThat(score1).isGreaterThan(score2);
    }

    @Test
    @DisplayName("UC60-1: Apply fairness boosts to eligible new (<3 shifts) and idle (>=14d) Workers")
    void uc60_1_applyFairnessBoostsToNewAndIdleWorkers() {
        String tag = shortTag();
        EventOrganizer eo = createEo("eo60-" + tag);
        double lat = 10.7769;
        double lng = 106.7009;

        // Place all 3 at identical coordinates & RS/rating
        Worker newWorker = createOnlineWorker("wk60new-" + tag, lat, lng, 2, 85, new BigDecimal("4.50"));
        Worker idleWorker = createOnlineWorker("wk60idle-" + tag, lat, lng, 4, 85, new BigDecimal("4.50"));
        Worker activeWorker = createOnlineWorker("wk60act-" + tag, lat, lng, 4, 85, new BigDecimal("4.50"));

        // Backdate idleWorker.updated_at by 20 days; give activeWorker a recent assignment 2 days ago
        jdbcTemplate.update("UPDATE workers SET updated_at = ? WHERE id = ?",
                java.sql.Timestamp.from(Instant.now().minus(20, ChronoUnit.DAYS)), idleWorker.getWorkerId());

        Shift recentShift = createMatchingShift(eo, "RecentShift " + tag,
                Instant.now().minus(3, ChronoUnit.DAYS),
                Instant.now().minus(2, ChronoUnit.DAYS),
                lat, lng, 1);
        assignmentRepository.saveAndFlush(ShiftAssignment.builder()
                .shift(recentShift)
                .worker(activeWorker)
                .status(AssignmentStatus.COMPLETED)
                .build());

        Shift targetShift = createMatchingShift(eo, "Fairness Target " + tag,
                Instant.now().plus(3, ChronoUnit.DAYS),
                Instant.now().plus(3, ChronoUnit.DAYS).plus(4, ChronoUnit.HOURS),
                lat, lng, 5);

        matchingDispatchService.dispatchForShift(targetShift.getShiftId());

        DispatchProposal pNew = findProposal(targetShift.getShiftId(), newWorker.getWorkerId());
        DispatchProposal pIdle = findProposal(targetShift.getShiftId(), idleWorker.getWorkerId());
        DispatchProposal pAct = findProposal(targetShift.getShiftId(), activeWorker.getWorkerId());

        assertThat(pNew.getScoreBreakdown()).contains("\"newWorkerBonus\":10.0");
        assertThat(pIdle.getScoreBreakdown()).contains("\"idleBonus\":10.0");
        assertThat(pAct.getScoreBreakdown()).contains("\"newWorkerBonus\":0.0").contains("\"idleBonus\":0.0");
        assertThat(pNew.getMatchScore()).isGreaterThan(pAct.getMatchScore());
        assertThat(pIdle.getMatchScore()).isGreaterThan(pAct.getMatchScore());
    }

    @Test
    @DisplayName("UC71-1: Accept group invitation as second Worker and reject invitation beyond maxSize capacity")
    void uc71_1_acceptGroupInviteAndEnforceCapacity() throws Exception {
        String tag = shortTag();
        Worker leader = createOnlineWorker("wk71lead-" + tag, 10.7769, 106.7009, 3, 95, new BigDecimal("4.80"));
        Worker invitee = createOnlineWorker("wk71mem-" + tag, 10.7769, 106.7009, 3, 95, new BigDecimal("4.80"));
        Worker extraWorker = createOnlineWorker("wk71ext-" + tag, 10.7769, 106.7009, 3, 95, new BigDecimal("4.80"));

        // Create group with maxSize = 2
        MvcResult createRes = mockMvc.perform(post("/api/v1/worker-groups")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Squad " + tag,
                                "description", "Capacity test group",
                                "minSize", 2,
                                "maxSize", 2
                        )))
                        .header("Authorization", tokenFor(leader.getUser())))
                .andExpect(status().isCreated())
                .andReturn();
        String groupId = objectMapper.readTree(createRes.getResponse().getContentAsString())
                .path("data").path("groupId").asText();

        // Leader invites invitee -> invitee sees pending invite -> invitee accepts
        mockMvc.perform(post("/api/v1/worker-groups/" + groupId + "/members/invite")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("workerId", invitee.getWorkerId().toString())))
                        .header("Authorization", tokenFor(leader.getUser())))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/worker-groups/my/invites")
                        .header("Authorization", tokenFor(invitee.getUser())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].groupId").value(groupId));

        mockMvc.perform(post("/api/v1/worker-groups/" + groupId + "/join")
                        .header("Authorization", tokenFor(invitee.getUser())))
                .andExpect(status().isOk());

        // Group now has 2/2 active members -> inviting a 3rd worker fails capacity check
        mockMvc.perform(post("/api/v1/worker-groups/" + groupId + "/members/invite")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("workerId", extraWorker.getWorkerId().toString())))
                        .header("Authorization", tokenFor(leader.getUser())))
                .andExpect(status().is4xxClientError());
    }

    @Test
    @DisplayName("UC58-1: Transition shift states on schedule (understaffed alert <4h, IN_PROGRESS, COMPLETED)")
    void uc58_1_shiftLifecycleTransitionsAtControlledClock() {
        String tag = shortTag();
        EventOrganizer eo = createEo("eo58-" + tag);
        Instant base = Instant.now();
        Instant shiftStart = base.plus(2, ChronoUnit.HOURS);
        Instant shiftEnd = base.plus(6, ChronoUnit.HOURS);

        Shift shift = createMatchingShift(eo, "Lifecycle " + tag, shiftStart, shiftEnd, 10.7769, 106.7009, 3);

        // Tick 1 (2h before start < 4h threshold): sends understaffed alert once
        shiftLifecycleService.evaluateShiftsAndEventsLifecycleAt(base);
        Shift afterAlert = shiftRepository.findById(shift.getShiftId()).orElseThrow();
        assertThat(afterAlert.getUnderstaffedAlertSent()).isTrue();
        assertThat(afterAlert.getStatus()).isEqualTo(ShiftStatus.ACTIVE);

        // Tick 2 (at start + 5m): transitions to IN_PROGRESS
        shiftLifecycleService.evaluateShiftsAndEventsLifecycleAt(shiftStart.plus(5, ChronoUnit.MINUTES));
        assertThat(shiftRepository.findById(shift.getShiftId()).orElseThrow().getStatus())
                .isEqualTo(ShiftStatus.IN_PROGRESS);

        // Tick 3 (at end + 5m): transitions to COMPLETED
        shiftLifecycleService.evaluateShiftsAndEventsLifecycleAt(shiftEnd.plus(5, ChronoUnit.MINUTES));
        assertThat(shiftRepository.findById(shift.getShiftId()).orElseThrow().getStatus())
                .isEqualTo(ShiftStatus.COMPLETED);
    }

    @Test
    @DisplayName("UC95-1: Unlock expired temporary account restriction while keeping active future locks")
    void uc95_1_unlockExpiredRestrictionOnly() throws Exception {
        String tag = shortTag();
        User expiredLocked = userRepository.saveAndFlush(User.builder()
                .userId(UUID.randomUUID())
                .email("uc95exp-" + tag + "@cani.test")
                .fullName("Expired Lock")
                .role(UserRole.WORKER)
                .status(UserStatus.LOCKED)
                .lockUntil(Instant.now().minus(10, ChronoUnit.MINUTES))
                .emailVerified(true)
                .build());
        User activeLocked = userRepository.saveAndFlush(User.builder()
                .userId(UUID.randomUUID())
                .email("uc95fut-" + tag + "@cani.test")
                .fullName("Future Lock")
                .role(UserRole.WORKER)
                .status(UserStatus.LOCKED)
                .lockUntil(Instant.now().plus(2, ChronoUnit.HOURS))
                .emailVerified(true)
                .build());

        // Before unlock: locked user cannot access protected profile
        mockMvc.perform(get("/api/auth/me").header("Authorization", tokenFor(expiredLocked)))
                .andExpect(status().is4xxClientError());

        int unlocked = userUnlockScheduler.autoUnlockExpiredUsers();
        assertThat(unlocked).isGreaterThanOrEqualTo(1);

        assertThat(userRepository.findById(expiredLocked.getUserId()).orElseThrow().getStatus())
                .isEqualTo(UserStatus.ACTIVE);
        assertThat(userRepository.findById(activeLocked.getUserId()).orElseThrow().getStatus())
                .isEqualTo(UserStatus.LOCKED);

        // After unlock: restored access returns 200 OK
        mockMvc.perform(get("/api/auth/me").header("Authorization", tokenFor(expiredLocked)))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("UC109-1: Prioritize at-risk SLA work and issue exactly one SLA breach alert")
    void uc109_1_prioritizeAtRiskQueueAndIssueSingleBreachAlert() throws Exception {
        String tag = shortTag();
        User requester = userRepository.saveAndFlush(User.builder()
                .userId(UUID.randomUUID())
                .email("uc109req-" + tag + "@cani.test")
                .fullName("Ticket User")
                .role(UserRole.WORKER)
                .status(UserStatus.ACTIVE)
                .build());
        User ccUser = userRepository.saveAndFlush(User.builder()
                .userId(UUID.randomUUID())
                .email("uc109cc-" + tag + "@cani.test")
                .fullName("CC Reviewer")
                .role(UserRole.CUSTOMER_CARE)
                .status(UserStatus.ACTIVE)
                .build());

        SupportTicket overdue = ticketRepository.saveAndFlush(SupportTicket.builder()
                .referenceNo("TK-OVER-" + tag)
                .userId(requester.getUserId())
                .category(TicketCategory.BILLING)
                .priority(TicketPriority.HIGH)
                .subject("Overdue billing ticket " + tag)
                .description("SLA breached 2 hours ago")
                .status(TicketStatus.OPEN)
                .assignedTo(ccUser.getUserId())
                .slaDeadline(Instant.now().minus(2, ChronoUnit.HOURS))
                .build());
        SupportTicket future = ticketRepository.saveAndFlush(SupportTicket.builder()
                .referenceNo("TK-NORM-" + tag)
                .userId(requester.getUserId())
                .category(TicketCategory.OTHER)
                .priority(TicketPriority.LOW)
                .subject("Normal ticket " + tag)
                .description("Plenty of SLA left")
                .status(TicketStatus.OPEN)
                .assignedTo(ccUser.getUserId())
                .slaDeadline(Instant.now().plus(24, ChronoUnit.HOURS))
                .build());

        // CC queue orders overdue before normal future ticket
        MvcResult queueRes = mockMvc.perform(get("/api/v1/admin/support/tickets/queue")
                        .header("Authorization", tokenFor(ccUser)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode content = objectMapper.readTree(queueRes.getResponse().getContentAsString())
                .path("data");
        int idxOverdue = -1;
        int idxFuture = -1;
        for (int i = 0; i < content.size(); i++) {
            String id = content.get(i).path("id").asText();
            if (id.equals(overdue.getId().toString())) idxOverdue = i;
            if (id.equals(future.getId().toString())) idxFuture = i;
        }
        assertThat(idxOverdue).isGreaterThanOrEqualTo(0);
        assertThat(idxFuture).isGreaterThan(idxOverdue);

        // Scan twice -> only 1 alert logged for the overdue ticket (idempotent)
        slaMonitoringService.scanAndAlertOverdueSla();
        long alertsAfterFirst = slaAlertLogRepository.findAll().stream()
                .filter(a -> overdue.getId().equals(a.getEntityId())).count();
        slaMonitoringService.scanAndAlertOverdueSla();
        long alertsAfterSecond = slaAlertLogRepository.findAll().stream()
                .filter(a -> overdue.getId().equals(a.getEntityId())).count();

        assertThat(alertsAfterFirst).isEqualTo(1);
        assertThat(alertsAfterSecond).isEqualTo(1);
    }

    @Test
    @DisplayName("UC117-2: Suppress proposal push notification when Worker is Offline")
    void uc117_2_suppressProposalPushWhenWorkerOffline() {
        String tag = shortTag();
        Worker offlineWorker = createOnlineWorker("wk117-" + tag, 10.7769, 106.7009, 2, 95, new BigDecimal("4.80"));
        offlineWorker.setIsOnline(false);
        workerRepository.saveAndFlush(offlineWorker);

        Notification suppressed = notificationService.createAndSend(
                offlineWorker.getUser().getUserId(),
                "Đề xuất ca mới",
                "Không được gửi khi Worker đang Offline",
                NotificationType.PROPOSAL,
                "SHIFT",
                UUID.randomUUID(),
                Map.of("shiftId", UUID.randomUUID().toString())
        );

        assertThat(suppressed).isNull();
        verify(fcmService, never()).sendPushToUser(eq(offlineWorker.getUser().getUserId()), anyString(), anyString(), any());
    }

    @Test
    @DisplayName("UC118-2: Run retention jobs twice without touching current records or legal-hold eKYC data")
    void uc118_2_runRetentionJobsSafelyPreservingCurrentAndHeldRecords() {
        String tag = shortTag();
        UUID convId = UUID.randomUUID();
        UUID senderId = UUID.randomUUID();

        ChatMessage expiredChat = chatMessageRepository.saveAndFlush(ChatMessage.builder()
                .conversationId(convId)
                .senderId(senderId)
                .messageText("Expired chat " + tag)
                .build());
        ChatMessage freshChat = chatMessageRepository.saveAndFlush(ChatMessage.builder()
                .conversationId(convId)
                .senderId(senderId)
                .messageText("Fresh chat " + tag)
                .build());
        jdbcTemplate.update("UPDATE chat_messages SET created_at = ? WHERE id = ?",
                java.sql.Timestamp.from(Instant.now().minus(8, ChronoUnit.DAYS)), expiredChat.getId());

        // Resolved dispute chat > 5 days ago
        Dispute oldDispute = disputeRepository.saveAndFlush(Dispute.builder()
                .assignmentId(UUID.randomUUID())
                .complainantId(senderId)
                .respondentId(UUID.randomUUID())
                .type(DisputeType.WORK_QUALITY)
                .title("Resolved retention dispute " + tag)
                .description("Mô tả đầy đủ trên năm mươi ký tự để kiểm thử lưu trữ dọn dẹp hội thoại.")
                .status(DisputeStatus.RESOLVED)
                .resolvedAt(Instant.now().minus(6, ChronoUnit.DAYS))
                .slaDeadline(Instant.now().minus(2, ChronoUnit.DAYS))
                .build());
        SupportConversation oldDisputeConv = supportConversationRepository.saveAndFlush(SupportConversation.builder()
                .userId(senderId)
                .disputeId(oldDispute.getDisputeId())
                .disputeParty("WORKER")
                .status("ACTIVE")
                .build());

        // Legal-hold eKYC record with past imageRetentionUntil must NOT be purged
        Worker heldWorker = createOnlineWorker("wk118-" + tag, 10.7769, 106.7009, 1, 90, new BigDecimal("5.00"));
        WorkerEkycVerification heldRecord = workerEkycRepository.saveAndFlush(WorkerEkycVerification.builder()
                .worker(heldWorker)
                .fullName("Held Record " + tag)
                .status("APPROVED")
                .frontImageUrl("private/held/front-" + tag + ".enc")
                .imageRetentionUntil(Instant.now().minus(2, ChronoUnit.DAYS))
                .legalHold(true)
                .build());

        // Run retention twice (idempotent)
        chatRetentionScheduler.runRetentionCleanup();
        chatRetentionScheduler.runRetentionCleanup();
        ekycImageRetentionService.purgeExpiredImages();

        assertThat(chatMessageRepository.findById(expiredChat.getId())).isEmpty();
        assertThat(chatMessageRepository.findById(freshChat.getId())).isPresent();
        assertThat(supportConversationRepository.findById(oldDisputeConv.getId())).isEmpty();

        WorkerEkycVerification afterPurge = workerEkycRepository.findById(heldRecord.getId()).orElseThrow();
        assertThat(afterPurge.getImagesPurgedAt()).isNull();
        assertThat(afterPurge.getFrontImageUrl()).isNotNull();
    }

    @Test
    @DisplayName("UC103-2: Admin maintains advisory dispute rules; Customer Care reads (200) but cannot mutate (403); Worker denied (403)")
    void uc103_2_disputeRulebookRoleAccess() throws Exception {
        String tag = shortTag();
        User adminUser = userRepository.saveAndFlush(User.builder()
                .userId(UUID.randomUUID())
                .email("uc103adm-" + tag + "@cani.test")
                .fullName("Admin UC103")
                .role(UserRole.ADMIN)
                .status(UserStatus.ACTIVE)
                .build());
        User ccUser = userRepository.saveAndFlush(User.builder()
                .userId(UUID.randomUUID())
                .email("uc103cc-" + tag + "@cani.test")
                .fullName("CC UC103")
                .role(UserRole.CUSTOMER_CARE)
                .status(UserStatus.ACTIVE)
                .build());
        User workerUser = userRepository.saveAndFlush(User.builder()
                .userId(UUID.randomUUID())
                .email("uc103wk-" + tag + "@cani.test")
                .fullName("Worker UC103")
                .role(UserRole.WORKER)
                .status(UserStatus.ACTIVE)
                .build());

        String payload = objectMapper.writeValueAsString(Map.ofEntries(
                Map.entry("code", "DR_" + tag),
                Map.entry("behavior", "Worker đến muộn hoặc vắng mặt"),
                Map.entry("violatingParty", "WORKER"),
                Map.entry("sanctionForm", "RS_DEDUCTION"),
                Map.entry("specificPenalty", "-10 RS theo quy tắc BR-55"),
                Map.entry("ruleType", "ATTENDANCE"),
                Map.entry("faultOutcome", "WORKER_FAULT"),
                Map.entry("repeatWindowDays", 30),
                Map.entry("repeatIndex", 1),
                Map.entry("sanctionText", "Trừ 10 điểm uy tín khi vi phạm chuyên cần"),
                Map.entry("adminActionText", "Xác minh nhật ký điểm danh"),
                Map.entry("enabled", true)
        ));

        MvcResult created = mockMvc.perform(post("/api/v1/admin/dispute-rules")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload)
                        .header("Authorization", tokenFor(adminUser)))
                .andExpect(status().isOk())
                .andReturn();
        String ruleId = objectMapper.readTree(created.getResponse().getContentAsString())
                .path("data").path("id").asText();

        // CC reads list & detail -> 200 OK
        mockMvc.perform(get("/api/v1/admin/dispute-rules")
                        .header("Authorization", tokenFor(ccUser)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/admin/dispute-rules/" + ruleId)
                        .header("Authorization", tokenFor(ccUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(ruleId));

        // CC cannot create rules (403); Worker cannot read rules (403)
        mockMvc.perform(post("/api/v1/admin/dispute-rules")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload)
                        .header("Authorization", tokenFor(ccUser)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/dispute-rules/" + ruleId)
                        .header("Authorization", tokenFor(workerUser)))
                .andExpect(status().isForbidden());
    }

    // ---- Shared Test Helpers ----

    private EventOrganizer createEo(String prefix) {
        User u = userRepository.saveAndFlush(User.builder()
                .userId(UUID.randomUUID())
                .email(prefix + "@cani.test")
                .fullName("EO " + prefix)
                .role(UserRole.EVENT_ORGANIZER)
                .status(UserStatus.ACTIVE)
                .emailVerified(true)
                .build());
        return eoRepository.saveAndFlush(EventOrganizer.builder()
                .user(u)
                .companyName("Events " + prefix)
                .verificationStatus(VerificationStatus.APPROVED)
                .build());
    }

    private Worker createOnlineWorker(String prefix, double lat, double lng,
                                      int completedShifts, int rs, BigDecimal ratingAvg) {
        User u = userRepository.saveAndFlush(User.builder()
                .userId(UUID.randomUUID())
                .email(prefix + "@cani.test")
                .fullName("Worker " + prefix)
                .role(UserRole.WORKER)
                .status(UserStatus.ACTIVE)
                .emailVerified(true)
                .build());
        return workerRepository.saveAndFlush(Worker.builder()
                .user(u)
                .fullName("Worker " + prefix)
                .kycStatus(KycStatus.APPROVED)
                .isOnline(true)
                .baseLat(lat)
                .baseLng(lng)
                .maxDistanceKm(20.0)
                .minWage(BigDecimal.ZERO)
                .reliabilityScore(rs)
                .totalShiftsCompleted(completedShifts)
                .ratingAvg(ratingAvg)
                .build());
    }

    private Shift createMatchingShift(EventOrganizer eo, String jobType, Instant start, Instant end,
                                      double lat, double lng, int requiredWorkers) {
        Event event = eventRepository.saveAndFlush(Event.builder()
                .eventOrganizer(eo)
                .name("Event " + jobType)
                .venueAddress("Test Venue")
                .venueLat(lat)
                .venueLng(lng)
                .eventDate(LocalDate.now().plusDays(1))
                .startTime(start.minus(1, ChronoUnit.HOURS))
                .endTime(end.plus(1, ChronoUnit.HOURS))
                .mode(EventMode.MATCHING)
                .status(EventStatus.ACTIVE)
                .totalShifts(1)
                .totalRequiredWorkers(requiredWorkers)
                .totalConfirmedWorkers(0)
                .build());
        return shiftRepository.saveAndFlush(Shift.builder()
                .event(event)
                .jobType(jobType)
                .startTime(start)
                .endTime(end)
                .hourlyWage(new BigDecimal("60000"))
                .allowance(BigDecimal.ZERO)
                .locationAddress("Test Venue")
                .locationLat(lat)
                .locationLng(lng)
                .requiredWorkers(requiredWorkers)
                .confirmedWorkers(0)
                .remainingWorkers(requiredWorkers)
                .status(ShiftStatus.ACTIVE)
                .build());
    }

    private double readProposalScoreForShift(User workerUser, UUID shiftId) throws Exception {
        MvcResult res = mockMvc.perform(get("/api/v1/workers/proposals")
                        .header("Authorization", tokenFor(workerUser)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode data = objectMapper.readTree(res.getResponse().getContentAsString()).path("data");
        for (JsonNode item : data) {
            if (shiftId.toString().equals(item.path("shiftId").asText())) {
                assertThat(item.path("scoreBreakdown").asText()).isNotBlank();
                return item.path("matchScore").asDouble();
            }
        }
        throw new AssertionError("No proposal returned for shift " + shiftId + " and user " + workerUser.getEmail());
    }

    private DispatchProposal findProposal(UUID shiftId, UUID workerId) {
        List<DispatchProposal> list = proposalRepository.findByShift_ShiftId(shiftId);
        return list.stream()
                .filter(p -> p.getWorker().getWorkerId().equals(workerId))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing proposal for worker " + workerId));
    }

    private static String shortTag() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    private static String tokenFor(User user) {
        return "Bearer dev-token-" + user.getUserId();
    }
}
