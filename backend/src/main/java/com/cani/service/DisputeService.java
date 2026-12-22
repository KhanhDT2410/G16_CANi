package com.cani.service;

import com.cani.dto.dispute.*;
import com.cani.entity.*;
import com.cani.entity.enums.*;
import com.cani.exception.BadRequestException;
import com.cani.exception.ResourceNotFoundException;
import com.cani.repository.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Service xử lý nghiệp vụ Dispute & Resolution (SRS FE-11, UC-96 → UC-104).
 *
 * Quy trình:
 * - Worker/EO nộp tranh chấp (UC-96, BR-52: cửa sổ 14 ngày, mô tả tối thiểu 50 ký tự)
 * - Nạp bằng chứng (UC-98)
 * - CC nhận đơn và điều tra (UC-99, BR-53 SLA)
 * - CC ra quyết định (UC-100) → bên thua có quyền khiếu nại trong 7 ngày (UC-101, BR-54)
 * - Admin quyết định cuối (UC-102, BR-68, ràng buộc không khiếu nại thêm)
 * - Penalty RS tự động khi quyết định WORKER_FAULT (UC-103, BR-55: −10 điểm)
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DisputeService {

    /** BR-52: tranh chấp chỉ được nộp trong 14 ngày kể từ khi ca kết thúc. */
    private static final int DISPUTE_WINDOW_DAYS = 14;
    /** BR-53: CC ra quyết định trong 7 ngày làm việc (xấp xỉ 7 ngày lịch trong MVP). */
    private static final int CC_DECISION_SLA_DAYS = 7;
    /** BR-54: bên liên quan được khiếu nại quyết định CC trong 7 ngày. */
    private static final int ESCALATION_WINDOW_DAYS = 7;
    /** BR-55: mức trừ RS khi quyết định tìm thấy lỗi thuộc về Worker. */
    private static final int DISPUTE_RS_PENALTY = 10;

    /** BR-60/61: RS floor/ceiling. */
    private static final int RS_FLOOR = 0;
    private static final int RS_CEILING = 100;
    private static final Pattern TEMP_LOCK_DAYS_PATTERN = Pattern.compile(
            "tạm khóa(?: tài khoản)?(?:\\s+nhà tổ chức)?\\s+(\\d+)\\s+ngày",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private final DisputeRepository disputeRepository;
    private final DisputeEvidenceRepository evidenceRepository;
    private final ShiftAssignmentRepository shiftAssignmentRepository;
    private final PaymentRepository paymentRepository;
    private final WorkerRepository workerRepository;
    private final EventOrganizerRepository eventOrganizerRepository;
    private final UserRepository userRepository;
    private final ReliabilityLogRepository reliabilityLogRepository;
    private final com.cani.repository.EoStrikeRepository eoStrikeRepository;
    private final NotificationRepository notificationRepository;
    private final AuditLogService auditLogService;
    private final ObjectMapper objectMapper;
    private final SupportConversationRepository supportConversationRepository;
    private final DisputeShiftProofCollector shiftProofCollector;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private DisputeDecisionRepository disputeDecisionRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private EventRepository eventRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PaymentTransactionRepository paymentTransactionRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private AttendanceLogRepository attendanceLogRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private DisputeRuleRepository disputeRuleRepository;

    private static final List<DisputeStatus> OPEN_STATUSES =
            List.of(DisputeStatus.OPEN, DisputeStatus.INVESTIGATING);

    /**
     * Hàng đợi CC/Admin xử lý (UC-109).
     * Bao gồm ESCALATED: đơn đã kháng nghị phải nằm trong hàng đợi để Admin
     * ra quyết định cuối (UC-102, BR-68) — nếu thiếu, đơn sẽ biến mất khỏi UI.
     */
    private static final List<DisputeStatus> QUEUE_STATUSES =
            List.of(DisputeStatus.OPEN, DisputeStatus.INVESTIGATING, DisputeStatus.ESCALATED);
    private static final List<DisputeStatus> RESOLVED_STATUSES =
            List.of(DisputeStatus.RESOLVED, DisputeStatus.UNVERIFIED);
    private static final List<DisputeStatus> COMPLETED_STATUSES =
            List.of(DisputeStatus.RESOLVED, DisputeStatus.UNVERIFIED, DisputeStatus.FINAL_RESOLVED);

    // =========================================================================
    // UC-96: Nộp tranh chấp (Worker / Event Organizer)
    // =========================================================================

    @Transactional
    public DisputeDetailResponseDto createDispute(UUID requesterId, CreateDisputeRequestDto request) {
        ShiftAssignment assignment = shiftAssignmentRepository.findByIdForUpdate(request.getAssignmentId())
                .orElseThrow(() -> new ResourceNotFoundException("Ca làm việc", "id", request.getAssignmentId()));

        PartyRef parties = resolveParties(requesterId, assignment);
        if (assignment.getStatus() == AssignmentStatus.PENDING) {
            throw new BadRequestException(
                    "Không thể tạo tranh chấp cho phân công ca làm việc chưa được xác nhận (PENDING)");
        }
        enforceDisputeWindow(assignment.getShift(), request.getType());

        if (request.getType() == DisputeType.PAYMENT) {
            AttendanceLog attLog = (attendanceLogRepository != null && assignment.getAssignmentId() != null)
                    ? attendanceLogRepository.findByShiftAssignment_AssignmentId(assignment.getAssignmentId()).orElse(null)
                    : null;
            Payment existingPayment = paymentRepository.findByAssignmentId(assignment.getAssignmentId()).orElse(null);
            if (!isPaymentDisputeAllowed(assignment, attLog, existingPayment)) {
                throw new BadRequestException(
                        "Không thể tạo khiếu nại thanh toán cho ca chưa điểm danh vào ca, đã hủy hoặc bị đánh dấu vắng mặt (No-show)."
                );
            }
        }

        if (disputeRepository.existsByAssignmentIdAndStatusIn(assignment.getAssignmentId(), QUEUE_STATUSES)) {
            throw new BadRequestException(
                    "Đã có hồ sơ tranh chấp đang được xử lý cho phân công ca làm việc này.");
        }

        if (com.cani.service.media.MediaValidationHelper.isBase64DataUri(request.getEvidence())) {
            throw new BadRequestException("Không hỗ trợ lưu bằng chứng dạng Base64. Vui lòng tải tệp lên máy chủ.");
        }

        Dispute dispute = Dispute.builder()
                .assignmentId(assignment.getAssignmentId())
                .complainantId(requesterId)
                .respondentId(parties.otherPartyId)
                .type(request.getType())
                .title(request.getTitle())
                .description(request.getDescription())
                .evidence(normalizeEvidenceJson(request.getEvidence()))
                .status(DisputeStatus.OPEN)
                .rsPenaltyApplied(false)
                .slaDeadline(Instant.now().plus(Duration.ofDays(CC_DECISION_SLA_DAYS)))
                .build();
        dispute = disputeRepository.save(dispute);

        // Lưu ảnh/bằng chứng ban đầu vào danh sách bằng chứng có cấu trúc (hỗ trợ cả JSON proofUrls từ EO)
        if (request.getEvidence() != null && !request.getEvidence().isBlank()) {
            List<String> urls = shiftProofCollector != null
                    ? shiftProofCollector.extractEvidenceUrls(request.getEvidence())
                    : List.of(request.getEvidence().trim());
            for (String url : urls) {
                if (url == null || url.isBlank()) continue;
                String trimmedUrl = url.trim();
                if (com.cani.service.media.MediaValidationHelper.isBase64DataUri(trimmedUrl)) {
                    throw new BadRequestException("Không hỗ trợ lưu bằng chứng dạng Base64. Vui lòng tải tệp lên máy chủ.");
                }
                DisputeEvidenceType evType = inferEvidenceTypeFromUrl(trimmedUrl);
                DisputeEvidence initialEvidence = DisputeEvidence.builder()
                        .disputeId(dispute.getDisputeId())
                        .party(requesterId)
                        .fileType(evType)
                        .fileUrl(trimmedUrl)
                        .label(evType == DisputeEvidenceType.IMAGE
                                ? "Ảnh minh chứng kèm theo đơn"
                                : "Tệp minh chứng kèm theo đơn")
                        .build();
                evidenceRepository.save(initialEvidence);
            }
        }

        // UC-96 bước 7: tranh chấp liên quan thanh toán → đặt payment về DISPUTED
        if (request.getType() == DisputeType.PAYMENT) {
            markPaymentDisputed(assignment.getAssignmentId());
        }

        notifyDisputeParties(dispute, parties, "Tranh chấp mới được tạo",
                "Bên liên quan đã nộp tranh chấp \"" + dispute.getTitle() + "\" (ID: " + dispute.getDisputeId()
                        + "). Hệ thống đã chuyển hồ sơ đến Bộ phận Chăm sóc khách hàng.");
        notifyCcTeam(dispute);

        recordAudit(requesterId, "SUBMIT_DISPUTE", dispute, null,
                Map.of("type", request.getType().name(), "assignmentId", String.valueOf(assignment.getAssignmentId())));

        log.info("User {} tạo tranh chấp {} (loại {}, ca {})", requesterId, dispute.getDisputeId(),
                request.getType(), assignment.getAssignmentId());
        return toDetailDto(dispute, requesterId);
    }

    /**
     * Lấy danh sách ca phân công của Worker hoặc EO hiện tại để chọn khi tạo tranh chấp.
     */
    @Transactional(readOnly = true)
    public List<DisputeEligibleAssignmentDto> getEligibleAssignmentsForDispute(UUID requesterId) {
        return getEligibleAssignmentsForDispute(requesterId, null);
    }

    @Transactional(readOnly = true)
    public List<DisputeEligibleAssignmentDto> getEligibleAssignmentsForDispute(UUID requesterId, DisputeType type) {
        User user = currentUserOrThrow(requesterId);
        List<ShiftAssignment> assignments = new ArrayList<>();

        if (user.getRole() == UserRole.EVENT_ORGANIZER) {
            eventOrganizerRepository.findByUser_UserId(requesterId)
                    .ifPresent(eo -> assignments.addAll(shiftAssignmentRepository.findAllWithDetailsByEoId(eo.getEoId())));
        } else if (user.getRole() == UserRole.WORKER) {
            workerRepository.findByUser_UserId(requesterId)
                    .ifPresent(w -> assignments.addAll(shiftAssignmentRepository.findAllWithDetailsByWorkerId(w.getWorkerId())));
        } else {
            return List.of();
        }

        Instant now = Instant.now();
        List<ShiftAssignment> candidateAssignments = assignments.stream()
                .filter(sa -> sa.getStatus() != AssignmentStatus.PENDING)
                .filter(sa -> belongsToRequester(sa, requesterId, user.getRole()))
                .filter(sa -> isWithinDisputeWindow(sa.getShift(), now))
                .toList();

        Set<UUID> busyAssignmentIds = new HashSet<>();
        Set<UUID> assignmentIds = new HashSet<>();
        if (!candidateAssignments.isEmpty()) {
            List<UUID> candidateIds = candidateAssignments.stream()
                    .map(ShiftAssignment::getAssignmentId)
                    .filter(Objects::nonNull)
                    .toList();
            assignmentIds.addAll(candidateIds);
            if (!candidateIds.isEmpty()) {
                disputeRepository.findByAssignmentIdInAndStatusIn(candidateIds, QUEUE_STATUSES)
                        .forEach(d -> busyAssignmentIds.add(d.getAssignmentId()));
            }
        }

        Map<UUID, AttendanceLog> attByAssignmentId = new HashMap<>();
        if (attendanceLogRepository != null && !assignmentIds.isEmpty()) {
            List<AttendanceLog> logs = attendanceLogRepository.findByShiftAssignment_AssignmentIdIn(assignmentIds);
            if (logs != null) {
                logs.forEach(al -> {
                    if (al != null && al.getShiftAssignment() != null
                            && al.getShiftAssignment().getAssignmentId() != null) {
                        attByAssignmentId.putIfAbsent(al.getShiftAssignment().getAssignmentId(), al);
                    }
                });
            }
        }

        Map<UUID, Payment> paymentByAssignmentId = new HashMap<>();
        if (paymentRepository != null && !assignmentIds.isEmpty()) {
            List<Payment> payments = paymentRepository.findByAssignmentIdIn(assignmentIds);
            if (payments != null) {
                payments.forEach(p -> {
                    if (p != null && p.getAssignmentId() != null) {
                        paymentByAssignmentId.putIfAbsent(p.getAssignmentId(), p);
                    }
                });
            }
        }

        return candidateAssignments.stream()
                .filter(sa -> !busyAssignmentIds.contains(sa.getAssignmentId()))
                .filter(sa -> {
                    if (type == DisputeType.PAYMENT) {
                        AttendanceLog attLog = sa.getAssignmentId() != null ? attByAssignmentId.get(sa.getAssignmentId()) : null;
                        Payment pay = sa.getAssignmentId() != null ? paymentByAssignmentId.get(sa.getAssignmentId()) : null;
                        return isPaymentDisputeAllowed(sa, attLog, pay);
                    }
                    return true;
                })
                .limit(50)
                .map(sa -> {
                    Shift shift = sa.getShift();
                    Event event = shift != null ? shift.getEvent() : null;
                    AttendanceLog attLog = sa.getAssignmentId() != null ? attByAssignmentId.get(sa.getAssignmentId()) : null;
                    Payment pay = sa.getAssignmentId() != null ? paymentByAssignmentId.get(sa.getAssignmentId()) : null;
                    boolean paymentEligible = isPaymentDisputeAllowed(sa, attLog, pay);
                    String counterpartyName;
                    String counterpartyPhone = null;

                    if (user.getRole() == UserRole.EVENT_ORGANIZER) {
                        Worker w = sa.getWorker();
                        User wu = w != null ? w.getUser() : null;
                        counterpartyName = w != null && w.getFullName() != null
                                ? w.getFullName()
                                : (wu != null ? wu.getFullName() : "Nhân sự");
                        counterpartyPhone = wu != null ? wu.getPhone() : null;
                    } else {
                        EventOrganizer eo = event != null ? event.getEventOrganizer() : null;
                        User eu = eo != null ? eo.getUser() : null;
                        counterpartyName = eo != null && eo.getCompanyName() != null
                                ? eo.getCompanyName()
                                : (eu != null ? eu.getFullName() : "Ban Tổ Chức");
                        counterpartyPhone = eu != null ? eu.getPhone() : null;
                    }

                    return DisputeEligibleAssignmentDto.builder()
                            .assignmentId(sa.getAssignmentId())
                            .eventName(event != null ? event.getName() : "Sự kiện")
                            .jobType(shift != null ? shift.getJobType() : "Ca làm")
                            .counterpartyName(counterpartyName)
                            .counterpartyPhone(counterpartyPhone)
                            .startTime(shift != null ? shift.getStartTime() : sa.getCreatedAt())
                            .endTime(shift != null ? shift.getEndTime() : null)
                            .status(sa.getStatus() != null ? sa.getStatus().name() : null)
                            .checkinTime(attLog != null ? attLog.getCheckinTime() : null)
                            .paymentDisputeEligible(paymentEligible)
                            .build();
                })
                .toList();
    }

    private boolean hasDeclaredOrPaidPayment(Payment payment) {
        if (payment == null) {
            return false;
        }
        boolean hasDeclared = payment.getDeclaredAmount() != null
                && payment.getDeclaredAmount().compareTo(BigDecimal.ZERO) > 0;
        boolean hasConfirmed = payment.getConfirmedReceivedAmount() != null
                && payment.getConfirmedReceivedAmount().compareTo(BigDecimal.ZERO) > 0;
        boolean activeStatus = payment.getStatus() != null
                && payment.getStatus() != PaymentStatus.NOT_DECLARED
                && payment.getStatus() != PaymentStatus.UNVERIFIED;
        return hasDeclared || hasConfirmed || activeStatus;
    }

    private boolean isPaymentDisputeAllowed(ShiftAssignment sa, AttendanceLog attLog, Payment payment) {
        if (hasDeclaredOrPaidPayment(payment)) {
            return true;
        }
        if (sa == null || sa.getStatus() == null) {
            return false;
        }
        AssignmentStatus st = sa.getStatus();
        if (st == AssignmentStatus.PENDING
                || st == AssignmentStatus.NO_SHOW
                || st == AssignmentStatus.CANCELLED) {
            return false;
        }
        if (st == AssignmentStatus.CONFIRMED) {
            return attLog != null && attLog.getCheckinTime() != null;
        }
        if (attendanceLogRepository != null && (attLog == null || attLog.getCheckinTime() == null)) {
            return false;
        }
        return st == AssignmentStatus.CHECKED_IN || st == AssignmentStatus.COMPLETED;
    }

    // =========================================================================
    // UC-97/104: Xem chi tiết + lịch sử tranh chấp của một người dùng
    // =========================================================================

    @Transactional(readOnly = true)
    public DisputeDetailResponseDto getDisputeDetail(UUID disputeId, UUID requesterId) {
        Dispute dispute = getDisputeOrThrow(disputeId);

        boolean isParty = Objects.equals(dispute.getComplainantId(), requesterId)
                || Objects.equals(dispute.getRespondentId(), requesterId);
        if (isParty) {
            return toDetailDto(dispute, requesterId);
        }
        User requester = userRepository.findById(requesterId)
                .orElseThrow(() -> new ResourceNotFoundException("Người dùng", "id", requesterId));
        if (requester.getRole() != UserRole.CUSTOMER_CARE && requester.getRole() != UserRole.ADMIN) {
            throw new BadRequestException("Bạn không có quyền xem tranh chấp này");
        }
        return toDetailDto(dispute, requesterId);
    }

    @Transactional(readOnly = true)
    public List<DisputeDetailResponseDto> getMyDisputes(UUID userId) {
        return getMyDisputes(userId, Integer.MAX_VALUE);
    }

    @Transactional(readOnly = true)
    public List<DisputeDetailResponseDto> getMyDisputes(UUID userId, int limit) {
        List<Dispute> rawOwn = disputeRepository.findByComplainantIdOrRespondentIdOrderByCreatedAtDesc(userId, userId);
        if (rawOwn == null || rawOwn.isEmpty()) {
            return List.of();
        }
        int safeLimit = limit > 0 ? limit : 50;
        Set<UUID> seen = new HashSet<>();
        List<Dispute> own = rawOwn.stream()
                .filter(d -> d != null && d.getDisputeId() != null && seen.add(d.getDisputeId()))
                .sorted(Comparator.comparing(Dispute::getCreatedAt,
                        Comparator.nullsLast(Comparator.naturalOrder())).reversed())
                .limit(safeLimit)
                .toList();
        return toDetailDtosBatch(own, userId);
    }

    // =========================================================================
    // UC-98: Nạp bằng chứng
    // =========================================================================

    @Transactional
    public DisputeDetailResponseDto addEvidence(UUID disputeId, UUID partyId, AddDisputeEvidenceRequestDto request) {
        Dispute dispute = getDisputeOrThrow(disputeId);

        if (!isOpenForEvidence(dispute.getStatus())) {
            throw new BadRequestException(
                    "Tranh chấp ở trạng thái " + dispute.getStatus() + " không thể nạp thêm bằng chứng");
        }
        if (!dispute.getComplainantId().equals(partyId) && !dispute.getRespondentId().equals(partyId)) {
            throw new BadRequestException("Chỉ bên liên quan mới được nạp bằng chứng cho tranh chấp này");
        }

        if (com.cani.service.media.MediaValidationHelper.isBase64DataUri(request.getFileUrl())) {
            throw new BadRequestException("Không hỗ trợ lưu bằng chứng dạng Base64. Vui lòng tải tệp lên máy chủ.");
        }

        DisputeEvidence evidence = DisputeEvidence.builder()
                .disputeId(dispute.getDisputeId())
                .party(partyId)
                .fileType(request.getFileType())
                .fileUrl(request.getFileUrl())
                .label(request.getLabel())
                .build();
        evidence = evidenceRepository.save(evidence);

        String submitterName = userRepository.findById(partyId)
                .map(this::resolveUserDisplayName)
                .filter(name -> name != null && !name.isBlank())
                .orElse("Bên liên quan");
        String evidenceTitle = "Bằng chứng mới được bổ sung";
        String evidenceBody = submitterName + " vừa nạp bằng chứng mới cho tranh chấp \"" + dispute.getTitle() + "\".";
        notifyDisputeParties(dispute, null, evidenceTitle, evidenceBody);
        if (dispute.getAssignedTo() != null && !Objects.equals(dispute.getAssignedTo(), partyId)) {
            notifyParty(dispute.getAssignedTo(), evidenceTitle, evidenceBody, dispute);
        }
        recordAudit(partyId, "ADD_DISPUTE_EVIDENCE", dispute, null,
                Map.of("evidenceType", String.valueOf(request.getFileType())));

        return toDetailDto(dispute, partyId);
    }

    // =========================================================================
    // UC-101: Kháng nghị quyết định CC lên Admin (BR-54: cửa sổ 7 ngày)
    // =========================================================================

    @Transactional
    public DisputeDetailResponseDto escalateDispute(UUID disputeId, UUID partyId, EscalateDisputeRequestDto request) {
        Dispute dispute = disputeRepository.findByIdForUpdate(disputeId)
                .orElseThrow(() -> new ResourceNotFoundException("Tranh chấp", "id", disputeId));

        if (!RESOLVED_STATUSES.contains(dispute.getStatus())) {
            throw new BadRequestException(
                    "Chỉ tranh chấp đã được Bộ phận Chăm sóc khách hàng quyết định (" + dispute.getStatus()
                            + ") mới có thể kháng nghị lên quản trị viên");
        }
        if (!isParty(dispute, partyId)) {
            throw new BadRequestException("Chỉ bên liên quan mới được kháng nghị quyết định tranh chấp này");
        }
        if (dispute.getResolvedAt() != null
                && dispute.getResolvedAt().plus(Duration.ofDays(ESCALATION_WINDOW_DAYS)).isBefore(Instant.now())) {
            throw new BadRequestException(
                    "Đã quá thời hạn kháng nghị 7 ngày. Quyết định của Bộ phận Chăm sóc khách hàng đã trở thành quyết định cuối cùng");
        }

        DisputeStatus oldStatus = dispute.getStatus();
        dispute.setStatus(DisputeStatus.ESCALATED);
        dispute.setEscalationReason(request.getReason());
        dispute.setEscalatedBy(partyId);
        dispute.setEscalatedAt(Instant.now());
        dispute.setSlaDeadline(Instant.now().plus(Duration.ofDays(CC_DECISION_SLA_DAYS)));
        dispute = disputeRepository.save(dispute);

        notifyDisputeParties(dispute, null, "Tranh chấp được kháng nghị lên quản trị viên",
                "Bên liên quan đã kháng nghị quyết định đối với tranh chấp " + dispute.getDisputeId()
                        + ". Quản trị viên sẽ ra quyết định cuối cùng trong thời gian sớm nhất.");
        notifyAdminsOnEscalation(dispute);
        recordAudit(partyId, "ESCALATE_DISPUTE", dispute,
                Map.of("status", oldStatus.name()), Map.of("status", dispute.getStatus().name()));

        log.info("Tranh chấp {} được kháng nghị bởi user {} sau quyết định CC", dispute.getDisputeId(), partyId);
        return toDetailDto(dispute, partyId);
    }

    // =========================================================================
    // UC-99: CC nhận đơn / chuyển đơn
    // =========================================================================

    @Transactional
    public DisputeDetailResponseDto assignDispute(UUID actorId, UUID disputeId, UUID targetCcUserId) {
        Dispute dispute = getDisputeOrThrow(disputeId);
        User actor = currentUserOrThrow(actorId);
        if (actor.getRole() != UserRole.CUSTOMER_CARE && actor.getRole() != UserRole.ADMIN) {
            throw new BadRequestException("Chỉ Bộ phận Chăm sóc khách hàng hoặc Quản trị viên mới được phân công tranh chấp");
        }

        if (!OPEN_STATUSES.contains(dispute.getStatus())) {
            throw new BadRequestException(
                    "Tranh chấp đã ở trạng thái " + dispute.getStatus() + ", không thể phân công lại");
        }

        // targetCcUserId = null → CC tự nhận đơn; khác null → chuyển đơn cho CC khác
        UUID assigneeId = targetCcUserId != null ? targetCcUserId : actorId;
        if (targetCcUserId != null) {
            User target = currentUserOrThrow(assigneeId);
            if (target.getRole() != UserRole.CUSTOMER_CARE && target.getRole() != UserRole.ADMIN) {
                throw new BadRequestException("Người nhận phân công phải thuộc Bộ phận Chăm sóc khách hàng hoặc Quản trị viên");
            }
        }

        DisputeStatus oldStatus = dispute.getStatus();
        dispute.setAssignedTo(assigneeId);
        if (oldStatus == DisputeStatus.OPEN) {
            dispute.setStatus(DisputeStatus.INVESTIGATING);
        }
        dispute = disputeRepository.save(dispute);

        // BR-53: thông báo thời hạn phản hồi cho bên được gán
        User assignee = userRepository.findById(assigneeId).orElse(null);
        if (assignee != null) {
            saveNotification(assignee, "Tranh chấp được phân công",
                    "Bạn được phân công xử lý tranh chấp " + dispute.getDisputeId()
                            + ". Hạn xử lý: " + fmt(dispute.getSlaDeadline()) + ".",
                    dispute);
        }
        recordAudit(actorId, "ASSIGN_DISPUTE", dispute,
                Map.of("status", oldStatus.name(), "assignedTo", String.valueOf(dispute.getAssignedTo())),
                Map.of("status", dispute.getStatus().name(), "assignedTo", String.valueOf(assigneeId)));

        log.info("CC {} phân công tranh chấp {} cho user {}", actorId, disputeId, assigneeId);
        return toDetailDto(dispute, actorId);
    }

    // =========================================================================
    // UC-99/109: Hàng đợi tranh chấp cho CC (BR-57: chưa đọc → tin nhắn mới nhất → SLA rủi ro → tạo mới nhất)
    // =========================================================================

    @Transactional(readOnly = true)
    public List<DisputeQueueItemDto> getDisputeQueue() {
        return getDisputeQueue(Integer.MAX_VALUE);
    }

    @Transactional(readOnly = true)
    public List<DisputeQueueItemDto> getDisputeQueue(int limit) {
        return applyQueueLimit(toQueueItems(disputeRepository.findByStatusIn(QUEUE_STATUSES)), limit);
    }

    /**
     * Danh sách tranh chấp đã giải quyết / hoàn thiện (RESOLVED, FINAL_RESOLVED, UNVERIFIED).
     */
    @Transactional(readOnly = true)
    public List<DisputeQueueItemDto> getResolvedDisputes() {
        return getResolvedDisputes(Integer.MAX_VALUE);
    }

    @Transactional(readOnly = true)
    public List<DisputeQueueItemDto> getResolvedDisputes(int limit) {
        return applyQueueLimit(toQueueItems(disputeRepository.findByStatusIn(COMPLETED_STATUSES)), limit);
    }

    /**
     * UC-109 (phân tầng CC): hàng đợi tranh chấp được gán cho đúng CC này.
     * Khi đội CC có nhiều người, mỗi CC chỉ thấy đơn "của tôi đang xử lý".
     */
    @Transactional(readOnly = true)
    public List<DisputeQueueItemDto> getDisputeQueueForCc(UUID ccUserId) {
        return getDisputeQueueForCc(ccUserId, Integer.MAX_VALUE);
    }

    @Transactional(readOnly = true)
    public List<DisputeQueueItemDto> getDisputeQueueForCc(UUID ccUserId, int limit) {
        return applyQueueLimit(toQueueItems(disputeRepository.findByStatusInAndAssignedTo(QUEUE_STATUSES, ccUserId)), limit);
    }

    private List<DisputeQueueItemDto> applyQueueLimit(List<DisputeQueueItemDto> items, int limit) {
        if (items == null || items.isEmpty() || limit <= 0 || items.size() <= limit) {
            return items;
        }
        return items.subList(0, limit);
    }

    private List<DisputeQueueItemDto> toQueueItems(List<Dispute> disputes) {
        if (disputes == null || disputes.isEmpty()) {
            return List.of();
        }

        List<UUID> disputeIds = disputes.stream()
                .map(Dispute::getDisputeId)
                .filter(Objects::nonNull)
                .toList();

        Map<UUID, List<SupportConversation>> convsByDisputeId = disputeIds.isEmpty()
                ? Map.of()
                : supportConversationRepository.findByDisputeIdIn(disputeIds).stream()
                        .filter(c -> c != null && c.getDisputeId() != null)
                        .collect(Collectors.groupingBy(SupportConversation::getDisputeId));

        Set<UUID> assignmentIds = disputes.stream()
                .map(Dispute::getAssignmentId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, ShiftAssignment> assignmentsById = assignmentIds.isEmpty()
                ? Map.of()
                : shiftAssignmentRepository.findByAssignmentIdIn(assignmentIds).stream()
                        .filter(sa -> sa != null && sa.getAssignmentId() != null)
                        .collect(Collectors.toMap(ShiftAssignment::getAssignmentId, sa -> sa, (a, b) -> a));

        Set<UUID> userIds = new HashSet<>();
        for (Dispute d : disputes) {
            if (d.getComplainantId() != null) userIds.add(d.getComplainantId());
            if (d.getRespondentId() != null) userIds.add(d.getRespondentId());
            if (d.getAssignedTo() != null) userIds.add(d.getAssignedTo());
        }
        Map<UUID, User> usersById = userIds.isEmpty()
                ? Map.of()
                : userRepository.findAllById(userIds).stream()
                        .filter(u -> u != null && u.getUserId() != null)
                        .collect(Collectors.toMap(User::getUserId, u -> u, (a, b) -> a));

        Instant slaRiskCutoff = Instant.now().plus(Duration.ofHours(24));
        List<DisputeQueueItemDto> items = disputes.stream()
                .map(d -> toQueueItemDto(
                        d,
                        slaRiskCutoff,
                        convsByDisputeId.getOrDefault(d.getDisputeId(), List.of()),
                        d.getAssignmentId() != null ? assignmentsById.get(d.getAssignmentId()) : null,
                        usersById
                ))
                .toList();

        return items.stream()
                .sorted((a, b) -> {
                    // 1. Đơn có tin nhắn mới chưa đọc luôn nhảy lên trên cùng
                    boolean aUnread = a.getUnreadCount() != null && a.getUnreadCount() > 0;
                    boolean bUnread = b.getUnreadCount() != null && b.getUnreadCount() > 0;
                    if (aUnread != bUnread) {
                        return aUnread ? -1 : 1;
                    }

                    // 2. Ca có tin nhắn mới nhất (lastMessageAt DESC) luôn lên trước
                    Instant aMsg = a.getLastMessageAt();
                    Instant bMsg = b.getLastMessageAt();
                    if (aMsg != null || bMsg != null) {
                        if (aMsg != null && bMsg != null) {
                            int cmp = bMsg.compareTo(aMsg);
                            if (cmp != 0) return cmp;
                        } else {
                            return aMsg != null ? -1 : 1;
                        }
                    }

                    // 3. Nếu chưa có tin nhắn nào, ca có rủi ro SLA ưu tiên trước
                    if (a.isSlaAtRisk() != b.isSlaAtRisk()) {
                        return a.isSlaAtRisk() ? -1 : 1;
                    }

                    // 4. Mới tạo lên trước (createdAt DESC)
                    Instant aCreated = a.getCreatedAt();
                    Instant bCreated = b.getCreatedAt();
                    if (aCreated != null && bCreated != null) {
                        return bCreated.compareTo(aCreated);
                    }
                    return 0;
                })
                .toList();
    }

    /**
     * UC-99: Danh sách nhân sự Customer Care để CC chuyển đơn cho nhau.
     * Kèm số đơn đang giao để CC cân bằng tải.
     */
    public List<CustomerCareStaffDto> getCustomerCareStaff() {
        return userRepository.findByRole(UserRole.CUSTOMER_CARE).stream()
                .map(cc -> CustomerCareStaffDto.builder()
                        .userId(cc.getUserId())
                        .fullName(cc.getFullName())
                        .email(cc.getEmail())
                        .assignedCount(disputeRepository.findByStatusInAndAssignedTo(QUEUE_STATUSES, cc.getUserId()).size())
                        .build())
                .toList();
    }

    // =========================================================================
    // UC-100/102: Ra quyết định (CC ở mức INVESTIGATING; Admin ở mức ESCALATED)
    // =========================================================================

    @Transactional
    public DisputeDetailResponseDto issueDecision(UUID actorId, UUID disputeId, IssueDecisionRequestDto request) {
        Dispute dispute = disputeRepository.findByIdForUpdate(disputeId)
                .orElseThrow(() -> new ResourceNotFoundException("Tranh chấp", "id", disputeId));
        User actor = currentUserOrThrow(actorId);

        boolean isAdminFinal = actor.getRole() == UserRole.ADMIN && dispute.getStatus() == DisputeStatus.ESCALATED;
        boolean isCcDecision = (actor.getRole() == UserRole.CUSTOMER_CARE || actor.getRole() == UserRole.ADMIN)
                && dispute.getStatus() == DisputeStatus.INVESTIGATING;
        if (!isAdminFinal && !isCcDecision) {
            throw new BadRequestException(String.format(
                    "Tranh chấp đang ở trạng thái %s, không chấp nhận quyết định từ vai trò %s tại thời điểm này",
                    dispute.getStatus(), actor.getRole()));
        }

        if (!isAdminFinal && request.getOutcome() == DisputeOutcome.UPHOLD) {
            throw new BadRequestException("Kết quả UPHOLD chỉ áp dụng cho Quản trị viên khi giải quyết kháng nghị Level-2.");
        }

        DisputeOutcome effectiveOutcome = request.getOutcome();
        if (isAdminFinal && request.getOutcome() == DisputeOutcome.UPHOLD) {
            effectiveOutcome = (dispute.getOutcome() != null && dispute.getOutcome() != DisputeOutcome.UPHOLD)
                    ? dispute.getOutcome()
                    : null;
        }

        DisputeStatus oldStatus = dispute.getStatus();
        DisputeStatus newStatus = isAdminFinal ? DisputeStatus.FINAL_RESOLVED
                : (request.getOutcome() == DisputeOutcome.UNVERIFIED ? DisputeStatus.UNVERIFIED
                        : DisputeStatus.RESOLVED);

        // BR-55: tự động trừ −10 RS nếu kết quả tìm thấy lỗi thuộc về Worker (trừ khi được miễn, kể cả khi Admin UPHOLD phán quyết Level-1 đã miễn phạt)
        String effectivePenaltyWaiverReason = resolveEffectivePenaltyWaiverReason(
                dispute, request.getPenaltyWaiverReason(), isAdminFinal, request.getOutcome());
        boolean penaltyWaived = effectivePenaltyWaiverReason != null;
        boolean penaltyApplied = false;
        if (effectiveOutcome == DisputeOutcome.WORKER_FAULT && !penaltyWaived && !Boolean.TRUE.equals(dispute.getRsPenaltyApplied())) {
            penaltyApplied = applyWorkerRsPenalty(dispute, actorId, request.getRationale());
            if (penaltyApplied) {
                dispute.setRsPenaltyApplied(true);
            }
        }
        if (effectiveOutcome == DisputeOutcome.EO_FAULT) {
            recordEoStrikeIfAbsent(dispute, request.getRationale());
        }

        dispute.setStatus(newStatus);
        if (request.getAdjustedAmount() != null) {
            dispute.setAdjustedAmount(request.getAdjustedAmount());
        }
        if (penaltyWaived) {
            dispute.setResolution("Miễn trừ phạt điểm uy tín: " + effectivePenaltyWaiverReason);
        }
        if (isAdminFinal) {
            // Giữ nguyên outcome & decisionRationale của Level-1 CC; ghi tách sang cột final_*
            dispute.setFinalOutcome(request.getOutcome());
            dispute.setFinalDecisionRationale(request.getRationale());
            dispute.setFinalDecidedBy(actorId);
            dispute.setFinalDecidedAt(Instant.now());
        } else {
            dispute.setOutcome(request.getOutcome());
            dispute.setDecisionRationale(request.getRationale());
            dispute.setResolvedBy(actorId);
            dispute.setResolvedAt(Instant.now());
        }
        dispute = disputeRepository.save(dispute);

        applyRuleAccountLockIfApplicable(dispute, actor, request, effectiveOutcome);

        // SRS FE-09 ↔ FE-11 (UC-87 / UC-100 / UC-102): Đồng bộ kết quả phân xử về bản ghi Payment
        boolean preserveLevel1Payment = isAdminFinal
                && request.getOutcome() == DisputeOutcome.UPHOLD
                && request.getAdjustedAmount() == null;
        PaymentSyncResult paymentSync = syncPaymentAfterDisputeDecision(
                dispute,
                effectiveOutcome,
                request.getAdjustedAmount(),
                preserveLevel1Payment
        );

        // Lưu lịch sử phán quyết append-only (không ghi đè quyết định trước đó)
        if (disputeDecisionRepository != null) {
            DisputeDecision decisionRecord = DisputeDecision.builder()
                    .disputeId(dispute.getDisputeId())
                    .decisionLevel(isAdminFinal ? DisputeDecisionLevel.LEVEL_2_FINAL : DisputeDecisionLevel.LEVEL_1)
                    .decidedBy(actorId)
                    .deciderRole(actor.getRole() != null ? actor.getRole().name() : "STAFF")
                    .outcome(request.getOutcome())
                    .effectiveOutcome(effectiveOutcome != null ? effectiveOutcome : DisputeOutcome.UNVERIFIED)
                    .adjustedAmount(request.getAdjustedAmount())
                    .rationale(request.getRationale())
                    .penaltyWaiverReason(effectivePenaltyWaiverReason)
                    .paymentStatusBefore(paymentSync != null ? paymentSync.before() : null)
                    .paymentStatusAfter(paymentSync != null ? paymentSync.after() : null)
                    .build();
            disputeDecisionRepository.save(decisionRecord);
        }

        notifyDisputeParties(dispute, null, "Tranh chấp đã có quyết định xử lý",
                "Bộ phận Chăm sóc khách hàng / Quản trị viên đã quyết định tranh chấp " + dispute.getDisputeId()
                        + " với kết quả: " + formatOutcomeLabel(request.getOutcome())
                        + ". Lý do: " + request.getRationale());
        recordAudit(actorId, isAdminFinal ? "DISPUTE_FINAL_DECISION" : "ISSUE_DISPUTE_DECISION", dispute,
                Map.of("status", oldStatus.name()),
                Map.of("status", newStatus.name(), "outcome", request.getOutcome().name(),
                        "effectiveOutcome", effectiveOutcome != null ? effectiveOutcome.name() : "NONE",
                        "rsPenaltyApplied", String.valueOf(penaltyApplied)));

        log.info("User {} (role {}) ra quyết định cho tranh chấp {}: outcome={}, effectiveOutcome={}, status={}, penalty={}",
                actorId, actor.getRole(), disputeId, request.getOutcome(), effectiveOutcome, newStatus, penaltyApplied);
        return toDetailDto(dispute, actorId);
    }

    private String formatOutcomeLabel(DisputeOutcome outcome) {
        if (outcome == null) {
            return "Chưa xác định";
        }
        return switch (outcome) {
            case EO_FAULT -> "Lỗi thuộc về Ban tổ chức";
            case WORKER_FAULT -> "Lỗi thuộc về Nhân sự";
            case PARTIAL -> "Lỗi từ cả hai phía";
            case UNVERIFIED -> "Không đủ căn cứ xác minh";
            case UPHOLD -> "Bác khiếu nại (Giữ nguyên phán quyết ban đầu)";
        };
    }

    /**
     * Xác định lý do miễn phạt hiệu lực (ưu tiên input mới; nếu Admin UPHOLD không nhập lý do mới,
     * lấy từ DisputeDecision Level 1 có cấu trúc, fallback sang dispute.resolution cho dữ liệu legacy).
     */
    private String resolveEffectivePenaltyWaiverReason(
            Dispute dispute,
            String requestWaiverReason,
            boolean isAdminFinal,
            DisputeOutcome requestOutcome
    ) {
        if (requestWaiverReason != null && !requestWaiverReason.isBlank()) {
            return requestWaiverReason.trim();
        }
        if (!(isAdminFinal && requestOutcome == DisputeOutcome.UPHOLD)) {
            return null;
        }
        if (disputeDecisionRepository != null && dispute.getDisputeId() != null) {
            List<DisputeDecision> history = disputeDecisionRepository
                    .findByDisputeIdOrderByCreatedAtAsc(dispute.getDisputeId());
            if (history != null) {
                for (DisputeDecision decision : history) {
                    if (decision.getDecisionLevel() == DisputeDecisionLevel.LEVEL_1
                            && decision.getPenaltyWaiverReason() != null
                            && !decision.getPenaltyWaiverReason().isBlank()) {
                        return decision.getPenaltyWaiverReason().trim();
                    }
                }
            }
        }
        String legacyPrefix = "Miễn trừ phạt điểm uy tín:";
        if (dispute.getResolution() != null && dispute.getResolution().startsWith(legacyPrefix)) {
            String extracted = dispute.getResolution().substring(legacyPrefix.length()).trim();
            return extracted.isEmpty() ? null : extracted;
        }
        return null;
    }

    // =========================================================================
    // Internal
    // =========================================================================

    /**
     * BR-55/BR-61: khấu trừ −10 điểm RS của Worker khi bị kết tội, ghi ReliabilityLog,
     * chận trong [0,100]. Không thay đổi gì nếu worker không tồn tại (ví dụ tài khoản đã bị xóa).
     */
    private boolean applyWorkerRsPenalty(Dispute dispute, UUID decidedBy, String rationale) {
        UUID workerPartyId = resolveWorkerPartyId(dispute.getComplainantId(), dispute.getRespondentId());
        if (workerPartyId == null) {
            log.warn("Tranh chấp {}: outcome WORKER_FAULT nhưng không xác định được Worker liên quan",
                    dispute.getDisputeId());
            return false;
        }
        Worker worker = workerRepository.findByUser_UserId(workerPartyId).orElse(null);
        if (worker == null) {
            log.warn("Tranh chấp {}: không tìm thấy hồ sơ Worker (userId={}), bỏ qua penalty RS",
                    dispute.getDisputeId(), workerPartyId);
            return false;
        }

        int before = worker.getReliabilityScore() != null ? worker.getReliabilityScore() : RS_CEILING;
        int after = Math.max(RS_FLOOR, before - DISPUTE_RS_PENALTY);

        worker.setReliabilityScore(after);
        workerRepository.save(worker);

        ReliabilityLog logEntry = ReliabilityLog.builder()
                .worker(worker)
                .changeAmount(after - before)
                .reason("Bị kết tội trong tranh chấp (DISPUTE): " + rationale)
                .referenceType("DISPUTE")
                .referenceId(dispute.getDisputeId())
                .scoreBefore(before)
                .scoreAfter(after)
                .build();
        reliabilityLogRepository.save(logEntry);

        log.info("Tranh chấp {}: khấu trừ {} RS từ {} (workerId={}, userId={})",
                dispute.getDisputeId(), DISPUTE_RS_PENALTY, before, worker.getWorkerId(), workerPartyId);
        return true;
    }

    /**
     * Xác định party nào là Worker (bị trừ RS khi WORKER_FAULT).
     */
    private UUID resolveWorkerPartyId(UUID complainantId, UUID respondentId) {
        if (workerRepository.findByUser_UserId(complainantId).isPresent()) {
            return complainantId;
        }
        if (workerRepository.findByUser_UserId(respondentId).isPresent()) {
            return respondentId;
        }
        return null;
    }

    private UUID resolveEoPartyId(UUID complainantId, UUID respondentId) {
        if (complainantId != null && eventOrganizerRepository.findByUser_UserId(complainantId).isPresent()) {
            return complainantId;
        }
        if (respondentId != null && eventOrganizerRepository.findByUser_UserId(respondentId).isPresent()) {
            return respondentId;
        }
        return null;
    }

    private void recordEoStrikeIfAbsent(Dispute dispute, String rationale) {
        if (eoStrikeRepository.existsByDispute_DisputeId(dispute.getDisputeId())) {
            log.info("Dispute {} đã có Strike ghi nhận cho EO, bỏ qua dedup", dispute.getDisputeId());
            return;
        }
        UUID eoUserId = resolveEoPartyId(dispute.getComplainantId(), dispute.getRespondentId());
        if (eoUserId == null) {
            log.warn("Dispute {}: outcome EO_FAULT nhưng không xác định được EO liên quan", dispute.getDisputeId());
            return;
        }
        EventOrganizer eo = eventOrganizerRepository.findByUser_UserId(eoUserId).orElse(null);
        if (eo == null) {
            log.warn("Dispute {}: không tìm thấy hồ sơ EO cho userId {}", dispute.getDisputeId(), eoUserId);
            return;
        }
        EoStrike strike = EoStrike.builder()
                .eo(eo)
                .dispute(dispute)
                .reason("Bị kết luận vi phạm trong tranh chấp: " + (rationale != null ? rationale : "EO_FAULT"))
                .build();
        eoStrikeRepository.save(strike);
        log.info("Ghi nhận Strike cho EO {} từ tranh chấp {}", eo.getEoId(), dispute.getDisputeId());
    }

    /**
     * Tự động khóa tài khoản bên vi phạm nếu Admin chọn điều khoản chế tài có hình thức khóa trong Dispute.
     * Tái sử dụng trực tiếp cột users.status và users.lock_until (không cần thêm bảng/cột DB).
     */
    private void applyRuleAccountLockIfApplicable(
            Dispute dispute,
            User actor,
            IssueDecisionRequestDto request,
            DisputeOutcome effectiveOutcome) {
        if (actor.getRole() != UserRole.ADMIN
                || request.getRuleId() == null
                || disputeRuleRepository == null
                || request.getOutcome() == DisputeOutcome.UNVERIFIED) {
            return;
        }
        DisputeRule rule = disputeRuleRepository.findById(request.getRuleId()).orElse(null);
        if (rule == null) {
            log.warn("Dispute {}: không tìm thấy DisputeRule id={}, bỏ qua tự động khóa",
                    dispute.getDisputeId(), request.getRuleId());
            return;
        }
        RuleLockPolicy policy = parseRuleLockPolicy(rule);
        if (policy == null) {
            return;
        }
        UUID targetUserId = resolveSanctionTargetUserId(dispute, rule, request.getOutcome(), effectiveOutcome);
        if (targetUserId == null || targetUserId.equals(actor.getUserId())) {
            return;
        }
        User targetUser = userRepository.findById(targetUserId).orElse(null);
        if (targetUser == null || targetUser.getRole() == UserRole.ADMIN) {
            return;
        }

        UserStatus oldStatus = targetUser.getStatus();
        Instant lockUntil = policy.lockDays() != null
                ? Instant.now().plus(policy.lockDays(), ChronoUnit.DAYS)
                : null;
        targetUser.setStatus(policy.status());
        targetUser.setLockUntil(lockUntil);
        userRepository.save(targetUser);

        String lockReason = (request.getRationale() != null && !request.getRationale().isBlank())
                ? request.getRationale().trim()
                : String.format("Khóa theo phán quyết tranh chấp (%s): %s",
                        rule.getCode(),
                        rule.getSanctionText() != null && !rule.getSanctionText().isBlank()
                                ? rule.getSanctionText()
                                : rule.getBehavior());
        recordUserStatusAuditForLock(actor.getUserId(), targetUserId, oldStatus, policy.status(), lockUntil, lockReason);

        recordAudit(
                actor.getUserId(),
                "DISPUTE_AUTO_LOCK_ACCOUNT",
                dispute,
                Map.of("targetUserId", targetUserId.toString(), "status", oldStatus != null ? oldStatus.name() : "NONE"),
                Map.of(
                        "targetUserId", targetUserId.toString(),
                        "status", policy.status().name(),
                        "lockUntil", lockUntil != null ? lockUntil.toString() : "PERMANENT_OR_MANUAL",
                        "ruleCode", rule.getCode()
                )
        );
        log.info("Dispute {}: Admin {} tự động khóa tài khoản {} ({} -> {}, lockUntil={}) theo điều khoản {}",
                dispute.getDisputeId(), actor.getUserId(), targetUserId, oldStatus, policy.status(), lockUntil, rule.getCode());
    }

    private RuleLockPolicy parseRuleLockPolicy(DisputeRule rule) {
        String combined = String.join(" ",
                rule.getSanctionForm() != null ? rule.getSanctionForm() : "",
                rule.getSpecificPenalty() != null ? rule.getSpecificPenalty() : "",
                rule.getSanctionText() != null ? rule.getSanctionText() : ""
        ).toLowerCase(Locale.ROOT);

        if (combined.contains("khóa tài khoản vĩnh viễn") || combined.contains("khóa vĩnh viễn")) {
            return new RuleLockPolicy(UserStatus.LOCKED, null);
        }
        Matcher daysMatcher = TEMP_LOCK_DAYS_PATTERN.matcher(combined);
        if (daysMatcher.find()) {
            int days = Integer.parseInt(daysMatcher.group(1));
            return new RuleLockPolicy(UserStatus.SUSPENDED, days > 0 ? days : null);
        }
        if (combined.contains("tạm khóa tài khoản")) {
            return new RuleLockPolicy(UserStatus.SUSPENDED, null);
        }
        return null;
    }

    private UUID resolveSanctionTargetUserId(
            Dispute dispute,
            DisputeRule rule,
            DisputeOutcome requestOutcome,
            DisputeOutcome effectiveOutcome) {
        String party = rule.getViolatingParty() != null
                ? rule.getViolatingParty().trim().toUpperCase(Locale.ROOT)
                : "";
        if ("WORKER".equals(party)) {
            return resolveWorkerPartyId(dispute.getComplainantId(), dispute.getRespondentId());
        }
        if ("EO".equals(party)) {
            return resolveEoPartyId(dispute.getComplainantId(), dispute.getRespondentId());
        }
        if (effectiveOutcome == DisputeOutcome.WORKER_FAULT) {
            return resolveWorkerPartyId(dispute.getComplainantId(), dispute.getRespondentId());
        }
        if (effectiveOutcome == DisputeOutcome.EO_FAULT) {
            return resolveEoPartyId(dispute.getComplainantId(), dispute.getRespondentId());
        }
        if (requestOutcome == DisputeOutcome.UPHOLD) {
            return dispute.getComplainantId();
        }
        return null;
    }

    private record RuleLockPolicy(UserStatus status, Integer lockDays) {}

    private void recordUserStatusAuditForLock(
            UUID adminUserId,
            UUID targetUserId,
            UserStatus oldStatus,
            UserStatus newStatus,
            Instant lockUntil,
            String reason) {
        if (auditLogService == null) {
            return;
        }
        try {
            Map<String, Object> oldVal = new HashMap<>();
            oldVal.put("status", oldStatus != null ? oldStatus.name() : "NONE");

            Map<String, Object> newVal = new HashMap<>();
            newVal.put("status", newStatus.name());
            newVal.put("reason", reason);
            if (lockUntil != null) {
                newVal.put("lockUntil", lockUntil.toString());
            }

            auditLogService.logAction(AuditLog.builder()
                    .userId(adminUserId)
                    .entityType("USER")
                    .entityId(targetUserId)
                    .action("UPDATE_USER_STATUS")
                    .oldValues(objectMapper.writeValueAsString(oldVal))
                    .newValues(objectMapper.writeValueAsString(newVal))
                    .ipAddress("INTERNAL")
                    .build());
        } catch (Exception e) {
            log.warn("Không thể ghi AuditLog UPDATE_USER_STATUS cho user {}: {}", targetUserId, e.getMessage());
        }
    }

    public EoStrikeSummaryDto getEoStrikesForDispute(UUID disputeId) {
        Dispute dispute = getDisputeOrThrow(disputeId);
        UUID eoUserId = resolveEoPartyId(dispute.getComplainantId(), dispute.getRespondentId());
        if (eoUserId == null) {
            return EoStrikeSummaryDto.builder()
                    .strikeCount90d(0L)
                    .strikes(List.of())
                    .build();
        }
        EventOrganizer eo = eventOrganizerRepository.findByUser_UserId(eoUserId).orElse(null);
        if (eo == null) {
            return EoStrikeSummaryDto.builder()
                    .eoUserId(eoUserId)
                    .strikeCount90d(0L)
                    .strikes(List.of())
                    .build();
        }
        Instant since90d = Instant.now().minus(java.time.Duration.ofDays(90));
        long count = eoStrikeRepository.countByEo_EoIdAndCreatedAtAfter(eo.getEoId(), since90d);
        List<EoStrike> list = eoStrikeRepository.findByEo_EoIdAndCreatedAtAfterOrderByCreatedAtDesc(eo.getEoId(), since90d);

        List<EoStrikeSummaryDto.StrikeItemDto> items = list.stream()
                .map(s -> EoStrikeSummaryDto.StrikeItemDto.builder()
                        .strikeId(s.getStrikeId())
                        .disputeId(s.getDispute().getDisputeId())
                        .reason(s.getReason())
                        .createdAt(s.getCreatedAt())
                        .build())
                .toList();

        return EoStrikeSummaryDto.builder()
                .eoId(eo.getEoId())
                .eoUserId(eoUserId)
                .strikeCount90d(count)
                .strikes(items)
                .build();
    }

    private void markPaymentDisputed(UUID assignmentId) {
        paymentRepository.findByAssignmentIdForUpdate(assignmentId).ifPresent(payment -> {
            if (payment.getStatus() != PaymentStatus.DISPUTED) {
                PaymentStatus oldStatus = payment.getStatus();
                payment.setStatus(PaymentStatus.DISPUTED);
                paymentRepository.save(payment);
                log.info("Payment {} chuyển từ {} sang DISPUTED (assignment {})",
                        payment.getPaymentId(), oldStatus, assignmentId);
            }
        });
    }

    private record PaymentSyncResult(PaymentStatus before, PaymentStatus after) {
    }

    /**
     * SRS FE-09 ↔ FE-11 (UC-87 / UC-100 / UC-102): Cập nhật trạng thái và số tiền thanh toán sau phán quyết của CSKH/Admin.
     */
    private PaymentSyncResult syncPaymentAfterDisputeDecision(
            Dispute dispute,
            DisputeOutcome effectiveOutcome,
            BigDecimal adjustedAmount,
            boolean preserveLevel1Payment
    ) {
        UUID assignmentId = dispute.getAssignmentId();
        if (assignmentId == null || paymentRepository == null || effectiveOutcome == null) {
            return null;
        }
        if (adjustedAmount != null && adjustedAmount.compareTo(BigDecimal.ZERO) < 0) {
            throw new BadRequestException("Số tiền điều chỉnh không được âm.");
        }
        Payment payment = paymentRepository.findByAssignmentIdForUpdate(assignmentId).orElse(null);
        if (payment == null) {
            return null;
        }
        boolean paymentImpacted = dispute.getType() == DisputeType.PAYMENT
                || payment.getStatus() == PaymentStatus.DISPUTED;
        if (!paymentImpacted) {
            return new PaymentSyncResult(payment.getStatus(), payment.getStatus());
        }

        PaymentStatus oldStatus = payment.getStatus();
        if (preserveLevel1Payment) {
            syncEventTotalPaid(payment.getEventId());
            return new PaymentSyncResult(oldStatus, payment.getStatus());
        }

        BigDecimal agreed = payment.getAgreedAmount() != null ? payment.getAgreedAmount() : BigDecimal.ZERO;
        BigDecimal confirmed = payment.getConfirmedReceivedAmount() != null
                ? payment.getConfirmedReceivedAmount()
                : BigDecimal.ZERO;
        BigDecimal actualWorkerReceived = resolveActualWorkerReceivedAmount(payment, confirmed);

        if (adjustedAmount != null && adjustedAmount.compareTo(actualWorkerReceived) < 0) {
            throw new BadRequestException(
                    "Số tiền điều chỉnh không được nhỏ hơn số tiền nhân sự đã xác nhận thực nhận (" + actualWorkerReceived + ").");
        }

        if (effectiveOutcome == DisputeOutcome.WORKER_FAULT) {
            BigDecimal declared = payment.getDeclaredAmount();
            boolean hasPositiveDeclared = declared != null && declared.compareTo(BigDecimal.ZERO) > 0;
            boolean hasPositiveReceived = actualWorkerReceived != null
                    && actualWorkerReceived.compareTo(BigDecimal.ZERO) > 0;
            if (adjustedAmount != null) {
                BigDecimal settled = adjustedAmount.max(actualWorkerReceived);
                payment.setAgreedAmount(settled);
                if (settled.compareTo(BigDecimal.ZERO) > 0) {
                    payment.setConfirmedReceivedAmount(settled);
                    payment.setRemainingAmount(BigDecimal.ZERO);
                    payment.setStatus(PaymentStatus.CONFIRMED_FULL);
                } else {
                    payment.setConfirmedReceivedAmount(BigDecimal.ZERO);
                    payment.setRemainingAmount(BigDecimal.ZERO);
                    payment.setStatus(PaymentStatus.NOT_DECLARED);
                }
            } else if (hasPositiveDeclared || hasPositiveReceived) {
                BigDecimal rawSettled = hasPositiveDeclared ? declared : actualWorkerReceived;
                BigDecimal settled = rawSettled.max(actualWorkerReceived);
                payment.setAgreedAmount(settled);
                payment.setConfirmedReceivedAmount(settled);
                payment.setRemainingAmount(BigDecimal.ZERO);
                payment.setStatus(PaymentStatus.CONFIRMED_FULL);
            } else {
                // EO chưa khai báo thanh toán, worker chưa nhận tiền và không có mức điều chỉnh -> không ghi nhận nhận đủ agreedAmount
                payment.setAgreedAmount(BigDecimal.ZERO);
                payment.setConfirmedReceivedAmount(BigDecimal.ZERO);
                payment.setRemainingAmount(BigDecimal.ZERO);
                payment.setStatus(PaymentStatus.NOT_DECLARED);
            }
        } else if (effectiveOutcome == DisputeOutcome.PARTIAL) {
            if (adjustedAmount != null) {
                payment.setAgreedAmount(adjustedAmount);
                agreed = adjustedAmount;
            }
            payment.setConfirmedReceivedAmount(actualWorkerReceived);
            BigDecimal remaining = agreed.subtract(actualWorkerReceived).max(BigDecimal.ZERO);
            payment.setRemainingAmount(remaining);
            if (remaining.compareTo(BigDecimal.ZERO) == 0 && actualWorkerReceived.compareTo(BigDecimal.ZERO) > 0) {
                payment.setStatus(PaymentStatus.CONFIRMED_FULL);
            } else {
                payment.setStatus(PaymentStatus.CONFIRMED_PARTIAL);
            }
        } else if (effectiveOutcome == DisputeOutcome.EO_FAULT) {
            if (adjustedAmount != null) {
                payment.setAgreedAmount(adjustedAmount);
                agreed = adjustedAmount;
            }
            payment.setConfirmedReceivedAmount(actualWorkerReceived);
            BigDecimal remaining = agreed.subtract(actualWorkerReceived).max(BigDecimal.ZERO);
            payment.setRemainingAmount(remaining);
            if (remaining.compareTo(BigDecimal.ZERO) == 0 && actualWorkerReceived.compareTo(BigDecimal.ZERO) > 0) {
                payment.setStatus(PaymentStatus.CONFIRMED_FULL);
            } else {
                payment.setStatus(PaymentStatus.DISPUTED);
            }
        } else if (effectiveOutcome == DisputeOutcome.UNVERIFIED) {
            payment.setStatus(PaymentStatus.UNVERIFIED);
        }

        paymentRepository.save(payment);
        syncEventTotalPaid(payment.getEventId());
        log.info("Payment {} đồng bộ phán quyết Dispute ({}): {} -> {} (assignment {})",
                payment.getPaymentId(), effectiveOutcome, oldStatus, payment.getStatus(), assignmentId);
        return new PaymentSyncResult(oldStatus, payment.getStatus());
    }

    /**
     * Phân biệt số tiền Worker thực sự đã xác nhận nhận (qua PaymentTransaction hoặc WorkerConfirmAt)
     * với số tiền được xác lập qua phán quyết Dispute trước đó.
     */
    private BigDecimal resolveActualWorkerReceivedAmount(Payment payment, BigDecimal fallbackConfirmed) {
        if (paymentTransactionRepository != null && payment.getPaymentId() != null) {
            List<PaymentTransaction> txs = paymentTransactionRepository
                    .findByPayment_PaymentIdOrderBySequenceNoAsc(payment.getPaymentId());
            if (txs != null && !txs.isEmpty()) {
                return txs.stream()
                        .filter(tx -> tx.getSupersededAt() == null)
                        .filter(tx -> "RECEIVED_FULL".equals(tx.getWorkerConfirmStatus())
                                || "RECEIVED_PARTIAL".equals(tx.getWorkerConfirmStatus()))
                        .map(PaymentTransaction::getWorkerReceivedAmount)
                        .filter(Objects::nonNull)
                        .filter(amt -> amt.compareTo(BigDecimal.ZERO) > 0)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
            }
        }
        if (payment.getWorkerConfirmedAt() != null
                || (payment.getWorkerConfirmStatus() != null
                        && !"NOT_RECEIVED".equals(payment.getWorkerConfirmStatus()))) {
            return fallbackConfirmed;
        }
        return BigDecimal.ZERO;
    }

    private void syncEventTotalPaid(UUID eventId) {
        if (eventId == null || eventRepository == null || paymentRepository == null) {
            return;
        }
        eventRepository.findByIdForUpdate(eventId).ifPresent(ev -> {
            List<Payment> list = paymentRepository.findByEventId(eventId);
            if (list == null) {
                return;
            }
            BigDecimal sum = list.stream()
                    .filter(p -> p.getStatus() == PaymentStatus.CONFIRMED_FULL
                            || p.getStatus() == PaymentStatus.CONFIRMED_PARTIAL
                            || (p.getConfirmedReceivedAmount() != null
                                    && p.getConfirmedReceivedAmount().compareTo(BigDecimal.ZERO) > 0))
                    .map(p -> {
                        if (p.getConfirmedReceivedAmount() != null
                                && (p.getStatus() == PaymentStatus.CONFIRMED_FULL
                                        || p.getConfirmedReceivedAmount().compareTo(BigDecimal.ZERO) > 0)) {
                            return p.getConfirmedReceivedAmount();
                        }
                        return p.getDeclaredAmount() != null ? p.getDeclaredAmount() : BigDecimal.ZERO;
                    })
                    .filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            ev.setTotalPaid(sum);
            eventRepository.save(ev);
        });
    }

    private boolean isWithinDisputeWindow(Shift shift, Instant now) {
        if (shift == null || shift.getEndTime() == null) {
            return true;
        }
        Instant windowEnd = shift.getEndTime().plus(Duration.ofDays(DISPUTE_WINDOW_DAYS));
        return !now.isAfter(windowEnd);
    }

    private boolean belongsToRequester(ShiftAssignment sa, UUID requesterId, UserRole role) {
        if (sa == null || requesterId == null) {
            return false;
        }
        if (role == UserRole.WORKER) {
            UUID workerUId = (sa.getWorker() != null && sa.getWorker().getUser() != null)
                    ? sa.getWorker().getUser().getUserId()
                    : null;
            return Objects.equals(requesterId, workerUId);
        }
        if (role == UserRole.EVENT_ORGANIZER) {
            UUID eoUId = (sa.getShift() != null
                    && sa.getShift().getEvent() != null
                    && sa.getShift().getEvent().getEventOrganizer() != null
                    && sa.getShift().getEvent().getEventOrganizer().getUser() != null)
                    ? sa.getShift().getEvent().getEventOrganizer().getUser().getUserId()
                    : null;
            return Objects.equals(requesterId, eoUId);
        }
        return false;
    }

    private void enforceDisputeWindow(Shift shift, DisputeType type) {
        if (!isWithinDisputeWindow(shift, Instant.now())) {
            throw new BadRequestException(
                    String.format("Đã quá thời hạn tranh chấp 14 ngày kể từ khi ca kết thúc (ca kết thúc lúc %s)",
                            fmt(shift.getEndTime())));
        }
    }

    /**
     * Xác định hai bên của một ca làm việc: complainant = user gọi API, respondent = bên còn lại.
     */
    private PartyRef resolveParties(UUID requesterId, ShiftAssignment assignment) {
        boolean requesterIsWorker = workerRepository.findByUser_UserId(requesterId).isPresent();
        boolean requesterIsEo = eventOrganizerRepository.findByUser_UserId(requesterId).isPresent();

        if (!requesterIsWorker && !requesterIsEo) {
            throw new BadRequestException("Người dùng không có quyền nộp tranh chấp cho ca làm việc này");
        }

        UUID workerUserId = assignment.getWorker() != null && assignment.getWorker().getUser() != null
                ? assignment.getWorker().getUser().getUserId() : null;
        UUID eoUserId = null;
        if (assignment.getShift() != null && assignment.getShift().getEvent() != null
                && assignment.getShift().getEvent().getEventOrganizer() != null
                && assignment.getShift().getEvent().getEventOrganizer().getUser() != null) {
            eoUserId = assignment.getShift().getEvent().getEventOrganizer().getUser().getUserId();
        }

        if (requesterIsWorker) {
            if (!Objects.equals(requesterId, workerUserId)) {
                throw new BadRequestException("Bạn không phải là Nhân sự của ca làm việc này");
            }
            return new PartyRef(requesterId, eoUserId);
        } else {
            if (!Objects.equals(requesterId, eoUserId)) {
                throw new BadRequestException("Bạn không phải là Ban tổ chức của ca làm việc này");
            }
            return new PartyRef(requesterId, workerUserId);
        }
    }

    private record PartyRef(UUID userId, UUID otherPartyId) {
    }

    private boolean isOpenForEvidence(DisputeStatus status) {
        return status == DisputeStatus.OPEN || status == DisputeStatus.INVESTIGATING;
    }

    private boolean isParty(Dispute dispute, UUID userId) {
        return dispute.getComplainantId().equals(userId) || dispute.getRespondentId().equals(userId);
    }

    private boolean slaAtRisk(Dispute dispute, Instant cutoff) {
        if (COMPLETED_STATUSES.contains(dispute.getStatus())) {
            return false;
        }
        return dispute.getSlaDeadline() != null && dispute.getSlaDeadline().isBefore(cutoff);
    }

    private User currentUserOrThrow(UUID userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Người dùng", "id", userId));
    }

    private Dispute getDisputeOrThrow(UUID disputeId) {
        return disputeRepository.findById(disputeId)
                .orElseThrow(() -> new ResourceNotFoundException("Tranh chấp", "id", disputeId));
    }

    private String normalizeEvidenceJson(String rawEvidence) {
        if (rawEvidence == null || rawEvidence.isBlank()) {
            return null;
        }
        String trimmed = rawEvidence.trim();
        if ((trimmed.startsWith("[") && trimmed.endsWith("]")) || (trimmed.startsWith("{") && trimmed.endsWith("}"))) {
            return trimmed;
        }
        try {
            return objectMapper.writeValueAsString(List.of(trimmed));
        } catch (JsonProcessingException e) {
            return null;
        }
    }

    private void saveNotification(User user, String title, String body, Dispute dispute) {
        try {
            notificationRepository.save(Notification.builder()
                    .user(user)
                    .title(title)
                    .body(body)
                    .type(NotificationType.DISPUTE)
                    .referenceType("DISPUTE")
                    .referenceId(dispute.getDisputeId())
                    .build());
        } catch (Exception ex) {
            log.warn("Không thể lưu thông báo tranh chấp {}: {}",
                    dispute != null ? dispute.getDisputeId() : null, ex.getMessage());
        }
    }

    private void notifyDisputeParties(Dispute dispute, PartyRef parties, String title, String body) {
        notifyParty(dispute.getComplainantId(), title, body, dispute);
        notifyParty(dispute.getRespondentId(), title, body, dispute);
    }

    private void notifyParty(UUID userId, String title, String body, Dispute dispute) {
        if (userId == null) {
            return;
        }
        try {
            userRepository.findById(userId).ifPresent(u -> saveNotification(u, title, body, dispute));
        } catch (Exception ex) {
            log.warn("Không thể thông báo tới user {}: {}", userId, ex.getMessage());
        }
    }

    private void notifyCcTeam(Dispute dispute) {
        try {
            userRepository.findByRole(UserRole.CUSTOMER_CARE).forEach(cc ->
                    saveNotification(cc, "Có tranh chấp mới trong hàng đợi",
                            "Tranh chấp " + dispute.getDisputeId() + " (" + dispute.getType() + ") đang chờ phân công.",
                            dispute));
        } catch (Exception ex) {
            log.warn("Không thể thông báo đội CSKH về tranh chấp {}: {}",
                    dispute != null ? dispute.getDisputeId() : null, ex.getMessage());
        }
    }

    private void notifyAdminsOnEscalation(Dispute dispute) {
        try {
            userRepository.findByRole(UserRole.ADMIN).stream()
                    .filter(admin -> admin.getStatus() == null
                            || admin.getStatus() == com.cani.entity.enums.UserStatus.ACTIVE)
                    .forEach(admin -> saveNotification(
                            admin,
                            "Tranh chấp được kháng nghị lên Level 2",
                            "Tranh chấp " + dispute.getDisputeId() + " (" + dispute.getType()
                                    + ") đã được kháng nghị và đang chờ Quản trị viên ra quyết định cuối.",
                            dispute));
        } catch (Exception ex) {
            log.warn("Không thể thông báo Quản trị viên về tranh chấp kháng nghị {}: {}",
                    dispute != null ? dispute.getDisputeId() : null, ex.getMessage());
        }
    }

    // ------------------------------------------------------------------
    // Audit
    // ------------------------------------------------------------------

    private void recordAudit(UUID actorUserId, String action, Dispute dispute,
                             Map<String, String> oldValues, Map<String, String> newValues) {
        try {
            AuditLog entry = AuditLog.builder()
                    .userId(actorUserId)
                    .action(action)
                    .entityType("DISPUTE")
                    .entityId(dispute.getDisputeId())
                    .oldValues(oldValues != null ? objectMapper.writeValueAsString(oldValues) : null)
                    .newValues(newValues != null ? objectMapper.writeValueAsString(newValues) : null)
                    .build();
            auditLogService.logAction(entry);
        } catch (JsonProcessingException e) {
            log.error("Không thể chuẩn bị AuditLog cho tranh chấp {}: {}", dispute.getDisputeId(), e.getMessage());
        }
    }

    // ------------------------------------------------------------------
    // Mapping
    // ------------------------------------------------------------------

    private List<DisputeDetailResponseDto> toDetailDtosBatch(List<Dispute> disputes, UUID currentUserIdForUnread) {
        if (disputes == null || disputes.isEmpty()) {
            return List.of();
        }

        List<UUID> disputeIds = disputes.stream()
                .map(Dispute::getDisputeId)
                .filter(Objects::nonNull)
                .toList();

        Map<UUID, List<DisputeEvidence>> evidencesByDisputeId = disputeIds.isEmpty()
                ? Map.of()
                : evidenceRepository.findByDisputeIdInOrderByCreatedAtAsc(disputeIds).stream()
                        .filter(e -> e.getDisputeId() != null)
                        .collect(Collectors.groupingBy(DisputeEvidence::getDisputeId));

        Set<UUID> assignmentIds = disputes.stream()
                .map(Dispute::getAssignmentId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, ShiftAssignment> assignmentsById = assignmentIds.isEmpty()
                ? Map.of()
                : shiftAssignmentRepository.findByAssignmentIdIn(assignmentIds).stream()
                        .filter(sa -> sa.getAssignmentId() != null)
                        .collect(Collectors.toMap(ShiftAssignment::getAssignmentId, sa -> sa, (a, b) -> a));

        Map<UUID, List<DisputeDecision>> decisionsByDisputeId = (disputeIds.isEmpty() || disputeDecisionRepository == null)
                ? Map.of()
                : disputeDecisionRepository.findByDisputeIdInOrderByCreatedAtAsc(disputeIds).stream()
                        .filter(dd -> dd.getDisputeId() != null)
                        .collect(Collectors.groupingBy(DisputeDecision::getDisputeId));

        Set<UUID> userIds = new HashSet<>();
        Set<UUID> partyUserIds = new HashSet<>();
        for (Dispute d : disputes) {
            if (d.getComplainantId() != null) {
                userIds.add(d.getComplainantId());
                partyUserIds.add(d.getComplainantId());
            }
            if (d.getRespondentId() != null) {
                userIds.add(d.getRespondentId());
                partyUserIds.add(d.getRespondentId());
            }
            if (d.getAssignedTo() != null) {
                userIds.add(d.getAssignedTo());
            }
        }
        decisionsByDisputeId.values().stream()
                .flatMap(List::stream)
                .map(DisputeDecision::getDecidedBy)
                .filter(Objects::nonNull)
                .forEach(userIds::add);
        Map<UUID, User> usersById = userIds.isEmpty()
                ? Map.of()
                : userRepository.findAllById(userIds).stream()
                        .filter(u -> u.getUserId() != null)
                        .collect(Collectors.toMap(User::getUserId, u -> u, (a, b) -> a));

        Map<UUID, List<SupportConversation>> convsByDisputeId = disputeIds.isEmpty()
                ? Map.of()
                : supportConversationRepository.findByDisputeIdIn(disputeIds).stream()
                        .filter(c -> c.getDisputeId() != null)
                        .collect(Collectors.groupingBy(SupportConversation::getDisputeId));

        Map<UUID, EventOrganizer> eoByUserId = partyUserIds.isEmpty()
                ? Map.of()
                : eventOrganizerRepository.findByUser_UserIdIn(partyUserIds).stream()
                        .filter(eo -> eo.getUser() != null && eo.getUser().getUserId() != null)
                        .collect(Collectors.toMap(eo -> eo.getUser().getUserId(), eo -> eo, (a, b) -> a));

        Map<UUID, Long> strikeCountByEoId = new HashMap<>();
        Instant since90d = Instant.now().minus(Duration.ofDays(90));
        for (EventOrganizer eo : eoByUserId.values()) {
            if (eo.getEoId() != null && !strikeCountByEoId.containsKey(eo.getEoId())) {
                strikeCountByEoId.put(eo.getEoId(), eoStrikeRepository.countByEo_EoIdAndCreatedAtAfter(eo.getEoId(), since90d));
            }
        }

        return disputes.stream().map(dispute -> {
            UUID dId = dispute.getDisputeId();
            EventOrganizer eo = eoByUserId.get(dispute.getComplainantId());
            if (eo == null) {
                eo = eoByUserId.get(dispute.getRespondentId());
            }
            Long eoStrikeCount90d = (eo != null && eo.getEoId() != null)
                    ? strikeCountByEoId.get(eo.getEoId())
                    : null;

            return buildDetailResponseDto(
                    dispute,
                    evidencesByDisputeId.getOrDefault(dId, List.of()),
                    dispute.getAssignmentId() != null ? assignmentsById.get(dispute.getAssignmentId()) : null,
                    usersById,
                    convsByDisputeId.getOrDefault(dId, List.of()),
                    eoStrikeCount90d,
                    currentUserIdForUnread,
                    List.of(),
                    decisionsByDisputeId.getOrDefault(dId, List.of())
            );
        }).toList();
    }

    private DisputeDetailResponseDto toDetailDto(Dispute dispute) {
        return toDetailDto(dispute, null);
    }

    private DisputeDetailResponseDto toDetailDto(Dispute dispute, UUID viewerUserId) {
        List<DisputeEvidence> rawEvidences = evidenceRepository.findByDisputeIdOrderByCreatedAtAsc(dispute.getDisputeId());
        ShiftAssignment assignment = dispute.getAssignmentId() != null
                ? shiftAssignmentRepository.findWithDetailsByAssignmentId(dispute.getAssignmentId()).orElse(null)
                : null;

        List<DisputeDecision> rawDecisions = disputeDecisionRepository != null
                ? disputeDecisionRepository.findByDisputeIdOrderByCreatedAtAsc(dispute.getDisputeId())
                : List.of();

        Set<UUID> userIds = new HashSet<>();
        if (dispute.getComplainantId() != null) userIds.add(dispute.getComplainantId());
        if (dispute.getRespondentId() != null) userIds.add(dispute.getRespondentId());
        if (dispute.getAssignedTo() != null) userIds.add(dispute.getAssignedTo());
        if (rawDecisions != null) {
            for (DisputeDecision dd : rawDecisions) {
                if (dd.getDecidedBy() != null) userIds.add(dd.getDecidedBy());
            }
        }
        Map<UUID, User> usersById = new HashMap<>();
        if (!userIds.isEmpty()) {
            userRepository.findAllById(userIds).forEach(u -> {
                if (u != null && u.getUserId() != null) {
                    usersById.put(u.getUserId(), u);
                }
            });
            // Giữ fallback cho unit test chỉ stub userRepository.findById(...)
            if (usersById.isEmpty()) {
                for (UUID uid : userIds) {
                    userRepository.findById(uid).ifPresent(u -> usersById.put(u.getUserId(), u));
                }
            }
        }

        List<SupportConversation> convs = supportConversationRepository.findByDisputeId(dispute.getDisputeId());

        Long eoStrikeCount90d = null;
        UUID eoPartyUserId = resolveEoPartyId(dispute.getComplainantId(), dispute.getRespondentId());
        if (eoPartyUserId != null) {
            EventOrganizer eo = eventOrganizerRepository.findByUser_UserId(eoPartyUserId).orElse(null);
            if (eo != null) {
                eoStrikeCount90d = eoStrikeRepository.countByEo_EoIdAndCreatedAtAfter(
                        eo.getEoId(), Instant.now().minus(Duration.ofDays(90)));
            }
        }

        List<DisputeDetailResponseDto.ShiftProofDto> shiftProofs = shiftProofCollector != null
                ? shiftProofCollector.collect(dispute, assignment, usersById)
                : List.of();

        return buildDetailResponseDto(dispute, rawEvidences, assignment, usersById, convs, eoStrikeCount90d, viewerUserId, shiftProofs, rawDecisions);
    }

    private DisputeDetailResponseDto buildDetailResponseDto(
            Dispute dispute,
            List<DisputeEvidence> rawEvidences,
            ShiftAssignment assignment,
            Map<UUID, User> usersById,
            List<SupportConversation> convs,
            Long eoStrikeCount90d,
            UUID currentUserIdForUnread,
            List<DisputeDetailResponseDto.ShiftProofDto> shiftProofs
    ) {
        return buildDetailResponseDto(dispute, rawEvidences, assignment, usersById, convs, eoStrikeCount90d, currentUserIdForUnread, shiftProofs, List.of());
    }

    private DisputeDetailResponseDto buildDetailResponseDto(
            Dispute dispute,
            List<DisputeEvidence> rawEvidences,
            ShiftAssignment assignment,
            Map<UUID, User> usersById,
            List<SupportConversation> convs,
            Long eoStrikeCount90d,
            UUID currentUserIdForUnread,
            List<DisputeDetailResponseDto.ShiftProofDto> shiftProofs,
            List<DisputeDecision> rawDecisions
    ) {
        List<DisputeDetailResponseDto.EvidenceDto> evidences = new ArrayList<>();
        if (rawEvidences != null) {
            for (DisputeEvidence e : rawEvidences) {
                List<String> urls = (shiftProofCollector != null && e.getFileUrl() != null && e.getFileUrl().trim().startsWith("{"))
                        ? shiftProofCollector.extractEvidenceUrls(e.getFileUrl())
                        : (e.getFileUrl() != null ? List.of(e.getFileUrl()) : List.of());
                for (String url : urls) {
                    evidences.add(DisputeDetailResponseDto.EvidenceDto.builder()
                            .id(e.getEvidenceId())
                            .party(e.getParty())
                            .fileType(e.getFileType())
                            .fileUrl(url)
                            .label(e.getLabel())
                            .createdAt(e.getCreatedAt())
                            .build());
                }
            }
        }

        // Đảm bảo nếu bằng chứng được lưu ở cột evidence của đơn thì Admin vẫn xem được đầy đủ
        if (evidences.isEmpty() && dispute.getEvidence() != null && !dispute.getEvidence().isBlank()) {
            List<String> urls = shiftProofCollector != null
                    ? shiftProofCollector.extractEvidenceUrls(dispute.getEvidence())
                    : List.of(dispute.getEvidence().trim());
            for (String url : urls) {
                if (url == null || url.isBlank()) continue;
                evidences.add(DisputeDetailResponseDto.EvidenceDto.builder()
                        .party(dispute.getComplainantId())
                        .fileType(DisputeEvidenceType.IMAGE)
                        .fileUrl(url)
                        .label("Ảnh minh chứng kèm theo đơn")
                        .createdAt(dispute.getCreatedAt())
                        .build());
            }
        }

        String eventName = null;
        String jobType = null;
        Instant shiftStartTime = null;
        Instant shiftEndTime = null;
        String shiftLocation = null;

        if (assignment != null && assignment.getShift() != null) {
            Shift shift = assignment.getShift();
            jobType = shift.getJobType();
            shiftStartTime = shift.getStartTime();
            shiftEndTime = shift.getEndTime();
            shiftLocation = shift.getLocationAddress();
            if (shift.getEvent() != null) {
                eventName = shift.getEvent().getName();
            }
        }

        User complainant = dispute.getComplainantId() != null ? usersById.get(dispute.getComplainantId()) : null;
        String complainantName = complainant != null ? complainant.getFullName() : null;
        String complainantRole = complainant != null && complainant.getRole() != null ? complainant.getRole().name() : null;
        String complainantPhone = complainant != null ? complainant.getPhone() : null;

        User respondent = dispute.getRespondentId() != null ? usersById.get(dispute.getRespondentId()) : null;
        String respondentName = respondent != null ? respondent.getFullName() : null;
        String respondentRole = respondent != null && respondent.getRole() != null ? respondent.getRole().name() : null;
        String respondentPhone = respondent != null ? respondent.getPhone() : null;

        User assignedUser = dispute.getAssignedTo() != null ? usersById.get(dispute.getAssignedTo()) : null;
        String assignedToName = resolveUserDisplayName(assignedUser);

        boolean viewerIsParty = currentUserIdForUnread != null
                && (Objects.equals(currentUserIdForUnread, dispute.getComplainantId())
                        || Objects.equals(currentUserIdForUnread, dispute.getRespondentId()));

        int unreadStaff = 0;
        int workerUnread = 0;
        int eoUnread = 0;
        String lastSender = null;
        Instant lastMsgAt = null;
        Instant partyOwnLastMsgAt = null;
        Integer userUnreadOverride = viewerIsParty ? 0 : null;

        if (convs != null) {
            for (SupportConversation c : convs) {
                if (c.getUnreadStaffCount() != null) {
                    unreadStaff += c.getUnreadStaffCount();
                    if ("WORKER".equalsIgnoreCase(c.getDisputeParty())) {
                        workerUnread += c.getUnreadStaffCount();
                    } else if ("EO".equalsIgnoreCase(c.getDisputeParty())) {
                        eoUnread += c.getUnreadStaffCount();
                    }
                }
                if (currentUserIdForUnread != null
                        && Objects.equals(c.getUserId(), currentUserIdForUnread)
                        && ("EO".equalsIgnoreCase(c.getDisputeParty()) || "WORKER".equalsIgnoreCase(c.getDisputeParty()))) {
                    userUnreadOverride = c.getUnreadUserCount() != null ? c.getUnreadUserCount() : 0;
                    if (c.getLastMessageAt() != null
                            && (partyOwnLastMsgAt == null || c.getLastMessageAt().isAfter(partyOwnLastMsgAt))) {
                        partyOwnLastMsgAt = c.getLastMessageAt();
                    }
                }
                if (c.getLastMessageAt() != null) {
                    if (lastMsgAt == null || c.getLastMessageAt().isAfter(lastMsgAt)) {
                        lastMsgAt = c.getLastMessageAt();
                        lastSender = c.getDisputeParty();
                    }
                }
            }
        }

        int finalUnreadCount = userUnreadOverride != null ? userUnreadOverride : unreadStaff;
        // BR-53: Ẩn toàn bộ trạng thái hội thoại đối phương khỏi bên liên quan (EO/Worker)
        Integer exposedWorkerUnread = viewerIsParty ? null : workerUnread;
        Integer exposedEoUnread = viewerIsParty ? null : eoUnread;
        String exposedLastSender = viewerIsParty ? null : lastSender;
        Instant exposedLastMsgAt = viewerIsParty ? partyOwnLastMsgAt : lastMsgAt;

        return DisputeDetailResponseDto.builder()
                .id(dispute.getDisputeId())
                .assignmentId(dispute.getAssignmentId())
                .complainantId(dispute.getComplainantId())
                .respondentId(dispute.getRespondentId())
                .assignedTo(dispute.getAssignedTo())
                .assignedToName(assignedToName)
                .complainantName(complainantName)
                .complainantRole(complainantRole)
                .complainantPhone(complainantPhone)
                .respondentName(respondentName)
                .respondentRole(respondentRole)
                .respondentPhone(respondentPhone)
                .eventName(eventName)
                .jobType(jobType)
                .shiftStartTime(shiftStartTime)
                .shiftEndTime(shiftEndTime)
                .shiftLocation(shiftLocation)
                .type(dispute.getType())
                .title(dispute.getTitle())
                .description(dispute.getDescription())
                .status(dispute.getStatus())
                .outcome(dispute.getOutcome())
                .slaDeadline(dispute.getSlaDeadline())
                .resolution(dispute.getResolution())
                .decisionRationale(dispute.getDecisionRationale())
                .escalationReason(dispute.getEscalationReason())
                .escalatedAt(dispute.getEscalatedAt())
                .finalDecisionRationale(dispute.getFinalDecisionRationale())
                .finalOutcome(dispute.getFinalOutcome())
                .adjustedAmount(dispute.getAdjustedAmount())
                .finalDecidedAt(dispute.getFinalDecidedAt())
                .rsPenaltyApplied(dispute.getRsPenaltyApplied())
                .eoStrikeCount90d(eoStrikeCount90d)
                .createdAt(dispute.getCreatedAt())
                .updatedAt(dispute.getUpdatedAt())
                .resolvedAt(dispute.getResolvedAt())
                .unreadCount(finalUnreadCount)
                .workerUnreadCount(exposedWorkerUnread)
                .eoUnreadCount(exposedEoUnread)
                .lastMessageSenderParty(exposedLastSender)
                .lastMessageAt(exposedLastMsgAt)
                .evidences(evidences)
                .shiftProofs(shiftProofs != null ? shiftProofs : List.of())
                .decisions(mapDecisions(rawDecisions, usersById))
                .build();
    }

    private DisputeEvidenceType inferEvidenceTypeFromUrl(String url) {
        if (url == null) {
            return DisputeEvidenceType.IMAGE;
        }
        String clean = url.trim().toLowerCase(Locale.ROOT);
        int qIdx = clean.indexOf('?');
        if (qIdx >= 0) {
            clean = clean.substring(0, qIdx);
        }
        if (clean.endsWith(".mp4") || clean.endsWith(".mov") || clean.endsWith(".webm")) {
            return DisputeEvidenceType.VIDEO;
        }
        if (clean.endsWith(".pdf") || clean.endsWith(".doc") || clean.endsWith(".docx")) {
            return DisputeEvidenceType.DOCUMENT;
        }
        return DisputeEvidenceType.IMAGE;
    }

    private List<DisputeDetailResponseDto.DecisionDto> mapDecisions(
            List<DisputeDecision> rawDecisions,
            Map<UUID, User> usersById
    ) {
        if (rawDecisions == null || rawDecisions.isEmpty()) {
            return List.of();
        }
        return rawDecisions.stream()
                .map(dd -> {
                    User decider = dd.getDecidedBy() != null ? usersById.get(dd.getDecidedBy()) : null;
                    return DisputeDetailResponseDto.DecisionDto.builder()
                            .id(dd.getDecisionId())
                            .decisionLevel(dd.getDecisionLevel())
                            .decidedBy(dd.getDecidedBy())
                            .decidedByName(decider != null ? decider.getFullName() : null)
                            .deciderRole(dd.getDeciderRole())
                            .outcome(dd.getOutcome())
                            .effectiveOutcome(dd.getEffectiveOutcome())
                            .adjustedAmount(dd.getAdjustedAmount())
                            .rationale(dd.getRationale())
                            .penaltyWaiverReason(dd.getPenaltyWaiverReason())
                            .paymentStatusBefore(dd.getPaymentStatusBefore())
                            .paymentStatusAfter(dd.getPaymentStatusAfter())
                            .createdAt(dd.getCreatedAt())
                            .build();
                })
                .toList();
    }

    private DisputeQueueItemDto toQueueItemDto(
            Dispute dispute,
            Instant slaRiskCutoff,
            List<SupportConversation> convs,
            ShiftAssignment sa,
            Map<UUID, User> usersById
    ) {
        int unreadStaff = 0;
        int workerUnread = 0;
        int eoUnread = 0;
        String lastSender = null;
        Instant lastMsgAt = null;

        if (convs != null) {
            for (SupportConversation c : convs) {
                if (c.getUnreadStaffCount() != null) {
                    unreadStaff += c.getUnreadStaffCount();
                    if ("WORKER".equalsIgnoreCase(c.getDisputeParty())) {
                        workerUnread += c.getUnreadStaffCount();
                    } else if ("EO".equalsIgnoreCase(c.getDisputeParty())) {
                        eoUnread += c.getUnreadStaffCount();
                    }
                }
                if (c.getLastMessageAt() != null) {
                    if (lastMsgAt == null || c.getLastMessageAt().isAfter(lastMsgAt)) {
                        lastMsgAt = c.getLastMessageAt();
                        lastSender = c.getDisputeParty();
                    }
                }
            }
        }

        String workerName = null;
        String eoName = null;
        String eventName = null;
        String jobType = null;
        Instant shiftStartTime = null;
        Instant shiftEndTime = null;
        String shiftLocation = null;

        if (sa != null) {
            if (sa.getWorker() != null) {
                workerName = sa.getWorker().getFullName() != null ? sa.getWorker().getFullName()
                        : (sa.getWorker().getUser() != null ? sa.getWorker().getUser().getFullName() : null);
            }
            if (sa.getShift() != null) {
                Shift shift = sa.getShift();
                jobType = shift.getJobType();
                shiftStartTime = shift.getStartTime();
                shiftEndTime = shift.getEndTime();
                shiftLocation = shift.getLocationAddress();
                if (shift.getEvent() != null) {
                    eventName = shift.getEvent().getName();
                    if (shift.getEvent().getEventOrganizer() != null) {
                        EventOrganizer eo = shift.getEvent().getEventOrganizer();
                        eoName = eo.getCompanyName() != null ? eo.getCompanyName()
                                : (eo.getUser() != null ? eo.getUser().getFullName() : null);
                    }
                }
            }
        }

        User comp = dispute.getComplainantId() != null ? usersById.get(dispute.getComplainantId()) : null;
        User resp = dispute.getRespondentId() != null ? usersById.get(dispute.getRespondentId()) : null;
        User assignedUser = dispute.getAssignedTo() != null ? usersById.get(dispute.getAssignedTo()) : null;

        if (workerName == null || eoName == null) {
            if (comp != null) {
                if (comp.getRole() == UserRole.WORKER && workerName == null) workerName = comp.getFullName();
                else if (comp.getRole() == UserRole.EVENT_ORGANIZER && eoName == null) eoName = comp.getFullName();
            }
            if (resp != null) {
                if (resp.getRole() == UserRole.WORKER && workerName == null) workerName = resp.getFullName();
                else if (resp.getRole() == UserRole.EVENT_ORGANIZER && eoName == null) eoName = resp.getFullName();
            }
        }

        String lastSenderName = null;
        if ("WORKER".equalsIgnoreCase(lastSender)) {
            lastSenderName = workerName;
        } else if ("EO".equalsIgnoreCase(lastSender)) {
            lastSenderName = eoName;
        }

        return DisputeQueueItemDto.builder()
                .id(dispute.getDisputeId())
                .assignmentId(dispute.getAssignmentId())
                .type(dispute.getType())
                .title(dispute.getTitle())
                .status(dispute.getStatus())
                .slaDeadline(dispute.getSlaDeadline())
                .createdAt(dispute.getCreatedAt())
                .resolvedAt(dispute.getResolvedAt())
                .complainantId(dispute.getComplainantId())
                .complainantName(comp != null ? comp.getFullName() : null)
                .complainantRole(comp != null && comp.getRole() != null ? comp.getRole().name() : null)
                .respondentId(dispute.getRespondentId())
                .respondentName(resp != null ? resp.getFullName() : null)
                .respondentRole(resp != null && resp.getRole() != null ? resp.getRole().name() : null)
                .assignedTo(dispute.getAssignedTo())
                .assignedToName(resolveUserDisplayName(assignedUser))
                .eventName(eventName)
                .jobType(jobType)
                .shiftStartTime(shiftStartTime)
                .shiftEndTime(shiftEndTime)
                .shiftLocation(shiftLocation)
                .escalated(dispute.getStatus() == DisputeStatus.ESCALATED)
                .slaAtRisk(slaAtRisk(dispute, slaRiskCutoff))
                .unreadCount(unreadStaff)
                .workerUnreadCount(workerUnread)
                .eoUnreadCount(eoUnread)
                .workerName(workerName)
                .eoName(eoName)
                .lastMessageSenderParty(lastSender)
                .lastMessageSenderName(lastSenderName)
                .lastMessageAt(lastMsgAt)
                .build();
    }

    private String resolveUserDisplayName(User user) {
        if (user == null) {
            return null;
        }
        if (user.getFullName() != null && !user.getFullName().isBlank()) {
            return user.getFullName();
        }
        if (user.getEmail() != null && !user.getEmail().isBlank()) {
            return user.getEmail();
        }
        return user.getPhone();
    }

    private String fmt(Instant instant) {
        return instant != null ? instant.toString() : "—";
    }
}
