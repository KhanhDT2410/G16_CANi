package com.cani.service;

import com.cani.dto.wage.WageRecommendationResponseDto;
import com.cani.dto.wagereview.WageReviewResponseDto;
import com.cani.entity.Event;
import com.cani.entity.EventOrganizer;
import com.cani.entity.Shift;
import com.cani.entity.SystemConfig;
import com.cani.entity.User;
import com.cani.entity.enums.EventMode;
import com.cani.entity.enums.EventStatus;
import com.cani.entity.enums.JobTier;
import com.cani.entity.enums.NotificationType;
import com.cani.entity.enums.ShiftStatus;
import com.cani.entity.enums.UserRole;
import com.cani.entity.enums.WageRegionCode;
import com.cani.entity.enums.WageReviewStatus;
import com.cani.entity.json.WageReviewData;
import com.cani.entity.json.WageReviewSnapshot;
import com.cani.exception.AbnormalWageConfirmationException;
import com.cani.exception.AppException;
import com.cani.exception.BadRequestException;
import com.cani.repository.EventRepository;
import com.cani.repository.ShiftRepository;
import com.cani.repository.SystemConfigRepository;
import com.cani.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WageReviewServiceTest {

    @Mock
    private WageRecommendationService wageRecommendationService;
    @Mock
    private SystemConfigRepository systemConfigRepository;
    @Mock
    private ShiftRepository shiftRepository;
    @Mock
    private EventRepository eventRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private AuditLogService auditLogService;
    @Mock
    private NotificationService notificationService;

    @InjectMocks
    private WageReviewService wageReviewService;

    private UUID eoUserId;
    private UUID adminUserId;
    private Event event;
    private Instant startTime;
    private Instant endTime;

    @BeforeEach
    void setUp() {
        eoUserId = UUID.randomUUID();
        adminUserId = UUID.randomUUID();
        User eoUser = User.builder().userId(eoUserId).fullName("EO Test").email("eo@test.vn").build();
        EventOrganizer eo = EventOrganizer.builder().eoId(UUID.randomUUID()).user(eoUser).companyName("Test Org").build();
        startTime = Instant.now().plus(2, ChronoUnit.DAYS);
        endTime = startTime.plus(4, ChronoUnit.HOURS);
        event = Event.builder()
                .eventId(UUID.randomUUID())
                .eventOrganizer(eo)
                .name("Tech Expo")
                .venueAddress("Quận 1, TP.HCM")
                .status(EventStatus.DRAFT)
                .mode(EventMode.MATCHING)
                .totalEstimatedCost(BigDecimal.ZERO)
                .build();
    }

    private void stubRecommendation(BigDecimal minWage, BigDecimal suggestedWage, BigDecimal maxWage) {
        when(wageRecommendationService.recommendWage(any())).thenReturn(
                WageRecommendationResponseDto.builder()
                        .minWage(minWage)
                        .suggestedWage(suggestedWage)
                        .maxWage(maxWage)
                        .regionCode(WageRegionCode.REGION_1)
                        .jobTier(JobTier.TIER_1_GENERAL)
                        .build()
        );
    }

    @Test
    @DisplayName("TC01/TC02: Lương bình thường và bằng đúng 3x maxWage không bị đánh dấu bất thường")
    void evaluateWage_normalAndExactBoundary() {
        stubRecommendation(new BigDecimal("30000"), new BigDecimal("50000"), new BigDecimal("80000"));
        when(systemConfigRepository.findByKey(WageReviewService.CONFIG_KEY_HIGH_MULTIPLIER))
                .thenReturn(Optional.empty());

        var normal = wageReviewService.evaluateWage(
                event, "Event Staff", startTime, endTime, null, null, null, new BigDecimal("100000"));
        assertFalse(normal.abnormal());

        var exact3x = wageReviewService.evaluateWage(
                event, "Event Staff", startTime, endTime, null, null, null, new BigDecimal("240000"));
        assertFalse(exact3x.abnormal());
        assertEquals(0, new BigDecimal("240000.0").compareTo(exact3x.snapshot().getWarningThreshold()));
    }

    @Test
    @DisplayName("TC03/TC04: Lương vượt quá 3x maxWage (240.001 và rất lớn) bị phát hiện bất thường")
    void evaluateWage_aboveThresholdIsAbnormal() {
        stubRecommendation(new BigDecimal("30000"), new BigDecimal("50000"), new BigDecimal("80000"));
        when(systemConfigRepository.findByKey(WageReviewService.CONFIG_KEY_HIGH_MULTIPLIER))
                .thenReturn(Optional.empty());

        var justAbove = wageReviewService.evaluateWage(
                event, "Event Staff", startTime, endTime, null, null, null, new BigDecimal("240001"));
        assertTrue(justAbove.abnormal());

        var huge = wageReviewService.evaluateWage(
                event, "Event Staff", startTime, endTime, null, null, null, new BigDecimal("50000000"));
        assertTrue(huge.abnormal());
    }

    @Test
    @DisplayName("TC07/TC09: WageRecommendation lỗi hoặc config không hợp lệ")
    void evaluateWage_unavailableAndInvalidConfig() {
        when(wageRecommendationService.recommendWage(any())).thenThrow(new RuntimeException("DB down"));
        assertThrows(AppException.class, () ->
                wageReviewService.evaluateWage(event, "Event Staff", startTime, endTime, null, null, null, new BigDecimal("50000")));

        reset(wageRecommendationService);
        stubRecommendation(new BigDecimal("30000"), new BigDecimal("50000"), new BigDecimal("80000"));
        when(systemConfigRepository.findByKey(WageReviewService.CONFIG_KEY_HIGH_MULTIPLIER))
                .thenReturn(Optional.of(SystemConfig.builder().key(WageReviewService.CONFIG_KEY_HIGH_MULTIPLIER).value("-2").build()));

        var fallbackEval = wageReviewService.evaluateWage(
                event, "Event Staff", startTime, endTime, null, null, null, new BigDecimal("240001"));
        assertTrue(fallbackEval.abnormal());
        assertEquals(new BigDecimal("3.0"), fallbackEval.snapshot().getThresholdMultiplier());
    }

    @Test
    @DisplayName("TC11/TC12: Tạo ca bất thường chưa confirm ném AbnormalWageConfirmationException; confirm tạo PENDING")
    void prepareNewShiftWageReview_requiresConfirmation() {
        stubRecommendation(new BigDecimal("30000"), new BigDecimal("50000"), new BigDecimal("80000"));
        when(systemConfigRepository.findByKey(WageReviewService.CONFIG_KEY_HIGH_MULTIPLIER))
                .thenReturn(Optional.empty());

        Shift shift = Shift.builder()
                .shiftId(UUID.randomUUID())
                .event(event)
                .jobType("Event Staff")
                .startTime(startTime)
                .endTime(endTime)
                .hourlyWage(new BigDecimal("500000"))
                .status(ShiftStatus.DRAFT)
                .build();

        assertThrows(AbnormalWageConfirmationException.class, () ->
                wageReviewService.prepareNewShiftWageReview(eoUserId, event, shift, false, "Test"));
        assertNull(shift.getWageReview());

        boolean created = wageReviewService.prepareNewShiftWageReview(
                eoUserId, event, shift, true, "Cần chuyên môn đặc biệt");
        assertTrue(created);
        assertNotNull(shift.getWageReview());
        assertEquals(WageReviewStatus.PENDING, shift.getWageReview().getStatus());
        assertNotNull(shift.getWageReview().getRequestId());
        assertEquals("Cần chuyên môn đặc biệt", shift.getWageReview().getExplanation());
    }

    @Test
    @DisplayName("TC26/TC27/TC28/TC30: Admin Approve, Reject (bắt buộc lý do) và chặn requestId cũ")
    void adminApproveRejectAndStaleCheck() {
        UUID reqId = UUID.randomUUID();
        UUID shiftId = UUID.randomUUID();
        Shift shift = Shift.builder()
                .shiftId(shiftId)
                .event(event)
                .jobType("MC")
                .startTime(startTime)
                .endTime(endTime)
                .requiredWorkers(2)
                .hourlyWage(new BigDecimal("500000"))
                .allowance(BigDecimal.ZERO)
                .totalCost(new BigDecimal("4000000"))
                .status(ShiftStatus.DRAFT)
                .wageReview(WageReviewData.builder()
                        .requestId(reqId)
                        .status(WageReviewStatus.PENDING)
                        .requestedBy(eoUserId)
                        .requestedAt(Instant.now())
                        .snapshot(WageReviewSnapshot.builder()
                                .offeredHourlyWage(new BigDecimal("500000"))
                                .maximumRecommendedWage(new BigDecimal("80000"))
                                .build())
                        .build())
                .build();

        when(shiftRepository.findByIdForUpdate(shiftId)).thenReturn(Optional.of(shift));
        when(shiftRepository.save(any(Shift.class))).thenAnswer(inv -> inv.getArgument(0));

        // Reject without reason -> BadRequestException
        assertThrows(BadRequestException.class, () ->
                wageReviewService.rejectReview(adminUserId, shiftId, reqId, "   "));

        // Stale requestId -> AppException (409)
        assertThrows(AppException.class, () ->
                wageReviewService.approveReview(adminUserId, shiftId, UUID.randomUUID(), "OK"));

        // Valid approve
        WageReviewResponseDto approved = wageReviewService.approveReview(adminUserId, shiftId, reqId, "Hợp lý");
        assertEquals(WageReviewStatus.APPROVED, approved.getStatus());
        assertEquals(adminUserId, approved.getReviewedBy());
        verify(auditLogService).logMandatory(eq(adminUserId), eq("WAGE_REVIEW_APPROVED"), eq("SHIFT_WAGE_REVIEW"), eq(shiftId), any(), any());
        verify(notificationService).createAndSend(eq(eoUserId), anyString(), anyString(), eq(NotificationType.SYSTEM), eq("SHIFT_WAGE_REVIEW"), eq(shiftId), anyMap());

        // Already processed -> AppException (409)
        assertThrows(AppException.class, () ->
                wageReviewService.approveReview(adminUserId, shiftId, reqId, "Again"));
    }

    @Test
    @DisplayName("TC19/TC22: Sửa field không liên quan lương giữ nguyên APPROVED; sửa lương về bình thường xóa SQL NULL")
    void updateShift_invalidationRules() {
        stubRecommendation(new BigDecimal("30000"), new BigDecimal("50000"), new BigDecimal("80000"));
        when(systemConfigRepository.findByKey(WageReviewService.CONFIG_KEY_HIGH_MULTIPLIER))
                .thenReturn(Optional.empty());

        UUID reqId = UUID.randomUUID();
        Shift shift = Shift.builder()
                .shiftId(UUID.randomUUID())
                .event(event)
                .jobType("Event Staff")
                .startTime(startTime)
                .endTime(endTime)
                .locationAddress("Quận 1, TP.HCM")
                .hourlyWage(new BigDecimal("500000"))
                .status(ShiftStatus.DRAFT)
                .wageReview(WageReviewData.builder()
                        .requestId(reqId)
                        .status(WageReviewStatus.APPROVED)
                        .snapshot(WageReviewSnapshot.builder()
                                .offeredHourlyWage(new BigDecimal("500000"))
                                .jobRole("Event Staff")
                                .startTime(startTime)
                                .endTime(endTime)
                                .location("Quận 1, TP.HCM")
                                .regionCode("REGION_1")
                                .build())
                        .build())
                .build();

        // Non-wage edit keeps APPROVED
        boolean apply1 = wageReviewService.handleShiftUpdateWageReview(
                eoUserId, event, shift, "Event Staff", startTime, endTime, "Quận 1, TP.HCM", null, null,
                new BigDecimal("500000"), false, null);
        assertTrue(apply1);
        assertEquals(WageReviewStatus.APPROVED, shift.getWageReview().getStatus());
        assertEquals(reqId, shift.getWageReview().getRequestId());

        // Change wage to normal (100,000) -> invalidates and clears to SQL NULL
        boolean apply2 = wageReviewService.handleShiftUpdateWageReview(
                eoUserId, event, shift, "Event Staff", startTime, endTime, "Quận 1, TP.HCM", null, null,
                new BigDecimal("100000"), false, null);
        assertTrue(apply2);
        assertNull(shift.getWageReview());
        verify(auditLogService).logMandatory(eq(eoUserId), eq("WAGE_REVIEW_INVALIDATED"), eq("SHIFT_WAGE_REVIEW"), eq(shift.getShiftId()), any(), isNull());
    }

    @Test
    @DisplayName("TC42/TC43: Sửa Active Shift sang lương bất thường giữ nguyên hourly_wage cũ cho đến khi Admin Approve")
    void activeShiftModification_preservesEffectiveWageUntilApproved() {
        stubRecommendation(new BigDecimal("30000"), new BigDecimal("50000"), new BigDecimal("80000"));
        when(systemConfigRepository.findByKey(WageReviewService.CONFIG_KEY_HIGH_MULTIPLIER))
                .thenReturn(Optional.empty());

        UUID shiftId = UUID.randomUUID();
        Shift activeShift = Shift.builder()
                .shiftId(shiftId)
                .event(event)
                .jobType("Event Staff")
                .startTime(startTime)
                .endTime(endTime)
                .requiredWorkers(2)
                .confirmedWorkers(1)
                .hourlyWage(new BigDecimal("100000"))
                .allowance(BigDecimal.ZERO)
                .totalCost(new BigDecimal("800000"))
                .status(ShiftStatus.ACTIVE)
                .build();

        boolean applyNow = wageReviewService.handleShiftUpdateWageReview(
                eoUserId, event, activeShift, "Event Staff", startTime, endTime, "Quận 1, TP.HCM", null, null,
                new BigDecimal("450000"), true, "Tăng lương khẩn");
        assertFalse(applyNow);
        assertEquals(new BigDecimal("100000"), activeShift.getHourlyWage());
        assertEquals(WageReviewStatus.PENDING, activeShift.getWageReview().getStatus());
        assertEquals(new BigDecimal("450000"), activeShift.getWageReview().getPendingHourlyWage());

        when(shiftRepository.findByIdForUpdate(shiftId)).thenReturn(Optional.of(activeShift));
        when(shiftRepository.save(any(Shift.class))).thenAnswer(inv -> inv.getArgument(0));

        wageReviewService.approveReview(adminUserId, shiftId, activeShift.getWageReview().getRequestId(), "OK");
        assertEquals(new BigDecimal("450000"), activeShift.getHourlyWage());
        assertNull(activeShift.getWageReview().getPendingHourlyWage());
    }

    @Test
    @DisplayName("TC35/TC36/TC60: Publish bị chặn nếu có ca PENDING, REJECTED hoặc JSONB lỗi; bỏ qua ca CANCELLED")
    void validateBeforePublish_blocksInvalidAndAllowsCancelled() {
        Shift pendingShift = Shift.builder()
                .shiftId(UUID.randomUUID())
                .jobType("MC")
                .status(ShiftStatus.DRAFT)
                .wageReview(WageReviewData.builder()
                        .requestId(UUID.randomUUID())
                        .status(WageReviewStatus.PENDING)
                        .snapshot(WageReviewSnapshot.builder().offeredHourlyWage(new BigDecimal("500000")).build())
                        .build())
                .build();
        assertThrows(BadRequestException.class, () ->
                wageReviewService.validateBeforePublish(event, List.of(pendingShift)));

        // Corrupted JSONB (missing snapshot) is NEVER treated as approved
        Shift corruptedShift = Shift.builder()
                .shiftId(UUID.randomUUID())
                .jobType("Staff")
                .status(ShiftStatus.DRAFT)
                .wageReview(WageReviewData.builder().status(WageReviewStatus.APPROVED).build())
                .build();
        assertThrows(BadRequestException.class, () ->
                wageReviewService.validateBeforePublish(event, List.of(corruptedShift)));

        // Cancelled shift with pending review does not block publish
        pendingShift.setStatus(ShiftStatus.CANCELLED);
        assertDoesNotThrow(() -> wageReviewService.validateBeforePublish(event, List.of(pendingShift)));
    }
}
