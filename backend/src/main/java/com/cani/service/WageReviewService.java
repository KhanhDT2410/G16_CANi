package com.cani.service;

import com.cani.dto.wage.WageRecommendationRequestDto;
import com.cani.dto.wage.WageRecommendationResponseDto;
import com.cani.dto.wagereview.AbnormalWageWarningDto;
import com.cani.dto.wagereview.ShiftWageReviewSummaryDto;
import com.cani.dto.wagereview.WageReviewResponseDto;
import com.cani.entity.Event;
import com.cani.entity.EventOrganizer;
import com.cani.entity.Shift;
import com.cani.entity.SystemConfig;
import com.cani.entity.User;
import com.cani.entity.enums.EventStatus;
import com.cani.entity.enums.NotificationType;
import com.cani.entity.enums.ShiftStatus;
import com.cani.entity.enums.UserRole;
import com.cani.entity.enums.WageReviewStatus;
import com.cani.entity.json.WageReviewData;
import com.cani.entity.json.WageReviewSnapshot;
import com.cani.exception.AbnormalWageConfirmationException;
import com.cani.exception.AppException;
import com.cani.exception.BadRequestException;
import com.cani.exception.ResourceNotFoundException;
import com.cani.repository.EventRepository;
import com.cani.repository.ShiftRepository;
import com.cani.repository.SystemConfigRepository;
import com.cani.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class WageReviewService {

    public static final String CONFIG_KEY_HIGH_MULTIPLIER = "wage_review_high_multiplier";
    public static final BigDecimal DEFAULT_HIGH_MULTIPLIER = new BigDecimal("3.0");
    public static final String AUDIT_ENTITY_TYPE = "SHIFT_WAGE_REVIEW";
    public static final String NOTIF_REF_TYPE = "SHIFT_WAGE_REVIEW";
    private static final double MIN_BILLABLE_HOURS = 0.5;

    private final WageRecommendationService wageRecommendationService;
    private final SystemConfigRepository systemConfigRepository;
    private final ShiftRepository shiftRepository;
    private final EventRepository eventRepository;
    private final UserRepository userRepository;
    private final AuditLogService auditLogService;
    private final NotificationService notificationService;

    public record WageEvaluationResult(
            boolean abnormal,
            WageReviewSnapshot snapshot,
            WageRecommendationResponseDto recommendation
    ) {
    }

    public record BulkSlotInput(
            int slotIndex,
            Instant startTime,
            Instant endTime
    ) {
    }

    /**
     * Evaluate offered hourly wage against WageRecommendationService + multiplier threshold.
     */
    public WageEvaluationResult evaluateWage(
            Event event,
            String jobType,
            Instant startTime,
            Instant endTime,
            String locationAddress,
            Double locationLat,
            Double locationLng,
            BigDecimal offeredHourlyWage
    ) {
        if (offeredHourlyWage == null || offeredHourlyWage.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BadRequestException("Mức thù lao theo giờ phải lớn hơn 0.");
        }
        String effectiveAddress = firstNonBlank(locationAddress, event != null ? event.getVenueAddress() : null);
        Double effectiveLat = locationLat != null ? locationLat : (event != null ? event.getVenueLat() : null);
        Double effectiveLng = locationLng != null ? locationLng : (event != null ? event.getVenueLng() : null);

        WageRecommendationResponseDto rec;
        try {
            rec = wageRecommendationService.recommendWage(WageRecommendationRequestDto.builder()
                    .venueAddress(effectiveAddress)
                    .venueLat(effectiveLat)
                    .venueLng(effectiveLng)
                    .jobType(jobType)
                    .startTime(startTime)
                    .endTime(endTime)
                    .build());
        } catch (Exception ex) {
            log.error("Không thể tính toán mức lương tham chiếu cho công việc '{}': {}", jobType, ex.getMessage(), ex);
            throw new AppException(
                    "Không thể tính toán mức lương tham chiếu để kiểm tra ca làm việc (WAGE_RECOMMENDATION_UNAVAILABLE).",
                    HttpStatus.SERVICE_UNAVAILABLE
            );
        }

        if (rec == null || rec.getMaxWage() == null || rec.getMaxWage().compareTo(BigDecimal.ZERO) <= 0) {
            throw new AppException(
                    "Hệ thống chưa có dữ liệu lương tối đa tham chiếu hợp lệ (WAGE_RECOMMENDATION_UNAVAILABLE).",
                    HttpStatus.SERVICE_UNAVAILABLE
            );
        }

        BigDecimal multiplier = resolveHighMultiplier();
        BigDecimal maxRecommendedWage = rec.getMaxWage();
        BigDecimal warningThreshold = maxRecommendedWage.multiply(multiplier);
        boolean isAbnormal = offeredHourlyWage.compareTo(warningThreshold) > 0;
        BigDecimal ratio = offeredHourlyWage.divide(maxRecommendedWage, 2, RoundingMode.HALF_UP);

        WageReviewSnapshot snapshot = WageReviewSnapshot.builder()
                .offeredHourlyWage(offeredHourlyWage)
                .minimumWage(rec.getMinWage())
                .suggestedWage(rec.getSuggestedWage())
                .maximumRecommendedWage(maxRecommendedWage)
                .thresholdMultiplier(multiplier)
                .warningThreshold(warningThreshold)
                .ratio(ratio)
                .regionCode(rec.getRegionCode() != null ? rec.getRegionCode().name() : null)
                .jobTier(rec.getJobTier() != null ? rec.getJobTier().name() : null)
                .jobRole(jobType != null ? jobType.trim() : null)
                .startTime(startTime)
                .endTime(endTime)
                .location(effectiveAddress)
                .calculatedAt(Instant.now())
                .build();

        return new WageEvaluationResult(isAbnormal, snapshot, rec);
    }

    /**
     * Validate and initialize wage_review when creating a single shift.
     * Throws AbnormalWageConfirmationException if abnormal and confirmAbnormalWage != true.
     */
    public boolean prepareNewShiftWageReview(
            UUID eoUserId,
            Event event,
            Shift shift,
            Boolean confirmAbnormalWage,
            String explanation
    ) {
        WageEvaluationResult eval = evaluateWage(
                event,
                shift.getJobType(),
                shift.getStartTime(),
                shift.getEndTime(),
                shift.getLocationAddress(),
                shift.getLocationLat(),
                shift.getLocationLng(),
                shift.getHourlyWage()
        );
        if (!eval.abnormal()) {
            shift.setWageReview(null);
            return false;
        }
        if (!Boolean.TRUE.equals(confirmAbnormalWage)) {
            throw buildAbnormalWarningException(eval.snapshot(), null);
        }

        WageReviewData reviewData = buildPendingReviewData(
                eoUserId,
                normalizeExplanation(explanation),
                null,
                eval.snapshot()
        );
        shift.setWageReview(reviewData);
        return true;
    }

    /**
     * After saving a new shift with PENDING wage review, record audit log and notify Admins.
     */
    public void finalizeSubmittedReviewAfterSave(UUID actorUserId, Shift shift, String action) {
        if (shift == null || shift.getWageReview() == null) {
            return;
        }
        WageReviewData wr = shift.getWageReview();
        recordAuditLog(actorUserId, action, shift, null, wr);
        notifyAdminsNewRequest(shift, wr);
    }

    /**
     * Evaluate all time slots in bulk shift creation before any DB write.
     * Returns map of slotIndex -> WageEvaluationResult for abnormal slots.
     */
    public Map<Integer, WageEvaluationResult> evaluateBulkShifts(
            Event event,
            String jobType,
            String locationAddress,
            Double locationLat,
            Double locationLng,
            BigDecimal hourlyWage,
            List<BulkSlotInput> slots,
            Boolean confirmAbnormalWage
    ) {
        Map<Integer, WageEvaluationResult> abnormalBySlot = new LinkedHashMap<>();
        List<AbnormalWageWarningDto.BulkShiftWarningItem> warnings = new java.util.ArrayList<>();

        for (BulkSlotInput slot : slots) {
            WageEvaluationResult eval = evaluateWage(
                    event,
                    jobType,
                    slot.startTime(),
                    slot.endTime(),
                    locationAddress,
                    locationLat,
                    locationLng,
                    hourlyWage
            );
            if (eval.abnormal()) {
                abnormalBySlot.put(slot.slotIndex(), eval);
                WageReviewSnapshot snap = eval.snapshot();
                warnings.add(AbnormalWageWarningDto.BulkShiftWarningItem.builder()
                        .slotIndex(slot.slotIndex())
                        .startTime(slot.startTime())
                        .endTime(slot.endTime())
                        .offeredWage(snap.getOfferedHourlyWage())
                        .minimumWage(snap.getMinimumWage())
                        .suggestedWage(snap.getSuggestedWage())
                        .maximumRecommendedWage(snap.getMaximumRecommendedWage())
                        .threshold(snap.getWarningThreshold())
                        .multiplier(snap.getThresholdMultiplier())
                        .ratio(snap.getRatio())
                        .build());
            }
        }

        if (!warnings.isEmpty() && !Boolean.TRUE.equals(confirmAbnormalWage)) {
            WageReviewSnapshot first = abnormalBySlot.values().iterator().next().snapshot();
            throw buildAbnormalWarningException(first, warnings);
        }
        return abnormalBySlot;
    }

    /**
     * Handle wage review evaluation, invalidation, resubmission, and Active Shift protection during updateShift.
     * Returns true if caller should apply incomingHourlyWage directly to shift.hourlyWage;
     * false if incomingHourlyWage is an unapproved abnormal proposal stored in pendingHourlyWage on an active shift.
     */
    public boolean handleShiftUpdateWageReview(
            UUID eoUserId,
            Event event,
            Shift shift,
            String incomingJobType,
            Instant incomingStartTime,
            Instant incomingEndTime,
            String incomingLocationAddress,
            Double incomingLat,
            Double incomingLng,
            BigDecimal incomingHourlyWage,
            Boolean confirmAbnormalWage,
            String explanation
    ) {
        WageReviewData existing = shift.getWageReview();
        boolean isDraftShift = shift.getStatus() == ShiftStatus.DRAFT;

        // If existing review exists and none of the wage-affecting inputs changed
        if (existing != null && !hasWageContextChanged(
                existing,
                event,
                incomingJobType,
                incomingStartTime,
                incomingEndTime,
                incomingLocationAddress,
                incomingLat,
                incomingLng,
                incomingHourlyWage
        )) {
            // Intentional resubmission after REJECTED
            if (existing.getStatus() == WageReviewStatus.REJECTED && Boolean.TRUE.equals(confirmAbnormalWage)) {
                WageEvaluationResult eval = evaluateWage(
                        event, incomingJobType, incomingStartTime, incomingEndTime,
                        incomingLocationAddress, incomingLat, incomingLng, incomingHourlyWage
                );
                if (eval.abnormal()) {
                    WageReviewData previousCopy = copyReviewData(existing);
                    WageReviewData resubmitted = buildPendingReviewData(
                            eoUserId,
                            normalizeExplanation(explanation),
                            isDraftShift ? null : incomingHourlyWage,
                            eval.snapshot()
                    );
                    shift.setWageReview(resubmitted);
                    recordAuditLog(eoUserId, "WAGE_REVIEW_RESUBMITTED", shift, previousCopy, resubmitted);
                    notifyAdminsNewRequest(shift, resubmitted);
                    return isDraftShift;
                }
            }
            // Same PENDING request or APPROVED request with unchanged wage inputs: preserve state, no duplicate notification
            return isDraftShift || existing.getStatus() == WageReviewStatus.APPROVED;
        }

        // Wage-affecting fields changed (or no existing review) -> evaluate new wage
        WageEvaluationResult eval = evaluateWage(
                event,
                incomingJobType,
                incomingStartTime,
                incomingEndTime,
                incomingLocationAddress,
                incomingLat,
                incomingLng,
                incomingHourlyWage
        );

        if (!eval.abnormal()) {
            // New wage is normal -> invalidate previous review if any and clear to SQL NULL
            if (existing != null) {
                WageReviewData previousCopy = copyReviewData(existing);
                shift.setWageReview(null);
                recordAuditLog(eoUserId, "WAGE_REVIEW_INVALIDATED", shift, previousCopy, null);
            }
            return true;
        }

        // New wage is abnormal -> require confirmation before mutating
        if (!Boolean.TRUE.equals(confirmAbnormalWage)) {
            throw buildAbnormalWarningException(eval.snapshot(), null);
        }

        WageReviewData previousCopy = existing != null ? copyReviewData(existing) : null;
        if (existing != null) {
            recordAuditLog(eoUserId, "WAGE_REVIEW_INVALIDATED", shift, previousCopy, null);
        }

        String action = (previousCopy != null && previousCopy.getStatus() == WageReviewStatus.REJECTED)
                ? "WAGE_REVIEW_RESUBMITTED"
                : "WAGE_REVIEW_SUBMITTED";
        WageReviewData nextReview = buildPendingReviewData(
                eoUserId,
                normalizeExplanation(explanation),
                isDraftShift ? null : incomingHourlyWage,
                eval.snapshot()
        );
        shift.setWageReview(nextReview);
        recordAuditLog(eoUserId, action, shift, previousCopy, nextReview);
        notifyAdminsNewRequest(shift, nextReview);

        // On DRAFT shifts, store offered wage on shift.hourlyWage; on ACTIVE shifts, keep old effective wage!
        return isDraftShift;
    }

    /**
     * When EO updates Event location, check if Wage Region changed for shifts inheriting event location;
     * invalidate existing wage reviews if region changed.
     */
    public void handleEventLocationChange(UUID eoUserId, Event event, List<Shift> shifts) {
        if (event == null || shifts == null || shifts.isEmpty()) {
            return;
        }
        for (Shift shift : shifts) {
            WageReviewData existing = shift.getWageReview();
            if (existing == null || existing.getSnapshot() == null) {
                continue;
            }
            // Only re-evaluate if shift inherits event location or matches event location
            BigDecimal wageToCheck = existing.getPendingHourlyWage() != null
                    ? existing.getPendingHourlyWage()
                    : shift.getHourlyWage();
            if (hasWageContextChanged(
                    existing,
                    event,
                    shift.getJobType(),
                    shift.getStartTime(),
                    shift.getEndTime(),
                    shift.getLocationAddress(),
                    shift.getLocationLat(),
                    shift.getLocationLng(),
                    wageToCheck
            )) {
                WageReviewData previousCopy = copyReviewData(existing);
                WageEvaluationResult eval = evaluateWage(
                        event,
                        shift.getJobType(),
                        shift.getStartTime(),
                        shift.getEndTime(),
                        shift.getLocationAddress(),
                        shift.getLocationLat(),
                        shift.getLocationLng(),
                        wageToCheck
                );
                if (!eval.abnormal()) {
                    shift.setWageReview(null);
                    recordAuditLog(eoUserId, "WAGE_REVIEW_INVALIDATED", shift, previousCopy, null);
                    shiftRepository.save(shift);
                } else {
                    // Invalidate old approval/decision -> require new review
                    WageReviewData invalidated = buildPendingReviewData(
                            eoUserId,
                            existing.getExplanation(),
                            shift.getStatus() == ShiftStatus.DRAFT ? null : wageToCheck,
                            eval.snapshot()
                    );
                    shift.setWageReview(invalidated);
                    recordAuditLog(eoUserId, "WAGE_REVIEW_INVALIDATED", shift, previousCopy, invalidated);
                    shiftRepository.save(shift);
                    notifyAdminsNewRequest(shift, invalidated);
                }
            }
        }
    }

    /**
     * Validate all publishable shifts in an Event before deducting Subscription credit or activating.
     */
    public void validateBeforePublish(Event event, List<Shift> shifts) {
        if (shifts == null || shifts.isEmpty()) {
            return;
        }
        List<String> blockingMessages = new java.util.ArrayList<>();
        for (Shift shift : shifts) {
            if (shift.getStatus() == ShiftStatus.CANCELLED
                    || shift.getStatus() == ShiftStatus.SUSPENDED
                    || shift.getStatus() == ShiftStatus.COMPLETED) {
                continue;
            }
            String reason = resolveActivationBlockReason(event, shift);
            if (reason != null) {
                blockingMessages.add(shift.getJobType() + ": " + reason);
            }
        }
        if (!blockingMessages.isEmpty()) {
            throw new BadRequestException(
                    "Sự kiện có ca làm việc chưa đủ điều kiện kiểm duyệt mức lương, chưa thể đăng tuyển: "
                            + String.join("; ", blockingMessages)
            );
        }
    }

    /**
     * Validate a single Shift before transitioning to ACTIVE or opening for Invite/Dispatch.
     */
    public void validateShiftCanActivate(Shift shift) {
        if (shift == null) {
            return;
        }
        String reason = resolveActivationBlockReason(shift.getEvent(), shift);
        if (reason != null) {
            throw new BadRequestException(
                    "Ca làm việc \"" + shift.getJobType() + "\" chưa thể kích hoạt: " + reason
            );
        }
    }

    /**
     * Returns null if shift is allowed to activate/dispatch/invite; otherwise returns Vietnamese block reason.
     */
    public String resolveActivationBlockReason(Event event, Shift shift) {
        if (shift == null) {
            return null;
        }
        WageReviewData wr = shift.getWageReview();
        if (wr != null) {
            if (!isValidReviewData(wr)) {
                return "Dữ liệu kiểm duyệt mức lương không hợp lệ hoặc bị thiếu (WAGE_REVIEW_NOT_APPLICABLE).";
            }
            if (wr.getStatus() == WageReviewStatus.PENDING) {
                return "Đang chờ Admin kiểm duyệt mức lương bất thường (WAGE_REVIEW_PENDING).";
            }
            if (wr.getStatus() == WageReviewStatus.REJECTED) {
                return "Yêu cầu kiểm duyệt mức lương đã bị từ chối (WAGE_REVIEW_REJECTED).";
            }
            if (wr.getStatus() != WageReviewStatus.APPROVED) {
                return "Trạng thái kiểm duyệt mức lương không xác định.";
            }
            return null;
        }

        // Legacy DRAFT shifts created before V82 have wage_review = SQL NULL:
        // evaluate on-the-fly so legacy abnormal DRAFT shifts cannot bypass review on publish.
        if (shift.getStatus() == ShiftStatus.DRAFT && shift.getHourlyWage() != null) {
            WageEvaluationResult eval = evaluateWage(
                    event != null ? event : shift.getEvent(),
                    shift.getJobType(),
                    shift.getStartTime(),
                    shift.getEndTime(),
                    shift.getLocationAddress(),
                    shift.getLocationLat(),
                    shift.getLocationLng(),
                    shift.getHourlyWage()
            );
            if (eval.abnormal()) {
                return "Mức lương cao bất thường cần được xác nhận và gửi Admin kiểm duyệt trước khi đăng tuyển.";
            }
        }
        return null;
    }

    @Transactional(readOnly = true)
    public Page<WageReviewResponseDto> getReviewList(WageReviewStatus status, String keyword, Pageable pageable) {
        String statusStr = status != null ? status.name() : null;
        String kw = (keyword != null && !keyword.isBlank()) ? keyword.trim() : null;
        return shiftRepository.findWageReviewsPage(statusStr, kw, pageable)
                .map(this::mapToAdminResponse);
    }

    @Transactional(readOnly = true)
    public long getPendingCount() {
        return shiftRepository.countPendingWageReviews();
    }

    @Transactional(readOnly = true)
    public WageReviewResponseDto getReviewDetails(UUID shiftId) {
        Shift shift = shiftRepository.findWithEventDetailsByShiftId(shiftId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy ca làm việc ID: " + shiftId));
        if (shift.getWageReview() == null) {
            throw new AppException("Ca làm việc này không có yêu cầu kiểm duyệt mức lương (WAGE_REVIEW_NOT_FOUND).",
                    HttpStatus.NOT_FOUND);
        }
        return mapToAdminResponse(shift);
    }

    @Transactional
    public WageReviewResponseDto approveReview(UUID adminUserId, UUID shiftId, UUID requestId, String note) {
        Shift shift = shiftRepository.findByIdForUpdate(shiftId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy ca làm việc ID: " + shiftId));
        WageReviewData wr = validateAdminDecisionPreconditions(shift, requestId);

        // If Active Shift proposed a new hourly wage, validate it can still be applied safely
        if (wr.getPendingHourlyWage() != null) {
            if (shift.getStartTime() != null && !Instant.now().isBefore(shift.getStartTime())) {
                throw new BadRequestException(
                        "Ca làm việc đã bắt đầu diễn ra, không thể áp dụng mức lương cơ bản mới.");
            }
            int confirmed = shift.getConfirmedWorkers() != null ? shift.getConfirmedWorkers() : 0;
            BigDecimal currentWage = shift.getHourlyWage() != null ? shift.getHourlyWage() : BigDecimal.ZERO;
            if (confirmed > 0 && wr.getPendingHourlyWage().compareTo(currentWage) < 0) {
                throw new BadRequestException(
                        "Ca làm việc đã có nhân sự xác nhận, không thể giảm mức lương cơ bản.");
            }
        }

        WageReviewData previousCopy = copyReviewData(wr);
        wr.setStatus(WageReviewStatus.APPROVED);
        wr.setReviewedBy(adminUserId);
        wr.setReviewedAt(Instant.now());
        wr.setReviewNote(normalizeNote(note));

        if (wr.getPendingHourlyWage() != null) {
            BigDecimal newWage = wr.getPendingHourlyWage();
            BigDecimal oldCost = shift.getTotalCost() != null ? shift.getTotalCost() : BigDecimal.ZERO;
            int workers = shift.getRequiredWorkers() != null ? shift.getRequiredWorkers() : 1;
            BigDecimal allowance = shift.getAllowance() != null ? shift.getAllowance() : BigDecimal.ZERO;
            BigDecimal newCost = calculateShiftTotalCost(shift.getStartTime(), shift.getEndTime(), newWage, workers, allowance);

            shift.setHourlyWage(newWage);
            shift.setTotalCost(newCost);
            wr.setPendingHourlyWage(null);

            Event event = shift.getEvent();
            if (event != null) {
                BigDecimal eventCost = event.getTotalEstimatedCost() != null ? event.getTotalEstimatedCost() : BigDecimal.ZERO;
                event.setTotalEstimatedCost(eventCost.add(newCost.subtract(oldCost)));
                eventRepository.save(event);
            }
        }

        shift.setWageReview(wr);
        shift = shiftRepository.save(shift);
        recordAuditLog(adminUserId, "WAGE_REVIEW_APPROVED", shift, previousCopy, wr);
        notifyEoDecision(shift, wr, true);
        return mapToAdminResponse(shift);
    }

    @Transactional
    public WageReviewResponseDto rejectReview(UUID adminUserId, UUID shiftId, UUID requestId, String reason) {
        if (reason == null || reason.trim().isEmpty()) {
            throw new BadRequestException("Vui lòng nhập lý do từ chối kiểm duyệt mức lương.");
        }
        String trimmedReason = reason.trim();
        if (trimmedReason.length() < 5) {
            throw new BadRequestException("Lý do từ chối phải có ít nhất 5 ký tự.");
        }

        Shift shift = shiftRepository.findByIdForUpdate(shiftId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy ca làm việc ID: " + shiftId));
        WageReviewData wr = validateAdminDecisionPreconditions(shift, requestId);

        WageReviewData previousCopy = copyReviewData(wr);
        wr.setStatus(WageReviewStatus.REJECTED);
        wr.setReviewedBy(adminUserId);
        wr.setReviewedAt(Instant.now());
        wr.setReviewNote(trimmedReason);
        // Active shift retains its old effective hourlyWage; pending proposal is rejected

        shift.setWageReview(wr);
        shift = shiftRepository.save(shift);
        recordAuditLog(adminUserId, "WAGE_REVIEW_REJECTED", shift, previousCopy, wr);
        notifyEoDecision(shift, wr, false);
        return mapToAdminResponse(shift);
    }

    public ShiftWageReviewSummaryDto toSummaryDto(WageReviewData wr) {
        if (wr == null) {
            return null;
        }
        WageReviewSnapshot snap = wr.getSnapshot();
        return ShiftWageReviewSummaryDto.builder()
                .requestId(wr.getRequestId())
                .status(wr.getStatus())
                .pendingHourlyWage(wr.getPendingHourlyWage())
                .offeredHourlyWage(snap != null ? snap.getOfferedHourlyWage() : null)
                .minimumWage(snap != null ? snap.getMinimumWage() : null)
                .suggestedWage(snap != null ? snap.getSuggestedWage() : null)
                .maximumRecommendedWage(snap != null ? snap.getMaximumRecommendedWage() : null)
                .warningThreshold(snap != null ? snap.getWarningThreshold() : null)
                .deviationRatio(snap != null ? snap.getRatio() : null)
                .explanation(wr.getExplanation())
                .reviewNote(wr.getReviewNote())
                .requestedAt(wr.getRequestedAt())
                .reviewedAt(wr.getReviewedAt())
                .build();
    }

    private WageReviewData validateAdminDecisionPreconditions(Shift shift, UUID requestId) {
        if (shift.getEvent() == null) {
            throw new ResourceNotFoundException("Không tìm thấy sự kiện của ca làm việc này.");
        }
        if (shift.getStatus() == ShiftStatus.CANCELLED || shift.getStatus() == ShiftStatus.COMPLETED) {
            throw new AppException("Ca làm việc đã hủy hoặc hoàn thành, không thể xử lý kiểm duyệt (WAGE_REVIEW_NOT_APPLICABLE).",
                    HttpStatus.BAD_REQUEST);
        }
        WageReviewData wr = shift.getWageReview();
        if (wr == null) {
            throw new AppException("Ca làm việc không có yêu cầu kiểm duyệt mức lương (WAGE_REVIEW_NOT_FOUND).",
                    HttpStatus.NOT_FOUND);
        }
        if (!isValidReviewData(wr)) {
            throw new AppException("Dữ liệu yêu cầu kiểm duyệt không hợp lệ (WAGE_REVIEW_NOT_APPLICABLE).",
                    HttpStatus.BAD_REQUEST);
        }
        if (wr.getStatus() != WageReviewStatus.PENDING) {
            throw new AppException("Yêu cầu kiểm duyệt này đã được xử lý trước đó (WAGE_REVIEW_ALREADY_PROCESSED).",
                    HttpStatus.CONFLICT);
        }
        if (requestId == null || !requestId.equals(wr.getRequestId())) {
            throw new AppException("Yêu cầu kiểm duyệt đã thay đổi hoặc hết hiệu lực. Vui lòng tải lại dữ liệu mới nhất (WAGE_REVIEW_STALE).",
                    HttpStatus.CONFLICT);
        }
        return wr;
    }

    private boolean hasWageContextChanged(
            WageReviewData existing,
            Event event,
            String incomingJobType,
            Instant incomingStartTime,
            Instant incomingEndTime,
            String incomingLocationAddress,
            Double incomingLat,
            Double incomingLng,
            BigDecimal incomingHourlyWage
    ) {
        WageReviewSnapshot snap = existing.getSnapshot();
        if (snap == null) {
            return true;
        }
        if (snap.getOfferedHourlyWage() == null || incomingHourlyWage == null
                || snap.getOfferedHourlyWage().compareTo(incomingHourlyWage) != 0) {
            return true;
        }
        if (!Objects.equals(normalizeText(snap.getJobRole()), normalizeText(incomingJobType))) {
            return true;
        }
        if (!sameMinute(snap.getStartTime(), incomingStartTime) || !sameMinute(snap.getEndTime(), incomingEndTime)) {
            return true;
        }
        String effectiveAddress = firstNonBlank(incomingLocationAddress, event != null ? event.getVenueAddress() : null);
        if (!Objects.equals(normalizeText(snap.getLocation()), normalizeText(effectiveAddress))) {
            return true;
        }
        // Check if resolved region changed (e.g. coordinates changed)
        WageEvaluationResult quickCheck = evaluateWage(
                event, incomingJobType, incomingStartTime, incomingEndTime,
                incomingLocationAddress, incomingLat, incomingLng, incomingHourlyWage
        );
        String newRegion = quickCheck.snapshot().getRegionCode();
        return !Objects.equals(snap.getRegionCode(), newRegion);
    }

    private BigDecimal resolveHighMultiplier() {
        if (systemConfigRepository == null) {
            return DEFAULT_HIGH_MULTIPLIER;
        }
        return systemConfigRepository.findByKey(CONFIG_KEY_HIGH_MULTIPLIER)
                .map(SystemConfig::getValue)
                .map(val -> {
                    try {
                        BigDecimal parsed = new BigDecimal(val.trim());
                        if (parsed.compareTo(BigDecimal.ZERO) <= 0) {
                            log.warn("Config {} có giá trị không dương '{}', dùng mặc định {}",
                                    CONFIG_KEY_HIGH_MULTIPLIER, val, DEFAULT_HIGH_MULTIPLIER);
                            return DEFAULT_HIGH_MULTIPLIER;
                        }
                        return parsed;
                    } catch (Exception ex) {
                        log.warn("Config {} không hợp lệ '{}', dùng mặc định {}",
                                CONFIG_KEY_HIGH_MULTIPLIER, val, DEFAULT_HIGH_MULTIPLIER);
                        return DEFAULT_HIGH_MULTIPLIER;
                    }
                })
                .orElse(DEFAULT_HIGH_MULTIPLIER);
    }

    private AbnormalWageConfirmationException buildAbnormalWarningException(
            WageReviewSnapshot snap,
            List<AbnormalWageWarningDto.BulkShiftWarningItem> bulkItems
    ) {
        AbnormalWageWarningDto warning = AbnormalWageWarningDto.builder()
                .code("ABNORMAL_WAGE_CONFIRMATION_REQUIRED")
                .offeredWage(snap.getOfferedHourlyWage())
                .minimumWage(snap.getMinimumWage())
                .suggestedWage(snap.getSuggestedWage())
                .maximumRecommendedWage(snap.getMaximumRecommendedWage())
                .threshold(snap.getWarningThreshold())
                .multiplier(snap.getThresholdMultiplier())
                .ratio(snap.getRatio())
                .regionCode(snap.getRegionCode())
                .jobTier(snap.getJobTier())
                .jobRole(snap.getJobRole())
                .abnormalShifts(bulkItems)
                .build();
        return new AbnormalWageConfirmationException(
                "Mức lương bạn nhập cao hơn đáng kể so với khoảng lương tham khảo của hệ thống.",
                warning
        );
    }

    private WageReviewData buildPendingReviewData(
            UUID requestedBy,
            String explanation,
            BigDecimal pendingHourlyWage,
            WageReviewSnapshot snapshot
    ) {
        return WageReviewData.builder()
                .schemaVersion(1)
                .requestId(UUID.randomUUID())
                .status(WageReviewStatus.PENDING)
                .requestedBy(requestedBy)
                .requestedAt(Instant.now())
                .explanation(explanation)
                .pendingHourlyWage(pendingHourlyWage)
                .snapshot(snapshot)
                .build();
    }

    private WageReviewResponseDto mapToAdminResponse(Shift shift) {
        WageReviewData wr = shift.getWageReview();
        WageReviewSnapshot snap = wr != null ? wr.getSnapshot() : null;
        Event event = shift.getEvent();
        EventOrganizer eo = event != null ? event.getEventOrganizer() : null;
        User eoUser = eo != null ? eo.getUser() : null;

        String reviewerName = null;
        if (wr != null && wr.getReviewedBy() != null && userRepository != null) {
            reviewerName = userRepository.findById(wr.getReviewedBy()).map(User::getFullName).orElse(null);
        }

        return WageReviewResponseDto.builder()
                .shiftId(shift.getShiftId())
                .requestId(wr != null ? wr.getRequestId() : null)
                .status(wr != null ? wr.getStatus() : null)
                .organizerId(eo != null ? eo.getEoId() : null)
                .organizerUserId(eoUser != null ? eoUser.getUserId() : null)
                .organizerName(eoUser != null ? eoUser.getFullName() : null)
                .organizationName(eo != null ? eo.getCompanyName() : null)
                .organizerVerificationStatus(eo != null ? eo.getVerificationStatus() : null)
                .eventId(event != null ? event.getEventId() : null)
                .eventName(event != null ? event.getName() : null)
                .eventDescription(event != null ? event.getDescription() : null)
                .eventLocation(firstNonBlank(shift.getLocationAddress(), event != null ? event.getVenueAddress() : null))
                .eventDate(event != null ? event.getEventDate() : null)
                .eventStatus(event != null ? event.getStatus() : null)
                .jobTitle(shift.getJobType())
                .jobDescription(shift.getDescription())
                .startTime(shift.getStartTime())
                .endTime(shift.getEndTime())
                .requiredWorkers(shift.getRequiredWorkers())
                .currentHourlyWage(shift.getHourlyWage())
                .pendingHourlyWage(wr != null ? wr.getPendingHourlyWage() : null)
                .allowance(shift.getAllowance())
                .estimatedCost(shift.getTotalCost())
                .shiftStatus(shift.getStatus())
                .offeredHourlyWage(snap != null ? snap.getOfferedHourlyWage() : shift.getHourlyWage())
                .minimumWage(snap != null ? snap.getMinimumWage() : null)
                .suggestedWage(snap != null ? snap.getSuggestedWage() : null)
                .maximumRecommendedWage(snap != null ? snap.getMaximumRecommendedWage() : null)
                .warningThreshold(snap != null ? snap.getWarningThreshold() : null)
                .thresholdMultiplier(snap != null ? snap.getThresholdMultiplier() : null)
                .deviationRatio(snap != null ? snap.getRatio() : null)
                .regionCode(snap != null ? snap.getRegionCode() : null)
                .jobTier(snap != null ? snap.getJobTier() : null)
                .snapshot(snap)
                .explanation(wr != null ? wr.getExplanation() : null)
                .requestedBy(wr != null ? wr.getRequestedBy() : null)
                .submittedAt(wr != null ? wr.getRequestedAt() : null)
                .reviewedBy(wr != null ? wr.getReviewedBy() : null)
                .reviewerName(reviewerName)
                .reviewedAt(wr != null ? wr.getReviewedAt() : null)
                .reviewNote(wr != null ? wr.getReviewNote() : null)
                .build();
    }

    private void recordAuditLog(
            UUID actorUserId,
            String action,
            Shift shift,
            WageReviewData oldReview,
            WageReviewData newReview
    ) {
        if (auditLogService == null || shift == null) {
            return;
        }
        Map<String, Object> oldMap = buildAuditMap(actorUserId, shift, oldReview);
        Map<String, Object> newMap = buildAuditMap(actorUserId, shift, newReview);
        auditLogService.logMandatory(
                actorUserId,
                action,
                AUDIT_ENTITY_TYPE,
                shift.getShiftId(),
                oldMap,
                newMap
        );
    }

    private Map<String, Object> buildAuditMap(UUID actorId, Shift shift, WageReviewData wr) {
        if (wr == null) {
            return null;
        }
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("requestId", wr.getRequestId());
        map.put("shiftId", shift.getShiftId());
        map.put("eventId", shift.getEvent() != null ? shift.getEvent().getEventId() : null);
        map.put("actorId", actorId);
        map.put("status", wr.getStatus() != null ? wr.getStatus().name() : null);
        map.put("pendingHourlyWage", wr.getPendingHourlyWage());
        if (wr.getSnapshot() != null) {
            map.put("offeredWage", wr.getSnapshot().getOfferedHourlyWage());
            map.put("referenceMaxWage", wr.getSnapshot().getMaximumRecommendedWage());
            map.put("threshold", wr.getSnapshot().getWarningThreshold());
        }
        map.put("explanation", wr.getExplanation());
        map.put("reviewedBy", wr.getReviewedBy());
        map.put("reviewNote", wr.getReviewNote());
        map.put("timestamp", Instant.now().toString());
        return map;
    }

    private void notifyAdminsNewRequest(Shift shift, WageReviewData wr) {
        if (notificationService == null || shift == null || wr == null) {
            return;
        }
        String eventName = shift.getEvent() != null ? shift.getEvent().getName() : "";
        Map<String, String> data = new LinkedHashMap<>();
        data.put("shiftId", shift.getShiftId().toString());
        if (shift.getEvent() != null && shift.getEvent().getEventId() != null) {
            data.put("eventId", shift.getEvent().getEventId().toString());
        }
        data.put("requestId", wr.getRequestId().toString());
        data.put("status", wr.getStatus().name());
        data.put("targetTab", "wage_reviews");

        notificationService.notifyRole(
                UserRole.ADMIN,
                "Yêu cầu kiểm duyệt mức lương mới",
                "Ca \"" + shift.getJobType() + "\" thuộc sự kiện \"" + eventName + "\" có mức lương cao bất thường cần kiểm duyệt.",
                NotificationType.SYSTEM,
                NOTIF_REF_TYPE,
                shift.getShiftId()
        );
    }

    private void notifyEoDecision(Shift shift, WageReviewData wr, boolean approved) {
        if (notificationService == null || shift == null || shift.getEvent() == null
                || shift.getEvent().getEventOrganizer() == null
                || shift.getEvent().getEventOrganizer().getUser() == null) {
            return;
        }
        UUID eoUserId = shift.getEvent().getEventOrganizer().getUser().getUserId();
        Map<String, String> data = new LinkedHashMap<>();
        data.put("shiftId", shift.getShiftId().toString());
        data.put("eventId", shift.getEvent().getEventId().toString());
        data.put("requestId", wr.getRequestId().toString());
        data.put("status", wr.getStatus().name());

        if (approved) {
            notificationService.createAndSend(
                    eoUserId,
                    "Mức lương đã được phê duyệt",
                    "Mức lương đề xuất cho ca \"" + shift.getJobType() + "\" đã được Admin phê duyệt.",
                    NotificationType.SYSTEM,
                    NOTIF_REF_TYPE,
                    shift.getShiftId(),
                    data
            );
        } else {
            notificationService.createAndSend(
                    eoUserId,
                    "Yêu cầu kiểm duyệt mức lương bị từ chối",
                    "Mức lương đề xuất cho ca \"" + shift.getJobType() + "\" bị từ chối. Lý do: " + wr.getReviewNote(),
                    NotificationType.SYSTEM,
                    NOTIF_REF_TYPE,
                    shift.getShiftId(),
                    data
            );
        }
    }

    private boolean isValidReviewData(WageReviewData wr) {
        return wr != null
                && wr.getRequestId() != null
                && wr.getStatus() != null
                && wr.getSnapshot() != null
                && wr.getSnapshot().getOfferedHourlyWage() != null;
    }

    private WageReviewData copyReviewData(WageReviewData source) {
        if (source == null) {
            return null;
        }
        return WageReviewData.builder()
                .schemaVersion(source.getSchemaVersion())
                .requestId(source.getRequestId())
                .status(source.getStatus())
                .requestedBy(source.getRequestedBy())
                .requestedAt(source.getRequestedAt())
                .explanation(source.getExplanation())
                .pendingHourlyWage(source.getPendingHourlyWage())
                .snapshot(source.getSnapshot())
                .reviewedBy(source.getReviewedBy())
                .reviewedAt(source.getReviewedAt())
                .reviewNote(source.getReviewNote())
                .build();
    }

    private BigDecimal calculateShiftTotalCost(
            Instant startTime,
            Instant endTime,
            BigDecimal hourlyWage,
            int requiredWorkers,
            BigDecimal allowance
    ) {
        long minutes = Duration.between(startTime, endTime).toMinutes();
        double hours = Math.max(MIN_BILLABLE_HOURS, minutes / 60.0);
        return hourlyWage.multiply(BigDecimal.valueOf(hours))
                .multiply(BigDecimal.valueOf(requiredWorkers))
                .add(allowance != null ? allowance : BigDecimal.ZERO)
                .setScale(0, RoundingMode.HALF_UP);
    }

    private String normalizeExplanation(String explanation) {
        if (explanation == null) {
            return null;
        }
        String trimmed = explanation.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String normalizeNote(String note) {
        if (note == null) {
            return null;
        }
        String trimmed = note.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String normalizeText(String val) {
        return val != null ? val.trim() : null;
    }

    private String firstNonBlank(String a, String b) {
        if (a != null && !a.isBlank()) {
            return a.trim();
        }
        if (b != null && !b.isBlank()) {
            return b.trim();
        }
        return null;
    }

    private boolean sameMinute(Instant a, Instant b) {
        if (a == null && b == null) {
            return true;
        }
        if (a == null || b == null) {
            return false;
        }
        return a.truncatedTo(ChronoUnit.MINUTES).equals(b.truncatedTo(ChronoUnit.MINUTES));
    }
}
