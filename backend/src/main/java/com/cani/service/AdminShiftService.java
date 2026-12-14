package com.cani.service;

import com.cani.dto.admin.shift.AdminShiftDetailDto;
import com.cani.dto.admin.shift.AdminShiftSummaryDto;
import com.cani.dto.admin.shift.AdminShiftWorkerDto;
import com.cani.entity.*;
import com.cani.entity.enums.AssignmentStatus;
import com.cani.entity.enums.NotificationType;
import com.cani.entity.enums.PaymentStatus;
import com.cani.entity.enums.ProposalStatus;
import com.cani.entity.enums.ShiftStatus;
import com.cani.exception.BadRequestException;
import com.cani.exception.ResourceNotFoundException;
import com.cani.repository.AttendanceLogRepository;
import com.cani.repository.PaymentRepository;
import com.cani.repository.ShiftAssignmentRepository;
import com.cani.repository.ShiftRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class AdminShiftService {

    private final ShiftRepository shiftRepository;
    private final ShiftAssignmentRepository shiftAssignmentRepository;
    private final AttendanceLogRepository attendanceLogRepository;
    private final PaymentRepository paymentRepository;
    private final AuditLogService auditLogService;
    private final NotificationService notificationService;
    private final ObjectMapper objectMapper;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.cani.repository.EventRepository eventRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.cani.repository.DispatchProposalRepository dispatchProposalRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    @org.springframework.context.annotation.Lazy
    private DirectPaymentService directPaymentService;

    /**
     * Lấy danh sách ca làm việc cho Admin & CSKH (hỗ trợ lọc từ khóa và trạng thái, có phân trang).
     */
    public Page<AdminShiftSummaryDto> getShifts(String query, ShiftStatus status, Pageable pageable) {
        String q = query != null ? query.trim().toLowerCase() : "";

        // Đường nhanh: phân trang trực tiếp trên DB kèm JOIN FETCH khi không có bộ lọc chuỗi/trạng thái
        if (q.isEmpty() && status == null && pageable != null) {
            Page<Shift> page = shiftRepository.findAllPageWithEventDetails(pageable);
            List<AdminShiftSummaryDto> content = page.getContent().stream()
                    .map(this::toSummaryDto)
                    .collect(Collectors.toList());
            return new PageImpl<>(content, pageable, page.getTotalElements());
        }

        List<Shift> allShifts = shiftRepository.findAllWithEventDetails();

        List<Shift> filtered = allShifts.stream()
                .filter(s -> {
                    ShiftStatus effectiveStatus = resolveRealtimeStatus(s);
                    if (status != null && effectiveStatus != status) {
                        return false;
                    }
                    if (q.isEmpty()) {
                        return true;
                    }
                    String code = formatShiftCode(s.getShiftId()).toLowerCase();
                    String jobType = s.getJobType() != null ? s.getJobType().toLowerCase() : "";
                    String eventName = s.getEvent() != null && s.getEvent().getName() != null
                            ? s.getEvent().getName().toLowerCase() : "";
                    String eoName = "";
                    String eoPhone = "";
                    if (s.getEvent() != null && s.getEvent().getEventOrganizer() != null
                            && s.getEvent().getEventOrganizer().getUser() != null) {
                        User eoUser = s.getEvent().getEventOrganizer().getUser();
                        eoName = eoUser.getFullName() != null ? eoUser.getFullName().toLowerCase() : "";
                        eoPhone = eoUser.getPhone() != null ? eoUser.getPhone().toLowerCase() : "";
                    }
                    return code.contains(q) || jobType.contains(q) || eventName.contains(q)
                            || eoName.contains(q) || eoPhone.contains(q);
                })
                .collect(Collectors.toList());

        int start = (int) pageable.getOffset();
        int end = Math.min((start + pageable.getPageSize()), filtered.size());
        List<AdminShiftSummaryDto> pageContent = new ArrayList<>();

        if (start <= end && start < filtered.size()) {
            pageContent = filtered.subList(start, end).stream()
                    .map(this::toSummaryDto)
                    .collect(Collectors.toList());
        }

        return new PageImpl<>(pageContent, pageable, filtered.size());
    }

    /**
     * Xem chi tiết ca làm việc kèm danh sách Worker tham gia.
     */
    public AdminShiftDetailDto getShiftDetail(UUID shiftId) {
        // Lấy thông tin ca làm việc và danh sách nhân sự được phân công
        Shift shift = shiftRepository.findWithEventDetailsByShiftId(shiftId)
                .or(() -> shiftRepository.findById(shiftId))
                .orElseThrow(() -> new ResourceNotFoundException("Ca làm việc", "id", shiftId));

        List<ShiftAssignment> assignments = shiftAssignmentRepository.findByShift_ShiftId(shiftId);

        // Nạp hàng loạt (batch) nhật ký điểm danh theo assignmentIds để tránh lỗi N+1 query
        List<UUID> assignmentIds = assignments.stream()
                .map(ShiftAssignment::getAssignmentId)
                .filter(Objects::nonNull)
                .toList();
        Map<UUID, AttendanceLog> attByAssignmentId = new HashMap<>();
        boolean hasBatchAtt = false;
        if (!assignmentIds.isEmpty()) {
            List<AttendanceLog> batchLogs = attendanceLogRepository.findByShiftAssignment_AssignmentIdIn(assignmentIds);
            if (batchLogs != null && (!batchLogs.isEmpty() || assignmentIds.size() > 1)) {
                hasBatchAtt = true;
                for (AttendanceLog al : batchLogs) {
                    if (al != null
                            && al.getShiftAssignment() != null
                            && al.getShiftAssignment().getAssignmentId() != null) {
                        attByAssignmentId.putIfAbsent(al.getShiftAssignment().getAssignmentId(), al);
                    }
                }
            }
        }
        final boolean useBatchAtt = hasBatchAtt;

        // Chuyển đổi từng phân công sang DTO kèm trạng thái điểm danh tương ứng
        List<AdminShiftWorkerDto> workers = assignments.stream()
                .map(sa -> {
                    Worker w = sa.getWorker();
                    User u = w != null ? w.getUser() : null;

                    Optional<AttendanceLog> attLog = useBatchAtt
                            ? Optional.ofNullable(attByAssignmentId.get(sa.getAssignmentId()))
                            : attendanceLogRepository.findByShiftAssignment_AssignmentId(sa.getAssignmentId());

                    String attendanceStatus = attLog
                            .map(al -> al.getAttendanceStatus() != null
                                    ? al.getAttendanceStatus().name()
                                    : "NONE")
                            .orElse("NONE");

                    return AdminShiftWorkerDto.builder()
                            .assignmentId(sa.getAssignmentId())
                            .workerId(w != null ? w.getWorkerId() : null)
                            .userId(u != null ? u.getUserId() : null)
                            .workerName(u != null ? u.getFullName() : "Nhân viên CANi")
                            .workerPhone(u != null ? u.getPhone() : "—")
                            .workerEmail(u != null ? u.getEmail() : "—")
                            .avatarUrl(u != null ? u.getAvatarUrl() : null)
                            .status(sa.getStatus())
                            .isGroupLeader(sa.getIsGroupLeader())
                            .checkinTime(attLog.map(AttendanceLog::getCheckinTime).orElse(null))
                            .checkoutTime(attLog.map(AttendanceLog::getCheckoutTime).orElse(null))
                            .attendanceStatus(attendanceStatus)
                            .checklistProgress(sa.getChecklistProgress())
                            .proofImageUrl(attLog.map(AttendanceLog::getProofImageUrl).orElse(null))
                            .isOnTime(attLog.map(AttendanceLog::getIsOnTime).orElse(null))
                            .eoConfirmed(sa.getEoConfirmed())
                            .eoConfirmedAt(sa.getEoConfirmedAt())
                            .build();
                })
                .collect(Collectors.toList());

        Event event = shift.getEvent();
        EventOrganizer eo = event != null ? event.getEventOrganizer() : null;
        User eoUser = eo != null ? eo.getUser() : null;

        PaymentStatus paymentStatus = null;
        List<Payment> shiftPayments = paymentRepository.findByShiftId(shiftId);
        if (!shiftPayments.isEmpty()) {
            paymentStatus = shiftPayments.get(shiftPayments.size() - 1).getStatus();
        }

        return AdminShiftDetailDto.builder()
                .shiftId(shift.getShiftId())
                .shiftCode(formatShiftCode(shift.getShiftId()))
                .eventId(event != null ? event.getEventId() : null)
                .eventName(event != null ? event.getName() : "Sự kiện")
                .eventDescription(event != null ? event.getDescription() : null)
                .jobType(shift.getJobType())
                .description(shift.getDescription())
                .eventDate(event != null ? event.getEventDate() : null)
                .startTime(shift.getStartTime())
                .endTime(shift.getEndTime())
                .venueAddress(shift.getLocationAddress() != null ? shift.getLocationAddress()
                        : (event != null ? event.getVenueAddress() : "—"))
                .locationLat(shift.getLocationLat())
                .locationLng(shift.getLocationLng())
                .eoUserId(eoUser != null ? eoUser.getUserId() : null)
                .eoName(eoUser != null ? eoUser.getFullName() : "Nhà tổ chức")
                .eoPhone(eoUser != null ? eoUser.getPhone() : "—")
                .eoEmail(eoUser != null ? eoUser.getEmail() : "—")
                .companyName(eo != null ? eo.getCompanyName() : null)
                .requiredWorkers(shift.getRequiredWorkers())
                .confirmedWorkers(shift.getConfirmedWorkers())
                .remainingWorkers(shift.getRemainingWorkers())
                .hourlyWage(shift.getHourlyWage())
                .allowance(shift.getAllowance())
                .totalCost(shift.getTotalCost())
                .status(resolveRealtimeStatus(shift))
                .minReliabilityScore(shift.getMinReliabilityScore())
                .dressCode(shift.getDressCode())
                .checklist(shift.getChecklist())
                .paymentStatus(paymentStatus)
                .adminNote(shift.getAdminNote())
                .cancellationReason(shift.getCancellationReason())
                .cancelledBy(shift.getCancelledBy())
                .suspendedAt(shift.getSuspendedAt())
                .createdAt(shift.getCreatedAt())
                .workers(workers)
                .build();
    }

    /**
     * Hủy ca cưỡng chế (Admin Force Cancel Shift)
     */
    @Transactional
    public AdminShiftDetailDto cancelShift(UUID adminUserId, UUID shiftId, String reason) {
        Shift shift = shiftRepository.findByIdForUpdate(shiftId)
                .orElseThrow(() -> new ResourceNotFoundException("Ca làm việc", "id", shiftId));

        if (shift.getStatus() == ShiftStatus.COMPLETED) {
            throw new BadRequestException("Không thể hủy ca làm việc đã hoàn thành.");
        }
        if (shift.getStatus() == ShiftStatus.CANCELLED) {
            throw new BadRequestException("Ca làm việc này đã được hủy trước đó.");
        }

        ShiftStatus oldStatus = shift.getStatus();
        Instant now = Instant.now();
        int reqWorkers = shift.getRequiredWorkers() != null ? Math.max(0, shift.getRequiredWorkers()) : 0;
        int confirmedBeforeCancel = shift.getConfirmedWorkers() != null ? Math.max(0, shift.getConfirmedWorkers()) : 0;
        BigDecimal cancelledShiftCost = shift.getTotalCost() != null
                ? shift.getTotalCost().max(BigDecimal.ZERO)
                : BigDecimal.ZERO;

        shift.setStatus(ShiftStatus.CANCELLED);
        shift.setCancelledBy(adminUserId);
        shift.setCancellationReason(reason);
        shift.setEmergency(false);

        // Hủy toàn bộ Assignment đang hoạt động của ca
        List<ShiftAssignment> assignments = shiftAssignmentRepository.findByShift_ShiftId(shiftId);
        String eventName = shift.getEvent() != null ? shift.getEvent().getName() : "Sự kiện";
        int cancelledConfirmedCount = 0;

        for (ShiftAssignment sa : assignments) {
            if (sa.getStatus() != AssignmentStatus.COMPLETED && sa.getStatus() != AssignmentStatus.CANCELLED) {
                if (sa.getStatus() == AssignmentStatus.CONFIRMED || sa.getStatus() == AssignmentStatus.CHECKED_IN) {
                    cancelledConfirmedCount++;
                }
                sa.setStatus(AssignmentStatus.CANCELLED);
                sa.setCancellationReason("Ban quản trị hủy ca cưỡng chế: " + reason);
                sa.setCancelledBy(adminUserId);
                sa.setCancelledAt(now);
                sa.setCancellationType("ADMIN_FORCE_CANCEL");
                shiftAssignmentRepository.save(sa);

                if (directPaymentService != null) {
                    directPaymentService.deleteUndeclaredPaymentForAssignment(sa.getAssignmentId());
                }

                // Thông báo tới từng Worker
                if (sa.getWorker() != null && sa.getWorker().getUser() != null) {
                    try {
                        notificationService.createAndSend(
                                sa.getWorker().getUser().getUserId(),
                                "Ca làm việc đã bị hủy",
                                "Ca làm việc \"" + shift.getJobType() + "\" (" + eventName
                                        + ") đã bị Ban quản trị hủy. Lịch làm việc của bạn đã được giải phóng.",
                                NotificationType.ASSIGNMENT,
                                "SHIFT",
                                shiftId,
                                Map.of("shiftId", shiftId.toString(), "reason", reason)
                        );
                    } catch (Exception e) {
                        log.warn(
                                "Không thể gửi thông báo hủy ca tới Worker {}: {}",
                                sa.getWorker().getWorkerId(),
                                e.getMessage()
                        );
                    }
                }
            }
        }

        // Hủy các đề xuất (DispatchProposal) đang chờ phản hồi của ca này
        if (dispatchProposalRepository != null) {
            List<DispatchProposal> pendingProposals = dispatchProposalRepository.findByShift_ShiftId(shiftId);
            for (DispatchProposal dp : pendingProposals) {
                if (dp.getStatus() == ProposalStatus.PENDING) {
                    dp.setStatus(ProposalStatus.EXPIRED);
                    dispatchProposalRepository.save(dp);
                }
            }
        }

        // Cập nhật lại số lượng nhân sự trên Shift và Event
        shift.setConfirmedWorkers(0);
        shift.setRemainingWorkers(reqWorkers);
        shift = shiftRepository.save(shift);

        Event event = shift.getEvent();
        recalculateEventAggregatesAfterShiftCancel(
                event,
                shiftId,
                reqWorkers,
                Math.max(confirmedBeforeCancel, cancelledConfirmedCount),
                cancelledShiftCost);
        if (event != null && event.getEventOrganizer() != null && event.getEventOrganizer().getUser() != null) {
            UUID eoUserId = event.getEventOrganizer().getUser().getUserId();
            try {
                notificationService.createAndSend(
                        eoUserId,
                        "Ca làm việc bị hủy cưỡng chế bởi Quản trị viên",
                        "Ca \"" + shift.getJobType() + "\" thuộc sự kiện \"" + eventName
                                + "\" đã bị Ban quản trị hủy cưỡng chế. Lý do: " + reason,
                        NotificationType.SYSTEM,
                        "SHIFT",
                        shiftId,
                        Map.of("shiftId", shiftId.toString(), "reason", reason)
                );
            } catch (Exception e) {
                log.warn("Không thể gửi thông báo hủy ca tới EO {}: {}", eoUserId, e.getMessage());
            }
        }

        recordAuditLog(adminUserId, shiftId, "ADMIN_FORCE_CANCEL_SHIFT",
                Map.of("status", oldStatus.name()),
                Map.of("status", ShiftStatus.CANCELLED.name(), "reason", reason));

        log.info("Admin {} đã hủy cưỡng chế ca làm việc {}. Lý do: {}", adminUserId, shiftId, reason);
        return getShiftDetail(shiftId);
    }

    private void recalculateEventAggregatesAfterShiftCancel(
            Event event,
            UUID cancelledShiftId,
            int cancelledRequiredWorkers,
            int cancelledConfirmedWorkers,
            BigDecimal cancelledShiftCost) {
        if (event == null || eventRepository == null) {
            return;
        }
        List<Shift> eventShifts = (event.getEventId() != null)
                ? shiftRepository.findByEvent_EventId(event.getEventId())
                : Collections.emptyList();

        if (eventShifts != null && !eventShifts.isEmpty()) {
            List<Shift> activeShifts = eventShifts.stream()
                    .filter(Objects::nonNull)
                    .filter(s -> s.getStatus() != ShiftStatus.CANCELLED
                            && !Objects.equals(s.getShiftId(), cancelledShiftId))
                    .toList();
            event.setTotalShifts(activeShifts.size());
            event.setTotalRequiredWorkers(activeShifts.stream()
                    .mapToInt(s -> s.getRequiredWorkers() != null ? Math.max(0, s.getRequiredWorkers()) : 0)
                    .sum());
            event.setTotalConfirmedWorkers(activeShifts.stream()
                    .mapToInt(s -> s.getConfirmedWorkers() != null ? Math.max(0, s.getConfirmedWorkers()) : 0)
                    .sum());
            event.setTotalEstimatedCost(activeShifts.stream()
                    .map(s -> s.getTotalCost() != null ? s.getTotalCost().max(BigDecimal.ZERO) : BigDecimal.ZERO)
                    .reduce(BigDecimal.ZERO, BigDecimal::add));
        } else {
            int currentShifts = event.getTotalShifts() != null ? event.getTotalShifts() : 0;
            int currentRequired = event.getTotalRequiredWorkers() != null ? event.getTotalRequiredWorkers() : 0;
            int currentConfirmed = event.getTotalConfirmedWorkers() != null ? event.getTotalConfirmedWorkers() : 0;
            BigDecimal currentCost = event.getTotalEstimatedCost() != null
                    ? event.getTotalEstimatedCost()
                    : BigDecimal.ZERO;

            event.setTotalShifts(Math.max(0, currentShifts - 1));
            event.setTotalRequiredWorkers(Math.max(0, currentRequired - Math.max(0, cancelledRequiredWorkers)));
            event.setTotalConfirmedWorkers(Math.max(0, currentConfirmed - Math.max(0, cancelledConfirmedWorkers)));
            event.setTotalEstimatedCost(currentCost.subtract(
                    cancelledShiftCost != null ? cancelledShiftCost.max(BigDecimal.ZERO) : BigDecimal.ZERO)
                    .max(BigDecimal.ZERO));
        }
        eventRepository.save(event);
    }

    /**
     * Tạm đình chỉ ca làm việc (Admin Suspend Shift)
     */
    @Transactional
    public AdminShiftDetailDto suspendShift(UUID adminUserId, UUID shiftId, String reason) {
        Shift shift = shiftRepository.findByIdForUpdate(shiftId)
                .orElseThrow(() -> new ResourceNotFoundException("Ca làm việc", "id", shiftId));

        if (shift.getStatus() == ShiftStatus.COMPLETED || shift.getStatus() == ShiftStatus.CANCELLED) {
            throw new BadRequestException("Chỉ có thể tạm đình chỉ ca đang hoạt động hoặc đang tuyển.");
        }
        if (shift.getStatus() == ShiftStatus.SUSPENDED) {
            throw new BadRequestException("Ca làm việc này đang trong trạng thái tạm đình chỉ.");
        }

        ShiftStatus oldStatus = shift.getStatus();
        shift.setStatus(ShiftStatus.SUSPENDED);
        shift.setAdminNote(reason);
        shift.setSuspendedAt(Instant.now());
        shift.setEmergency(false);
        shift = shiftRepository.save(shift);

        Event event = shift.getEvent();
        String eventName = event != null ? event.getName() : "Sự kiện";

        if (event != null && event.getEventOrganizer() != null && event.getEventOrganizer().getUser() != null) {
            UUID eoUserId = event.getEventOrganizer().getUser().getUserId();
            try {
                notificationService.createAndSend(
                        eoUserId,
                        "Ca làm việc bị tạm đình chỉ",
                        "Ca \"" + shift.getJobType() + "\" thuộc sự kiện \"" + eventName
                                + "\" đã bị Ban quản trị tạm đình chỉ để rà soát. Lý do: " + reason,
                        NotificationType.SYSTEM,
                        "SHIFT",
                        shiftId,
                        Map.of("shiftId", shiftId.toString(), "reason", reason)
                );
            } catch (Exception e) {
                log.warn("Không thể gửi thông báo tạm đình chỉ ca tới EO {}: {}", eoUserId, e.getMessage());
            }
        }

        // Gửi thông báo đến các nhân sự đang nhận ca này
        List<ShiftAssignment> activeAssignments = shiftAssignmentRepository.findByShift_ShiftId(shiftId);
        for (ShiftAssignment sa : activeAssignments) {
            if (sa.getStatus() == AssignmentStatus.CONFIRMED || sa.getStatus() == AssignmentStatus.CHECKED_IN) {
                if (sa.getWorker() != null && sa.getWorker().getUser() != null) {
                    try {
                        notificationService.createAndSend(
                                sa.getWorker().getUser().getUserId(),
                                "Ca làm việc đang tạm đình chỉ",
                                "Ca \"" + shift.getJobType() + "\" (" + eventName
                                        + ") đang bị Ban quản trị tạm đình chỉ để kiểm tra. Lý do: " + reason,
                                NotificationType.ASSIGNMENT,
                                "SHIFT",
                                shiftId,
                                Map.of("shiftId", shiftId.toString(), "reason", reason)
                        );
                    } catch (Exception e) {
                        log.warn(
                                "Không thể gửi thông báo tạm đình chỉ ca tới Worker {}: {}",
                                sa.getWorker().getWorkerId(),
                                e.getMessage()
                        );
                    }
                }
            }
        }

        recordAuditLog(adminUserId, shiftId, "ADMIN_SUSPEND_SHIFT",
                Map.of("status", oldStatus.name()),
                Map.of("status", ShiftStatus.SUSPENDED.name(), "reason", reason));

        log.info("Admin {} đã tạm đình chỉ ca làm việc {}. Lý do: {}", adminUserId, shiftId, reason);
        return getShiftDetail(shiftId);
    }

    /**
     * Gửi cảnh báo/nhắc nhở trực tiếp tới EO của ca (Admin Warn EO)
     */
    @Transactional
    public AdminShiftDetailDto warnEo(UUID adminUserId, UUID shiftId, String reason) {
        Shift shift = shiftRepository.findByIdForUpdate(shiftId)
                .orElseThrow(() -> new ResourceNotFoundException("Ca làm việc", "id", shiftId));

        Event event = shift.getEvent();
        if (event == null || event.getEventOrganizer() == null || event.getEventOrganizer().getUser() == null) {
            throw new BadRequestException(
                    "Không tìm thấy thông tin Nhà tổ chức sự kiện cho ca làm việc này."
            );
        }

        shift.setAdminNote(reason);
        shift = shiftRepository.save(shift);

        UUID eoUserId = event.getEventOrganizer().getUser().getUserId();
        String eventName = event.getName();

        try {
            notificationService.createAndSend(
                    eoUserId,
                    "Cảnh báo từ Quản trị viên về ca làm việc",
                    "Ban quản trị gửi cảnh báo về ca \"" + shift.getJobType()
                            + "\" (" + eventName + "): " + reason,
                    NotificationType.SYSTEM,
                    "SHIFT",
                    shiftId,
                    Map.of("shiftId", shiftId.toString(), "warning", reason)
            );
        } catch (Exception e) {
            log.warn("Không thể gửi thông báo cảnh báo tới EO {}: {}", eoUserId, e.getMessage());
        }

        recordAuditLog(
                adminUserId,
                shiftId,
                "ADMIN_WARN_EO",
                Collections.emptyMap(),
                Map.of("warning", reason)
        );

        log.info(
                "Admin {} đã gửi cảnh báo tới EO {} về ca {}. Nội dung: {}",
                adminUserId,
                eoUserId,
                shiftId,
                reason
        );
        return getShiftDetail(shiftId);
    }

    private void recordAuditLog(
            UUID adminUserId,
            UUID shiftId,
            String action,
            Map<String, Object> oldVal,
            Map<String, Object> newVal
    ) {
        try {
            String oldValJson = oldVal != null && !oldVal.isEmpty() ? objectMapper.writeValueAsString(oldVal) : null;
            String newValJson = newVal != null && !newVal.isEmpty() ? objectMapper.writeValueAsString(newVal) : null;

            AuditLog logEntry = AuditLog.builder()
                    .userId(adminUserId)
                    .action(action)
                    .entityType("SHIFT")
                    .entityId(shiftId)
                    .oldValues(oldValJson)
                    .newValues(newValJson)
                    .build();

            auditLogService.logAction(logEntry);
        } catch (Exception e) {
            log.error("Không thể ghi AuditLog cho ca làm việc: {}", shiftId, e);
        }
    }

    private AdminShiftSummaryDto toSummaryDto(Shift shift) {
        Event event = shift.getEvent();
        EventOrganizer eo = event != null ? event.getEventOrganizer() : null;
        User eoUser = eo != null ? eo.getUser() : null;

        return AdminShiftSummaryDto.builder()
                .shiftId(shift.getShiftId())
                .shiftCode(formatShiftCode(shift.getShiftId()))
                .eventId(event != null ? event.getEventId() : null)
                .eventName(event != null ? event.getName() : "Sự kiện")
                .jobType(shift.getJobType())
                .eventDate(event != null ? event.getEventDate() : null)
                .startTime(shift.getStartTime())
                .endTime(shift.getEndTime())
                .venueAddress(shift.getLocationAddress() != null ? shift.getLocationAddress()
                        : (event != null ? event.getVenueAddress() : "—"))
                .eoUserId(eoUser != null ? eoUser.getUserId() : null)
                .eoName(eoUser != null ? eoUser.getFullName() : "Nhà tổ chức")
                .eoPhone(eoUser != null ? eoUser.getPhone() : "—")
                .eoEmail(eoUser != null ? eoUser.getEmail() : "—")
                .companyName(eo != null ? eo.getCompanyName() : null)
                .requiredWorkers(shift.getRequiredWorkers())
                .confirmedWorkers(shift.getConfirmedWorkers())
                .remainingWorkers(shift.getRemainingWorkers())
                .hourlyWage(shift.getHourlyWage())
                .status(resolveRealtimeStatus(shift))
                .createdAt(shift.getCreatedAt())
                .build();
    }

    private ShiftStatus resolveRealtimeStatus(Shift s) {
        if (s == null) {
            return ShiftStatus.ACTIVE;
        }
        if (s.getStatus() == ShiftStatus.CANCELLED
                || s.getStatus() == ShiftStatus.SUSPENDED
                || s.getStatus() == ShiftStatus.DRAFT) {
            return s.getStatus();
        }
        Instant now = Instant.now();
        if (s.getEndTime() != null && now.isAfter(s.getEndTime())) {
            return ShiftStatus.COMPLETED;
        }
        if (s.getStartTime() != null && !now.isBefore(s.getStartTime())) {
            return ShiftStatus.IN_PROGRESS;
        }
        return s.getStatus() != null ? s.getStatus() : ShiftStatus.ACTIVE;
    }

    private String formatShiftCode(UUID shiftId) {
        if (shiftId == null) return "SH-0000";
        String hex = shiftId.toString().replace("-", "").toUpperCase();
        return "SH-" + hex.substring(0, Math.min(6, hex.length()));
    }
}
