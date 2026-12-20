package com.cani.service;

import com.cani.entity.*;
import com.cani.entity.enums.*;
import com.cani.repository.*;
import lombok.Builder;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Service Điều phối & Gợi ý việc làm thông minh (Matching Engine)
 * Áp dụng thuật toán Weighted Scoring Model (WSM) dựa trên:
 * - Khoảng cách địa lý (Haversine Formula) - Trọng số 0.4
 * - Điểm đánh giá sao trung bình (Rating) - Trọng số 0.3
 * - Kinh nghiệm làm việc (Experience) - Trọng số 0.2
 * - Điểm tin cậy (Reliability Score) - Trọng số 0.1
 * + Điểm thưởng độ khớp kỹ năng (SkillFitBonus V3: tối đa +10.0)
 * + Điểm thưởng người mới / quay lại (Fairness Boost: +10.0)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MatchingDispatchService {

    @Autowired(required = false)
    private WorkerRepository workerRepository;

    @Autowired(required = false)
    private ShiftRepository shiftRepository;

    @Autowired(required = false)
    private ShiftAssignmentRepository shiftAssignmentRepository;

    @Autowired(required = false)
    private DispatchProposalRepository dispatchProposalRepository;

    @Autowired(required = false)
    private NotificationService notificationService;

    @Autowired(required = false)
    private BlockListService blockListService;

    @Autowired(required = false)
    private SystemConfigRepository systemConfigRepository;

    @Autowired(required = false)
    private com.cani.repository.WorkerSkillRepository workerSkillRepository;

    @Autowired(required = false)
    private com.cani.repository.WorkerAvailabilityRepository workerAvailabilityRepository;

    @Autowired(required = false)
    private WorkerGroupRepository workerGroupRepository;

    @Autowired(required = false)
    private WorkerGroupMembershipRepository workerGroupMembershipRepository;

    @Autowired(required = false)
    private com.cani.repository.ShiftSkillRequirementRepository shiftSkillRequirementRepository;

    @Autowired(required = false)
    private com.cani.repository.SkillRepository skillRepository;

    @Autowired(required = false)
    private WorkerShiftEligibilityService workerShiftEligibilityService;

    @Autowired(required = false)
    private ShiftStaffingPolicy shiftStaffingPolicy;

    @Autowired(required = false)
    private WageReviewService wageReviewService;

    private ShiftStaffingPolicy getStaffingPolicy() {
        if (shiftStaffingPolicy != null) {
            return shiftStaffingPolicy;
        }
        return ShiftStaffingPolicy.withFallbackDependencies(
                shiftAssignmentRepository,
                dispatchProposalRepository);
    }

    private WorkerShiftEligibilityService getEligibilityService() {
        if (workerShiftEligibilityService != null) {
            return workerShiftEligibilityService;
        }
        return WorkerShiftEligibilityService.withFallbackDependencies(
                workerSkillRepository,
                shiftSkillRequirementRepository,
                shiftAssignmentRepository,
                workerAvailabilityRepository,
                blockListService,
                skillRepository);
    }

    private static final List<ProposalStatus> ACTIVE_PROPOSAL_STATUSES = List.of(
            ProposalStatus.PENDING, ProposalStatus.ACCEPTED);

    private static final double MAX_DISTANCE_KM = 15.0;
    private static final int MIN_RELIABILITY_SCORE = 60;
    private static final int GROUP_NO_SHOW_COOLDOWN_MINUTES = 20;
    private static final int DEFAULT_TIMEOUT_HOURS = 1;
    private static final double EARTH_RADIUS_KM = 6371.0;
    private static final double DEFAULT_NEUTRAL_RATING = 3.5;
    private static final int DEFAULT_IDLE_DAYS_THRESHOLD = 14;

    @Data
    @Builder
    public static class CandidateMatch {
        private Worker worker;
        private double distanceKm;
        private double finalScore;
        private String scoreBreakdownJson;
    }

    private record DispatchScoringConfig(
            double neutralRating,
            double newWorkerBoost,
            double idleWorkerBoost,
            int idleDaysThreshold) {
    }

    private record BatchWorkerContextData(
            Map<UUID, List<ShiftSkillRequirement>> skillReqsByShiftId,
            Map<UUID, String> skillNamesById,
            Set<UUID> blockedUserIdsWithEo,
            UUID eoUserId,
            Map<UUID, List<WorkerSkill>> skillsByWorkerId,
            Map<UUID, List<WorkerAvailability>> availabilityByWorkerId,
            Map<UUID, List<ShiftAssignment>> conflictsByWorkerId,
            Map<UUID, Instant> lastActivityByWorkerId,
            Set<UUID> existingProposalOrAssignmentWorkerIds,
            DispatchScoringConfig scoringConfig) {
        WorkerShiftEligibilityService.WorkerEligibilityContext forWorker(Worker worker) {
            UUID wId = worker != null ? worker.getWorkerId() : null;
            UUID wUserId = (worker != null && worker.getUser() != null) ? worker.getUser().getUserId() : null;
            Set<UUID> workerBlockedSet = null;
            if (blockedUserIdsWithEo != null && eoUserId != null) {
                workerBlockedSet = (wUserId != null && blockedUserIdsWithEo.contains(wUserId))
                        ? Set.of(eoUserId)
                        : Collections.emptySet();
            }
            return new WorkerShiftEligibilityService.WorkerEligibilityContext(
                    availabilityByWorkerId != null && wId != null
                            ? availabilityByWorkerId.getOrDefault(wId, Collections.emptyList())
                            : null,
                    skillsByWorkerId != null && wId != null
                            ? skillsByWorkerId.getOrDefault(wId, Collections.emptyList())
                            : null,
                    workerBlockedSet,
                    skillReqsByShiftId,
                    skillNamesById,
                    conflictsByWorkerId != null && wId != null
                            ? conflictsByWorkerId.getOrDefault(wId, Collections.emptyList())
                            : null);
        }
    }

    /**
     * Kích hoạt matching hàng loạt cho toàn bộ ca làm việc ACTIVE của một sự kiện.
     * Thường được gọi sau khi Event Organizer nạp cọc thành công và Event chuyển
     * sang PUBLISHED/ACTIVE.
     */
    @Transactional
    public int dispatchForEvent(UUID eventId) {
        if (eventId == null) {
            return 0;
        }
        List<Shift> activeShifts = shiftRepository.findByEvent_EventIdAndStatus(eventId, ShiftStatus.ACTIVE);
        if (activeShifts == null || activeShifts.isEmpty()) {
            log.info("Không có ca làm việc ACTIVE nào cho sự kiện {}", eventId);
            return 0;
        }
        int totalDispatched = 0;
        for (Shift shift : activeShifts) {
            if (shift == null || !isDispatchAllowedForEvent(shift)) {
                continue;
            }
            try {
                totalDispatched += dispatchForShift(shift.getShiftId());
            } catch (Exception ex) {
                log.error("Lỗi khi dispatch ca làm việc {}: {}", shift.getShiftId(), ex.getMessage(), ex);
            }
        }
        log.info("Dispatch hoàn tất cho sự kiện {}: Đã kích hoạt cho {} ca làm việc.", eventId, activeShifts.size());
        return totalDispatched;
    }

    /**
     * UC-55, UC-56, UC-57: Kích hoạt Matching cho một ca làm việc cụ thể
     */
    @Transactional
    public int dispatchForShift(UUID shiftId) {
        Shift shift = shiftRepository.findById(shiftId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy ca làm việc ID: " + shiftId));

        if (!isDispatchAllowedForEvent(shift)) {
            log.info("Bỏ qua dispatch: Sự kiện của ca {} đang ở chế độ INVITE hoặc trạng thái không hợp lệ.", shiftId);
            return 0;
        }
        if (wageReviewService != null && wageReviewService.resolveActivationBlockReason(shift.getEvent(), shift) != null) {
            log.info("Bỏ qua dispatch: Ca {} chưa hoàn tất kiểm duyệt mức lương.", shiftId);
            return 0;
        }

        ShiftStaffingPolicy policy = getStaffingPolicy();
        ShiftStatus effectiveStatus = policy.resolveEffectiveShiftStatus(shift, Instant.now());
        if (effectiveStatus != ShiftStatus.ACTIVE) {
            log.info(
                    "Bỏ qua dispatch: Ca làm việc {} không ở trạng thái ACTIVE trước giờ bắt đầu (status={}, effective={})",
                    shiftId, shift.getStatus(), effectiveStatus);
            return 0;
        }

        if (shift.getEndTime() != null && Instant.now().isAfter(shift.getEndTime())) {
            log.info("Bỏ qua dispatch: Ca làm việc {} đã qua giờ kết thúc ({}).", shiftId, shift.getEndTime());
            return 0;
        }

        int needed = shift.getRemainingWorkers() != null ? shift.getRemainingWorkers() : shift.getRequiredWorkers();
        if (needed <= 0) {
            log.info("Ca làm việc {} đã đủ nhân sự.", shiftId);
            return 0;
        }

        // Tọa độ mục tiêu của ca làm việc (Bắt buộc hợp lệ, tuyệt đối không fallback 0
        // km)
        Double targetLat = shift.getLocationLat() != null ? shift.getLocationLat()
                : (shift.getEvent() != null ? shift.getEvent().getVenueLat() : null);
        Double targetLng = shift.getLocationLng() != null ? shift.getLocationLng()
                : (shift.getEvent() != null ? shift.getEvent().getVenueLng() : null);
        if (!isValidCoordinate(targetLat, targetLng)) {
            log.warn("Bỏ qua dispatch ca {}: thiếu tọa độ GPS hợp lệ (lat={}, lng={}).", shiftId, targetLat, targetLng);
            return 0;
        }

        // Bán kính tối đa của ca làm việc (hoặc mặc định 15km)
        double maxAllowedDistanceKm = (shift.getMaxDistanceKm() != null && shift.getMaxDistanceKm().doubleValue() > 0)
                ? shift.getMaxDistanceKm().doubleValue()
                : MAX_DISTANCE_KM;

        // 1. Chạy Kênh Nhóm (Group Channel) trước nếu ca còn cần >= 2 người (1
        // Orchestrator, tránh gửi trùng Leader)
        int createdCount = 0;
        Set<UUID> groupInvitedLeaderIds = Collections.emptySet();
        if (needed >= 2) {
            GroupDispatchResult groupResult = dispatchGroupsForShiftInternal(shift, false, maxAllowedDistanceKm);
            createdCount += groupResult.createdCount();
            groupInvitedLeaderIds = groupResult.invitedLeaderWorkerIds();
        }

        // 2. Chỉ lấy danh sách Worker đang Online (tuyệt đối không fallback full-table
        // scan Worker offline)
        List<Worker> onlineWorkers = workerRepository.findByIsOnlineTrue();
        if (onlineWorkers == null || onlineWorkers.isEmpty()) {
            log.info("Kênh cá nhân ca {}: hiện không có Worker nào đang Online (kênh nhóm đã gửi {}).",
                    shiftId, createdCount);
            return createdCount;
        }

        BatchWorkerContextData batchCtx = preloadBatchWorkerContext(shift, onlineWorkers);
        List<CandidateMatch> matchedCandidates = new ArrayList<>();

        for (Worker worker : onlineWorkers) {
            if (groupInvitedLeaderIds.contains(worker.getWorkerId())) {
                continue;
            }
            if (!passHardFilter(worker, shift, WorkerShiftEligibilityService.MatchingChannel.MATCHING_DISPATCH,
                    batchCtx)) {
                continue;
            }
            if (!isValidCoordinate(worker.getBaseLat(), worker.getBaseLng())) {
                log.debug("Loại trừ worker {}: thiếu tọa độ GPS hợp lệ (lat={}, lng={}).",
                        worker.getWorkerId(), worker.getBaseLat(), worker.getBaseLng());
                continue;
            }
            double distanceKm = calculateDistance(targetLat, targetLng, worker.getBaseLat(), worker.getBaseLng());
            if (!Double.isFinite(distanceKm)) {
                continue;
            }

            double workerMaxDist = (worker.getMaxDistanceKm() != null && worker.getMaxDistanceKm() > 0)
                    ? worker.getMaxDistanceKm()
                    : maxAllowedDistanceKm;
            double effectiveAllowedDistanceKm = Math.min(maxAllowedDistanceKm, workerMaxDist);

            if (distanceKm > effectiveAllowedDistanceKm) {
                continue;
            }

            CandidateMatch match = calculateSoftScore(worker, distanceKm, effectiveAllowedDistanceKm, shift, batchCtx);
            matchedCandidates.add(match);
        }

        createdCount += dispatchTopCandidates(
                shift,
                matchedCandidates,
                needed,
                false,
                Duration.ofHours(DEFAULT_TIMEOUT_HOURS),
                batchCtx);

        if (matchedCandidates.isEmpty() && createdCount == 0) {
            log.warn("Matching ca {}: KHÔNG TÌM THẤY ứng viên nào đạt điều kiện. "
                    + "Kiểm tra: worker đang online? kycStatus APPROVED? có GPS hợp lệ? requiredSkills khớp worker_skills? "
                    + "khung giờ rảnh trùng ca? minWage không vượt lương ca? blocklist? "
                    + "Tổng worker online đã xét: {}",
                    shiftId, onlineWorkers.size());
        }

        log.info(
                "Matching hoàn tất cho ca {}: Tìm thấy {} ứng viên cá nhân phù hợp, đã gửi tổng {} đề xuất (Proposals).",
                shiftId, matchedCandidates.size(), createdCount);
        return createdCount;
    }

    /**
     * Reverse-Matching: Khi Worker bật trạng thái Online (isOnline = true),
     * tự động quét các ca ACTIVE còn thiếu người và chưa hết hạn để gửi
     * DispatchProposal phù hợp.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int dispatchActiveShiftsForWorker(Worker worker) {
        if (worker == null) {
            return 0;
        }
        // Tải lại thực thể Worker trong transaction mới để tránh
        // LazyInitializationException hoặc rollback ngược transaction cha
        if (worker.getWorkerId() != null) {
            worker = workerRepository.findById(worker.getWorkerId()).orElse(worker);
        }
        if (!Boolean.TRUE.equals(worker.getIsOnline())
                || worker.getKycStatus() != com.cani.entity.enums.KycStatus.APPROVED
                || worker.getUser() == null || worker.getUser().getStatus() != UserStatus.ACTIVE) {
            return 0;
        }
        if (!isValidCoordinate(worker.getBaseLat(), worker.getBaseLng())) {
            log.info("Bỏ qua reverse-matching cho worker {}: thiếu tọa độ GPS hợp lệ.", worker.getWorkerId());
            return 0;
        }
        Instant now = Instant.now();
        List<Shift> activeShifts = shiftRepository.findNearbyCandidateShifts(now);
        if (activeShifts == null || activeShifts.isEmpty()) {
            activeShifts = shiftRepository.findByStatus(ShiftStatus.ACTIVE);
        }
        if (activeShifts == null || activeShifts.isEmpty()) {
            return 0;
        }
        int createdCount = 0;

        for (Shift shift : activeShifts) {
            if (!isDispatchAllowedForEvent(shift)) {
                continue;
            }
            if (shift.getEndTime() != null && now.isAfter(shift.getEndTime())) {
                continue;
            }
            int needed = shift.getRemainingWorkers() != null ? shift.getRemainingWorkers() : shift.getRequiredWorkers();
            if (needed <= 0) {
                continue;
            }
            boolean isEmergencyShift = Boolean.TRUE.equals(shift.getEmergency());
            WorkerShiftEligibilityService.MatchingChannel channel = isEmergencyShift
                    ? WorkerShiftEligibilityService.MatchingChannel.EMERGENCY_DISPATCH
                    : WorkerShiftEligibilityService.MatchingChannel.REVERSE_MATCHING;
            if (!passHardFilter(worker, shift, channel)) {
                continue;
            }
            Double targetLat = shift.getLocationLat() != null ? shift.getLocationLat()
                    : (shift.getEvent() != null ? shift.getEvent().getVenueLat() : null);
            Double targetLng = shift.getLocationLng() != null ? shift.getLocationLng()
                    : (shift.getEvent() != null ? shift.getEvent().getVenueLng() : null);
            if (!isValidCoordinate(targetLat, targetLng)) {
                continue;
            }
            double distanceKm = calculateDistance(targetLat, targetLng, worker.getBaseLat(), worker.getBaseLng());
            if (!Double.isFinite(distanceKm)) {
                continue;
            }
            double effectiveAllowedDistanceKm;
            if (isEmergencyShift) {
                effectiveAllowedDistanceKm = getStaffingPolicy()
                        .resolveEffectiveEmergencyRadiusKm(shift.getEmergencyRadiusKm());
            } else {
                double maxAllowedDistanceKm = (shift.getMaxDistanceKm() != null
                        && shift.getMaxDistanceKm().doubleValue() > 0)
                                ? shift.getMaxDistanceKm().doubleValue()
                                : MAX_DISTANCE_KM;
                double workerMaxDist = (worker.getMaxDistanceKm() != null && worker.getMaxDistanceKm() > 0)
                        ? worker.getMaxDistanceKm()
                        : maxAllowedDistanceKm;
                effectiveAllowedDistanceKm = Math.min(maxAllowedDistanceKm, workerMaxDist);
            }
            if (distanceKm > effectiveAllowedDistanceKm) {
                continue;
            }
            if (hasExistingProposalOrAssignment(shift.getShiftId(), worker.getWorkerId())) {
                continue;
            }

            Instant expiresAt = isEmergencyShift
                    ? now.plus(Duration.ofMinutes(30))
                    : now.plus(Duration.ofHours(DEFAULT_TIMEOUT_HOURS));
            CandidateMatch match = calculateSoftScore(worker, distanceKm, effectiveAllowedDistanceKm, shift);
            DispatchProposal proposal = DispatchProposal.builder()
                    .shift(shift)
                    .worker(worker)
                    .matchScore(BigDecimal.valueOf(match.getFinalScore()).setScale(2, RoundingMode.HALF_UP))
                    .scoreBreakdown(match.getScoreBreakdownJson())
                    .status(ProposalStatus.PENDING)
                    .expiresAt(expiresAt)
                    .build();

            DispatchProposal savedProposal = dispatchProposalRepository.save(proposal);
            createdCount++;

            if (notificationService != null && worker.getUser() != null && worker.getUser().getUserId() != null) {
                try {
                    String eventName = shift.getEvent() != null ? shift.getEvent().getName() : "Sự kiện CANi";
                    String notifTitle = isEmergencyShift
                            ? "🚨 [GẤP] Lời mời nhận ca làm khẩn cấp: " + shift.getJobType()
                            : "Đề xuất ca làm mới: " + shift.getJobType();
                    String notifType = isEmergencyShift ? "EMERGENCY_PROPOSAL" : "NEW_PROPOSAL";
                    notificationService.createAndSend(
                            worker.getUser().getUserId(),
                            notifTitle,
                            "Bạn vừa nhận được lời mời làm việc tại \"" + eventName + "\" với mức thù lao "
                                    + shift.getHourlyWage() + " đ/giờ.",
                            NotificationType.PROPOSAL,
                            "PROPOSAL",
                            savedProposal != null && savedProposal.getProposalId() != null
                                    ? savedProposal.getProposalId()
                                    : shift.getShiftId(),
                            Map.of("shiftId", shift.getShiftId().toString(), "type", notifType));
                } catch (Exception ex) {
                    log.warn("Không thể gửi thông báo FCM reverse-matching: {}", ex.getMessage());
                }
            }
        }
        if (createdCount > 0) {
            log.info("Reverse-matching khi Worker {} online: đã tạo {} DispatchProposal mới.", worker.getWorkerId(),
                    createdCount);
        }
        return createdCount;
    }

    /**
     * Dọn proposal PENDING đã hết hạn (expiresAt) -> EXPIRED.
     * Chạy định kỳ 5 phút, không re-dispatch (EO publish lại nếu cần).
     */
    @Scheduled(cron = "0 */5 * * * *")
    @Transactional
    public void expireStalePendingProposals() {
        Instant now = Instant.now();
        // Time rule: bounded DB query, không quét cả bảng PENDING.
        List<DispatchProposal> stale = new ArrayList<>(
                dispatchProposalRepository.findByStatusAndExpiresAtBefore(ProposalStatus.PENDING, now));
        // Orphan rule: group PENDING trong 24h, leader hiện tại khác worker đã lưu
        // (batch load groups).
        List<DispatchProposal> groupRecent = dispatchProposalRepository
                .findByStatusAndGroupIdIsNotNullAndCreatedAtAfter(
                        ProposalStatus.PENDING, now.minus(Duration.ofHours(24)));
        Map<UUID, WorkerGroup> groups = workerGroupRepository
                .findAllById(groupRecent.stream().map(DispatchProposal::getGroupId).distinct().toList())
                .stream().collect(Collectors.toMap(WorkerGroup::getGroupId, g -> g));
        stale.addAll(groupRecent.stream()
                .filter(p -> p.getExpiresAt() == null || !p.getExpiresAt().isBefore(now))
                .filter(p -> p.getWorker() != null)
                .filter(p -> {
                    WorkerGroup group = groups.get(p.getGroupId());
                    return group != null
                            && (!p.getWorker().getWorkerId().equals(group.getLeaderWorkerId())
                                    || !Boolean.TRUE.equals(group.getIsActive()));
                })
                .toList());
        if (stale.isEmpty()) {
            return;
        }
        Set<UUID> expiredEmergencyShiftIds = stale.stream()
                .map(DispatchProposal::getShift)
                .filter(Objects::nonNull)
                .filter(s -> Boolean.TRUE.equals(s.getEmergency()))
                .map(Shift::getShiftId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        stale.forEach(p -> p.setStatus(ProposalStatus.EXPIRED));
        dispatchProposalRepository.saveAll(stale);
        log.info("Đã chuyển {} proposal PENDING hết hạn/đội trưởng đã thay đổi/nhóm ngừng hoạt động sang EXPIRED.",
                stale.size());

        // Khi proposal khẩn cấp 30 phút vừa hết hạn mà ca vẫn thiếu người & còn đủ giờ
        // -> quét tự động 1 lượt thay thế
        for (UUID emergencyShiftId : expiredEmergencyShiftIds) {
            try {
                Shift shift = shiftRepository.findById(emergencyShiftId).orElse(null);
                if (shift != null && getStaffingPolicy().evaluateRedispatchEligibility(shift, now).canRedispatch()) {
                    triggerEmergencyDispatchForSystem(emergencyShiftId, shift.getEmergencyRadiusKm());
                }
            } catch (Exception ex) {
                log.warn("Không thể tự động quét lại ca khẩn cấp {} sau khi proposal hết hạn: {}",
                        emergencyShiftId, ex.getMessage());
            }
        }
    }

    /**
     * Hard Filter: Loại bỏ các ứng viên không đạt tiêu chuẩn tối thiểu
     */
    private boolean passHardFilter(Worker worker, Shift shift) {
        return passHardFilter(worker, shift, WorkerShiftEligibilityService.MatchingChannel.MATCHING_DISPATCH, null);
    }

    private boolean passHardFilter(Worker worker, Shift shift, WorkerShiftEligibilityService.MatchingChannel channel) {
        return passHardFilter(worker, shift, channel, null);
    }

    private boolean passHardFilter(
            Worker worker,
            Shift shift,
            WorkerShiftEligibilityService.MatchingChannel channel,
            BatchWorkerContextData batchCtx) {
        return getEligibilityService().evaluate(
                worker,
                shift,
                channel,
                null,
                false,
                batchCtx != null ? batchCtx.forWorker(worker) : null).eligible();
    }

    /**
     * Kiểm tra ca làm có nằm trong lịch rảnh cố định hàng tuần của Worker hay
     * không.
     * Dùng cho kênh Group và kiểm tra tính tương thích ngược.
     */
    private boolean isShiftCoveredByAvailability(Worker worker, Shift shift) {
        if (workerAvailabilityRepository == null || shift.getStartTime() == null || shift.getEndTime() == null) {
            return true;
        }
        List<WorkerAvailability> slots = workerAvailabilityRepository
                .findByWorker_WorkerIdOrderByDayOfWeekAscStartTimeAsc(worker.getWorkerId());
        return isShiftCoveredByAvailabilitySlots(slots, shift);
    }

    private boolean isShiftCoveredByAvailabilitySlots(List<WorkerAvailability> slots, Shift shift) {
        if (shift.getStartTime() == null || shift.getEndTime() == null) {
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

        // Day of week mapping chuẩn CANi: 0=Chủ Nhật, 1=Thứ Hai, ..., 6=Thứ Bảy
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

            // Trường hợp 1: Slot trong cùng 1 ngày (ví dụ 08:00 -> 17:00 hoặc 18:00 ->
            // 23:00)
            if (!slotEnd.isBefore(slotStart)) {
                if (shiftStart.toLocalDate().equals(shiftEnd.toLocalDate())) {
                    if (!shiftStartTime.isBefore(slotStart) && !shiftEndTime.isAfter(slotEnd)) {
                        return true;
                    }
                }
            } else {
                // Trường hợp 2: Slot làm việc qua đêm (ví dụ 22:00 -> 06:00 hôm sau)
                if (!shiftStartTime.isBefore(slotStart) || !shiftEndTime.isAfter(slotEnd)) {
                    return true;
                }
            }
        }

        return false;
    }

    /**
     * Soft Ranking Score: Tính điểm xếp hạng ứng viên dựa trên 4 thành phần + Điểm
     * thưởng
     */
    private CandidateMatch calculateSoftScore(Worker worker, double distanceKm, double maxAllowedDistanceKm,
            Shift shift) {
        return calculateSoftScore(worker, distanceKm, maxAllowedDistanceKm, shift, null);
    }

    private CandidateMatch calculateSoftScore(Worker worker, double distanceKm, double maxAllowedDistanceKm,
            Shift shift, BatchWorkerContextData batchCtx) {
        double effectiveMaxDist = (Double.isFinite(maxAllowedDistanceKm) && maxAllowedDistanceKm > 0)
                ? maxAllowedDistanceKm
                : MAX_DISTANCE_KM;
        double safeDistanceKm = Double.isFinite(distanceKm) ? Math.max(0.0, distanceKm) : effectiveMaxDist;

        // 1. Distance Score: 100 - (distance / maxAllowedDistanceKm) * 100 (Trọng số
        // 0.4)
        double distanceScore = clamp(100.0 - (safeDistanceKm / effectiveMaxDist) * 100.0, 0.0, 100.0);

        // 2. Rating Score: Nếu Worker chưa có rating history (ratingCount <= 0), dùng
        // mức trung tính (3.5/5.0 = 70 điểm)
        DispatchScoringConfig cfg = batchCtx != null ? batchCtx.scoringConfig() : null;
        double neutralRating = cfg != null
                ? cfg.neutralRating()
                : clamp(getConfigDouble("matching.neutral_unrated_rating", DEFAULT_NEUTRAL_RATING), 0.0, 5.0);
        boolean hasRatingHistory = worker.getRatingCount() != null && worker.getRatingCount() > 0
                && worker.getRatingAvg() != null;
        double rating = hasRatingHistory ? clamp(worker.getRatingAvg().doubleValue(), 0.0, 5.0) : neutralRating;
        double ratingScore = clamp((rating / 5.0) * 100.0, 0.0, 100.0);

        // 3. Experience Score: (completed_shifts / 10) * 100 (Trọng số 0.2)
        int completedShifts = worker.getTotalShiftsCompleted() != null ? Math.max(0, worker.getTotalShiftsCompleted())
                : 0;
        double expScore = clamp((completedShifts / 10.0) * 100.0, 0.0, 100.0);

        // 4. Reliability Score: Trọng số 0.1
        double rsScore = worker.getReliabilityScore() != null ? clamp(worker.getReliabilityScore(), 0.0, 100.0) : 60.0;

        // Bonus: Người mới hoặc nghỉ lâu thực tế (UC-60, UC-61: Fairness Boost)
        double newWorkerBoostConfig = cfg != null
                ? cfg.newWorkerBoost()
                : Math.max(0.0, getConfigDouble("fairness.new_worker_boost", 10.0));
        double idleWorkerBoostConfig = cfg != null
                ? cfg.idleWorkerBoost()
                : Math.max(0.0, getConfigDouble("fairness.idle_worker_boost", 10.0));

        double newWorkerBonus = (completedShifts < 3) ? newWorkerBoostConfig : 0.0;
        double idleBonus = isEligibleForIdleBoost(worker, completedShifts, batchCtx) ? idleWorkerBoostConfig : 0.0;

        // SkillFitBonus V3 = 6 * RequiredQuality + 4 * PreferredFit (tổng tối đa 10.0)
        WorkerShiftEligibilityService.SkillFitResult skillFit;
        if (batchCtx != null && batchCtx.skillsByWorkerId() != null) {
            List<WorkerSkill> wSkills = worker.getWorkerId() != null
                    ? batchCtx.skillsByWorkerId().getOrDefault(worker.getWorkerId(), Collections.emptyList())
                    : Collections.emptyList();
            List<ShiftSkillRequirement> preloadedReqs = (batchCtx.skillReqsByShiftId() != null && shift != null
                    && shift.getShiftId() != null)
                            ? batchCtx.skillReqsByShiftId().getOrDefault(shift.getShiftId(), Collections.emptyList())
                            : null;
            skillFit = getEligibilityService().evaluateSkillFit(
                    worker, shift, wSkills, preloadedReqs, batchCtx.skillNamesById());
        } else {
            skillFit = getEligibilityService().evaluateSkillFit(worker, shift);
        }
        double requiredSkillQuality = skillFit.requiredQuality();
        double preferredSkillFit = skillFit.preferredFit();
        double skillFitBonus = skillFit.skillFitBonus();
        String matchedSkillIdsJson = skillFit.matchedSkillIds().stream()
                .map(id -> "\"" + id + "\"")
                .collect(Collectors.joining(",", "[", "]"));

        double baseScore = (0.4 * distanceScore) + (0.3 * ratingScore) + (0.2 * expScore) + (0.1 * rsScore);
        double rawFinalScore = baseScore + newWorkerBonus + idleBonus + skillFitBonus;
        double finalScore = Double.isFinite(rawFinalScore) ? rawFinalScore : 0.0;

        String breakdownJson = String.format(
                Locale.US,
                "{\"algorithmVersion\":\"v3.0\",\"distanceKm\":%.2f,\"baseScore\":%.2f,\"distScore\":%.1f,\"ratingScore\":%.1f,\"expScore\":%.1f,\"rsScore\":%.1f,\"newWorkerBonus\":%.1f,\"idleBonus\":%.1f,\"requiredSkillQuality\":%.2f,\"preferredSkillFit\":%.2f,\"skillFitBonus\":%.2f,\"skillBonus\":%.2f,\"finalScore\":%.2f,\"matchedSkillIds\":%s}",
                safeDistanceKm, baseScore, distanceScore, ratingScore, expScore, rsScore,
                newWorkerBonus, idleBonus, requiredSkillQuality, preferredSkillFit, skillFitBonus, skillFitBonus,
                finalScore, matchedSkillIdsJson);

        return CandidateMatch.builder()
                .worker(worker)
                .distanceKm(safeDistanceKm)
                .finalScore(finalScore)
                .scoreBreakdownJson(breakdownJson)
                .build();
    }

    private boolean isEligibleForIdleBoost(Worker worker, int completedShifts, BatchWorkerContextData batchCtx) {
        if (completedShifts < 3 || !Boolean.TRUE.equals(worker.getIsOnline()) || worker.getWorkerId() == null) {
            return false;
        }
        DispatchScoringConfig cfg = batchCtx != null ? batchCtx.scoringConfig() : null;
        int idleDays = cfg != null
                ? cfg.idleDaysThreshold()
                : (int) Math.max(1.0, getConfigDouble("fairness.idle_days_threshold", DEFAULT_IDLE_DAYS_THRESHOLD));
        Instant idleCutoff = Instant.now().minus(Duration.ofDays(idleDays));
        if (batchCtx != null && batchCtx.lastActivityByWorkerId() != null) {
            Instant lastActivity = batchCtx.lastActivityByWorkerId().get(worker.getWorkerId());
            if (lastActivity != null) {
                return lastActivity.isBefore(idleCutoff);
            }
            return worker.getUpdatedAt() != null && worker.getUpdatedAt().isBefore(idleCutoff);
        }
        List<ShiftAssignment> history = shiftAssignmentRepository
                .findByWorker_WorkerIdOrderByCreatedAtDesc(worker.getWorkerId());
        if (history != null && !history.isEmpty()) {
            ShiftAssignment latest = history.get(0);
            Instant lastActivity = (latest.getShift() != null && latest.getShift().getEndTime() != null)
                    ? latest.getShift().getEndTime()
                    : latest.getCreatedAt();
            return lastActivity != null && lastActivity.isBefore(idleCutoff);
        }
        return worker.getUpdatedAt() != null && worker.getUpdatedAt().isBefore(idleCutoff);
    }

    /**
     * UC-59: Kích hoạt điều phối khẩn cấp thủ công (EO bấm trước giờ bắt đầu hoặc
     * trong ca khi còn >= 30 phút)
     */
    @Transactional
    public int triggerEmergencyDispatch(UUID shiftId, Double customRadiusKm) {
        Shift shift = shiftRepository.findByIdForUpdate(shiftId)
                .orElseGet(() -> shiftRepository.findById(shiftId)
                        .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy ca làm việc ID: " + shiftId)));

        ShiftStaffingPolicy policy = getStaffingPolicy();
        Instant now = Instant.now();

        if (!isDispatchAllowedForEvent(shift)) {
            log.warn("Từ chối Emergency Dispatch: Sự kiện của ca {} đang ở chế độ INVITE hoặc không hợp lệ.", shiftId);
            return 0;
        }

        ShiftStatus effectiveStatus = policy.resolveEffectiveShiftStatus(shift, now);
        if ((effectiveStatus != ShiftStatus.ACTIVE && effectiveStatus != ShiftStatus.IN_PROGRESS)
                || (shift.getEndTime() != null && !now.isBefore(shift.getEndTime()))) {
            log.warn(
                    "Không thể kích hoạt Emergency Dispatch thủ công: Ca làm việc {} không ở trạng thái ACTIVE/IN_PROGRESS hợp lệ (status={}, effective={}, endTime={})",
                    shiftId, shift.getStatus(), effectiveStatus, shift.getEndTime());
            return 0;
        }

        boolean inProgressWindow = effectiveStatus == ShiftStatus.IN_PROGRESS
                || (shift.getStartTime() != null && !now.isBefore(shift.getStartTime()));
        if (inProgressWindow && !policy.hasEnoughRemainingTimeForInProgressEmergency(shift, now)) {
            log.warn(
                    "Không thể kích hoạt Emergency Dispatch thủ công: Ca làm việc {} đã vào giờ và không còn đủ 30 phút (endTime={})",
                    shiftId, shift.getEndTime());
            return 0;
        }

        int needed = Math.max(0, policy.resolveRequiredWorkers(shift) - policy.resolveConfirmedWorkersCount(shift));
        if (needed <= 0) {
            return 0;
        }

        if (effectiveStatus == ShiftStatus.IN_PROGRESS
                && (shift.getStatus() == ShiftStatus.ACTIVE || shift.getStatus() == ShiftStatus.FULLY_STAFFED)) {
            shift.setStatus(ShiftStatus.IN_PROGRESS);
        }

        return executeEmergencyDispatch(shift, policy, customRadiusKm, needed);
    }

    /**
     * UC-59 / UC-88: Kích hoạt điều phối khẩn cấp tự động từ hệ thống (No-show hoặc
     * Worker tự hủy làm thiếu người).
     * Cho phép sau giờ bắt đầu ca nếu vẫn còn đủ thời gian làm việc (>= 30 phút),
     * nhưng dừng khi ca kết thúc hoặc bị hủy.
     */
    @Transactional
    public int triggerEmergencyDispatchForSystem(UUID shiftId, Double customRadiusKm) {
        Shift shift = shiftRepository.findByIdForUpdate(shiftId)
                .orElseGet(() -> shiftRepository.findById(shiftId)
                        .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy ca làm việc ID: " + shiftId)));

        ShiftStaffingPolicy policy = getStaffingPolicy();
        Instant now = Instant.now();

        ShiftStaffingPolicy.AutoEmergencyEligibility autoEligibility = policy.evaluateAutoEmergencyEligibility(shift,
                now);
        if (!autoEligibility.eligible()) {
            log.info("Bỏ qua Auto Emergency Dispatch cho ca {}: {}", shiftId, autoEligibility.blockReason());
            return 0;
        }

        if (autoEligibility.effectiveStatus() == ShiftStatus.IN_PROGRESS
                && (shift.getStatus() == ShiftStatus.ACTIVE || shift.getStatus() == ShiftStatus.FULLY_STAFFED)) {
            shift.setStatus(ShiftStatus.IN_PROGRESS);
        }

        return executeEmergencyDispatch(shift, policy, customRadiusKm, autoEligibility.missingWorkers());
    }

    private int executeEmergencyDispatch(Shift shift, ShiftStaffingPolicy policy, Double customRadiusKm, int needed) {
        UUID shiftId = shift.getShiftId();

        Double targetLat = shift.getLocationLat() != null ? shift.getLocationLat()
                : (shift.getEvent() != null ? shift.getEvent().getVenueLat() : null);
        Double targetLng = shift.getLocationLng() != null ? shift.getLocationLng()
                : (shift.getEvent() != null ? shift.getEvent().getVenueLng() : null);
        if (!isValidCoordinate(targetLat, targetLng)) {
            log.warn("Bỏ qua Emergency Dispatch ca {}: thiếu tọa độ GPS hợp lệ (lat={}, lng={}).", shiftId, targetLat,
                    targetLng);
            return 0;
        }

        Double resolvedRadiusInput = customRadiusKm != null ? customRadiusKm : shift.getEmergencyRadiusKm();
        double emergencyRadius = policy.resolveEffectiveEmergencyRadiusKm(resolvedRadiusInput);

        boolean shiftDirty = false;
        if (!Boolean.TRUE.equals(shift.getEmergency())) {
            shift.setEmergency(true);
            shiftDirty = true;
        }
        if (shift.getEmergencyRadiusKm() == null
                || Double.compare(shift.getEmergencyRadiusKm(), emergencyRadius) != 0) {
            shift.setEmergencyRadiusKm(emergencyRadius);
            shiftDirty = true;
        }
        shift.setEmergencyTriggeredAt(Instant.now());
        shiftDirty = true;
        if (shift.getStatus() == ShiftStatus.IN_PROGRESS || shiftDirty) {
            shiftRepository.save(shift);
        }

        log.info("KÍCH HOẠT EMERGENCY DISPATCH cho ca {}: Bán kính mở rộng {} km (Capped max {}km)", shiftId,
                emergencyRadius, (int) ShiftStaffingPolicy.MAX_EMERGENCY_RADIUS_KM);

        int createdCount = 0;
        Set<UUID> groupInvitedLeaderIds = Collections.emptySet();
        if (needed >= 2) {
            GroupDispatchResult groupResult = dispatchGroupsForShiftInternal(shift, true, emergencyRadius);
            createdCount += groupResult.createdCount();
            groupInvitedLeaderIds = groupResult.invitedLeaderWorkerIds();
        }

        List<Worker> onlineWorkers = workerRepository.findByIsOnlineTrue();
        if (onlineWorkers == null || onlineWorkers.isEmpty()) {
            log.info("Emergency Dispatch ca {}: không có Worker cá nhân nào đang Online (kênh nhóm đã gửi {}).",
                    shiftId, createdCount);
            return createdCount;
        }

        BatchWorkerContextData batchCtx = preloadBatchWorkerContext(shift, onlineWorkers);
        List<CandidateMatch> matchedCandidates = new ArrayList<>();
        for (Worker worker : onlineWorkers) {
            if (groupInvitedLeaderIds.contains(worker.getWorkerId())) {
                continue;
            }
            if (!passHardFilter(worker, shift, WorkerShiftEligibilityService.MatchingChannel.EMERGENCY_DISPATCH,
                    batchCtx)) {
                continue;
            }
            if (!isValidCoordinate(worker.getBaseLat(), worker.getBaseLng())) {
                log.debug("Emergency Dispatch loại worker {}: thiếu tọa độ GPS hợp lệ.", worker.getWorkerId());
                continue;
            }
            double distanceKm = calculateDistance(targetLat, targetLng, worker.getBaseLat(), worker.getBaseLng());
            if (!Double.isFinite(distanceKm) || distanceKm > emergencyRadius) {
                continue;
            }
            CandidateMatch match = calculateSoftScore(worker, distanceKm, emergencyRadius, shift, batchCtx);
            matchedCandidates.add(match);
        }

        createdCount += dispatchTopCandidates(
                shift,
                matchedCandidates,
                needed,
                true,
                Duration.ofMinutes(30),
                batchCtx);

        log.info("Emergency Dispatch hoàn tất: Đã gửi tổng {} đề xuất khẩn cấp cho ca {}", createdCount, shiftId);
        return createdCount;
    }

    private BatchWorkerContextData preloadBatchWorkerContext(Shift shift, List<Worker> workers) {
        UUID shiftId = shift != null ? shift.getShiftId() : null;
        List<UUID> workerIds = workers.stream()
                .map(Worker::getWorkerId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        boolean allowUnitFallback = workers.size() <= 2;

        // 1. Shift skill requirements & names (1-2 queries total)
        Map<UUID, List<ShiftSkillRequirement>> skillReqsByShiftId = null;
        Map<UUID, String> skillNamesById = new HashMap<>();
        if (shift != null && shiftId != null && shiftSkillRequirementRepository != null) {
            List<ShiftSkillRequirement> reqs = shiftSkillRequirementRepository.findByShiftIdWithSkill(shiftId);
            skillReqsByShiftId = new HashMap<>();
            skillReqsByShiftId.put(shiftId, reqs != null ? reqs : Collections.emptyList());
            if (reqs != null) {
                for (ShiftSkillRequirement r : reqs) {
                    if (r.getSkill() != null && r.getSkill().getSkillId() != null) {
                        skillNamesById.put(r.getSkill().getSkillId(), r.getSkill().getName());
                    }
                }
            }
        }
        if (shift != null && shift.getRequiredSkills() != null && shift.getRequiredSkills().length > 0
                && skillRepository != null) {
            List<UUID> missingSkillIds = Arrays.stream(shift.getRequiredSkills())
                    .filter(Objects::nonNull)
                    .filter(id -> !skillNamesById.containsKey(id))
                    .distinct()
                    .toList();
            if (!missingSkillIds.isEmpty()) {
                List<Skill> skills = skillRepository.findAllById(missingSkillIds);
                if (skills != null) {
                    for (Skill sk : skills) {
                        if (sk.getSkillId() != null) {
                            skillNamesById.put(sk.getSkillId(), sk.getName());
                        }
                    }
                }
            }
        }

        // 2. Mutually blocked user IDs with EO (1 query total)
        UUID eoUserId = (shift != null && shift.getEvent() != null && shift.getEvent().getEventOrganizer() != null
                && shift.getEvent().getEventOrganizer().getUser() != null)
                        ? shift.getEvent().getEventOrganizer().getUser().getUserId()
                        : null;
        Set<UUID> blockedUserIdsWithEo = null;
        if (eoUserId != null && blockListService != null) {
            Set<UUID> blocked = blockListService.getMutuallyBlockedUserIds(eoUserId);
            if (blocked != null && (!blocked.isEmpty() || !allowUnitFallback)) {
                blockedUserIdsWithEo = blocked;
            }
        }

        // 3. Batch WorkerSkills (1 query total)
        Map<UUID, List<WorkerSkill>> skillsByWorkerId = null;
        if (!workerIds.isEmpty() && workerSkillRepository != null) {
            List<WorkerSkill> batchSkills = workerSkillRepository.findByWorker_WorkerIdIn(workerIds);
            if (batchSkills != null && (!batchSkills.isEmpty() || !allowUnitFallback)) {
                skillsByWorkerId = batchSkills.stream()
                        .filter(ws -> ws.getWorker() != null && ws.getWorker().getWorkerId() != null)
                        .collect(Collectors.groupingBy(ws -> ws.getWorker().getWorkerId()));
            }
        }

        // 4. Batch WorkerAvailability (1 query total)
        Map<UUID, List<WorkerAvailability>> availabilityByWorkerId = null;
        if (!workerIds.isEmpty() && workerAvailabilityRepository != null) {
            List<WorkerAvailability> batchAvail = workerAvailabilityRepository
                    .findByWorker_WorkerIdInOrderByDayOfWeekAscStartTimeAsc(workerIds);
            if (batchAvail != null && (!batchAvail.isEmpty() || !allowUnitFallback)) {
                availabilityByWorkerId = batchAvail.stream()
                        .filter(wa -> wa.getWorker() != null && wa.getWorker().getWorkerId() != null)
                        .collect(Collectors.groupingBy(wa -> wa.getWorker().getWorkerId()));
            }
        }

        // 5. Batch conflicting ShiftAssignments (1 query total)
        Map<UUID, List<ShiftAssignment>> conflictsByWorkerId = null;
        if (!workerIds.isEmpty() && shiftAssignmentRepository != null && shift != null
                && shift.getStartTime() != null && shift.getEndTime() != null) {
            List<AssignmentStatus> activeStatuses = List.of(
                    AssignmentStatus.CONFIRMED,
                    AssignmentStatus.CHECKED_IN,
                    AssignmentStatus.PENDING);
            List<ShiftAssignment> batchConflicts = shiftAssignmentRepository.findConflictingAssignmentsForWorkers(
                    workerIds, shift.getStartTime(), shift.getEndTime(), activeStatuses);
            if (batchConflicts != null && (!batchConflicts.isEmpty() || !allowUnitFallback)) {
                conflictsByWorkerId = batchConflicts.stream()
                        .filter(sa -> sa.getWorker() != null && sa.getWorker().getWorkerId() != null)
                        .collect(Collectors.groupingBy(sa -> sa.getWorker().getWorkerId()));
            }
        }

        // 6. Batch last activity for Idle Boost (1 query total)
        Map<UUID, Instant> lastActivityByWorkerId = null;
        if (!workerIds.isEmpty() && shiftAssignmentRepository != null) {
            List<ShiftAssignmentRepository.WorkerLastActivityProjection> batchActivity = shiftAssignmentRepository
                    .findLastActivityByWorkerIds(workerIds);
            if (batchActivity != null && (!batchActivity.isEmpty() || !allowUnitFallback)) {
                lastActivityByWorkerId = new HashMap<>();
                for (ShiftAssignmentRepository.WorkerLastActivityProjection row : batchActivity) {
                    if (row.getWorkerId() != null && row.getLastActivity() != null) {
                        lastActivityByWorkerId.put(row.getWorkerId(), row.getLastActivity());
                    }
                }
            }
        }

        // 7. Batch existing active proposals & assignments for this shift (2 queries
        // total)
        Set<UUID> existingWorkerIds = null;
        if (shiftId != null && dispatchProposalRepository != null && shiftAssignmentRepository != null) {
            List<UUID> propWorkers = dispatchProposalRepository.findWorkerIdsByShiftIdAndStatusIn(
                    shiftId, ACTIVE_PROPOSAL_STATUSES);
            List<ShiftAssignment> existingAssigns = shiftAssignmentRepository.findByShift_ShiftId(shiftId);
            boolean hasBatchResults = (propWorkers != null && !propWorkers.isEmpty())
                    || (existingAssigns != null && !existingAssigns.isEmpty());
            if (hasBatchResults || !allowUnitFallback) {
                existingWorkerIds = new HashSet<>();
                if (propWorkers != null)
                    existingWorkerIds.addAll(propWorkers);
                if (existingAssigns != null) {
                    existingAssigns.stream()
                            .filter(sa -> sa.getWorker() != null && sa.getWorker().getWorkerId() != null)
                            .map(sa -> sa.getWorker().getWorkerId())
                            .forEach(existingWorkerIds::add);
                }
            }
        }

        // 8. Cache system_configs once per dispatch call (instead of 4 * N)
        DispatchScoringConfig scoringConfig = new DispatchScoringConfig(
                clamp(getConfigDouble("matching.neutral_unrated_rating", DEFAULT_NEUTRAL_RATING), 0.0, 5.0),
                Math.max(0.0, getConfigDouble("fairness.new_worker_boost", 10.0)),
                Math.max(0.0, getConfigDouble("fairness.idle_worker_boost", 10.0)),
                (int) Math.max(1.0, getConfigDouble("fairness.idle_days_threshold", DEFAULT_IDLE_DAYS_THRESHOLD)));

        return new BatchWorkerContextData(
                skillReqsByShiftId,
                skillNamesById,
                blockedUserIdsWithEo,
                eoUserId,
                skillsByWorkerId,
                availabilityByWorkerId,
                conflictsByWorkerId,
                lastActivityByWorkerId,
                existingWorkerIds,
                scoringConfig);
    }

    private int dispatchTopCandidates(
            Shift shift,
            List<CandidateMatch> matchedCandidates,
            int needed,
            boolean emergency,
            Duration ttl,
            BatchWorkerContextData batchCtx) {
        UUID shiftId = shift.getShiftId();
        matchedCandidates.sort(Comparator.comparingDouble(CandidateMatch::getFinalScore).reversed()
                .thenComparingDouble(CandidateMatch::getDistanceKm));

        // Loại ứng viên đã có Proposal PENDING/ACCEPTED hoặc Assignment trước khi lấy
        // Top N
        Set<UUID> existingWorkerIds = batchCtx != null ? batchCtx.existingProposalOrAssignmentWorkerIds() : null;
        List<CandidateMatch> eligibleCandidates = matchedCandidates.stream()
                .filter(candidate -> {
                    UUID wId = candidate.getWorker().getWorkerId();
                    if (existingWorkerIds != null) {
                        return !existingWorkerIds.contains(wId);
                    }
                    return !hasExistingProposalOrAssignment(shiftId, wId);
                })
                .toList();

        int targetDispatchCount;
        if (emergency) {
            int maxActiveEmergencyProposals = Math.max(needed * 3 + 5, needed);
            int existingPendingProposals = getStaffingPolicy().resolvePendingProposalCount(shift);
            targetDispatchCount = Math.max(0, maxActiveEmergencyProposals - existingPendingProposals);
        } else {
            targetDispatchCount = Math.max(needed * 2 + 3, needed);
        }
        List<CandidateMatch> topCandidates = targetDispatchCount > 0
                ? eligibleCandidates.stream().limit(targetDispatchCount).toList()
                : Collections.emptyList();

        int createdCount = 0;
        Instant expiresAt = Instant.now().plus(ttl);
        Set<UUID> dispatchedWorkerIds = new HashSet<>();

        for (CandidateMatch candidate : topCandidates) {
            if (!isShiftReadyForProposal(shift, emergency)) {
                log.info("Dừng dispatch sớm cho ca {}: ca không còn sẵn sàng hoặc đã đủ nhân sự.", shiftId);
                break;
            }
            Worker worker = candidate.getWorker();
            UUID wId = worker.getWorkerId();
            if (!dispatchedWorkerIds.add(wId)) {
                continue;
            }
            if (existingWorkerIds == null && hasExistingProposalOrAssignment(shiftId, wId)) {
                continue;
            }

            DispatchProposal proposal = DispatchProposal.builder()
                    .shift(shift)
                    .worker(worker)
                    .matchScore(BigDecimal.valueOf(candidate.getFinalScore()).setScale(2, RoundingMode.HALF_UP))
                    .scoreBreakdown(candidate.getScoreBreakdownJson())
                    .status(ProposalStatus.PENDING)
                    .expiresAt(expiresAt)
                    .build();

            DispatchProposal savedProposal = dispatchProposalRepository.save(proposal);
            createdCount++;

            if (notificationService != null && worker.getUser() != null && worker.getUser().getUserId() != null) {
                try {
                    String eventName = shift.getEvent() != null ? shift.getEvent().getName() : "Sự kiện CANi";
                    String title = emergency
                            ? "🚨 [GẤP] Lời mời nhận ca làm khẩn cấp: " + shift.getJobType()
                            : "Đề xuất ca làm mới: " + shift.getJobType();
                    String body = emergency
                            ? "Ca làm việc khẩn cấp tại \"" + eventName + "\" đang thiếu nhân sự! Thù lao "
                                    + shift.getHourlyWage() + " đ/giờ."
                            : "Bạn vừa nhận được lời mời làm việc tại \"" + eventName + "\" với mức thù lao "
                                    + shift.getHourlyWage() + " đ/giờ.";
                    String notifType = emergency ? "EMERGENCY_PROPOSAL" : "NEW_PROPOSAL";
                    notificationService.createAndSend(
                            worker.getUser().getUserId(),
                            title,
                            body,
                            NotificationType.PROPOSAL,
                            "PROPOSAL",
                            savedProposal != null && savedProposal.getProposalId() != null
                                    ? savedProposal.getProposalId()
                                    : shiftId,
                            Map.of("shiftId", shiftId.toString(), "type", notifType));
                } catch (Exception ex) {
                    log.warn("Không thể gửi thông báo FCM cho đề xuất ca làm: {}", ex.getMessage());
                }
            }
        }
        return createdCount;
    }

    private record GroupDispatchResult(int createdCount, Set<UUID> invitedLeaderWorkerIds) {
        static GroupDispatchResult empty() {
            return new GroupDispatchResult(0, Collections.emptySet());
        }
    }

    @Transactional
    public int dispatchGroupsForShift(UUID shiftId, boolean emergency) {
        return dispatchGroupsForShift(shiftId, emergency, null);
    }

    /**
     * Kênh Group Dispatch (Flexible Roster Squad):
     * Gửi 1 lời mời cho tối đa 5 đội (Group) có ít nhất minSize thành viên vượt
     * Hard Filter SSOT.
     * Proposal gán worker = leader nhóm; FCM gửi leader chọn k thành viên trong
     * [minSize, min(eligible, remaining)].
     */
    @Transactional
    public int dispatchGroupsForShift(UUID shiftId, boolean emergency, Double customRadiusKm) {
        Shift shift = shiftRepository.findById(shiftId).orElse(null);
        if (shift == null) {
            return 0;
        }
        return dispatchGroupsForShiftInternal(shift, emergency, customRadiusKm).createdCount();
    }

    private GroupDispatchResult dispatchGroupsForShiftInternal(Shift shift, boolean emergency, Double customRadiusKm) {
        if (shift == null || shift.getShiftId() == null) {
            return GroupDispatchResult.empty();
        }
        UUID shiftId = shift.getShiftId();
        ShiftStaffingPolicy policy = getStaffingPolicy();
        ShiftStatus effectiveStatus = policy.resolveEffectiveShiftStatus(shift, Instant.now());
        boolean statusAllowed = emergency
                ? (effectiveStatus == ShiftStatus.ACTIVE || effectiveStatus == ShiftStatus.IN_PROGRESS)
                : (effectiveStatus == ShiftStatus.ACTIVE);
        if (!statusAllowed) {
            return GroupDispatchResult.empty();
        }
        if (!isDispatchAllowedForEvent(shift)) {
            log.info("Bỏ qua group dispatch: Sự kiện của ca {} đang ở chế độ INVITE hoặc trạng thái không hợp lệ.",
                    shiftId);
            return GroupDispatchResult.empty();
        }
        int remaining = shift.getRemainingWorkers() != null
                ? Math.max(0, shift.getRemainingWorkers())
                : Math.max(0, policy.resolveRequiredWorkers(shift) - policy.resolveConfirmedWorkersCount(shift));
        if (remaining < 2) {
            log.info("Ca làm việc {} còn {} chỗ (< 2), bỏ qua kênh group dispatch.", shiftId, remaining);
            return GroupDispatchResult.empty();
        }

        if (workerGroupRepository == null || workerGroupMembershipRepository == null) {
            return GroupDispatchResult.empty();
        }

        Double targetLat = shift.getLocationLat() != null ? shift.getLocationLat()
                : (shift.getEvent() != null ? shift.getEvent().getVenueLat() : null);
        Double targetLng = shift.getLocationLng() != null ? shift.getLocationLng()
                : (shift.getEvent() != null ? shift.getEvent().getVenueLng() : null);
        if (!isValidCoordinate(targetLat, targetLng)) {
            log.warn("Bỏ qua group dispatch ca {}: thiếu tọa độ GPS hợp lệ (lat={}, lng={}).", shiftId, targetLat,
                    targetLng);
            return GroupDispatchResult.empty();
        }

        double effectiveMaxDist = resolveGroupEffectiveMaxDistanceKm(shift, emergency, customRadiusKm, policy);
        // Lọc không gian theo bounding box ngay ở DB (cộng thêm buffer 25km cho độ trải
        // rộng đội hình)
        double boundingRadiusKm = effectiveMaxDist + 25.0;
        double latDelta = boundingRadiusKm / 111.0;
        double cosLat = Math.max(0.1, Math.cos(Math.toRadians(targetLat)));
        double lngDelta = boundingRadiusKm / (111.0 * cosLat);
        double minLat = Math.max(-90.0, targetLat - latDelta);
        double maxLat = Math.min(90.0, targetLat + latDelta);
        double minLng = Math.max(-180.0, targetLng - lngDelta);
        double maxLng = Math.min(180.0, targetLng + lngDelta);

        Instant noShowCutoff = Instant.now().minus(Duration.ofMinutes(GROUP_NO_SHOW_COOLDOWN_MINUTES));
        List<WorkerGroup> candidateGroups = workerGroupRepository.findEligibleCandidateGroupsInBoundingBox(
                remaining, noShowCutoff, minLat, maxLat, minLng, maxLng);
        if (candidateGroups == null || candidateGroups.isEmpty()) {
            return GroupDispatchResult.empty();
        }

        List<UUID> candidateGroupIds = candidateGroups.stream().map(WorkerGroup::getGroupId).toList();

        // Batch tải lịch sử phản hồi đề xuất 14 ngày gần nhất để phát hiện & hạ ưu tiên
        // "đội ma" (Ghost-Group Decay)
        Map<UUID, List<ProposalStatus>> recentOutcomesByGroup = new HashMap<>();
        Instant ghostWindowSince = Instant.now().minus(Duration.ofDays(14));
        List<DispatchProposalRepository.GroupProposalOutcomeProjection> recentOutcomes = dispatchProposalRepository
                .findRecentGroupProposalOutcomes(
                        candidateGroupIds,
                        AssignmentSource.GROUP,
                        List.of(ProposalStatus.ACCEPTED, ProposalStatus.REJECTED, ProposalStatus.EXPIRED),
                        ghostWindowSince);
        if (recentOutcomes != null) {
            for (DispatchProposalRepository.GroupProposalOutcomeProjection o : recentOutcomes) {
                if (o != null && o.getGroupId() != null && o.getStatus() != null) {
                    recentOutcomesByGroup
                            .computeIfAbsent(o.getGroupId(), k -> new ArrayList<>())
                            .add(o.getStatus());
                }
            }
        }

        // Batch tải membership ACTIVE của các group -> map groupId -> members
        List<WorkerGroupMembership> memberships = workerGroupMembershipRepository
                .findByWorkerGroup_GroupIdInAndStatus(candidateGroupIds, MembershipStatus.ACTIVE);
        Map<UUID, List<WorkerGroupMembership>> membershipsByGroup = memberships.stream()
                .filter(m -> m.getWorkerGroup() != null)
                .collect(Collectors.groupingBy(m -> m.getWorkerGroup().getGroupId()));

        Set<UUID> recentNoShowWorkerIds = new HashSet<>();
        if (shiftAssignmentRepository != null) {
            List<UUID> noShowIds = shiftAssignmentRepository.findWorkerIdsByStatusAndUpdatedAtAfter(
                    AssignmentStatus.NO_SHOW, noShowCutoff);
            if (noShowIds != null) {
                recentNoShowWorkerIds.addAll(noShowIds);
            }
        }

        // Batch preloads để loại bỏ N+1 trong Group Dispatch
        List<UUID> leaderIds = candidateGroups.stream()
                .map(WorkerGroup::getLeaderWorkerId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<UUID, Worker> leadersById = new HashMap<>();
        if (!leaderIds.isEmpty()) {
            List<Worker> batchLeaders = workerRepository.findAllById(leaderIds);
            if (batchLeaders != null && !batchLeaders.isEmpty()) {
                for (Worker l : batchLeaders) {
                    if (l != null && l.getWorkerId() != null) {
                        leadersById.put(l.getWorkerId(), l);
                    }
                }
            }
        }

        UUID eoUserIdForBlock = (shift.getEvent() != null && shift.getEvent().getEventOrganizer() != null
                && shift.getEvent().getEventOrganizer().getUser() != null)
                        ? shift.getEvent().getEventOrganizer().getUser().getUserId()
                        : null;
        Set<UUID> blockedUserIdsWithEo = null;
        if (eoUserIdForBlock != null && blockListService != null) {
            Set<UUID> blocked = blockListService.getMutuallyBlockedUserIds(eoUserIdForBlock);
            if (blocked != null && !blocked.isEmpty()) {
                blockedUserIdsWithEo = blocked;
            }
        }

        List<UUID> existingProposedGroupIdsList = dispatchProposalRepository.findGroupIdsByShiftIdAndStatusIn(
                shiftId, ACTIVE_PROPOSAL_STATUSES);
        Set<UUID> existingProposedGroupIds = (existingProposedGroupIdsList != null
                && !existingProposedGroupIdsList.isEmpty())
                        ? new HashSet<>(existingProposedGroupIdsList)
                        : null;

        List<Worker> allMembers = memberships.stream()
                .map(WorkerGroupMembership::getWorker)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        BatchWorkerContextData memberBatchCtx = preloadGroupMemberBatchContext(shift, allMembers, blockedUserIdsWithEo,
                eoUserIdForBlock);

        double neutralRating = memberBatchCtx != null && memberBatchCtx.scoringConfig() != null
                ? memberBatchCtx.scoringConfig().neutralRating()
                : clamp(getConfigDouble("matching.neutral_unrated_rating", DEFAULT_NEUTRAL_RATING), 0.0, 5.0);

        List<GroupCandidate> groupCandidates = new ArrayList<>();
        for (WorkerGroup group : candidateGroups) {
            if (!Boolean.TRUE.equals(group.getIsActive())) {
                continue;
            }
            List<WorkerGroupMembership> groupMemberships = membershipsByGroup.getOrDefault(group.getGroupId(),
                    Collections.emptyList());
            List<Worker> activeWorkers = groupMemberships.stream()
                    .map(WorkerGroupMembership::getWorker)
                    .filter(Objects::nonNull)
                    .toList();
            int minPackSize = resolveMinPackSize(group);
            if (activeWorkers.size() < minPackSize || remaining < minPackSize) {
                continue;
            }

            // Leader phải tồn tại, eKYC APPROVED, user ACTIVE và đang bật Nhận việc
            // (isOnline=true)
            if (group.getLeaderWorkerId() == null) {
                continue;
            }
            Worker leader = leadersById.containsKey(group.getLeaderWorkerId())
                    ? leadersById.get(group.getLeaderWorkerId())
                    : workerRepository.findById(group.getLeaderWorkerId()).orElse(null);
            if (leader == null
                    || !Boolean.TRUE.equals(leader.getIsOnline())
                    || leader.getKycStatus() != com.cani.entity.enums.KycStatus.APPROVED
                    || leader.getUser() == null
                    || leader.getUser().getStatus() != UserStatus.ACTIVE) {
                continue;
            }

            // Chặn leader nếu đã chặn EO 2 chiều
            if (eoUserIdForBlock != null && leader.getUser() != null && blockListService != null) {
                boolean isLeaderBlocked = blockedUserIdsWithEo != null
                        ? blockedUserIdsWithEo.contains(leader.getUser().getUserId())
                        : blockListService.isEitherBlocked(eoUserIdForBlock, leader.getUser().getUserId());
                if (isLeaderBlocked) {
                    continue;
                }
            }

            // No-show cooldown cấp nhóm: 20 phút
            if (group.getLastNoShowAt() != null && group.getLastNoShowAt().isAfter(noShowCutoff)) {
                continue;
            }

            // Chống giải tán lập lại nhóm để né cooldown: nếu >= 30% thành viên vừa no-show
            // trong 20 phút -> loại cả nhóm
            long recentNoShowCount = activeWorkers.stream()
                    .filter(w -> recentNoShowWorkerIds.contains(w.getWorkerId()))
                    .count();
            if (recentNoShowCount > 0 && ((double) recentNoShowCount / activeWorkers.size()) >= 0.30) {
                log.debug("Nhóm {} có {}/{} thành viên vi phạm no-show trong 20 phút qua (>= 30%), loại cả nhóm",
                        group.getGroupId(), recentNoShowCount, activeWorkers.size());
                continue;
            }

            if (existingProposedGroupIds != null
                    ? existingProposedGroupIds.contains(group.getGroupId())
                    : !dispatchProposalRepository
                            .findByShift_ShiftIdAndGroupIdAndStatusIn(shiftId, group.getGroupId(),
                                    ACTIVE_PROPOSAL_STATUSES)
                            .isEmpty()) {
                continue;
            }

            // Đánh giá từng thành viên qua SSOT (Hard Filter + Soft Warning)
            Map<UUID, WorkerShiftEligibilityService.GroupMemberEvaluationResult> evalMap = new HashMap<>();
            List<Worker> eligible = new ArrayList<>();
            for (Worker w : activeWorkers) {
                if (recentNoShowWorkerIds.contains(w.getWorkerId())) {
                    evalMap.put(w.getWorkerId(), new WorkerShiftEligibilityService.GroupMemberEvaluationResult(
                            false, "RECENT_NO_SHOW", "Thành viên vừa vi phạm vắng mặt trong 20 phút qua.",
                            List.of(), List.of(), -1.0));
                    continue;
                }
                WorkerShiftEligibilityService.GroupMemberEvaluationResult eval = getEligibilityService()
                        .evaluateGroupMember(w, shift, emergency, effectiveMaxDist,
                                memberBatchCtx != null ? memberBatchCtx.forWorker(w) : null);
                evalMap.put(w.getWorkerId(), eval);
                if (eval.eligible()) {
                    eligible.add(w);
                }
            }

            if (eligible.size() < minPackSize) {
                continue;
            }

            // Tính điểm chất lượng cá nhân + skillFit + severity-weighted warning penalty
            // cho từng thành viên eligible
            Map<UUID, Double> memberSkillFitMap = new HashMap<>();
            Map<UUID, Double> memberWarningPenaltyMap = new HashMap<>();
            Map<UUID, Double> memberQualityMap = new HashMap<>();
            for (Worker w : eligible) {
                UUID wid = w.getWorkerId();
                WorkerShiftEligibilityService.GroupMemberEvaluationResult eval = evalMap.get(wid);
                double wDist = eval != null && eval.distanceKm() >= 0 && Double.isFinite(eval.distanceKm())
                        ? eval.distanceKm()
                        : effectiveMaxDist;
                double wDistScore = clamp(100.0 - (wDist / effectiveMaxDist) * 100.0, 0.0, 100.0);

                boolean hasRating = w.getRatingCount() != null && w.getRatingCount() > 0 && w.getRatingAvg() != null;
                double wRating = hasRating ? clamp(w.getRatingAvg().doubleValue(), 0.0, 5.0) : neutralRating;
                double wRatingScore = clamp((wRating / 5.0) * 100.0, 0.0, 100.0);

                int wCompleted = w.getTotalShiftsCompleted() != null ? Math.max(0, w.getTotalShiftsCompleted()) : 0;
                double wExpScore = clamp((wCompleted / 10.0) * 100.0, 0.0, 100.0);

                double wRsScore = w.getReliabilityScore() != null ? clamp(w.getReliabilityScore(), 0.0, 100.0) : 60.0;

                double wSkillFitBonus;
                if (memberBatchCtx != null && memberBatchCtx.skillsByWorkerId() != null) {
                    List<WorkerSkill> wSkills = memberBatchCtx.skillsByWorkerId()
                            .getOrDefault(wid, Collections.emptyList());
                    List<ShiftSkillRequirement> preloadedReqs = (memberBatchCtx.skillReqsByShiftId() != null)
                            ? memberBatchCtx.skillReqsByShiftId().getOrDefault(shiftId, Collections.emptyList())
                            : null;
                    wSkillFitBonus = getEligibilityService().evaluateSkillFit(
                            w, shift, wSkills, preloadedReqs, memberBatchCtx.skillNamesById()).skillFitBonus();
                } else {
                    wSkillFitBonus = getEligibilityService().evaluateSkillFit(w, shift).skillFitBonus();
                }

                double wWarningPenalty = calculateMemberWarningPenalty(eval != null ? eval.warningCodes() : List.of());
                double wQuality = (0.35 * wDistScore)
                        + (0.25 * wRatingScore)
                        + (0.20 * wExpScore)
                        + (0.20 * wRsScore)
                        + wSkillFitBonus
                        - wWarningPenalty;

                memberSkillFitMap.put(wid, wSkillFitBonus);
                memberWarningPenaltyMap.put(wid, wWarningPenalty);
                memberQualityMap.put(wid, wQuality);
            }

            // Sắp xếp tập eligible (group-v2.1): không warning trước -> điểm chất lượng cá
            // nhân cao nhất -> Leader -> gần hơn
            UUID leaderId = group.getLeaderWorkerId();
            eligible.sort(Comparator
                    .comparing((Worker w) -> evalMap.get(w.getWorkerId()).hasWarnings())
                    .thenComparing(Comparator.comparingDouble(
                            (Worker w) -> memberQualityMap.getOrDefault(w.getWorkerId(), 0.0)).reversed())
                    .thenComparing(w -> !leaderId.equals(w.getWorkerId()))
                    .thenComparingDouble(w -> {
                        double d = evalMap.get(w.getWorkerId()).distanceKm();
                        return d >= 0 ? d : Double.MAX_VALUE;
                    }));

            int maxClaimableSlots = Math.min(eligible.size(), remaining);
            List<Worker> scoringPack = eligible.subList(0, maxClaimableSlots);

            List<Double> distances = scoringPack.stream()
                    .map(w -> evalMap.get(w.getWorkerId()).distanceKm())
                    .filter(d -> d >= 0 && Double.isFinite(d))
                    .toList();
            double medianDist = distances.isEmpty() ? 0.0 : calculateMedian(distances);
            double p90Dist = distances.isEmpty() ? 0.0 : calculatePercentile(distances, 90.0);
            double maxDist = distances.isEmpty() ? 0.0 : Collections.max(distances);

            // 1. Distance score (35%): 0.6 * norm(median) + 0.4 * norm(p90)
            double normMedian = clamp(100.0 - (medianDist / effectiveMaxDist) * 100.0, 0.0, 100.0);
            double normP90 = clamp(100.0 - (p90Dist / effectiveMaxDist) * 100.0, 0.0, 100.0);
            double distanceScore = 0.6 * normMedian + 0.4 * normP90;

            // 2. Rating score (25%): trung bình trên tập K người, unrated dùng
            // neutralRating (3.5/5 = 70đ)
            double avgRatingScore = scoringPack.stream()
                    .mapToDouble(w -> {
                        boolean hasRating = w.getRatingCount() != null && w.getRatingCount() > 0
                                && w.getRatingAvg() != null;
                        double r = hasRating ? clamp(w.getRatingAvg().doubleValue(), 0.0, 5.0) : neutralRating;
                        return clamp((r / 5.0) * 100.0, 0.0, 100.0);
                    })
                    .average()
                    .orElse((neutralRating / 5.0) * 100.0);

            // 3. Experience score (20%): trung bình trên tập K người
            double avgExpScore = scoringPack.stream()
                    .mapToDouble(w -> {
                        int completed = w.getTotalShiftsCompleted() != null ? Math.max(0, w.getTotalShiftsCompleted())
                                : 0;
                        return clamp((completed / 10.0) * 100.0, 0.0, 100.0);
                    })
                    .average()
                    .orElse(0.0);

            // 4. Reliability score (20%): 0.7 * Mean + 0.3 * Min (Weakest-Link Weighted)
            double meanRs = scoringPack.stream()
                    .mapToDouble(
                            w -> w.getReliabilityScore() != null ? clamp(w.getReliabilityScore(), 0.0, 100.0) : 60.0)
                    .average()
                    .orElse(60.0);
            double minRsVal = scoringPack.stream()
                    .mapToDouble(
                            w -> w.getReliabilityScore() != null ? clamp(w.getReliabilityScore(), 0.0, 100.0) : 60.0)
                    .min()
                    .orElse(60.0);
            double rsScore = 0.7 * meanRs + 0.3 * minRsVal;

            double baseGroupScore = (0.35 * distanceScore)
                    + (0.25 * avgRatingScore)
                    + (0.20 * avgExpScore)
                    + (0.20 * rsScore);

            // SkillFitBonus (<= +10.0): tái sử dụng kết quả evaluateSkillFit trên tập K
            // người
            double avgSkillFitBonus = scoringPack.stream()
                    .mapToDouble(w -> memberSkillFitMap.getOrDefault(w.getWorkerId(), 0.0))
                    .average()
                    .orElse(0.0);

            // CoverageBonus liên tục (tối đa +10.0): 8.0 * (maxClaimableSlots / remaining)
            // + 2.0 nếu lấp kín 100%
            double coverageRatio = remaining > 0
                    ? clamp((double) maxClaimableSlots / remaining, 0.0, 1.0)
                    : 0.0;
            double coverageBonus = (8.0 * coverageRatio) + (maxClaimableSlots >= remaining ? 2.0 : 0.0);

            // Severity-weighted SoftWarningPenalty (tối đa -12.0): trung bình mức phạt theo
            // độ nghiêm trọng từng cảnh báo
            long warningCount = scoringPack.stream()
                    .filter(w -> evalMap.get(w.getWorkerId()).hasWarnings())
                    .count();
            double warningRatio = maxClaimableSlots > 0 ? (double) warningCount / maxClaimableSlots : 0.0;
            double softWarningPenalty = scoringPack.stream()
                    .mapToDouble(w -> memberWarningPenaltyMap.getOrDefault(w.getWorkerId(), 0.0))
                    .average()
                    .orElse(0.0);

            // Ghost-Group Responsiveness Decay (tối đa -15.0): hạ ưu tiên đội có chuỗi >= 3
            // đề xuất EXPIRED liên tiếp
            double ghostPenalty = calculateGhostGroupPenalty(recentOutcomesByGroup.get(group.getGroupId()));

            double groupScore = clamp(
                    baseGroupScore + avgSkillFitBonus + coverageBonus - softWarningPenalty - ghostPenalty,
                    0.0,
                    120.0);

            groupCandidates.add(new GroupCandidate(
                    group, leader, eligible, evalMap, groupScore,
                    medianDist, p90Dist, maxDist, minPackSize, maxClaimableSlots, warningRatio, ghostPenalty));
        }

        if (groupCandidates.isEmpty()) {
            return GroupDispatchResult.empty();
        }

        groupCandidates.sort(Comparator.comparingDouble(GroupCandidate::score).reversed());
        List<GroupCandidate> topGroups = groupCandidates.stream().limit(5).toList();

        Instant expiresAt = emergency
                ? Instant.now().plus(Duration.ofMinutes(30))
                : Instant.now().plus(Duration.ofHours(DEFAULT_TIMEOUT_HOURS));

        int createdCount = 0;
        Set<UUID> invitedLeaderIds = new HashSet<>();
        for (GroupCandidate candidate : topGroups) {
            List<Worker> eligible = candidate.eligible();
            int minPackSize = candidate.minPackSize();
            int maxClaimableSlots = candidate.maxClaimableSlots();
            List<Worker> defaultPack = eligible.subList(0, Math.min(eligible.size(), maxClaimableSlots));

            String safeGroupName = candidate.group().getName() != null
                    ? candidate.group().getName().replace("\\", "\\\\").replace("\"", "\\\"")
                    : "";
            String breakdownJson = String.format(
                    Locale.US,
                    "{\"algorithmVersion\":\"group-v2.2\",\"groupId\":\"%s\",\"groupName\":\"%s\",\"distanceMedianKm\":%.2f,\"distanceP90Km\":%.2f,\"distanceMaxKm\":%.2f,\"minPackSize\":%d,\"maxClaimableSlots\":%d,\"packSize\":%d,\"claimableSlots\":%d,\"packWorkerIds\":[%s],\"eligibleMemberWorkerIds\":[%s],\"eligibleCount\":%d,\"warningRatio\":%.2f,\"ghostPenalty\":%.2f,\"finalScore\":%.2f}",
                    candidate.group().getGroupId(),
                    safeGroupName,
                    candidate.medianDist(),
                    candidate.p90Dist(),
                    candidate.maxDist(),
                    minPackSize,
                    maxClaimableSlots,
                    defaultPack.size(),
                    maxClaimableSlots,
                    defaultPack.stream().map(w -> "\"" + w.getWorkerId() + "\"").collect(Collectors.joining(",")),
                    eligible.stream().map(w -> "\"" + w.getWorkerId() + "\"").collect(Collectors.joining(",")),
                    eligible.size(),
                    candidate.warningRatio(),
                    candidate.ghostPenalty(),
                    candidate.score());

            DispatchProposal proposal = DispatchProposal.builder()
                    .shift(shift)
                    .worker(candidate.leader())
                    .groupId(candidate.group().getGroupId())
                    .matchScore(BigDecimal.valueOf(candidate.score()).setScale(2, RoundingMode.HALF_UP))
                    .scoreBreakdown(breakdownJson)
                    .status(ProposalStatus.PENDING)
                    .expiresAt(expiresAt)
                    .source(AssignmentSource.GROUP)
                    .build();

            DispatchProposal savedProposal = dispatchProposalRepository.save(proposal);
            createdCount++;
            if (candidate.leader().getWorkerId() != null) {
                invitedLeaderIds.add(candidate.leader().getWorkerId());
            }

            if (notificationService != null && candidate.leader().getUser() != null
                    && candidate.leader().getUser().getUserId() != null) {
                UUID leaderUserId = candidate.leader().getUser().getUserId();
                String groupName = candidate.group().getName();
                String eventName = shift.getEvent() != null ? shift.getEvent().getName() : "Sự kiện CANi";
                String title = (emergency ? "🚨 GẤP " : "") + "Lời mời ca cho đội " + groupName;
                String body = "Đội " + groupName + " (chọn " + minPackSize + "–" + maxClaimableSlots
                        + " người sẵn sàng) — ca " + shift.getJobType() + " tại "
                        + eventName + ", thù lao " + shift.getHourlyWage() + " đ/giờ.";
                UUID refId = savedProposal != null && savedProposal.getProposalId() != null
                        ? savedProposal.getProposalId()
                        : shiftId;
                Map<String, String> data = Map.of(
                        "shiftId", shiftId.toString(),
                        "groupId", candidate.group().getGroupId().toString(),
                        "type", emergency ? "EMERGENCY_GROUP_PROPOSAL" : "GROUP_PROPOSAL");

                Runnable notifyTask = () -> {
                    try {
                        notificationService.createAndSend(
                                leaderUserId,
                                title,
                                body,
                                NotificationType.PROPOSAL,
                                "PROPOSAL",
                                refId,
                                data);
                    } catch (Exception ex) {
                        log.warn("Không thể gửi thông báo FCM cho đội {}: {}", groupName, ex.getMessage());
                    }
                };

                if (TransactionSynchronizationManager.isSynchronizationActive()) {
                    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            notifyTask.run();
                        }
                    });
                } else {
                    notifyTask.run();
                }
            }
        }

        log.info("Group Dispatch hoàn tất cho ca {}: Xét {} group, đã gửi {} đề xuất group.",
                shiftId, candidateGroups.size(), createdCount);
        return new GroupDispatchResult(createdCount, invitedLeaderIds);
    }

    /**
     * Slot Decay Auto-Expiry:
     * Sau mỗi lần remainingWorkers của ca giảm xuống, tự động hết hạn các Group
     * Proposal PENDING
     * mà ngưỡng tối thiểu (minSize) của nhóm lớn hơn số chỗ còn lại để Leader không
     * bị lỗi 409.
     */
    @Transactional
    public int expireUnsatisfiableGroupProposals(UUID shiftId, int currentRemaining) {
        if (shiftId == null || dispatchProposalRepository == null || workerGroupRepository == null) {
            return 0;
        }
        List<DispatchProposal> pendingGroupProposals = dispatchProposalRepository
                .findByShift_ShiftIdAndSourceAndStatus(shiftId, AssignmentSource.GROUP, ProposalStatus.PENDING);
        if (pendingGroupProposals == null || pendingGroupProposals.isEmpty()) {
            return 0;
        }

        Set<UUID> groupIds = pendingGroupProposals.stream()
                .map(DispatchProposal::getGroupId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, WorkerGroup> groupsById = groupIds.isEmpty()
                ? Collections.emptyMap()
                : workerGroupRepository.findAllById(groupIds).stream()
                        .collect(Collectors.toMap(WorkerGroup::getGroupId, g -> g));

        Instant now = Instant.now();
        List<DispatchProposal> toExpire = new ArrayList<>();
        List<UUID> leaderUserIdsToNotify = new ArrayList<>();
        String shiftJobType = null;

        for (DispatchProposal p : pendingGroupProposals) {
            WorkerGroup group = p.getGroupId() != null ? groupsById.get(p.getGroupId()) : null;
            int minPackSize = resolveMinPackSize(group);
            if (currentRemaining <= 0 || currentRemaining < minPackSize || group == null
                    || !Boolean.TRUE.equals(group.getIsActive())) {
                p.setStatus(ProposalStatus.EXPIRED);
                p.setRespondedAt(now);
                toExpire.add(p);
                if (shiftJobType == null && p.getShift() != null) {
                    shiftJobType = p.getShift().getJobType();
                }
                if (p.getWorker() != null && p.getWorker().getUser() != null
                        && p.getWorker().getUser().getUserId() != null) {
                    leaderUserIdsToNotify.add(p.getWorker().getUser().getUserId());
                }
            }
        }

        if (toExpire.isEmpty()) {
            return 0;
        }
        dispatchProposalRepository.saveAll(toExpire);

        final String finalJobType = shiftJobType != null ? shiftJobType : "Ca làm việc";
        final List<UUID> notifyIds = List.copyOf(leaderUserIdsToNotify);
        Runnable notifyTask = () -> {
            if (notificationService == null) {
                return;
            }
            for (UUID uid : notifyIds) {
                try {
                    notificationService.createAndSend(
                            uid,
                            "Lời mời ca cho đội đã đóng",
                            "Ca \"" + finalJobType + "\" đã gần đủ người, không còn đủ chỗ tối thiểu cho đội.",
                            NotificationType.GROUP,
                            "SHIFT",
                            shiftId,
                            Map.of("shiftId", shiftId.toString(), "type", "GROUP_PROPOSAL_EXPIRED"));
                } catch (Exception ex) {
                    log.warn("Không thể gửi thông báo hết hạn slot decay cho leader {}: {}", uid, ex.getMessage());
                }
            }
        };

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    notifyTask.run();
                }
            });
        } else {
            notifyTask.run();
        }
        return toExpire.size();
    }

    public static double calculateGhostGroupPenalty(List<ProposalStatus> recentStatusesNewestFirst) {
        if (recentStatusesNewestFirst == null || recentStatusesNewestFirst.isEmpty()) {
            return 0.0;
        }
        int consecutiveExpired = 0;
        int checked = 0;
        for (ProposalStatus status : recentStatusesNewestFirst) {
            if (checked >= 10) {
                break;
            }
            checked++;
            if (status == ProposalStatus.EXPIRED) {
                consecutiveExpired++;
            } else {
                break;
            }
        }
        if (consecutiveExpired >= 5) {
            return 15.0;
        }
        if (consecutiveExpired == 4) {
            return 10.0;
        }
        if (consecutiveExpired == 3) {
            return 6.0;
        }
        return 0.0;
    }

    private static double calculateMemberWarningPenalty(List<String> warningCodes) {
        if (warningCodes == null || warningCodes.isEmpty()) {
            return 0.0;
        }
        double total = 0.0;
        for (String code : warningCodes) {
            if ("MIN_WAGE_WARNING".equals(code)) {
                total += 5.0;
            } else if ("AVAILABILITY_WARNING".equals(code)) {
                total += 4.0;
            } else if ("DISTANCE_PREFERENCE_WARNING".equals(code)) {
                total += 2.5;
            } else {
                total += 2.5;
            }
        }
        return Math.min(12.0, total);
    }

    public static int resolveMinPackSize(WorkerGroup group) {
        if (group == null || group.getMinSize() == null) {
            return 2;
        }
        return Math.max(2, group.getMinSize());
    }

    public double resolveGroupEffectiveMaxDistanceKm(Shift shift, boolean emergency, Double customRadiusKm,
            ShiftStaffingPolicy policy) {
        ShiftStaffingPolicy effectivePolicy = policy != null ? policy : getStaffingPolicy();
        if (emergency) {
            Double radiusInput = customRadiusKm != null ? customRadiusKm
                    : (shift != null ? shift.getEmergencyRadiusKm() : null);
            return effectivePolicy.resolveEffectiveEmergencyRadiusKm(radiusInput);
        }
        return (shift != null && shift.getMaxDistanceKm() != null && shift.getMaxDistanceKm().doubleValue() > 0)
                ? shift.getMaxDistanceKm().doubleValue()
                : MAX_DISTANCE_KM;
    }

    boolean isGroupChannelMemberEligible(Worker worker, Shift shift) {
        return evaluateGroupMember(worker, shift).eligible();
    }

    /**
     * Đánh giá thành viên nhóm thông qua SSOT WorkerShiftEligibilityService (Hard
     * Filter + Soft Warning).
     * Dùng chung cho Group Dispatch, Re-check eligible members, Accept Group
     * Proposal,
     * In-Group Substitution và Group Emergency Direct Apply.
     */
    public WorkerShiftEligibilityService.GroupMemberEvaluationResult evaluateGroupMember(Worker worker, Shift shift) {
        boolean emergency = shift != null && Boolean.TRUE.equals(shift.getEmergency());
        double maxDist = resolveGroupEffectiveMaxDistanceKm(shift, emergency, null, getStaffingPolicy());
        return getEligibilityService().evaluateGroupMember(worker, shift, emergency, maxDist, null);
    }

    /**
     * Trả mã lý do thành viên KHÔNG đạt Hard Filter; null = đạt Hard Filter.
     * Giữ tương thích ngược cho các caller cũ.
     */
    public String groupMemberEligibilityReason(Worker worker, Shift shift) {
        WorkerShiftEligibilityService.GroupMemberEvaluationResult res = evaluateGroupMember(worker, shift);
        return res.eligible() ? null : res.hardFailCode();
    }

    private BatchWorkerContextData preloadGroupMemberBatchContext(
            Shift shift,
            List<Worker> members,
            Set<UUID> blockedUserIdsWithEo,
            UUID eoUserId) {
        if (members == null || members.isEmpty()) {
            return null;
        }
        UUID shiftId = shift != null ? shift.getShiftId() : null;
        List<UUID> memberIds = members.stream()
                .map(Worker::getWorkerId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        boolean allowUnitFallback = memberIds.size() <= 2;

        // 1. Shift skill requirements & names
        Map<UUID, List<ShiftSkillRequirement>> skillReqsByShiftId = null;
        Map<UUID, String> skillNamesById = new HashMap<>();
        if (shift != null && shiftId != null && shiftSkillRequirementRepository != null) {
            List<ShiftSkillRequirement> reqs = shiftSkillRequirementRepository.findByShiftIdWithSkill(shiftId);
            skillReqsByShiftId = new HashMap<>();
            skillReqsByShiftId.put(shiftId, reqs != null ? reqs : Collections.emptyList());
            if (reqs != null) {
                for (ShiftSkillRequirement r : reqs) {
                    if (r.getSkill() != null && r.getSkill().getSkillId() != null) {
                        skillNamesById.put(r.getSkill().getSkillId(), r.getSkill().getName());
                    }
                }
            }
        }
        if (shift != null && shift.getRequiredSkills() != null && shift.getRequiredSkills().length > 0
                && skillRepository != null) {
            List<UUID> missingSkillIds = Arrays.stream(shift.getRequiredSkills())
                    .filter(Objects::nonNull)
                    .filter(id -> !skillNamesById.containsKey(id))
                    .distinct()
                    .toList();
            if (!missingSkillIds.isEmpty()) {
                List<Skill> skills = skillRepository.findAllById(missingSkillIds);
                if (skills != null) {
                    for (Skill sk : skills) {
                        if (sk.getSkillId() != null) {
                            skillNamesById.put(sk.getSkillId(), sk.getName());
                        }
                    }
                }
            }
        }

        // 2. Batch WorkerSkills
        Map<UUID, List<WorkerSkill>> skillsByWorkerId = null;
        if (!memberIds.isEmpty() && workerSkillRepository != null) {
            List<WorkerSkill> batchSkills = workerSkillRepository.findByWorker_WorkerIdIn(memberIds);
            if (batchSkills != null && (!batchSkills.isEmpty() || !allowUnitFallback)) {
                skillsByWorkerId = batchSkills.stream()
                        .filter(ws -> ws.getWorker() != null && ws.getWorker().getWorkerId() != null)
                        .collect(Collectors.groupingBy(ws -> ws.getWorker().getWorkerId()));
            }
        }

        // 3. Batch WorkerAvailability
        Map<UUID, List<WorkerAvailability>> availabilityByWorkerId = null;
        if (!memberIds.isEmpty() && workerAvailabilityRepository != null) {
            List<WorkerAvailability> batchAvail = workerAvailabilityRepository
                    .findByWorker_WorkerIdInOrderByDayOfWeekAscStartTimeAsc(memberIds);
            if (batchAvail != null && (!batchAvail.isEmpty() || !allowUnitFallback)) {
                availabilityByWorkerId = batchAvail.stream()
                        .filter(wa -> wa.getWorker() != null && wa.getWorker().getWorkerId() != null)
                        .collect(Collectors.groupingBy(wa -> wa.getWorker().getWorkerId()));
            }
        }

        // 4. Batch conflicting ShiftAssignments
        Map<UUID, List<ShiftAssignment>> conflictsByWorkerId = null;
        if (!memberIds.isEmpty() && shiftAssignmentRepository != null && shift != null
                && shift.getStartTime() != null && shift.getEndTime() != null) {
            List<AssignmentStatus> activeStatuses = List.of(
                    AssignmentStatus.CONFIRMED,
                    AssignmentStatus.CHECKED_IN,
                    AssignmentStatus.PENDING);
            List<ShiftAssignment> batchConflicts = shiftAssignmentRepository.findConflictingAssignmentsForWorkers(
                    memberIds, shift.getStartTime(), shift.getEndTime(), activeStatuses);
            if (batchConflicts != null && (!batchConflicts.isEmpty() || !allowUnitFallback)) {
                conflictsByWorkerId = batchConflicts.stream()
                        .filter(sa -> sa.getWorker() != null && sa.getWorker().getWorkerId() != null)
                        .collect(Collectors.groupingBy(sa -> sa.getWorker().getWorkerId()));
            }
        }

        DispatchScoringConfig scoringConfig = new DispatchScoringConfig(
                clamp(getConfigDouble("matching.neutral_unrated_rating", DEFAULT_NEUTRAL_RATING), 0.0, 5.0),
                0.0,
                0.0,
                DEFAULT_IDLE_DAYS_THRESHOLD);

        return new BatchWorkerContextData(
                skillReqsByShiftId,
                skillNamesById,
                blockedUserIdsWithEo,
                eoUserId,
                skillsByWorkerId,
                availabilityByWorkerId,
                conflictsByWorkerId,
                null,
                null,
                scoringConfig);
    }

    private boolean isDispatchAllowedForEvent(Shift shift) {
        if (shift == null) {
            return false;
        }
        Event event = shift.getEvent();
        if (event == null) {
            return true;
        }
        if (event.getMode() == com.cani.entity.enums.EventMode.INVITE) {
            return false;
        }
        com.cani.entity.enums.EventStatus status = event.getStatus();
        return status != com.cani.entity.enums.EventStatus.CANCELLED
                && status != com.cani.entity.enums.EventStatus.COMPLETED
                && status != com.cani.entity.enums.EventStatus.SUSPENDED;
    }

    private boolean hasExistingProposalOrAssignment(UUID shiftId, UUID workerId) {
        return dispatchProposalRepository.existsByShift_ShiftIdAndWorker_WorkerIdAndStatusIn(
                shiftId, workerId, ACTIVE_PROPOSAL_STATUSES)
                || shiftAssignmentRepository.existsByShift_ShiftIdAndWorker_WorkerId(shiftId, workerId);
    }

    private boolean isShiftReadyForProposal(Shift shift, boolean emergency) {
        if (shift == null) {
            return false;
        }
        Instant now = Instant.now();
        if (shift.getEndTime() != null && !now.isBefore(shift.getEndTime())) {
            return false;
        }
        ShiftStaffingPolicy policy = getStaffingPolicy();
        ShiftStatus effectiveStatus = policy.resolveEffectiveShiftStatus(shift, now);
        boolean statusReady = emergency
                ? (effectiveStatus == ShiftStatus.ACTIVE || effectiveStatus == ShiftStatus.IN_PROGRESS)
                : (effectiveStatus == ShiftStatus.ACTIVE);
        if (!statusReady) {
            return false;
        }
        int needed = Math.max(0, policy.resolveRequiredWorkers(shift) - policy.resolveConfirmedWorkersCount(shift));
        return needed > 0 && isDispatchAllowedForEvent(shift);
    }

    private double getConfigDouble(String key, double defaultValue) {
        if (systemConfigRepository != null) {
            return systemConfigRepository.findByKey(key)
                    .map(cfg -> {
                        try {
                            double val = Double.parseDouble(cfg.getValue().trim());
                            return Double.isFinite(val) ? val : defaultValue;
                        } catch (Exception ignored) {
                            return defaultValue;
                        }
                    })
                    .orElse(defaultValue);
        }
        return defaultValue;
    }

    private static double clamp(double value, double min, double max) {
        if (!Double.isFinite(value)) {
            return min;
        }
        return Math.min(max, Math.max(min, value));
    }

    public static boolean isValidCoordinate(Double lat, Double lng) {
        if (lat == null || lng == null || !Double.isFinite(lat) || !Double.isFinite(lng)) {
            return false;
        }
        return lat >= -90.0 && lat <= 90.0 && lng >= -180.0 && lng <= 180.0;
    }

    /**
     * Tính khoảng cách Haversine giữa 2 tọa độ GPS (km)
     */
    public static double calculateDistance(Double lat1, Double lon1, Double lat2, Double lon2) {
        if (!isValidCoordinate(lat1, lon1) || !isValidCoordinate(lat2, lon2)) {
            return Double.MAX_VALUE; // Tọa độ thiếu hoặc ngoài miền hợp lệ -> loại an toàn
        }
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double rLat1 = Math.toRadians(lat1);
        double rLat2 = Math.toRadians(lat2);

        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
                Math.cos(rLat1) * Math.cos(rLat2) *
                        Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return EARTH_RADIUS_KM * c;
    }

    // shortcut: P90 tính tuyến tính đơn giản; nâng cấp khi cần chính xác hơn.
    public static double calculateMedian(List<Double> values) {
        if (values == null || values.isEmpty()) {
            return 0.0;
        }
        List<Double> sorted = new ArrayList<>(values);
        Collections.sort(sorted);
        int n = sorted.size();
        if (n % 2 == 1) {
            return sorted.get(n / 2);
        } else {
            return (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2.0;
        }
    }

    // shortcut: P90 tính tuyến tính đơn giản; nâng cấp khi cần chính xác hơn.
    public static double calculatePercentile(List<Double> values, double percentile) {
        if (values == null || values.isEmpty()) {
            return 0.0;
        }
        List<Double> sorted = new ArrayList<>(values);
        Collections.sort(sorted);
        int n = sorted.size();
        if (n == 1) {
            return sorted.get(0);
        }
        double rank = (percentile / 100.0) * (n - 1);
        int lower = (int) Math.floor(rank);
        int upper = (int) Math.ceil(rank);
        if (lower == upper) {
            return sorted.get(lower);
        }
        double weight = rank - lower;
        return sorted.get(lower) * (1.0 - weight) + sorted.get(upper) * weight;
    }
}
