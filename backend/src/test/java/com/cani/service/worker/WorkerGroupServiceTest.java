package com.cani.service.worker;

import com.cani.dto.group.AcceptGroupProposalResponseDto;
import com.cani.dto.group.CreateWorkerGroupRequestDto;
import com.cani.dto.group.GroupProposalResponseDto;
import com.cani.dto.group.GroupShiftResponseDto;
import com.cani.dto.group.InviteGroupMemberRequestDto;
import com.cani.dto.group.JoinGroupByCodeRequestDto;
import com.cani.dto.group.UpdateWorkerGroupRequestDto;
import com.cani.dto.group.WorkerGroupMemberResponseDto;
import com.cani.dto.group.WorkerGroupResponseDto;
import com.cani.entity.DispatchProposal;
import com.cani.entity.Event;
import com.cani.entity.EventOrganizer;
import com.cani.entity.Shift;
import com.cani.entity.ShiftAssignment;
import com.cani.entity.User;
import com.cani.entity.Worker;
import com.cani.entity.WorkerGroup;
import com.cani.entity.WorkerGroupMembership;
import com.cani.entity.enums.KycStatus;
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
import com.cani.repository.ShiftAssignmentRepository;
import com.cani.repository.ShiftRepository;
import com.cani.repository.UserRepository;
import com.cani.repository.WorkerGroupMembershipRepository;
import com.cani.repository.WorkerGroupRepository;
import com.cani.repository.WorkerRepository;
import com.cani.service.DirectPaymentService;
import com.cani.service.MatchingDispatchService;
import com.cani.service.NotificationService;
import com.cani.service.WorkerGroupService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import java.util.Collections;
import java.util.Locale;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WorkerGroupServiceTest {

    @Mock
    private WorkerGroupRepository workerGroupRepository;

    @Mock
    private WorkerGroupMembershipRepository membershipRepository;

    @Mock
    private WorkerRepository workerRepository;

    @Mock
    private ShiftAssignmentRepository shiftAssignmentRepository;

    @Mock
    private DispatchProposalRepository dispatchProposalRepository;

    @Mock
    private ShiftRepository shiftRepository;

    @Mock
    private EventRepository eventRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private DirectPaymentService directPaymentService;

    @Mock
    private MatchingDispatchService matchingDispatchService;

    @Mock
    private NotificationService notificationService;

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks
    private WorkerGroupService workerGroupService;

    private UUID leaderUserId;
    private UUID leaderWorkerId;
    private Worker leaderWorker;
    private User leaderUser;

    private UUID memberUserId;
    private UUID memberWorkerId;
    private Worker memberWorker;
    private User memberUser;

    private UUID groupId;
    private WorkerGroup mockGroup;

    @BeforeEach
    void setUp() {
        leaderUserId = UUID.randomUUID();
        leaderWorkerId = UUID.randomUUID();
        leaderUser = User.builder().userId(leaderUserId).fullName("Nguyễn Văn Trưởng").phone("0912345678").build();
        leaderWorker = Worker.builder().workerId(leaderWorkerId).user(leaderUser).fullName("Nguyễn Văn Trưởng").reliabilityScore(95).ratingAvg(BigDecimal.valueOf(4.8)).build();

        memberUserId = UUID.randomUUID();
        memberWorkerId = UUID.randomUUID();
        memberUser = User.builder().userId(memberUserId).fullName("Trần Thị Thợ").phone("0987654321").build();
        memberWorker = Worker.builder().workerId(memberWorkerId).user(memberUser).fullName("Trần Thị Thợ").reliabilityScore(85).ratingAvg(null).build();

        groupId = UUID.randomUUID();
        mockGroup = WorkerGroup.builder()
                .groupId(groupId)
                .name("Đội Phục Vụ Tiệc Sài Gòn")
                .description("Chuyên cung cấp nhân sự tiệc cưới")
                .skillFocus("F&B")
                .leaderWorkerId(leaderWorkerId)
                .minSize(2)
                .maxSize(5)
                .memberCount(1)
                .avgRating(BigDecimal.valueOf(4.8))
                .reliabilityScore(95)
                .isActive(true)
                .createdAt(Instant.now())
                .build();
    }

    @Test
    @DisplayName("UTC080 - createGroup() - Normal: Leader creates group successfully")
    void createGroup_Success() {
        CreateWorkerGroupRequestDto req = CreateWorkerGroupRequestDto.builder()
                .name("Đội Phục Vụ Tiệc Sài Gòn")
                .description("Chuyên phục vụ sự kiện")
                .skillFocus("F&B")
                .minSize(2)
                .maxSize(10)
                .build();

        when(workerRepository.findByUser_UserId(leaderUserId)).thenReturn(Optional.of(leaderWorker));
        when(workerGroupRepository.existsByNameIgnoreCaseAndIsActiveTrue("Đội Phục Vụ Tiệc Sài Gòn")).thenReturn(false);
        when(workerGroupRepository.save(any(WorkerGroup.class))).thenAnswer(i -> {
            WorkerGroup g = i.getArgument(0);
            g.setGroupId(groupId);
            return g;
        });

        WorkerGroupResponseDto result = workerGroupService.createGroup(leaderUserId, req);

        assertNotNull(result);
        assertEquals("Đội Phục Vụ Tiệc Sài Gòn", result.getName());
        assertEquals(leaderWorkerId, result.getLeaderWorkerId());
        verify(membershipRepository).save(any(WorkerGroupMembership.class));
    }

    @Test
    @DisplayName("UTC081 - createGroup() - Abnormal: Duplicate group name throws BadRequest")
    void createGroup_DuplicateName_ThrowsBadRequest() {
        CreateWorkerGroupRequestDto req = CreateWorkerGroupRequestDto.builder()
                .name("Đội Phục Vụ Tiệc Sài Gòn")
                .build();

        when(workerRepository.findByUser_UserId(leaderUserId)).thenReturn(Optional.of(leaderWorker));
        when(workerGroupRepository.existsByNameIgnoreCaseAndIsActiveTrue("Đội Phục Vụ Tiệc Sài Gòn")).thenReturn(true);

        assertThrows(BadRequestException.class, () -> workerGroupService.createGroup(leaderUserId, req));
    }

    @Test
    @DisplayName("UTC082 - updateGroup() - Normal: Leader updates group info successfully")
    void updateGroup_Success_LeaderOnly() {
        UpdateWorkerGroupRequestDto req = UpdateWorkerGroupRequestDto.builder()
                .name("Đội Phục Vụ VIP Sài Gòn")
                .maxSize(8)
                .build();

        when(workerRepository.findByUser_UserId(leaderUserId)).thenReturn(Optional.of(leaderWorker));
        when(workerGroupRepository.findById(groupId)).thenReturn(Optional.of(mockGroup));
        when(workerGroupRepository.save(any(WorkerGroup.class))).thenReturn(mockGroup);

        WorkerGroupResponseDto result = workerGroupService.updateGroup(leaderUserId, groupId, req);

        assertNotNull(result);
        verify(workerGroupRepository).save(mockGroup);
    }

    @Test
    @DisplayName("UTC083 - updateGroup() - Abnormal: Non-leader updating group throws BadRequest")
    void updateGroup_NotLeader_ThrowsBadRequest() {
        UpdateWorkerGroupRequestDto req = UpdateWorkerGroupRequestDto.builder().name("New Name").build();

        when(workerRepository.findByUser_UserId(memberUserId)).thenReturn(Optional.of(memberWorker));
        when(workerGroupRepository.findById(groupId)).thenReturn(Optional.of(mockGroup));

        assertThrows(BadRequestException.class, () -> workerGroupService.updateGroup(memberUserId, groupId, req));
    }

    @Test
    @DisplayName("UTC084 - getGroupMembers() - Normal: Member sees full phone, Non-member sees masked phone (PII Protection)")
    void getGroupMembers_PII_Masking() {
        WorkerGroupMembership m1 = WorkerGroupMembership.builder()
                .membershipId(UUID.randomUUID())
                .workerGroup(mockGroup)
                .worker(leaderWorker)
                .roleInGroup(GroupRole.LEADER)
                .status(MembershipStatus.ACTIVE)
                .build();

        WorkerGroupMembership m2 = WorkerGroupMembership.builder()
                .membershipId(UUID.randomUUID())
                .workerGroup(mockGroup)
                .worker(memberWorker)
                .roleInGroup(GroupRole.MEMBER)
                .status(MembershipStatus.ACTIVE)
                .build();

        when(workerGroupRepository.findById(groupId)).thenReturn(Optional.of(mockGroup));
        when(membershipRepository.findByGroupIdWithWorkerDetails(groupId)).thenReturn(List.of(m1, m2));

        // 1. Leader views: Sees full phone
        when(workerRepository.findByUser_UserId(leaderUserId)).thenReturn(Optional.of(leaderWorker));
        List<WorkerGroupMemberResponseDto> leaderView = workerGroupService.getGroupMembers(leaderUserId, groupId);
        assertEquals("0912345678", leaderView.get(0).getPhone());
        assertEquals("0987654321", leaderView.get(1).getPhone());

        // 2. Outsider (non-member) views: Phone is masked
        UUID outsiderUserId = UUID.randomUUID();
        Worker outsiderWorker = Worker.builder().workerId(UUID.randomUUID()).build();
        when(workerRepository.findByUser_UserId(outsiderUserId)).thenReturn(Optional.of(outsiderWorker));
        when(membershipRepository.findByWorkerGroup_GroupIdAndWorker_WorkerId(groupId, outsiderWorker.getWorkerId()))
                .thenReturn(Optional.empty());

        List<WorkerGroupMemberResponseDto> outsiderView = workerGroupService.getGroupMembers(outsiderUserId, groupId);
        assertEquals("091****678", outsiderView.get(0).getPhone());
        assertEquals("098****321", outsiderView.get(1).getPhone());
    }

    @Test
    @DisplayName("UTC085 - inviteMember() - Normal: Leader invites candidate successfully")
    void inviteMember_Success() {
        InviteGroupMemberRequestDto req = InviteGroupMemberRequestDto.builder()
                .workerId(memberWorkerId)
                .roleTitle("Phục vụ chính")
                .build();

        when(workerRepository.findByUser_UserId(leaderUserId)).thenReturn(Optional.of(leaderWorker));
        when(workerGroupRepository.findById(groupId)).thenReturn(Optional.of(mockGroup));
        when(workerRepository.findById(memberWorkerId)).thenReturn(Optional.of(memberWorker));
        when(membershipRepository.findByWorkerGroup_GroupIdAndWorker_WorkerId(groupId, memberWorkerId)).thenReturn(Optional.empty());
        when(membershipRepository.countByWorkerGroup_GroupIdAndStatus(groupId, MembershipStatus.ACTIVE)).thenReturn(1);
        when(membershipRepository.save(any(WorkerGroupMembership.class))).thenAnswer(i -> i.getArgument(0));

        WorkerGroupMemberResponseDto result = workerGroupService.inviteMember(leaderUserId, groupId, req);

        assertNotNull(result);
        assertEquals(MembershipStatus.PENDING, result.getStatus());
        verify(membershipRepository).save(any(WorkerGroupMembership.class));
    }

    @Test
    @DisplayName("UTC086 - inviteMember() - Boundary: Cannot invite when group reaches maxSize")
    void inviteMember_GroupFull_ThrowsBadRequest() {
        InviteGroupMemberRequestDto req = InviteGroupMemberRequestDto.builder().workerId(memberWorkerId).build();

        when(workerRepository.findByUser_UserId(leaderUserId)).thenReturn(Optional.of(leaderWorker));
        when(workerGroupRepository.findById(groupId)).thenReturn(Optional.of(mockGroup));
        when(workerRepository.findById(memberWorkerId)).thenReturn(Optional.of(memberWorker));
        when(membershipRepository.findByWorkerGroup_GroupIdAndWorker_WorkerId(groupId, memberWorkerId)).thenReturn(Optional.empty());
        when(membershipRepository.countByWorkerGroup_GroupIdAndStatus(groupId, MembershipStatus.ACTIVE)).thenReturn(5); // maxSize is 5

        assertThrows(BadRequestException.class, () -> workerGroupService.inviteMember(leaderUserId, groupId, req));
    }

    @Test
    @DisplayName("UTC087 - acceptGroupInvite() - Normal: Pending member accepts and becomes ACTIVE")
    void acceptGroupInvite_Success() {
        WorkerGroupMembership pendingMembership = WorkerGroupMembership.builder()
                .membershipId(UUID.randomUUID())
                .workerGroup(mockGroup)
                .worker(memberWorker)
                .status(MembershipStatus.PENDING)
                .build();

        when(workerRepository.findByUser_UserId(memberUserId)).thenReturn(Optional.of(memberWorker));
        when(workerGroupRepository.findById(groupId)).thenReturn(Optional.of(mockGroup));
        when(membershipRepository.findByWorkerGroup_GroupIdAndWorker_WorkerId(groupId, memberWorkerId))
                .thenReturn(Optional.of(pendingMembership));
        when(membershipRepository.countByWorkerGroup_GroupIdAndStatus(groupId, MembershipStatus.ACTIVE)).thenReturn(1);
        when(membershipRepository.save(any(WorkerGroupMembership.class))).thenAnswer(i -> i.getArgument(0));

        WorkerGroupMemberResponseDto result = workerGroupService.acceptGroupInvite(memberUserId, groupId);

        assertNotNull(result);
        assertEquals(MembershipStatus.ACTIVE, result.getStatus());
        verify(membershipRepository).save(pendingMembership);
    }

    @Test
    @DisplayName("UTC088 - acceptGroupInvite() - Security: Kicked member (REMOVED) cannot self-rejoin without pending invite")
    void acceptGroupInvite_KickedMember_ThrowsBadRequest() {
        WorkerGroupMembership removedMembership = WorkerGroupMembership.builder()
                .membershipId(UUID.randomUUID())
                .workerGroup(mockGroup)
                .worker(memberWorker)
                .status(MembershipStatus.REMOVED) // Previously kicked!
                .build();

        when(workerRepository.findByUser_UserId(memberUserId)).thenReturn(Optional.of(memberWorker));
        when(workerGroupRepository.findById(groupId)).thenReturn(Optional.of(mockGroup));
        when(membershipRepository.findByWorkerGroup_GroupIdAndWorker_WorkerId(groupId, memberWorkerId))
                .thenReturn(Optional.of(removedMembership));

        BadRequestException ex = assertThrows(BadRequestException.class,
                () -> workerGroupService.acceptGroupInvite(memberUserId, groupId));
        assertTrue(ex.getMessage().contains("lời mời hợp lệ"));
    }

    @Test
    @DisplayName("UTC089 - acceptGroupInvite() - Boundary: Cannot accept if group is full")
    void acceptGroupInvite_GroupFull_ThrowsBadRequest() {
        WorkerGroupMembership pendingMembership = WorkerGroupMembership.builder()
                .membershipId(UUID.randomUUID())
                .workerGroup(mockGroup)
                .worker(memberWorker)
                .status(MembershipStatus.PENDING)
                .build();

        when(workerRepository.findByUser_UserId(memberUserId)).thenReturn(Optional.of(memberWorker));
        when(workerGroupRepository.findById(groupId)).thenReturn(Optional.of(mockGroup));
        when(membershipRepository.findByWorkerGroup_GroupIdAndWorker_WorkerId(groupId, memberWorkerId))
                .thenReturn(Optional.of(pendingMembership));
        when(membershipRepository.countByWorkerGroup_GroupIdAndStatus(groupId, MembershipStatus.ACTIVE)).thenReturn(5); // maxSize = 5

        BadRequestException ex = assertThrows(BadRequestException.class,
                () -> workerGroupService.acceptGroupInvite(memberUserId, groupId));
        assertTrue(ex.getMessage().contains("tối đa"));
    }

    @Test
    @DisplayName("UTC090 - removeMember() - Normal: Leader kicks member successfully")
    void removeMember_LeaderKicksMember_Success() {
        WorkerGroupMembership activeMember = WorkerGroupMembership.builder()
                .membershipId(UUID.randomUUID())
                .workerGroup(mockGroup)
                .worker(memberWorker)
                .status(MembershipStatus.ACTIVE)
                .build();

        when(workerRepository.findByUser_UserId(leaderUserId)).thenReturn(Optional.of(leaderWorker));
        when(workerGroupRepository.findById(groupId)).thenReturn(Optional.of(mockGroup));
        when(membershipRepository.findByWorkerGroup_GroupIdAndWorker_WorkerId(groupId, memberWorkerId))
                .thenReturn(Optional.of(activeMember));

        workerGroupService.removeMember(leaderUserId, groupId, memberWorkerId);

        assertEquals(MembershipStatus.REMOVED, activeMember.getStatus());
        verify(membershipRepository).save(activeMember);
    }

    @Test
    @DisplayName("UTC091 - removeMember() - Boundary: Leader cannot leave group if other active members exist")
    void removeMember_LeaderCannotLeaveWhenMembersExist() {
        when(workerRepository.findByUser_UserId(leaderUserId)).thenReturn(Optional.of(leaderWorker));
        when(workerGroupRepository.findById(groupId)).thenReturn(Optional.of(mockGroup));
        when(membershipRepository.countByWorkerGroup_GroupIdAndStatus(groupId, MembershipStatus.ACTIVE)).thenReturn(3);

        BadRequestException ex = assertThrows(BadRequestException.class,
                () -> workerGroupService.removeMember(leaderUserId, groupId, leaderWorkerId));
        assertTrue(ex.getMessage().contains("chuyển giao quyền Trưởng nhóm"));
    }

    @Test
    @DisplayName("UTC092 - recalculateGroupMetrics() - Integrity: Unrated workers (null rating) do not inflate avgRating to 5.0")
    void recalculateGroupMetrics_HonestRating() {
        // Leader has 4.5, member has null (no rating yet)
        Worker w1 = Worker.builder().workerId(leaderWorkerId).ratingAvg(BigDecimal.valueOf(4.5)).reliabilityScore(90).build();
        Worker w2 = Worker.builder().workerId(memberWorkerId).ratingAvg(null).reliabilityScore(80).build();

        WorkerGroupMembership m1 = WorkerGroupMembership.builder().worker(w1).status(MembershipStatus.ACTIVE).build();
        WorkerGroupMembership m2 = WorkerGroupMembership.builder().worker(w2).status(MembershipStatus.ACTIVE).build();

        when(workerRepository.findByUser_UserId(leaderUserId)).thenReturn(Optional.of(leaderWorker));
        when(workerGroupRepository.findById(groupId)).thenReturn(Optional.of(mockGroup));
        when(membershipRepository.findByWorkerGroup_GroupIdAndWorker_WorkerId(groupId, memberWorkerId))
                .thenReturn(Optional.of(m2));
        when(membershipRepository.findByWorkerGroup_GroupIdAndStatus(groupId, MembershipStatus.ACTIVE))
                .thenReturn(List.of(m1, m2));

        workerGroupService.removeMember(leaderUserId, groupId, memberWorkerId);

        // Group avgRating should only be calculated from w1 (4.5), NOT (4.5 + 5.0)/2 = 4.75!
        assertEquals(BigDecimal.valueOf(4.50).setScale(2), mockGroup.getAvgRating());
        assertEquals(85, mockGroup.getReliabilityScore()); // (90 + 80) / 2
    }

    @Test
    @DisplayName("UTC093 - getGroupShifts() - Normal: Active member views group shifts")
    void getGroupShifts_Success_Member() {
        WorkerGroupMembership activeMember = WorkerGroupMembership.builder()
                .worker(memberWorker)
                .status(MembershipStatus.ACTIVE)
                .build();

        Shift mockShift = Shift.builder()
                .shiftId(UUID.randomUUID())
                .jobType("Phục vụ bàn")
                .hourlyWage(BigDecimal.valueOf(50000))
                .build();

        ShiftAssignment sa = ShiftAssignment.builder()
                .assignmentId(UUID.randomUUID())
                .shift(mockShift)
                .worker(memberWorker)
                .status(AssignmentStatus.CONFIRMED)
                .groupId(groupId)
                .isGroupLeader(false)
                .build();

        when(workerRepository.findByUser_UserId(memberUserId)).thenReturn(Optional.of(memberWorker));
        when(workerGroupRepository.existsById(groupId)).thenReturn(true);
        when(membershipRepository.findByWorkerGroup_GroupIdAndWorker_WorkerId(groupId, memberWorkerId))
                .thenReturn(Optional.of(activeMember));
        when(shiftAssignmentRepository.findByGroupId(groupId)).thenReturn(List.of(sa));

        List<GroupShiftResponseDto> result = workerGroupService.getGroupShifts(memberUserId, groupId);

        assertNotNull(result);
        assertEquals(1, result.size());
        assertEquals("Phục vụ bàn", result.get(0).getJobType());
        assertEquals(1, result.get(0).getConfirmedCount());
    }

    @Test
    @DisplayName("UTC094 - getGroupShifts() - Abnormal: Non-member throws BadRequest")
    void getGroupShifts_NotMember_ThrowsBadRequest() {
        when(workerRepository.findByUser_UserId(memberUserId)).thenReturn(Optional.of(memberWorker));
        when(workerGroupRepository.existsById(groupId)).thenReturn(true);
        when(membershipRepository.findByWorkerGroup_GroupIdAndWorker_WorkerId(groupId, memberWorkerId))
                .thenReturn(Optional.empty());

        assertThrows(BadRequestException.class, () -> workerGroupService.getGroupShifts(memberUserId, groupId));
    }

    // ============================= TASK 3: Group shift proposals (leader) =============================

    private UUID secondUserId;
    private UUID secondWorkerId;
    private Worker secondWorker;
    private User secondUser;
    private UUID shiftId;
    private Shift task3Shift;
    private Event task3Event;
    private UUID proposalId;
    private DispatchProposal task3Proposal;

    private WorkerGroupMembership leaderMembership() {
        return WorkerGroupMembership.builder()
                .workerGroup(mockGroup)
                .worker(leaderWorker)
                .roleInGroup(GroupRole.LEADER)
                .status(MembershipStatus.ACTIVE)
                .build();
    }

    private WorkerGroupMembership memberMembership(Worker w) {
        return WorkerGroupMembership.builder()
                .workerGroup(mockGroup)
                .worker(w)
                .roleInGroup(GroupRole.MEMBER)
                .status(MembershipStatus.ACTIVE)
                .build();
    }

    /**
     * Chuẩn bị context Task 3: leader là leader thật của mockGroup, 3 member ACTIVE (leader + 2),
     * shift ACTIVE cần 3 người còn 2 slot, proposal PENDING chưa hết hạn, mọi member đủ điều kiện.
     * Stub dùng chung đánh dấu lenient (không phải test nào cũng chạm mọi nhánh).
     */
    private void setupTask3Context() {
        leaderWorker.setKycStatus(KycStatus.APPROVED);
        secondUser = User.builder().userId(secondUserId = UUID.randomUUID()).fullName("Lê Văn Hai").build();
        secondWorker = Worker.builder().workerId(secondWorkerId = UUID.randomUUID()).user(secondUser)
                .fullName("Lê Văn Hai").kycStatus(KycStatus.APPROVED).reliabilityScore(90).build();

        User eoUser = User.builder().userId(UUID.randomUUID()).fullName("EO Tiệc Cưới").build();
        task3Event = Event.builder().eventId(UUID.randomUUID()).name("Tiệc Cưới A & B")
                .eventOrganizer(EventOrganizer.builder().user(eoUser).build())
                .build();
        task3Shift = Shift.builder()
                .shiftId(shiftId = UUID.randomUUID())
                .event(task3Event)
                .jobType("Phục vụ bàn")
                .startTime(Instant.now().plus(Duration.ofDays(1)))
                .endTime(Instant.now().plus(Duration.ofDays(1)).plus(Duration.ofHours(8)))
                .hourlyWage(BigDecimal.valueOf(50000))
                .requiredWorkers(4)
                .confirmedWorkers(1)
                .remainingWorkers(3)
                .status(ShiftStatus.ACTIVE)
                .build();

        task3Proposal = DispatchProposal.builder()
                .proposalId(proposalId = UUID.randomUUID())
                .shift(task3Shift)
                .groupId(groupId)
                .source(AssignmentSource.GROUP)
                .status(ProposalStatus.PENDING)
                .matchScore(BigDecimal.valueOf(0.92))
                .expiresAt(Instant.now().plus(Duration.ofHours(24)))
                .scoreBreakdown(String.format(Locale.US, "{\"packSize\":3,\"packWorkerIds\":[\"%s\",\"%s\",\"%s\"]}",
                        leaderWorkerId, memberWorkerId, secondWorkerId))
                .build();

        // Leader check: user WORKER + worker = leaderWorkerId của group
        when(userRepository.findById(leaderUserId)).thenReturn(Optional.of(
                User.builder().userId(leaderUserId).role(UserRole.WORKER).build()));
        when(workerRepository.findByUser_UserId(leaderUserId)).thenReturn(Optional.of(leaderWorker));
        when(workerGroupRepository.findById(groupId)).thenReturn(Optional.of(mockGroup));
        lenient().when(dispatchProposalRepository.findById(proposalId)).thenReturn(Optional.of(task3Proposal));
        lenient().when(membershipRepository.findByWorkerGroup_GroupIdAndStatus(groupId, MembershipStatus.ACTIVE))
                .thenReturn(List.of(leaderMembership(), memberMembership(memberWorker), memberMembership(secondWorker)));
        // Mọi member đủ điều kiện (kết quả re-check qua SSOT evaluateGroupMember)
        lenient().when(matchingDispatchService.evaluateGroupMember(any(Worker.class), eq(task3Shift)))
                .thenReturn(new com.cani.service.WorkerShiftEligibilityService.GroupMemberEvaluationResult(
                        true, null, null, List.of(), List.of(), 2.5));
        lenient().when(shiftAssignmentRepository.save(any(ShiftAssignment.class))).thenAnswer(i -> {
            ShiftAssignment a = i.getArgument(0);
            a.setAssignmentId(UUID.randomUUID());
            return a;
        });
        lenient().when(workerRepository.findAllById(anyList())).thenAnswer(i -> {
            @SuppressWarnings("unchecked")
            List<UUID> ids = i.getArgument(0);
            java.util.List<Worker> out = new java.util.ArrayList<>();
            if (ids.contains(memberWorkerId)) out.add(memberWorker);
            if (ids.contains(secondWorkerId)) out.add(secondWorker);
            if (ids.contains(leaderWorkerId)) out.add(leaderWorker);
            return out;
        });
    }

    @Test
    @DisplayName("T3-1 - acceptGroupProposal() - Normal: body rỗng → k=packSize=3, tạo đủ 3 assignment CONFIRMED/GROUP, isGroupLeader đúng role, counters, payment")
    void accept_group_proposal_creates_full_pack_assignments_source_GROUP() {
        setupTask3Context();
        when(shiftRepository.incrementConfirmedWorkersAtomicBy(shiftId, 3)).thenReturn(1);

        AcceptGroupProposalResponseDto result = workerGroupService.acceptGroupProposal(
                leaderUserId, groupId, proposalId, null);

        assertEquals(3, result.getAssignmentIds().size());
        assertEquals(shiftId, result.getShiftId());
        assertEquals(3, result.getMemberCount());

        // 3 ShiftAssignment: CONFIRMED + source GROUP + groupId, isGroupLeader đúng theo role membership
        ArgumentCaptor<ShiftAssignment> captor = ArgumentCaptor.forClass(ShiftAssignment.class);
        verify(shiftAssignmentRepository, times(3)).save(captor.capture());
        List<ShiftAssignment> saved = captor.getAllValues();
        long leaderCount = saved.stream().filter(ShiftAssignment::getIsGroupLeader).count();
        long memberCount = saved.stream().filter(a -> !a.getIsGroupLeader()).count();
        assertEquals(1, leaderCount, "Phải có đúng 1 leader assignment");
        assertEquals(2, memberCount, "2 thành viên còn lại là member");

        for (ShiftAssignment a : saved) {
            assertEquals(AssignmentStatus.CONFIRMED, a.getStatus());
            assertEquals(AssignmentSource.GROUP, a.getSource());
            assertEquals(groupId, a.getGroupId());
            assertEquals(proposalId, a.getProposalId());
        }

        // Counters: shift confirmed += 3, remaining -= 3; event counter += 3
        assertEquals(4, task3Shift.getConfirmedWorkers());
        assertEquals(0, task3Shift.getRemainingWorkers());
        assertEquals(ShiftStatus.FULLY_STAFFED, task3Shift.getStatus());
        assertEquals(3, task3Event.getTotalConfirmedWorkers());
        verify(eventRepository).save(task3Event);

        // Payment không được tạo sớm khi nhận ca nhóm (chỉ tạo khi check-in) + proposal ACCEPTED
        verify(directPaymentService, never()).createInitialPayment(any(ShiftAssignment.class));
        assertEquals(ProposalStatus.ACCEPTED, task3Proposal.getStatus());
        verify(dispatchProposalRepository).save(task3Proposal);
    }

    @Test
    @DisplayName("T3-2 - acceptGroupProposal() - Flexible Roster: chọn subset 2/3 thành viên (>= minSize=2) thành công, tự gán Đầu mối hiện trường khi Leader không đi")
    void accept_subset_of_members_succeeds_with_field_leader_fallback() {
        setupTask3Context();
        when(shiftRepository.incrementConfirmedWorkersAtomicBy(shiftId, 2)).thenReturn(1);

        AcceptGroupProposalResponseDto result = workerGroupService.acceptGroupProposal(
                leaderUserId, groupId, proposalId, List.of(memberWorkerId, secondWorkerId));

        assertEquals(2, result.getMemberCount());
        ArgumentCaptor<ShiftAssignment> captor = ArgumentCaptor.forClass(ShiftAssignment.class);
        verify(shiftAssignmentRepository, times(2)).save(captor.capture());
        long fieldLeaderCount = captor.getAllValues().stream().filter(ShiftAssignment::getIsGroupLeader).count();
        assertEquals(1, fieldLeaderCount, "Khi Leader không đi, hệ thống phải gán đúng 1 thành viên làm Đầu mối hiện trường");
    }

    @Test
    @DisplayName("T3-2b - acceptGroupProposal() - Flexible Roster: chọn ít hơn minSize (1 < 2) → BadRequest 400")
    void accept_below_min_size_rejects_400() {
        setupTask3Context();
        BadRequestException ex = assertThrows(BadRequestException.class, () -> workerGroupService.acceptGroupProposal(
                leaderUserId, groupId, proposalId, List.of(memberWorkerId)));
        assertTrue(ex.getMessage().contains("tối thiểu"));
        verify(shiftAssignmentRepository, never()).save(any(ShiftAssignment.class));
        verify(shiftRepository, never()).incrementConfirmedWorkersAtomicBy(any(UUID.class), anyInt());
    }

    @Test
    @DisplayName("T3-3 - acceptGroupProposal() - Conflict: atomic counter trả 0 → AppException 409, không persistence gì")
    void accept_atomic_counter_rejects_409() {
        setupTask3Context();
        when(shiftRepository.incrementConfirmedWorkersAtomicBy(shiftId, 3)).thenReturn(0);

        AppException ex = assertThrows(AppException.class, () -> workerGroupService.acceptGroupProposal(
                leaderUserId, groupId, proposalId, Collections.emptyList()));
        assertEquals(org.springframework.http.HttpStatus.CONFLICT, ex.getStatus());
        verify(shiftAssignmentRepository, never()).save(any(ShiftAssignment.class));
        verify(directPaymentService, never()).createInitialPayment(any(ShiftAssignment.class));
    }

    @Test
    @DisplayName("T3-4 - acceptGroupProposal() - Hard fail: 1 member được chọn bị conflict → reject 400, 0 assignment, proposal giữ PENDING")
    void accept_one_member_conflict_rejects_all() {
        setupTask3Context();
        when(matchingDispatchService.evaluateGroupMember(eq(memberWorker), eq(task3Shift)))
                .thenReturn(new com.cani.service.WorkerShiftEligibilityService.GroupMemberEvaluationResult(
                        false, "SCHEDULE_CONFLICT", "Trùng lịch", List.of(), List.of(), 2.5));

        assertThrows(BadRequestException.class, () -> workerGroupService.acceptGroupProposal(
                leaderUserId, groupId, proposalId, List.of(leaderWorkerId, memberWorkerId)));
        assertEquals(ProposalStatus.PENDING, task3Proposal.getStatus());
        verify(shiftAssignmentRepository, never()).save(any(ShiftAssignment.class));
        verify(shiftRepository, never()).incrementConfirmedWorkersAtomicBy(any(UUID.class), anyInt());
    }

    @Test
    @DisplayName("T3-4b - acceptGroupProposal() - remaining < minSize (1 < 2) → AppException 409 Conflict")
    void accept_remaining_less_than_min_size_rejects_409() {
        setupTask3Context();
        task3Shift.setRemainingWorkers(1); // minSize = 2 > remaining (1)

        AppException ex = assertThrows(AppException.class, () -> workerGroupService.acceptGroupProposal(
                leaderUserId, groupId, proposalId, null));
        assertEquals(org.springframework.http.HttpStatus.CONFLICT, ex.getStatus());
        verify(shiftAssignmentRepository, never()).save(any(ShiftAssignment.class));
        verify(shiftRepository, never()).incrementConfirmedWorkersAtomicBy(any(UUID.class), anyInt());
    }

    @Test
    @DisplayName("T3-4c - acceptGroupProposal() - proposal EXPIRED tại thời điểm accept → set status EXPIRED trong DB + reject 400")
    void accept_expired_proposal_updates_status_to_expired_and_rejects() {
        setupTask3Context();
        task3Proposal.setExpiresAt(Instant.now().minusSeconds(10));

        assertThrows(BadRequestException.class, () -> workerGroupService.acceptGroupProposal(
                leaderUserId, groupId, proposalId, null));
        assertEquals(ProposalStatus.EXPIRED, task3Proposal.getStatus());
        verify(dispatchProposalRepository).save(task3Proposal);
        verify(shiftAssignmentRepository, never()).save(any(ShiftAssignment.class));
    }

    @Test
    @DisplayName("T3-4d - acceptGroupProposal() - Guard chống trùng active assignment cùng shift/worker → AppException 409")
    void accept_duplicate_active_assignment_rejects_409() {
        setupTask3Context();
        when(shiftRepository.incrementConfirmedWorkersAtomicBy(shiftId, 3)).thenReturn(1);
        when(shiftAssignmentRepository.existsByShift_ShiftIdAndWorker_WorkerIdAndStatusIn(eq(shiftId), eq(leaderWorkerId), any()))
                .thenReturn(true);

        AppException ex = assertThrows(AppException.class, () -> workerGroupService.acceptGroupProposal(
                leaderUserId, groupId, proposalId, null));
        assertEquals(org.springframework.http.HttpStatus.CONFLICT, ex.getStatus());
        verify(shiftAssignmentRepository, never()).save(any(ShiftAssignment.class));
    }

    @Test
    @DisplayName("T3-FINDING1-1 - acceptGroupProposal() - Flexible Roster: member mới gia nhập sau dispatch KHÔNG làm hỏng proposal")
    void accept_succeeds_when_member_joined_since_dispatch() {
        setupTask3Context();
        Worker extraWorker = Worker.builder().workerId(UUID.randomUUID()).fullName("Nguyễn Văn Mới").kycStatus(KycStatus.APPROVED).build();
        when(membershipRepository.findByWorkerGroup_GroupIdAndStatus(groupId, MembershipStatus.ACTIVE))
                .thenReturn(List.of(
                        leaderMembership(),
                        memberMembership(memberWorker),
                        memberMembership(secondWorker),
                        memberMembership(extraWorker)
                ));
        when(shiftRepository.incrementConfirmedWorkersAtomicBy(shiftId, 3)).thenReturn(1);

        AcceptGroupProposalResponseDto response = workerGroupService.acceptGroupProposal(
                leaderUserId, groupId, proposalId, null);
        assertEquals(3, response.getMemberCount());
        verify(shiftAssignmentRepository, times(3)).save(any(ShiftAssignment.class));
    }

    @Test
    @DisplayName("T3-FINDING1-2 - acceptGroupProposal() - Flexible Roster: member rời đội nhưng còn >= minSize (2) vẫn nhận ca thành công")
    void accept_succeeds_when_member_left_and_still_meets_min_size() {
        setupTask3Context();
        when(membershipRepository.findByWorkerGroup_GroupIdAndStatus(groupId, MembershipStatus.ACTIVE))
                .thenReturn(List.of(
                        leaderMembership(),
                        memberMembership(memberWorker)
                ));
        when(shiftRepository.incrementConfirmedWorkersAtomicBy(shiftId, 2)).thenReturn(1);

        AcceptGroupProposalResponseDto response = workerGroupService.acceptGroupProposal(
                leaderUserId, groupId, proposalId, null);
        assertEquals(2, response.getMemberCount());
        verify(shiftAssignmentRepository, times(2)).save(any(ShiftAssignment.class));
    }

    @Test
    @DisplayName("T3-FINDING1-3 - acceptGroupProposal() - Soft Warning: thành viên có cảnh báo vàng vẫn được Leader chọn nhận ca thành công")
    void accept_with_soft_warning_member_succeeds() {
        setupTask3Context();
        when(matchingDispatchService.evaluateGroupMember(eq(memberWorker), eq(task3Shift)))
                .thenReturn(new com.cani.service.WorkerShiftEligibilityService.GroupMemberEvaluationResult(
                        true, null, null, List.of("AVAILABILITY_WARNING"), List.of("Ngoài lịch rảnh tuần"), 3.0));
        when(shiftRepository.incrementConfirmedWorkersAtomicBy(shiftId, 3)).thenReturn(1);

        AcceptGroupProposalResponseDto response = workerGroupService.acceptGroupProposal(
                leaderUserId, groupId, proposalId, null);

        assertNotNull(response);
        assertEquals(3, response.getMemberCount());
        verify(shiftAssignmentRepository, times(3)).save(any(ShiftAssignment.class));
        assertEquals(ProposalStatus.ACCEPTED, task3Proposal.getStatus());
    }

    @Test
    @DisplayName("T3-FINDING1-4 - acceptGroupProposal() - Breakdown cũ không còn làm hỏng Flexible Roster (đánh giá live)")
    void accept_live_evaluates_even_when_breakdown_minimal() {
        setupTask3Context();
        task3Proposal.setScoreBreakdown("{\"someOtherField\": 123}");
        when(shiftRepository.incrementConfirmedWorkersAtomicBy(shiftId, 3)).thenReturn(1);

        AcceptGroupProposalResponseDto response = workerGroupService.acceptGroupProposal(
                leaderUserId, groupId, proposalId, null);
        assertEquals(3, response.getMemberCount());
    }

    @Test
    @DisplayName("T3-FINDING2 - acceptGroupProposal() - Race condition vi phạm unique index → map sang 409 Conflict")
    void accept_maps_unique_index_violation_to_409() {
        setupTask3Context();
        when(shiftRepository.incrementConfirmedWorkersAtomicBy(shiftId, 3)).thenReturn(1);
        when(shiftAssignmentRepository.save(any(ShiftAssignment.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key value violates unique constraint"));

        AppException ex = assertThrows(AppException.class, () -> workerGroupService.acceptGroupProposal(
                leaderUserId, groupId, proposalId, null));
        assertEquals(org.springframework.http.HttpStatus.CONFLICT, ex.getStatus());
        assertTrue(ex.getMessage().contains("Trùng lịch với ca khác"));
        // Đảm bảo proposal KHÔNG bị chuyển sang ACCEPTED
        assertNotEquals(ProposalStatus.ACCEPTED, task3Proposal.getStatus());
    }

    @Test
    @DisplayName("T3-5 - acceptGroupProposal() - Security: caller không phải leader → AppException 403")
    void accept_by_non_leader_rejects() {
        // memberUserId không phải leaderWorkerId của mockGroup
        when(userRepository.findById(memberUserId)).thenReturn(Optional.of(
                User.builder().userId(memberUserId).role(UserRole.WORKER).build()));
        when(workerRepository.findByUser_UserId(memberUserId)).thenReturn(Optional.of(memberWorker));
        when(workerGroupRepository.findById(groupId)).thenReturn(Optional.of(mockGroup));

        AppException ex = assertThrows(AppException.class, () -> workerGroupService.acceptGroupProposal(
                memberUserId, groupId, proposalId, List.of(memberWorkerId)));
        assertEquals(org.springframework.http.HttpStatus.FORBIDDEN, ex.getStatus());
    }

    @Test
    @DisplayName("T3-6 - rejectGroupProposal() - Normal: proposal → REJECTED + gọi dispatchForShift (re-dispatch)")
    void reject_group_proposal_marks_rejected_and_triggers_redispatch() {
        setupTask3Context();

        workerGroupService.rejectGroupProposal(leaderUserId, groupId, proposalId, "Ca trùng với đội khác");

        assertEquals(ProposalStatus.REJECTED, task3Proposal.getStatus());
        assertNotNull(task3Proposal.getRespondedAt());
        verify(dispatchProposalRepository).save(task3Proposal);
        verify(matchingDispatchService).dispatchForShift(shiftId);
    }

    @Test
    @DisplayName("T3-7 - listGroupProposals() - leader-only + lọc PENDING + EXPIRED trong 24h")
    void list_group_proposals_leader_only_pending_and_expired_24h() {
        setupTask3Context();
        // Chỉ leader là thành viên ACTIVE (override stub lenient của setup)
        when(membershipRepository.findByWorkerGroup_GroupIdAndStatus(groupId, MembershipStatus.ACTIVE))
                .thenReturn(List.of(leaderMembership()));
        when(matchingDispatchService.evaluateGroupMember(any(Worker.class), eq(task3Shift)))
                .thenReturn(new com.cani.service.WorkerShiftEligibilityService.GroupMemberEvaluationResult(
                        true, null, null, List.of(), List.of(), 2.0));

        // PENDING proposal (createdAt mới) + EXPIRED proposal (createdAt trong 24h)
        task3Proposal.setStatus(ProposalStatus.PENDING);
        task3Proposal.setCreatedAt(Instant.now());
        DispatchProposal expiredP = DispatchProposal.builder()
                .proposalId(UUID.randomUUID())
                .shift(task3Shift)
                .groupId(groupId)
                .source(AssignmentSource.GROUP)
                .status(ProposalStatus.EXPIRED)
                .matchScore(BigDecimal.valueOf(0.8))
                .createdAt(Instant.now().minus(Duration.ofHours(2)))
                .build();
        DispatchProposal oldExpiredP = DispatchProposal.builder()
                .proposalId(UUID.randomUUID())
                .shift(task3Shift)
                .groupId(groupId)
                .source(AssignmentSource.GROUP)
                .status(ProposalStatus.EXPIRED)
                .createdAt(Instant.now().minus(Duration.ofHours(48)))
                .build();
        when(dispatchProposalRepository.findByGroupIdAndStatus(groupId, ProposalStatus.PENDING))
                .thenReturn(List.of(task3Proposal));
        when(dispatchProposalRepository.findByGroupIdAndStatus(groupId, ProposalStatus.EXPIRED))
                .thenReturn(List.of(expiredP, oldExpiredP));

        List<GroupProposalResponseDto> list = workerGroupService.listGroupProposals(leaderUserId, groupId);

        // Chỉ giữ PENDING + EXPIRED ≤ 24h (bỏ oldExpiredP)
        assertEquals(2, list.size());
        assertEquals(ProposalStatus.PENDING, list.get(0).getStatus());
        assertEquals(ProposalStatus.EXPIRED, list.get(1).getStatus());

        // Non-leader → 403
        when(userRepository.findById(memberUserId)).thenReturn(Optional.of(
                User.builder().userId(memberUserId).role(UserRole.WORKER).build()));
        when(workerRepository.findByUser_UserId(memberUserId)).thenReturn(Optional.of(memberWorker));
        AppException ex = assertThrows(AppException.class,
                () -> workerGroupService.listGroupProposals(memberUserId, groupId));
        assertEquals(org.springframework.http.HttpStatus.FORBIDDEN, ex.getStatus());
    }

    // ============================= TASK 5: Transfer group leadership =============================

    @Test
    @DisplayName("T5-1 - transferLeader() - Normal: role swap (3 sources) atomic + PENDING proposals EXPIRED + FCM leader mới")
    void transfer_leader_swaps_roles_and_expires_old_proposals() {
        memberUser.setStatus(com.cani.entity.enums.UserStatus.ACTIVE);
        memberWorker.setKycStatus(KycStatus.APPROVED);
        WorkerGroupMembership newLeaderMs = WorkerGroupMembership.builder()
                .workerGroup(mockGroup)
                .worker(memberWorker)
                .roleInGroup(GroupRole.MEMBER)
                .status(MembershipStatus.ACTIVE)
                .build();
        WorkerGroupMembership oldLeaderMs = WorkerGroupMembership.builder()
                .workerGroup(mockGroup)
                .worker(leaderWorker)
                .roleInGroup(GroupRole.LEADER)
                .status(MembershipStatus.ACTIVE)
                .build();
        DispatchProposal pendingProposal = DispatchProposal.builder()
                .proposalId(UUID.randomUUID())
                .groupId(groupId)
                .source(AssignmentSource.GROUP)
                .status(ProposalStatus.PENDING)
                .build();

        when(userRepository.findById(leaderUserId)).thenReturn(Optional.of(
                User.builder().userId(leaderUserId).role(UserRole.WORKER).build()));
        when(workerRepository.findByUser_UserId(leaderUserId)).thenReturn(Optional.of(leaderWorker));
        when(workerGroupRepository.findById(groupId)).thenReturn(Optional.of(mockGroup));
        when(membershipRepository.findByWorkerGroup_GroupIdAndWorker_WorkerId(groupId, memberWorkerId))
                .thenReturn(Optional.of(newLeaderMs));
        when(membershipRepository.findByWorkerGroup_GroupIdAndWorker_WorkerId(groupId, leaderWorkerId))
                .thenReturn(Optional.of(oldLeaderMs));
        when(workerGroupRepository.save(mockGroup)).thenReturn(mockGroup);
        when(dispatchProposalRepository.findByGroupIdAndStatus(groupId, ProposalStatus.PENDING))
                .thenReturn(List.of(pendingProposal));

        workerGroupService.transferLeader(leaderUserId, groupId, memberWorkerId);

        // 3 sources of truth đổi atomic trong 1 transaction
        assertEquals(GroupRole.MEMBER, oldLeaderMs.getRoleInGroup());
        assertEquals(GroupRole.LEADER, newLeaderMs.getRoleInGroup());
        assertEquals(memberWorkerId, mockGroup.getLeaderWorkerId());
        // PENDING proposals → EXPIRED
        assertEquals(ProposalStatus.EXPIRED, pendingProposal.getStatus());
        assertNotNull(pendingProposal.getRespondedAt());
        verify(dispatchProposalRepository).saveAll(List.of(pendingProposal));
        // FCM cho user của leader mới
        verify(notificationService).createAndSend(eq(memberUserId), eq("Chuyển giao đội trưởng"), anyString(),
                eq(NotificationType.GROUP), eq("SHIFT"), isNull(), isNull());
    }

    @Test
    @DisplayName("T5-2 - transferLeader() - Abnormal: người tiếp quản không phải membership ACTIVE → 400")
    void transfer_leader_new_member_must_be_active() {
        WorkerGroupMembership pendingMs = WorkerGroupMembership.builder()
                .workerGroup(mockGroup)
                .worker(memberWorker)
                .roleInGroup(GroupRole.MEMBER)
                .status(MembershipStatus.PENDING)
                .build();

        when(userRepository.findById(leaderUserId)).thenReturn(Optional.of(
                User.builder().userId(leaderUserId).role(UserRole.WORKER).build()));
        when(workerRepository.findByUser_UserId(leaderUserId)).thenReturn(Optional.of(leaderWorker));
        when(workerGroupRepository.findById(groupId)).thenReturn(Optional.of(mockGroup));
        when(membershipRepository.findByWorkerGroup_GroupIdAndWorker_WorkerId(groupId, memberWorkerId))
                .thenReturn(Optional.of(pendingMs));

        assertThrows(BadRequestException.class,
                () -> workerGroupService.transferLeader(leaderUserId, groupId, memberWorkerId));
        verify(membershipRepository, never()).save(any());
        verify(workerGroupRepository, never()).save(any(WorkerGroup.class));
    }

    @Test
    @DisplayName("T5-3 - transferLeader() - Security: caller là MEMBER (không ADMIN) → 403")
    void transfer_leader_by_non_leader_rejects() {
        when(userRepository.findById(memberUserId)).thenReturn(Optional.of(
                User.builder().userId(memberUserId).role(UserRole.WORKER).build()));
        when(workerRepository.findByUser_UserId(memberUserId)).thenReturn(Optional.of(memberWorker));
        when(workerGroupRepository.findById(groupId)).thenReturn(Optional.of(mockGroup));

        AppException ex = assertThrows(AppException.class,
                () -> workerGroupService.transferLeader(memberUserId, groupId, memberWorkerId));
        assertEquals(org.springframework.http.HttpStatus.FORBIDDEN, ex.getStatus());
        verify(membershipRepository, never()).save(any());
    }

    @Test
    @DisplayName("T5-4 - transferLeader() - Abnormal: newLeader == leader hiện tại → 400")
    void transfer_leader_to_self_or_current_leader_rejects() {
        when(userRepository.findById(leaderUserId)).thenReturn(Optional.of(
                User.builder().userId(leaderUserId).role(UserRole.WORKER).build()));
        when(workerRepository.findByUser_UserId(leaderUserId)).thenReturn(Optional.of(leaderWorker));
        when(workerGroupRepository.findById(groupId)).thenReturn(Optional.of(mockGroup));

        assertThrows(BadRequestException.class,
                () -> workerGroupService.transferLeader(leaderUserId, groupId, leaderWorkerId));
        verify(membershipRepository, never()).save(any());
    }

    // ============================= Self-service Join by Invite Code Tests =============================

    @Test
    @DisplayName("CODE001 - joinByCode() - Normal: Worker nhập mã hợp lệ → gia nhập thành công, ACTIVE")
    void joinByCode_Success() {
        String code = "CAN-7X9K";
        JoinGroupByCodeRequestDto req = JoinGroupByCodeRequestDto.builder().inviteCode(code).build();

        Worker newWorker = Worker.builder()
                .workerId(UUID.randomUUID())
                .fullName("Thành Viên Mới")
                .user(User.builder().userId(UUID.randomUUID()).build())
                .build();

        when(workerGroupRepository.findByInviteCodeIgnoreCase(code)).thenReturn(Optional.of(mockGroup));
        when(workerGroupRepository.findById(groupId)).thenReturn(Optional.of(mockGroup));
        when(workerRepository.findByUser_UserId(memberUserId)).thenReturn(Optional.of(newWorker));
        when(membershipRepository.findByWorkerGroup_GroupIdAndWorker_WorkerId(groupId, newWorker.getWorkerId()))
                .thenReturn(Optional.empty());
        when(membershipRepository.countByWorkerGroup_GroupIdAndStatus(groupId, MembershipStatus.ACTIVE))
                .thenReturn(2);
        when(membershipRepository.findByWorkerGroup_GroupIdAndStatus(groupId, MembershipStatus.ACTIVE))
                .thenReturn(List.of(
                        WorkerGroupMembership.builder().workerGroup(mockGroup).worker(leaderWorker).status(MembershipStatus.ACTIVE).build(),
                        WorkerGroupMembership.builder().workerGroup(mockGroup).worker(memberWorker).status(MembershipStatus.ACTIVE).build(),
                        WorkerGroupMembership.builder().workerGroup(mockGroup).worker(newWorker).status(MembershipStatus.ACTIVE).build()
                ));

        WorkerGroupResponseDto result = workerGroupService.joinByCode(memberUserId, req);

        assertNotNull(result);
        assertEquals(3, result.getMemberCount());
        verify(membershipRepository).save(any(WorkerGroupMembership.class));
        verify(workerGroupRepository).save(mockGroup);
    }

    @Test
    @DisplayName("CODE002 - joinByCode() - Abnormal: Mã không tồn tại → 404 ResourceNotFound")
    void joinByCode_NotFound() {
        JoinGroupByCodeRequestDto req = JoinGroupByCodeRequestDto.builder().inviteCode("CAN-XXXX").build();
        when(workerGroupRepository.findByInviteCodeIgnoreCase("CAN-XXXX")).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> workerGroupService.joinByCode(memberUserId, req));
    }

    @Test
    @DisplayName("CODE003 - joinByCode() - Abnormal: Worker đã là thành viên ACTIVE → 400 BadRequest")
    void joinByCode_AlreadyActiveMember_ThrowsBadRequest() {
        String code = "CAN-7X9K";
        JoinGroupByCodeRequestDto req = JoinGroupByCodeRequestDto.builder().inviteCode(code).build();

        WorkerGroupMembership activeMembership = WorkerGroupMembership.builder()
                .workerGroup(mockGroup)
                .worker(memberWorker)
                .status(MembershipStatus.ACTIVE)
                .roleInGroup(GroupRole.MEMBER)
                .build();

        when(workerGroupRepository.findByInviteCodeIgnoreCase(code)).thenReturn(Optional.of(mockGroup));
        when(workerRepository.findByUser_UserId(memberUserId)).thenReturn(Optional.of(memberWorker));
        when(membershipRepository.findByWorkerGroup_GroupIdAndWorker_WorkerId(groupId, memberWorkerId))
                .thenReturn(Optional.of(activeMembership));

        assertThrows(BadRequestException.class, () -> workerGroupService.joinByCode(memberUserId, req));
    }

    @Test
    @DisplayName("F2 - recalculateGroupMetrics: Nhóm chưa ai có rating -> avgRating là 0.00 (unrated, Matching sẽ dùng neutral 3.5)")
    void recalculateGroupMetrics_noRatedMembers_defaultsToZero() {
        Worker unratedWorker = Worker.builder()
                .workerId(UUID.randomUUID())
                .fullName("Thợ Mới")
                .ratingAvg(null)
                .reliabilityScore(90)
                .build();
        WorkerGroupMembership m = WorkerGroupMembership.builder()
                .workerGroup(mockGroup)
                .worker(unratedWorker)
                .status(MembershipStatus.ACTIVE)
                .build();

        when(workerRepository.findByUser_UserId(leaderUserId)).thenReturn(Optional.of(leaderWorker));
        when(workerGroupRepository.findById(groupId)).thenReturn(Optional.of(mockGroup));
        when(membershipRepository.findByWorkerGroup_GroupIdAndWorker_WorkerId(groupId, memberWorkerId))
                .thenReturn(Optional.of(WorkerGroupMembership.builder().status(MembershipStatus.ACTIVE).build()));
        when(membershipRepository.findByWorkerGroup_GroupIdAndStatus(groupId, MembershipStatus.ACTIVE))
                .thenReturn(List.of(m));
        when(membershipRepository.countByWorkerGroup_GroupIdAndStatus(groupId, MembershipStatus.ACTIVE))
                .thenReturn(1);

        workerGroupService.removeMember(leaderUserId, groupId, memberWorkerId);

        ArgumentCaptor<WorkerGroup> groupCaptor = ArgumentCaptor.forClass(WorkerGroup.class);
        verify(workerGroupRepository).save(groupCaptor.capture());
        WorkerGroup saved = groupCaptor.getValue();
        assertEquals(0, BigDecimal.ZERO.compareTo(saved.getAvgRating()));
    }

    @Test
    @DisplayName("F4-A - removeMember: Khi thành viên cuối cùng rời nhóm (activeCount = 0) -> auto-dissolve (isActive = false)")
    void remove_last_active_member_auto_deactivates_group() {
        mockGroup.setIsActive(true);
        when(workerRepository.findByUser_UserId(leaderUserId)).thenReturn(Optional.of(leaderWorker));
        when(workerGroupRepository.findById(groupId)).thenReturn(Optional.of(mockGroup));
        when(membershipRepository.findByWorkerGroup_GroupIdAndWorker_WorkerId(groupId, memberWorkerId))
                .thenReturn(Optional.of(WorkerGroupMembership.builder().status(MembershipStatus.ACTIVE).build()));
        // Sau khi remove, số activeCount = 0
        when(membershipRepository.countByWorkerGroup_GroupIdAndStatus(groupId, MembershipStatus.ACTIVE))
                .thenReturn(0);
        when(membershipRepository.findByWorkerGroup_GroupIdAndStatus(groupId, MembershipStatus.ACTIVE))
                .thenReturn(Collections.emptyList());

        workerGroupService.removeMember(leaderUserId, groupId, memberWorkerId);

        assertFalse(mockGroup.getIsActive());
        verify(workerGroupRepository, atLeastOnce()).save(mockGroup);
    }

    @Test
    @DisplayName("F4-B - dissolveGroup: Leader chủ động giải tán -> proposal PENDING chuyển EXPIRED, group isActive=false, FCM leader")
    void dissolve_group_expires_pending_proposals_and_deactivates() {
        mockGroup.setIsActive(true);
        when(userRepository.findById(leaderUserId)).thenReturn(Optional.of(leaderUser));
        when(workerRepository.findByUser_UserId(leaderUserId)).thenReturn(Optional.of(leaderWorker));
        when(workerGroupRepository.findById(groupId)).thenReturn(Optional.of(mockGroup));
        when(workerRepository.findById(leaderWorkerId)).thenReturn(Optional.of(leaderWorker));

        DispatchProposal p1 = DispatchProposal.builder()
                .proposalId(UUID.randomUUID())
                .groupId(groupId)
                .status(ProposalStatus.PENDING)
                .build();
        DispatchProposal p2 = DispatchProposal.builder()
                .proposalId(UUID.randomUUID())
                .groupId(groupId)
                .status(ProposalStatus.PENDING)
                .build();
        when(dispatchProposalRepository.findByGroupIdAndStatus(groupId, ProposalStatus.PENDING))
                .thenReturn(List.of(p1, p2));

        workerGroupService.dissolveGroup(leaderUserId, groupId);

        assertFalse(mockGroup.getIsActive());
        assertEquals(0, mockGroup.getMemberCount());
        assertNull(mockGroup.getInviteCode());
        assertEquals(ProposalStatus.EXPIRED, p1.getStatus());
        assertEquals(ProposalStatus.EXPIRED, p2.getStatus());
        verify(dispatchProposalRepository).saveAll(List.of(p1, p2));
        verify(workerGroupRepository).save(mockGroup);
        verify(notificationService).sendNotification(
                eq(leaderUser),
                contains("giải tán"),
                anyString(),
                eq(NotificationType.SYSTEM),
                eq("GROUP_DISSOLVED"),
                eq(groupId)
        );
    }

    @Test
    @DisplayName("F4-B2 - dissolveGroup: Đóng toàn bộ membership ACTIVE/PENDING sang REMOVED và thông báo đúng referenceType WORKER_GROUP")
    void dissolve_group_marks_memberships_removed_and_notifies_members() {
        mockGroup.setIsActive(true);
        mockGroup.setMemberCount(2);
        mockGroup.setInviteCode("CAN-9999");

        WorkerGroupMembership leaderMs = WorkerGroupMembership.builder()
                .workerGroup(mockGroup).worker(leaderWorker)
                .roleInGroup(GroupRole.LEADER).status(MembershipStatus.ACTIVE).build();
        WorkerGroupMembership memberMs = WorkerGroupMembership.builder()
                .workerGroup(mockGroup).worker(memberWorker)
                .roleInGroup(GroupRole.MEMBER).status(MembershipStatus.ACTIVE).build();
        WorkerGroupMembership pendingMs = WorkerGroupMembership.builder()
                .workerGroup(mockGroup).worker(Worker.builder().workerId(UUID.randomUUID()).build())
                .roleInGroup(GroupRole.MEMBER).status(MembershipStatus.PENDING).build();

        when(userRepository.findById(leaderUserId)).thenReturn(Optional.of(leaderUser));
        when(workerRepository.findByUser_UserId(leaderUserId)).thenReturn(Optional.of(leaderWorker));
        when(workerGroupRepository.findById(groupId)).thenReturn(Optional.of(mockGroup));
        when(dispatchProposalRepository.findByGroupIdAndStatus(groupId, ProposalStatus.PENDING))
                .thenReturn(List.of());
        when(membershipRepository.findByWorkerGroup_GroupIdAndStatus(groupId, MembershipStatus.ACTIVE))
                .thenReturn(List.of(leaderMs, memberMs));
        when(membershipRepository.findByWorkerGroup_GroupIdAndStatus(groupId, MembershipStatus.PENDING))
                .thenReturn(List.of(pendingMs));

        workerGroupService.dissolveGroup(leaderUserId, groupId);

        assertFalse(mockGroup.getIsActive());
        assertEquals(0, mockGroup.getMemberCount());
        assertNull(mockGroup.getInviteCode());
        assertEquals(MembershipStatus.REMOVED, leaderMs.getStatus());
        assertEquals(MembershipStatus.REMOVED, memberMs.getStatus());
        assertEquals(MembershipStatus.REMOVED, pendingMs.getStatus());
        verify(membershipRepository).saveAll(argThat(list -> {
            int count = 0;
            for (WorkerGroupMembership m : list) {
                count++;
                assertEquals(MembershipStatus.REMOVED, m.getStatus());
            }
            return count == 3;
        }));
        verify(notificationService).createAndSend(
                eq(leaderUserId), contains("giải tán"), anyString(),
                eq(NotificationType.GROUP), eq("WORKER_GROUP"), eq(groupId), isNull());
        verify(notificationService).createAndSend(
                eq(memberUserId), contains("giải tán"), anyString(),
                eq(NotificationType.GROUP), eq("WORKER_GROUP"), eq(groupId), isNull());
    }

    @Test
    @DisplayName("F4-C - getMyGroups & getMyPendingInvites: Bỏ qua các nhóm đã giải tán (isActive = false)")
    void getMyGroups_and_pendingInvites_filter_inactive_groups() {
        WorkerGroup inactiveGroup = WorkerGroup.builder()
                .groupId(UUID.randomUUID())
                .name("Nhóm cũ đã giải tán")
                .leaderWorkerId(leaderWorkerId)
                .isActive(false)
                .build();

        WorkerGroupMembership activeMsActiveGroup = WorkerGroupMembership.builder()
                .workerGroup(mockGroup).worker(leaderWorker).status(MembershipStatus.ACTIVE).build();
        WorkerGroupMembership activeMsInactiveGroup = WorkerGroupMembership.builder()
                .workerGroup(inactiveGroup).worker(leaderWorker).status(MembershipStatus.ACTIVE).build();
        WorkerGroupMembership pendingMsInactiveGroup = WorkerGroupMembership.builder()
                .workerGroup(inactiveGroup).worker(leaderWorker).status(MembershipStatus.PENDING).build();

        when(workerRepository.findByUser_UserId(leaderUserId)).thenReturn(Optional.of(leaderWorker));
        when(membershipRepository.findByWorker_WorkerIdAndStatus(leaderWorkerId, MembershipStatus.ACTIVE))
                .thenReturn(List.of(activeMsActiveGroup, activeMsInactiveGroup));
        when(membershipRepository.findByWorker_WorkerIdAndStatus(leaderWorkerId, MembershipStatus.PENDING))
                .thenReturn(List.of(pendingMsInactiveGroup));

        List<WorkerGroupResponseDto> myGroups = workerGroupService.getMyGroups(leaderUserId);
        List<WorkerGroupResponseDto> myInvites = workerGroupService.getMyPendingInvites(leaderUserId);

        assertEquals(1, myGroups.size());
        assertEquals(groupId, myGroups.get(0).getGroupId());
        assertTrue(myInvites.isEmpty());
    }

    @Test
    @DisplayName("F4-B - dissolveGroup: Người gọi không phải leader/admin -> 403 Forbidden")
    void dissolve_by_non_leader_rejects() {
        mockGroup.setIsActive(true);
        when(userRepository.findById(memberUserId)).thenReturn(Optional.of(memberUser));
        when(workerRepository.findByUser_UserId(memberUserId)).thenReturn(Optional.of(memberWorker));
        when(workerGroupRepository.findById(groupId)).thenReturn(Optional.of(mockGroup));

        AppException ex = assertThrows(AppException.class, () ->
                workerGroupService.dissolveGroup(memberUserId, groupId));
        assertEquals(org.springframework.http.HttpStatus.FORBIDDEN, ex.getStatus());
        verify(workerGroupRepository, never()).save(any());
    }

    @Test
    @DisplayName("F4-B - dissolveGroup: Nhóm đã ngừng hoạt động -> 400 BadRequest")
    void dissolve_already_inactive_400() {
        mockGroup.setIsActive(false);
        when(userRepository.findById(leaderUserId)).thenReturn(Optional.of(leaderUser));
        when(workerRepository.findByUser_UserId(leaderUserId)).thenReturn(Optional.of(leaderWorker));
        when(workerGroupRepository.findById(groupId)).thenReturn(Optional.of(mockGroup));

        BadRequestException ex = assertThrows(BadRequestException.class, () ->
                workerGroupService.dissolveGroup(leaderUserId, groupId));
        assertTrue(ex.getMessage().contains("Nhóm đã ngừng hoạt động"));
        verify(dispatchProposalRepository, never()).saveAll(anyList());
    }

    // ============================= PHASE 2: In-Group Substitution & Group Emergency Direct Apply =============================

    @Test
    @DisplayName("P2-SUB-1 - substituteGroupMember() - Normal: Leader cử thành viên dự bị thế chỗ atomic 1 slot thành công")
    void substituteGroupMember_Success() {
        setupTask3Context();
        task3Shift.setRemainingWorkers(1);
        task3Shift.setEmergency(true);
        task3Shift.setEmergencyBonus(BigDecimal.valueOf(50000));

        ShiftAssignment cancelledGroupAssign = ShiftAssignment.builder()
                .assignmentId(UUID.randomUUID())
                .shift(task3Shift)
                .worker(memberWorker)
                .groupId(groupId)
                .status(AssignmentStatus.CANCELLED)
                .build();

        when(shiftRepository.findById(shiftId)).thenReturn(Optional.of(task3Shift));
        when(shiftAssignmentRepository.findByGroupId(groupId)).thenReturn(List.of(cancelledGroupAssign));
        when(membershipRepository.findByWorkerGroup_GroupIdAndWorker_WorkerId(groupId, secondWorkerId))
                .thenReturn(Optional.of(memberMembership(secondWorker)));
        when(shiftAssignmentRepository.existsByShift_ShiftIdAndWorker_WorkerIdAndStatusIn(
                eq(shiftId), eq(secondWorkerId), anyList())).thenReturn(false);
        when(shiftRepository.incrementConfirmedWorkersAtomic(shiftId)).thenReturn(1);

        AcceptGroupProposalResponseDto res = workerGroupService.substituteGroupMember(
                leaderUserId,
                groupId,
                shiftId,
                com.cani.dto.group.SubstituteGroupMemberRequestDto.builder()
                        .replacementWorkerId(secondWorkerId)
                        .replacedAssignmentId(cancelledGroupAssign.getAssignmentId())
                        .build());

        assertEquals(1, res.getMemberCount());
        assertEquals(1, res.getAssignmentIds().size());
        verify(directPaymentService, never()).createInitialPayment(any(ShiftAssignment.class));
        verify(matchingDispatchService).expireUnsatisfiableGroupProposals(eq(shiftId), eq(0));
    }

    @Test
    @DisplayName("P2-SUB-2 - substituteGroupMember() - Race condition: slot đã bị Emergency ngoài lấp trước -> 409 Conflict")
    void substituteGroupMember_SlotAlreadyTaken_Throws409() {
        setupTask3Context();
        ShiftAssignment groupAssign = ShiftAssignment.builder()
                .assignmentId(UUID.randomUUID())
                .shift(task3Shift)
                .worker(memberWorker)
                .groupId(groupId)
                .status(AssignmentStatus.NO_SHOW)
                .build();

        when(shiftRepository.findById(shiftId)).thenReturn(Optional.of(task3Shift));
        when(shiftAssignmentRepository.findByGroupId(groupId)).thenReturn(List.of(groupAssign));
        when(membershipRepository.findByWorkerGroup_GroupIdAndWorker_WorkerId(groupId, secondWorkerId))
                .thenReturn(Optional.of(memberMembership(secondWorker)));
        when(shiftAssignmentRepository.existsByShift_ShiftIdAndWorker_WorkerIdAndStatusIn(
                eq(shiftId), eq(secondWorkerId), anyList())).thenReturn(false);
        when(shiftRepository.incrementConfirmedWorkersAtomic(shiftId)).thenReturn(0);

        AppException ex = assertThrows(AppException.class, () -> workerGroupService.substituteGroupMember(
                leaderUserId,
                groupId,
                shiftId,
                com.cani.dto.group.SubstituteGroupMemberRequestDto.builder()
                        .replacementWorkerId(secondWorkerId)
                        .build()));
        assertEquals(org.springframework.http.HttpStatus.CONFLICT, ex.getStatus());
        verify(shiftAssignmentRepository, never()).save(any());
    }

    @Test
    @DisplayName("P2-EMG-1 - emergencyApplyForGroup() - Normal: Leader ứng tuyển ca khẩn cấp bằng 2 thành viên thành công + nhận emergencyBonus")
    void emergencyApplyForGroup_Success() {
        setupTask3Context();
        task3Shift.setEmergency(true);
        task3Shift.setEmergencyBonus(BigDecimal.valueOf(30000));
        when(shiftRepository.findById(shiftId)).thenReturn(Optional.of(task3Shift));
        when(shiftRepository.incrementConfirmedWorkersAtomicBy(shiftId, 2)).thenReturn(1);

        AcceptGroupProposalResponseDto res = workerGroupService.emergencyApplyForGroup(
                leaderUserId, groupId, shiftId, List.of(leaderWorkerId, memberWorkerId), null);

        assertEquals(2, res.getMemberCount());
        ArgumentCaptor<ShiftAssignment> captor = ArgumentCaptor.forClass(ShiftAssignment.class);
        verify(shiftAssignmentRepository, times(2)).save(captor.capture());
        for (ShiftAssignment sa : captor.getAllValues()) {
            assertEquals(AssignmentSource.GROUP, sa.getSource());
            assertEquals(0, BigDecimal.valueOf(30000).compareTo(sa.getEmergencyBonus()));
        }
    }

    @Test
    @DisplayName("P2-EMG-2 - emergencyApplyForGroup() - Abnormal: Ca chưa bật emergency -> 400 BadRequest")
    void emergencyApplyForGroup_NotEmergency_Throws400() {
        setupTask3Context();
        task3Shift.setEmergency(false);
        when(shiftRepository.findById(shiftId)).thenReturn(Optional.of(task3Shift));

        assertThrows(BadRequestException.class, () -> workerGroupService.emergencyApplyForGroup(
                leaderUserId, groupId, shiftId, List.of(leaderWorkerId, memberWorkerId), null));
        verify(shiftRepository, never()).incrementConfirmedWorkersAtomicBy(any(), anyInt());
    }
}
