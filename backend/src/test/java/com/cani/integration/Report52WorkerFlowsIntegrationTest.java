package com.cani.integration;

import com.cani.entity.*;
import com.cani.entity.enums.*;
import com.cani.repository.*;
import com.cani.service.FcmService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests covering UC38-1 (block counterparty across recruitment views),
 * UC61-1 (reverse matching after commit when Worker becomes online/eligible),
 * and UC89-1 (worker cancellation time-band penalty + ReliabilityLog persistence)
 * against real H2 JPA persistence and Spring Security HTTP filters.
 */
@SpringBootTest
@ActiveProfiles("h2")
@AutoConfigureMockMvc
@DisplayName("Report 5.2 Worker Flows Integration Suite (UC38-1, UC61-1, UC89-1)")
class Report52WorkerFlowsIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    @Autowired private UserRepository userRepository;
    @Autowired private WorkerRepository workerRepository;
    @Autowired private EventOrganizerRepository eoRepository;
    @Autowired private EventRepository eventRepository;
    @Autowired private ShiftRepository shiftRepository;
    @Autowired private ShiftAssignmentRepository assignmentRepository;
    @Autowired private DispatchProposalRepository proposalRepository;
    @Autowired private WorkerGroupRepository workerGroupRepository;
    @Autowired private WorkerGroupMembershipRepository workerGroupMembershipRepository;
    @Autowired private ReliabilityLogRepository reliabilityLogRepository;

    @MockitoBean private FcmService fcmService;

    @Test
    @DisplayName("UC61-1: Turning an Offline Worker Online commits isOnline=true and persists PENDING DispatchProposal via after-commit reverse matching")
    void uc61_1_setOnlineStatus_commitsAndPersistsReverseMatchedProposal() throws Exception {
        String tag = shortTag();
        EventOrganizer eo = createEo("eo61-" + tag);
        Shift shift = createMatchingShift(
                eo,
                "UC61 Reverse Match " + tag,
                Instant.now().plus(2, ChronoUnit.DAYS),
                Instant.now().plus(2, ChronoUnit.DAYS).plus(4, ChronoUnit.HOURS),
                10.7769,
                106.7009,
                2
        );

        Worker offlineWorker = createWorker("wk61-" + tag, false, null, null, 90);
        assertThat(proposalRepository.findByShift_ShiftId(shift.getShiftId())).isEmpty();
        assertThat(assignmentRepository.findByShift_ShiftId(shift.getShiftId())).isEmpty();

        mockMvc.perform(post("/api/v1/workers/status")
                        .header("Authorization", tokenFor(offlineWorker.getUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "isOnline", true,
                                "currentLat", 10.7769,
                                "currentLng", 106.7009
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").value(true));

        Worker updatedWorker = workerRepository.findById(offlineWorker.getWorkerId()).orElseThrow();
        assertThat(updatedWorker.getIsOnline()).isTrue();
        assertThat(updatedWorker.getBaseLat()).isEqualTo(10.7769);
        assertThat(updatedWorker.getBaseLng()).isEqualTo(106.7009);

        List<DispatchProposal> proposals = proposalRepository.findByShift_ShiftId(shift.getShiftId());
        assertThat(proposals)
                .anySatisfy(p -> {
                    assertThat(p.getWorker().getWorkerId()).isEqualTo(offlineWorker.getWorkerId());
                    assertThat(p.getStatus()).isEqualTo(ProposalStatus.PENDING);
                });
        assertThat(assignmentRepository.findByShift_ShiftId(shift.getShiftId())).isEmpty();

        MvcResult listRes = mockMvc.perform(get("/api/v1/workers/proposals")
                        .header("Authorization", tokenFor(offlineWorker.getUser())))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode data = objectMapper.readTree(listRes.getResponse().getContentAsString()).path("data");
        assertThat(data.toString()).contains(shift.getShiftId().toString());
    }

    @Test
    @DisplayName("UC38-1: Blocking counterparty expires pending individual/group proposals and hides blocked EO from worker and group proposal views")
    void uc38_1_blockUser_expiresPendingProposalsAndHidesFromRecruitmentViews() throws Exception {
        String tag = shortTag();
        EventOrganizer blockedEo = createEo("eo38b-" + tag);
        EventOrganizer allowedEo = createEo("eo38a-" + tag);
        Worker leaderWorker = createWorker("wk38lead-" + tag, true, 10.7769, 106.7009, 95);
        Worker memberWorker = createWorker("wk38mem-" + tag, true, 10.7769, 106.7009, 90);

        WorkerGroup group = workerGroupRepository.saveAndFlush(WorkerGroup.builder()
                .name("Squad UC38 " + tag)
                .leaderWorkerId(leaderWorker.getWorkerId())
                .minSize(2)
                .maxSize(5)
                .memberCount(2)
                .isActive(true)
                .build());
        workerGroupMembershipRepository.saveAndFlush(WorkerGroupMembership.builder()
                .workerGroup(group)
                .worker(leaderWorker)
                .roleInGroup(GroupRole.LEADER)
                .status(MembershipStatus.ACTIVE)
                .joinedAt(Instant.now())
                .build());
        workerGroupMembershipRepository.saveAndFlush(WorkerGroupMembership.builder()
                .workerGroup(group)
                .worker(memberWorker)
                .roleInGroup(GroupRole.MEMBER)
                .status(MembershipStatus.ACTIVE)
                .joinedAt(Instant.now())
                .build());

        Shift blockedShift = createMatchingShift(
                blockedEo,
                "UC38 Blocked Shift " + tag,
                Instant.now().plus(2, ChronoUnit.DAYS),
                Instant.now().plus(2, ChronoUnit.DAYS).plus(4, ChronoUnit.HOURS),
                10.7769,
                106.7009,
                4
        );
        Shift allowedShift = createMatchingShift(
                allowedEo,
                "UC38 Allowed Shift " + tag,
                Instant.now().plus(3, ChronoUnit.DAYS),
                Instant.now().plus(3, ChronoUnit.DAYS).plus(4, ChronoUnit.HOURS),
                10.7769,
                106.7009,
                2
        );

        DispatchProposal individualBlockedProposal = proposalRepository.saveAndFlush(DispatchProposal.builder()
                .shift(blockedShift)
                .worker(leaderWorker)
                .matchScore(BigDecimal.valueOf(85.0))
                .status(ProposalStatus.PENDING)
                .source(AssignmentSource.MATCHING)
                .expiresAt(Instant.now().plus(12, ChronoUnit.HOURS))
                .build());
        DispatchProposal groupBlockedProposal = proposalRepository.saveAndFlush(DispatchProposal.builder()
                .shift(blockedShift)
                .worker(leaderWorker)
                .groupId(group.getGroupId())
                .matchScore(BigDecimal.valueOf(88.0))
                .status(ProposalStatus.PENDING)
                .source(AssignmentSource.GROUP)
                .expiresAt(Instant.now().plus(12, ChronoUnit.HOURS))
                .build());
        DispatchProposal individualAllowedProposal = proposalRepository.saveAndFlush(DispatchProposal.builder()
                .shift(allowedShift)
                .worker(leaderWorker)
                .matchScore(BigDecimal.valueOf(86.0))
                .status(ProposalStatus.PENDING)
                .source(AssignmentSource.MATCHING)
                .expiresAt(Instant.now().plus(12, ChronoUnit.HOURS))
                .build());

        // EO blocks leaderWorker
        mockMvc.perform(post("/api/v1/blocks")
                        .header("Authorization", tokenFor(blockedEo.getUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "blockedUserId", leaderWorker.getUser().getUserId().toString(),
                                "reason", "Không phù hợp yêu cầu sự kiện"
                        ))))
                .andExpect(status().isCreated());

        // Pending proposals between blockedEo and leaderWorker are expired; allowedEo remains PENDING
        DispatchProposal reloadedIndividual = proposalRepository.findById(individualBlockedProposal.getProposalId()).orElseThrow();
        DispatchProposal reloadedGroup = proposalRepository.findById(groupBlockedProposal.getProposalId()).orElseThrow();
        DispatchProposal reloadedAllowed = proposalRepository.findById(individualAllowedProposal.getProposalId()).orElseThrow();
        assertThat(reloadedIndividual.getStatus()).isEqualTo(ProposalStatus.EXPIRED);
        assertThat(reloadedIndividual.getRespondedAt()).isNotNull();
        assertThat(reloadedGroup.getStatus()).isEqualTo(ProposalStatus.EXPIRED);
        assertThat(reloadedGroup.getRespondedAt()).isNotNull();
        assertThat(reloadedAllowed.getStatus()).isEqualTo(ProposalStatus.PENDING);

        // Worker's individual proposals view only includes allowedEo's shift
        MvcResult workerProposalsRes = mockMvc.perform(get("/api/v1/workers/proposals")
                        .header("Authorization", tokenFor(leaderWorker.getUser())))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode workerProposals = objectMapper.readTree(workerProposalsRes.getResponse().getContentAsString()).path("data");
        assertThat(workerProposals).hasSize(1);
        assertThat(workerProposals.get(0).path("proposalId").asText())
                .isEqualTo(individualAllowedProposal.getProposalId().toString());

        // Group proposals view hides proposals from blockedEo (even recent EXPIRED ones)
        MvcResult groupProposalsRes = mockMvc.perform(get("/api/v1/worker-groups/" + group.getGroupId() + "/group-proposals")
                        .header("Authorization", tokenFor(leaderWorker.getUser())))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode groupProposals = objectMapper.readTree(groupProposalsRes.getResponse().getContentAsString()).path("data");
        assertThat(groupProposals).isEmpty();
    }

    @Test
    @DisplayName("UC89-1: Worker cancelling assignment <12h before start deducts -20 RS and persists WORKER_CANCEL ReliabilityLog")
    void uc89_1_cancelAssignment_deductsPenaltyAndPersistsReliabilityLog() throws Exception {
        String tag = shortTag();
        EventOrganizer eo = createEo("eo89-" + tag);
        Worker worker = createWorker("wk89-" + tag, true, 10.7769, 106.7009, 80);
        Shift shift = createMatchingShift(
                eo,
                "UC89 Cancel Shift " + tag,
                Instant.now().plus(6, ChronoUnit.HOURS),
                Instant.now().plus(10, ChronoUnit.HOURS),
                10.7769,
                106.7009,
                2
        );
        shift.setConfirmedWorkers(1);
        shift.setRemainingWorkers(1);
        shift = shiftRepository.saveAndFlush(shift);

        ShiftAssignment assignment = assignmentRepository.saveAndFlush(ShiftAssignment.builder()
                .shift(shift)
                .worker(worker)
                .source(AssignmentSource.MATCHING)
                .status(AssignmentStatus.CONFIRMED)
                .eoConfirmed(false)
                .build());

        mockMvc.perform(post("/api/v1/workers/assignments/" + assignment.getAssignmentId() + "/cancel")
                        .header("Authorization", tokenFor(worker.getUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reason", "Bận việc gia đình đột xuất"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        ShiftAssignment cancelled = assignmentRepository.findById(assignment.getAssignmentId()).orElseThrow();
        assertThat(cancelled.getStatus()).isEqualTo(AssignmentStatus.CANCELLED);

        Worker updatedWorker = workerRepository.findById(worker.getWorkerId()).orElseThrow();
        assertThat(updatedWorker.getReliabilityScore()).isEqualTo(60);

        List<ReliabilityLog> logs = reliabilityLogRepository.findByWorker_WorkerIdOrderByCreatedAtDesc(worker.getWorkerId());
        assertThat(logs)
                .anySatisfy(entry -> {
                    assertThat(entry.getReferenceType()).isEqualTo("WORKER_CANCEL");
                    assertThat(entry.getReferenceId()).isEqualTo(assignment.getAssignmentId());
                    assertThat(entry.getChangeAmount()).isEqualTo(-20);
                    assertThat(entry.getScoreBefore()).isEqualTo(80);
                    assertThat(entry.getScoreAfter()).isEqualTo(60);
                });
    }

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

    private Worker createWorker(String prefix, boolean isOnline, Double lat, Double lng, int reliabilityScore) {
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
                .isOnline(isOnline)
                .baseLat(lat)
                .baseLng(lng)
                .maxDistanceKm(20.0)
                .minWage(BigDecimal.ZERO)
                .reliabilityScore(reliabilityScore)
                .totalShiftsCompleted(3)
                .ratingAvg(new BigDecimal("4.80"))
                .build());
    }

    private Shift createMatchingShift(EventOrganizer eo, String jobType, Instant start, Instant end,
                                      double lat, double lng, int requiredWorkers) {
        Event event = eventRepository.saveAndFlush(Event.builder()
                .eventOrganizer(eo)
                .name("Event " + jobType)
                .venueAddress("77 Võ Văn Tần, Q3")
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
                .locationAddress("77 Võ Văn Tần, Q3")
                .locationLat(lat)
                .locationLng(lng)
                .requiredWorkers(requiredWorkers)
                .confirmedWorkers(0)
                .remainingWorkers(requiredWorkers)
                .status(ShiftStatus.ACTIVE)
                .build());
    }

    private static String shortTag() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    private static String tokenFor(User user) {
        return "Bearer dev-token-" + user.getUserId();
    }
}
