package com.cani.service;

import com.cani.dto.invite.CreateInviteRequestDto;
import com.cani.dto.invite.InviteResponseDto;
import com.cani.dto.invite.JoinInviteResponseDto;
import com.cani.entity.*;
import com.cani.entity.enums.AssignmentSource;
import com.cani.entity.enums.AssignmentStatus;
import com.cani.entity.enums.InviteTargetType;
import com.cani.entity.enums.ShiftStatus;
import com.cani.exception.AppException;
import com.cani.exception.BadRequestException;
import com.cani.exception.ResourceNotFoundException;
import com.cani.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class InviteService {

    private final InviteRepository inviteRepository;
    private final ShiftRepository shiftRepository;
    private final EventOrganizerRepository eventOrganizerRepository;
    private final WorkerRepository workerRepository;
    private final ShiftAssignmentRepository shiftAssignmentRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private WorkerGroupMembershipRepository workerGroupMembershipRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private WorkerGroupRepository workerGroupRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private jakarta.persistence.EntityManager entityManager;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private NotificationService notificationService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private WorkerShiftEligibilityService workerShiftEligibilityService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private WorkerSkillRepository workerSkillRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private ShiftSkillRequirementRepository shiftSkillRequirementRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private WorkerAvailabilityRepository workerAvailabilityRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private BlockListService blockListService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private SkillRepository skillRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private AuditLogService auditLogService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    @org.springframework.context.annotation.Lazy
    private MatchingDispatchService matchingDispatchService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private WageReviewService wageReviewService;

    @Value("${cani.frontend-base-url:http://localhost:5173}")
    private String frontendBaseUrl;

    private String resolveFrontendBaseUrl() {
        String base = (frontendBaseUrl == null || frontendBaseUrl.isBlank())
                ? "http://localhost:5173"
                : frontendBaseUrl.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base.isEmpty() ? "http://localhost:5173" : base;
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
                skillRepository
        );
    }

    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    /**
     * UC-72: EO sinh Link & Mã mời trực tiếp cho Ca làm việc (Invite Mode)
     */
    @Transactional
    public InviteResponseDto generateShiftInvite(UUID eoUserId, UUID shiftId, CreateInviteRequestDto request) {
        EventOrganizer eo = eventOrganizerRepository.findByUser_UserId(eoUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy hồ sơ Ban tổ chức sự kiện"));

        Shift shift = shiftRepository.findById(shiftId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy ca làm việc ID: " + shiftId));

        if (!shift.getEvent().getEventOrganizer().getEoId().equals(eo.getEoId())) {
            throw new AppException("Bạn không có quyền quản lý ca làm việc này", HttpStatus.FORBIDDEN);
        }
        ensureShiftOpenForInvite(shift);

        InviteTargetType targetType = (request != null && request.getTargetType() != null)
                ? request.getTargetType()
                : InviteTargetType.SHIFT;
        UUID targetGroupId = (request != null) ? request.getGroupId() : null;
        WorkerGroup targetGroup = null;
        if (targetType == InviteTargetType.GROUP) {
            if (targetGroupId == null) {
                throw new BadRequestException("Vui lòng chọn Đội nhóm cần gửi lời mời");
            }
            if (workerGroupRepository == null) {
                throw new BadRequestException("Hệ thống chưa sẵn sàng xử lý lời mời Đội nhóm");
            }
            targetGroup = workerGroupRepository.findById(targetGroupId)
                    .orElseThrow(() -> new ResourceNotFoundException("WorkerGroup", "id", targetGroupId));
            if (!Boolean.TRUE.equals(targetGroup.getIsActive())) {
                throw new BadRequestException("Đội nhóm này hiện đã ngừng hoạt động");
            }
        }

        // Kiểm tra xem đã có mã mời SHIFT đang kích hoạt chưa (với GROUP invite luôn tạo mã riêng cho từng đội)
        if (targetType == InviteTargetType.SHIFT) {
            Optional<Invite> existingInvite =
                    inviteRepository.findFirstByShift_ShiftIdAndIsActiveTrueOrderByCreatedAtDesc(shiftId);
            if (existingInvite.isPresent()) {
                Invite inv = existingInvite.get();
                if (inv.getTargetType() == InviteTargetType.SHIFT
                        && (inv.getExpiresAt() == null || inv.getExpiresAt().isAfter(Instant.now()))) {
                    return mapToDto(inv);
                } else if (inv.getExpiresAt() != null && !inv.getExpiresAt().isAfter(Instant.now())) {
                    inv.setIsActive(false);
                    inviteRepository.save(inv);
                }
            }
        }

        int required = shift.getRequiredWorkers() != null ? shift.getRequiredWorkers() : 1;
        int confirmed = shift.getConfirmedWorkers() != null ? shift.getConfirmedWorkers() : 0;
        int remaining = Math.max(1, required - confirmed);
        int defaultMaxUses = (targetGroup != null && targetGroup.getMemberCount() != null && targetGroup.getMemberCount() > 0)
                ? Math.min(remaining, targetGroup.getMemberCount())
                : remaining;
        int maxUses = (request != null && request.getMaxUses() != null)
                ? request.getMaxUses()
                : defaultMaxUses;

        int expiryHours = request != null && request.getExpiryHours() != null
                ? request.getExpiryHours()
                : 48;

        String code = generateUniqueCode();

        Invite invite = Invite.builder()
                .event(shift.getEvent())
                .shift(shift)
                .targetType(targetType)
                .groupId(targetType == InviteTargetType.GROUP ? targetGroupId : null)
                .code(code)
                .maxUses(maxUses)
                .usedCount(0)
                .expiresAt(Instant.now().plus(expiryHours, ChronoUnit.HOURS))
                .isActive(true)
                .build();

        Invite saved = inviteRepository.save(invite);
        log.info("EO {} đã sinh mã mời {} (type={}, groupId={}) cho ca {}",
                eo.getEoId(), code, targetType, targetGroupId, shiftId);

        if (targetGroup != null && targetGroup.getLeaderWorkerId() != null && notificationService != null) {
            final WorkerGroup invitedGroup = targetGroup;
            workerRepository.findById(invitedGroup.getLeaderWorkerId()).ifPresent(leaderW -> {
                if (leaderW.getUser() != null && leaderW.getUser().getUserId() != null) {
                    try {
                        notificationService.createAndSend(
                                leaderW.getUser().getUserId(),
                                "Lời mời trực tiếp từ Ban tổ chức cho đội " + invitedGroup.getName(),
                                "Ban tổ chức mời đội \"" + invitedGroup.getName() + "\" tham gia ca \""
                                        + shift.getJobType() + "\" (" + shift.getEvent().getName()
                                        + "). Mã mời đội: " + code + ".",
                                com.cani.entity.enums.NotificationType.GROUP,
                                "SHIFT",
                                shiftId,
                                java.util.Map.of(
                                        "shiftId", shiftId.toString(),
                                        "groupId", invitedGroup.getGroupId().toString(),
                                        "inviteCode", code,
                                        "type", "EO_DIRECT_GROUP_INVITE"
                                ));
                    } catch (Exception ex) {
                        log.warn("Không thể gửi thông báo EO Direct Group Invite cho leader {}: {}",
                                invitedGroup.getLeaderWorkerId(), ex.getMessage());
                    }
                }
            });
        }
        return mapToDto(saved);
    }

    /**
     * Lấy mã mời đang hoạt động của ca
     */
    @Transactional(readOnly = true)
    public InviteResponseDto getShiftInvite(UUID eoUserId, UUID shiftId) {
        EventOrganizer eo = eventOrganizerRepository.findByUser_UserId(eoUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy hồ sơ Ban tổ chức sự kiện"));

        Shift shift = shiftRepository.findById(shiftId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy ca làm việc ID: " + shiftId));

        if (!shift.getEvent().getEventOrganizer().getEoId().equals(eo.getEoId())) {
            throw new AppException("Bạn không có quyền quản lý ca làm việc này", HttpStatus.FORBIDDEN);
        }
        ensureShiftOpenForInvite(shift);

        Invite invite = inviteRepository
                .findFirstByShift_ShiftIdAndIsActiveTrueOrderByCreatedAtDesc(shiftId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Ca làm việc này chưa có mã mời trực tiếp nào"
                ));

        return mapToDto(invite);
    }

    private void ensureShiftOpenForInvite(Shift shift) {
        Event event = shift.getEvent();
        if (event != null) {
            if (event.getStatus() == com.cani.entity.enums.EventStatus.DRAFT) {
                throw new BadRequestException("Không thể tạo hoặc lấy mã mời khi sự kiện đang ở trạng thái Bản nháp");
            }
            if (event.getStatus() == com.cani.entity.enums.EventStatus.SUSPENDED) {
                throw new BadRequestException("Không thể tạo hoặc lấy mã mời khi sự kiện đang bị tạm đình chỉ");
            }
            if (event.getStatus() == com.cani.entity.enums.EventStatus.CANCELLED
                    || event.getStatus() == com.cani.entity.enums.EventStatus.COMPLETED
                    || (event.getEndTime() != null && Instant.now().isAfter(event.getEndTime()))) {
                throw new BadRequestException("Không thể tạo hoặc lấy mã mời vì sự kiện đã kết thúc hoặc đã bị hủy");
            }
        }
        if (shift.getStatus() == ShiftStatus.DRAFT) {
            throw new BadRequestException("Không thể tạo hoặc lấy mã mời khi ca làm việc đang ở trạng thái Bản nháp");
        }
        if (shift.getStatus() == ShiftStatus.SUSPENDED) {
            throw new BadRequestException("Không thể tạo hoặc lấy mã mời khi ca làm việc đang bị tạm đình chỉ");
        }
        if (shift.getStatus() == ShiftStatus.CANCELLED
                || shift.getStatus() == ShiftStatus.COMPLETED
                || (shift.getEndTime() != null && Instant.now().isAfter(shift.getEndTime()))) {
            throw new BadRequestException("Không thể tạo hoặc lấy mã mời vì ca làm việc đã kết thúc hoặc đã bị hủy");
        }
        if (wageReviewService != null) {
            wageReviewService.validateShiftCanActivate(shift);
        }
    }

    /**
     * Tra cứu thông tin chi tiết qua Mã mời (Công khai cho Worker xem trước khi bấm nhận)
     */
    @Transactional(readOnly = true)
    public InviteResponseDto getInviteDetails(String code) {
        String cleanCode = code != null ? code.trim().toUpperCase() : "";
        Invite invite = inviteRepository.findByCodeAndIsActiveTrue(cleanCode)
                .orElseThrow(() -> new ResourceNotFoundException("Mã mời không tồn tại hoặc đã hết hiệu lực"));

        if (invite.getExpiresAt() != null && invite.getExpiresAt().isBefore(Instant.now())) {
            throw new BadRequestException("Mã mời này đã hết hạn sử dụng");
        }

        if (invite.getUsedCount() >= invite.getMaxUses()) {
            throw new BadRequestException("Mã mời này đã đủ số lượng người đăng ký");
        }

        return mapToDto(invite);
    }

    /**
     * UC-73: Worker tham gia ca làm việc qua Mã mời hoặc Quét QR mời (Invite Mode)
     */
    @Transactional
    public JoinInviteResponseDto joinViaInviteCode(UUID workerUserId, String code) {
        return joinViaInviteCode(workerUserId, code, null);
    }

    /**
     * UC-73: Worker tham gia ca làm việc qua Mã mời (hỗ trợ ghi nhận lý do ngoại lệ EO cho điều kiện không liên quan an toàn)
     */
    @Transactional
    public JoinInviteResponseDto joinViaInviteCode(UUID workerUserId, String code, String overrideReason) {
        Worker worker = workerRepository.findByUser_UserId(workerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Tài khoản chưa đăng ký hồ sơ Nhân sự"));

        String cleanCode = code != null ? code.trim().toUpperCase() : "";
        Invite invite = inviteRepository.findByCodeAndIsActiveTrue(cleanCode)
                .orElseThrow(() -> new BadRequestException("Mã mời không hợp lệ hoặc đã bị vô hiệu hóa"));

        if (invite.getExpiresAt() != null && invite.getExpiresAt().isBefore(Instant.now())) {
            throw new BadRequestException("Mã mời này đã hết hạn hiệu lực");
        }

        if (invite.getUsedCount() >= invite.getMaxUses()) {
            throw new BadRequestException("Ca làm việc đã đủ số lượng nhân sự đăng ký qua mã mời này");
        }

        Shift rawShift = invite.getShift();
        if (rawShift == null) {
            throw new BadRequestException("Mã mời không gắn với ca làm việc cụ thể nào");
        }
        final Shift shift = shiftRepository.findByIdForUpdate(rawShift.getShiftId())
                .orElseThrow(() -> new ResourceNotFoundException("Ca làm việc", "id", rawShift.getShiftId()));
        if (entityManager != null && entityManager.contains(shift)) {
            entityManager.refresh(shift);
        }
        if (entityManager != null && entityManager.contains(invite)) {
            entityManager.refresh(invite);
        }
        if (!Boolean.TRUE.equals(invite.getIsActive())) {
            throw new BadRequestException("Mã mời không hợp lệ hoặc đã bị vô hiệu hóa");
        }
        if (invite.getExpiresAt() != null && invite.getExpiresAt().isBefore(Instant.now())) {
            throw new BadRequestException("Mã mời này đã hết hạn hiệu lực");
        }
        if (invite.getUsedCount() >= invite.getMaxUses()) {
            throw new BadRequestException("Ca làm việc đã đủ số lượng nhân sự đăng ký qua mã mời này");
        }
        if (shift.getStatus() == ShiftStatus.SUSPENDED
                || (shift.getEvent() != null && shift.getEvent().getStatus() == com.cani.entity.enums.EventStatus.SUSPENDED)) {
            throw new BadRequestException("Ca làm việc hoặc sự kiện này đang bị tạm đình chỉ, không thể đăng ký tham gia");
        }

        // Kiểm tra xem worker đã tham gia ca này chưa
        Optional<ShiftAssignment> existing = shiftAssignmentRepository.findByShift_ShiftIdAndWorker_WorkerId(
                shift.getShiftId(), worker.getWorkerId()
        );
        if (existing.isPresent()) {
            ShiftAssignment sa = existing.get();
            if (sa.getStatus() != AssignmentStatus.CANCELLED) {
                throw new BadRequestException(
                        "Bạn đã đăng ký tham gia ca làm việc này rồi (Trạng thái: " + sa.getStatus() + ")"
                );
            }
        }

        WorkerShiftEligibilityService.EligibilityResult eligibility = getEligibilityService().evaluate(
                worker,
                shift,
                WorkerShiftEligibilityService.MatchingChannel.INVITE_MODE,
                overrideReason
        );
        if (!eligibility.eligible()) {
            throw new BadRequestException(eligibility.reasonMessageVi());
        }

        // Tính thù lao dự kiến
        long hours = 4;
        if (shift.getStartTime() != null && shift.getEndTime() != null) {
            hours = Math.max(1, Duration.between(shift.getStartTime(), shift.getEndTime()).toHours());
        }
        BigDecimal hourlyWage = shift.getHourlyWage() != null ? shift.getHourlyWage() : BigDecimal.valueOf(50000);
        BigDecimal agreedAmount = hourlyWage.multiply(BigDecimal.valueOf(hours));

        String cleanOverrideReason =
                (eligibility.overrideApplied() && overrideReason != null && !overrideReason.isBlank())
                        ? overrideReason.trim()
                        : null;

        boolean isGroupInvite = invite.getTargetType() == InviteTargetType.GROUP && invite.getGroupId() != null;
        if (isGroupInvite && workerGroupMembershipRepository != null) {
            boolean isActiveMemberOfInvitedGroup = workerGroupMembershipRepository
                    .findByWorkerGroup_GroupIdAndWorker_WorkerId(invite.getGroupId(), worker.getWorkerId())
                    .filter(m -> m.getStatus() == com.cani.entity.enums.MembershipStatus.ACTIVE)
                    .isPresent();
            if (!isActiveMemberOfInvitedGroup) {
                throw new BadRequestException("Mã mời này chỉ dành riêng cho thành viên chính thức của đội nhóm được mời");
            }
        }

        // Tạo ShiftAssignment: chỉ gán source = GROUP & groupId khi là mã mời dành cho Đội nhóm
        ShiftAssignment assignment = ShiftAssignment.builder()
                .shift(shift)
                .worker(worker)
                .inviteId(invite.getInviteId())
                .source(isGroupInvite ? AssignmentSource.GROUP : AssignmentSource.DIRECT)
                .status(AssignmentStatus.CONFIRMED)
                .inviteOverrideReason(cleanOverrideReason)
                .build();
        if (isGroupInvite) {
            attachGroupInfoForGroupInvite(assignment, worker, invite.getGroupId());
        }

        ShiftAssignment savedAssignment = shiftAssignmentRepository.save(assignment);

        if (cleanOverrideReason != null && auditLogService != null) {
            try {
                auditLogService.logAction(AuditLog.builder()
                        .userId(workerUserId)
                        .action("INVITE_ELIGIBILITY_OVERRIDE")
                        .entityType("SHIFT_ASSIGNMENT")
                        .entityId(savedAssignment.getAssignmentId())
                        .newValues("{\"shiftId\":\"" + shift.getShiftId() + "\",\"inviteId\":\"" + invite.getInviteId()
                                + "\",\"overrideReason\":\"" + cleanOverrideReason.replace("\"", "'") + "\"}")
                        .build());
            } catch (Exception ex) {
                log.warn("Không thể ghi AuditLog ngoại lệ Invite: {}", ex.getMessage());
            }
        }

        // Cập nhật lượt sử dụng mã mời
        invite.setUsedCount(invite.getUsedCount() + 1);
        if (invite.getUsedCount() >= invite.getMaxUses()) {
            invite.setIsActive(false);
        }
        inviteRepository.save(invite);

        // Cập nhật số lượng nhân sự đã xác nhận trong ca
        int currentConfirmed = shift.getConfirmedWorkers() != null ? shift.getConfirmedWorkers() : 0;
        int nextConfirmed = currentConfirmed + 1;
        int required = shift.getRequiredWorkers() != null ? shift.getRequiredWorkers() : 1;
        shift.setConfirmedWorkers(nextConfirmed);
        shift.setRemainingWorkers(Math.max(0, required - nextConfirmed));
        if (nextConfirmed >= required) {
            if (shift.getStatus() == ShiftStatus.ACTIVE) {
                shift.setStatus(ShiftStatus.FULLY_STAFFED);
            }
            shift.setEmergency(false);
            shift.setUnderstaffedAlertSent(false);
        }
        shiftRepository.save(shift);

        if (matchingDispatchService != null) {
            try {
                matchingDispatchService.expireUnsatisfiableGroupProposals(
                        shift.getShiftId(),
                        shift.getRemainingWorkers() != null ? shift.getRemainingWorkers() : 0);
            } catch (Exception ex) {
                log.warn("Không thể kiểm tra slot decay sau joinViaInviteCode: {}", ex.getMessage());
            }
        }

        if (notificationService != null && shift.getEvent() != null
                && shift.getEvent().getEventOrganizer() != null
                && shift.getEvent().getEventOrganizer().getUser() != null
                && shift.getEvent().getEventOrganizer().getUser().getUserId() != null) {
            try {
                UUID eoUserId = shift.getEvent().getEventOrganizer().getUser().getUserId();
                notificationService.createAndSend(
                        eoUserId,
                        "Nhân sự nhận ca qua mã mời",
                        worker.getFullName() + " đã tham gia ca \"" + shift.getJobType()
                                + "\" trong sự kiện \"" + shift.getEvent().getName() + "\" (qua mã mời).",
                        com.cani.entity.enums.NotificationType.ASSIGNMENT,
                        "SHIFT",
                        shift.getShiftId(),
                        java.util.Map.of(
                                "eventId", shift.getEvent().getEventId().toString(),
                                "shiftId", shift.getShiftId().toString(),
                                "assignmentId", savedAssignment.getAssignmentId().toString()
                        )
                );
            } catch (Exception ex) {
                log.warn("Không thể gửi thông báo cho EO khi Worker join qua mã mời: {}", ex.getMessage());
            }
        }

        log.info(
                "Worker {} đã tham gia thành công ca {} qua mã mời {}",
                worker.getWorkerId(),
                shift.getShiftId(),
                cleanCode
        );

        return JoinInviteResponseDto.builder()
                .assignmentId(savedAssignment.getAssignmentId())
                .shiftId(shift.getShiftId())
                .jobType(shift.getJobType())
                .eventName(shift.getEvent().getName())
                .venueAddress(shift.getEvent().getVenueAddress())
                .startTime(shift.getStartTime())
                .endTime(shift.getEndTime())
                .agreedAmount(agreedAmount)
                .status(AssignmentStatus.CONFIRMED.name())
                .message("Đăng ký nhận ca thành công qua mã mời! Vui lòng có mặt đúng giờ.")
                .build();
    }

    private String generateUniqueCode() {
        String code;
        int attempts = 0;
        do {
            StringBuilder sb = new StringBuilder("CANI-");
            for (int i = 0; i < 6; i++) {
                sb.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length())));
            }
            code = sb.toString();
            attempts++;
            if (attempts > 20) {
                code = "CANI-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
                break;
            }
        } while (inviteRepository.findByCode(code).isPresent());
        return code;
    }

    private InviteResponseDto mapToDto(Invite inv) {
        Shift shift = inv.getShift();
        Event event = inv.getEvent();

        String shareLink = resolveFrontendBaseUrl() + "/join?code=" + inv.getCode();
        String qrContent = "CANI_INVITE:" + inv.getCode();

        int max = inv.getMaxUses() != null ? inv.getMaxUses() : 1;
        int used = inv.getUsedCount() != null ? inv.getUsedCount() : 0;
        int remaining = Math.max(0, max - used);

        return InviteResponseDto.builder()
                .inviteId(inv.getInviteId())
                .code(inv.getCode())
                .shareLink(shareLink)
                .qrContent(qrContent)
                .eventId(event != null ? event.getEventId() : null)
                .eventName(event != null ? event.getName() : null)
                .eventDescription(event != null ? event.getDescription() : null)
                .eventImageUrl(event != null ? event.getImageUrl() : null)
                .shiftId(shift != null ? shift.getShiftId() : null)
                .jobType(shift != null ? shift.getJobType() : null)
                .shiftDescription(shift != null ? shift.getDescription() : null)
                .shiftImageUrl(shift != null ? shift.getImageUrl() : null)
                .venueAddress(event != null ? event.getVenueAddress() : null)
                .targetType(inv.getTargetType())
                .groupId(inv.getGroupId())
                .hourlyWage(shift != null ? shift.getHourlyWage() : null)
                .allowance(shift != null ? shift.getAllowance() : null)
                .arrivalTime(shift != null ? shift.getArrivalTime() : null)
                .startTime(shift != null ? shift.getStartTime() : null)
                .endTime(shift != null ? shift.getEndTime() : null)
                .dressCode(shift != null ? shift.getDressCode() : null)
                .checklist(shift != null ? shift.getChecklist() : null)
                .customSkillNotes(shift != null ? shift.getCustomSkillNotes() : null)
                .maxUses(max)
                .usedCount(used)
                .remainingSlots(remaining)
                .expiresAt(inv.getExpiresAt())
                .isActive(inv.getIsActive())
                .createdAt(inv.getCreatedAt())
                .build();
    }

    private void attachGroupInfoForGroupInvite(ShiftAssignment assignment, Worker worker, UUID groupId) {
        if (groupId == null || workerGroupMembershipRepository == null || worker == null || assignment == null) {
            return;
        }
        try {
            Optional<WorkerGroupMembership> membershipOpt = workerGroupMembershipRepository
                    .findByWorkerGroup_GroupIdAndWorker_WorkerId(groupId, worker.getWorkerId());
            assignment.setGroupId(groupId);
            if (membershipOpt.isPresent() && membershipOpt.get().getWorkerGroup() != null) {
                assignment.setIsGroupLeader(
                        worker.getWorkerId().equals(membershipOpt.get().getWorkerGroup().getLeaderWorkerId()));
            }
        } catch (Exception ex) {
            log.warn("Không thể gán group info cho assignment từ group invite: {}", ex.getMessage());
        }
    }
}

