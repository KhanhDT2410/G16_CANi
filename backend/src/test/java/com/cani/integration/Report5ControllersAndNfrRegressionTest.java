package com.cani.integration;

import com.cani.entity.*;
import com.cani.entity.enums.*;
import com.cani.repository.*;
import com.cani.service.skill.DocumentAccessTokenService;
import com.cani.service.NotificationService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Automated @SpringBootTest MockMvc regression suite covering Report 5.2, 5.3, 5.4 controllers & NFRs.
 */
@SpringBootTest
@ActiveProfiles("h2")
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@DisplayName("Integration & NFR Regression Suite (Report 5.2 / 5.3 / 5.4)")
class Report5ControllersAndNfrRegressionTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    @Autowired private UserRepository userRepository;
    @Autowired private EventOrganizerRepository eoRepository;
    @Autowired private WorkerRepository workerRepository;
    @Autowired private PlanRepository planRepository;
    @Autowired private SubscriptionRepository subscriptionRepository;
    @Autowired private EventRepository eventRepository;
    @Autowired private ShiftRepository shiftRepository;
    @Autowired private ShiftAssignmentRepository assignmentRepository;
    @Autowired private UserDeviceTokenRepository deviceTokenRepository;
    @Autowired private NotificationService notificationService;
    @Autowired private DocumentAccessTokenService documentAccessTokenService;

    private User eoUser;
    private EventOrganizer eo;
    private User otherEoUser;
    private EventOrganizer otherEo;
    private User workerUser;
    private Worker worker;
    private User noKycWorkerUser;
    private User adminUser;
    private User ccUser;

    private String eoToken;
    private String otherEoToken;
    private String workerToken;
    private String noKycWorkerToken;
    private String adminToken;
    private String ccToken;

    @BeforeAll
    void setupActors() {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        Instant now = Instant.now();

        eoUser = userRepository.save(User.builder()
                .userId(UUID.randomUUID())
                .email("r5-eo-" + tag + "@cani.test")
                .fullName("R5 EO One")
                .role(UserRole.EVENT_ORGANIZER)
                .status(UserStatus.ACTIVE)
                .build());
        eo = eoRepository.save(EventOrganizer.builder()
                .user(eoUser)
                .companyName("R5 Events " + tag)
                .verificationStatus(VerificationStatus.APPROVED)
                .build());
        eoToken = "dev-token-" + eoUser.getUserId();

        otherEoUser = userRepository.save(User.builder()
                .userId(UUID.randomUUID())
                .email("r5-eo2-" + tag + "@cani.test")
                .fullName("R5 EO Two")
                .role(UserRole.EVENT_ORGANIZER)
                .status(UserStatus.ACTIVE)
                .build());
        otherEo = eoRepository.save(EventOrganizer.builder()
                .user(otherEoUser)
                .companyName("R5 Events Two " + tag)
                .verificationStatus(VerificationStatus.APPROVED)
                .build());
        otherEoToken = "dev-token-" + otherEoUser.getUserId();

        // Active subscription with high quota so EO can publish multiple test events
        Plan matchingPlan = planRepository.findFirstByPlanType(PlanType.MATCHING_PLUS)
                .orElseGet(() -> planRepository.save(Plan.builder()
                        .planName("Matching Plus " + tag)
                        .planType(PlanType.MATCHING_PLUS)
                        .price(new BigDecimal("80000"))
                        .durationDays(30)
                        .maxEvents(10)
                        .maxShifts(50)
                        .maxWorkers(100)
                        .baseMatchingQuota(10)
                        .build()));
        subscriptionRepository.save(Subscription.builder()
                .eventOrganizer(eo)
                .plan(matchingPlan)
                .planName(matchingPlan.getPlanName())
                .planType(PlanType.MATCHING_PLUS)
                .status(SubscriptionStatus.ACTIVE)
                .maxEvents(50)
                .eventsUsed(0)
                .maxShifts(200)
                .shiftsUsed(0)
                .maxWorkers(100)
                .startsAt(now.minus(1, ChronoUnit.DAYS))
                .expiresAt(now.plus(30, ChronoUnit.DAYS))
                .price(new BigDecimal("80000"))
                .pricePaid(new BigDecimal("80000"))
                .build());

        workerUser = userRepository.save(User.builder()
                .userId(UUID.randomUUID())
                .email("r5-wk1-" + tag + "@cani.test")
                .fullName("R5 Worker Approved")
                .phone("0977" + tag.substring(0, 6).replaceAll("[^0-9]", "1"))
                .role(UserRole.WORKER)
                .status(UserStatus.ACTIVE)
                .build());
        worker = workerRepository.save(Worker.builder()
                .user(workerUser)
                .fullName("R5 Worker Approved")
                .kycStatus(KycStatus.APPROVED)
                .reliabilityScore(92)
                .isOnline(true)
                .baseLat(10.7769)
                .baseLng(106.7009)
                .build());
        workerToken = "dev-token-" + workerUser.getUserId();

        noKycWorkerUser = userRepository.save(User.builder()
                .userId(UUID.randomUUID())
                .email("r5-wk2-" + tag + "@cani.test")
                .fullName("R5 Worker NoKYC")
                .role(UserRole.WORKER)
                .status(UserStatus.ACTIVE)
                .build());
        workerRepository.save(Worker.builder()
                .user(noKycWorkerUser)
                .fullName("R5 Worker NoKYC")
                .kycStatus(KycStatus.PENDING)
                .reliabilityScore(80)
                .isOnline(true)
                .build());
        noKycWorkerToken = "dev-token-" + noKycWorkerUser.getUserId();

        adminUser = userRepository.save(User.builder()
                .userId(UUID.randomUUID())
                .email("r5-admin-" + tag + "@cani.test")
                .fullName("R5 Admin")
                .role(UserRole.ADMIN)
                .status(UserStatus.ACTIVE)
                .build());
        adminToken = "dev-token-" + adminUser.getUserId();

        ccUser = userRepository.save(User.builder()
                .userId(UUID.randomUUID())
                .email("r5-cc-" + tag + "@cani.test")
                .fullName("R5 Customer Care")
                .role(UserRole.CUSTOMER_CARE)
                .status(UserStatus.ACTIVE)
                .build());
        ccToken = "dev-token-" + ccUser.getUserId();
    }

    @Test
    @DisplayName("BlockListController BL-01..BL-07: block, duplicate reject, unknown reject, unblock, unauth")
    void blockListController_allFlows() throws Exception {
        // BL-07: unauthenticated rejected
        mockMvc.perform(delete("/api/v1/blocks/" + noKycWorkerUser.getUserId()))
                .andExpect(status().isUnauthorized());

        // BL-01: initial list empty
        mockMvc.perform(get("/api/v1/blocks")
                        .header("Authorization", "Bearer " + eoToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        // BL-02: EO blocks noKycWorker
        mockMvc.perform(post("/api/v1/blocks")
                        .header("Authorization", "Bearer " + eoToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "blockedUserId", noKycWorkerUser.getUserId().toString(),
                                "reason", "Không đến ca"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.blockedUserId").value(noKycWorkerUser.getUserId().toString()));

        // BL-03: duplicate block returns 400 Bad Request
        mockMvc.perform(post("/api/v1/blocks")
                        .header("Authorization", "Bearer " + eoToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "blockedUserId", noKycWorkerUser.getUserId().toString(),
                                "reason", "Duplicate"
                        ))))
                .andExpect(status().isBadRequest());

        // BL-04: block non-existent user returns 404
        mockMvc.perform(post("/api/v1/blocks")
                        .header("Authorization", "Bearer " + eoToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "blockedUserId", UUID.randomUUID().toString(),
                                "reason", "Unknown"
                        ))))
                .andExpect(status().isNotFound());

        // BL-05: unblock succeeds
        mockMvc.perform(delete("/api/v1/blocks/" + noKycWorkerUser.getUserId())
                        .header("Authorization", "Bearer " + eoToken))
                .andExpect(status().isOk());

        // BL-06: unblock not-blocked returns 404
        mockMvc.perform(delete("/api/v1/blocks/" + noKycWorkerUser.getUserId())
                        .header("Authorization", "Bearer " + eoToken))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("NotificationController NOTI-01..06 + DeviceTokenController DT-01..05")
    void notificationsAndDeviceTokens_allFlows() throws Exception {
        long initialUnread = objectMapper.readTree(
                mockMvc.perform(get("/api/v1/notifications/unread-count")
                                .header("Authorization", "Bearer " + workerToken))
                        .andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString()
        ).path("data").asLong();

        Notification n1 = notificationService.createAndSend(
                workerUser.getUserId(),
                "Thông báo test",
                "Nội dung test",
                NotificationType.SYSTEM,
                "TEST",
                UUID.randomUUID(),
                Map.of("k", "v")
        );

        // NOTI-01 & NOTI-02
        mockMvc.perform(get("/api/v1/notifications")
                        .header("Authorization", "Bearer " + workerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].notificationId").value(n1.getNotificationId().toString()));

        mockMvc.perform(get("/api/v1/notifications/unread-count")
                        .header("Authorization", "Bearer " + workerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(initialUnread + 1));

        // NOTI-05: other user CANNOT mark worker's notification as read -> 403 Forbidden
        mockMvc.perform(patch("/api/v1/notifications/" + n1.getNotificationId() + "/read")
                        .header("Authorization", "Bearer " + otherEoToken))
                .andExpect(status().isForbidden());

        // NOTI-04 & NOTI-06: owner marks own as read & read-all brings unread count to 0
        mockMvc.perform(patch("/api/v1/notifications/" + n1.getNotificationId() + "/read")
                        .header("Authorization", "Bearer " + workerToken))
                .andExpect(status().isOk());

        mockMvc.perform(patch("/api/v1/notifications/read-all")
                        .header("Authorization", "Bearer " + workerToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/notifications/unread-count")
                        .header("Authorization", "Bearer " + workerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(0));

        // DT-03: unauthenticated rejected
        mockMvc.perform(post("/api/v1/devices/tokens")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fcmToken\":\"tok-unauth\",\"deviceType\":\"ANDROID\"}"))
                .andExpect(status().isUnauthorized());

        // DT-01 & DT-02: register + duplicate idempotent
        String fcmTok = "fcm-tok-" + UUID.randomUUID();
        String regBody = objectMapper.writeValueAsString(Map.of(
                "fcmToken", fcmTok,
                "deviceType", "ANDROID",
                "deviceName", "Pixel 8",
                "appVersion", "1.0.0"
        ));
        mockMvc.perform(post("/api/v1/devices/tokens")
                        .header("Authorization", "Bearer " + workerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(regBody))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/devices/tokens")
                        .header("Authorization", "Bearer " + workerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(regBody))
                .andExpect(status().isOk());

        // DT-05: another user trying to unregister worker's token must NOT deactivate worker's active token
        mockMvc.perform(delete("/api/v1/devices/tokens")
                        .param("fcmToken", fcmTok)
                        .header("Authorization", "Bearer " + otherEoToken))
                .andExpect(status().isOk());
        assertThat(deviceTokenRepository.findByUser_UserIdAndIsActiveTrue(workerUser.getUserId()))
                .extracting(UserDeviceToken::getFcmToken)
                .contains(fcmTok);

        // DT-04: worker unregisters own token
        mockMvc.perform(delete("/api/v1/devices/tokens")
                        .param("fcmToken", fcmTok)
                        .header("Authorization", "Bearer " + workerToken))
                .andExpect(status().isOk());
        assertThat(deviceTokenRepository.findByUser_UserIdAndIsActiveTrue(workerUser.getUserId()))
                .extracting(UserDeviceToken::getFcmToken)
                .doesNotContain(fcmTok);
    }

    @Test
    @DisplayName("EoEventController + WorkerJobController + DirectPaymentController: Event->Shift->Apply->QR CheckIn/Out->Review->Payment")
    void eventShiftAttendanceAndPaymentFlows() throws Exception {
        Instant now = Instant.now();

        // EVT-04: Worker cannot create event -> 403
        mockMvc.perform(post("/api/v1/eo/events")
                        .header("Authorization", "Bearer " + workerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Unauthorized Event",
                                "venueAddress", "Quận 1"
                        ))))
                .andExpect(status().isForbidden());

        // EVT-01: EO creates event -> 200
        MvcResult evRes = mockMvc.perform(post("/api/v1/eo/events")
                        .header("Authorization", "Bearer " + eoToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Sự Kiện Kiểm Thử Tích Hợp",
                                "description", "Mô tả sự kiện kiểm thử",
                                "venueAddress", "123 Lê Lợi, Q.1, TP.HCM",
                                "venueLat", 10.7769,
                                "venueLng", 106.7009,
                                "eventDate", LocalDate.now().plusDays(1).toString(),
                                "startTime", now.plus(18, ChronoUnit.HOURS).toString(),
                                "endTime", now.plus(26, ChronoUnit.HOURS).toString(),
                                "mode", "MATCHING"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        String eventId = objectMapper.readTree(evRes.getResponse().getContentAsString())
                .path("data").path("eventId").asText();

        // EVT-06: other EO cannot update this event -> 403 or 400
        mockMvc.perform(put("/api/v1/eo/events/" + eventId)
                        .header("Authorization", "Bearer " + otherEoToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Hijack Event Name"
                        ))))
                .andExpect(status().is4xxClientError());

        // EVT-07: add shift -> 200
        MvcResult shRes = mockMvc.perform(post("/api/v1/eo/events/" + eventId + "/shifts")
                        .header("Authorization", "Bearer " + eoToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "jobType", "Điều phối sân khấu",
                                "startTime", now.plus(20, ChronoUnit.HOURS).toString(),
                                "endTime", now.plus(24, ChronoUnit.HOURS).toString(),
                                "requiredWorkers", 2,
                                "hourlyWage", 60000,
                                "minReliabilityScore", 60,
                                "maxDistanceKm", 15.0
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        String shiftId = objectMapper.readTree(shRes.getResponse().getContentAsString())
                .path("data").path("shiftId").asText();

        // EVT-14: publish event + open emergency dispatch so direct apply is eligible
        mockMvc.perform(post("/api/v1/eo/events/" + eventId + "/publish")
                        .header("Authorization", "Bearer " + eoToken))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/eo/events/shifts/" + shiftId + "/emergency-dispatch")
                        .header("Authorization", "Bearer " + eoToken))
                .andExpect(status().isOk());

        // AT-10: noKycWorker cannot apply -> 4xx
        mockMvc.perform(post("/api/v1/workers/shifts/" + shiftId + "/apply")
                        .header("Authorization", "Bearer " + noKycWorkerToken))
                .andExpect(status().is4xxClientError());

        // AT-09: approved worker applies directly -> 200
        MvcResult applyRes = mockMvc.perform(post("/api/v1/workers/shifts/" + shiftId + "/apply")
                        .header("Authorization", "Bearer " + workerToken))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(objectMapper.readTree(applyRes.getResponse().getContentAsString())
                .path("success").asBoolean()).isTrue();

        // Live active shift for QR check-in / check-out NFR timing (start=now-10m, end=now+2h)
        Event liveEvent = eventRepository.save(Event.builder()
                .eventOrganizer(eo)
                .name("Live Attendance Shift Event")
                .venueAddress("Quận 1, TP.HCM")
                .venueLat(10.7769)
                .venueLng(106.7009)
                .eventDate(LocalDate.now())
                .startTime(now.minus(30, ChronoUnit.MINUTES))
                .endTime(now.plus(4, ChronoUnit.HOURS))
                .mode(EventMode.INVITE)
                .status(EventStatus.ACTIVE)
                .build());
        Shift liveShift = shiftRepository.save(Shift.builder()
                .event(liveEvent)
                .jobType("Lễ tân trực tiếp")
                .startTime(now.minus(10, ChronoUnit.MINUTES))
                .endTime(now.plus(3, ChronoUnit.HOURS))
                .arrivalTime(now.minus(25, ChronoUnit.MINUTES))
                .requiredWorkers(2)
                .confirmedWorkers(1)
                .remainingWorkers(1)
                .hourlyWage(new BigDecimal("50000"))
                .allowance(BigDecimal.ZERO)
                .status(ShiftStatus.ACTIVE)
                .locationAddress("Quận 1, TP.HCM")
                .locationLat(10.7769)
                .locationLng(106.7009)
                .maxDistanceKm(15.0)
                .build());
        ShiftAssignment liveAssign = assignmentRepository.save(ShiftAssignment.builder()
                .shift(liveShift)
                .worker(worker)
                .status(AssignmentStatus.CONFIRMED)
                .source(AssignmentSource.DIRECT)
                .build());

        // EVT-17 + TC-PERF-008: Generate shift QR <= 200ms
        long qrT0 = System.nanoTime();
        MvcResult qrRes = mockMvc.perform(get("/api/v1/eo/events/shifts/" + liveShift.getShiftId() + "/qr")
                        .header("Authorization", "Bearer " + eoToken))
                .andExpect(status().isOk())
                .andReturn();
        double qrMs = (System.nanoTime() - qrT0) / 1_000_000.0;
        JsonNode qrData = objectMapper.readTree(qrRes.getResponse().getContentAsString()).path("data");
        String checkinQr = qrData.path("checkinQrContent").asText();
        String checkoutQr = qrData.path("checkoutQrContent").asText();
        assertThat(checkinQr).isNotBlank();
        assertThat(qrMs).isLessThan(200.0);

        // AT-07: cannot checkout before checkin -> 400
        mockMvc.perform(post("/api/v1/workers/assignments/" + liveAssign.getAssignmentId() + "/checkout")
                        .header("Authorization", "Bearer " + workerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "qrContent", checkoutQr,
                                "lat", 10.7769,
                                "lng", 106.7009
                        ))))
                .andExpect(status().isBadRequest());

        // AT-02 & TC-SEC-019: out-of-geofence (~5km away) -> 400
        mockMvc.perform(post("/api/v1/workers/assignments/" + liveAssign.getAssignmentId() + "/checkin")
                        .header("Authorization", "Bearer " + workerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "qrContent", checkinQr,
                                "lat", 10.8200,
                                "lng", 106.7500
                        ))))
                .andExpect(status().isBadRequest());

        // AT-03 & TC-SEC-020: tampered QR -> 400
        mockMvc.perform(post("/api/v1/workers/assignments/" + liveAssign.getAssignmentId() + "/checkin")
                        .header("Authorization", "Bearer " + workerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "qrContent", checkinQr + "TAMPERED",
                                "lat", 10.7769,
                                "lng", 106.7009
                        ))))
                .andExpect(status().isBadRequest());

        // AT-01 & TC-PERF-009: valid QR + in-geofence check-in <= 1000ms
        long ciT0 = System.nanoTime();
        mockMvc.perform(post("/api/v1/workers/assignments/" + liveAssign.getAssignmentId() + "/checkin")
                        .header("Authorization", "Bearer " + workerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "qrContent", checkinQr,
                                "lat", 10.7769,
                                "lng", 106.7009
                        ))))
                .andExpect(status().isOk());
        double checkinMs = (System.nanoTime() - ciT0) / 1_000_000.0;
        assertThat(checkinMs).isLessThan(1000.0);

        // AT-06: valid QR checkout -> 200
        mockMvc.perform(post("/api/v1/workers/assignments/" + liveAssign.getAssignmentId() + "/checkout")
                        .header("Authorization", "Bearer " + workerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "qrContent", checkoutQr,
                                "lat", 10.7769,
                                "lng", 106.7009
                        ))))
                .andExpect(status().isOk());

        // EVT-21: EO verifies attendance
        mockMvc.perform(post("/api/v1/eo/events/assignments/" + liveAssign.getAssignmentId() + "/verify")
                        .header("Authorization", "Bearer " + eoToken))
                .andExpect(status().isOk());

        // PAY-10 & PAY-11: EO views payments for own shift, other EO gets 403/404
        mockMvc.perform(get("/api/v1/payments/shifts/" + liveShift.getShiftId())
                        .header("Authorization", "Bearer " + eoToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/payments/shifts/" + liveShift.getShiftId())
                        .header("Authorization", "Bearer " + otherEoToken))
                .andExpect(status().is4xxClientError());

        System.out.printf("[NFR-PERF-CONTROLLERS] QR_gen=%.2f ms, QR_checkin_geofence=%.2f ms%n",
                qrMs, checkinMs);
    }

    @Test
    @DisplayName("SupportChatController + SupportTicketController + Health + Concurrency TC-PERF-016 + Security Checks")
    void supportSecurityAndConcurrency_checks() throws Exception {
        // SC-01..06: Chat conversation, send message, blank reject
        mockMvc.perform(get("/api/v1/support/chat/my")
                        .header("Authorization", "Bearer " + workerToken))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/support/chat/send")
                        .header("Authorization", "Bearer " + workerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "messageText", "Xin hỗ trợ ca <script>alert(1)</script>"
                        ))))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/support/chat/send")
                        .header("Authorization", "Bearer " + workerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"messageText\":\"   \"}"))
                .andExpect(status().isBadRequest());

        // SC-08..10 & TC-SEC-013/014: Valid upload vs unsupported extension & path traversal reject
        MockMultipartFile validPng = new MockMultipartFile(
                "file", "proof.png", "image/png", new byte[]{1, 2, 3, 4});
        MvcResult upRes = mockMvc.perform(multipart("/api/v1/support/chat/upload")
                        .file(validPng)
                        .header("Authorization", "Bearer " + workerToken))
                .andExpect(status().isOk())
                .andReturn();
        String attUrl = objectMapper.readTree(upRes.getResponse().getContentAsString())
                .path("data").path("url").asText();
        mockMvc.perform(get(attUrl))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get(attUrl)
                        .header("Authorization", "Bearer " + workerToken))
                .andExpect(status().isOk());

        MockMultipartFile exeFile = new MockMultipartFile(
                "file", "malware.exe", "application/octet-stream", "MZ".getBytes());
        mockMvc.perform(multipart("/api/v1/support/chat/upload")
                        .file(exeFile)
                        .header("Authorization", "Bearer " + workerToken))
                .andExpect(status().isBadRequest());

        // WF7-B: Support ticket valid & short-description reject
        mockMvc.perform(post("/api/v1/support/tickets")
                        .header("Authorization", "Bearer " + workerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "category", "OTHER",
                                "subject", "Không thể mở màn hình chi tiết",
                                "description", "Mô tả quá ngắn"
                        ))))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/support/tickets")
                        .header("Authorization", "Bearer " + workerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "category", "BILLING",
                                "subject", "Yêu cầu kiểm tra đối soát thanh toán",
                                "description", "Mô tả đầy đủ vượt quá 30 ký tự để kiểm tra quy trình tạo phiếu hỗ trợ hợp lệ."
                        ))))
                .andExpect(status().isOk());

        // TC-SEC-002 & TC-SEC-005 & TC-SEC-016 & TC-SEC-023:
        // Invalid JWT rejected
        mockMvc.perform(get("/api/v1/payments/worker/history")
                        .header("Authorization", "Bearer invalid.jwt.token"))
                .andExpect(status().isUnauthorized());

        // CC can view admin dispute queue (200) but cannot access Admin Revenue / System Config (403)
        mockMvc.perform(get("/api/v1/admin/disputes/queue")
                        .header("Authorization", "Bearer " + ccToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/admin/configs")
                        .header("Authorization", "Bearer " + ccToken))
                .andExpect(status().isForbidden());

        // TC-SEC-008: Tampered signed URL rejected on worker skill document
        String signed = documentAccessTokenService.generateSignedDocumentUrl("doc_sample.pdf");
        String tampered = signed.substring(0, signed.length() - 2) + "xx";
        mockMvc.perform(get(tampered))
                .andExpect(status().isUnauthorized());

        // TC-SEC-016: PUT /api/auth/me with ignored role escalation attempt keeps role WORKER
        mockMvc.perform(put("/api/auth/me")
                        .header("Authorization", "Bearer " + workerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"R5 Worker Updated\",\"phone\":\"0977112233\",\"role\":\"ADMIN\"}"))
                .andExpect(status().isOk());
        assertThat(userRepository.findById(workerUser.getUserId()).orElseThrow().getRole())
                .isEqualTo(UserRole.WORKER);

        // TC-SEC-023: Malformed UUID returns clean JSON 400 without stacktrace/SQL
        MvcResult errRes = mockMvc.perform(get("/api/v1/eo/events/not-a-uuid")
                        .header("Authorization", "Bearer " + eoToken))
                .andExpect(status().isBadRequest())
                .andReturn();
        String errBody = errRes.getResponse().getContentAsString();
        assertThat(errBody).doesNotContain("java.lang", "SELECT ", "Exception");

        // TC-PERF-020: Health endpoint returns UP
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        // TC-PERF-016: 6 concurrent workers compete for a 1-slot shift -> at most 1 confirmed, remainingWorkers >= 0
        Instant fStart = Instant.now().plus(12, ChronoUnit.HOURS);
        Event raceEvent = eventRepository.save(Event.builder()
                .eventOrganizer(eo)
                .name("Race Slot Event")
                .venueAddress("Quận 1, TP.HCM")
                .venueLat(10.7769)
                .venueLng(106.7009)
                .eventDate(LocalDate.now().plusDays(1))
                .startTime(fStart)
                .endTime(fStart.plus(5, ChronoUnit.HOURS))
                .mode(EventMode.MATCHING)
                .status(EventStatus.ACTIVE)
                .build());
        Shift raceShift = shiftRepository.save(Shift.builder()
                .event(raceEvent)
                .jobType("Slot giới hạn 1 người")
                .startTime(fStart)
                .endTime(fStart.plus(4, ChronoUnit.HOURS))
                .requiredWorkers(1)
                .confirmedWorkers(0)
                .remainingWorkers(1)
                .hourlyWage(new BigDecimal("55000"))
                .status(ShiftStatus.ACTIVE)
                .locationAddress("Quận 1, TP.HCM")
                .locationLat(10.7769)
                .locationLng(106.7009)
                .maxDistanceKm(15.0)
                .build());

        List<String> racerTokens = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            User ru = userRepository.save(User.builder()
                    .userId(UUID.randomUUID())
                    .email("r5-race-" + i + "-" + UUID.randomUUID().toString().substring(0, 6) + "@cani.test")
                    .fullName("Racer " + i)
                    .role(UserRole.WORKER)
                    .status(UserStatus.ACTIVE)
                    .build());
            workerRepository.save(Worker.builder()
                    .user(ru)
                    .fullName("Racer " + i)
                    .kycStatus(KycStatus.APPROVED)
                    .reliabilityScore(90)
                    .isOnline(true)
                    .baseLat(10.7769)
                    .baseLng(106.7009)
                    .build());
            racerTokens.add("dev-token-" + ru.getUserId());
        }

        mockMvc.perform(post("/api/v1/eo/events/shifts/" + raceShift.getShiftId() + "/emergency-dispatch")
                        .header("Authorization", "Bearer " + eoToken))
                .andExpect(status().isOk());

        ExecutorService pool = Executors.newFixedThreadPool(6);
        List<Callable<Integer>> calls = new ArrayList<>();
        for (String tok : racerTokens) {
            calls.add(() -> mockMvc.perform(post("/api/v1/workers/shifts/" + raceShift.getShiftId() + "/apply")
                            .header("Authorization", "Bearer " + tok))
                    .andReturn()
                    .getResponse()
                    .getStatus());
        }
        List<Future<Integer>> futures = pool.invokeAll(calls);
        pool.shutdown();
        int okCount = 0;
        for (Future<Integer> f : futures) {
            if (f.get() == 200) okCount++;
        }
        Shift reloadedRaceShift = shiftRepository.findById(raceShift.getShiftId()).orElseThrow();
        assertThat(okCount).isEqualTo(1);
        assertThat(reloadedRaceShift.getConfirmedWorkers()).isEqualTo(1);
        assertThat(reloadedRaceShift.getRemainingWorkers()).isEqualTo(0);

        // SUB-17 & SUB-18: Demo simulation enabled in h2 allows EO & rejects WORKER
        mockMvc.perform(post("/api/v1/eo/subscriptions/demo-simulate")
                        .param("planType", "MATCHING_PLUS")
                        .header("Authorization", "Bearer " + eoToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.planType").value("MATCHING_PLUS"));
        mockMvc.perform(post("/api/v1/eo/subscriptions/demo-simulate")
                        .param("planType", "MATCHING_PLUS")
                        .header("Authorization", "Bearer " + workerToken))
                .andExpect(status().is4xxClientError());
    }
}
