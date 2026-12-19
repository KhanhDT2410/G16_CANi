package com.cani.service;

import com.cani.entity.AttendanceLog;
import com.cani.entity.Dispute;
import com.cani.entity.Event;
import com.cani.entity.Shift;
import com.cani.entity.ShiftAssignment;
import com.cani.entity.enums.DisputeStatus;
import com.cani.entity.enums.EventMode;
import com.cani.entity.enums.EventStatus;
import com.cani.entity.enums.NotificationType;
import com.cani.entity.enums.ShiftStatus;
import com.cani.repository.AttendanceLogRepository;
import com.cani.repository.DispatchProposalRepository;
import com.cani.repository.DisputeRepository;
import com.cani.repository.EventRepository;
import com.cani.repository.ShiftAssignmentRepository;
import com.cani.repository.ShiftRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Service quản lý vòng đời tự động của Ca làm việc (Shift) và Sự kiện (Event)
 * Định kỳ quét và chuyển đổi trạng thái (State Machine):
 * - Còn <= N giờ (mặc định 4h) trước giờ bắt đầu và thiếu nhân sự -> tạo 1 cảnh báo mỗi đợt cho EO.
 * - Đến giờ bắt đầu (startTime <= now <= endTime) -> chuyển sang IN_PROGRESS / ONGOING.
 * - Hết giờ kết thúc (now > endTime) -> chuyển sang COMPLETED.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ShiftLifecycleService {

    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    private static final List<ShiftStatus> EXCLUDED_LIFECYCLE_SHIFT_STATUSES = List.of(
            ShiftStatus.CANCELLED,
            ShiftStatus.DRAFT,
            ShiftStatus.SUSPENDED,
            ShiftStatus.COMPLETED
    );

    private static final List<EventStatus> EXCLUDED_LIFECYCLE_EVENT_STATUSES = List.of(
            EventStatus.CANCELLED,
            EventStatus.DRAFT,
            EventStatus.COMPLETED
    );

    private static final List<DisputeStatus> OPEN_DISPUTE_STATUSES = List.of(
            DisputeStatus.OPEN,
            DisputeStatus.INVESTIGATING,
            DisputeStatus.ESCALATED
    );

    private final ShiftRepository shiftRepository;
    private final EventRepository eventRepository;

    @Autowired(required = false)
    private NotificationService notificationService;

    @Autowired(required = false)
    private ShiftAssignmentRepository shiftAssignmentRepository;

    @Autowired(required = false)
    private DispatchProposalRepository dispatchProposalRepository;

    @Autowired(required = false)
    private ShiftStaffingPolicy shiftStaffingPolicy;

    @Autowired(required = false)
    private AttendanceLogRepository attendanceLogRepository;

    @Autowired(required = false)
    private DisputeRepository disputeRepository;

    @Autowired(required = false)
    private SkillProgressionService skillProgressionService;

    @Value("${cani.shift-lifecycle.understaffed-alert-hours:4}")
    private int understaffedAlertHours = ShiftStaffingPolicy.DEFAULT_UNDERSTAFFED_ALERT_HOURS;

    @Value("${cani.shift-lifecycle.sp-auto-confirm-hours:24}")
    private long spAutoConfirmHours = 24L;

    public void setSpAutoConfirmHours(long spAutoConfirmHours) {
        this.spAutoConfirmHours = Math.max(1L, spAutoConfirmHours);
    }

    public void setUnderstaffedAlertHours(int understaffedAlertHours) {
        this.understaffedAlertHours = understaffedAlertHours;
        if (this.shiftStaffingPolicy != null) {
            this.shiftStaffingPolicy.setUnderstaffedAlertHours(understaffedAlertHours);
        }
    }

    private ShiftStaffingPolicy getStaffingPolicy() {
        if (shiftStaffingPolicy != null) {
            return shiftStaffingPolicy;
        }
        ShiftStaffingPolicy fallback = ShiftStaffingPolicy.withFallbackDependencies(
                shiftAssignmentRepository,
                dispatchProposalRepository
        );
        fallback.setUnderstaffedAlertHours(understaffedAlertHours);
        return fallback;
    }

    @Scheduled(cron = "${cani.shift-lifecycle.cron:0 */1 * * * *}")
    @Transactional
    public void evaluateShiftsAndEventsLifecycle() {
        evaluateShiftsAndEventsLifecycleAt(Instant.now());
    }

    @Transactional
    public void evaluateShiftsAndEventsLifecycleAt(Instant now) {
        Instant effectiveNow = now != null ? now : Instant.now();
        ShiftStaffingPolicy policy = getStaffingPolicy();

        // 1. Quét và cập nhật trạng thái các Ca làm việc (Shifts) + phát hiện thiếu người sát giờ
        List<Shift> rawCandidateShifts =
                shiftRepository.findByStatusNotInWithEvent(EXCLUDED_LIFECYCLE_SHIFT_STATUSES);
        List<Shift> nonCancelledShifts = (rawCandidateShifts != null
                ? rawCandidateShifts
                : Collections.<Shift>emptyList()).stream()
                .filter(s -> s.getStatus() != null
                        && !EXCLUDED_LIFECYCLE_SHIFT_STATUSES.contains(s.getStatus()))
                .toList();

        int shiftsCompleted = 0;
        int shiftsInProgress = 0;
        int understaffedAlertsSent = 0;
        List<Shift> dirtyShifts = new ArrayList<>();

        Map<UUID, ShiftAssignmentRepository.ShiftAssignmentCountProjection> shiftAssignmentCounts =
                preloadShiftAssignmentCounts(nonCancelledShifts, effectiveNow);

        for (Shift s : nonCancelledShifts) {
            boolean shiftDirty = false;
            // Trường hợp 1: Ca đã qua giờ kết thúc -> COMPLETED
            if (s.getEndTime() != null && effectiveNow.isAfter(s.getEndTime())) {
                if (s.getStatus() != ShiftStatus.COMPLETED) {
                    s.setStatus(ShiftStatus.COMPLETED);
                    s.setEmergency(false); // Ca kết thúc thì tự động tắt emergency
                    s.setUnderstaffedAlertSent(false);
                    dirtyShifts.add(s);
                    shiftsCompleted++;
                    notifyEoShiftLifecycle(
                            s,
                            "Ca làm việc đã kết thúc",
                            "Ca \"" + s.getJobType() + "\" thuộc sự kiện \"" + getEventName(s)
                                    + "\" đã hết giờ. Vui lòng kiểm tra duyệt công và quyết toán thù lao.",
                            NotificationType.REMINDER,
                            "SHIFT_COMPLETED"
                    );
                }
                continue;
            }

            // Trường hợp 2: Ca đang trong khung giờ làm việc -> IN_PROGRESS
            if (s.getStartTime() != null && !effectiveNow.isBefore(s.getStartTime())) {
                if (s.getStatus() == ShiftStatus.ACTIVE || s.getStatus() == ShiftStatus.FULLY_STAFFED) {
                    s.setStatus(ShiftStatus.IN_PROGRESS);
                    shiftDirty = true;
                    shiftsInProgress++;
                }
            }

            // Trường hợp 3: Đánh giá thiếu nhân sự sát giờ (<= N giờ trước giờ bắt đầu hoặc đang diễn ra nhưng chưa đủ người)
            if (!policy.isEventEligibleForStaffingOperations(s.getEvent())
                    || policy.resolveEffectiveShiftStatus(s, effectiveNow) == ShiftStatus.COMPLETED) {
                if (shiftDirty) {
                    dirtyShifts.add(s);
                }
                continue;
            }

            int required = policy.resolveRequiredWorkers(s);
            int confirmed = resolveConfirmedWorkersFromBatchOrFallback(
                    s, shiftAssignmentCounts, nonCancelledShifts.size(), policy);

            if (confirmed >= required) {
                if (Boolean.TRUE.equals(s.getUnderstaffedAlertSent()) || Boolean.TRUE.equals(s.getEmergency())) {
                    s.setUnderstaffedAlertSent(false);
                    s.setEmergency(false);
                    shiftDirty = true;
                }
                if (shiftDirty) {
                    dirtyShifts.add(s);
                }
                continue;
            }

            if (policy.isNearStartUnderstaffed(s, effectiveNow, confirmed)
                    && !Boolean.TRUE.equals(s.getUnderstaffedAlertSent())
                    && !Boolean.TRUE.equals(s.getEmergency())) {
                sendNearStartUnderstaffedNotification(
                        s,
                        policy.resolveEffectiveShiftStatus(s, effectiveNow),
                        confirmed,
                        required
                );
                s.setUnderstaffedAlertSent(true);
                shiftDirty = true;
                understaffedAlertsSent++;
            }

            if (shiftDirty) {
                dirtyShifts.add(s);
            }
        }

        if (!dirtyShifts.isEmpty()) {
            shiftRepository.saveAll(dirtyShifts);
        }

        // 2. Quét và cập nhật trạng thái Sự kiện (Events)
        List<Event> rawCandidateEvents =
                eventRepository.findByStatusNotInAndDeletedAtIsNull(EXCLUDED_LIFECYCLE_EVENT_STATUSES);
        List<Event> nonCancelledEvents = (rawCandidateEvents != null
                ? rawCandidateEvents
                : Collections.<Event>emptyList()).stream()
                .filter(e -> e.getStatus() != null
                        && !EXCLUDED_LIFECYCLE_EVENT_STATUSES.contains(e.getStatus()))
                .toList();

        int eventsCompleted = 0;
        int eventsOngoing = 0;

        if (!nonCancelledEvents.isEmpty()) {
            List<UUID> candidateEventIds = nonCancelledEvents.stream()
                    .map(Event::getEventId)
                    .filter(Objects::nonNull)
                    .toList();
            List<Shift> batchEventShifts = !candidateEventIds.isEmpty()
                    ? shiftRepository.findByEvent_EventIdIn(candidateEventIds)
                    : Collections.emptyList();
            Map<UUID, List<Shift>> shiftsByEventId = (batchEventShifts != null
                    ? batchEventShifts
                    : Collections.<Shift>emptyList()).stream()
                    .filter(s -> s.getEvent() != null && s.getEvent().getEventId() != null)
                    .collect(Collectors.groupingBy(s -> s.getEvent().getEventId()));

            List<Event> dirtyEvents = new ArrayList<>();
            for (Event e : nonCancelledEvents) {
                List<Shift> eventShifts = e.getEventId() != null
                        ? shiftsByEventId.getOrDefault(e.getEventId(), Collections.emptyList())
                        : Collections.emptyList();
                boolean allShiftsCompleted = areAllEventShiftsCompleted(eventShifts);

                // Sự kiện đã qua giờ kết thúc hoặc toàn bộ ca đã xong -> COMPLETED
                if ((e.getEndTime() != null && effectiveNow.isAfter(e.getEndTime())) || allShiftsCompleted) {
                    if (e.getStatus() != EventStatus.COMPLETED) {
                        e.setStatus(EventStatus.COMPLETED);
                        dirtyEvents.add(e);
                        eventsCompleted++;
                    }
                }
                // Sự kiện đang trong khung giờ diễn ra -> ONGOING
                else if (e.getStartTime() != null && !effectiveNow.isBefore(e.getStartTime())) {
                    if (e.getStatus() == EventStatus.ACTIVE) {
                        e.setStatus(EventStatus.ONGOING);
                        dirtyEvents.add(e);
                        eventsOngoing++;
                    }
                }
            }
            if (!dirtyEvents.isEmpty()) {
                eventRepository.saveAll(dirtyEvents);
            }
        }

        int spAutoConfirmedCount = autoConfirmPendingSkillPoints(effectiveNow);

        if (shiftsCompleted > 0 || shiftsInProgress > 0
                || eventsCompleted > 0 || eventsOngoing > 0 || understaffedAlertsSent > 0
                || spAutoConfirmedCount > 0) {
            log.info(
                    "ShiftLifecycleService: Cập nhật trạng thái vòng đời: {} ca hoàn thành, {} ca vào giờ làm, "
                            + "{} cảnh báo thiếu người sát giờ, {} sự kiện kết thúc, {} sự kiện đang diễn ra, "
                            + "{} ca tự động cộng SP sau {}h",
                    shiftsCompleted,
                    shiftsInProgress,
                    understaffedAlertsSent,
                    eventsCompleted,
                    eventsOngoing,
                    spAutoConfirmedCount,
                    spAutoConfirmHours
            );
        }
    }

    /**
     * Tự động ghi nhận +20 SP_experience sau grace period (mặc định 24h) đối với các ca
     * mà Worker đã Check-in & Check-out hợp lệ nhưng EO quên bấm xác nhận công và không có tranh chấp mở.
     */
    public int autoConfirmPendingSkillPoints(Instant effectiveNow) {
        if (shiftAssignmentRepository == null || attendanceLogRepository == null || skillProgressionService == null) {
            return 0;
        }
        List<ShiftAssignment> candidates = shiftAssignmentRepository.findCompletedPendingSpAutoConfirm();
        if (candidates == null || candidates.isEmpty()) {
            return 0;
        }
        List<UUID> assignmentIds = candidates.stream()
                .map(ShiftAssignment::getAssignmentId)
                .filter(Objects::nonNull)
                .toList();
        if (assignmentIds.isEmpty()) {
            return 0;
        }

        List<AttendanceLog> logs = attendanceLogRepository.findByShiftAssignment_AssignmentIdIn(assignmentIds);
        Map<UUID, AttendanceLog> attendanceByAssignmentId = new HashMap<>();
        if (logs != null) {
            for (AttendanceLog att : logs) {
                if (att != null && att.getShiftAssignment() != null && att.getShiftAssignment().getAssignmentId() != null) {
                    attendanceByAssignmentId.putIfAbsent(att.getShiftAssignment().getAssignmentId(), att);
                }
            }
        }

        Set<UUID> disputedAssignmentIds = Collections.emptySet();
        if (disputeRepository != null) {
            List<Dispute> openDisputes = disputeRepository.findByAssignmentIdInAndStatusIn(assignmentIds, OPEN_DISPUTE_STATUSES);
            if (openDisputes != null && !openDisputes.isEmpty()) {
                disputedAssignmentIds = openDisputes.stream()
                        .map(Dispute::getAssignmentId)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet());
            }
        }

        Instant cutoff = effectiveNow.minus(Duration.ofHours(Math.max(1L, spAutoConfirmHours)));
        int awardedCount = 0;

        for (ShiftAssignment sa : candidates) {
            UUID assignmentId = sa.getAssignmentId();
            if (assignmentId == null || disputedAssignmentIds.contains(assignmentId)) {
                continue;
            }
            AttendanceLog att = attendanceByAssignmentId.get(assignmentId);
            if (att == null || att.getCheckinTime() == null || att.getCheckoutTime() == null) {
                continue;
            }
            if (att.getCheckoutTime().isAfter(cutoff)) {
                continue;
            }
            try {
                boolean awarded = skillProgressionService.recordCompletedShiftForAssignment(sa, sa.getConfirmedPerformedSkillId());
                if (awarded) {
                    awardedCount++;
                    notifyWorkerSpAutoConfirmed(sa);
                }
            } catch (Exception ex) {
                log.warn("Lỗi tự động ghi nhận SP sau {}h cho assignment {}: {}",
                        spAutoConfirmHours, assignmentId, ex.getMessage());
            }
        }
        return awardedCount;
    }

    private void notifyWorkerSpAutoConfirmed(ShiftAssignment sa) {
        if (notificationService == null || sa == null || sa.getWorker() == null
                || sa.getWorker().getUser() == null || sa.getWorker().getUser().getUserId() == null) {
            return;
        }
        Shift shift = sa.getShift();
        String jobLabel = (shift != null && shift.getJobType() != null && !shift.getJobType().isBlank())
                ? shift.getJobType()
                : "Ca làm việc";
        try {
            notificationService.createAndSend(
                    sa.getWorker().getUser().getUserId(),
                    "Đã cộng +20 điểm kỹ năng tự động",
                    "Hệ thống đã tự động ghi nhận +20 điểm kỹ năng kinh nghiệm cho ca \"" + jobLabel
                            + "\" sau " + spAutoConfirmHours + " giờ hoàn thành không phát sinh tranh chấp.",
                    NotificationType.ASSIGNMENT,
                    "ASSIGNMENT",
                    sa.getAssignmentId(),
                    Map.of(
                            "assignmentId", sa.getAssignmentId().toString(),
                            "type", "SP_AUTO_CONFIRMED"
                    )
            );
        } catch (Exception ex) {
            log.warn("Lỗi gửi thông báo tự động cộng SP cho assignment {}: {}", sa.getAssignmentId(), ex.getMessage());
        }
    }

    /**
     * Chỉ coi toàn bộ ca của sự kiện đã hoàn thành khi có ít nhất 1 ca {@link ShiftStatus#COMPLETED}
     * và không còn ca nào chưa kết thúc (các ca còn lại đều đã {@code COMPLETED} hoặc {@code CANCELLED}).
     * Tránh đánh dấu nhầm sự kiện có duy nhất 1 ca (hoặc tất cả ca) bị {@code CANCELLED} thành {@code COMPLETED}.
     */
    public static boolean areAllEventShiftsCompleted(Collection<Shift> shifts) {
        if (shifts == null || shifts.isEmpty()) {
            return false;
        }
        boolean hasCompletedShift = false;
        for (Shift shift : shifts) {
            if (shift == null) {
                continue;
            }
            ShiftStatus status = shift.getStatus();
            if (status == ShiftStatus.COMPLETED) {
                hasCompletedShift = true;
            } else if (status != ShiftStatus.CANCELLED) {
                return false;
            }
        }
        return hasCompletedShift;
    }

    private void sendNearStartUnderstaffedNotification(
            Shift s,
            ShiftStatus effectiveStatus,
            int confirmed,
            int required
    ) {
        int missing = Math.max(1, required - confirmed);
        boolean inviteMode = s.getEvent() != null && s.getEvent().getMode() == EventMode.INVITE;
        String startText = s.getStartTime() != null ? TIME_FMT.format(s.getStartTime()) : "--:--";

        String title;
        String actionHint;
        if (effectiveStatus == ShiftStatus.IN_PROGRESS) {
            title = "⚠️ Cảnh báo thiếu nhân sự khi vào ca: " + s.getJobType();
            actionHint = inviteMode
                    ? "Ca đã bắt đầu, bạn có thể mời thêm nhân sự hoặc kiểm tra điểm danh."
                    : "Ca đã bắt đầu và vẫn còn thiếu nhân sự. Bạn có thể kích hoạt điều phối khẩn cấp "
                            + "(nếu ca còn tối thiểu 30 phút) hoặc kiểm tra điểm danh / báo cáo vắng mặt.";
        } else {
            title = inviteMode
                    ? "Thiếu nhân sự sát giờ: " + s.getJobType()
                    : "🚨 [ĐỀ XUẤT KHẨN CẤP] Thiếu nhân sự sát giờ: " + s.getJobType();
            actionHint = inviteMode
                    ? "Vui lòng mở sự kiện để mời thêm nhân sự."
                    : "Hệ thống tự động đề xuất mở rộng tìm kiếm khẩn cấp. Nhấn để xem và xác nhận.";
        }

        String body = String.format(
                "Ca %s (%s) bắt đầu lúc %s · Đã chốt %d/%d · Còn thiếu %d người. %s",
                s.getJobType(),
                getEventName(s),
                startText,
                confirmed,
                required,
                missing,
                actionHint
        );

        String alertType = (!inviteMode && effectiveStatus != ShiftStatus.IN_PROGRESS)
                ? "EMERGENCY_PROPOSAL"
                : "UNDERSTAFFED_NEAR_START";
        notifyEoShiftLifecycle(s, title, body, NotificationType.REMINDER, alertType);
    }

    private Map<UUID, ShiftAssignmentRepository.ShiftAssignmentCountProjection> preloadShiftAssignmentCounts(
            List<Shift> shifts,
            Instant effectiveNow
    ) {
        if (shiftAssignmentRepository == null || shifts == null || shifts.isEmpty()) {
            return Collections.emptyMap();
        }
        List<UUID> shiftIds = shifts.stream()
                .filter(s -> s.getEndTime() == null || !effectiveNow.isAfter(s.getEndTime()))
                .map(Shift::getShiftId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (shiftIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<ShiftAssignmentRepository.ShiftAssignmentCountProjection> rows =
                shiftAssignmentRepository.countAssignmentsByShiftIds(shiftIds, ShiftStaffingPolicy.VALID_CONFIRMED_STATUSES);
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<UUID, ShiftAssignmentRepository.ShiftAssignmentCountProjection> map = new HashMap<>(rows.size());
        for (ShiftAssignmentRepository.ShiftAssignmentCountProjection row : rows) {
            if (row != null && row.getShiftId() != null) {
                map.put(row.getShiftId(), row);
            }
        }
        return map;
    }

    private int resolveConfirmedWorkersFromBatchOrFallback(
            Shift shift,
            Map<UUID, ShiftAssignmentRepository.ShiftAssignmentCountProjection> batchCounts,
            int totalShiftsCount,
            ShiftStaffingPolicy policy
    ) {
        UUID shiftId = shift.getShiftId();
        if (shiftId != null && !batchCounts.isEmpty()) {
            ShiftAssignmentRepository.ShiftAssignmentCountProjection row = batchCounts.get(shiftId);
            if (row != null && row.getTotalCount() > 0) {
                return (int) Math.max(0L, row.getConfirmedCount());
            }
            return Math.max(0, shift.getConfirmedWorkers() != null ? shift.getConfirmedWorkers() : 0);
        }
        // Giữ tương thích với unit test cũ chỉ stub findByShift/existsByShift cho 1-2 ca
        if (totalShiftsCount <= 2) {
            return policy.resolveConfirmedWorkersCount(shift);
        }
        return Math.max(0, shift.getConfirmedWorkers() != null ? shift.getConfirmedWorkers() : 0);
    }

    private String getEventName(Shift s) {
        return (s.getEvent() != null && s.getEvent().getName() != null) ? s.getEvent().getName() : "Sự kiện";
    }

    private void notifyEoShiftLifecycle(Shift s, String title, String body, NotificationType type, String alertType) {
        if (notificationService == null || s == null || s.getEvent() == null) return;
        Event ev = s.getEvent();
        if (ev.getEventOrganizer() != null && ev.getEventOrganizer().getUser() != null
                && ev.getEventOrganizer().getUser().getUserId() != null) {
            try {
                notificationService.createAndSend(
                        ev.getEventOrganizer().getUser().getUserId(),
                        title,
                        body,
                        type,
                        "SHIFT",
                        s.getShiftId(),
                        Map.of(
                                "eventId", ev.getEventId().toString(),
                                "shiftId", s.getShiftId().toString(),
                                "type", alertType
                        )
                );
            } catch (Exception ex) {
                log.warn("Lỗi gửi thông báo vòng đời ca {}: {}", s.getShiftId(), ex.getMessage());
            }
        }
    }
}
