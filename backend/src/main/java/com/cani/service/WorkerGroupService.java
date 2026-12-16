package com.cani.service;

import com.cani.dto.group.*;
import com.cani.dto.response.PageResponse;
import com.cani.entity.DispatchProposal;
import com.cani.entity.Event;
import com.cani.entity.EventOrganizer;
import com.cani.entity.Shift;
import com.cani.entity.ShiftAssignment;
import com.cani.entity.User;
import com.cani.entity.Worker;
import com.cani.entity.WorkerGroup;
import com.cani.entity.WorkerGroupMembership;
import com.cani.entity.enums.AssignmentSource;
import com.cani.entity.enums.AssignmentStatus;
import com.cani.entity.enums.GroupRole;
import com.cani.entity.enums.MembershipStatus;
import com.cani.entity.enums.NotificationType;
import com.cani.entity.enums.ProposalStatus;
import com.cani.entity.enums.ShiftStatus;
import com.cani.entity.enums.UserRole;
import com.cani.exception.AppException;
import com.cani.exception.BadRequestException;
import com.cani.exception.ResourceNotFoundException;
import com.cani.repository.DispatchProposalRepository;
import com.cani.repository.EventRepository;
import com.cani.repository.ShiftRepository;
import com.cani.repository.UserRepository;
import com.cani.repository.WorkerGroupMembershipRepository;
import com.cani.repository.WorkerGroupRepository;
import com.cani.repository.WorkerRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class WorkerGroupService {

    private final WorkerGroupRepository workerGroupRepository;
    private final WorkerGroupMembershipRepository membershipRepository;
    private final WorkerRepository workerRepository;
    private final com.cani.repository.ShiftAssignmentRepository shiftAssignmentRepository;
    private final DispatchProposalRepository dispatchProposalRepository;
    private final ShiftRepository shiftRepository;
    private final EventRepository eventRepository;
    private final UserRepository userRepository;
    private final DirectPaymentService directPaymentService;
    private final MatchingDispatchService matchingDispatchService;
    private final NotificationService notificationService;
    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private BlockListService blockListService;

    /**
     * UC-70: Worker (Group Leader) tạo nhóm thợ sự kiện mới
     */
    @Transactional
    public WorkerGroupResponseDto createGroup(UUID userId, CreateWorkerGroupRequestDto request) {
        Worker leader = getWorkerByUserId(userId);

        if (workerGroupRepository.existsByNameIgnoreCaseAndIsActiveTrue(request.getName().trim())) {
            throw new BadRequestException("Tên nhóm nhân sự này đã tồn tại, vui lòng chọn tên khác");
        }

        int resolvedMinSize = request.getMinSize() != null ? request.getMinSize() : 2;
        int resolvedMaxSize = request.getMaxSize() != null ? request.getMaxSize() : 20;
        if (resolvedMinSize < 2) {
            throw new BadRequestException("Quy mô tối thiểu của đội phải từ 2 thành viên trở lên");
        }
        if (resolvedMinSize > resolvedMaxSize) {
            throw new BadRequestException("Quy mô tối thiểu không được lớn hơn quy mô tối đa");
        }

        boolean hasLeaderCoords = MatchingDispatchService.isValidCoordinate(
                leader.getBaseLat(), leader.getBaseLng());
        WorkerGroup group = WorkerGroup.builder()
                .name(request.getName().trim())
                .description(request.getDescription())
                .skillFocus(request.getSkillFocus())
                .leaderWorkerId(leader.getWorkerId())
                .minSize(resolvedMinSize)
                .maxSize(resolvedMaxSize)
                .memberCount(1)
                .avgRating(leader.getRatingAvg() != null ? leader.getRatingAvg() : BigDecimal.ZERO)
                .reliabilityScore(leader.getReliabilityScore() != null ? leader.getReliabilityScore() : 100)
                .centroidLat(hasLeaderCoords ? leader.getBaseLat() : null)
                .centroidLng(hasLeaderCoords ? leader.getBaseLng() : null)
                .isActive(true)
                .inviteCode(generateUniqueInviteCode())
                .build();

        WorkerGroup savedGroup = workerGroupRepository.save(group);

        WorkerGroupMembership leaderMembership = WorkerGroupMembership.builder()
                .workerGroup(savedGroup)
                .worker(leader)
                .roleInGroup(GroupRole.LEADER)
                .roleTitle("Trưởng nhóm")
                .status(MembershipStatus.ACTIVE)
                .joinedAt(Instant.now())
                .build();

        membershipRepository.save(leaderMembership);
        log.info("Đã tạo nhóm thợ thành công: groupId={}, leaderWorkerId={}", savedGroup.getGroupId(),
                leader.getWorkerId());

        return mapToGroupDto(savedGroup, leader.getFullName());
    }

    /**
     * Xem chi tiết thông tin một nhóm thợ
     */
    @Transactional(readOnly = true)
    public WorkerGroupResponseDto getGroupDetail(UUID groupId) {
        WorkerGroup group = workerGroupRepository.findById(groupId)
                .orElseThrow(() -> new ResourceNotFoundException("WorkerGroup", "id", groupId));

        String leaderName = "N/A";
        if (group.getLeaderWorkerId() != null) {
            leaderName = workerRepository.findById(group.getLeaderWorkerId())
                    .map(w -> w.getUser() != null ? w.getUser().getFullName() : w.getFullName())
                    .orElse("N/A");
        }

        return mapToGroupDto(group, leaderName);
    }

    /**
     * Xem danh sách nhóm thợ mà Worker hiện tại đang tham gia
     */
    @Transactional(readOnly = true)
    public List<WorkerGroupResponseDto> getMyGroups(UUID userId) {
        Worker worker = getWorkerByUserId(userId);
        List<WorkerGroupMembership> memberships = membershipRepository.findByWorker_WorkerIdAndStatus(
                worker.getWorkerId(), MembershipStatus.ACTIVE);

        return memberships.stream()
                .filter(m -> m.getWorkerGroup() != null && Boolean.TRUE.equals(m.getWorkerGroup().getIsActive()))
                .map(m -> {
                    WorkerGroup g = m.getWorkerGroup();
                    String leaderName = worker.getFullName();
                    if (!worker.getWorkerId().equals(g.getLeaderWorkerId()) && g.getLeaderWorkerId() != null) {
                        leaderName = workerRepository.findById(g.getLeaderWorkerId())
                                .map(w -> w.getUser() != null ? w.getUser().getFullName() : w.getFullName())
                                .orElse("N/A");
                    }
                    return mapToGroupDto(g, leaderName);
                })
                .toList();
    }

    /**
     * Xem danh sách các lời mời gia nhập nhóm đang chờ xác nhận (Pending Invites)
     */
    @Transactional(readOnly = true)
    public List<WorkerGroupResponseDto> getMyPendingInvites(UUID userId) {
        Worker worker = getWorkerByUserId(userId);
        List<WorkerGroupMembership> memberships = membershipRepository.findByWorker_WorkerIdAndStatus(
                        worker.getWorkerId(), MembershipStatus.PENDING)
                .stream()
                .filter(m -> m.getWorkerGroup() != null && Boolean.TRUE.equals(m.getWorkerGroup().getIsActive()))
                .toList();

        if (memberships.isEmpty()) {
            return List.of();
        }

        // Batch fetch leaders to avoid N+1 queries
        Set<UUID> leaderIds = memberships.stream()
                .map(m -> m.getWorkerGroup().getLeaderWorkerId())
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Map<UUID, String> leaderNameMap = workerRepository.findAllById(leaderIds).stream()
                .collect(Collectors.toMap(
                        Worker::getWorkerId,
                        w -> w.getUser() != null ? w.getUser().getFullName() : w.getFullName(),
                        (existing, replacement) -> existing));

        return memberships.stream()
                .map(m -> {
                    WorkerGroup g = m.getWorkerGroup();
                    String leaderName = g.getLeaderWorkerId() != null
                            ? leaderNameMap.getOrDefault(g.getLeaderWorkerId(), "N/A")
                            : "N/A";
                    return mapToGroupDto(g, leaderName);
                })
                .toList();
    }

    /**
     * Tìm kiếm và duyệt danh sách các nhóm thợ trên nền tảng
     */
    @Transactional(readOnly = true)
    public PageResponse<WorkerGroupResponseDto> searchGroups(String search, Boolean isActive, Pageable pageable) {
        Page<WorkerGroup> page = workerGroupRepository.searchWorkerGroups(search, isActive, pageable);
        return PageResponse.from(page.map(g -> {
            String leaderName = "N/A";
            if (g.getLeaderWorkerId() != null) {
                leaderName = workerRepository.findById(g.getLeaderWorkerId())
                        .map(w -> w.getUser() != null ? w.getUser().getFullName() : w.getFullName())
                        .orElse("N/A");
            }
            return mapToGroupDto(g, leaderName);
        }));
    }

    /**
     * UC-71: Cập nhật thông tin nhóm thợ (Chỉ Leader)
     */
    @Transactional
    public WorkerGroupResponseDto updateGroup(UUID userId, UUID groupId, UpdateWorkerGroupRequestDto request) {
        Worker caller = getWorkerByUserId(userId);
        WorkerGroup group = workerGroupRepository.findById(groupId)
                .orElseThrow(() -> new ResourceNotFoundException("WorkerGroup", "id", groupId));

        if (!caller.getWorkerId().equals(group.getLeaderWorkerId())) {
            throw new BadRequestException("Chỉ Trưởng nhóm (Leader) mới có quyền chỉnh sửa thông tin nhóm");
        }

        if (request.getName() != null && !request.getName().isBlank()) {
            group.setName(request.getName().trim());
        }
        if (request.getDescription() != null) {
            group.setDescription(request.getDescription());
        }
        if (request.getSkillFocus() != null) {
            group.setSkillFocus(request.getSkillFocus());
        }
        int nextMinSize = request.getMinSize() != null ? request.getMinSize()
                : (group.getMinSize() != null ? group.getMinSize() : 2);
        int nextMaxSize = request.getMaxSize() != null ? request.getMaxSize()
                : (group.getMaxSize() != null ? group.getMaxSize() : 20);
        if (nextMinSize < 2) {
            throw new BadRequestException("Quy mô tối thiểu của đội phải từ 2 thành viên trở lên");
        }
        if (nextMinSize > nextMaxSize) {
            throw new BadRequestException("Quy mô tối thiểu không được lớn hơn quy mô tối đa");
        }
        if (request.getMinSize() != null) {
            group.setMinSize(nextMinSize);
        }
        if (request.getMaxSize() != null) {
            group.setMaxSize(nextMaxSize);
        }
        if (request.getIsActive() != null) {
            group.setIsActive(request.getIsActive());
        }

        WorkerGroup saved = workerGroupRepository.save(group);
        log.info("Cập nhật thông tin nhóm thợ thành công: groupId={}", saved.getGroupId());
        return mapToGroupDto(saved, caller.getFullName());
    }

    /**
     * Xem danh sách thành viên trong nhóm thợ (Mask PII nếu không phải thành viên
     * nhóm)
     */
    @Transactional(readOnly = true)
    public List<WorkerGroupMemberResponseDto> getGroupMembers(UUID currentUserId, UUID groupId) {
        WorkerGroup group = workerGroupRepository.findById(groupId)
                .orElseThrow(() -> new ResourceNotFoundException("WorkerGroup", "id", groupId));

        boolean canViewFullPii = false;
        if (currentUserId != null) {
            Optional<Worker> callerOpt = workerRepository.findByUser_UserId(currentUserId);
            if (callerOpt.isPresent()) {
                UUID callerWorkerId = callerOpt.get().getWorkerId();
                if (callerWorkerId.equals(group.getLeaderWorkerId())) {
                    canViewFullPii = true;
                } else {
                    canViewFullPii = membershipRepository
                            .findByWorkerGroup_GroupIdAndWorker_WorkerId(groupId, callerWorkerId)
                            .filter(m -> m.getStatus() == MembershipStatus.ACTIVE)
                            .isPresent();
                }
            }
        }

        final boolean hasFullAccess = canViewFullPii;
        List<WorkerGroupMembership> list = membershipRepository.findByGroupIdWithWorkerDetails(groupId);
        return list.stream()
                .filter(m -> m.getStatus() != MembershipStatus.REMOVED)
                .map(m -> mapToMemberDto(m, hasFullAccess))
                .toList();
    }

    /**
     * UC-75 (WBS 223.0): Xem danh sách các ca làm việc của Nhóm thợ (View Group
     * Shifts)
     */
    @Transactional(readOnly = true)
    public List<GroupShiftResponseDto> getGroupShifts(UUID userId, UUID groupId) {
        Worker caller = getWorkerByUserId(userId);
        if (!workerGroupRepository.existsById(groupId)) {
            throw new ResourceNotFoundException("WorkerGroup", "id", groupId);
        }

        // Kiểm tra quyền: phải là thành viên active hoặc trưởng nhóm
        boolean isMember = membershipRepository
                .findByWorkerGroup_GroupIdAndWorker_WorkerId(groupId, caller.getWorkerId())
                .filter(m -> m.getStatus() == MembershipStatus.ACTIVE)
                .isPresent();
        if (!isMember) {
            throw new BadRequestException("Bạn không phải thành viên chính thức của nhóm này");
        }

        List<com.cani.entity.ShiftAssignment> assignments = shiftAssignmentRepository.findByGroupId(groupId);

        // Nhóm theo Shift
        java.util.Map<com.cani.entity.Shift, List<com.cani.entity.ShiftAssignment>> groupedByShift = assignments
                .stream()
                .filter(sa -> sa.getShift() != null)
                .collect(Collectors.groupingBy(com.cani.entity.ShiftAssignment::getShift));

        List<GroupShiftResponseDto> results = new ArrayList<>();
        for (java.util.Map.Entry<com.cani.entity.Shift, List<com.cani.entity.ShiftAssignment>> entry : groupedByShift
                .entrySet()) {
            com.cani.entity.Shift shift = entry.getKey();
            List<com.cani.entity.ShiftAssignment> shiftAssignments = entry.getValue();

            int confirmed = 0;
            int checkedIn = 0;
            int completed = 0;
            int cancelled = 0;

            List<GroupShiftResponseDto.MemberAssignmentDto> memberDtos = new ArrayList<>();
            for (com.cani.entity.ShiftAssignment sa : shiftAssignments) {
                Worker w = sa.getWorker();
                if (sa.getStatus() == com.cani.entity.enums.AssignmentStatus.CONFIRMED)
                    confirmed++;
                else if (sa.getStatus() == com.cani.entity.enums.AssignmentStatus.CHECKED_IN)
                    checkedIn++;
                else if (sa.getStatus() == com.cani.entity.enums.AssignmentStatus.COMPLETED)
                    completed++;
                else if (sa.getStatus() == com.cani.entity.enums.AssignmentStatus.CANCELLED)
                    cancelled++;

                memberDtos.add(GroupShiftResponseDto.MemberAssignmentDto.builder()
                        .workerId(w != null ? w.getWorkerId() : null)
                        .fullName(w != null && w.getUser() != null ? w.getUser().getFullName()
                                : (w != null ? w.getFullName() : "N/A"))
                        .phone(w != null && w.getUser() != null ? w.getUser().getPhone() : null)
                        .isGroupLeader(Boolean.TRUE.equals(sa.getIsGroupLeader()))
                        .assignmentStatus(sa.getStatus())
                        .build());
            }

            String eventName = shift.getEvent() != null ? shift.getEvent().getName() : "Sự kiện";
            results.add(GroupShiftResponseDto.builder()
                    .shiftId(shift.getShiftId())
                    .jobType(shift.getJobType())
                    .eventName(eventName)
                    .venueAddress(shift.getLocationAddress())
                    .startTime(shift.getStartTime())
                    .endTime(shift.getEndTime())
                    .hourlyWage(shift.getHourlyWage())
                    .totalGroupMembers(shiftAssignments.size())
                    .confirmedCount(confirmed)
                    .checkedInCount(checkedIn)
                    .completedCount(completed)
                    .cancelledCount(cancelled)
                    .members(memberDtos)
                    .build());
        }

        return results;
    }

    /**
     * Mời một Worker gia nhập nhóm thợ
     */
    @Transactional
    public WorkerGroupMemberResponseDto inviteMember(UUID userId, UUID groupId, InviteGroupMemberRequestDto request) {
        Worker leader = getWorkerByUserId(userId);
        WorkerGroup group = workerGroupRepository.findById(groupId)
                .orElseThrow(() -> new ResourceNotFoundException("WorkerGroup", "id", groupId));

        if (!leader.getWorkerId().equals(group.getLeaderWorkerId())) {
            throw new BadRequestException("Chỉ Trưởng nhóm mới có quyền mời thành viên mới");
        }

        Worker candidate = workerRepository.findById(request.getWorkerId())
                .orElseThrow(() -> new ResourceNotFoundException("Worker", "id", request.getWorkerId()));

        Optional<WorkerGroupMembership> existing = membershipRepository.findByWorkerGroup_GroupIdAndWorker_WorkerId(
                groupId, candidate.getWorkerId());
        if (existing.isPresent()) {
            if (existing.get().getStatus() == MembershipStatus.ACTIVE) {
                throw new BadRequestException("Nhân sự này đã là thành viên chính thức của nhóm");
            }
            if (existing.get().getStatus() == MembershipStatus.PENDING) {
                throw new BadRequestException("Lời mời gia nhập nhóm đã được gửi trước đó và đang chờ phản hồi");
            }
        }

        int activeCount = membershipRepository.countByWorkerGroup_GroupIdAndStatus(groupId, MembershipStatus.ACTIVE);
        if (group.getMaxSize() != null && activeCount >= group.getMaxSize()) {
            throw new BadRequestException("Nhóm đã đạt số lượng thành viên tối đa (" + group.getMaxSize() + " người)");
        }

        WorkerGroupMembership membership = existing.orElse(WorkerGroupMembership.builder()
                .workerGroup(group)
                .worker(candidate)
                .build());

        membership.setRoleInGroup(GroupRole.MEMBER);
        membership.setRoleTitle(request.getRoleTitle() != null ? request.getRoleTitle() : "Thành viên");
        membership.setStatus(MembershipStatus.PENDING);
        membership.setInvitedBy(leader.getWorkerId());

        WorkerGroupMembership saved = membershipRepository.save(membership);
        log.info("Đã gửi lời mời vào nhóm: groupId={}, targetWorkerId={}", groupId, candidate.getWorkerId());
        return mapToMemberDto(saved);
    }

    /**
     * Chấp nhận lời mời gia nhập nhóm thợ
     */
    @Transactional
    public WorkerGroupMemberResponseDto acceptGroupInvite(UUID userId, UUID groupId) {
        Worker worker = getWorkerByUserId(userId);
        WorkerGroup group = workerGroupRepository.findById(groupId)
                .orElseThrow(() -> new ResourceNotFoundException("WorkerGroup", "id", groupId));

        WorkerGroupMembership membership = membershipRepository.findByWorkerGroup_GroupIdAndWorker_WorkerId(
                groupId, worker.getWorkerId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy lời mời gia nhập nhóm này"));

        if (membership.getStatus() == MembershipStatus.ACTIVE) {
            throw new BadRequestException("Bạn đã là thành viên chính thức của nhóm");
        }

        if (membership.getStatus() != MembershipStatus.PENDING) {
            throw new BadRequestException("Bạn không có lời mời hợp lệ để gia nhập nhóm này.");
        }

        int activeCount = membershipRepository.countByWorkerGroup_GroupIdAndStatus(groupId, MembershipStatus.ACTIVE);
        if (group.getMaxSize() != null && activeCount >= group.getMaxSize()) {
            throw new BadRequestException("Nhóm đã đạt số lượng thành viên tối đa (" + group.getMaxSize() + " người)");
        }

        membership.setStatus(MembershipStatus.ACTIVE);
        membership.setJoinedAt(Instant.now());
        WorkerGroupMembership saved = membershipRepository.save(membership);

        recalculateGroupMetrics(groupId);
        log.info("Worker {} đã gia nhập nhóm {}", worker.getWorkerId(), groupId);
        return mapToMemberDto(saved, true);
    }

    /**
     * Xóa thành viên hoặc rời khỏi nhóm thợ
     */
    @Transactional
    public void removeMember(UUID userId, UUID groupId, UUID targetWorkerId) {
        Worker caller = getWorkerByUserId(userId);
        WorkerGroup group = workerGroupRepository.findById(groupId)
                .orElseThrow(() -> new ResourceNotFoundException("WorkerGroup", "id", groupId));

        boolean isLeader = caller.getWorkerId().equals(group.getLeaderWorkerId());
        boolean isSelf = caller.getWorkerId().equals(targetWorkerId);

        if (!isLeader && !isSelf) {
            throw new BadRequestException("Bạn không có quyền thực hiện thao tác này");
        }

        if (isLeader && isSelf) {
            int activeCount = membershipRepository.countByWorkerGroup_GroupIdAndStatus(groupId,
                    MembershipStatus.ACTIVE);
            if (activeCount > 1) {
                throw new BadRequestException(
                        "Trưởng nhóm không thể tự rời nhóm khi nhóm vẫn còn thành viên. Vui lòng chuyển giao quyền Trưởng nhóm trước.");
            }
        }

        WorkerGroupMembership membership = membershipRepository.findByWorkerGroup_GroupIdAndWorker_WorkerId(
                groupId, targetWorkerId)
                .orElseThrow(() -> new ResourceNotFoundException("Thành viên không tồn tại trong nhóm này"));

        membership.setStatus(MembershipStatus.REMOVED);
        membershipRepository.save(membership);

        recalculateGroupMetrics(groupId);

        // F4: Auto-dissolve khi ACTIVE về 0, hoặc expire proposal PENDING nếu số người còn lại < minSize
        int remainingActive = membershipRepository.countByWorkerGroup_GroupIdAndStatus(groupId,
                MembershipStatus.ACTIVE);
        int minPackSize = MatchingDispatchService.resolveMinPackSize(group);
        if (remainingActive < minPackSize) {
            List<DispatchProposal> pendingProposals = dispatchProposalRepository.findByGroupIdAndStatus(
                    groupId, ProposalStatus.PENDING);
            if (pendingProposals != null && !pendingProposals.isEmpty()) {
                Instant now = Instant.now();
                pendingProposals.forEach(p -> {
                    p.setStatus(ProposalStatus.EXPIRED);
                    p.setRespondedAt(now);
                });
                dispatchProposalRepository.saveAll(pendingProposals);
            }
        }
        if (remainingActive == 0 && Boolean.TRUE.equals(group.getIsActive())) {
            List<WorkerGroupMembership> pendingInvites = membershipRepository
                    .findByWorkerGroup_GroupIdAndStatus(groupId, MembershipStatus.PENDING);
            if (pendingInvites != null && !pendingInvites.isEmpty()) {
                pendingInvites.forEach(pm -> pm.setStatus(MembershipStatus.REMOVED));
                membershipRepository.saveAll(pendingInvites);
            }
            group.setIsActive(false);
            group.setInviteCode(null);
            group.setMemberCount(0);
            workerGroupRepository.save(group);
            log.info("Đội {} đã tự động tan rã vì không còn thành viên ACTIVE", groupId);

            if (group.getLeaderWorkerId() != null) {
                membershipRepository.findByWorkerGroup_GroupIdAndWorker_WorkerId(groupId, group.getLeaderWorkerId())
                        .filter(m -> m.getStatus() == MembershipStatus.ACTIVE)
                        .ifPresent(m -> {
                            Worker leader = workerRepository.findById(group.getLeaderWorkerId()).orElse(null);
                            if (leader != null && leader.getUser() != null) {
                                try {
                                    notificationService.sendNotification(
                                            leader.getUser(),
                                            "Đội đã giải tán",
                                            "Đội " + group.getName()
                                                    + " đã tan rã vì không còn thành viên. Tạo đội mới khi cần.",
                                            NotificationType.SYSTEM,
                                            "GROUP_DISSOLVED",
                                            groupId);
                                } catch (Exception ex) {
                                    log.warn("Không thể gửi thông báo FCM giải tán cho leader đội {}: {}", groupId,
                                            ex.getMessage());
                                }
                            }
                        });
            }
        }

        log.info("Đã xóa/rời thành viên {} khỏi nhóm {}", targetWorkerId, groupId);
    }

    /**
     * F4: Nút ý chí giải tán đội (Leader hoặc ADMIN)
     */
    @Transactional
    public void dissolveGroup(UUID callerUserId, UUID groupId) {
        checkGroupLeaderPermission(callerUserId, groupId);
        WorkerGroup group = getGroupOrThrow(groupId);

        if (!Boolean.TRUE.equals(group.getIsActive())) {
            throw new BadRequestException("Nhóm đã ngừng hoạt động");
        }

        // 1. Mọi DispatchProposal PENDING của group -> EXPIRED + saveAll + gom shiftId để re-dispatch
        List<DispatchProposal> pending = dispatchProposalRepository.findByGroupIdAndStatus(groupId,
                ProposalStatus.PENDING);
        Set<UUID> affectedShiftIds = new LinkedHashSet<>();
        if (pending != null && !pending.isEmpty()) {
            Instant now = Instant.now();
            for (DispatchProposal p : pending) {
                p.setStatus(ProposalStatus.EXPIRED);
                p.setRespondedAt(now);
                if (p.getShift() != null && p.getShift().getShiftId() != null) {
                    affectedShiftIds.add(p.getShift().getShiftId());
                }
            }
            dispatchProposalRepository.saveAll(pending);
        }

        // 2. Lấy danh sách toàn bộ thành viên ACTIVE để thông báo và chuyển toàn bộ ACTIVE + PENDING sang REMOVED
        // (lưu ý: các ShiftAssignment đã CONFIRMED vẫn giữ nguyên hiệu lực cá nhân)
        List<WorkerGroupMembership> activeMembers = membershipRepository
                .findByWorkerGroup_GroupIdAndStatus(groupId, MembershipStatus.ACTIVE);
        List<WorkerGroupMembership> pendingMembers = membershipRepository
                .findByWorkerGroup_GroupIdAndStatus(groupId, MembershipStatus.PENDING);
        List<UUID> memberUserIds = activeMembers == null ? List.of() : activeMembers.stream()
                .map(WorkerGroupMembership::getWorker)
                .filter(Objects::nonNull)
                .map(Worker::getUser)
                .filter(Objects::nonNull)
                .map(User::getUserId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        List<WorkerGroupMembership> membershipsToClose = new ArrayList<>();
        if (activeMembers != null) {
            membershipsToClose.addAll(activeMembers);
        }
        if (pendingMembers != null) {
            membershipsToClose.addAll(pendingMembers);
        }
        if (!membershipsToClose.isEmpty()) {
            membershipsToClose.forEach(m -> m.setStatus(MembershipStatus.REMOVED));
            membershipRepository.saveAll(membershipsToClose);
        }

        // 3. group.setIsActive(false), vô hiệu hóa inviteCode và đặt lại sĩ số về 0
        group.setIsActive(false);
        group.setInviteCode(null);
        group.setMemberCount(0);
        workerGroupRepository.save(group);

        // 4. Re-dispatch các ca từng gửi đề xuất cho nhóm
        for (UUID affectedShiftId : affectedShiftIds) {
            try {
                matchingDispatchService.dispatchForShift(affectedShiftId);
            } catch (Exception ex) {
                log.warn("Không thể re-dispatch ca {} sau khi giải tán nhóm {}: {}", affectedShiftId, groupId, ex.getMessage());
            }
        }

        // 5. FCM cho toàn bộ thành viên ACTIVE (bao gồm Leader) sau khi commit
        final String dissolvedGroupName = group.getName();
        final UUID leaderWorkerIdSnapshot = group.getLeaderWorkerId();
        Runnable notifyDissolve = () -> {
            for (UUID memberUid : memberUserIds) {
                sendSafe(memberUid,
                        "Đội đã giải tán",
                        "Đội " + dissolvedGroupName
                                + " đã được giải tán. Các ca làm việc đã xác nhận trước đó của bạn vẫn giữ nguyên hiệu lực.",
                        "WORKER_GROUP",
                        groupId);
            }
            if (memberUserIds.isEmpty() && leaderWorkerIdSnapshot != null) {
                Worker leader = workerRepository.findById(leaderWorkerIdSnapshot).orElse(null);
                if (leader != null && leader.getUser() != null) {
                    try {
                        notificationService.sendNotification(
                                leader.getUser(),
                                "Đội đã giải tán",
                                "Đội " + dissolvedGroupName + " đã được giải tán.",
                                NotificationType.SYSTEM,
                                "GROUP_DISSOLVED",
                                groupId);
                    } catch (Exception ex) {
                        log.warn("Không thể gửi thông báo FCM giải tán cho leader đội {}: {}", groupId, ex.getMessage());
                    }
                }
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    notifyDissolve.run();
                }
            });
        } else {
            notifyDissolve.run();
        }

        log.info("Nhóm {} đã được giải tán bởi user {}", groupId, callerUserId);
    }

    /**
     * Đồng bộ lại avgRating & reliabilityScore cho mọi nhóm ACTIVE mà Worker tham gia
     * (gọi sau Review, No-Show, Cancel Assignment).
     */
    @Transactional
    public void recalculateGroupMetricsForWorker(UUID workerId) {
        if (workerId == null || membershipRepository == null || workerGroupRepository == null) {
            return;
        }
        List<WorkerGroupMembership> memberships = membershipRepository.findByWorker_WorkerIdAndStatus(
                workerId, MembershipStatus.ACTIVE);
        if (memberships == null || memberships.isEmpty()) {
            return;
        }
        Set<UUID> groupIds = memberships.stream()
                .map(WorkerGroupMembership::getWorkerGroup)
                .filter(g -> g != null && Boolean.TRUE.equals(g.getIsActive()))
                .map(WorkerGroup::getGroupId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        for (UUID gid : groupIds) {
            recalculateGroupMetrics(gid);
        }
    }

    private void recalculateGroupMetrics(UUID groupId) {
        WorkerGroup group = workerGroupRepository.findById(groupId).orElse(null);
        if (group == null)
            return;

        List<WorkerGroupMembership> activeMembers = membershipRepository.findByWorkerGroup_GroupIdAndStatus(
                groupId, MembershipStatus.ACTIVE);

        int count = activeMembers.size();
        group.setMemberCount(count);

        if (count > 0) {
            List<WorkerGroupMembership> ratedMembers = activeMembers.stream()
                    .filter(m -> m.getWorker() != null && m.getWorker().getRatingAvg() != null
                            && m.getWorker().getRatingAvg().compareTo(BigDecimal.ZERO) > 0)
                    .toList();

            if (!ratedMembers.isEmpty()) {
                double avgRatingSum = ratedMembers.stream()
                        .mapToDouble(m -> m.getWorker().getRatingAvg().doubleValue())
                        .sum();
                group.setAvgRating(
                        BigDecimal.valueOf(avgRatingSum / ratedMembers.size()).setScale(2, RoundingMode.HALF_UP));
            } else {
                group.setAvgRating(BigDecimal.ZERO);
            }

            int rsSum = activeMembers.stream()
                    .map(m -> m.getWorker() != null && m.getWorker().getReliabilityScore() != null
                            ? m.getWorker().getReliabilityScore()
                            : 100)
                    .reduce(0, Integer::sum);

            group.setReliabilityScore(rsSum / count);

            // Cập nhật tọa độ trung tâm (centroid) từ các thành viên ACTIVE có GPS hợp lệ
            double latSum = 0.0;
            double lngSum = 0.0;
            int validCoordCount = 0;
            for (WorkerGroupMembership m : activeMembers) {
                Worker w = m.getWorker();
                if (w != null && MatchingDispatchService.isValidCoordinate(w.getBaseLat(), w.getBaseLng())) {
                    latSum += w.getBaseLat();
                    lngSum += w.getBaseLng();
                    validCoordCount++;
                }
            }
            if (validCoordCount > 0) {
                group.setCentroidLat(latSum / validCoordCount);
                group.setCentroidLng(lngSum / validCoordCount);
            } else {
                group.setCentroidLat(null);
                group.setCentroidLng(null);
            }
        } else {
            group.setAvgRating(BigDecimal.ZERO);
            group.setReliabilityScore(100);
            group.setCentroidLat(null);
            group.setCentroidLng(null);
        }

        workerGroupRepository.save(group);
    }

    // ============================= TASK 3: Group shift proposals (leader)
    // =============================

    /**
     * Xem danh sách đề xuất ca làm việc gửi cho nhóm (chỉ Leader hoặc ADMIN)
     * Kèm: PENDING + EXPIRED trong 24h qua
     */
    @Transactional(readOnly = true)
    public List<GroupProposalResponseDto> listGroupProposals(UUID callerUserId, UUID groupId) {
        checkGroupLeaderPermission(callerUserId, groupId);
        Set<UUID> blockedUserIds = resolveMutuallyBlockedUserIds(callerUserId);

        Instant cutoff = Instant.now().minus(Duration.ofHours(24));
        List<GroupProposalResponseDto> results = new ArrayList<>();
        results.addAll(dispatchProposalRepository.findByGroupIdAndStatus(groupId, ProposalStatus.PENDING).stream()
                .filter(p -> !isProposalFromBlockedOrganizer(p, blockedUserIds))
                .map(this::toGroupProposalDto).toList());
        dispatchProposalRepository.findByGroupIdAndStatus(groupId, ProposalStatus.EXPIRED).stream()
                .filter(p -> p.getCreatedAt() != null && !p.getCreatedAt().isBefore(cutoff))
                .filter(p -> !isProposalFromBlockedOrganizer(p, blockedUserIds))
                .map(this::toGroupProposalDto)
                .forEach(results::add);
        return results;
    }

    private Set<UUID> resolveMutuallyBlockedUserIds(UUID callerUserId) {
        if (blockListService == null || callerUserId == null) {
            return Collections.emptySet();
        }
        Set<UUID> ids = blockListService.getMutuallyBlockedUserIds(callerUserId);
        return ids != null ? ids : Collections.emptySet();
    }

    private boolean isProposalFromBlockedOrganizer(DispatchProposal proposal, Set<UUID> blockedUserIds) {
        if (blockedUserIds == null || blockedUserIds.isEmpty() || proposal == null) {
            return false;
        }
        Shift shift = proposal.getShift();
        if (shift == null || shift.getEvent() == null
                || shift.getEvent().getEventOrganizer() == null
                || shift.getEvent().getEventOrganizer().getUser() == null) {
            return false;
        }
        UUID eoUserId = shift.getEvent().getEventOrganizer().getUser().getUserId();
        return eoUserId != null && blockedUserIds.contains(eoUserId);
    }

    /**
     * Re-check (kết quả mới tính, không tạo data) trạng thái đủ điều kiện của từng
     * thành viên ACTIVE
     * để leader chọn member trước khi accept
     */
    @Transactional(readOnly = true)
    public GroupProposalResponseDto getEligibleMembers(UUID callerUserId, UUID groupId, UUID proposalId) {
        checkGroupLeaderPermission(callerUserId, groupId);
        return toGroupProposalDto(findGroupProposalOrThrow(groupId, proposalId));
    }

    /**
     * Leader chấp nhận đề xuất ca cho nhóm — Flexible Roster Squad (1 transaction):
     * Chọn k thành viên (minSize <= k <= min(eligibleCount, remaining)),
     * giữ slot atomic, gán đầu mối hiện trường nếu Leader không đi,
     * tự động expire proposal cá nhân trùng ca & kích hoạt Slot Decay.
     */
    @Transactional
    public AcceptGroupProposalResponseDto acceptGroupProposal(UUID callerUserId, UUID groupId,
            UUID proposalId, List<UUID> memberWorkerIds) {
        return acceptGroupProposal(callerUserId, groupId, proposalId, memberWorkerIds, null);
    }

    @Transactional
    public AcceptGroupProposalResponseDto acceptGroupProposal(UUID callerUserId, UUID groupId,
            UUID proposalId, List<UUID> memberWorkerIds, UUID fieldLeaderWorkerId) {
        checkGroupLeaderPermission(callerUserId, groupId);
        Worker leader = getWorkerByUserId(callerUserId);
        WorkerGroup group = getGroupOrThrow(groupId);
        if (!Boolean.TRUE.equals(group.getIsActive())) {
            throw new BadRequestException("Nhóm đã ngừng hoạt động, không thể nhận ca");
        }
        DispatchProposal proposal = findGroupProposalOrThrow(groupId, proposalId);

        if (proposal.getStatus() != ProposalStatus.PENDING) {
            throw new BadRequestException("Đề xuất ca này đã được xử lý (Trạng thái: " + proposal.getStatus() + ")");
        }
        if (proposal.getExpiresAt() != null && proposal.getExpiresAt().isBefore(Instant.now())) {
            proposal.setStatus(ProposalStatus.EXPIRED);
            dispatchProposalRepository.save(proposal);
            throw new BadRequestException("Đề xuất ca làm việc này đã hết hạn phản hồi");
        }
        Shift shift = proposal.getShift();
        if (shift == null) {
            throw new BadRequestException("Ca làm việc của đề xuất này không còn tồn tại");
        }
        Instant now = Instant.now();
        if (shift.getEndTime() != null && !now.isBefore(shift.getEndTime())) {
            throw new BadRequestException("Ca làm việc này đã kết thúc");
        }
        Event event = shift.getEvent();
        if (event != null && (event.getStatus() == com.cani.entity.enums.EventStatus.CANCELLED
                || event.getStatus() == com.cani.entity.enums.EventStatus.COMPLETED
                || event.getStatus() == com.cani.entity.enums.EventStatus.SUSPENDED)) {
            throw new BadRequestException("Sự kiện của ca làm việc này không còn hoạt động");
        }
        boolean isEmergencyInProgress = shift.getStatus() == ShiftStatus.IN_PROGRESS
                && Boolean.TRUE.equals(shift.getEmergency())
                && (shift.getEndTime() == null || now.isBefore(shift.getEndTime()));
        if (shift.getStatus() != ShiftStatus.ACTIVE && !isEmergencyInProgress) {
            throw new BadRequestException("Ca làm việc này không còn ở trạng thái đang mở");
        }

        List<WorkerGroupMembership> activeMembers = membershipRepository
                .findByWorkerGroup_GroupIdAndStatus(groupId, MembershipStatus.ACTIVE);
        Map<UUID, WorkerGroupMembership> activeByWorker = activeMembers.stream()
                .filter(m -> m.getWorker() != null && m.getWorker().getWorkerId() != null)
                .collect(Collectors.toMap(m -> m.getWorker().getWorkerId(), Function.identity(), (a, b) -> a));

        if (activeByWorker.isEmpty()) {
            throw new BadRequestException("Nhóm không có thành viên nào đang hoạt động");
        }

        int minPackSize = MatchingDispatchService.resolveMinPackSize(group);
        int remaining = shift.getRemainingWorkers() != null ? shift.getRemainingWorkers() : 0;
        if (remaining < minPackSize) {
            throw new AppException("Ca không còn đủ chỗ tối thiểu cho đội (" + minPackSize + " người)",
                    HttpStatus.CONFLICT);
        }

        // Đánh giá live từng thành viên ACTIVE qua SSOT (Hard Filter + Soft Warning)
        Map<UUID, WorkerShiftEligibilityService.GroupMemberEvaluationResult> evalByWorker = new HashMap<>();
        List<UUID> eligibleWorkerIds = new ArrayList<>();
        for (Map.Entry<UUID, WorkerGroupMembership> entry : activeByWorker.entrySet()) {
            WorkerShiftEligibilityService.GroupMemberEvaluationResult eval =
                    matchingDispatchService.evaluateGroupMember(entry.getValue().getWorker(), shift);
            evalByWorker.put(entry.getKey(), eval);
            if (eval.eligible()) {
                eligibleWorkerIds.add(entry.getKey());
            }
        }

        if (eligibleWorkerIds.size() < minPackSize) {
            throw new BadRequestException("Đội hiện chỉ có " + eligibleWorkerIds.size()
                    + " thành viên đủ điều kiện (yêu cầu tối thiểu " + minPackSize + " người)");
        }

        // Sắp xếp mặc định: không warning trước -> Leader trước -> gần hơn trước
        UUID groupLeaderWorkerId = group.getLeaderWorkerId();
        eligibleWorkerIds.sort(Comparator
                .comparing((UUID wid) -> evalByWorker.get(wid).hasWarnings())
                .thenComparing(wid -> !Objects.equals(groupLeaderWorkerId, wid))
                .thenComparingDouble(wid -> {
                    double d = evalByWorker.get(wid).distanceKm();
                    return d >= 0 ? d : Double.MAX_VALUE;
                }));

        List<UUID> selectedIds;
        if (memberWorkerIds == null || memberWorkerIds.isEmpty()) {
            int autoCount = Math.min(eligibleWorkerIds.size(), remaining);
            selectedIds = new ArrayList<>(eligibleWorkerIds.subList(0, autoCount));
        } else {
            // Loại trùng lặp nhưng giữ thứ tự
            selectedIds = new ArrayList<>(new LinkedHashSet<>(memberWorkerIds));
            if (selectedIds.size() < minPackSize) {
                throw new BadRequestException("Cần chọn tối thiểu " + minPackSize + " thành viên để nhận ca theo đội");
            }
            if (selectedIds.size() > remaining) {
                throw new AppException("Số thành viên chọn (" + selectedIds.size()
                        + ") vượt quá số chỗ còn trống của ca (" + remaining + ")", HttpStatus.CONFLICT);
            }
            for (UUID workerId : selectedIds) {
                if (!activeByWorker.containsKey(workerId)) {
                    throw new BadRequestException("Thành viên " + workerId + " không thuộc danh sách ACTIVE của đội");
                }
                WorkerShiftEligibilityService.GroupMemberEvaluationResult eval = evalByWorker.get(workerId);
                if (eval == null || !eval.eligible()) {
                    String reason = eval != null && eval.hardFailCode() != null ? eval.hardFailCode() : "INELIGIBLE";
                    throw new BadRequestException("Thành viên " + workerId + " không đủ điều kiện cho ca này (" + reason + ")");
                }
            }
        }

        int packSize = selectedIds.size();

        // ATOMIC: giữ packSize slot cùng lúc — kiểm tra status ACTIVE/IN_PROGRESS & đủ chỗ
        int updatedRows = shiftRepository.incrementConfirmedWorkersAtomicBy(shift.getShiftId(), packSize);
        if (updatedRows == 0) {
            throw new AppException("Ca vừa đủ người hoặc không còn mở trước khi đội xác nhận", HttpStatus.CONFLICT);
        }
        int previousConfirmed = shift.getConfirmedWorkers() != null ? shift.getConfirmedWorkers() : 0;
        int required = shift.getRequiredWorkers() != null ? shift.getRequiredWorkers() : 1;
        boolean nowFull = (previousConfirmed + packSize) >= required;
        boolean wasEmergency = Boolean.TRUE.equals(shift.getEmergency());
        BigDecimal emergencyBonusSnapshot = (wasEmergency && shift.getEmergencyBonus() != null
                && shift.getEmergencyBonus().compareTo(BigDecimal.ZERO) > 0)
                        ? shift.getEmergencyBonus()
                        : BigDecimal.ZERO;

        // Guard chống trùng lặp assignment active trong cùng shift
        List<AssignmentStatus> activeStatuses = List.of(
                AssignmentStatus.PENDING,
                AssignmentStatus.CONFIRMED,
                AssignmentStatus.CHECKED_IN);
        for (UUID workerId : selectedIds) {
            if (shiftAssignmentRepository.existsByShift_ShiftIdAndWorker_WorkerIdAndStatusIn(shift.getShiftId(),
                    workerId, activeStatuses)) {
                throw new AppException("Thành viên " + workerId + " đã có ca làm việc đang hoạt động trong ca này",
                        HttpStatus.CONFLICT);
            }
        }

        // Xác định Đầu mối hiện trường (is_group_leader = true):
        // Ưu tiên Trưởng nhóm nếu có đi làm; nếu Leader bận, dùng fieldLeaderWorkerId (nếu hợp lệ) hoặc người có RS cao nhất
        UUID resolvedFieldLeaderId = resolveFieldLeaderWorkerId(
                selectedIds, groupLeaderWorkerId, fieldLeaderWorkerId, activeByWorker);

        String eventName = event != null ? event.getName() : "Sự kiện";
        List<UUID> assignmentIds = new ArrayList<>();

        try {
            // packSize × (ShiftAssignment CONFIRMED source=GROUP + payment ban đầu)
            for (UUID workerId : selectedIds) {
                WorkerGroupMembership m = activeByWorker.get(workerId);
                Worker member = m.getWorker();
                ShiftAssignment assignment = ShiftAssignment.builder()
                        .shift(shift)
                        .worker(member)
                        .proposalId(proposal.getProposalId())
                        .source(AssignmentSource.GROUP)
                        .status(AssignmentStatus.CONFIRMED)
                        .groupId(groupId)
                        .isGroupLeader(workerId.equals(resolvedFieldLeaderId))
                        .eoConfirmed(false)
                        .emergencyBonus(emergencyBonusSnapshot)
                        .build();
                assignment = shiftAssignmentRepository.save(assignment);
                assignmentIds.add(assignment.getAssignmentId());
            }

            // Counter event += packSize
            if (event != null) {
                event.setTotalConfirmedWorkers(
                        (event.getTotalConfirmedWorkers() != null ? event.getTotalConfirmedWorkers() : 0) + packSize);
                eventRepository.save(event);
            }

            // Sync bộ đếm trong memory (JPQL UPDATE đã persist vào DB)
            shift.setConfirmedWorkers(previousConfirmed + packSize);
            int newRemaining = Math.max(0, remaining - packSize);
            shift.setRemainingWorkers(newRemaining);
            if (nowFull || newRemaining == 0) {
                if (shift.getStatus() == ShiftStatus.ACTIVE) {
                    shift.setStatus(ShiftStatus.FULLY_STAFFED);
                }
                shift.setEmergency(false);
                shift.setUnderstaffedAlertSent(false);
            }

            // Accept proposal
            proposal.setStatus(ProposalStatus.ACCEPTED);
            proposal.setRespondedAt(now);
            dispatchProposalRepository.save(proposal);

            // Cross-Channel De-dup: tự động EXPIRED mọi proposal cá nhân PENDING trùng ca của k thành viên đã nhận
            expireDuplicateIndividualProposals(shift.getShiftId(), selectedIds, proposal.getProposalId(), now);

            // Slot Decay Auto-Expiry: hết hạn các Group Proposal khác trên ca nếu không còn đủ minSize
            matchingDispatchService.expireUnsatisfiableGroupProposals(shift.getShiftId(), newRemaining);
        } catch (DataIntegrityViolationException ex) {
            log.warn("Lỗi vi phạm toàn vẹn khi tạo phân công ca cho nhóm {} trong ca {}: {}", groupId,
                    shift.getShiftId(), ex.getMessage());
            throw new AppException("Trùng lịch với ca khác, vui lòng thử lại", HttpStatus.CONFLICT);
        }

        // Notifications: trích xuất toàn bộ scalar UUID/String trong transaction trước khi afterCommit
        String arriveHint = shift.getArrivalTime() != null
                ? " — có mặt trước " + shift.getArrivalTime()
                        .atZone(java.time.ZoneId.of("Asia/Ho_Chi_Minh"))
                        .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
                : "";
        final String groupName = group.getName();
        final String shiftJobType = shift.getJobType();
        final String leaderName = leader.getFullName();
        final UUID eoUserId = (event != null && event.getEventOrganizer() != null && event.getEventOrganizer().getUser() != null)
                ? event.getEventOrganizer().getUser().getUserId()
                : null;
        final UUID leaderUserId = leader.getUser() != null ? leader.getUser().getUserId() : null;
        final List<UUID> memberUserIds = new ArrayList<>(selectedIds.size());
        for (UUID workerId : selectedIds) {
            WorkerGroupMembership m = activeByWorker.get(workerId);
            Worker member = m != null ? m.getWorker() : null;
            if (member != null && member.getUser() != null && member.getUser().getUserId() != null) {
                memberUserIds.add(member.getUser().getUserId());
            }
        }
        final int memberCount = selectedIds.size();

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    safeNotify(eoUserId, leaderUserId, leaderName, groupName, shiftJobType,
                            memberUserIds, memberCount, eventName, arriveHint);
                }
            });
        } else {
            safeNotify(eoUserId, leaderUserId, leaderName, groupName, shiftJobType,
                    memberUserIds, memberCount, eventName, arriveHint);
        }

        log.info("Leader {} đã nhận ca {} cho nhóm {} với {} thành viên (đầu mối hiện trường: {})",
                leader.getWorkerId(), shift.getShiftId(), groupId, packSize, resolvedFieldLeaderId);

        return AcceptGroupProposalResponseDto.builder()
                .assignmentIds(assignmentIds)
                .shiftId(shift.getShiftId())
                .memberCount(packSize)
                .build();
    }

    private UUID resolveFieldLeaderWorkerId(
            List<UUID> selectedIds,
            UUID groupLeaderWorkerId,
            UUID requestedFieldLeaderId,
            Map<UUID, WorkerGroupMembership> activeByWorker) {
        if (groupLeaderWorkerId != null && selectedIds.contains(groupLeaderWorkerId)) {
            return groupLeaderWorkerId;
        }
        if (requestedFieldLeaderId != null && selectedIds.contains(requestedFieldLeaderId)) {
            return requestedFieldLeaderId;
        }
        return selectedIds.stream()
                .max(Comparator.comparingInt(wid -> {
                    WorkerGroupMembership m = activeByWorker.get(wid);
                    Worker w = m != null ? m.getWorker() : null;
                    return w != null && w.getReliabilityScore() != null ? w.getReliabilityScore() : 0;
                }))
                .orElse(selectedIds.get(0));
    }

    private void expireDuplicateIndividualProposals(UUID shiftId, List<UUID> workerIds, UUID acceptedProposalId, Instant now) {
        if (shiftId == null || workerIds == null || workerIds.isEmpty()) {
            return;
        }
        List<DispatchProposal> pendingOnShift = dispatchProposalRepository
                .findByShift_ShiftIdAndWorker_WorkerIdInAndStatus(shiftId, workerIds, ProposalStatus.PENDING);
        if (pendingOnShift == null || pendingOnShift.isEmpty()) {
            return;
        }
        List<DispatchProposal> toExpire = pendingOnShift.stream()
                .filter(p -> !Objects.equals(p.getProposalId(), acceptedProposalId))
                .filter(p -> p.getSource() != AssignmentSource.GROUP)
                .toList();
        if (!toExpire.isEmpty()) {
            toExpire.forEach(p -> {
                p.setStatus(ProposalStatus.EXPIRED);
                p.setRespondedAt(now);
            });
            dispatchProposalRepository.saveAll(toExpire);
        }
    }

    /**
     * Leader từ chối đề xuất ca cho nhóm → proposal REJECTED + re-dispatch slot còn
     * thiếu
     */
    @Transactional
    public void rejectGroupProposal(UUID callerUserId, UUID groupId, UUID proposalId, String reason) {
        checkGroupLeaderPermission(callerUserId, groupId);
        DispatchProposal proposal = findGroupProposalOrThrow(groupId, proposalId);

        if (proposal.getStatus() != ProposalStatus.PENDING) {
            throw new BadRequestException("Đề xuất ca này đã được xử lý (Trạng thái: " + proposal.getStatus() + ")");
        }

        proposal.setStatus(ProposalStatus.REJECTED);
        proposal.setRespondedAt(Instant.now());
        dispatchProposalRepository.save(proposal);
        log.info("Leader nhóm {} đã từ chối đề xuất ca {}. Lý do: {}", groupId, proposalId, reason);

        try {
            matchingDispatchService.dispatchForShift(proposal.getShift().getShiftId());
        } catch (Exception e) {
            log.warn("Lỗi khi dispatch lại sau khi từ chối đề xuất nhóm: {}", e.getMessage());
        }
    }

    private void checkGroupLeaderPermission(UUID callerUserId, UUID groupId) {
        WorkerGroup group = getGroupOrThrow(groupId);
        User caller = userRepository.findById(callerUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", callerUserId));
        if (caller.getRole() == UserRole.ADMIN) {
            return;
        }
        Worker callerWorker = getWorkerByUserId(callerUserId);
        if (!callerWorker.getWorkerId().equals(group.getLeaderWorkerId())) {
            throw new AppException("Chỉ Trưởng nhóm (hoặc Quản trị viên) mới có quyền xử lý đề xuất ca của nhóm",
                    HttpStatus.FORBIDDEN);
        }
    }

    private WorkerGroup getGroupOrThrow(UUID groupId) {
        return workerGroupRepository.findById(groupId)
                .orElseThrow(() -> new ResourceNotFoundException("WorkerGroup", "id", groupId));
    }

    private DispatchProposal findGroupProposalOrThrow(UUID groupId, UUID proposalId) {
        return dispatchProposalRepository.findById(proposalId)
                .filter(p -> groupId.equals(p.getGroupId()))
                .orElseThrow(() -> new ResourceNotFoundException("DispatchProposal", "id", proposalId));
    }

    private GroupProposalResponseDto toGroupProposalDto(DispatchProposal proposal) {
        Shift shift = proposal.getShift();
        Event event = shift != null ? shift.getEvent() : null;
        WorkerGroup group = proposal.getGroupId() != null
                ? workerGroupRepository.findById(proposal.getGroupId()).orElse(null)
                : null;
        UUID leaderWorkerId = group != null ? group.getLeaderWorkerId() : null;

        List<WorkerGroupMembership> activeMembers = membershipRepository
                .findByWorkerGroup_GroupIdAndStatus(proposal.getGroupId(), MembershipStatus.ACTIVE);
        List<GroupProposalResponseDto.EligibleMemberDto> memberDtos = new ArrayList<>();
        int eligibleCount = 0;
        for (WorkerGroupMembership m : activeMembers) {
            if (m.getWorker() == null)
                continue;
            Worker w = m.getWorker();
            WorkerShiftEligibilityService.GroupMemberEvaluationResult eval =
                    matchingDispatchService.evaluateGroupMember(w, shift);
            boolean eligible = eval != null && eval.eligible();
            if (eligible)
                eligibleCount++;
            memberDtos.add(GroupProposalResponseDto.EligibleMemberDto.builder()
                    .workerId(w.getWorkerId())
                    .fullName(w.getUser() != null ? w.getUser().getFullName() : w.getFullName())
                    .isLeader(Objects.equals(leaderWorkerId, w.getWorkerId()) || m.getRoleInGroup() == GroupRole.LEADER)
                    .eligible(eligible)
                    .reasonCode(eval != null ? eval.hardFailCode() : null)
                    .reasonMessage(eval != null ? eval.hardFailMessageVi() : null)
                    .distanceKm(eval != null && eval.distanceKm() >= 0
                            ? Math.round(eval.distanceKm() * 100.0) / 100.0
                            : null)
                    .warningCodes(eval != null ? eval.warningCodes() : List.of())
                    .warningMessages(eval != null ? eval.warningMessagesVi() : List.of())
                    .build());
        }

        int minPackSize = MatchingDispatchService.resolveMinPackSize(group);
        int remaining = shift != null && shift.getRemainingWorkers() != null ? shift.getRemainingWorkers() : 0;
        int maxClaimableSlots = Math.min(eligibleCount, remaining);

        return GroupProposalResponseDto.builder()
                .shiftId(shift != null ? shift.getShiftId() : null)
                .jobType(shift != null ? shift.getJobType() : null)
                .startTime(shift != null ? shift.getStartTime() : null)
                .endTime(shift != null ? shift.getEndTime() : null)
                .hourlyWage(shift != null ? shift.getHourlyWage() : null)
                .eventName(event != null ? event.getName() : null)
                .requiredWorkers(shift != null ? shift.getRequiredWorkers() : null)
                .remainingWorkers(remaining)
                .emergency(shift != null ? shift.getEmergency() : null)
                .emergencyBonus(shift != null ? shift.getEmergencyBonus() : null)
                .proposalId(proposal.getProposalId())
                .status(proposal.getStatus())
                .matchScore(proposal.getMatchScore())
                .expiresAt(proposal.getExpiresAt())
                .minPackSize(minPackSize)
                .maxClaimableSlots(maxClaimableSlots)
                .claimableSlots(maxClaimableSlots)
                .eligibleCount(eligibleCount)
                .eligibleMembers(memberDtos)
                .source(proposal.getSource())
                .build();
    }

    private void safeNotify(UUID eoUserId, UUID leaderUserId, String leaderName, String groupName,
            String shiftJobType, List<UUID> memberUserIds, int memberCount, String eventName, String arriveHint) {
        // 1. EO
        if (eoUserId != null) {
            sendSafe(eoUserId,
                    "Đội " + groupName + " nhận ca " + shiftJobType,
                    "Đội " + groupName + " đã nhận ca \"" + shiftJobType + "\" với " + memberCount
                            + " thành viên (sự kiện \"" + eventName + "\").");
        }
        // 2. Từng member đã chọn
        if (memberUserIds != null) {
            for (UUID memberUserId : memberUserIds) {
                sendSafe(memberUserId,
                        "Bạn được phân công ca làm việc [NHÓM]",
                        "Trưởng nhóm " + leaderName + " đã phân công bạn ca \"" + shiftJobType
                                + "\" (" + eventName + ")" + arriveHint + ".");
            }
        }
        // 3. Leader
        if (leaderUserId != null) {
            sendSafe(leaderUserId,
                    "Đã nhận ca cho đội",
                    "Đội " + groupName + " đã nhận ca \"" + shiftJobType + "\" với "
                            + memberCount + " thành viên.");
        }
    }

    private void sendSafe(UUID targetUserId, String title, String body) {
        sendSafe(targetUserId, title, body, "SHIFT", null);
    }

    private void sendSafe(UUID targetUserId, String title, String body, String referenceType, UUID referenceId) {
        if (targetUserId == null)
            return;
        try {
            notificationService.createAndSend(targetUserId, title, body, NotificationType.GROUP,
                    referenceType, referenceId, null);
        } catch (Exception e) {
            log.warn("Không thể gửi thông báo nhóm cho user {}: {}", targetUserId, e.getMessage());
        }
    }

    // ============================= TASK 5: Transfer group leadership
    // =============================

    /**
     * Chuyển giao Trưởng nhóm (1 transaction): đổi atomic cả 3 nguồn sự thật
     * (group.leaderWorkerId, role membership cũ, role membership mới) + hết hạn
     * toàn bộ đề xuất ca PENDING của nhóm + FCM cho leader mới
     */
    @Transactional
    public void transferLeader(UUID callerUserId, UUID groupId, UUID newLeaderWorkerId) {
        if (newLeaderWorkerId == null) {
            throw new BadRequestException("Vui lòng chỉ định người tiếp quản Trưởng nhóm");
        }
        checkGroupLeaderPermission(callerUserId, groupId);
        WorkerGroup group = getGroupOrThrow(groupId);

        if (newLeaderWorkerId.equals(group.getLeaderWorkerId())) {
            throw new BadRequestException("Người này đã là Trưởng nhóm của đội");
        }

        WorkerGroupMembership newLeaderMembership = membershipRepository
                .findByWorkerGroup_GroupIdAndWorker_WorkerId(groupId, newLeaderWorkerId)
                .orElseThrow(() -> new ResourceNotFoundException("Thành viên", "workerId", newLeaderWorkerId));
        if (newLeaderMembership.getStatus() != MembershipStatus.ACTIVE) {
            throw new BadRequestException("Người tiếp quản phải là thành viên đang hoạt động của nhóm");
        }
        Worker newLeaderCandidate = newLeaderMembership.getWorker();
        if (newLeaderCandidate == null
                || newLeaderCandidate.getKycStatus() != com.cani.entity.enums.KycStatus.APPROVED
                || newLeaderCandidate.getUser() == null
                || newLeaderCandidate.getUser().getStatus() != com.cani.entity.enums.UserStatus.ACTIVE) {
            throw new BadRequestException("Người tiếp quản Trưởng nhóm phải có tài khoản đang hoạt động và đã xác thực eKYC");
        }

        // ATOMIC: 3 nguồn sự thật đổi cùng transaction — nếu một nguồn lệch,
        // kênh dispatch (role membership) và endpoint accept (leaderWorkerId) sẽ mâu thuẫn
        UUID oldLeaderWorkerId = group.getLeaderWorkerId();
        WorkerGroupMembership oldLeaderMembership = oldLeaderWorkerId != null
                ? membershipRepository.findByWorkerGroup_GroupIdAndWorker_WorkerId(groupId, oldLeaderWorkerId).orElse(null)
                : null;
        if (oldLeaderMembership != null && oldLeaderMembership.getRoleInGroup() == GroupRole.LEADER) {
            oldLeaderMembership.setRoleInGroup(GroupRole.MEMBER);
            oldLeaderMembership.setRoleTitle("Thành viên");
            membershipRepository.save(oldLeaderMembership);
        }
        newLeaderMembership.setRoleInGroup(GroupRole.LEADER);
        newLeaderMembership.setRoleTitle("Trưởng nhóm");
        membershipRepository.save(newLeaderMembership);

        group.setLeaderWorkerId(newLeaderWorkerId);
        workerGroupRepository.save(group);

        List<DispatchProposal> pendingProposals = dispatchProposalRepository.findByGroupIdAndStatus(
                groupId, ProposalStatus.PENDING);
        Set<UUID> affectedShiftIds = new LinkedHashSet<>();
        if (pendingProposals != null && !pendingProposals.isEmpty()) {
            Instant now = Instant.now();
            pendingProposals.forEach(p -> {
                p.setStatus(ProposalStatus.EXPIRED);
                p.setRespondedAt(now);
                if (p.getShift() != null && p.getShift().getShiftId() != null) {
                    affectedShiftIds.add(p.getShift().getShiftId());
                }
            });
            dispatchProposalRepository.saveAll(pendingProposals);
        }

        for (UUID affectedShiftId : affectedShiftIds) {
            try {
                matchingDispatchService.dispatchForShift(affectedShiftId);
            } catch (Exception ex) {
                log.warn("Không thể re-dispatch ca {} sau khi chuyển giao leader nhóm {}: {}",
                        affectedShiftId, groupId, ex.getMessage());
            }
        }

        if (newLeaderCandidate.getUser() != null) {
            sendSafe(newLeaderCandidate.getUser().getUserId(),
                    "Chuyển giao đội trưởng",
                    "Bạn đã được chỉ định làm đội trưởng của đội " + group.getName()
                            + ". Các lời mời ca trước đó đã hết hạn.");
        }
        if (oldLeaderMembership != null && oldLeaderMembership.getWorker() != null
                && oldLeaderMembership.getWorker().getUser() != null) {
            sendSafe(oldLeaderMembership.getWorker().getUser().getUserId(),
                    "Đã chuyển giao đội trưởng",
                    "Quyền đội trưởng của đội " + group.getName() + " đã được chuyển sang "
                            + newLeaderCandidate.getFullName() + ".");
        }
        log.info("Chuyển giao Trưởng nhóm {} -> {} cho nhóm {}", oldLeaderWorkerId, newLeaderWorkerId, groupId);
    }

    // ============================= PHASE 2: In-Group Substitution & Group Emergency Direct Apply =============================

    /**
     * Xem danh sách thành viên dự bị trong đội (ACTIVE và chưa tham gia ca) để Leader cử thế chỗ.
     */
    @Transactional(readOnly = true)
    public List<GroupProposalResponseDto.EligibleMemberDto> getSubstituteCandidates(
            UUID callerUserId, UUID groupId, UUID shiftId) {
        checkGroupLeaderPermission(callerUserId, groupId);
        WorkerGroup group = getGroupOrThrow(groupId);
        Shift shift = shiftRepository.findById(shiftId)
                .orElseThrow(() -> new ResourceNotFoundException("Shift", "id", shiftId));

        List<WorkerGroupMembership> activeMembers = membershipRepository
                .findByWorkerGroup_GroupIdAndStatus(groupId, MembershipStatus.ACTIVE);
        List<AssignmentStatus> activeStatuses = List.of(
                AssignmentStatus.PENDING, AssignmentStatus.CONFIRMED, AssignmentStatus.CHECKED_IN);
        UUID leaderWorkerId = group.getLeaderWorkerId();

        List<GroupProposalResponseDto.EligibleMemberDto> candidates = new ArrayList<>();
        for (WorkerGroupMembership m : activeMembers) {
            Worker w = m.getWorker();
            if (w == null || w.getWorkerId() == null) {
                continue;
            }
            boolean alreadyOnShift = shiftAssignmentRepository
                    .existsByShift_ShiftIdAndWorker_WorkerIdAndStatusIn(shiftId, w.getWorkerId(), activeStatuses);
            if (alreadyOnShift) {
                continue;
            }
            WorkerShiftEligibilityService.GroupMemberEvaluationResult eval =
                    matchingDispatchService.evaluateGroupMember(w, shift);
            candidates.add(GroupProposalResponseDto.EligibleMemberDto.builder()
                    .workerId(w.getWorkerId())
                    .fullName(w.getUser() != null ? w.getUser().getFullName() : w.getFullName())
                    .isLeader(Objects.equals(leaderWorkerId, w.getWorkerId()) || m.getRoleInGroup() == GroupRole.LEADER)
                    .eligible(eval != null && eval.eligible())
                    .reasonCode(eval != null ? eval.hardFailCode() : null)
                    .reasonMessage(eval != null ? eval.hardFailMessageVi() : null)
                    .distanceKm(eval != null && eval.distanceKm() >= 0
                            ? Math.round(eval.distanceKm() * 100.0) / 100.0 : null)
                    .warningCodes(eval != null ? eval.warningCodes() : List.of())
                    .warningMessages(eval != null ? eval.warningMessagesVi() : List.of())
                    .build());
        }
        return candidates;
    }

    /**
     * In-Group Substitution: Trưởng nhóm cử 1 thành viên dự bị trong đội thế chỗ atomic 1 slot trống
     * (chạy song song với Emergency Dispatch khi thành viên cũ vừa hủy ca / No-Show).
     */
    @Transactional
    public AcceptGroupProposalResponseDto substituteGroupMember(
            UUID callerUserId, UUID groupId, UUID shiftId, SubstituteGroupMemberRequestDto request) {
        if (request == null || request.getReplacementWorkerId() == null) {
            throw new BadRequestException("Vui lòng chọn thành viên thay thế");
        }
        checkGroupLeaderPermission(callerUserId, groupId);
        Worker leader = getWorkerByUserId(callerUserId);
        WorkerGroup group = getGroupOrThrow(groupId);
        if (!Boolean.TRUE.equals(group.getIsActive())) {
            throw new BadRequestException("Nhóm đã ngừng hoạt động");
        }
        Shift shift = shiftRepository.findById(shiftId)
                .orElseThrow(() -> new ResourceNotFoundException("Shift", "id", shiftId));

        // Đảm bảo nhóm thực sự có lịch sử phân công trên ca này
        boolean groupLinkedToShift = shiftAssignmentRepository.findByGroupId(groupId).stream()
                .anyMatch(sa -> sa.getShift() != null && shiftId.equals(sa.getShift().getShiftId()));
        if (!groupLinkedToShift) {
            throw new BadRequestException("Đội của bạn không thuộc phân công của ca làm việc này");
        }

        Instant now = Instant.now();
        if (shift.getEndTime() != null && !now.isBefore(shift.getEndTime())) {
            throw new BadRequestException("Ca làm việc đã kết thúc, không thể cử người thay thế");
        }
        if (shift.getStatus() == ShiftStatus.IN_PROGRESS && shift.getEndTime() != null
                && Duration.between(now, shift.getEndTime()).toMinutes() < ShiftStaffingPolicy.MIN_REMAINING_MINUTES_FOR_AUTO_EMERGENCY) {
            throw new BadRequestException("Ca làm việc còn dưới 30 phút, không thể cử người thay thế");
        }
        Event substituteEvent = shift.getEvent();
        if (substituteEvent != null && (substituteEvent.getStatus() == com.cani.entity.enums.EventStatus.CANCELLED
                || substituteEvent.getStatus() == com.cani.entity.enums.EventStatus.COMPLETED
                || substituteEvent.getStatus() == com.cani.entity.enums.EventStatus.SUSPENDED)) {
            throw new BadRequestException("Sự kiện của ca làm việc này không còn hoạt động");
        }
        if (shift.getStatus() != ShiftStatus.ACTIVE && shift.getStatus() != ShiftStatus.IN_PROGRESS) {
            throw new BadRequestException("Ca làm việc không còn mở để thế chỗ");
        }

        UUID replacementWorkerId = request.getReplacementWorkerId();
        WorkerGroupMembership replacementMs = membershipRepository
                .findByWorkerGroup_GroupIdAndWorker_WorkerId(groupId, replacementWorkerId)
                .filter(m -> m.getStatus() == MembershipStatus.ACTIVE && m.getWorker() != null)
                .orElseThrow(() -> new BadRequestException("Người thay thế phải là thành viên ACTIVE của đội"));

        Worker replacementWorker = replacementMs.getWorker();
        List<AssignmentStatus> activeStatuses = List.of(
                AssignmentStatus.PENDING, AssignmentStatus.CONFIRMED, AssignmentStatus.CHECKED_IN);
        if (shiftAssignmentRepository.existsByShift_ShiftIdAndWorker_WorkerIdAndStatusIn(
                shiftId, replacementWorkerId, activeStatuses)) {
            throw new AppException("Thành viên này đã có phân công đang hoạt động trong ca này", HttpStatus.CONFLICT);
        }

        WorkerShiftEligibilityService.GroupMemberEvaluationResult eval =
                matchingDispatchService.evaluateGroupMember(replacementWorker, shift);
        if (eval == null || !eval.eligible()) {
            String reason = eval != null && eval.hardFailCode() != null ? eval.hardFailCode() : "INELIGIBLE";
            throw new BadRequestException("Thành viên thay thế không đủ điều kiện (" + reason + ")");
        }

        int updatedRows = shiftRepository.incrementConfirmedWorkersAtomic(shiftId);
        if (updatedRows == 0) {
            throw new AppException("Vị trí trống vừa được lấp đầy trước khi bạn xác nhận thế chỗ", HttpStatus.CONFLICT);
        }

        boolean wasEmergency = Boolean.TRUE.equals(shift.getEmergency());
        BigDecimal emergencyBonusSnapshot = (wasEmergency && shift.getEmergencyBonus() != null
                && shift.getEmergencyBonus().compareTo(BigDecimal.ZERO) > 0)
                        ? shift.getEmergencyBonus()
                        : BigDecimal.ZERO;

        ShiftAssignment assignment = ShiftAssignment.builder()
                .shift(shift)
                .worker(replacementWorker)
                .source(AssignmentSource.GROUP)
                .status(AssignmentStatus.CONFIRMED)
                .groupId(groupId)
                .isGroupLeader(replacementMs.getRoleInGroup() == GroupRole.LEADER)
                .eoConfirmed(false)
                .emergencyBonus(emergencyBonusSnapshot)
                .build();
        assignment = shiftAssignmentRepository.save(assignment);

        int prevConfirmed = shift.getConfirmedWorkers() != null ? shift.getConfirmedWorkers() : 0;
        int prevRemaining = shift.getRemainingWorkers() != null ? shift.getRemainingWorkers() : 1;
        shift.setConfirmedWorkers(prevConfirmed + 1);
        int newRemaining = Math.max(0, prevRemaining - 1);
        shift.setRemainingWorkers(newRemaining);
        if (newRemaining == 0) {
            if (shift.getStatus() == ShiftStatus.ACTIVE) {
                shift.setStatus(ShiftStatus.FULLY_STAFFED);
            }
            shift.setEmergency(false);
            shift.setUnderstaffedAlertSent(false);
        }

        Event event = shift.getEvent();
        if (event != null) {
            event.setTotalConfirmedWorkers(
                    (event.getTotalConfirmedWorkers() != null ? event.getTotalConfirmedWorkers() : 0) + 1);
            eventRepository.save(event);
        }

        expireDuplicateIndividualProposals(shiftId, List.of(replacementWorkerId), null, now);
        matchingDispatchService.expireUnsatisfiableGroupProposals(shiftId, newRemaining);

        final UUID eoUserId = (event != null && event.getEventOrganizer() != null
                && event.getEventOrganizer().getUser() != null)
                        ? event.getEventOrganizer().getUser().getUserId()
                        : null;
        final UUID replacementUserId = replacementWorker.getUser() != null
                ? replacementWorker.getUser().getUserId()
                : null;
        final String groupName = group.getName();
        final String shiftJobType = shift.getJobType();
        final String eventName = event != null ? event.getName() : "Sự kiện";
        final String leaderName = leader.getFullName();
        final String replacementName = replacementWorker.getFullName();

        Runnable notifyTask = () -> {
            if (eoUserId != null) {
                sendSafe(eoUserId,
                        "Đội " + groupName + " đã cử người thế chỗ",
                        "Trưởng nhóm " + leaderName + " đã cử " + replacementName + " thế chỗ vào ca \""
                                + shiftJobType + "\" (" + eventName + ").");
            }
            if (replacementUserId != null) {
                sendSafe(replacementUserId,
                        "Bạn được cử thế chỗ ca làm việc [NHÓM]",
                        "Trưởng nhóm " + leaderName + " đã cử bạn thế chỗ vào ca \"" + shiftJobType
                                + "\" (" + eventName + ") cho đội " + groupName + ".");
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

        return AcceptGroupProposalResponseDto.builder()
                .assignmentIds(List.of(assignment.getAssignmentId()))
                .shiftId(shiftId)
                .memberCount(1)
                .build();
    }

    /**
     * Group Emergency Direct Apply: Preview thành viên đủ điều kiện & cảnh báo vàng cho 1 ca khẩn cấp trên Radar.
     */
    @Transactional(readOnly = true)
    public GroupProposalResponseDto previewEmergencyApplyForGroup(UUID callerUserId, UUID groupId, UUID shiftId) {
        checkGroupLeaderPermission(callerUserId, groupId);
        WorkerGroup group = getGroupOrThrow(groupId);
        Shift shift = shiftRepository.findById(shiftId)
                .orElseThrow(() -> new ResourceNotFoundException("Shift", "id", shiftId));
        if (!Boolean.TRUE.equals(shift.getEmergency())) {
            throw new BadRequestException("Ca này chưa bật chế độ khẩn cấp để ứng tuyển trực tiếp bằng đội");
        }
        DispatchProposal virtualProposal = DispatchProposal.builder()
                .shift(shift)
                .groupId(groupId)
                .source(AssignmentSource.GROUP)
                .status(ProposalStatus.PENDING)
                .build();
        return toGroupProposalDto(virtualProposal);
    }

    /**
     * Group Emergency Direct Apply: Trưởng nhóm chủ động chọn k thành viên (minSize <= k <= remaining)
     * ứng tuyển thẳng ca khẩn cấp trên Radar.
     */
    @Transactional
    public AcceptGroupProposalResponseDto emergencyApplyForGroup(
            UUID callerUserId,
            UUID groupId,
            UUID shiftId,
            List<UUID> memberWorkerIds,
            UUID fieldLeaderWorkerId) {
        checkGroupLeaderPermission(callerUserId, groupId);
        Worker leader = getWorkerByUserId(callerUserId);
        WorkerGroup group = getGroupOrThrow(groupId);
        if (!Boolean.TRUE.equals(group.getIsActive())) {
            throw new BadRequestException("Nhóm đã ngừng hoạt động");
        }
        Instant now = Instant.now();
        Instant noShowCutoff = now.minus(Duration.ofMinutes(20));
        if (group.getLastNoShowAt() != null && group.getLastNoShowAt().isAfter(noShowCutoff)) {
            throw new BadRequestException("Đội đang trong thời gian tạm hạn chế 20 phút do có thành viên vắng mặt gần đây");
        }

        Shift shift = shiftRepository.findById(shiftId)
                .orElseThrow(() -> new ResourceNotFoundException("Shift", "id", shiftId));
        if (!Boolean.TRUE.equals(shift.getEmergency())) {
            throw new BadRequestException("Ca này chưa bật chế độ khẩn cấp để ứng tuyển trực tiếp bằng đội");
        }
        if (shift.getEndTime() != null && !now.isBefore(shift.getEndTime())) {
            throw new BadRequestException("Ca làm việc đã kết thúc");
        }
        Event emergencyEvent = shift.getEvent();
        if (emergencyEvent != null && (emergencyEvent.getStatus() == com.cani.entity.enums.EventStatus.CANCELLED
                || emergencyEvent.getStatus() == com.cani.entity.enums.EventStatus.COMPLETED
                || emergencyEvent.getStatus() == com.cani.entity.enums.EventStatus.SUSPENDED)) {
            throw new BadRequestException("Sự kiện của ca làm việc này không còn hoạt động");
        }
        if (shift.getStatus() != ShiftStatus.ACTIVE && shift.getStatus() != ShiftStatus.IN_PROGRESS) {
            throw new BadRequestException("Ca làm việc không còn mở tuyển nhân sự");
        }

        List<WorkerGroupMembership> activeMembers = membershipRepository
                .findByWorkerGroup_GroupIdAndStatus(groupId, MembershipStatus.ACTIVE);
        Map<UUID, WorkerGroupMembership> activeByWorker = activeMembers.stream()
                .filter(m -> m.getWorker() != null && m.getWorker().getWorkerId() != null)
                .collect(Collectors.toMap(m -> m.getWorker().getWorkerId(), Function.identity(), (a, b) -> a));

        int minPackSize = MatchingDispatchService.resolveMinPackSize(group);
        int remaining = shift.getRemainingWorkers() != null ? shift.getRemainingWorkers() : 0;
        if (remaining < minPackSize) {
            throw new AppException("Ca khẩn cấp không còn đủ chỗ tối thiểu cho đội (" + minPackSize + " người)",
                    HttpStatus.CONFLICT);
        }

        Map<UUID, WorkerShiftEligibilityService.GroupMemberEvaluationResult> evalByWorker = new HashMap<>();
        List<UUID> eligibleWorkerIds = new ArrayList<>();
        for (Map.Entry<UUID, WorkerGroupMembership> entry : activeByWorker.entrySet()) {
            WorkerShiftEligibilityService.GroupMemberEvaluationResult eval =
                    matchingDispatchService.evaluateGroupMember(entry.getValue().getWorker(), shift);
            evalByWorker.put(entry.getKey(), eval);
            if (eval.eligible()) {
                eligibleWorkerIds.add(entry.getKey());
            }
        }
        if (eligibleWorkerIds.size() < minPackSize) {
            throw new BadRequestException("Đội hiện chỉ có " + eligibleWorkerIds.size()
                    + " thành viên đủ điều kiện (tối thiểu " + minPackSize + " người)");
        }

        UUID groupLeaderWorkerId = group.getLeaderWorkerId();
        eligibleWorkerIds.sort(Comparator
                .comparing((UUID wid) -> evalByWorker.get(wid).hasWarnings())
                .thenComparing(wid -> !Objects.equals(groupLeaderWorkerId, wid))
                .thenComparingDouble(wid -> {
                    double d = evalByWorker.get(wid).distanceKm();
                    return d >= 0 ? d : Double.MAX_VALUE;
                }));

        List<UUID> selectedIds;
        if (memberWorkerIds == null || memberWorkerIds.isEmpty()) {
            selectedIds = new ArrayList<>(eligibleWorkerIds.subList(0, Math.min(eligibleWorkerIds.size(), remaining)));
        } else {
            selectedIds = new ArrayList<>(new LinkedHashSet<>(memberWorkerIds));
            if (selectedIds.size() < minPackSize) {
                throw new BadRequestException("Cần chọn tối thiểu " + minPackSize + " thành viên cho đội");
            }
            if (selectedIds.size() > remaining) {
                throw new AppException("Số thành viên chọn vượt quá số chỗ còn trống của ca (" + remaining + ")",
                        HttpStatus.CONFLICT);
            }
            for (UUID workerId : selectedIds) {
                if (!activeByWorker.containsKey(workerId)) {
                    throw new BadRequestException("Thành viên " + workerId + " không thuộc danh sách ACTIVE của đội");
                }
                WorkerShiftEligibilityService.GroupMemberEvaluationResult eval = evalByWorker.get(workerId);
                if (eval == null || !eval.eligible()) {
                    throw new BadRequestException("Thành viên " + workerId + " không đủ điều kiện ("
                            + (eval != null ? eval.hardFailCode() : "INELIGIBLE") + ")");
                }
            }
        }

        int packSize = selectedIds.size();
        int updatedRows = shiftRepository.incrementConfirmedWorkersAtomicBy(shiftId, packSize);
        if (updatedRows == 0) {
            throw new AppException("Ca khẩn cấp vừa đủ người trước khi đội xác nhận", HttpStatus.CONFLICT);
        }

        List<AssignmentStatus> activeStatuses = List.of(
                AssignmentStatus.PENDING, AssignmentStatus.CONFIRMED, AssignmentStatus.CHECKED_IN);
        for (UUID workerId : selectedIds) {
            if (shiftAssignmentRepository.existsByShift_ShiftIdAndWorker_WorkerIdAndStatusIn(
                    shiftId, workerId, activeStatuses)) {
                throw new AppException("Thành viên " + workerId + " đã có phân công trong ca này", HttpStatus.CONFLICT);
            }
        }

        BigDecimal emergencyBonusSnapshot = (shift.getEmergencyBonus() != null
                && shift.getEmergencyBonus().compareTo(BigDecimal.ZERO) > 0)
                        ? shift.getEmergencyBonus()
                        : BigDecimal.ZERO;
        UUID resolvedFieldLeaderId = resolveFieldLeaderWorkerId(
                selectedIds, groupLeaderWorkerId, fieldLeaderWorkerId, activeByWorker);

        List<UUID> assignmentIds = new ArrayList<>();
        Event event = shift.getEvent();
        for (UUID workerId : selectedIds) {
            Worker member = activeByWorker.get(workerId).getWorker();
            ShiftAssignment assignment = ShiftAssignment.builder()
                    .shift(shift)
                    .worker(member)
                    .source(AssignmentSource.GROUP)
                    .status(AssignmentStatus.CONFIRMED)
                    .groupId(groupId)
                    .isGroupLeader(workerId.equals(resolvedFieldLeaderId))
                    .eoConfirmed(false)
                    .emergencyBonus(emergencyBonusSnapshot)
                    .build();
            assignment = shiftAssignmentRepository.save(assignment);
            assignmentIds.add(assignment.getAssignmentId());
        }

        if (event != null) {
            event.setTotalConfirmedWorkers(
                    (event.getTotalConfirmedWorkers() != null ? event.getTotalConfirmedWorkers() : 0) + packSize);
            eventRepository.save(event);
        }

        int prevConfirmed = shift.getConfirmedWorkers() != null ? shift.getConfirmedWorkers() : 0;
        shift.setConfirmedWorkers(prevConfirmed + packSize);
        int newRemaining = Math.max(0, remaining - packSize);
        shift.setRemainingWorkers(newRemaining);
        if (newRemaining == 0) {
            if (shift.getStatus() == ShiftStatus.ACTIVE) {
                shift.setStatus(ShiftStatus.FULLY_STAFFED);
            }
            shift.setEmergency(false);
            shift.setUnderstaffedAlertSent(false);
        }

        expireDuplicateIndividualProposals(shiftId, selectedIds, null, now);
        matchingDispatchService.expireUnsatisfiableGroupProposals(shiftId, newRemaining);

        final String groupName = group.getName();
        final String shiftJobType = shift.getJobType();
        final String leaderName = leader.getFullName();
        final String eventName = event != null ? event.getName() : "Sự kiện";
        final UUID eoUserId = (event != null && event.getEventOrganizer() != null
                && event.getEventOrganizer().getUser() != null)
                        ? event.getEventOrganizer().getUser().getUserId()
                        : null;
        final UUID leaderUserId = leader.getUser() != null ? leader.getUser().getUserId() : null;
        final List<UUID> memberUserIds = selectedIds.stream()
                .map(id -> activeByWorker.get(id).getWorker())
                .filter(w -> w != null && w.getUser() != null && w.getUser().getUserId() != null)
                .map(w -> w.getUser().getUserId())
                .toList();

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    safeNotify(eoUserId, leaderUserId, leaderName, groupName, shiftJobType,
                            memberUserIds, packSize, eventName, "");
                }
            });
        } else {
            safeNotify(eoUserId, leaderUserId, leaderName, groupName, shiftJobType,
                    memberUserIds, packSize, eventName, "");
        }

        return AcceptGroupProposalResponseDto.builder()
                .assignmentIds(assignmentIds)
                .shiftId(shiftId)
                .memberCount(packSize)
                .build();
    }

    private Worker getWorkerByUserId(UUID userId) {
        return workerRepository.findByUser_UserId(userId)
                .orElseThrow(() -> new BadRequestException("Tài khoản chưa được kích hoạt hồ sơ Nhân sự"));
    }

    private WorkerGroupResponseDto mapToGroupDto(WorkerGroup g, String leaderName) {
        return WorkerGroupResponseDto.builder()
                .groupId(g.getGroupId())
                .name(g.getName())
                .description(g.getDescription())
                .skillFocus(g.getSkillFocus())
                .leaderWorkerId(g.getLeaderWorkerId())
                .leaderName(leaderName)
                .minSize(g.getMinSize())
                .maxSize(g.getMaxSize())
                .memberCount(g.getMemberCount())
                .avgRating(g.getAvgRating())
                .reliabilityScore(g.getReliabilityScore())
                .isActive(g.getIsActive())
                .inviteCode(g.getInviteCode())
                .createdAt(g.getCreatedAt())
                .build();
    }

    public String generateUniqueInviteCode() {
        final String CHARS = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
        String code;
        do {
            StringBuilder sb = new StringBuilder("CAN-");
            for (int i = 0; i < 4; i++) {
                sb.append(CHARS.charAt(java.util.concurrent.ThreadLocalRandom.current().nextInt(CHARS.length())));
            }
            code = sb.toString();
        } while (workerGroupRepository.existsByInviteCode(code));
                    
        return code;
    }

    /**
     * Tham gia nhóm bằng Mã mời (Self-service Join via Invite Code)
     */
    @Transactional
    public WorkerGroupResponseDto joinByCode(UUID userId, JoinGroupByCodeRequestDto request) {
        if (request == null || request.getInviteCode() == null || request.getInviteCode().trim().isEmpty()) {
            throw new BadRequestException("Mã mời không được để trống");
        }
        String cleanCode = request.getInviteCode().trim().toUpperCase();
        WorkerGroup group = workerGroupRepository.findByInviteCodeIgnoreCase(cleanCode)
                .orElseThrow(() -> new ResourceNotFoundException("WorkerGroup", "inviteCode", cleanCode));

                
        if (!Boolean.TRUE.equals(group.getIsActive())) {
            throw new BadRequestException("Nhóm này hiện đang tạm ngưng hoạt động");
        }

        Worker worker = getWorkerByUserId(userId);

        Optional<WorkerGroupMembership> existingOpt = membershipRepository
                .findByWorkerGroup_GroupIdAndWorker_WorkerId(group.getGroupId(), worker.getWorkerId());

        if (existingOpt.isPresent() && existingOpt.get().getStatus() == MembershipStatus.ACTIVE) {
            throw new BadRequestException("Bạn đã là thành viên chính thức của nhóm \"" + group.getName() + "\"");
        }

        // Kiểm tra giới hạn maxSize cho CẢ người mới lẫn thành viên cũ tái gia nhập
        int currentActiveCount = membershipRepository.countByWorkerGroup_GroupIdAndStatus(
                group.getGroupId(), MembershipStatus.ACTIVE);
        if (group.getMaxSize() != null && currentActiveCount >= group.getMaxSize()) {
            throw new BadRequestException("Nhóm đã đạt số lượng thành viên tối đa (" + group.getMaxSize() + ")");
        }

        if (existingOpt.isPresent()) {
            WorkerGroupMembership existing = existingOpt.get();
            // Tái kích hoạt thành viên nếu trước đó bị xóa/rời nhóm hoặc đang PENDING
            existing.setStatus(MembershipStatus.ACTIVE);
            existing.setRoleInGroup(GroupRole.MEMBER);
            existing.setJoinedAt(Instant.now());
            membershipRepository.save(existing);
        } else {
            WorkerGroupMembership membership = WorkerGroupMembership.builder()
                    .workerGroup(group)
                    .worker(worker)
                    .roleInGroup(GroupRole.MEMBER)
                    .roleTitle("Thành viên")
                    .status(MembershipStatus.ACTIVE)
                    .joinedAt(Instant.now())
                    .build();
            membershipRepository.save(membership);
        }

        recalculateGroupMetrics(group.getGroupId());

        log.info("Worker {} đã gia nhập nhóm {} qua mã mời {}", worker.getWorkerId(), group.getGroupId(), cleanCode);

        // Thông báo cho Leader
        if (group.getLeaderWorkerId() != null) {
            workerRepository.findById(group.getLeaderWorkerId()).ifPresent(leader -> {
                if (leader.getUser() != null) {
                    sendSafe(leader.getUser().getUserId(),
                            "Thành viên mới gia nhập đội",
                            worker.getFullName() + " vừa gia nhập đội \"" + group.getName() + "\" bằng mã mời " + cleanCode + ".");
                }
            });
        }

        String leaderName = "N/A";
        if (group.getLeaderWorkerId() != null) {
            leaderName = workerRepository.findById(group.getLeaderWorkerId())
                    .map(w -> w.getUser() != null ? w.getUser().getFullName() : w.getFullName())
                    .orElse("N/A");
        }
        return mapToGroupDto(group, leaderName);
    }

    private WorkerGroupMemberResponseDto mapToMemberDto(WorkerGroupMembership m) {
        return mapToMemberDto(m, true);
    }

    private WorkerGroupMemberResponseDto mapToMemberDto(WorkerGroupMembership m, boolean canViewFullPii) {
        Worker w = m.getWorker();
        User u = w != null ? w.getUser() : null;
        String rawPhone = u != null ? u.getPhone() : null;
        String displayPhone = rawPhone;
        if (!canViewFullPii && rawPhone != null && rawPhone.length() >= 7) {
            displayPhone = rawPhone.substring(0, 3) + "****" + rawPhone.substring(rawPhone.length() - 3);
        } else if (!canViewFullPii && rawPhone != null) {
            displayPhone = "***";
        }

        return WorkerGroupMemberResponseDto.builder()
                .membershipId(m.getMembershipId())
                .workerId(w != null ? w.getWorkerId() : null)
                .userId(u != null ? u.getUserId() : null)
                .fullName(u != null ? u.getFullName() : (w != null ? w.getFullName() : "N/A"))
                .phone(displayPhone)
                .avatarUrl(u != null ? u.getAvatarUrl() : null)
                .roleInGroup(m.getRoleInGroup())
                .roleTitle(m.getRoleTitle())
                .status(m.getStatus())
                .reliabilityScore(w != null ? w.getReliabilityScore() : 100)
                .avgRating(w != null ? w.getRatingAvg() : BigDecimal.ZERO)
                .totalShiftsCompleted(w != null ? w.getTotalShiftsCompleted() : 0)
                .joinedAt(m.getJoinedAt())
                .build();
    }
}
