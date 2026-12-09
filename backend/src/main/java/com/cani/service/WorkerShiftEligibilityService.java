package com.cani.service;

import com.cani.dto.event.ShiftSkillRequirementDto;
import com.cani.entity.*;
import com.cani.entity.enums.*;
import com.cani.repository.*;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Nguồn sự thật duy nhất (Single Source of Truth) kiểm tra điều kiện hợp lệ
 * (Eligibility)
 * và chấm điểm phù hợp kỹ năng (SkillFitBonus) trên toàn bộ 6 kênh:
 * Matching Dispatch, Reverse Matching, Emergency Dispatch, Proposal Acceptance,
 * Emergency Direct Apply, và Invite Mode.
 */
@Slf4j
@Service
@NoArgsConstructor
public class WorkerShiftEligibilityService {

    private static final int DEFAULT_MIN_RELIABILITY = 60;
    private static final double WEIGHT_REQUIRED_QUALITY = 6.0;
    private static final double WEIGHT_PREFERRED_FIT = 4.0;
    private static final DateTimeFormatter CONFLICT_FMT = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy")
            .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    @Autowired(required = false)
    private WorkerSkillRepository workerSkillRepository;

    @Autowired(required = false)
    private ShiftSkillRequirementRepository shiftSkillRequirementRepository;

    @Autowired(required = false)
    private ShiftAssignmentRepository shiftAssignmentRepository;

    @Autowired(required = false)
    private WorkerAvailabilityRepository workerAvailabilityRepository;

    @Autowired(required = false)
    private BlockListService blockListService;

    @Autowired(required = false)
    private SkillRepository skillRepository;

    @Autowired(required = false)
    private JobTierClassifier jobTierClassifier;

    private static final int RECENT_NO_SHOW_BLOCK_DAYS = 7;

    public WorkerShiftEligibilityService(
            WorkerSkillRepository workerSkillRepository,
            ShiftSkillRequirementRepository shiftSkillRequirementRepository,
            ShiftAssignmentRepository shiftAssignmentRepository,
            WorkerAvailabilityRepository workerAvailabilityRepository,
            BlockListService blockListService,
            SkillRepository skillRepository) {
        this.workerSkillRepository = workerSkillRepository;
        this.shiftSkillRequirementRepository = shiftSkillRequirementRepository;
        this.shiftAssignmentRepository = shiftAssignmentRepository;
        this.workerAvailabilityRepository = workerAvailabilityRepository;
        this.blockListService = blockListService;
        this.skillRepository = skillRepository;
    }

    public static WorkerShiftEligibilityService withFallbackDependencies(
            WorkerSkillRepository workerSkillRepository,
            ShiftSkillRequirementRepository shiftSkillRequirementRepository,
            ShiftAssignmentRepository shiftAssignmentRepository,
            WorkerAvailabilityRepository workerAvailabilityRepository,
            BlockListService blockListService,
            SkillRepository skillRepository) {
        return new WorkerShiftEligibilityService(
                workerSkillRepository,
                shiftSkillRequirementRepository,
                shiftAssignmentRepository,
                workerAvailabilityRepository,
                blockListService,
                skillRepository);
    }

    public enum MatchingChannel {
        MATCHING_DISPATCH,
        REVERSE_MATCHING,
        EMERGENCY_DISPATCH,
        PROPOSAL_ACCEPTANCE,
        EMERGENCY_APPLY,
        INVITE_MODE,
        GROUP_DISPATCH,
        GROUP_EMERGENCY_DISPATCH
    }

    public record GroupMemberEvaluationResult(
            boolean eligible,
            String hardFailCode,
            String hardFailMessageVi,
            List<String> warningCodes,
            List<String> warningMessagesVi,
            double distanceKm
    ) {
        public boolean hasWarnings() {
            return warningCodes != null && !warningCodes.isEmpty();
        }
    }

    public record EligibilityResult(
            boolean eligible,
            String reasonCode,
            String reasonMessageVi,
            boolean overrideApplied) {
        public static EligibilityResult pass() {
            return new EligibilityResult(true, "ELIGIBLE", null, false);
        }

        public static EligibilityResult passWithOverride(String reasonCode) {
            return new EligibilityResult(true, reasonCode, null, true);
        }

        public static EligibilityResult fail(String code, String messageVi) {
            return new EligibilityResult(false, code, messageVi, false);
        }
    }

    public record ScheduleConflictInfo(
            boolean conflicting,
            String reasonMessageVi,
            String shortReasonVi) {
        public static ScheduleConflictInfo none() {
            return new ScheduleConflictInfo(false, null, null);
        }
    }

    public record EffectiveRequirement(
            UUID skillId,
            String skillName,
            SkillRequirementType requirementType,
            VerificationTier minVerificationTier,
            boolean requiresValidCertificate) {
        public ShiftSkillRequirementDto toDto() {
            return ShiftSkillRequirementDto.builder()
                    .skillId(skillId)
                    .skillName(skillName)
                    .requirementType(requirementType)
                    .minVerificationTier(minVerificationTier)
                    .requiresValidCertificate(requiresValidCertificate)
                    .build();
        }
    }

    public record SkillFitResult(
            double requiredQuality,
            double preferredFit,
            double skillFitBonus,
            List<UUID> matchedSkillIds,
            List<String> matchedSkillNames,
            List<String> requiredSkillNames,
            List<String> preferredSkillNames) {
        public static SkillFitResult empty() {
            return new SkillFitResult(0.0, 0.0, 0.0, List.of(), List.of(), List.of(), List.of());
        }
    }

    public EligibilityResult evaluate(Worker worker, Shift shift, MatchingChannel channel) {
        return evaluate(worker, shift, channel, null, false);
    }

    public EligibilityResult evaluate(
            Worker worker,
            Shift shift,
            MatchingChannel channel,
            String inviteOverrideReason) {
        return evaluate(worker, shift, channel, inviteOverrideReason, false);
    }

    public record WorkerEligibilityContext(
            List<WorkerAvailability> availabilitySlots,
            List<WorkerSkill> workerSkills,
            Set<UUID> blockedUserIds,
            Map<UUID, List<ShiftSkillRequirement>> skillReqsByShiftId,
            Map<UUID, String> skillNamesById,
            List<ShiftAssignment> conflictingAssignments
    ) {
        public WorkerEligibilityContext(
                List<WorkerAvailability> availabilitySlots,
                List<WorkerSkill> workerSkills,
                Set<UUID> blockedUserIds,
                Map<UUID, List<ShiftSkillRequirement>> skillReqsByShiftId,
                Map<UUID, String> skillNamesById) {
            this(availabilitySlots, workerSkills, blockedUserIds, skillReqsByShiftId, skillNamesById, null);
        }
    }

    public EligibilityResult evaluate(
            Worker worker,
            Shift shift,
            MatchingChannel channel,
            String inviteOverrideReason,
            boolean ignoreScheduleConflict) {
        return evaluate(worker, shift, channel, inviteOverrideReason, ignoreScheduleConflict, null);
    }

    public EligibilityResult evaluate(
            Worker worker,
            Shift shift,
            MatchingChannel channel,
            String inviteOverrideReason,
            boolean ignoreScheduleConflict,
            WorkerEligibilityContext context) {
        if (worker == null || shift == null || channel == null) {
            return EligibilityResult.fail("INVALID_INPUT", "Thông tin nhân sự hoặc ca làm việc không hợp lệ.");
        }

        // 1. Tài khoản User & eKYC bắt buộc trên MỌI kênh (không bao giờ bypass)
        if (worker.getUser() == null || worker.getUser().getStatus() != UserStatus.ACTIVE) {
            return EligibilityResult.fail("USER_INACTIVE",
                    "Tài khoản của bạn hiện không ở trạng thái hoạt động (ACTIVE), không thể nhận việc.");
        }
        if (worker.getKycStatus() != KycStatus.APPROVED) {
            return EligibilityResult.fail("EKYC_REQUIRED",
                    "Tài khoản chưa hoàn tất xác thực danh tính. Vui lòng xác thực CCCD trước khi tham gia ca làm việc.");
        }

        boolean isGroupChannel = channel == MatchingChannel.GROUP_DISPATCH
                || channel == MatchingChannel.GROUP_EMERGENCY_DISPATCH;
        boolean isAutomaticMatching = channel == MatchingChannel.MATCHING_DISPATCH
                || channel == MatchingChannel.REVERSE_MATCHING
                || channel == MatchingChannel.EMERGENCY_DISPATCH;

        // 2. Trạng thái Ca & Sự kiện
        if (channel == MatchingChannel.INVITE_MODE) {
            if (shift.getStatus() == ShiftStatus.CANCELLED || shift.getStatus() == ShiftStatus.COMPLETED
                    || shift.getStatus() == ShiftStatus.DRAFT) {
                return EligibilityResult.fail("SHIFT_NOT_AVAILABLE",
                        "Ca làm việc này hiện không còn mở đăng ký qua mã mời.");
            }
        } else if (channel == MatchingChannel.EMERGENCY_DISPATCH
                || channel == MatchingChannel.EMERGENCY_APPLY
                || channel == MatchingChannel.PROPOSAL_ACCEPTANCE
                || channel == MatchingChannel.GROUP_EMERGENCY_DISPATCH) {
            boolean inProgressEmergency = shift.getStatus() == ShiftStatus.IN_PROGRESS
                    && (channel == MatchingChannel.EMERGENCY_DISPATCH
                            || channel == MatchingChannel.GROUP_EMERGENCY_DISPATCH
                            || Boolean.TRUE.equals(shift.getEmergency()));
            if (shift.getStatus() != ShiftStatus.ACTIVE && !inProgressEmergency) {
                return EligibilityResult.fail("SHIFT_NOT_ACTIVE",
                        "Ca làm việc này hiện không còn mở tuyển nhân sự (Trạng thái: " + shift.getStatus() + ").");
            }
        } else {
            if (shift.getStatus() != ShiftStatus.ACTIVE) {
                return EligibilityResult.fail("SHIFT_NOT_ACTIVE",
                        "Ca làm việc này hiện không còn mở tuyển nhân sự (Trạng thái: " + shift.getStatus() + ").");
            }
        }
        if (shift.getEndTime() != null && !Instant.now().isBefore(shift.getEndTime())) {
            return EligibilityResult.fail("SHIFT_ENDED",
                    "Ca làm việc này đã kết thúc, không thể tham gia.");
        }
        if (channel == MatchingChannel.EMERGENCY_APPLY && !Boolean.TRUE.equals(shift.getEmergency())) {
            return EligibilityResult.fail("NOT_EMERGENCY_SHIFT",
                    "Ca này chưa ở chế độ khẩn cấp. Ứng tuyển trực tiếp chỉ mở khi Ban tổ chức kích hoạt điều phối khẩn cấp — hãy chờ lời mời nhận ca từ hệ thống hoặc quay lại sau khi ca được mở rộng phạm vi tuyển dụng.");
        }

        Event shiftEvent = shift.getEvent();
        if (shiftEvent != null && shiftEvent.getStatus() != null) {
            if (isAutomaticMatching || isGroupChannel) {
                if (shiftEvent.getStatus() == EventStatus.CANCELLED
                        || shiftEvent.getStatus() == EventStatus.COMPLETED
                        || shiftEvent.getStatus() == EventStatus.SUSPENDED) {
                    return EligibilityResult.fail("EVENT_NOT_ACTIVE",
                            "Sự kiện của ca làm việc này không còn hoạt động (Trạng thái: " + shiftEvent.getStatus()
                                    + ").");
                }
            } else if (shiftEvent.getStatus() != EventStatus.ACTIVE
                    && shiftEvent.getStatus() != EventStatus.ONGOING) {
                return EligibilityResult.fail("EVENT_NOT_ACTIVE",
                        "Sự kiện của ca làm việc này không còn hoạt động (Trạng thái: " + shiftEvent.getStatus()
                                + ").");
            }
        }

        // 3. Danh sách chặn hai chiều (không bao giờ bypass)
        if (shiftEvent != null && shiftEvent.getEventOrganizer() != null) {
            EventOrganizer eo = shiftEvent.getEventOrganizer();
            UUID eoUserId = eo.getUser() != null ? eo.getUser().getUserId() : null;
            UUID workerUserId = worker.getUser().getUserId();
            if (eoUserId != null && workerUserId != null) {
                boolean isBlocked = (context != null && context.blockedUserIds() != null)
                        ? context.blockedUserIds().contains(eoUserId)
                        : (blockListService != null && blockListService.isEitherBlocked(eoUserId, workerUserId));
                if (isBlocked) {
                    return EligibilityResult.fail("BLOCKED",
                            "Không thể nhận ca do tồn tại hạn chế tương tác với Ban tổ chức sự kiện.");
                }
            }
        }

        // 4. Xung đột lịch làm việc (không bao giờ bypass khi nhận/dispatch; query Radar có thể đánh dấu isConflicting)
        if (!ignoreScheduleConflict && worker.getWorkerId() != null
                && ((context != null && context.conflictingAssignments() != null) || shiftAssignmentRepository != null)) {
            List<AssignmentStatus> activeStatuses = List.of(
                    AssignmentStatus.CONFIRMED,
                    AssignmentStatus.CHECKED_IN,
                    AssignmentStatus.PENDING);
            List<ShiftAssignment> conflicts = (context != null && context.conflictingAssignments() != null)
                    ? context.conflictingAssignments()
                    : shiftAssignmentRepository.findConflictingAssignments(
                            worker.getWorkerId(), shift.getStartTime(), shift.getEndTime(), activeStatuses);
            ScheduleConflictInfo conflictInfo = findScheduleConflict(shift, conflicts, true);
            if (conflictInfo.conflicting()) {
                return EligibilityResult.fail("SCHEDULE_CONFLICT", conflictInfo.reasonMessageVi());
            }
        }

        // 4.5. Chặn Worker có No-show trong 7 ngày gần nhất không nhận ca khẩn cấp (tránh gãy dây chuyền lần 2)
        if ((channel == MatchingChannel.EMERGENCY_DISPATCH
                || channel == MatchingChannel.EMERGENCY_APPLY
                || channel == MatchingChannel.GROUP_EMERGENCY_DISPATCH)
                && shiftAssignmentRepository != null && worker.getWorkerId() != null) {
            Instant noShowCutoff = Instant.now().minus(java.time.Duration.ofDays(RECENT_NO_SHOW_BLOCK_DAYS));
            List<UUID> recentNoShows = shiftAssignmentRepository.findWorkerIdsByStatusAndUpdatedAtAfter(
                    AssignmentStatus.NO_SHOW, noShowCutoff);
            if (recentNoShows != null && recentNoShows.contains(worker.getWorkerId())) {
                return EligibilityResult.fail("RECENT_NO_SHOW_RESTRICTION",
                        "Tài khoản đang bị tạm hạn chế nhận ca khẩn cấp do có vi phạm vắng mặt (No-show) trong 7 ngày gần đây.");
            }
        }

        // 5. Điều kiện riêng cho kênh Matching tự động (Online, MinWage, Availability)
        if (isAutomaticMatching) {
            if (!Boolean.TRUE.equals(worker.getIsOnline())) {
                return EligibilityResult.fail("WORKER_OFFLINE", "Nhân sự hiện đang ngoại tuyến.");
            }
            if (worker.getMinWage() != null && worker.getMinWage().compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal effectiveHourlyOrTotal = shift.getHourlyWage();
                if (effectiveHourlyOrTotal == null || effectiveHourlyOrTotal.compareTo(worker.getMinWage()) < 0) {
                    return EligibilityResult.fail("MIN_WAGE_NOT_MET",
                            "Mức lương của ca thấp hơn mức mong muốn tối thiểu của nhân sự.");
                }
            }
            // Ở chế độ Emergency Dispatch khi EO bật nới lỏng tiêu chí, Worker đang Online được nhận ca ngoài lịch rảnh tuần cố định
            boolean relaxWeeklyAvailability = channel == MatchingChannel.EMERGENCY_DISPATCH
                    && Boolean.TRUE.equals(shift.getEmergency())
                    && shift.getEmergencySkillRelaxation() != null
                    && shift.getEmergencySkillRelaxation() != EmergencySkillRelaxation.NONE;
            if (!relaxWeeklyAvailability) {
                boolean covered = (context != null && context.availabilitySlots() != null)
                        ? isShiftCoveredByAvailability(context.availabilitySlots(), shift)
                        : isShiftCoveredByAvailability(worker, shift);
                if (!covered) {
                    return EligibilityResult.fail("AVAILABILITY_MISMATCH",
                            "Khung giờ ca làm không nằm trong lịch rảnh hàng tuần của nhân sự.");
                }
            }
        }

        // 6. Điều kiện Kỹ năng Bắt buộc, Mức Xác Minh tối thiểu & Chứng chỉ an toàn còn
        // hiệu lực
        List<EffectiveRequirement> allReqs = (context != null && context.skillReqsByShiftId() != null && shift.getShiftId() != null)
                ? resolveEffectiveRequirements(
                        shift,
                        context.skillReqsByShiftId().getOrDefault(shift.getShiftId(), Collections.emptyList()),
                        context.skillNamesById())
                : resolveEffectiveRequirements(shift);
        List<EffectiveRequirement> requiredReqs = allReqs.stream()
                .filter(r -> r.requirementType() == SkillRequirementType.REQUIRED)
                .toList();

        boolean hasOverrideReason = inviteOverrideReason != null && !inviteOverrideReason.trim().isBlank();
        boolean usedOverride = false;

        boolean isEmergencyChannel = channel == MatchingChannel.EMERGENCY_DISPATCH
                || channel == MatchingChannel.EMERGENCY_APPLY
                || channel == MatchingChannel.GROUP_EMERGENCY_DISPATCH;
        EmergencySkillRelaxation relaxation = (isEmergencyChannel && Boolean.TRUE.equals(shift.getEmergency())
                && shift.getEmergencySkillRelaxation() != null)
                        ? shift.getEmergencySkillRelaxation()
                        : EmergencySkillRelaxation.NONE;
        boolean allowPreferOnly = relaxation == EmergencySkillRelaxation.PREFER_ONLY
                && isPreferOnlyRelaxationAllowed(shift);

        if (!requiredReqs.isEmpty()) {
            List<WorkerSkill> workerSkills;
            if (context != null && context.workerSkills() != null) {
                workerSkills = context.workerSkills();
            } else {
                if (workerSkillRepository == null) {
                    log.error("Fail-closed eligibility check: thiếu WorkerSkillRepository khi kiểm tra ca {}",
                            shift.getShiftId());
                    return EligibilityResult.fail("SKILL_DATA_UNAVAILABLE",
                            "Hệ thống tạm thời chưa xác minh được hồ sơ kỹ năng của bạn.");
                }
                workerSkills = workerSkillRepository.findByWorker_WorkerId(worker.getWorkerId());
            }
            if (workerSkills == null) {
                return EligibilityResult.fail("SKILL_DATA_UNAVAILABLE",
                        "Không thể truy xuất dữ liệu kỹ năng của nhân sự.");
            }

            Instant now = Instant.now();
            Map<UUID, WorkerSkill> skillMap = indexWorkerSkillsBySkillId(workerSkills);

            for (EffectiveRequirement req : requiredReqs) {
                WorkerSkill ws = skillMap.get(req.skillId());
                String displaySkillName = resolveDisplaySkillName(req);

                if (req.requiresValidCertificate()) {
                    // Chứng chỉ bắt buộc / an toàn: KHÔNG BAO GIỜ cho phép bypass kể cả Invite Mode hay Emergency
                    if (!hasValidCertificate(ws, now) || !meetsVerificationTier(ws, req.minVerificationTier(), now)) {
                        return EligibilityResult.fail("CERTIFICATE_REQUIRED_OR_EXPIRED",
                                "Ca làm việc yêu cầu chứng chỉ còn hiệu lực cho kỹ năng \"" + displaySkillName + "\".");
                    }
                }

                // Với ca phổ thông (TIER_1..TIER_3) bật PREFER_ONLY, kỹ năng không gắn chứng chỉ được chuyển sang ưu tiên điểm
                if (!req.requiresValidCertificate() && allowPreferOnly) {
                    continue;
                }

                VerificationTier effectiveMinTier = (!req.requiresValidCertificate()
                        && relaxation == EmergencySkillRelaxation.LOWER_TIER)
                                ? stepDownVerificationTier(req.minVerificationTier())
                                : req.minVerificationTier();

                boolean hasSkill = isWorkerSkillActiveAndUsable(ws, now);
                boolean meetsTier = hasSkill && meetsVerificationTier(ws, effectiveMinTier, now);

                if (!hasSkill) {
                    if (channel == MatchingChannel.INVITE_MODE && hasOverrideReason) {
                        usedOverride = true;
                    } else {
                        return EligibilityResult.fail("MISSING_REQUIRED_SKILL",
                                "Hồ sơ của bạn chưa có hoặc đã hết hạn kỹ năng bắt buộc: \"" + displaySkillName
                                        + "\".");
                    }
                } else if (!meetsTier) {
                    if (channel == MatchingChannel.INVITE_MODE && hasOverrideReason) {
                        usedOverride = true;
                    } else {
                        return EligibilityResult.fail("INSUFFICIENT_VERIFICATION_TIER",
                                "Kỹ năng \"" + displaySkillName + "\" cần đạt mức xác minh tối thiểu: "
                                        + toTierLabelVi(effectiveMinTier) + ".");
                    }
                }
            }
        }

        // 7. Điểm uy tín (RS) & Kinh nghiệm tối thiểu
        int baseMinRs = (shift.getMinReliabilityScore() != null && shift.getMinReliabilityScore() > 0)
                ? shift.getMinReliabilityScore()
                : DEFAULT_MIN_RELIABILITY;
        int minRs = (isEmergencyChannel && Boolean.TRUE.equals(shift.getEmergency())
                && shift.getEmergencyMinRs() != null)
                        ? Math.max(50, Math.min(baseMinRs, shift.getEmergencyMinRs()))
                        : baseMinRs;
        if (worker.getReliabilityScore() == null || worker.getReliabilityScore() < minRs) {
            if (channel == MatchingChannel.INVITE_MODE && hasOverrideReason) {
                usedOverride = true;
            } else {
                return EligibilityResult.fail("INSUFFICIENT_RELIABILITY",
                        "Điểm uy tín hiện tại không đáp ứng yêu cầu tối thiểu (" + minRs + " điểm) của ca làm việc.");
            }
        }

        return usedOverride
                ? EligibilityResult.passWithOverride("INVITE_OVERRIDE")
                : EligibilityResult.pass();
    }

    /**
     * Đánh giá thành viên trong kênh Worker Group theo mô hình Flexible Roster Squad:
     * - Hard Filter (SSOT): User ACTIVE, eKYC APPROVED, Blocklist 2 chiều với EO,
     *   trùng lịch ca thật, chứng chỉ an toàn & kỹ năng (có hỗ trợ EmergencySkillRelaxation),
     *   RS tối thiểu (có hỗ trợ emergencyMinRs), No-Show 7 ngày ở Emergency, tọa độ & bán kính ca.
     * - Soft Warning (không loại cứng): lệch lịch rảnh tuần, lương thấp hơn minWage cá nhân,
     *   khoảng cách vượt maxDistanceKm cá nhân (nhưng vẫn nằm trong bán kính của ca).
     */
    public GroupMemberEvaluationResult evaluateGroupMember(
            Worker worker,
            Shift shift,
            boolean emergency,
            double effectiveMaxDistKm,
            WorkerEligibilityContext context) {
        if (worker == null || shift == null) {
            return new GroupMemberEvaluationResult(
                    false,
                    "INVALID_INPUT",
                    "Thông tin nhân sự hoặc ca làm việc không hợp lệ.",
                    List.of(),
                    List.of(),
                    -1.0);
        }

        MatchingChannel channel = emergency
                ? MatchingChannel.GROUP_EMERGENCY_DISPATCH
                : MatchingChannel.GROUP_DISPATCH;

        Double targetLat = shift.getLocationLat() != null ? shift.getLocationLat()
                : (shift.getEvent() != null ? shift.getEvent().getVenueLat() : null);
        Double targetLng = shift.getLocationLng() != null ? shift.getLocationLng()
                : (shift.getEvent() != null ? shift.getEvent().getVenueLng() : null);
        boolean hasValidTargetCoords = MatchingDispatchService.isValidCoordinate(targetLat, targetLng);
        boolean hasValidWorkerCoords = MatchingDispatchService.isValidCoordinate(worker.getBaseLat(), worker.getBaseLng());
        double distanceKm = (hasValidTargetCoords && hasValidWorkerCoords)
                ? MatchingDispatchService.calculateDistance(targetLat, targetLng, worker.getBaseLat(), worker.getBaseLng())
                : -1.0;

        EligibilityResult hardResult = evaluate(worker, shift, channel, null, false, context);
        if (!hardResult.eligible()) {
            return new GroupMemberEvaluationResult(
                    false,
                    hardResult.reasonCode(),
                    hardResult.reasonMessageVi(),
                    List.of(),
                    List.of(),
                    Double.isFinite(distanceKm) ? distanceKm : -1.0);
        }

        if (effectiveMaxDistKm > 0 && hasValidTargetCoords) {
            if (!hasValidWorkerCoords) {
                return new GroupMemberEvaluationResult(
                        false,
                        "LOCATION_MISSING",
                        "Thành viên chưa cập nhật tọa độ GPS hợp lệ.",
                        List.of(),
                        List.of(),
                        -1.0);
            }
            if (!Double.isFinite(distanceKm) || distanceKm > effectiveMaxDistKm) {
                return new GroupMemberEvaluationResult(
                        false,
                        "OUT_OF_RANGE",
                        String.format(Locale.US, "Khoảng cách (%.1f km) vượt quá bán kính tối đa của ca (%.0f km).",
                                distanceKm, effectiveMaxDistKm),
                        List.of(),
                        List.of(),
                        Double.isFinite(distanceKm) ? distanceKm : -1.0);
            }
        }

        List<String> warningCodes = new ArrayList<>();
        List<String> warningMessages = new ArrayList<>();

        boolean relaxWeeklyAvailability = emergency
                && Boolean.TRUE.equals(shift.getEmergency())
                && shift.getEmergencySkillRelaxation() != null
                && shift.getEmergencySkillRelaxation() != EmergencySkillRelaxation.NONE;
        if (!relaxWeeklyAvailability) {
            boolean covered = (context != null && context.availabilitySlots() != null)
                    ? isShiftCoveredByAvailability(context.availabilitySlots(), shift)
                    : isShiftCoveredByAvailability(worker, shift);
            if (!covered) {
                warningCodes.add("AVAILABILITY_WARNING");
                warningMessages.add("Khung giờ ca nằm ngoài lịch rảnh tuần cố định của thành viên.");
            }
        }

        if (worker.getMinWage() != null && worker.getMinWage().compareTo(BigDecimal.ZERO) > 0
                && shift.getHourlyWage() != null
                && shift.getHourlyWage().compareTo(worker.getMinWage()) < 0) {
            warningCodes.add("MIN_WAGE_WARNING");
            warningMessages.add("Mức lương ca thấp hơn mức lương mong muốn tối thiểu của thành viên.");
        }

        if (!emergency && worker.getMaxDistanceKm() != null && worker.getMaxDistanceKm() > 0
                && distanceKm >= 0 && Double.isFinite(distanceKm)
                && distanceKm > worker.getMaxDistanceKm()) {
            warningCodes.add("DISTANCE_PREFERENCE_WARNING");
            warningMessages.add(String.format(Locale.US,
                    "Khoảng cách (%.1f km) vượt bán kính ưu tiên cá nhân (%.0f km).",
                    distanceKm, worker.getMaxDistanceKm()));
        }

        return new GroupMemberEvaluationResult(
                true,
                null,
                null,
                List.copyOf(warningCodes),
                List.copyOf(warningMessages),
                Double.isFinite(distanceKm) ? distanceKm : -1.0);
    }

    /**
     * Tính SkillFitBonus = 6.0 * RequiredQuality + 4.0 * PreferredFit
     * Trọng số chất lượng VerificationTier:
     * - SELF_DECLARED -> 0.0
     * - AI_DOCUMENT (chưa hết hạn) -> 0.5
     * - PLATFORM_PROVEN -> 1.0
     * Không tính bonus nếu ca không có yêu cầu kỹ năng; không tính trùng 1 skill
     * hai lần.
     */
    public SkillFitResult evaluateSkillFit(Worker worker, Shift shift) {
        return evaluateSkillFit(worker, shift, null, null, null, false);
    }

    public SkillFitResult evaluateSkillFit(
            Worker worker,
            Shift shift,
            List<WorkerSkill> preloadedWorkerSkills,
            List<ShiftSkillRequirement> preloadedReqs,
            Map<UUID, String> preloadedSkillNames) {
        return evaluateSkillFit(worker, shift, preloadedWorkerSkills, preloadedReqs, preloadedSkillNames, preloadedReqs != null);
    }

    private SkillFitResult evaluateSkillFit(
            Worker worker,
            Shift shift,
            List<WorkerSkill> preloadedWorkerSkills,
            List<ShiftSkillRequirement> preloadedReqs,
            Map<UUID, String> preloadedSkillNames,
            boolean usePreloadedReqs) {
        if (shift == null) {
            return SkillFitResult.empty();
        }
        List<EffectiveRequirement> allReqs = usePreloadedReqs
                ? resolveEffectiveRequirements(shift, preloadedReqs, preloadedSkillNames)
                : resolveEffectiveRequirements(shift);
        if (allReqs.isEmpty()) {
            return SkillFitResult.empty();
        }

        List<EffectiveRequirement> requiredReqs = allReqs.stream()
                .filter(r -> r.requirementType() == SkillRequirementType.REQUIRED)
                .toList();
        List<EffectiveRequirement> preferredReqs = allReqs.stream()
                .filter(r -> r.requirementType() == SkillRequirementType.PREFERRED)
                .toList();

        List<String> requiredNames = requiredReqs.stream().map(this::resolveDisplaySkillName).toList();
        List<String> preferredNames = preferredReqs.stream().map(this::resolveDisplaySkillName).toList();

        if (worker == null || (preloadedWorkerSkills == null && workerSkillRepository == null)) {
            return new SkillFitResult(0.0, 0.0, 0.0, List.of(), List.of(), requiredNames, preferredNames);
        }

        List<WorkerSkill> workerSkills = preloadedWorkerSkills != null
                ? preloadedWorkerSkills
                : workerSkillRepository.findByWorker_WorkerId(worker.getWorkerId());
        if (workerSkills == null || workerSkills.isEmpty()) {
            return new SkillFitResult(0.0, 0.0, 0.0, List.of(), List.of(), requiredNames, preferredNames);
        }

        Instant now = Instant.now();
        Map<UUID, WorkerSkill> skillMap = indexWorkerSkillsBySkillId(workerSkills);
        List<UUID> matchedIds = new ArrayList<>();
        List<String> matchedNames = new ArrayList<>();
        Set<UUID> seenMatchedIds = new LinkedHashSet<>();

        double requiredSum = 0.0;
        for (EffectiveRequirement req : requiredReqs) {
            WorkerSkill ws = skillMap.get(req.skillId());
            if (isWorkerSkillActiveAndUsable(ws, now) && meetsVerificationTier(ws, req.minVerificationTier(), now)
                    && (!req.requiresValidCertificate() || hasValidCertificate(ws, now))) {
                requiredSum += resolveQualityWeight(ws, now);
                if (seenMatchedIds.add(req.skillId())) {
                    matchedIds.add(req.skillId());
                    matchedNames.add(resolveDisplaySkillName(req));
                }
            }
        }
        double requiredQuality = requiredReqs.isEmpty() ? 0.0 : clampUnit(requiredSum / requiredReqs.size());

        double preferredSum = 0.0;
        for (EffectiveRequirement pref : preferredReqs) {
            // Chống cộng trùng nếu skillId đã nằm trong REQUIRED
            if (requiredReqs.stream().anyMatch(r -> r.skillId().equals(pref.skillId()))) {
                continue;
            }
            WorkerSkill ws = skillMap.get(pref.skillId());
            if (isWorkerSkillActiveAndUsable(ws, now) && meetsVerificationTier(ws, pref.minVerificationTier(), now)
                    && (!pref.requiresValidCertificate() || hasValidCertificate(ws, now))) {
                preferredSum += resolveQualityWeight(ws, now);
                if (seenMatchedIds.add(pref.skillId())) {
                    matchedIds.add(pref.skillId());
                    matchedNames.add(resolveDisplaySkillName(pref));
                }
            }
        }
        double preferredFit = preferredReqs.isEmpty() ? 0.0 : clampUnit(preferredSum / preferredReqs.size());

        double bonus = (WEIGHT_REQUIRED_QUALITY * requiredQuality) + (WEIGHT_PREFERRED_FIT * preferredFit);
        return new SkillFitResult(
                requiredQuality,
                preferredFit,
                Math.round(bonus * 100.0) / 100.0,
                matchedIds,
                matchedNames,
                requiredNames,
                preferredNames);
    }

    public List<EffectiveRequirement> resolveEffectiveRequirements(Shift shift) {
        if (shift == null) {
            return List.of();
        }
        List<ShiftSkillRequirement> rows = (shiftSkillRequirementRepository != null && shift.getShiftId() != null)
                ? shiftSkillRequirementRepository.findByShiftIdWithSkill(shift.getShiftId())
                : null;
        return resolveEffectiveRequirements(shift, rows, null);
    }

    public List<EffectiveRequirement> resolveEffectiveRequirements(
            Shift shift,
            List<ShiftSkillRequirement> preloadedRows,
            Map<UUID, String> preloadedSkillNames) {
        if (shift == null) {
            return List.of();
        }
        Map<UUID, EffectiveRequirement> ordered = new LinkedHashMap<>();

        if (preloadedRows != null && !preloadedRows.isEmpty()) {
            for (ShiftSkillRequirement row : preloadedRows) {
                if (row.getSkill() == null || row.getSkill().getSkillId() == null) {
                    continue;
                }
                UUID skId = row.getSkill().getSkillId();
                ordered.putIfAbsent(skId, new EffectiveRequirement(
                        skId,
                        row.getSkill().getName(),
                        row.getRequirementType() != null ? row.getRequirementType() : SkillRequirementType.REQUIRED,
                        row.getMinVerificationTier() != null ? row.getMinVerificationTier()
                                : VerificationTier.SELF_DECLARED,
                        Boolean.TRUE.equals(row.getRequiresValidCertificate())));
            }
            return new ArrayList<>(ordered.values());
        }

        // Fallback tương thích ngược cho ca làm chỉ có shifts.required_skills
        if (shift.getRequiredSkills() != null && shift.getRequiredSkills().length > 0) {
            Map<UUID, String> skillNameLookup = new HashMap<>();
            List<UUID> nonNullIds = Arrays.stream(shift.getRequiredSkills()).filter(Objects::nonNull).toList();
            if (preloadedSkillNames != null) {
                skillNameLookup.putAll(preloadedSkillNames);
            } else if (skillRepository != null && !nonNullIds.isEmpty()) {
                for (Skill sk : skillRepository.findAllById(nonNullIds)) {
                    if (sk != null && sk.getSkillId() != null && sk.getName() != null) {
                        skillNameLookup.put(sk.getSkillId(), sk.getName());
                    }
                }
            }
            for (UUID skId : nonNullIds) {
                ordered.putIfAbsent(skId, new EffectiveRequirement(
                        skId,
                        skillNameLookup.get(skId),
                        SkillRequirementType.REQUIRED,
                        VerificationTier.SELF_DECLARED,
                        false));
            }
        }

        return new ArrayList<>(ordered.values());
    }

    public ScheduleConflictInfo findScheduleConflict(Shift targetShift, List<ShiftAssignment> activeAssignments) {
        return findScheduleConflict(targetShift, activeAssignments, false);
    }

    private ScheduleConflictInfo findScheduleConflict(
            Shift targetShift,
            List<ShiftAssignment> assignments,
            boolean prefilteredByDbOverlap) {
        if (targetShift == null || assignments == null || assignments.isEmpty()) {
            return ScheduleConflictInfo.none();
        }
        for (ShiftAssignment assignment : assignments) {
            if (assignment == null) {
                continue;
            }
            Shift existingShift = assignment.getShift();
            if (existingShift != null && Objects.equals(existingShift.getShiftId(), targetShift.getShiftId())) {
                continue;
            }
            if (!prefilteredByDbOverlap) {
                if (targetShift.getStartTime() == null || targetShift.getEndTime() == null
                        || existingShift == null || existingShift.getStartTime() == null
                        || existingShift.getEndTime() == null) {
                    continue;
                }
                boolean overlaps = targetShift.getStartTime().isBefore(existingShift.getEndTime())
                        && targetShift.getEndTime().isAfter(existingShift.getStartTime());
                if (!overlaps) {
                    continue;
                }
            }
            String cJob = existingShift != null && existingShift.getJobType() != null
                    ? existingShift.getJobType()
                    : "Ca làm việc";
            String cEvent = (existingShift != null && existingShift.getEvent() != null
                    && existingShift.getEvent().getName() != null)
                    ? existingShift.getEvent().getName()
                    : "";
            String timeRange = (existingShift != null && existingShift.getStartTime() != null
                    && existingShift.getEndTime() != null)
                    ? CONFLICT_FMT.format(existingShift.getStartTime()) + " - "
                            + CONFLICT_FMT.format(existingShift.getEndTime())
                    : "";
            String shortReason = timeRange.isEmpty()
                    ? "Bạn đã có ca nhận rồi (" + cJob + ")"
                    : "Bạn đã có ca nhận rồi (" + cJob + " · " + timeRange + ")";
            String fullMessage = String.format(
                    "Không thể nhận ca: Bạn đã có ca làm việc khác trùng khung giờ (\"%s\" - %s, %s). Mỗi thời điểm chỉ được làm 1 ca duy nhất!",
                    cJob, cEvent, timeRange);
            return new ScheduleConflictInfo(true, fullMessage, shortReason);
        }
        return ScheduleConflictInfo.none();
    }

    public boolean isShiftCoveredByAvailability(Worker worker, Shift shift) {
        if (workerAvailabilityRepository == null || worker == null || worker.getWorkerId() == null
                || shift == null || shift.getStartTime() == null || shift.getEndTime() == null) {
            return true;
        }
        List<WorkerAvailability> slots = workerAvailabilityRepository
                .findByWorker_WorkerIdOrderByDayOfWeekAscStartTimeAsc(worker.getWorkerId());
        return isShiftCoveredByAvailability(slots, shift);
    }

    public boolean isShiftCoveredByAvailability(List<WorkerAvailability> slots, Shift shift) {
        if (shift == null || shift.getStartTime() == null || shift.getEndTime() == null) {
            return true;
        }
        if (slots == null || slots.isEmpty()) {
            return true;
        }

        List<WorkerAvailability> availableSlots = slots.stream()
                .filter(s -> Boolean.TRUE.equals(s.getIsAvailable()))
                .toList();
        if (availableSlots.isEmpty()) {
            return false;
        }

        ZoneId vnZone = ZoneId.of("Asia/Ho_Chi_Minh");
        ZonedDateTime shiftStart = shift.getStartTime().atZone(vnZone);
        ZonedDateTime shiftEnd = shift.getEndTime().atZone(vnZone);

        int shiftDayOfWeek = shiftStart.getDayOfWeek().getValue() % 7;
        LocalTime shiftStartTime = shiftStart.toLocalTime();
        LocalTime shiftEndTime = shiftEnd.toLocalTime();

        for (WorkerAvailability slot : availableSlots) {
            if (slot.getDayOfWeek() == null || slot.getDayOfWeek() != shiftDayOfWeek) {
                continue;
            }
            LocalTime slotStart = slot.getStartTime();
            LocalTime slotEnd = slot.getEndTime();
            if (slotStart == null || slotEnd == null) {
                continue;
            }
            if (!slotEnd.isBefore(slotStart)) {
                if (shiftStart.toLocalDate().equals(shiftEnd.toLocalDate())
                        && !shiftStartTime.isBefore(slotStart)
                        && !shiftEndTime.isAfter(slotEnd)) {
                    return true;
                }
            } else {
                if (!shiftStartTime.isBefore(slotStart) || !shiftEndTime.isAfter(slotEnd)) {
                    return true;
                }
            }
        }
        return false;
    }

    private Map<UUID, WorkerSkill> indexWorkerSkillsBySkillId(List<WorkerSkill> workerSkills) {
        Map<UUID, WorkerSkill> map = new HashMap<>();
        for (WorkerSkill ws : workerSkills) {
            if (ws.getSkill() != null && ws.getSkill().getSkillId() != null) {
                map.putIfAbsent(ws.getSkill().getSkillId(), ws);
            }
        }
        return map;
    }

    private boolean isWorkerSkillActiveAndUsable(WorkerSkill ws, Instant now) {
        if (ws == null) {
            return false;
        }
        if (ws.getVerificationTier() == VerificationTier.PLATFORM_PROVEN) {
            return true;
        }
        return ws.getExpiresAt() == null || ws.getExpiresAt().isAfter(now);
    }

    private boolean hasValidCertificate(WorkerSkill ws, Instant now) {
        if (ws == null) {
            return false;
        }
        boolean hasCertBacking = ws.getEvidenceRequestId() != null
                || ws.getVerificationTier() == VerificationTier.AI_DOCUMENT;
        return hasCertBacking && (ws.getExpiresAt() == null || ws.getExpiresAt().isAfter(now));
    }

    private boolean meetsVerificationTier(WorkerSkill ws, VerificationTier requiredTier, Instant now) {
        if (ws == null) {
            return false;
        }
        VerificationTier required = requiredTier != null ? requiredTier : VerificationTier.SELF_DECLARED;
        VerificationTier effective = resolveEffectiveTier(ws, now);
        return tierRank(effective) >= tierRank(required);
    }

    private VerificationTier resolveEffectiveTier(WorkerSkill ws, Instant now) {
        if (ws.getVerificationTier() == null) {
            return VerificationTier.SELF_DECLARED;
        }
        if (ws.getVerificationTier() == VerificationTier.PLATFORM_PROVEN) {
            return VerificationTier.PLATFORM_PROVEN;
        }
        if (ws.getVerificationTier() == VerificationTier.AI_DOCUMENT) {
            if (ws.getExpiresAt() != null && !ws.getExpiresAt().isAfter(now)) {
                return VerificationTier.SELF_DECLARED;
            }
            return VerificationTier.AI_DOCUMENT;
        }
        return VerificationTier.SELF_DECLARED;
    }

    private double resolveQualityWeight(WorkerSkill ws, Instant now) {
        if (ws == null) {
            return 0.0;
        }
        return switch (resolveEffectiveTier(ws, now)) {
            case PLATFORM_PROVEN -> 1.0;
            case AI_DOCUMENT -> 0.5;
            case SELF_DECLARED -> 0.0;
        };
    }

    private int tierRank(VerificationTier tier) {
        return switch (tier) {
            case SELF_DECLARED -> 0;
            case AI_DOCUMENT -> 1;
            case PLATFORM_PROVEN -> 2;
        };
    }

    private String resolveDisplaySkillName(EffectiveRequirement req) {
        if (req.skillName() != null && !req.skillName().isBlank()) {
            return req.skillName();
        }
        if (skillRepository != null && req.skillId() != null) {
            return skillRepository.findById(req.skillId()).map(Skill::getName).orElse("Kỹ năng chuyên môn");
        }
        return "Kỹ năng chuyên môn";
    }

    public boolean isPreferOnlyRelaxationAllowed(Shift shift) {
        if (shift == null) {
            return false;
        }
        JobTierClassifier classifier = jobTierClassifier != null ? jobTierClassifier : new JobTierClassifier();
        JobTier tier = classifier.classify(shift.getJobType(), null);
        return tier == JobTier.TIER_1_GENERAL
                || tier == JobTier.TIER_2_SERVICE
                || tier == JobTier.TIER_3_PHYSICAL;
    }

    private VerificationTier stepDownVerificationTier(VerificationTier tier) {
        if (tier == VerificationTier.PLATFORM_PROVEN) {
            return VerificationTier.AI_DOCUMENT;
        }
        return VerificationTier.SELF_DECLARED;
    }

    private String toTierLabelVi(VerificationTier tier) {
        if (tier == null) {
            return "Tự khai báo";
        }
        return switch (tier) {
            case SELF_DECLARED -> "Tự khai báo";
            case AI_DOCUMENT -> "Đã xác thực tài liệu";
            case PLATFORM_PROVEN -> "Đã chứng minh qua ca làm";
        };
    }

    private static double clampUnit(double v) {
        if (!Double.isFinite(v)) {
            return 0.0;
        }
        return Math.max(0.0, Math.min(1.0, v));
    }
}
