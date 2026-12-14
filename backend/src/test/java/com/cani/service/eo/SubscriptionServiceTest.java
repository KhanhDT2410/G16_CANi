package com.cani.service.eo;

import com.cani.config.PayOSConfig;
import com.cani.dto.subscription.*;
import com.cani.entity.EventOrganizer;
import com.cani.entity.PayOSOrder;
import com.cani.entity.Plan;
import com.cani.entity.Subscription;
import com.cani.entity.User;
import com.cani.entity.enums.PayosOrderStatus;
import com.cani.entity.enums.PlanType;
import com.cani.entity.enums.SubscriptionStatus;
import com.cani.entity.enums.UserRole;
import com.cani.entity.enums.UserStatus;
import com.cani.entity.enums.VerificationStatus;
import com.cani.exception.AppException;
import com.cani.exception.BadRequestException;
import com.cani.exception.ResourceNotFoundException;
import com.cani.repository.EventOrganizerRepository;
import com.cani.repository.SubscriptionRepository;
import com.cani.service.NotificationService;
import com.cani.service.PayOSService;
import com.cani.service.SubscriptionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.reflect.Constructor;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Exhaustive Unit Test Suite for SubscriptionService (Event Organizer Billing & Quota Engine).
 * Covers FC-SUB-01, FC-SUB-02, FC-SUB-03 (PayOS VietQR Gateway, BR-08) conforming to IEEE 829.
 */
@ExtendWith(MockitoExtension.class)
class SubscriptionServiceTest {

    @Mock
    private SubscriptionRepository subscriptionRepository;

    @Mock
    private com.cani.repository.PlanRepository planRepository;

    @org.mockito.Spy
    private com.fasterxml.jackson.databind.ObjectMapper objectMapper = new com.fasterxml.jackson.databind.ObjectMapper();

    @Mock
    private EventOrganizerRepository eventOrganizerRepository;

    @Mock
    private PayOSConfig payOSConfig;

    @Mock
    private PayOSService payOSService;

    @Mock
    private com.cani.repository.PayOSOrderRepository payOSOrderRepository;

    @Mock
    private NotificationService notificationService;

    @InjectMocks
    private SubscriptionService subscriptionService;

    private User sampleUser;
    private EventOrganizer sampleEo;
    private UUID sampleUserId;
    private UUID sampleEoId;

    @BeforeEach
    void setUp() {
        sampleUserId = UUID.fromString("11111111-1111-1111-1111-111111111111");
        sampleEoId = UUID.fromString("22222222-2222-2222-2222-222222222222");

        sampleUser = User.builder()
                .userId(sampleUserId)
                .email("eo@cani.vn")
                .role(UserRole.EVENT_ORGANIZER)
                .status(UserStatus.ACTIVE)
                .build();

        sampleEo = EventOrganizer.builder()
                .eoId(sampleEoId)
                .user(sampleUser)
                .companyName("Event Pro Vietnam")
                .verificationStatus(VerificationStatus.APPROVED)
                .build();

        ReflectionTestUtils.setField(subscriptionService, "notificationService", notificationService);
        ReflectionTestUtils.setField(subscriptionService, "payOSOrderRepository", payOSOrderRepository);
        ReflectionTestUtils.setField(subscriptionService, "strictQuotaEnforcement", false);
        ReflectionTestUtils.setField(subscriptionService, "demoEnabled", true);

        lenient().when(planRepository.findAll()).thenReturn(List.of(
                Plan.builder()
                        .planId(UUID.randomUUID())
                        .planName("Gói Trải Nghiệm (Khởi Nghiệp)")
                        .planType(PlanType.FREE_TRIAL)
                        .price(BigDecimal.ZERO)
                        .durationDays(30)
                        .maxEvents(2)
                        .maxShifts(6)
                        .maxWorkers(20)
                        .build(),
                Plan.builder()
                        .planId(UUID.randomUUID())
                        .planName("Gói Tiêu Chuẩn")
                        .planType(PlanType.MATCHING_PLUS)
                        .price(BigDecimal.valueOf(99000))
                        .durationDays(30)
                        .maxEvents(5)
                        .maxShifts(25)
                        .maxWorkers(80)
                        .build(),
                Plan.builder()
                        .planId(UUID.randomUUID())
                        .planName("Gói Chuyên Nghiệp (Doanh nghiệp)")
                        .planType(PlanType.ENTERPRISE)
                        .price(BigDecimal.valueOf(249000))
                        .durationDays(30)
                        .maxEvents(20)
                        .maxShifts(100)
                        .maxWorkers(300)
                        .build()
        ));
    }

    private void seedPendingOrder(long orderCode, UUID eoId, PlanType planType) {
        try {
            Class<?> recordClass = Class.forName("com.cani.service.SubscriptionService$PendingOrder");
            Constructor<?> ctor = recordClass.getDeclaredConstructor(UUID.class, PlanType.class, BigDecimal.class, Instant.class);
            ctor.setAccessible(true);
            Object orderInstance = ctor.newInstance(eoId, planType, BigDecimal.valueOf(199000), Instant.now());
            @SuppressWarnings("unchecked")
            Map<String, Object> pendingOrders = (Map<String, Object>) ReflectionTestUtils.getField(subscriptionService, "pendingOrders");
            if (pendingOrders != null) {
                pendingOrders.put("PAYOS_" + orderCode, orderInstance);
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed to seed pending order for testing", e);
        }
    }

    // =========================================================================
    // 1. getAvailablePlans() - FC-SUB-01
    // =========================================================================
    @Nested
    @DisplayName("1. getAvailablePlans() Tests")
    class GetAvailablePlansTests {

        @Test
        @DisplayName("UTC001: Trả về đầy đủ 3 gói cước chuẩn: FREE_TRIAL, MATCHING_PLUS, ENTERPRISE")
        void getAvailablePlans_ReturnsThreePlansWithCorrectAttributes() {
            List<SubscriptionPlanDto> plans = subscriptionService.getAvailablePlans();

            assertThat(plans).hasSize(3);
            assertThat(plans).extracting(SubscriptionPlanDto::getPlanType)
                    .containsExactlyInAnyOrder(PlanType.FREE_TRIAL, PlanType.MATCHING_PLUS, PlanType.ENTERPRISE);

            SubscriptionPlanDto matchingPlus = plans.stream()
                    .filter(p -> p.getPlanType() == PlanType.MATCHING_PLUS)
                    .findFirst().orElseThrow();
            assertThat(matchingPlus.getPrice()).isEqualByComparingTo(BigDecimal.valueOf(99000));
            assertThat(matchingPlus.getMaxEvents()).isEqualTo(5);
            assertThat(matchingPlus.getDurationDays()).isEqualTo(30);
        }
    }

    // =========================================================================
    // 2. createPayOSPaymentSession() - FC-SUB-01
    // =========================================================================
    @Nested
    @DisplayName("2. createPayOSPaymentSession() Tests")
    class PayOSSessionTests {

        @Test
        @DisplayName("UTC002: EO khởi tạo thanh toán VietQR gói trả phí thành công gọi PayOSService")
        void createPayOSPaymentSession_PaidPlan_CallsPayOSService() {
            when(eventOrganizerRepository.findByUser_UserId(sampleUserId)).thenReturn(Optional.of(sampleEo));

            PayOSPaymentResponseDto mockPayOSResponse = PayOSPaymentResponseDto.builder()
                    .orderCode(12345678L)
                    .checkoutUrl("https://pay.payos.vn/web/12345678")
                    .qrCode("vietqr_data_string")
                    .amount(99000)
                    .description("Mua MATCHING_PLUS")
                    .build();

            when(payOSService.createPaymentRequest(anyLong(), anyInt(), anyString(), any(), any()))
                    .thenReturn(mockPayOSResponse);

            PurchaseSubscriptionRequestDto request = new PurchaseSubscriptionRequestDto();
            request.setPlanType(PlanType.MATCHING_PLUS);

            PayOSPaymentResponseDto response = subscriptionService.createPayOSPaymentSession(sampleUserId, request);

            assertThat(response).isNotNull();
            assertThat(response.getOrderCode()).isEqualTo(12345678L);
            assertThat(response.getCheckoutUrl()).contains("pay.payos.vn");
            verify(payOSService, times(1)).createPaymentRequest(anyLong(), eq(99000), anyString(), any(), any());
        }

        @Test
        @DisplayName("UTC003: Người dùng không phải EO bị từ chối khởi tạo thanh toán PayOS (403 FORBIDDEN)")
        void createPayOSPaymentSession_NotEO_ThrowsAppException403() {
            when(eventOrganizerRepository.findByUser_UserId(sampleUserId)).thenReturn(Optional.empty());

            PurchaseSubscriptionRequestDto request = new PurchaseSubscriptionRequestDto();
            request.setPlanType(PlanType.MATCHING_PLUS);

            AppException ex = assertThrows(AppException.class, () ->
                    subscriptionService.createPayOSPaymentSession(sampleUserId, request));
            assertThat(ex.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(ex.getMessage()).contains("Chỉ Ban tổ chức mới có quyền mua gói cước");
        }

        @Test
        @DisplayName("UTC004: Mua gói FREE_TRIAL qua PayOS kích hoạt ngay lập tức mà không gọi cổng thanh toán")
        void createPayOSPaymentSession_FreeTrialPlan_ActivatesImmediatelyWithoutGateway() {
            when(eventOrganizerRepository.findByUser_UserId(sampleUserId)).thenReturn(Optional.of(sampleEo));
            when(subscriptionRepository.save(any(Subscription.class))).thenAnswer(i -> {
                Subscription s = i.getArgument(0);
                s.setSubscriptionId(UUID.randomUUID());
                return s;
            });
            when(eventOrganizerRepository.save(any(EventOrganizer.class))).thenAnswer(i -> i.getArgument(0));

            PurchaseSubscriptionRequestDto request = new PurchaseSubscriptionRequestDto();
            request.setPlanType(PlanType.FREE_TRIAL);

            PayOSPaymentResponseDto response = subscriptionService.createPayOSPaymentSession(sampleUserId, request);

            assertThat(response).isNotNull();
            assertThat(response.getCheckoutUrl()).isEmpty();
            assertThat(response.getDescription()).contains("Kích hoạt Gói Trải Nghiệm thành công");
            verify(payOSService, never()).createPaymentRequest(anyLong(), anyInt(), anyString(), any(), any());
            verify(subscriptionRepository, times(1)).save(any(Subscription.class));
        }

        @Test
        @DisplayName("UTC004b: Có nhiều gói cùng PlanType (45K và 99K) -> chọn gói 99K theo planId gửi đúng số tiền 99.000đ sang PayOS")
        void createPayOSPaymentSession_MultiplePlansSameTypeWithPlanId_UsesSelectedHigherPlanPrice() {
            UUID cheapPlanId = UUID.randomUUID();
            UUID higherPlanId = UUID.randomUUID();

            Plan cheapPlan = Plan.builder()
                    .planId(cheapPlanId)
                    .planName("Gói Cơ Bản 45K")
                    .planType(PlanType.MATCHING_PLUS)
                    .price(BigDecimal.valueOf(45000))
                    .durationDays(30)
                    .maxEvents(2)
                    .maxShifts(10)
                    .maxWorkers(30)
                    .build();
            Plan higherPlan = Plan.builder()
                    .planId(higherPlanId)
                    .planName("Gói Tiêu Chuẩn 99K")
                    .planType(PlanType.MATCHING_PLUS)
                    .price(BigDecimal.valueOf(99000))
                    .durationDays(30)
                    .maxEvents(5)
                    .maxShifts(25)
                    .maxWorkers(80)
                    .build();

            when(eventOrganizerRepository.findByUser_UserId(sampleUserId)).thenReturn(Optional.of(sampleEo));
            when(planRepository.findById(higherPlanId)).thenReturn(Optional.of(higherPlan));
            when(payOSOrderRepository.nextOrderCode()).thenReturn(1000000777L);
            when(payOSService.createPaymentRequest(anyLong(), anyInt(), anyString(), any(), any()))
                    .thenAnswer(inv -> PayOSPaymentResponseDto.builder()
                            .orderCode(inv.getArgument(0))
                            .amount(inv.getArgument(1))
                            .description(inv.getArgument(2))
                            .checkoutUrl("https://pay.payos.vn/web/1000000777")
                            .status("PENDING")
                            .build());

            PurchaseSubscriptionRequestDto request = PurchaseSubscriptionRequestDto.builder()
                    .planId(higherPlanId)
                    .planType(PlanType.MATCHING_PLUS)
                    .build();

            PayOSPaymentResponseDto response = subscriptionService.createPayOSPaymentSession(sampleUserId, request);

            assertThat(response.getAmount()).isEqualTo(99000);
            verify(payOSService).createPaymentRequest(eq(1000000777L), eq(99000), anyString(), any(), any());
            verify(payOSOrderRepository).save(argThat(order ->
                    higherPlanId.equals(order.getPlanId())
                            && order.getAmount().compareTo(BigDecimal.valueOf(99000)) == 0));
        }

        @Test
        @DisplayName("UTC004c: Có nhiều gói cùng PlanType nhưng không truyền planId -> từ chối BadRequestException thay vì âm thầm chọn gói rẻ nhất")
        void createPayOSPaymentSession_MultiplePlansSameTypeWithoutPlanId_ThrowsBadRequestException() {
            Plan cheapPlan = Plan.builder()
                    .planId(UUID.randomUUID())
                    .planName("Gói Cơ Bản 45K")
                    .planType(PlanType.MATCHING_PLUS)
                    .price(BigDecimal.valueOf(45000))
                    .durationDays(30)
                    .maxEvents(2)
                    .build();
            Plan higherPlan = Plan.builder()
                    .planId(UUID.randomUUID())
                    .planName("Gói Tiêu Chuẩn 99K")
                    .planType(PlanType.MATCHING_PLUS)
                    .price(BigDecimal.valueOf(99000))
                    .durationDays(30)
                    .maxEvents(5)
                    .build();

            when(eventOrganizerRepository.findByUser_UserId(sampleUserId)).thenReturn(Optional.of(sampleEo));
            when(planRepository.findAll()).thenReturn(List.of(cheapPlan, higherPlan));

            PurchaseSubscriptionRequestDto request = PurchaseSubscriptionRequestDto.builder()
                    .planType(PlanType.MATCHING_PLUS)
                    .build();

            BadRequestException ex = assertThrows(BadRequestException.class, () ->
                    subscriptionService.createPayOSPaymentSession(sampleUserId, request));
            assertThat(ex.getMessage()).contains("planId");
            verifyNoInteractions(payOSService);
        }
    }

    // =========================================================================
    // 3. confirmPayOSPaymentForUser() - FC-SUB-01
    // =========================================================================
    @Nested
    @DisplayName("3. confirmPayOSPaymentForUser() Tests")
    class PayOSConfirmTests {

        @Test
        @DisplayName("UTC005: Xác nhận thanh toán PayOS thành công kích hoạt gói cước và gửi thông báo cho EO")
        void confirmPayOSPaymentForUser_Success_ActivatesSubscriptionAndSendsNotification() {
            long orderCode = 998877L;
            seedPendingOrder(orderCode, sampleEoId, PlanType.MATCHING_PLUS);

            when(eventOrganizerRepository.findByUser_UserId(sampleUserId)).thenReturn(Optional.of(sampleEo));
            when(subscriptionRepository.save(any(Subscription.class))).thenAnswer(i -> {
                Subscription s = i.getArgument(0);
                s.setSubscriptionId(UUID.randomUUID());
                return s;
            });
            when(eventOrganizerRepository.save(any(EventOrganizer.class))).thenAnswer(i -> i.getArgument(0));

            SubscriptionResponseDto result = subscriptionService.confirmPayOSPaymentForUser(sampleUserId, orderCode);

            assertThat(result).isNotNull();
            assertThat(result.getPlanType()).isEqualTo(PlanType.MATCHING_PLUS);
            assertThat(result.getStatus()).isEqualTo(SubscriptionStatus.ACTIVE);
            verify(subscriptionRepository, times(1)).save(any(Subscription.class));
            verify(eventOrganizerRepository, times(1)).save(any(EventOrganizer.class));
            verify(notificationService, times(1)).createAndSend(eq(sampleUserId), anyString(), anyString(), any(), anyString(), any(), anyMap());
        }

        @Test
        @DisplayName("UTC008: Bảng plans có nhiều hơn 1 gói cùng PlanType do Admin tạo -> Vẫn kích hoạt thành công, không bị NonUniqueResultException")
        void confirmPayOSPaymentForUser_MultiplePlansSamePlanType_ActivatesSafely() {
            long orderCode = 445566L;
            seedPendingOrder(orderCode, sampleEoId, PlanType.MATCHING_PLUS);

            Plan plan1 = Plan.builder()
                    .planId(UUID.randomUUID())
                    .planName("Gói Tiêu Chuẩn 1 Tháng")
                    .planType(PlanType.MATCHING_PLUS)
                    .price(BigDecimal.valueOf(99000))
                    .durationDays(30)
                    .maxEvents(5)
                    .maxShifts(25)
                    .maxWorkers(80)
                    .build();

            Plan plan2 = Plan.builder()
                    .planId(UUID.randomUUID())
                    .planName("Gói Tiêu Chuẩn Khuyến Mãi")
                    .planType(PlanType.MATCHING_PLUS)
                    .price(BigDecimal.valueOf(79000))
                    .durationDays(30)
                    .maxEvents(5)
                    .maxShifts(25)
                    .maxWorkers(80)
                    .build();

            when(planRepository.findAllByPlanType(PlanType.MATCHING_PLUS)).thenReturn(List.of(plan1, plan2));
            when(eventOrganizerRepository.findByUser_UserId(sampleUserId)).thenReturn(Optional.of(sampleEo));
            when(subscriptionRepository.save(any(Subscription.class))).thenAnswer(i -> {
                Subscription s = i.getArgument(0);
                s.setSubscriptionId(UUID.randomUUID());
                return s;
            });
            when(eventOrganizerRepository.save(any(EventOrganizer.class))).thenAnswer(i -> i.getArgument(0));

            SubscriptionResponseDto result = subscriptionService.confirmPayOSPaymentForUser(sampleUserId, orderCode);

            assertThat(result).isNotNull();
            assertThat(result.getPlanName()).isEqualTo("Gói Tiêu Chuẩn 1 Tháng");
            assertThat(result.getPrice()).isEqualByComparingTo(BigDecimal.valueOf(99000));
        }

        @Test
        @DisplayName("UTC008b: Confirm PayOSOrder có planId -> kích hoạt đúng Plan theo planId ngay cả khi có nhiều gói cùng PlanType")
        void confirmPayOSPaymentForUser_DbOrderWithPlanId_ActivatesExactPlanById() {
            long orderCode = 667788L;
            UUID selectedPlanId = UUID.randomUUID();
            Plan selectedPlan = Plan.builder()
                    .planId(selectedPlanId)
                    .planName("Gói Tiêu Chuẩn Cao Cấp")
                    .planType(PlanType.MATCHING_PLUS)
                    .price(BigDecimal.valueOf(99000))
                    .durationDays(30)
                    .maxEvents(8)
                    .maxShifts(40)
                    .maxWorkers(120)
                    .build();
            PayOSOrder dbOrder = PayOSOrder.builder()
                    .orderId(UUID.randomUUID())
                    .orderCode(orderCode)
                    .eoId(sampleEoId)
                    .planId(selectedPlanId)
                    .planType(PlanType.MATCHING_PLUS)
                    .amount(BigDecimal.valueOf(99000))
                    .status(PayosOrderStatus.PENDING)
                    .build();

            when(eventOrganizerRepository.findByUser_UserId(sampleUserId)).thenReturn(Optional.of(sampleEo));
            when(payOSOrderRepository.findByOrderCodeForUpdate(orderCode)).thenReturn(Optional.of(dbOrder));
            when(planRepository.findById(selectedPlanId)).thenReturn(Optional.of(selectedPlan));
            when(payOSService.getPaymentOrderDetails(orderCode)).thenReturn(Map.of("status", "PAID", "amount", 99000));
            when(subscriptionRepository.save(any(Subscription.class))).thenAnswer(i -> {
                Subscription s = i.getArgument(0);
                s.setSubscriptionId(UUID.randomUUID());
                return s;
            });
            when(eventOrganizerRepository.save(any(EventOrganizer.class))).thenAnswer(i -> i.getArgument(0));

            SubscriptionResponseDto result = subscriptionService.confirmPayOSPaymentForUser(sampleUserId, orderCode);

            assertThat(result.getPlanId()).isEqualTo(selectedPlanId);
            assertThat(result.getPlanName()).isEqualTo("Gói Tiêu Chuẩn Cao Cấp");
            assertThat(result.getMaxEvents()).isEqualTo(8);
            verify(planRepository, atLeastOnce()).findById(selectedPlanId);
        }

        @Test
        @DisplayName("UTC006: Xác nhận thanh toán PayOS ngăn chặn IDOR khi đơn hàng thuộc EO khác")
        void confirmPayOSPaymentForUser_DifferentEO_ThrowsBadRequestExceptionIdorProtection() {
            long orderCode = 887766L;
            UUID anotherEoId = UUID.fromString("99999999-9999-9999-9999-999999999999");
            seedPendingOrder(orderCode, anotherEoId, PlanType.MATCHING_PLUS);

            when(eventOrganizerRepository.findByUser_UserId(sampleUserId)).thenReturn(Optional.of(sampleEo));

            BadRequestException ex = assertThrows(BadRequestException.class, () ->
                    subscriptionService.confirmPayOSPaymentForUser(sampleUserId, orderCode));
            assertThat(ex.getMessage()).contains("Giao dịch không thuộc về tài khoản Ban tổ chức hiện tại");
            verify(subscriptionRepository, never()).save(any());
        }

        @Test
        @DisplayName("UTC007: Đơn hàng PayOS không tồn tại trong hàng đợi và không có gói active ném BadRequestException")
        void confirmPayOSPaymentForUser_OrderNotFound_ThrowsBadRequestException() {
            long nonExistentOrder = 112233L;
            when(eventOrganizerRepository.findByUser_UserId(sampleUserId)).thenReturn(Optional.of(sampleEo));
            when(subscriptionRepository.findActiveSubscriptions(eq(sampleEoId), eq(SubscriptionStatus.ACTIVE), any(Instant.class)))
                    .thenReturn(Collections.emptyList());

            BadRequestException ex = assertThrows(BadRequestException.class, () ->
                    subscriptionService.confirmPayOSPaymentForUser(sampleUserId, nonExistentOrder));
            assertThat(ex.getMessage()).contains("Giao dịch không tồn tại hoặc đã được xử lý trước đó");
        }
    }

    // =========================================================================
    // 4. processPayOSWebhook() - FC-SUB-02
    // =========================================================================
    @Nested
    @DisplayName("4. processPayOSWebhook() Tests")
    class PayOSWebhookTests {

        @Test
        @DisplayName("UTC008: Webhook PayOS có chữ ký số hợp lệ kích hoạt gói cước thành công")
        void processPayOSWebhook_SuccessCode00_ActivatesSubscription() {
            long orderCode = 556677L;
            seedPendingOrder(orderCode, sampleEoId, PlanType.MATCHING_PLUS);

            Map<String, Object> data = new HashMap<>();
            data.put("orderCode", orderCode);
            data.put("code", "00");
            data.put("amount", 199000);

            Map<String, Object> payload = new HashMap<>();
            payload.put("data", data);
            payload.put("signature", "valid_payos_hmac_sha256");

            when(payOSConfig.verifyWebhookSignature(eq(data), eq("valid_payos_hmac_sha256"))).thenReturn(true);
            when(eventOrganizerRepository.findById(sampleEoId)).thenReturn(Optional.of(sampleEo));
            when(subscriptionRepository.save(any(Subscription.class))).thenAnswer(i -> {
                Subscription s = i.getArgument(0);
                s.setSubscriptionId(UUID.randomUUID());
                return s;
            });
            when(eventOrganizerRepository.save(any(EventOrganizer.class))).thenAnswer(i -> i.getArgument(0));

            SubscriptionResponseDto result = subscriptionService.processPayOSWebhook(payload);

            assertThat(result).isNotNull();
            assertThat(result.getStatus()).isEqualTo(SubscriptionStatus.ACTIVE);
            verify(subscriptionRepository, times(1)).save(any(Subscription.class));
        }

        @Test
        @DisplayName("UTC009: Webhook PayOS có chữ ký không hợp lệ bị từ chối với BadRequestException")
        void processPayOSWebhook_InvalidSignature_ThrowsBadRequestException() {
            Map<String, Object> data = Map.of("orderCode", 99999L);
            Map<String, Object> payload = Map.of("data", data, "signature", "forged_signature");

            when(payOSConfig.verifyWebhookSignature(eq(data), eq("forged_signature"))).thenReturn(false);

            BadRequestException ex = assertThrows(BadRequestException.class, () ->
                    subscriptionService.processPayOSWebhook(payload));
            assertThat(ex.getMessage()).contains("Chữ ký bảo mật PayOS không hợp lệ");
            verify(subscriptionRepository, never()).save(any());
        }

        @Test
        @DisplayName("UTC010: Webhook PayOS rỗng hoặc thiếu signature ném BadRequestException")
        void processPayOSWebhook_MissingSignatureOrData_ThrowsBadRequestException() {
            Map<String, Object> payload = new HashMap<>();
            payload.put("data", null);
            payload.put("signature", null);

            BadRequestException ex = assertThrows(BadRequestException.class, () ->
                    subscriptionService.processPayOSWebhook(payload));
            assertThat(ex.getMessage()).contains("Dữ liệu webhook PayOS không hợp lệ");
        }

        @Test
        @DisplayName("UTC011: Webhook PayOS trùng lặp (đơn hàng đã xử lý xong) trả về DTO chấp nhận mà không cộng đúp")
        void processPayOSWebhook_OrderAlreadyProcessed_ReturnsAcceptedDtoWithoutDoubleCredit() {
            long orderCode = 778899L; // not in pendingOrders

            Map<String, Object> data = Map.of("orderCode", orderCode);
            Map<String, Object> payload = Map.of("data", data, "signature", "valid_signature");

            when(payOSConfig.verifyWebhookSignature(eq(data), eq("valid_signature"))).thenReturn(true);

            SubscriptionResponseDto result = subscriptionService.processPayOSWebhook(payload);

            assertThat(result).isNotNull();
            assertThat(result.getPlanName()).isEqualTo("PayOS Webhook Accepted");
            verify(subscriptionRepository, never()).save(any());
        }
    }

    // =========================================================================
    // 5. simulatePurchaseDemo() - FC-SUB-01
    // =========================================================================
    @Nested
    @DisplayName("5. simulatePurchaseDemo() Tests")
    class DemoSimulationTests {

        @Test
        @DisplayName("UTC012: Giả lập Sandbox Demo kích hoạt gói MATCHING_PLUS thành công cho hội đồng")
        void simulatePurchaseDemo_Success_ActivatesDemoSandboxSubscription() {
            when(eventOrganizerRepository.findByUser_UserId(sampleUserId)).thenReturn(Optional.of(sampleEo));
            when(subscriptionRepository.save(any(Subscription.class))).thenAnswer(i -> {
                Subscription s = i.getArgument(0);
                s.setSubscriptionId(UUID.randomUUID());
                return s;
            });
            when(eventOrganizerRepository.save(any(EventOrganizer.class))).thenAnswer(i -> i.getArgument(0));

            SubscriptionResponseDto result = subscriptionService.simulatePurchaseDemo(sampleUserId, PlanType.MATCHING_PLUS);

            assertThat(result).isNotNull();
            assertThat(result.getPlanType()).isEqualTo(PlanType.MATCHING_PLUS);
            assertThat(result.getStatus()).isEqualTo(SubscriptionStatus.ACTIVE);
            assertThat(result.getFeatures()).contains("DEMO_SANDBOX");
            verify(subscriptionRepository, times(1)).save(any(Subscription.class));
        }
    }

    // =========================================================================
    // 6. getCurrentSubscription() - FC-SUB-01
    // =========================================================================
    @Nested
    @DisplayName("6. getCurrentSubscription() Tests")
    class CurrentSubscriptionTests {

        @Test
        @DisplayName("UTC013: Lấy gói hiện tại thành công khi EO đang có gói ACTIVE")
        void getCurrentSubscription_ActivePlan_ReturnsMappedDto() {
            when(eventOrganizerRepository.findByUser_UserId(sampleUserId)).thenReturn(Optional.of(sampleEo));

            Subscription activeSub = Subscription.builder()
                    .subscriptionId(UUID.randomUUID())
                    .eventOrganizer(sampleEo)
                    .planName("Gói Matching Chuyên Nghiệp")
                    .planType(PlanType.MATCHING_PLUS)
                    .price(BigDecimal.valueOf(199000))
                    .durationDays(30)
                    .maxEvents(15)
                    .eventsUsed(3)
                    .status(SubscriptionStatus.ACTIVE)
                    .startsAt(Instant.now().minus(Duration.ofDays(5)))
                    .expiresAt(Instant.now().plus(Duration.ofDays(25)))
                    .build();

            when(subscriptionRepository.findActiveSubscriptions(eq(sampleEoId), eq(SubscriptionStatus.ACTIVE), any(Instant.class)))
                    .thenReturn(List.of(activeSub));

            SubscriptionResponseDto response = subscriptionService.getCurrentSubscription(sampleUserId);

            assertThat(response).isNotNull();
            assertThat(response.getPlanType()).isEqualTo(PlanType.MATCHING_PLUS);
            assertThat(response.getRemainingEvents()).isEqualTo(12);
            assertThat(response.isExpired()).isFalse();
        }

        @Test
        @DisplayName("UTC013b: EO sở hữu 2 gói ACTIVE cùng lúc -> Tự động cộng dồn hạn mức (8 Event) và lấy hạn sử dụng xa nhất")
        void getCurrentSubscription_MultipleActivePlans_AccumulatesQuotaAndChainsExpiry() {
            when(eventOrganizerRepository.findByUser_UserId(sampleUserId)).thenReturn(Optional.of(sampleEo));

            Instant now = Instant.now();
            Instant exp1 = now.plus(Duration.ofDays(30));
            Instant exp2 = now.plus(Duration.ofDays(60));

            Subscription sub1 = Subscription.builder()
                    .subscriptionId(UUID.randomUUID())
                    .eventOrganizer(sampleEo)
                    .planName("Mid size")
                    .planType(PlanType.MATCHING_PLUS)
                    .maxEvents(4)
                    .eventsUsed(0)
                    .status(SubscriptionStatus.ACTIVE)
                    .startsAt(now)
                    .expiresAt(exp1)
                    .build();

            Subscription sub2 = Subscription.builder()
                    .subscriptionId(UUID.randomUUID())
                    .eventOrganizer(sampleEo)
                    .planName("Mid size")
                    .planType(PlanType.MATCHING_PLUS)
                    .maxEvents(4)
                    .eventsUsed(0)
                    .status(SubscriptionStatus.ACTIVE)
                    .startsAt(now)
                    .expiresAt(exp2)
                    .build();

            when(subscriptionRepository.findActiveSubscriptions(eq(sampleEoId), eq(SubscriptionStatus.ACTIVE), any(Instant.class)))
                    .thenReturn(List.of(sub1, sub2));

            SubscriptionResponseDto response = subscriptionService.getCurrentSubscription(sampleUserId);

            assertThat(response).isNotNull();
            assertThat(response.getPlanType()).isEqualTo(PlanType.MATCHING_PLUS);
            assertThat(response.getMaxEvents()).isEqualTo(8);
            assertThat(response.getRemainingEvents()).isEqualTo(8);
            assertThat(response.getPlanName()).contains("2 gói cộng dồn");
            assertThat(response.getExpiresAt()).isEqualTo(exp2);
        }

        @Test
        @DisplayName("UTC014: EO chưa mua gói trả về DTO mặc định trạng thái EXPIRED với 0 quota")
        void getCurrentSubscription_NoActivePlan_ReturnsExpiredDefaultDto() {
            when(eventOrganizerRepository.findByUser_UserId(sampleUserId)).thenReturn(Optional.of(sampleEo));
            when(subscriptionRepository.findActiveSubscriptions(eq(sampleEoId), eq(SubscriptionStatus.ACTIVE), any(Instant.class)))
                    .thenReturn(Collections.emptyList());

            SubscriptionResponseDto response = subscriptionService.getCurrentSubscription(sampleUserId);

            assertThat(response).isNotNull();
            assertThat(response.getPlanType()).isEqualTo(PlanType.INVITE_ONLY);
            assertThat(response.getStatus()).isEqualTo(SubscriptionStatus.EXPIRED);
            assertThat(response.getRemainingEvents()).isEqualTo(0);
            assertThat(response.isExpired()).isTrue();
        }
    }

    // =========================================================================
    // 7. getSubscriptionHistory() - FC-SUB-01
    // =========================================================================
    @Nested
    @DisplayName("7. getSubscriptionHistory() Tests")
    class SubscriptionHistoryTests {

        @Test
        @DisplayName("UTC015: Lấy lịch sử mua gói của EO trả về danh sách sắp xếp theo thời gian mới nhất")
        void getSubscriptionHistory_ReturnsListOrderedByCreatedAt() {
            when(eventOrganizerRepository.findByUser_UserId(sampleUserId)).thenReturn(Optional.of(sampleEo));

            Subscription sub1 = Subscription.builder()
                    .subscriptionId(UUID.randomUUID())
                    .eventOrganizer(sampleEo)
                    .planType(PlanType.FREE_TRIAL)
                    .status(SubscriptionStatus.EXPIRED)
                    .build();

            Subscription sub2 = Subscription.builder()
                    .subscriptionId(UUID.randomUUID())
                    .eventOrganizer(sampleEo)
                    .planType(PlanType.MATCHING_PLUS)
                    .status(SubscriptionStatus.ACTIVE)
                    .build();

            when(subscriptionRepository.findByEventOrganizer_EoIdOrderByCreatedAtDesc(sampleEoId))
                    .thenReturn(List.of(sub2, sub1));

            List<SubscriptionResponseDto> history = subscriptionService.getSubscriptionHistory(sampleUserId);

            assertThat(history).hasSize(2);
            assertThat(history.get(0).getPlanType()).isEqualTo(PlanType.MATCHING_PLUS);
            assertThat(history.get(1).getPlanType()).isEqualTo(PlanType.FREE_TRIAL);
        }
    }

    // =========================================================================
    // 8. validateAndDeductEventQuota() - FC-SUB-03 (BR-08)
    // =========================================================================
    @Nested
    @DisplayName("8. validateAndDeductEventQuota() Tests (BR-08)")
    class QuotaValidationAndDeductionTests {

        @Test
        @DisplayName("UTC016: EO có hạn mức hợp lệ -> khấu trừ thành công 1 credit sự kiện")
        void validateAndDeductEventQuota_HasQuota_DeductsEventCredit() {
            Subscription activeSub = Subscription.builder()
                    .subscriptionId(UUID.randomUUID())
                    .eventOrganizer(sampleEo)
                    .planType(PlanType.MATCHING_PLUS)
                    .maxEvents(15)
                    .eventsUsed(5)
                    .status(SubscriptionStatus.ACTIVE)
                    .expiresAt(Instant.now().plus(Duration.ofDays(10)))
                    .build();

            when(subscriptionRepository.findActiveSubscriptions(eq(sampleEoId), eq(SubscriptionStatus.ACTIVE), any(Instant.class)))
                    .thenReturn(List.of(activeSub));
            when(subscriptionRepository.save(any(Subscription.class))).thenAnswer(i -> i.getArgument(0));

            subscriptionService.validateAndDeductEventQuota(sampleEo);

            assertThat(activeSub.getEventsUsed()).isEqualTo(6);
            verify(subscriptionRepository, times(1)).save(activeSub);
        }

        @Test
        @DisplayName("UTC017: EO chưa kích hoạt gói cố gắng xuất bản Matching -> ném BadRequestException")
        void validateAndDeductEventQuota_NoSubscription_ThrowsBadRequestException() {
            when(subscriptionRepository.findActiveSubscriptions(eq(sampleEoId), eq(SubscriptionStatus.ACTIVE), any(Instant.class)))
                    .thenReturn(Collections.emptyList());

            BadRequestException ex = assertThrows(BadRequestException.class, () ->
                    subscriptionService.validateAndDeductEventQuota(sampleEo));

            assertThat(ex.getMessage()).contains("Bạn chưa kích hoạt Gói dịch vụ Hệ thống ghép ca tự động");
            verify(subscriptionRepository, never()).save(any(Subscription.class));
        }

        @Test
        @DisplayName("UTC018: Hết hạn mức sự kiện ở chế độ Strict -> ném BadRequestException")
        void validateAndDeductEventQuota_QuotaExhausted_StrictEnforcement_ThrowsBadRequestException() {
            ReflectionTestUtils.setField(subscriptionService, "strictQuotaEnforcement", true);

            Subscription exhaustedSub = Subscription.builder()
                    .subscriptionId(UUID.randomUUID())
                    .eventOrganizer(sampleEo)
                    .planType(PlanType.MATCHING_PLUS)
                    .maxEvents(10)
                    .eventsUsed(10) // 10/10 used
                    .status(SubscriptionStatus.ACTIVE)
                    .expiresAt(Instant.now().plus(Duration.ofDays(10)))
                    .build();

            when(subscriptionRepository.findActiveSubscriptions(eq(sampleEoId), eq(SubscriptionStatus.ACTIVE), any(Instant.class)))
                    .thenReturn(List.of(exhaustedSub));

            BadRequestException ex = assertThrows(BadRequestException.class, () ->
                    subscriptionService.validateAndDeductEventQuota(sampleEo));
            assertThat(ex.getMessage()).contains("Bạn đã sử dụng hết hạn mức tạo sự kiện của gói");
        }

        @Test
        @DisplayName("UTC019: Hết hạn mức sự kiện ở chế độ Non-Strict (Dev/Demo) -> cho phép qua với cảnh báo")
        void validateAndDeductEventQuota_QuotaExhausted_NonStrict_AllowsThrough() {
            ReflectionTestUtils.setField(subscriptionService, "strictQuotaEnforcement", false);

            Subscription exhaustedSub = Subscription.builder()
                    .subscriptionId(UUID.randomUUID())
                    .eventOrganizer(sampleEo)
                    .planType(PlanType.MATCHING_PLUS)
                    .maxEvents(10)
                    .eventsUsed(10)
                    .status(SubscriptionStatus.ACTIVE)
                    .expiresAt(Instant.now().plus(Duration.ofDays(10)))
                    .build();

            when(subscriptionRepository.findActiveSubscriptions(eq(sampleEoId), eq(SubscriptionStatus.ACTIVE), any(Instant.class)))
                    .thenReturn(List.of(exhaustedSub));
            when(subscriptionRepository.save(any(Subscription.class))).thenAnswer(i -> i.getArgument(0));

            assertDoesNotThrow(() ->
                    subscriptionService.validateAndDeductEventQuota(sampleEo));

            assertThat(exhaustedSub.getEventsUsed()).isEqualTo(11);
            verify(subscriptionRepository, times(1)).save(exhaustedSub);
        }

        @Test
        @DisplayName("UTC020: Khấu trừ hạn mức theo FIFO qua nhiều gói cước (khi gói 1 đã hết, khấu trừ sang gói 2)")
        void validateAndDeductEventQuota_MultipleActivePlans_DeductsViaFIFO() {
            Instant now = Instant.now();
            Instant exp1 = now.plus(Duration.ofDays(10));
            Instant exp2 = now.plus(Duration.ofDays(40));

            Subscription sub1Exhausted = Subscription.builder()
                    .subscriptionId(UUID.randomUUID())
                    .eventOrganizer(sampleEo)
                    .planType(PlanType.MATCHING_PLUS)
                    .maxEvents(4)
                    .eventsUsed(4) // Gói 1 đã dùng 4/4
                    .status(SubscriptionStatus.ACTIVE)
                    .expiresAt(exp1)
                    .build();

            Subscription sub2Available = Subscription.builder()
                    .subscriptionId(UUID.randomUUID())
                    .eventOrganizer(sampleEo)
                    .planType(PlanType.MATCHING_PLUS)
                    .maxEvents(4)
                    .eventsUsed(1) // Gói 2 đã dùng 1/4 (còn 3)
                    .status(SubscriptionStatus.ACTIVE)
                    .expiresAt(exp2)
                    .build();

            when(subscriptionRepository.findActiveSubscriptions(eq(sampleEoId), eq(SubscriptionStatus.ACTIVE), any(Instant.class)))
                    .thenReturn(List.of(sub1Exhausted, sub2Available));
            when(subscriptionRepository.save(any(Subscription.class))).thenAnswer(i -> i.getArgument(0));

            subscriptionService.validateAndDeductEventQuota(sampleEo);

            // Gói 1 giữ nguyên (vẫn 4/4), gói 2 được khấu trừ tăng từ 1 lên 2
            assertThat(sub1Exhausted.getEventsUsed()).isEqualTo(4);
            assertThat(sub2Available.getEventsUsed()).isEqualTo(2);
            verify(subscriptionRepository, times(1)).save(sub2Available);
        }
    }
}
