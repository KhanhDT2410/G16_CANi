package com.cani.integration;

import com.cani.config.PayOSConfig;
import com.cani.entity.*;
import com.cani.entity.enums.*;
import com.cani.repository.*;
import com.cani.service.DirectPaymentService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "cani.payos.checksum-key=test-payos-checksum-key-1234567890",
        "cani.payos.client-id=test-client-id",
        "cani.payos.api-key=test-api-key",
        "cani.payos.default-account-number=0123456789",
        "cani.payos.default-bin=970422"
})
@ActiveProfiles("h2")
@AutoConfigureMockMvc
@DisplayName("E2E Integration + Security + NFR Performance Tests (Core Flows)")
class EndToEndCoreFlowsAndNfrTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private PayOSConfig payOSConfig;
    @Autowired private DirectPaymentService directPaymentService;

    @Autowired private UserRepository userRepository;
    @Autowired private EventOrganizerRepository eoRepository;
    @Autowired private WorkerRepository workerRepository;
    @Autowired private EventRepository eventRepository;
    @Autowired private ShiftRepository shiftRepository;
    @Autowired private ShiftAssignmentRepository assignmentRepository;
    @Autowired private AttendanceLogRepository attendanceLogRepository;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private PaymentTransactionRepository paymentTransactionRepository;
    @Autowired private DisputeRepository disputeRepository;
    @Autowired private DisputeDecisionRepository disputeDecisionRepository;
    @Autowired private PlanRepository planRepository;
    @Autowired private PayOSOrderRepository payOSOrderRepository;
    @Autowired private SubscriptionRepository subscriptionRepository;

    private User eoUser;
    private EventOrganizer eo;
    private User workerUser;
    private Worker worker;
    private User strangerUser;
    private User ccUser;
    private User adminUser;
    private User lockedUser;

    private String eoToken;
    private String workerToken;
    private String strangerToken;
    private String ccToken;
    private String adminToken;
    private String lockedToken;

    @BeforeEach
    void setUpActors() {
        String tag = UUID.randomUUID().toString().substring(0, 8);

        eoUser = userRepository.save(User.builder()
                .userId(UUID.randomUUID())
                .email("e2e-eo-" + tag + "@cani.test")
                .fullName("E2E Organizer " + tag)
                .role(UserRole.EVENT_ORGANIZER)
                .status(UserStatus.ACTIVE)
                .build());
        eo = eoRepository.save(EventOrganizer.builder()
                .user(eoUser)
                .companyName("E2E Events " + tag)
                .verificationStatus(VerificationStatus.APPROVED)
                .build());
        eoToken = "dev-token-" + eoUser.getUserId();

        workerUser = userRepository.save(User.builder()
                .userId(UUID.randomUUID())
                .email("e2e-worker-" + tag + "@cani.test")
                .fullName("E2E Worker " + tag)
                .role(UserRole.WORKER)
                .status(UserStatus.ACTIVE)
                .build());
        worker = workerRepository.save(Worker.builder()
                .user(workerUser)
                .fullName("E2E Worker " + tag)
                .kycStatus(KycStatus.APPROVED)
                .reliabilityScore(90)
                .bankCode("MB")
                .bankAccountNumber("0987654321")
                .bankAccountName("E2E WORKER")
                .build());
        workerToken = "dev-token-" + workerUser.getUserId();

        strangerUser = userRepository.save(User.builder()
                .userId(UUID.randomUUID())
                .email("e2e-stranger-" + tag + "@cani.test")
                .fullName("E2E Stranger")
                .role(UserRole.WORKER)
                .status(UserStatus.ACTIVE)
                .build());
        workerRepository.save(Worker.builder().user(strangerUser).fullName("E2E Stranger").build());
        strangerToken = "dev-token-" + strangerUser.getUserId();

        ccUser = userRepository.save(User.builder()
                .userId(UUID.randomUUID())
                .email("e2e-cc-" + tag + "@cani.test")
                .fullName("E2E CC Specialist")
                .role(UserRole.CUSTOMER_CARE)
                .status(UserStatus.ACTIVE)
                .build());
        ccToken = "dev-token-" + ccUser.getUserId();

        adminUser = userRepository.save(User.builder()
                .userId(UUID.randomUUID())
                .email("e2e-admin-" + tag + "@cani.test")
                .fullName("E2E Admin")
                .role(UserRole.ADMIN)
                .status(UserStatus.ACTIVE)
                .build());
        adminToken = "dev-token-" + adminUser.getUserId();

        lockedUser = userRepository.save(User.builder()
                .userId(UUID.randomUUID())
                .email("e2e-locked-" + tag + "@cani.test")
                .fullName("E2E Locked")
                .role(UserRole.WORKER)
                .status(UserStatus.LOCKED)
                .build());
        lockedToken = "dev-token-" + lockedUser.getUserId();
    }

    private ShiftAssignment createCompletedAssignment(Instant endTime) {
        Event event = eventRepository.save(Event.builder()
                .eventOrganizer(eo)
                .name("E2E Gala")
                .venueAddress("Quận 1, TP.HCM")
                .venueLat(10.7769)
                .venueLng(106.7009)
                .eventDate(LocalDate.now())
                .startTime(endTime.minus(4, ChronoUnit.HOURS))
                .endTime(endTime)
                .mode(EventMode.INVITE)
                .status(EventStatus.COMPLETED)
                .build());

        Shift shift = shiftRepository.save(Shift.builder()
                .event(event)
                .jobType("Lễ tân")
                .startTime(endTime.minus(4, ChronoUnit.HOURS))
                .endTime(endTime)
                .hourlyWage(new BigDecimal("50000"))
                .allowance(new BigDecimal("20000"))
                .requiredWorkers(1)
                .confirmedWorkers(1)
                .status(ShiftStatus.COMPLETED)
                .build());

        ShiftAssignment sa = assignmentRepository.save(ShiftAssignment.builder()
                .shift(shift)
                .worker(worker)
                .status(AssignmentStatus.COMPLETED)
                .eoConfirmed(true)
                .eoConfirmedAt(Instant.now())
                .source(AssignmentSource.DIRECT)
                .build());

        attendanceLogRepository.save(AttendanceLog.builder()
                .shiftAssignment(sa)
                .worker(worker)
                .checkinTime(endTime.minus(4, ChronoUnit.HOURS))
                .checkoutTime(endTime)
                .hoursWorked(new BigDecimal("4.00"))
                .isOnTime(true)
                .attendanceStatus(AttendanceStatus.CHECKED_OUT)
                .build());

        directPaymentService.createInitialPayment(sa);
        return sa;
    }

    @Test
    @DisplayName("E2E-PAY: Thanh toán nhiều đợt (CONFIRMED_PARTIAL -> bổ sung -> CONFIRMED_FULL), chặn ghi đè, 7-day UNVERIFIED & IDOR")
    void e2e_directPaymentMultiInstallment_and_overdueUnverified_and_idor() throws Exception {
        ShiftAssignment sa = createCompletedAssignment(Instant.now().minus(1, ChronoUnit.HOURS));
        UUID assignmentId = sa.getAssignmentId();

        // 1. Đợt 1: EO khai báo 220.000 đ
        Map<String, Object> declare1 = Map.of(
                "assignmentId", assignmentId.toString(),
                "declaredAmount", 220000,
                "paymentMethod", "BANK_TRANSFER",
                "externalRef", "VCB-E2E-1",
                "paymentProofUrl", "https://example.test/proof1.jpg"
        );
        mockMvc.perform(post("/api/v1/payments/eo/declare")
                        .header("Authorization", "Bearer " + eoToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(declare1)))
                .andExpect(status().isOk());

        // 2. Worker xác nhận mới nhận 100.000 đ (RECEIVED_PARTIAL)
        Map<String, Object> confirm1 = Map.of(
                "confirmStatus", "RECEIVED_PARTIAL",
                "receivedAmount", 100000,
                "comment", "Mới nhận 100k, còn thiếu 120k"
        );
        MvcResult partialRes = mockMvc.perform(post("/api/v1/payments/worker/confirm/" + assignmentId)
                        .header("Authorization", "Bearer " + workerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(confirm1)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode partialData = objectMapper.readTree(partialRes.getResponse().getContentAsString()).path("data");
        assertThat(partialData.path("status").asText()).isEqualTo("CONFIRMED_PARTIAL");
        assertThat(partialData.path("confirmedReceivedAmount").decimalValue()).isEqualByComparingTo("100000");
        assertThat(partialData.path("remainingAmount").decimalValue()).isEqualByComparingTo("120000");

        // 3. Đợt 2: EO chuyển bù 120.000 đ
        Map<String, Object> declare2 = Map.of(
                "assignmentId", assignmentId.toString(),
                "declaredAmount", 120000,
                "paymentMethod", "CASH",
                "externalRef", "CASH-E2E-2"
        );
        mockMvc.perform(post("/api/v1/payments/eo/declare")
                        .header("Authorization", "Bearer " + eoToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(declare2)))
                .andExpect(status().isOk());

        // 4. Worker xác nhận nốt 120.000 đ -> tự động đạt CONFIRMED_FULL & lưu đủ 2 transactions
        Map<String, Object> confirm2 = Map.of(
                "confirmStatus", "RECEIVED_PARTIAL",
                "receivedAmount", 120000,
                "comment", "Đã nhận đủ phần còn thiếu"
        );
        MvcResult fullRes = mockMvc.perform(post("/api/v1/payments/worker/confirm/" + assignmentId)
                        .header("Authorization", "Bearer " + workerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(confirm2)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode fullData = objectMapper.readTree(fullRes.getResponse().getContentAsString()).path("data");
        assertThat(fullData.path("status").asText()).isEqualTo("CONFIRMED_FULL");
        assertThat(fullData.path("confirmedReceivedAmount").decimalValue()).isEqualByComparingTo("220000");
        assertThat(fullData.path("remainingAmount").decimalValue()).isEqualByComparingTo("0");
        assertThat(fullData.path("transactions")).hasSize(2);

        // 5. Không thể ghi đè CONFIRMED_FULL
        mockMvc.perform(post("/api/v1/payments/eo/declare")
                        .header("Authorization", "Bearer " + eoToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(declare2)))
                .andExpect(status().isBadRequest());

        // 6. IDOR: Người lạ truy cập Payment bị chặn 404
        mockMvc.perform(get("/api/v1/payments/assignments/" + assignmentId)
                        .header("Authorization", "Bearer " + strangerToken))
                .andExpect(status().isNotFound());

        // 7. Khoản NOT_DECLARED quá 7 ngày tự động chuyển UNVERIFIED
        ShiftAssignment oldSa = createCompletedAssignment(Instant.now().minus(9, ChronoUnit.DAYS));
        int marked = directPaymentService.markOverduePaymentsUnverifiedAt(Instant.now());
        assertThat(marked).isGreaterThanOrEqualTo(1);
        Payment overdue = paymentRepository.findByAssignmentId(oldSa.getAssignmentId()).orElseThrow();
        assertThat(overdue.getStatus()).isEqualTo(PaymentStatus.UNVERIFIED);
    }

    @Test
    @DisplayName("E2E-DISPUTE: NOT_RECEIVED -> Auto Dispute -> Level-1 CC (EO_FAULT) -> Escalate -> Level-2 Admin (PARTIAL + adjustedAmount) -> Giữ nguyên lịch sử")
    void e2e_disputeLifecycle_with_decisionHistory_and_paymentSync() throws Exception {
        ShiftAssignment sa = createCompletedAssignment(Instant.now().minus(2, ChronoUnit.HOURS));
        UUID assignmentId = sa.getAssignmentId();

        // EO khai báo 220k nhưng Worker báo NOT_RECEIVED -> tự tạo Payment Dispute
        mockMvc.perform(post("/api/v1/payments/eo/declare")
                        .header("Authorization", "Bearer " + eoToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "assignmentId", assignmentId.toString(),
                                "declaredAmount", 220000,
                                "paymentMethod", "BANK_TRANSFER"
                        ))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/payments/worker/confirm/" + assignmentId)
                        .header("Authorization", "Bearer " + workerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "confirmStatus", "NOT_RECEIVED",
                                "comment", "Tài khoản ngân hàng chưa nhận được tiền chuyển khoản từ Ban tổ chức."
                        ))))
                .andExpect(status().isOk());

        Dispute dispute = disputeRepository.findByAssignmentIdOrderByCreatedAtDesc(assignmentId).get(0);
        assertThat(dispute.getStatus()).isEqualTo(DisputeStatus.OPEN);

        // Khi Dispute đang OPEN, EO bị chặn khai báo đè
        mockMvc.perform(post("/api/v1/payments/eo/declare")
                        .header("Authorization", "Bearer " + eoToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "assignmentId", assignmentId.toString(),
                                "declaredAmount", 220000,
                                "paymentMethod", "CASH"
                        ))))
                .andExpect(status().isBadRequest());

        // CC nhận đơn (OPEN -> INVESTIGATING) & ra phán quyết Level-1 EO_FAULT
        mockMvc.perform(post("/api/v1/admin/disputes/" + dispute.getDisputeId() + "/assign")
                        .header("Authorization", "Bearer " + ccToken))
                .andExpect(status().isOk());

        String ccRationale = "Qua đối chiếu biên lai và sao kê ngân hàng của nhân sự, xác nhận Ban tổ chức chưa chuyển khoản thành công đúng hạn (đủ 100 ký tự).";
        mockMvc.perform(post("/api/v1/admin/disputes/" + dispute.getDisputeId() + "/decision")
                        .header("Authorization", "Bearer " + ccToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "outcome", "EO_FAULT",
                                "rationale", ccRationale
                        ))))
                .andExpect(status().isOk());

        // EO kháng nghị trong 7 ngày -> ESCALATED
        mockMvc.perform(post("/api/v1/disputes/" + dispute.getDisputeId() + "/escalate")
                        .header("Authorization", "Bearer " + eoToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reason", "Tôi đã chuyển khoản lại một phần trước đó, đề nghị Quản trị viên xem xét lại."
                        ))))
                .andExpect(status().isOk());

        // CC bị chặn không được phán quyết đơn ESCALATED
        mockMvc.perform(post("/api/v1/admin/disputes/" + dispute.getDisputeId() + "/decision")
                        .header("Authorization", "Bearer " + ccToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "outcome", "WORKER_FAULT",
                                "rationale", "Thử nghiệm vượt quyền Customer Care đối với tranh chấp đã kháng nghị lên Admin (đủ 100 ký tự)."
                        ))))
                .andExpect(status().isBadRequest());

        // Admin ra quyết định Level-2 PARTIAL với adjustedAmount = 150000
        String adminRationale = "Quản trị viên đã kiểm tra toàn bộ chứng từ kháng nghị, chốt mức thù lao điều chỉnh 150.000đ và yêu cầu EO thanh toán phần còn lại.";
        MvcResult finalRes = mockMvc.perform(post("/api/v1/admin/disputes/" + dispute.getDisputeId() + "/decision")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "outcome", "PARTIAL",
                                "adjustedAmount", 150000,
                                "rationale", adminRationale
                        ))))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode finalData = objectMapper.readTree(finalRes.getResponse().getContentAsString()).path("data");
        assertThat(finalData.path("status").asText()).isEqualTo("FINAL_RESOLVED");
        assertThat(finalData.path("outcome").asText()).isEqualTo("EO_FAULT"); // Bảo toàn Level-1
        assertThat(finalData.path("finalOutcome").asText()).isEqualTo("PARTIAL");
        assertThat(finalData.path("adjustedAmount").decimalValue()).isEqualByComparingTo("150000");
        assertThat(finalData.path("decisions")).hasSize(2);

        Payment syncedPayment = paymentRepository.findByAssignmentId(assignmentId).orElseThrow();
        assertThat(syncedPayment.getStatus()).isEqualTo(PaymentStatus.CONFIRMED_PARTIAL);
        assertThat(syncedPayment.getAgreedAmount()).isEqualByComparingTo("150000");
    }

    @Test
    @DisplayName("E2E-SUB-PAYOS: Danh mục gói -> Tạo PayOSOrder -> Từ chối chữ ký sai -> Webhook hợp lệ kích hoạt gói & Idempotent")
    void e2e_subscriptionPayOS_and_webhookHmac_and_idempotency() throws Exception {
        Plan matchingPlus = planRepository.findAll().stream()
                .filter(p -> p.getPlanType() == PlanType.MATCHING_PLUS)
                .findFirst()
                .orElseGet(() -> planRepository.save(Plan.builder()
                        .planName("Gói Tiêu Chuẩn E2E " + UUID.randomUUID().toString().substring(0, 6))
                        .planType(PlanType.MATCHING_PLUS)
                        .price(new BigDecimal("99000"))
                        .durationDays(30)
                        .maxEvents(5)
                        .maxShifts(25)
                        .maxWorkers(80)
                        .baseMatchingQuota(5)
                        .build()));

        // 1. Lấy danh sách gói
        mockMvc.perform(get("/api/v1/eo/subscriptions/plans")
                        .header("Authorization", "Bearer " + eoToken))
                .andExpect(status().isOk());

        // 2. Tạo đơn PayOSOrder
        MvcResult createRes = mockMvc.perform(post("/api/v1/eo/subscriptions/purchase-payos")
                        .header("Authorization", "Bearer " + eoToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "planId", matchingPlus.getPlanId().toString(),
                                "planType", "MATCHING_PLUS"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        long orderCode = objectMapper.readTree(createRes.getResponse().getContentAsString())
                .path("data").path("orderCode").asLong();
        PayOSOrder order = payOSOrderRepository.findByOrderCode(orderCode).orElseThrow();
        assertThat(order.getStatus()).isEqualTo(PayosOrderStatus.PENDING);

        // 3. Webhook chữ ký sai -> 400
        Map<String, Object> webhookData = new TreeMap<>();
        webhookData.put("amount", matchingPlus.getPrice().intValue());
        webhookData.put("code", "00");
        webhookData.put("orderCode", orderCode);
        webhookData.put("status", "PAID");

        mockMvc.perform(post("/api/v1/eo/subscriptions/payos-webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "data", webhookData,
                                "signature", "invalid-signature-xyz"
                        ))))
                .andExpect(status().isBadRequest());

        // 4. Tính chữ ký HMAC-SHA256 hợp lệ & gửi webhook 2 lần (idempotent)
        String rawSign = "amount=" + webhookData.get("amount")
                + "&code=00&orderCode=" + orderCode + "&status=PAID";
        String validSig = PayOSConfig.hmacSha256(rawSign, payOSConfig.getChecksumKey());
        String validPayload = objectMapper.writeValueAsString(Map.of("data", webhookData, "signature", validSig));

        mockMvc.perform(post("/api/v1/eo/subscriptions/payos-webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validPayload))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/eo/subscriptions/payos-webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validPayload))
                .andExpect(status().isOk());

        PayOSOrder paidOrder = payOSOrderRepository.findByOrderCode(orderCode).orElseThrow();
        assertThat(paidOrder.getStatus()).isEqualTo(PayosOrderStatus.PAID);
        List<Subscription> activeSubs = subscriptionRepository.findActiveSubscriptions(
                eo.getEoId(), SubscriptionStatus.ACTIVE, Instant.now());
        assertThat(activeSubs).hasSize(1);
    }

    @Test
    @DisplayName("NFR-SEC & NFR-PERF: Kiểm tra RBAC, khóa tài khoản, Auth 401 và đo P95 latency thực tế")
    void nfr_securityAndPerformance_checks() throws Exception {
        // Security checks
        mockMvc.perform(get("/api/v1/payments/eo/history"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/admin/disputes/queue")
                        .header("Authorization", "Bearer " + workerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/admin/plans")
                        .header("Authorization", "Bearer " + eoToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/payments/worker/history")
                        .header("Authorization", "Bearer " + lockedToken))
                .andExpect(status().isUnauthorized());

        // Performance P95 checks (20 samples)
        List<Double> readLatenciesMs = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            long start = System.nanoTime();
            mockMvc.perform(get("/api/v1/eo/subscriptions/plans")
                            .header("Authorization", "Bearer " + eoToken))
                    .andExpect(status().isOk());
            readLatenciesMs.add((System.nanoTime() - start) / 1_000_000.0);
        }
        Collections.sort(readLatenciesMs);
        double p95Read = readLatenciesMs.get((int) Math.ceil(0.95 * readLatenciesMs.size()) - 1);

        ShiftAssignment sa = createCompletedAssignment(Instant.now().minus(1, ChronoUnit.HOURS));
        long writeStart = System.nanoTime();
        mockMvc.perform(post("/api/v1/payments/eo/declare")
                        .header("Authorization", "Bearer " + eoToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "assignmentId", sa.getAssignmentId().toString(),
                                "declaredAmount", 220000,
                                "paymentMethod", "CASH"
                        ))))
                .andExpect(status().isOk());
        double paymentWriteMs = (System.nanoTime() - writeStart) / 1_000_000.0;

        System.out.printf("[NFR-PERF] Plans GET 20-req p95=%.2f ms, Payment Declare write=%.2f ms%n",
                p95Read, paymentWriteMs);
        assertThat(p95Read).isLessThan(500.0);
        assertThat(paymentWriteMs).isLessThan(500.0);
    }
}
