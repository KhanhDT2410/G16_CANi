package com.cani.service;

import com.cani.dto.admin.noshow.*;
import com.cani.entity.*;
import com.cani.entity.enums.*;
import com.cani.exception.BadRequestException;
import com.cani.exception.ResourceNotFoundException;
import com.cani.repository.*;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class NoShowService {

    public static final int NO_SHOW_PENALTY_POINTS = 25;
    public static final int LOCK_THRESHOLD_RS = 20;
    public static final int NO_SHOW_GRACE_PERIOD_MINUTES = 30;

    private final NoShowRecordRepository noShowRecordRepository;
    private final ShiftAssignmentRepository shiftAssignmentRepository;
    private final AttendanceLogRepository attendanceLogRepository;
    private final WorkerRepository workerRepository;
    private final ShiftRepository shiftRepository;
    private final UserRepository userRepository;
    private final ReliabilityLogRepository reliabilityLogRepository;
    private final RsAppealRepository rsAppealRepository;
    private final WorkerGroupRepository workerGroupRepository;
    private final MatchingDispatchService matchingDispatchService;
    private final NotificationService notificationService;
    private final AuditLogService auditLogService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private DispatchProposalRepository dispatchProposalRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private ShiftStaffingPolicy shiftStaffingPolicy;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    @org.springframework.context.annotation.Lazy
    private WorkerGroupService workerGroupService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    @org.springframework.context.annotation.Lazy
    private DirectPaymentService directPaymentService;

    private ShiftStaffingPolicy getStaffingPolicy() {
        if (shiftStaffingPolicy != null) {
            return shiftStaffingPolicy;
        }
        return ShiftStaffingPolicy.withFallbackDependencies(
                shiftAssignmentRepository,
                dispatchProposalRepository
        );
    }

    /**
     * Đánh dấu một ca làm việc vi phạm No-show và thực hiện toàn bộ quy trình chế tài & điều phối thay thế.
     */
    @Transactional
    public NoShowResponseDto markNoShow(UUID assignmentId, NoShowDetectedBy detectedBy, UUID actorUserId, String notes) {
        ShiftAssignment assignment = shiftAssignmentRepository.findByIdForUpdate(assignmentId)
                .orElseGet(() -> shiftAssignmentRepository.findById(assignmentId)
                        .orElseThrow(() -> new ResourceNotFoundException("Phân công ca làm việc", "id", assignmentId)));

        if (noShowRecordRepository.existsByShiftAssignment_AssignmentId(assignmentId)
                || assignment.getStatus() == AssignmentStatus.NO_SHOW) {
            throw new BadRequestException("Ca làm việc này đã được ghi nhận vắng mặt không báo trước");
        }

        if (assignment.getStatus() == AssignmentStatus.COMPLETED || assignment.getStatus() == AssignmentStatus.CANCELLED) {
            throw new BadRequestException("Không thể đánh dấu vắng mặt không báo trước cho ca làm việc đã hoàn thành hoặc đã bị hủy");
        }

        // Kiểm tra log điểm danh
        Optional<AttendanceLog> attOpt = attendanceLogRepository.findByShiftAssignment_AssignmentId(assignmentId);
        if (attOpt.isPresent() && attOpt.get().getCheckinTime() != null) {
            throw new BadRequestException("Nhân sự đã thực hiện quét mã QR điểm danh, không thể đánh dấu vắng mặt không báo trước");
        }

        AttendanceLog attendanceLog = attOpt.orElseGet(() -> AttendanceLog.builder()
                .shiftAssignment(assignment)
                .worker(assignment.getWorker())
                .build());
        attendanceLog.setAttendanceStatus(AttendanceStatus.NO_SHOW);
        attendanceLogRepository.save(attendanceLog);

        // Cập nhật trạng thái assignment
        assignment.setStatus(AssignmentStatus.NO_SHOW);
        shiftAssignmentRepository.save(assignment);

        // Xóa bản ghi Payment chưa khai báo (nếu tồn tại từ dữ liệu cũ) để không tính công cho nhân sự vắng mặt
        if (directPaymentService != null) {
            directPaymentService.deleteUndeclaredPaymentForAssignment(assignmentId);
        }

        // Nếu assignment thuộc 1 Group -> đánh dấu cooldown no-show của Group (20 phút)
        markGroupNoShowCooldown(assignment.getGroupId());

        // Mở lại vị trí còn thiếu cho Shift và đánh giá điều kiện Emergency Dispatch theo thời gian thực
        Instant now = Instant.now();
        ShiftStaffingPolicy policy = getStaffingPolicy();
        Shift shift = assignment.getShift();
        if (shift != null && shift.getShiftId() != null) {
            shift = shiftRepository.findByIdForUpdate(shift.getShiftId()).orElse(shift);
        }

        ShiftStaffingPolicy.AutoEmergencyEligibility autoEligibility =
                new ShiftStaffingPolicy.AutoEmergencyEligibility(false, "Không tìm thấy ca làm việc.", null, 0, 0, 0, ShiftStaffingPolicy.DEFAULT_EMERGENCY_RADIUS_KM);

        if (shift != null) {
            if (shift.getConfirmedWorkers() != null && shift.getConfirmedWorkers() > 0) {
                shift.setConfirmedWorkers(shift.getConfirmedWorkers() - 1);
            }
            if (shift.getRemainingWorkers() != null) {
                shift.setRemainingWorkers(shift.getRemainingWorkers() + 1);
            }

            ShiftStatus effectiveStatus = policy.resolveEffectiveShiftStatus(shift, now);
            if (shift.getStatus() == ShiftStatus.FULLY_STAFFED) {
                shift.setStatus(effectiveStatus == ShiftStatus.IN_PROGRESS ? ShiftStatus.IN_PROGRESS : ShiftStatus.ACTIVE);
            } else if (effectiveStatus == ShiftStatus.IN_PROGRESS && shift.getStatus() == ShiftStatus.ACTIVE) {
                shift.setStatus(ShiftStatus.IN_PROGRESS);
            } else if (effectiveStatus == ShiftStatus.COMPLETED && shift.getStatus() != ShiftStatus.COMPLETED) {
                shift.setStatus(ShiftStatus.COMPLETED);
            }

            autoEligibility = policy.evaluateAutoEmergencyEligibility(shift, now);
            if (autoEligibility.eligible()) {
                shift.setEmergency(true);
                shift.setUnderstaffedAlertSent(true);
            } else if (autoEligibility.missingWorkers() <= 0
                    || effectiveStatus == ShiftStatus.COMPLETED
                    || effectiveStatus == ShiftStatus.CANCELLED) {
                shift.setEmergency(false);
                shift.setUnderstaffedAlertSent(false);
            }
            shiftRepository.save(shift);
        }

        // Chế tài điểm uy tín (RS) của Worker (-25 điểm) và cập nhật tổng số lần vắng mặt
        Worker worker = assignment.getWorker();
        int scoreBefore = worker.getReliabilityScore() != null ? worker.getReliabilityScore() : 100;
        int scoreAfter = Math.max(0, scoreBefore - NO_SHOW_PENALTY_POINTS);
        worker.setReliabilityScore(scoreAfter);
        worker.setTotalNoshows((worker.getTotalNoshows() != null ? worker.getTotalNoshows() : 0) + 1);
        workerRepository.save(worker);

        ReliabilityLog penaltyLog = ReliabilityLog.builder()
                .worker(worker)
                .changeAmount(-NO_SHOW_PENALTY_POINTS)
                .scoreBefore(scoreBefore)
                .scoreAfter(scoreAfter)
                .reason("Vắng mặt không báo trước ca trực: " + (shift.getJobType() != null ? shift.getJobType() : "Nhân sự sự kiện"))
                .referenceType("NO_SHOW")
                .referenceId(assignmentId)
                .build();
        penaltyLog = reliabilityLogRepository.save(penaltyLog);

        // Kiểm tra tự động khóa tài khoản nếu RS < 20 (UC-95)
        boolean isAccountLocked = false;
        User workerUser = worker.getUser();
        if (scoreAfter < LOCK_THRESHOLD_RS) {
            if (workerUser != null && workerUser.getStatus() != UserStatus.LOCKED) {
                workerUser.setStatus(UserStatus.LOCKED);
                userRepository.save(workerUser);
                isAccountLocked = true;
                log.warn("Tài khoản Worker {} tự động bị KHÓA do điểm RS giảm dưới 20 (hiện tại: {})",
                        workerUser.getEmail(), scoreAfter);
                // Nếu Worker bị khóa đang là Leader có Group Proposal PENDING -> tự động EXPIRED
                if (dispatchProposalRepository != null) {
                    List<DispatchProposal> leaderPending = dispatchProposalRepository
                            .findByWorker_WorkerIdAndStatusAndSource(
                                    worker.getWorkerId(), ProposalStatus.PENDING, AssignmentSource.GROUP);
                    if (leaderPending != null && !leaderPending.isEmpty()) {
                        Instant lockNow = Instant.now();
                        leaderPending.forEach(p -> {
                            p.setStatus(ProposalStatus.EXPIRED);
                            p.setRespondedAt(lockNow);
                        });
                        dispatchProposalRepository.saveAll(leaderPending);
                    }
                }
            }
        }

        // Đồng bộ lại điểm uy tín của các Worker Group mà worker tham gia
        if (workerGroupService != null) {
            try {
                workerGroupService.recalculateGroupMetricsForWorker(worker.getWorkerId());
            } catch (Exception ex) {
                log.warn("Không thể cập nhật metrics nhóm sau No-show: {}", ex.getMessage());
            }
        }

        // Lưu bản ghi No-show
        NoShowRecord record = NoShowRecord.builder()
                .shiftAssignment(assignment)
                .worker(worker)
                .shift(shift)
                .event(shift.getEvent())
                .detectedBy(detectedBy != null ? detectedBy : NoShowDetectedBy.ADMIN)
                .detectedAt(Instant.now())
                .reliabilityLog(penaltyLog)
                .penaltyAmount(NO_SHOW_PENALTY_POINTS)
                .isAccountLocked(isAccountLocked)
                .emergencyDispatched(false)
                .notes(notes)
                .build();

        // Kích hoạt Emergency Dispatch thực sự (bán kính mở rộng + ưu tiên khẩn cấp) khi đủ điều kiện
        boolean emergencyDispatched = false;
        if (shift != null && autoEligibility.eligible()) {
            try {
                int dispatched = matchingDispatchService.triggerEmergencyDispatchForSystem(shift.getShiftId(), null);
                emergencyDispatched = (dispatched > 0);
                log.info("Emergency Dispatch kích hoạt cho ca {} (radius={}km): gửi đề xuất tới {} ứng viên thay thế",
                        shift.getShiftId(), autoEligibility.effectiveRadiusKm(), dispatched);
            } catch (Exception e) {
                log.error("Lỗi khi kích hoạt Emergency Dispatch cho ca {}: {}", shift.getShiftId(), e.getMessage());
            }
        } else if (shift != null) {
            log.info("Bỏ qua Auto Emergency Dispatch cho ca {} sau No-show: {}",
                    shift.getShiftId(), autoEligibility.blockReason());
        }
        record.setEmergencyDispatched(emergencyDispatched);
        NoShowRecord savedRecord = noShowRecordRepository.save(record);

        // Gửi thông báo đến Nhân sự và Ban tổ chức (EO)
        if (workerUser != null) {
            String wTitle = "Cảnh báo vi phạm: Đánh dấu vắng mặt không báo trước";
            String wBody = String.format("Bạn bị đánh dấu vắng mặt không báo trước cho ca '%s' và bị trừ %d điểm uy tín (điểm hiện tại: %d). Bạn có 7 ngày để nộp kháng cáo nếu có lý do bất khả kháng.",
                    shift != null && shift.getJobType() != null ? shift.getJobType() : "Sự kiện", NO_SHOW_PENALTY_POINTS, scoreAfter);
            notificationService.sendNotification(workerUser, wTitle, wBody, NotificationType.ASSIGNMENT, "NO_SHOW", assignmentId);
        }

        if (shift != null && shift.getEvent() != null && shift.getEvent().getEventOrganizer() != null) {
            User eoUser = shift.getEvent().getEventOrganizer().getUser();
            if (eoUser != null) {
                String eoTitle = "Nhân sự vắng mặt không báo trước";
                String eoBody = autoEligibility.eligible()
                        ? String.format("Nhân sự %s đã bị đánh dấu vắng mặt không báo trước cho ca '%s' (hiện %d/%d người). Hệ thống đã tự động kích hoạt điều phối khẩn cấp tìm người thay thế.",
                                workerUser != null ? workerUser.getFullName() : "Nhân sự",
                                shift.getJobType() != null ? shift.getJobType() : "Sự kiện",
                                autoEligibility.confirmedWorkers(),
                                autoEligibility.requiredWorkers())
                        : String.format("Nhân sự %s đã bị đánh dấu vắng mặt không báo trước cho ca '%s'. (%s)",
                                workerUser != null ? workerUser.getFullName() : "Nhân sự",
                                shift.getJobType() != null ? shift.getJobType() : "Sự kiện",
                                autoEligibility.blockReason());
                if (eoUser.getUserId() != null && shift.getShiftId() != null && shift.getEvent().getEventId() != null) {
                    notificationService.createAndSend(
                            eoUser.getUserId(),
                            eoTitle,
                            eoBody,
                            NotificationType.ASSIGNMENT,
                            "SHIFT",
                            shift.getShiftId(),
                            Map.of(
                                    "eventId", shift.getEvent().getEventId().toString(),
                                    "shiftId", shift.getShiftId().toString(),
                                    "assignmentId", assignmentId.toString(),
                                    "type", autoEligibility.eligible() ? "EMERGENCY_AUTO_DISPATCH" : "NO_SHOW"
                            )
                    );
                } else {
                    notificationService.sendNotification(eoUser, eoTitle, eoBody, NotificationType.ASSIGNMENT, "NO_SHOW", assignmentId);
                }
            }
        }

        // Ghi Audit Log
        auditLogService.logAction(AuditLog.builder()
                .userId(actorUserId)
                .action("MARK_NO_SHOW")
                .entityType("SHIFT_ASSIGNMENT")
                .entityId(assignmentId)
                .newValues(String.format("{\"worker\":\"%s\",\"penalty\":%d,\"scoreBefore\":%d,\"scoreAfter\":%d,\"locked\":%s}",
                        workerUser != null ? workerUser.getEmail() : worker.getWorkerId(),
                        NO_SHOW_PENALTY_POINTS, scoreBefore, scoreAfter, isAccountLocked))
                .build());

        return toResponseDto(savedRecord);
    }

    /**
     * Đánh dấu cooldown no-show 20 phút cho Group (kênh group dispatch sẽ bỏ qua group này trong thời gian cooldown).
     */
    private void markGroupNoShowCooldown(UUID groupId) {
        if (groupId == null) {
            return;
        }
        workerGroupRepository.findById(groupId).ifPresent(group -> {
            group.setLastNoShowAt(Instant.now());
            workerGroupRepository.save(group);
            log.info("Đội {} bị đánh dấu no-show, cooldown 20 phút khỏi kênh group dispatch.", group.getName());
            if (group.getLeaderWorkerId() != null && notificationService != null) {
                workerRepository.findById(group.getLeaderWorkerId()).ifPresent(leader -> {
                    if (leader.getUser() != null && leader.getUser().getUserId() != null) {
                        try {
                            notificationService.createAndSend(
                                    leader.getUser().getUserId(),
                                    "⚠️ Thành viên đội vắng mặt không báo trước",
                                    "Một thành viên trong đội \"" + group.getName()
                                            + "\" vừa bị ghi nhận No-Show. Bạn có thể cử thành viên dự bị trong đội thế chỗ ngay nếu ca còn thời gian.",
                                    NotificationType.GROUP,
                                    "WORKER_GROUP",
                                    groupId,
                                    Map.of("groupId", groupId.toString(), "type", "GROUP_MEMBER_NO_SHOW"));
                        } catch (Exception ex) {
                            log.warn("Không thể gửi cảnh báo No-Show tới Leader đội {}: {}", groupId, ex.getMessage());
                        }
                    }
                });
            }
        });
    }

    /**
     * Tiến trình quét tự động các ca vi phạm No-show (chạy định kỳ mỗi 10 phút).
     */
    @Scheduled(cron = "0 */10 * * * *")
    @Transactional
    public NoShowScanResultDto scanAndProcessNoShows() {
        Instant thresholdTime = Instant.now().minus(Duration.ofMinutes(NO_SHOW_GRACE_PERIOD_MINUTES));
        List<ShiftAssignment> candidates = shiftAssignmentRepository.findPotentialNoShows(
                AssignmentStatus.CONFIRMED, thresholdTime
        );

        int scanned = candidates.size();
        int marked = 0;
        int dispatched = 0;
        int locked = 0;

        for (ShiftAssignment sa : candidates) {
            Shift candidateShift = sa.getShift();
            if (candidateShift != null && candidateShift.getStatus() == ShiftStatus.CANCELLED) {
                continue;
            }
            Optional<AttendanceLog> attOpt = attendanceLogRepository.findByShiftAssignment_AssignmentId(sa.getAssignmentId());
            if (attOpt.isPresent() && attOpt.get().getCheckinTime() != null) {
                continue;
            }
            if (noShowRecordRepository.existsByShiftAssignment_AssignmentId(sa.getAssignmentId())) {
                continue;
            }

            try {
                NoShowResponseDto result = markNoShow(
                        sa.getAssignmentId(),
                        NoShowDetectedBy.SYSTEM_CRON,
                        null,
                        "Hệ thống tự động phát hiện vắng mặt sau 30 phút bắt đầu ca"
                );
                marked++;
                if (Boolean.TRUE.equals(result.getEmergencyDispatched())) dispatched++;
                if (Boolean.TRUE.equals(result.getIsAccountLocked())) locked++;
            } catch (Exception e) {
                log.error("Lỗi khi xử lý No-show tự động cho assignment {}: {}", sa.getAssignmentId(), e.getMessage());
            }
        }

        if (marked > 0) {
            auditLogService.logAction(AuditLog.builder()
                    .action("AUTO_NO_SHOW_SCAN")
                    .entityType("SYSTEM")
                    .newValues(String.format("{\"marked\":%d,\"dispatched\":%d,\"locked\":%d}",
                            marked, dispatched, locked))
                    .build());
        }

        return NoShowScanResultDto.builder()
                .totalCandidatesScanned(scanned)
                .totalMarkedNoShow(marked)
                .totalEmergencyDispatched(dispatched)
                .totalAccountsLocked(locked)
                .scannedAt(Instant.now())
                .message(String.format("Đã quét %d ca tiềm năng, phát hiện và xử lý %d ca vắng mặt không báo trước.", scanned, marked))
                .build();
    }

    /**
     * Lấy danh sách phân trang các ca No-show kèm bộ lọc.
     */
    @Transactional(readOnly = true)
    public Page<NoShowResponseDto> getNoShows(NoShowFilterRequestDto filter) {
        Pageable pageable = PageRequest.of(
                Math.max(0, filter.getPage()),
                Math.max(1, Math.min(filter.getSize(), 100)),
                Sort.by(Sort.Direction.DESC, "detectedAt")
        );

        Specification<NoShowRecord> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (filter.getWorkerId() != null) {
                predicates.add(cb.equal(root.get("worker").get("workerId"), filter.getWorkerId()));
            }

            if (filter.getEventId() != null) {
                predicates.add(cb.equal(root.get("event").get("eventId"), filter.getEventId()));
            }

            if (filter.getFromDate() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("detectedAt"), filter.getFromDate()));
            }

            if (filter.getToDate() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("detectedAt"), filter.getToDate()));
            }

            if (filter.getKeyword() != null && !filter.getKeyword().isBlank()) {
                String kw = "%" + filter.getKeyword().trim().toLowerCase() + "%";
                Predicate nameMatch = cb.like(cb.lower(root.get("worker").get("user").get("fullName")), kw);
                Predicate emailMatch = cb.like(cb.lower(root.get("worker").get("user").get("email")), kw);
                Predicate roleMatch = cb.like(cb.lower(root.get("shift").get("jobType")), kw);
                Predicate eventMatch = cb.like(cb.lower(root.get("event").get("name")), kw);
                predicates.add(cb.or(nameMatch, emailMatch, roleMatch, eventMatch));
            }

            return predicates.isEmpty() ? cb.conjunction() : cb.and(predicates.toArray(new Predicate[0]));
        };

        return noShowRecordRepository.findAll(spec, pageable).map(this::toResponseDto);
    }

    /**
     * Lấy chi tiết một bản ghi No-show theo ID.
     */
    @Transactional(readOnly = true)
    public NoShowResponseDto getNoShowDetail(UUID noShowId) {
        NoShowRecord record = noShowRecordRepository.findById(noShowId)
                .orElseThrow(() -> new ResourceNotFoundException("Bản ghi vắng mặt không báo trước", "id", noShowId));
        return toResponseDto(record);
    }

    /**
     * Lấy danh sách các phân công đang ở trạng thái CONFIRMED (chưa điểm danh) để Admin/CSKH chọn đánh dấu No-show.
     */
    @Transactional(readOnly = true)
    public List<NoShowCandidateDto> getCandidateAssignments(String keyword) {
        String kw = keyword != null ? keyword.trim().toLowerCase() : "";
        List<ShiftAssignment> confirmed = shiftAssignmentRepository.findAllWithDetailsByStatus(AssignmentStatus.CONFIRMED);
        if (confirmed == null || confirmed.isEmpty()) {
            return List.of();
        }
        return confirmed.stream()
                .filter(sa -> {
                    Optional<AttendanceLog> att = attendanceLogRepository.findByShiftAssignment_AssignmentId(sa.getAssignmentId());
                    if (att.isPresent() && att.get().getCheckinTime() != null) {
                        return false;
                    }
                    if (kw.isEmpty()) {
                        return true;
                    }
                    User u = sa.getWorker() != null ? sa.getWorker().getUser() : null;
                    Shift s = sa.getShift();
                    Event e = s != null ? s.getEvent() : null;
                    String name = u != null && u.getFullName() != null ? u.getFullName().toLowerCase() : "";
                    String email = u != null && u.getEmail() != null ? u.getEmail().toLowerCase() : "";
                    String role = s != null && s.getJobType() != null ? s.getJobType().toLowerCase() : "";
                    String eventName = e != null && e.getName() != null ? e.getName().toLowerCase() : "";
                    String idStr = sa.getAssignmentId() != null ? sa.getAssignmentId().toString().toLowerCase() : "";
                    return name.contains(kw) || email.contains(kw) || role.contains(kw) || eventName.contains(kw) || idStr.contains(kw);
                })
                .limit(100)
                .map(sa -> {
                    Worker w = sa.getWorker();
                    User u = w != null ? w.getUser() : null;
                    Shift s = sa.getShift();
                    Event e = s != null ? s.getEvent() : null;
                    String shiftCode = null;
                    if (s != null && s.getShiftId() != null) {
                        String hex = s.getShiftId().toString().replace("-", "").toUpperCase();
                        shiftCode = "SH-" + hex.substring(0, Math.min(6, hex.length()));
                    }
                    return NoShowCandidateDto.builder()
                            .assignmentId(sa.getAssignmentId())
                            .workerId(w != null ? w.getWorkerId() : null)
                            .workerName(u != null ? u.getFullName() : "Nhân sự")
                            .workerEmail(u != null ? u.getEmail() : "")
                            .workerPhone(u != null ? u.getPhone() : null)
                            .shiftId(s != null ? s.getShiftId() : null)
                            .shiftCode(shiftCode)
                            .shiftRole(s != null ? s.getJobType() : "Ca trực")
                            .eventId(e != null ? e.getEventId() : null)
                            .eventName(e != null ? e.getName() : "Sự kiện")
                            .shiftStartTime(s != null ? s.getStartTime() : null)
                            .shiftEndTime(s != null ? s.getEndTime() : null)
                            .assignmentStatus(sa.getStatus() != null ? sa.getStatus().name() : "CONFIRMED")
                            .build();
                })
                .toList();
    }

    /**
     * Cập nhật ghi chú hồ sơ No-show hoặc kích hoạt điều phối nhân sự thay thế khẩn cấp.
     */
    @Transactional
    public NoShowResponseDto updateNoShowRecord(UUID noShowId, UpdateNoShowRequestDto req, UUID actorUserId) {
        NoShowRecord record = noShowRecordRepository.findById(noShowId)
                .orElseThrow(() -> new ResourceNotFoundException("Bản ghi vắng mặt không báo trước", "id", noShowId));

        String oldNotes = record.getNotes();
        if (req != null && req.getNotes() != null) {
            record.setNotes(req.getNotes().trim());
        }

        boolean dispatchedNow = false;
        if (req != null && Boolean.TRUE.equals(req.getTriggerReplacement())) {
            Shift shift = record.getShift();
            if (shift != null && shift.getShiftId() != null) {
                if (shift.getStatus() == ShiftStatus.COMPLETED || shift.getStatus() == ShiftStatus.CANCELLED || shift.getStatus() == ShiftStatus.SUSPENDED) {
                    throw new BadRequestException("Ca làm việc hiện ở trạng thái " + shift.getStatus() + ", không thể điều phối thay thế.");
                }
                shift.setEmergency(true);
                shiftRepository.save(shift);
                try {
                    int sent = matchingDispatchService.triggerEmergencyDispatchForSystem(shift.getShiftId(), null);
                    dispatchedNow = true;
                    record.setEmergencyDispatched(true);
                    log.info("Admin {} kích hoạt điều phối thay thế cho NoShow {}, gửi {} đề xuất.", actorUserId, noShowId, sent);
                } catch (Exception e) {
                    log.warn("Lỗi khi điều phối thay thế từ NoShow {}: {}", noShowId, e.getMessage());
                    record.setEmergencyDispatched(true);
                    dispatchedNow = true;
                }
            }
        }

        NoShowRecord saved = noShowRecordRepository.save(record);

        auditLogService.logAction(AuditLog.builder()
                .userId(actorUserId)
                .action("UPDATE_NO_SHOW_RECORD")
                .entityType("NO_SHOW_RECORD")
                .entityId(noShowId)
                .oldValues(oldNotes != null ? String.format("{\"notes\":\"%s\"}", oldNotes.replace("\"", "\\\"")) : null)
                .newValues(String.format("{\"notes\":\"%s\",\"replacementTriggered\":%s}",
                        saved.getNotes() != null ? saved.getNotes().replace("\"", "\\\"") : "",
                        dispatchedNow))
                .build());

        return toResponseDto(saved);
    }

    /**
     * Lấy số liệu thống kê tổng hợp No-show.
     */
    @Transactional(readOnly = true)
    public NoShowStatsDto getNoShowStats() {
        long total = noShowRecordRepository.count();
        long locked = noShowRecordRepository.countByIsAccountLockedTrue();
        Long totalRs = noShowRecordRepository.sumTotalPenaltyPoints();

        Instant startOfDay = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.DAYS);
        Instant endOfDay = startOfDay.plus(Duration.ofDays(1));
        long today = noShowRecordRepository.countByDetectedAtBetween(startOfDay, endOfDay);

        Instant startOfMonth = Instant.now().minus(Duration.ofDays(30));
        long month = noShowRecordRepository.countByDetectedAtBetween(startOfMonth, Instant.now());

        return NoShowStatsDto.builder()
                .totalNoShows(total)
                .noShowsToday(today)
                .noShowsThisMonth(month)
                .totalRsDeducted(totalRs != null ? totalRs : 0L)
                .totalAccountsLocked(locked)
                .build();
    }

    private NoShowResponseDto toResponseDto(NoShowRecord record) {
        Worker worker = record.getWorker();
        User user = worker != null ? worker.getUser() : null;
        Shift shift = record.getShift();
        Event event = record.getEvent();
        ReliabilityLog relLog = record.getReliabilityLog();

        UUID appealId = null;
        String appealStatus = null;
        if (relLog != null) {
            Optional<RsAppeal> appealOpt = rsAppealRepository.findByReliabilityLog_LogId(relLog.getLogId());
            if (appealOpt.isPresent()) {
                appealId = appealOpt.get().getId();
                appealStatus = appealOpt.get().getStatus().name();
            }
        }

        return NoShowResponseDto.builder()
                .id(record.getId())
                .assignmentId(record.getShiftAssignment() != null ? record.getShiftAssignment().getAssignmentId() : null)
                .workerId(worker != null ? worker.getWorkerId() : null)
                .workerUserId(user != null ? user.getUserId() : null)
                .workerName(user != null ? user.getFullName() : "N/A")
                .workerEmail(user != null ? user.getEmail() : "N/A")
                .workerPhone(user != null ? user.getPhone() : null)
                .workerAvatar(user != null ? user.getAvatarUrl() : null)
                .shiftId(shift != null ? shift.getShiftId() : null)
                .shiftRole(shift != null ? shift.getJobType() : "N/A")
                .eventId(event != null ? event.getEventId() : null)
                .eventName(event != null ? event.getName() : "N/A")
                .shiftStartTime(shift != null ? shift.getStartTime() : null)
                .shiftEndTime(shift != null ? shift.getEndTime() : null)
                .detectedBy(record.getDetectedBy())
                .detectedAt(record.getDetectedAt())
                .penaltyAmount(record.getPenaltyAmount())
                .reliabilityScoreBefore(relLog != null ? relLog.getScoreBefore() : null)
                .reliabilityScoreAfter(relLog != null ? relLog.getScoreAfter() : null)
                .isAccountLocked(record.getIsAccountLocked())
                .emergencyDispatched(record.getEmergencyDispatched())
                .notes(record.getNotes())
                .appealId(appealId)
                .appealStatus(appealStatus)
                .createdAt(record.getCreatedAt())
                .build();
    }
}
