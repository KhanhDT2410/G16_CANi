package com.cani.service.worker;

import com.cani.service.*;

import com.cani.dto.worker.*;
import com.cani.entity.*;
import com.cani.entity.enums.*;
import com.cani.exception.BadRequestException;
import com.cani.exception.ResourceNotFoundException;
import com.cani.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WorkerJobServiceTest {

    @Mock
    private WorkerRepository workerRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private ShiftRepository shiftRepository;

    @Mock
    private ShiftAssignmentRepository shiftAssignmentRepository;

    @Mock
    private DispatchProposalRepository dispatchProposalRepository;

    @Mock
    private EventRepository eventRepository;

    @Mock
    private MatchingDispatchService matchingDispatchService;

    @Mock
    private DirectPaymentService directPaymentService;

    @Mock
    private AttendanceLogRepository attendanceLogRepository;

    @Mock
    private WorkerAvailabilityRepository workerAvailabilityRepository;

    @Mock
    private ReviewRepository reviewRepository;

    @Mock
    private ProposalStatusUpdater proposalStatusUpdater;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private WorkerGroupMembershipRepository workerGroupMembershipRepository;

    @Mock
    private ReliabilityLogRepository reliabilityLogRepository;

    @Mock
    private BlockListService blockListService;

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper()
            .registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule())
            .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    @InjectMocks
    private WorkerJobService workerJobService;

    private UUID userId;
    private User workerUser;
    private Worker worker;
    private Event mockEvent;
    private Shift activeShift;
    private DispatchProposal pendingProposal;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();

        workerUser = User.builder()
                .userId(userId)
                .role(UserRole.WORKER)
                .status(UserStatus.ACTIVE)
                .build();

        worker = Worker.builder()
                .workerId(UUID.randomUUID())
                .user(workerUser)
                .fullName("Lê Văn Worker")
                .kycStatus(KycStatus.APPROVED)
                .isOnline(true)
                .reliabilityScore(90)
                .totalShiftsCompleted(5)
                .ratingAvg(BigDecimal.valueOf(4.8))
                .build();

        User eoUser = User.builder().userId(UUID.randomUUID()).role(UserRole.EVENT_ORGANIZER).build();
        EventOrganizer eo = EventOrganizer.builder().eoId(UUID.randomUUID()).user(eoUser).build();

        mockEvent = Event.builder()
                .eventId(UUID.randomUUID())
                .eventOrganizer(eo)
                .name("Sự kiện CANi Tech Expo")
                .venueAddress("77 Võ Văn Tần, Q3, TP.HCM")
                .venueLat(10.7769)
                .venueLng(106.7009)
                .status(com.cani.entity.enums.EventStatus.ACTIVE)
                .totalConfirmedWorkers(2)
                .build();

        activeShift = Shift.builder()
                .shiftId(UUID.randomUUID())
                .event(mockEvent)
                .jobType("Bảo vệ sự kiện")
                .description("Hỗ trợ điều phối an ninh vòng ngoài")
                .locationAddress("77 Võ Văn Tần, Q3")
                .locationLat(10.7769)
                .locationLng(106.7009)
                .startTime(Instant.now().plus(24, ChronoUnit.HOURS))
                .endTime(Instant.now().plus(28, ChronoUnit.HOURS))
                .requiredWorkers(4)
                .confirmedWorkers(1)
                .remainingWorkers(3)
                .hourlyWage(BigDecimal.valueOf(35000))
                .allowance(BigDecimal.valueOf(10000))
                .status(ShiftStatus.ACTIVE)
                .emergency(true)
                .checklist("[\"Có mặt trước 15 phút\", \"Đồng phục chỉn chu\"]")
                .build();

        pendingProposal = DispatchProposal.builder()
                .proposalId(UUID.randomUUID())
                .shift(activeShift)
                .worker(worker)
                .matchScore(BigDecimal.valueOf(88.5))
                .status(ProposalStatus.PENDING)
                .expiresAt(Instant.now().plus(2, ChronoUnit.HOURS))
                .build();

        lenient().when(paymentRepository.findByAssignmentId(any())).thenReturn(Optional.of(
                Payment.builder()
                        .status(PaymentStatus.CONFIRMED_FULL)
                        .workerConfirmStatus("RECEIVED_FULL")
                        .declaredAmount(BigDecimal.valueOf(150000))
                        .build()
        ));

        org.springframework.test.util.ReflectionTestUtils.setField(workerJobService, "workerGroupMembershipRepository", workerGroupMembershipRepository);
        org.springframework.test.util.ReflectionTestUtils.setField(workerJobService, "reliabilityLogRepository", reliabilityLogRepository);
        org.springframework.test.util.ReflectionTestUtils.setField(workerJobService, "blockListService", blockListService);
    }

    // =========================================================================
    // 1. setOnlineStatus() - UTC001 to UTC003
    // =========================================================================
    @Test
    @DisplayName("UTC001 - setOnlineStatus() - Normal: Cập nhật online và tọa độ GPS thành công")
    void setOnlineStatus_Success_UpdatesOnlineAndGps() {
        WorkerOnlineStatusRequestDto dto = WorkerOnlineStatusRequestDto.builder()
                .isOnline(true).currentLat(10.7769).currentLng(106.7009).build();
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(workerRepository.save(any(Worker.class))).thenAnswer(i -> i.getArgument(0));

        Worker result = workerJobService.setOnlineStatus(userId, dto);

        assertThat(result.getIsOnline()).isTrue();
        assertThat(result.getBaseLat()).isEqualTo(10.7769);
        assertThat(result.getBaseLng()).isEqualTo(106.7009);
        verify(workerRepository).save(worker);
    }

    @Test
    @DisplayName("UTC001b - setOnlineStatus() - Protection: Không ghi đè tọa độ Preferences đã lưu khi bật Online từ vị trí khác")
    void setOnlineStatus_DoesNotOverwriteSavedPreferencesCoordinates() {
        worker.setBaseAddress("Huyện Đông Anh, Hà Nội");
        worker.setBaseLat(21.1389);
        worker.setBaseLng(105.8473);
        WorkerOnlineStatusRequestDto dto = WorkerOnlineStatusRequestDto.builder()
                .isOnline(true).currentLat(10.7769).currentLng(106.7009).build();
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(workerRepository.save(any(Worker.class))).thenAnswer(i -> i.getArgument(0));

        Worker result = workerJobService.setOnlineStatus(userId, dto);

        assertThat(result.getIsOnline()).isTrue();
        assertThat(result.getBaseLat()).isEqualTo(21.1389);
        assertThat(result.getBaseLng()).isEqualTo(105.8473);
    }

    @Test
    @DisplayName("UTC002 - setOnlineStatus() - Abnormal: Không tìm thấy Worker ném ResourceNotFoundException")
    void setOnlineStatus_Abnormal_WorkerNotFoundThrowsResourceNotFoundException() {
        WorkerOnlineStatusRequestDto dto = WorkerOnlineStatusRequestDto.builder().isOnline(true).build();
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> workerJobService.setOnlineStatus(userId, dto))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Không tìm thấy thông tin Nhân sự");
    }

    @Test
    @DisplayName("UTC003 - setOnlineStatus() - Boundary: Tọa độ GPS null chỉ cập nhật trạng thái isOnline")
    void setOnlineStatus_Boundary_NullGpsCoordinatesKeepsBaseCoordinates() {
        worker.setBaseLat(10.5);
        worker.setBaseLng(106.5);
        WorkerOnlineStatusRequestDto dto = WorkerOnlineStatusRequestDto.builder()
                .isOnline(false).currentLat(null).currentLng(null).build();
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(workerRepository.save(any(Worker.class))).thenAnswer(i -> i.getArgument(0));

        Worker result = workerJobService.setOnlineStatus(userId, dto);

        assertThat(result.getIsOnline()).isFalse();
        assertThat(result.getBaseLat()).isEqualTo(10.5);
        assertThat(result.getBaseLng()).isEqualTo(106.5);
    }

    @Test
    @DisplayName("UTC003b - setOnlineStatus() - Abnormal: Worker chưa eKYC (kycStatus=PENDING) không được bật tìm việc")
    void setOnlineStatus_Abnormal_UnverifiedEkycThrowsBadRequestException() {
        worker.setKycStatus(KycStatus.PENDING);
        WorkerOnlineStatusRequestDto dto = WorkerOnlineStatusRequestDto.builder()
                .isOnline(true).currentLat(10.7769).currentLng(106.7009).build();
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));

        assertThatThrownBy(() -> workerJobService.setOnlineStatus(userId, dto))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("chưa hoàn tất xác thực danh tính");
    }

    // =========================================================================
    // 2. getMyProposals() - UTC004 to UTC006
    // =========================================================================
    @Test
    @DisplayName("UTC004 - getMyProposals() - Normal: Lấy danh sách đề xuất việc làm đang chờ hợp lệ")
    void getMyProposals_Success_ReturnsPendingUnexpiredProposals() {
        mockEvent.setImageUrl("/api/v1/eo/events/images/tech-expo.jpg");
        activeShift.setLocationLat(10.785);
        activeShift.setLocationLng(106.71);
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(dispatchProposalRepository.findByWorker_WorkerIdAndStatusOrderByCreatedAtDesc(worker.getWorkerId(), ProposalStatus.PENDING))
                .thenReturn(List.of(pendingProposal));

        List<JobProposalResponseDto> result = workerJobService.getMyProposals(userId);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getProposalId()).isEqualTo(pendingProposal.getProposalId());
        assertThat(result.get(0).getJobType()).isEqualTo("Bảo vệ sự kiện");
        assertThat(result.get(0).getImageUrl()).isEqualTo(mockEvent.getImageUrl());
        assertThat(result.get(0).getVenueLat()).isEqualTo(10.785);
        assertThat(result.get(0).getVenueLng()).isEqualTo(106.71);
    }

    @Test
    void getMyProposals_WhenShiftCoordinatesAreIncomplete_UsesEventCoordinates() {
        activeShift.setLocationLat(10.785);
        activeShift.setLocationLng(null);
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(dispatchProposalRepository.findByWorker_WorkerIdAndStatusOrderByCreatedAtDesc(worker.getWorkerId(), ProposalStatus.PENDING))
                .thenReturn(List.of(pendingProposal));

        List<JobProposalResponseDto> result = workerJobService.getMyProposals(userId);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getVenueLat()).isEqualTo(mockEvent.getVenueLat());
        assertThat(result.get(0).getVenueLng()).isEqualTo(mockEvent.getVenueLng());
    }

    @Test
    @DisplayName("UTC005 - getMyProposals() - Abnormal: Worker không tồn tại ném ResourceNotFoundException")
    void getMyProposals_Abnormal_WorkerNotFoundThrowsResourceNotFoundException() {
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> workerJobService.getMyProposals(userId))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("UTC006 - getMyProposals() - Boundary: Đề xuất đã hết hạn (expiresAt < now) bị lọc bỏ")
    void getMyProposals_Boundary_ExpiredProposalsFilteredOut() {
        pendingProposal.setExpiresAt(Instant.now().minus(10, ChronoUnit.MINUTES));
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(dispatchProposalRepository.findByWorker_WorkerIdAndStatusOrderByCreatedAtDesc(worker.getWorkerId(), ProposalStatus.PENDING))
                .thenReturn(List.of(pendingProposal));

        List<JobProposalResponseDto> result = workerJobService.getMyProposals(userId);

        assertThat(result).isEmpty();
    }

    @Test
    @DisplayName("UTC006b - getMyProposals() - Offline (isOnline=false) ẩn toàn bộ lời mời làm việc")
    void getMyProposals_WhenOffline_ReturnsEmptyList() {
        worker.setIsOnline(false);
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));

        List<JobProposalResponseDto> result = workerJobService.getMyProposals(userId);

        assertThat(result).isEmpty();
        verify(dispatchProposalRepository, never()).findByWorker_WorkerIdAndStatusOrderByCreatedAtDesc(any(), any());
    }

    @Test
    @DisplayName("UTC006c - getMyProposals() - Lọc bỏ đề xuất đã gửi trước đó nếu lịch rảnh mới không còn khớp")
    void getMyProposals_WhenAvailabilityChangedToMondayOnly_FiltersOutWednesdayProposal() {
        java.time.ZoneId vnZone = java.time.ZoneId.of("Asia/Ho_Chi_Minh");
        java.time.ZonedDateTime nextWednesday = java.time.ZonedDateTime.now(vnZone)
                .with(java.time.temporal.TemporalAdjusters.next(java.time.DayOfWeek.WEDNESDAY))
                .withHour(9).withMinute(0).withSecond(0).withNano(0);
        activeShift.setStartTime(nextWednesday.toInstant());
        activeShift.setEndTime(nextWednesday.plusHours(4).toInstant());

        WorkerAvailability mondayOnly = WorkerAvailability.builder()
                .worker(worker)
                .dayOfWeek(1)
                .startTime(java.time.LocalTime.of(8, 0))
                .endTime(java.time.LocalTime.of(22, 0))
                .isAvailable(true)
                .build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(workerAvailabilityRepository.findByWorker_WorkerIdOrderByDayOfWeekAscStartTimeAsc(worker.getWorkerId()))
                .thenReturn(List.of(mondayOnly));
        when(dispatchProposalRepository.findByWorker_WorkerIdAndStatusOrderByCreatedAtDesc(worker.getWorkerId(), ProposalStatus.PENDING))
                .thenReturn(List.of(pendingProposal));

        List<JobProposalResponseDto> result = workerJobService.getMyProposals(userId);

        assertThat(result).isEmpty();
    }

    @Test
    @DisplayName("UTC006d - getMyProposals() - Đánh dấu isConflicting=true với thông báo Bạn đã có ca nhận rồi khi trùng giờ")
    void getMyProposals_WhenWorkerHasOverlappingAssignment_MarksConflictingWithMessage() {
        Shift acceptedShift = Shift.builder()
                .shiftId(UUID.randomUUID())
                .event(mockEvent)
                .jobType("Pha chế đã nhận")
                .startTime(activeShift.getStartTime())
                .endTime(activeShift.getEndTime())
                .build();
        ShiftAssignment acceptedAssignment = ShiftAssignment.builder()
                .assignmentId(UUID.randomUUID())
                .worker(worker)
                .shift(acceptedShift)
                .status(AssignmentStatus.CONFIRMED)
                .build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(dispatchProposalRepository.findByWorker_WorkerIdAndStatusOrderByCreatedAtDesc(worker.getWorkerId(), ProposalStatus.PENDING))
                .thenReturn(List.of(pendingProposal));
        when(shiftAssignmentRepository.findByWorker_WorkerIdAndStatusIn(eq(worker.getWorkerId()), any()))
                .thenReturn(List.of(acceptedAssignment));

        List<JobProposalResponseDto> result = workerJobService.getMyProposals(userId);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getIsConflicting()).isTrue();
        assertThat(result.get(0).getConflictReason()).contains("Bạn đã có ca nhận rồi");
    }

    @Test
    @DisplayName("UTC026i - getNearbyShifts() - Ca trùng giờ với ca đã nhận đổi trạng thái isConflicting=true (Bạn đã có ca nhận rồi)")
    void getNearbyShifts_WhenWorkerHasOverlappingAssignment_MarksConflictingWithMessage() {
        Shift acceptedShift = Shift.builder()
                .shiftId(UUID.randomUUID())
                .event(mockEvent)
                .jobType("Lễ tân đã nhận")
                .startTime(activeShift.getStartTime())
                .endTime(activeShift.getEndTime())
                .build();
        ShiftAssignment acceptedAssignment = ShiftAssignment.builder()
                .assignmentId(UUID.randomUUID())
                .worker(worker)
                .shift(acceptedShift)
                .status(AssignmentStatus.CONFIRMED)
                .build();

        Shift conflictingOpenShift = Shift.builder()
                .shiftId(UUID.randomUUID())
                .event(mockEvent)
                .jobType("Điều phối trùng giờ")
                .locationLat(10.7769)
                .locationLng(106.7009)
                .startTime(activeShift.getStartTime())
                .endTime(activeShift.getEndTime())
                .requiredWorkers(3).confirmedWorkers(1).remainingWorkers(2)
                .hourlyWage(BigDecimal.valueOf(60000))
                .status(ShiftStatus.ACTIVE).emergency(true).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findByWorker_WorkerIdAndStatusIn(eq(worker.getWorkerId()), any()))
                .thenReturn(List.of(acceptedAssignment));
        when(shiftRepository.findNearbyCandidateShifts(any(Instant.class)))
                .thenReturn(List.of(conflictingOpenShift));

        List<NearbyShiftResponseDto> list = workerJobService.getNearbyShifts(userId, 10.7769, 106.7009, 15.0);

        assertThat(list).hasSize(1);
        assertThat(list.get(0).getShiftId()).isEqualTo(conflictingOpenShift.getShiftId());
        assertThat(list.get(0).getIsConflicting()).isTrue();
        assertThat(list.get(0).getConflictReason()).contains("Bạn đã có ca nhận rồi");
    }

    // =========================================================================
    // 3. acceptProposal() - UTC007 to UTC010
    // =========================================================================
    @Test
    @DisplayName("UTC007 - acceptProposal() - Normal: Nhận việc thành công, tạo ShiftAssignment CONFIRMED")
    void acceptProposal_Success_ConfirmsAssignmentAndAcceptsProposal() {
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(dispatchProposalRepository.findById(pendingProposal.getProposalId())).thenReturn(Optional.of(pendingProposal));
        when(shiftAssignmentRepository.findConflictingAssignments(any(), any(), any(), any())).thenReturn(List.of());
        when(shiftRepository.incrementConfirmedWorkersAtomic(activeShift.getShiftId())).thenReturn(1);
        when(shiftAssignmentRepository.save(any(ShiftAssignment.class))).thenAnswer(i -> {
            ShiftAssignment sa = i.getArgument(0);
            sa.setAssignmentId(UUID.randomUUID());
            return sa;
        });

        ShiftAssignmentResponseDto res = workerJobService.acceptProposal(userId, pendingProposal.getProposalId());

        assertThat(res.getStatus()).isEqualTo(AssignmentStatus.CONFIRMED);
        assertThat(pendingProposal.getStatus()).isEqualTo(ProposalStatus.ACCEPTED);
        verify(directPaymentService, never()).createInitialPayment(any());
        verify(eventRepository).save(mockEvent);
    }

    @Test
    @DisplayName("UTC008 - acceptProposal() - Abnormal: Đề xuất không ở trạng thái PENDING ném BadRequestException")
    void acceptProposal_Abnormal_ProposalNotPendingThrowsBadRequestException() {
        pendingProposal.setStatus(ProposalStatus.ACCEPTED);
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(dispatchProposalRepository.findById(pendingProposal.getProposalId())).thenReturn(Optional.of(pendingProposal));

        assertThatThrownBy(() -> workerJobService.acceptProposal(userId, pendingProposal.getProposalId()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("không còn khả dụng");
    }

    @Test
    @DisplayName("UTC008b - acceptProposal() - Abnormal: Worker chưa eKYC (kycStatus=PENDING) không được nhận việc")
    void acceptProposal_Abnormal_UnverifiedEkycThrowsBadRequestException() {
        worker.setKycStatus(KycStatus.PENDING);
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));

        assertThatThrownBy(() -> workerJobService.acceptProposal(userId, pendingProposal.getProposalId()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("chưa hoàn tất xác thực danh tính");
    }

    @Test
    @DisplayName("UTC009 - acceptProposal() - Abnormal: Trùng khung giờ ca làm khác ném BadRequestException")
    void acceptProposal_Abnormal_TimeConflictThrowsBadRequestException() {
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(dispatchProposalRepository.findById(pendingProposal.getProposalId())).thenReturn(Optional.of(pendingProposal));
        when(shiftAssignmentRepository.findConflictingAssignments(any(), any(), any(), any()))
                .thenReturn(List.of(ShiftAssignment.builder().assignmentId(UUID.randomUUID()).build()));

        assertThatThrownBy(() -> workerJobService.acceptProposal(userId, pendingProposal.getProposalId()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("trùng khung giờ");
    }

    @Test
    @DisplayName("UTC010 - acceptProposal() - Boundary: Tranh chấp đồng thời, ca vừa đủ người ném BadRequestException")
    void acceptProposal_Boundary_ShiftFullRejectsProposalAndThrowsBadRequestException() {
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(dispatchProposalRepository.findById(pendingProposal.getProposalId())).thenReturn(Optional.of(pendingProposal));
        when(shiftAssignmentRepository.findConflictingAssignments(any(), any(), any(), any())).thenReturn(List.of());
        when(shiftRepository.incrementConfirmedWorkersAtomic(activeShift.getShiftId())).thenReturn(0);

        assertThatThrownBy(() -> workerJobService.acceptProposal(userId, pendingProposal.getProposalId()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("vừa được người khác nhận đủ");

        verify(proposalStatusUpdater).updateStatusInNewTransaction(eq(pendingProposal.getProposalId()), eq(ProposalStatus.REJECTED));
        verify(shiftAssignmentRepository, never()).save(any());
    }


    @Test
    @DisplayName("UTC010b - acceptProposal() - Boundary: Đề xuất hết hạn gọi updateStatusInNewTransaction EXPIRED và ném BadRequestException")
    void acceptProposal_Boundary_ExpiredProposalUpdatesStatusInNewTxAndThrowsBadRequest() {
        UUID proposalId = UUID.randomUUID();
        DispatchProposal expiredProposal = DispatchProposal.builder()
                .proposalId(proposalId)
                .worker(worker)
                .shift(activeShift)
                .status(ProposalStatus.PENDING)
                .expiresAt(Instant.now().minus(1, ChronoUnit.HOURS))
                .build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(dispatchProposalRepository.findById(proposalId)).thenReturn(Optional.of(expiredProposal));

        assertThatThrownBy(() -> workerJobService.acceptProposal(userId, proposalId))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("hết hạn phản hồi");

        verify(proposalStatusUpdater).updateStatusInNewTransaction(eq(proposalId), eq(ProposalStatus.EXPIRED));
    }

    // =========================================================================
    // 4. rejectProposal() - UTC011 to UTC013
    // =========================================================================
    @Test
    @DisplayName("UTC011 - rejectProposal() - Normal: Từ chối đề xuất thành công và kích hoạt redispatch")
    void rejectProposal_Success_MarksRejectedAndTriggersRedispatch() {
        activeShift.setEmergency(false);
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(dispatchProposalRepository.findById(pendingProposal.getProposalId())).thenReturn(Optional.of(pendingProposal));

        workerJobService.rejectProposal(userId, pendingProposal.getProposalId(), "Bận việc gia đình");

        assertThat(pendingProposal.getStatus()).isEqualTo(ProposalStatus.REJECTED);
        verify(matchingDispatchService).dispatchForShift(activeShift.getShiftId());
    }

    @Test
    @DisplayName("UTC011B - rejectProposal() - Emergency: Từ chối đề xuất khẩn cấp gọi điều phối khẩn cấp hệ thống và báo EO")
    void rejectProposal_EmergencyShift_TriggersEmergencyRedispatchAndNotifiesEo() {
        activeShift.setEmergency(true);
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(dispatchProposalRepository.findById(pendingProposal.getProposalId())).thenReturn(Optional.of(pendingProposal));

        workerJobService.rejectProposal(userId, pendingProposal.getProposalId(), "Không kịp di chuyển");

        assertThat(pendingProposal.getStatus()).isEqualTo(ProposalStatus.REJECTED);
        verify(matchingDispatchService).triggerEmergencyDispatchForSystem(activeShift.getShiftId(), null);
        verify(matchingDispatchService, never()).dispatchForShift(any());
    }

    @Test
    @DisplayName("UTC012 - rejectProposal() - Abnormal: Đề xuất đã được xử lý ném BadRequestException")
    void rejectProposal_Abnormal_AlreadyAcceptedThrowsBadRequestException() {
        pendingProposal.setStatus(ProposalStatus.ACCEPTED);
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(dispatchProposalRepository.findById(pendingProposal.getProposalId())).thenReturn(Optional.of(pendingProposal));

        assertThatThrownBy(() -> workerJobService.rejectProposal(userId, pendingProposal.getProposalId(), "Bận"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("đã ở trạng thái: ACCEPTED");
    }

    @Test
    @DisplayName("UTC013 - rejectProposal() - Boundary: Lỗi redispatch được xử lý mềm không văng ngoại lệ")
    void rejectProposal_Boundary_RedispatchFailureDoesNotBreakRejection() {
        activeShift.setEmergency(false);
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(dispatchProposalRepository.findById(pendingProposal.getProposalId())).thenReturn(Optional.of(pendingProposal));
        doThrow(new RuntimeException("Redispatch service timeout")).when(matchingDispatchService).dispatchForShift(any());

        workerJobService.rejectProposal(userId, pendingProposal.getProposalId(), "Trùng lịch");

        assertThat(pendingProposal.getStatus()).isEqualTo(ProposalStatus.REJECTED);
    }

    // =========================================================================
    // 5. getMyAssignments() - UTC014 to UTC015
    // =========================================================================
    @Test
    @DisplayName("UTC014 - getMyAssignments() - Normal: Lấy danh sách ca làm việc đã nhận kèm điểm danh")
    void getMyAssignments_Success_ReturnsMappedAssignments() {
        UUID assignmentId = UUID.randomUUID();
        ShiftAssignment sa = ShiftAssignment.builder()
                .assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.CONFIRMED).build();
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findByWorker_WorkerIdOrderByCreatedAtDesc(worker.getWorkerId())).thenReturn(List.of(sa));
        when(attendanceLogRepository.findByShiftAssignment_AssignmentIdIn(any())).thenReturn(List.of());
        when(reviewRepository.findByAssignmentIdIn(any())).thenReturn(List.of(
                com.cani.entity.Review.builder()
                        .assignmentId(assignmentId)
                        .reviewerId(userId)
                        .revieweeId(UUID.randomUUID())
                        .rating(5)
                        .build()
        ));

        List<ShiftAssignmentResponseDto> list = workerJobService.getMyAssignments(userId);

        assertThat(list).hasSize(1);
        assertThat(list.get(0).getAssignmentId()).isEqualTo(assignmentId);
        assertThat(list.get(0).getAttendanceStatus()).isEqualTo("NOT_CHECKED_IN");
        assertThat(list.get(0).getHasWorkerReviewed()).isTrue();
    }

    @Test
    @DisplayName("UTC015 - getMyAssignments() - Boundary: Worker chưa nhận ca nào trả về danh sách rỗng")
    void getMyAssignments_Boundary_NoAssignmentsReturnsEmptyList() {
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findByWorker_WorkerIdOrderByCreatedAtDesc(worker.getWorkerId())).thenReturn(List.of());

        List<ShiftAssignmentResponseDto> list = workerJobService.getMyAssignments(userId);

        assertThat(list).isEmpty();
    }

    // =========================================================================
    // 6. checkinAssignment() - UTC016 to UTC019
    // =========================================================================
    private String makeValidQr(String prefix, UUID shiftId) {
        long epoch = Instant.now().getEpochSecond();
        String data = prefix + shiftId + ":" + epoch;
        String sig = com.cani.util.QrCryptoUtil.generateSignature(data);
        return data + ":" + sig;
    }

    @Test
    @DisplayName("UTC016 - checkinAssignment() - Normal: Quét mã QR hợp lệ, điểm danh đúng giờ thành công")
    void checkinAssignment_Success_OnTimeCheckin() {
        activeShift.setStartTime(Instant.now().minus(5, ChronoUnit.MINUTES));
        UUID assignmentId = UUID.randomUUID();
        ShiftAssignment sa = ShiftAssignment.builder().assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.CONFIRMED).build();
        AttendanceCheckRequestDto req = AttendanceCheckRequestDto.builder()
                .qrContent(makeValidQr("CANI_CHECKIN:", activeShift.getShiftId())).lat(10.7769).lng(106.7009).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));
        when(attendanceLogRepository.findByShiftAssignment_AssignmentId(assignmentId)).thenReturn(Optional.empty());
        when(attendanceLogRepository.save(any(AttendanceLog.class))).thenAnswer(i -> {
            AttendanceLog log = i.getArgument(0);
            log.setAttendanceId(UUID.randomUUID());
            return log;
        });

        AttendanceCheckResponseDto res = workerJobService.checkinAssignment(userId, assignmentId, req);

        assertThat(res.getAttendanceStatus()).isEqualTo(AttendanceStatus.ON_TIME);
        assertThat(res.getIsOnTime()).isTrue();
        assertThat(sa.getStatus()).isEqualTo(AssignmentStatus.CHECKED_IN);
        verify(directPaymentService).createInitialPayment(sa);
    }

    @Test
    @DisplayName("BUG-07: checkinAssignment() - UC-77 AF-01: GPS null (không bắt được tín hiệu) vẫn điểm danh thành công")
    void checkinAssignment_GpsNull_AllowedPerAf01() {
        activeShift.setStartTime(Instant.now().minus(5, ChronoUnit.MINUTES));
        UUID assignmentId = UUID.randomUUID();
        ShiftAssignment sa = ShiftAssignment.builder().assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.CONFIRMED).build();
        AttendanceCheckRequestDto req = AttendanceCheckRequestDto.builder()
                .qrContent(makeValidQr("CANI_CHECKIN:", activeShift.getShiftId())).lat(null).lng(null).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));
        when(attendanceLogRepository.findByShiftAssignment_AssignmentId(assignmentId)).thenReturn(Optional.empty());
        when(attendanceLogRepository.save(any(AttendanceLog.class))).thenAnswer(i -> {
            AttendanceLog log = i.getArgument(0);
            log.setAttendanceId(UUID.randomUUID());
            return log;
        });

        AttendanceCheckResponseDto res = workerJobService.checkinAssignment(userId, assignmentId, req);

        assertThat(res.getAssignmentStatus()).isEqualTo("CHECKED_IN");
        assertThat(sa.getStatus()).isEqualTo(AssignmentStatus.CHECKED_IN);
    }

    @Test
    @DisplayName("BUG-07: checkinAssignment() - Thiếu một phần tọa độ (lat != null, lng == null) bị chặn")
    void checkinAssignment_PartialGps_ThrowsBadRequestException() {
        activeShift.setStartTime(Instant.now().minus(5, ChronoUnit.MINUTES));
        UUID assignmentId = UUID.randomUUID();
        ShiftAssignment sa = ShiftAssignment.builder().assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.CONFIRMED).build();
        AttendanceCheckRequestDto req = AttendanceCheckRequestDto.builder()
                .qrContent(makeValidQr("CANI_CHECKIN:", activeShift.getShiftId())).lat(10.7769).lng(null).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));

        assertThatThrownBy(() -> workerJobService.checkinAssignment(userId, assignmentId, req))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Tọa độ GPS điểm danh không hợp lệ");
    }

    @Test
    @DisplayName("BUG-07: checkinAssignment() - Tọa độ NaN hoặc ngoài phạm vi bị chặn")
    void checkinAssignment_InvalidGps_ThrowsBadRequestException() {
        activeShift.setStartTime(Instant.now().minus(5, ChronoUnit.MINUTES));
        UUID assignmentId = UUID.randomUUID();
        ShiftAssignment sa = ShiftAssignment.builder().assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.CONFIRMED).build();
        AttendanceCheckRequestDto reqNan = AttendanceCheckRequestDto.builder()
                .qrContent(makeValidQr("CANI_CHECKIN:", activeShift.getShiftId())).lat(Double.NaN).lng(106.7009).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));

        assertThatThrownBy(() -> workerJobService.checkinAssignment(userId, assignmentId, reqNan))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Tọa độ GPS điểm danh không hợp lệ");
    }

    @Test
    @DisplayName("BUG-07: checkinAssignment() - Ngoài bán kính 200m bị chặn (BR-35)")
    void checkinAssignment_Outside200m_ThrowsBadRequestException() {
        activeShift.setStartTime(Instant.now().minus(5, ChronoUnit.MINUTES));
        UUID assignmentId = UUID.randomUUID();
        ShiftAssignment sa = ShiftAssignment.builder().assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.CONFIRMED).build();
        AttendanceCheckRequestDto req = AttendanceCheckRequestDto.builder()
                .qrContent(makeValidQr("CANI_CHECKIN:", activeShift.getShiftId())).lat(10.7850).lng(106.7009).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));

        assertThatThrownBy(() -> workerJobService.checkinAssignment(userId, assignmentId, req))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("vượt quá bán kính điểm danh 200m");
    }

    @Test
    @DisplayName("UTC017 - checkinAssignment() - Abnormal: Quét nhầm mã QR Check-out ném BadRequestException")
    void checkinAssignment_Abnormal_ScannedCheckoutQrThrowsBadRequestException() {
        UUID assignmentId = UUID.randomUUID();
        ShiftAssignment sa = ShiftAssignment.builder().assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.CONFIRMED).build();
        AttendanceCheckRequestDto req = AttendanceCheckRequestDto.builder().qrContent("CANI_CHECKOUT:xyz").build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));

        assertThatThrownBy(() -> workerJobService.checkinAssignment(userId, assignmentId, req))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Đây là mã QR Điểm danh kết ca");
    }

    @Test
    @DisplayName("UTC018 - checkinAssignment() - Abnormal: Quét mã QR ca khác ném BadRequestException")
    void checkinAssignment_Abnormal_ScannedMismatchShiftQrThrowsBadRequestException() {
        UUID assignmentId = UUID.randomUUID();
        ShiftAssignment sa = ShiftAssignment.builder().assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.CONFIRMED).build();
        AttendanceCheckRequestDto req = AttendanceCheckRequestDto.builder()
                .qrContent(makeValidQr("CANI_CHECKIN:", UUID.randomUUID())).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));

        assertThatThrownBy(() -> workerJobService.checkinAssignment(userId, assignmentId, req))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("không thuộc ca làm việc hiện tại");
    }

    @Test
    @DisplayName("UTC018b - checkinAssignment() - Security: Quét mã QR thiếu chữ ký HMAC ném BadRequestException")
    void checkinAssignment_Security_MissingHmacSignatureThrowsBadRequestException() {
        UUID assignmentId = UUID.randomUUID();
        ShiftAssignment sa = ShiftAssignment.builder().assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.CONFIRMED).build();
        String legacyNoHmacQr = "CANI_CHECKIN:" + activeShift.getShiftId() + ":" + Instant.now().getEpochSecond();
        AttendanceCheckRequestDto req = AttendanceCheckRequestDto.builder().qrContent(legacyNoHmacQr).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));

        assertThatThrownBy(() -> workerJobService.checkinAssignment(userId, assignmentId, req))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("chữ ký số HMAC");
    }

    @Test
    @DisplayName("UTC018c - checkinAssignment() - Security: Quét mã QR bị giả mạo chữ ký HMAC ném BadRequestException")
    void checkinAssignment_Security_ForgedHmacSignatureThrowsBadRequestException() {
        UUID assignmentId = UUID.randomUUID();
        ShiftAssignment sa = ShiftAssignment.builder().assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.CONFIRMED).build();
        String forgedQr = "CANI_CHECKIN:" + activeShift.getShiftId() + ":" + Instant.now().getEpochSecond() + ":fake1234fake1234";
        AttendanceCheckRequestDto req = AttendanceCheckRequestDto.builder().qrContent(forgedQr).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));

        assertThatThrownBy(() -> workerJobService.checkinAssignment(userId, assignmentId, req))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Chữ ký bảo mật mã QR không hợp lệ");
    }

    @Test
    @DisplayName("UTC019 - checkinAssignment() - Boundary: Điểm danh muộn quá 15 phút ghi nhận LATE")
    void checkinAssignment_Boundary_LateCheckinSetsStatusLate() {
        UUID assignmentId = UUID.randomUUID();
        activeShift.setStartTime(Instant.now().minus(20, ChronoUnit.MINUTES));
        ShiftAssignment sa = ShiftAssignment.builder().assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.CONFIRMED).build();
        AttendanceCheckRequestDto req = AttendanceCheckRequestDto.builder()
                .qrContent(makeValidQr("CANI_CHECKIN:", activeShift.getShiftId())).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));
        when(attendanceLogRepository.findByShiftAssignment_AssignmentId(assignmentId)).thenReturn(Optional.empty());
        when(attendanceLogRepository.save(any(AttendanceLog.class))).thenAnswer(i -> i.getArgument(0));

        AttendanceCheckResponseDto res = workerJobService.checkinAssignment(userId, assignmentId, req);

        assertThat(res.getAttendanceStatus()).isEqualTo(AttendanceStatus.LATE);
        assertThat(res.getIsOnTime()).isFalse();
    }


    @Test
    @DisplayName("UTC019b - checkinAssignment() - Abnormal: Ca làm việc chưa CONFIRMED (đã CANCELLED) ném BadRequestException")
    void checkinAssignment_Abnormal_AssignmentNotConfirmedThrowsBadRequestException() {
        UUID assignmentId = UUID.randomUUID();
        ShiftAssignment sa = ShiftAssignment.builder().assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.CANCELLED).build();
        AttendanceCheckRequestDto req = AttendanceCheckRequestDto.builder()
                .qrContent(makeValidQr("CANI_CHECKIN:", activeShift.getShiftId())).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));

        assertThatThrownBy(() -> workerJobService.checkinAssignment(userId, assignmentId, req))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Chỉ có thể điểm danh vào ca cho ca làm việc đã xác nhận");
    }

    @Test
    @DisplayName("UTC019c - checkinAssignment() - Abnormal: Khoảng cách GPS vượt quá 200m ném BadRequestException")
    void checkinAssignment_Abnormal_DistanceGreaterThan200mThrowsBadRequestException() {
        activeShift.setStartTime(Instant.now().minus(5, ChronoUnit.MINUTES));
        UUID assignmentId = UUID.randomUUID();
        ShiftAssignment sa = ShiftAssignment.builder().assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.CONFIRMED).build();
        AttendanceCheckRequestDto req = AttendanceCheckRequestDto.builder()
                .qrContent(makeValidQr("CANI_CHECKIN:", activeShift.getShiftId()))
                .lat(11.5).lng(107.5) // ~100km away
                .build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));

        assertThatThrownBy(() -> workerJobService.checkinAssignment(userId, assignmentId, req))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("vượt quá bán kính điểm danh 200m");
    }

    @Test
    @DisplayName("UTC019d - checkinAssignment() - Boundary: Điểm danh đúng chuẩn mốc biên 15 phút ghi nhận ON_TIME")
    void checkinAssignment_Boundary_ExactlyFifteenMinutesOnTime() {
        UUID assignmentId = UUID.randomUUID();
        activeShift.setStartTime(Instant.now().minus(14, ChronoUnit.MINUTES).minus(50, ChronoUnit.SECONDS));
        ShiftAssignment sa = ShiftAssignment.builder().assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.CONFIRMED).build();
        AttendanceCheckRequestDto req = AttendanceCheckRequestDto.builder()
                .qrContent(makeValidQr("CANI_CHECKIN:", activeShift.getShiftId())).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));
        when(attendanceLogRepository.findByShiftAssignment_AssignmentId(assignmentId)).thenReturn(Optional.empty());
        when(attendanceLogRepository.save(any(AttendanceLog.class))).thenAnswer(i -> i.getArgument(0));

        AttendanceCheckResponseDto res = workerJobService.checkinAssignment(userId, assignmentId, req);

        assertThat(res.getAttendanceStatus()).isEqualTo(AttendanceStatus.ON_TIME);
        assertThat(res.getIsOnTime()).isTrue();
    }

    @Test
    @DisplayName("UTC019e - checkinAssignment() - Abnormal: Ca làm việc đã quá giờ kết thúc ném BadRequestException")
    void checkinAssignment_Abnormal_ExpiredShiftThrowsBadRequestException() {
        UUID assignmentId = UUID.randomUUID();
        activeShift.setStartTime(Instant.now().minus(5, ChronoUnit.HOURS));
        activeShift.setEndTime(Instant.now().minus(1, ChronoUnit.HOURS));
        ShiftAssignment sa = ShiftAssignment.builder().assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.CONFIRMED).build();
        AttendanceCheckRequestDto req = AttendanceCheckRequestDto.builder()
                .qrContent(makeValidQr("CANI_CHECKIN:", activeShift.getShiftId())).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));

        assertThatThrownBy(() -> workerJobService.checkinAssignment(userId, assignmentId, req))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("đã kết thúc");
    }

    // =========================================================================
    // 7. checkoutAssignment() - UTC020 to UTC023
    // =========================================================================
    @Test
    @DisplayName("UTC020 - checkoutAssignment() - Normal: Check-out thành công, tính giờ làm và hoàn thành ca")
    void checkoutAssignment_Success_CalculatesHoursAndMarksCompleted() {
        UUID assignmentId = UUID.randomUUID();
        ShiftAssignment sa = ShiftAssignment.builder().assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.CHECKED_IN).build();
        AttendanceLog log = AttendanceLog.builder()
                .attendanceId(UUID.randomUUID()).shiftAssignment(sa).worker(worker)
                .checkinTime(Instant.now().minus(4, ChronoUnit.HOURS)).build();
        AttendanceCheckRequestDto req = AttendanceCheckRequestDto.builder()
                .qrContent(makeValidQr("CANI_CHECKOUT:", activeShift.getShiftId())).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));
        when(attendanceLogRepository.findByShiftAssignment_AssignmentId(assignmentId)).thenReturn(Optional.of(log));

        AttendanceCheckResponseDto res = workerJobService.checkoutAssignment(userId, assignmentId, req);

        assertThat(res.getAttendanceStatus()).isEqualTo(AttendanceStatus.CHECKED_OUT);
        assertThat(res.getHoursWorked()).isGreaterThan(BigDecimal.valueOf(3.5));
        assertThat(sa.getStatus()).isEqualTo(AssignmentStatus.COMPLETED);
        verify(workerRepository).save(worker);
    }

    @Test
    @DisplayName("UTC020b - checkoutAssignment() - Abnormal: Chưa xác nhận thanh toán thù lao (workerConfirmStatus == null) bị chặn Check-out")
    void checkoutAssignment_Abnormal_PaymentNotConfirmedThrowsBadRequestException() {
        UUID assignmentId = UUID.randomUUID();
        ShiftAssignment sa = ShiftAssignment.builder().assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.CHECKED_IN).build();
        AttendanceCheckRequestDto req = AttendanceCheckRequestDto.builder()
                .qrContent(makeValidQr("CANI_CHECKOUT:", activeShift.getShiftId())).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));
        when(paymentRepository.findByAssignmentId(assignmentId)).thenReturn(Optional.of(
                Payment.builder().status(PaymentStatus.DECLARED_PENDING_WORKER).workerConfirmStatus(null).build()
        ));

        assertThatThrownBy(() -> workerJobService.checkoutAssignment(userId, assignmentId, req))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Ban tổ chức đã khai báo thanh toán");
    }

    @Test
    @DisplayName("UTC021 - checkoutAssignment() - Abnormal: Quét nhầm mã QR Check-in ném BadRequestException")
    void checkoutAssignment_Abnormal_ScannedCheckinQrThrowsBadRequestException() {
        UUID assignmentId = UUID.randomUUID();
        ShiftAssignment sa = ShiftAssignment.builder().assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.CHECKED_IN).build();
        AttendanceCheckRequestDto req = AttendanceCheckRequestDto.builder().qrContent("CANI_CHECKIN:abc").build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));

        assertThatThrownBy(() -> workerJobService.checkoutAssignment(userId, assignmentId, req))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Đây là mã QR Điểm danh vào ca");
    }

    @Test
    @DisplayName("UTC022 - checkoutAssignment() - Abnormal: Chưa từng check-in ném BadRequestException")
    void checkoutAssignment_Abnormal_NoCheckinRecordThrowsBadRequestException() {
        UUID assignmentId = UUID.randomUUID();
        ShiftAssignment sa = ShiftAssignment.builder().assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.CHECKED_IN).build();
        AttendanceCheckRequestDto req = AttendanceCheckRequestDto.builder()
                .qrContent(makeValidQr("CANI_CHECKOUT:", activeShift.getShiftId())).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));
        when(attendanceLogRepository.findByShiftAssignment_AssignmentId(assignmentId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> workerJobService.checkoutAssignment(userId, assignmentId, req))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Bạn chưa điểm danh vào ca");
    }

    @Test
    @DisplayName("UTC023 - checkoutAssignment() - Boundary: Đã check-out trước đó ném BadRequestException")
    void checkoutAssignment_Boundary_AlreadyCheckedOutThrowsBadRequestException() {
        UUID assignmentId = UUID.randomUUID();
        ShiftAssignment sa = ShiftAssignment.builder().assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.CHECKED_IN).build();
        AttendanceLog log = AttendanceLog.builder()
                .checkinTime(Instant.now().minus(4, ChronoUnit.HOURS)).checkoutTime(Instant.now().minus(1, ChronoUnit.HOURS)).build();
        AttendanceCheckRequestDto req = AttendanceCheckRequestDto.builder()
                .qrContent(makeValidQr("CANI_CHECKOUT:", activeShift.getShiftId())).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));
        when(attendanceLogRepository.findByShiftAssignment_AssignmentId(assignmentId)).thenReturn(Optional.of(log));

        assertThatThrownBy(() -> workerJobService.checkoutAssignment(userId, assignmentId, req))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Bạn đã điểm danh kết ca hoàn thành ca");
    }


    @Test
    @DisplayName("UTC023b - checkoutAssignment() - Abnormal: Ca làm việc chưa CHECKED_IN (vẫn CONFIRMED) ném BadRequestException")
    void checkoutAssignment_Abnormal_AssignmentNotCheckedInThrowsBadRequestException() {
        UUID assignmentId = UUID.randomUUID();
        ShiftAssignment sa = ShiftAssignment.builder().assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.CONFIRMED).build();
        AttendanceCheckRequestDto req = AttendanceCheckRequestDto.builder()
                .qrContent(makeValidQr("CANI_CHECKOUT:", activeShift.getShiftId())).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));

        assertThatThrownBy(() -> workerJobService.checkoutAssignment(userId, assignmentId, req))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Chỉ có thể điểm danh kết ca cho ca làm việc đang ở trạng thái đã vào ca");
    }

    // =========================================================================
    // 8. getNearbyShifts() - UTC024 to UTC026
    // =========================================================================
    @Test
    @DisplayName("UTC024 - getNearbyShifts() - Normal: Lấy các ca đang tuyển gần vị trí tìm kiếm")
    void getNearbyShifts_Success_ReturnsSortedShiftsWithinRadius() {
        when(shiftRepository.findNearbyCandidateShifts(any(Instant.class))).thenReturn(List.of(activeShift));

        List<NearbyShiftResponseDto> list = workerJobService.getNearbyShifts(10.7769, 106.7009, 10.0);

        assertThat(list).hasSize(1);
        assertThat(list.get(0).getShiftId()).isEqualTo(activeShift.getShiftId());
        assertThat(list.get(0).getDistanceKm()).isLessThan(1.0);
    }

    @Test
    @DisplayName("UTC025 - getNearbyShifts() - Boundary: Bán kính null mặc định 15km")
    void getNearbyShifts_Boundary_NullRadiusFallsBackToDefault() {
        when(shiftRepository.findNearbyCandidateShifts(any(Instant.class))).thenReturn(List.of(activeShift));

        List<NearbyShiftResponseDto> list = workerJobService.getNearbyShifts(10.7769, 106.7009, null);

        assertThat(list).hasSize(1);
    }

    @Test
    @DisplayName("UTC026 - getNearbyShifts() - Boundary: Tọa độ null dùng trung tâm mặc định TP.HCM")
    void getNearbyShifts_Boundary_NullLatLongFallsBackToDefaultCenter() {
        when(shiftRepository.findNearbyCandidateShifts(any(Instant.class))).thenReturn(List.of(activeShift));

        List<NearbyShiftResponseDto> list = workerJobService.getNearbyShifts(null, null, 20.0);

        assertThat(list).hasSize(1);
    }

    @Test
    @DisplayName("UTC026b - getNearbyShifts() - Boundary: Ca đã đủ người (remainingWorkers <= 0) bị loại khỏi Radar")
    void getNearbyShifts_Boundary_FullyStaffedShiftFilteredOut() {
        Shift fullShift = Shift.builder()
                .shiftId(UUID.randomUUID())
                .locationLat(10.7769)
                .locationLng(106.7009)
                .status(ShiftStatus.ACTIVE)
                .requiredWorkers(4)
                .confirmedWorkers(4)
                .remainingWorkers(0)
                .build();
        when(shiftRepository.findNearbyCandidateShifts(any(Instant.class))).thenReturn(List.of(fullShift));

        List<NearbyShiftResponseDto> list = workerJobService.getNearbyShifts(10.7769, 106.7009, 10.0);

        assertThat(list).isEmpty();
    }

    @Test
    @DisplayName("UTC026c - getNearbyShifts() - Boundary: Worker chưa hoàn tất eKYC (KycStatus != APPROVED) bị ẩn danh sách việc làm gần đó")
    void getNearbyShifts_ReturnsEmptyList_WhenWorkerNotApprovedEkyc() {
        worker.setKycStatus(KycStatus.PENDING);
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));

        List<NearbyShiftResponseDto> list = workerJobService.getNearbyShifts(userId, 10.7769, 106.7009, 10.0);

        assertThat(list).isEmpty();
    }

    @Test
    @DisplayName("UTC026d - isWithinBoundingBox() & getNearbyShifts() - Pre-filter loại nhanh ca ở xa và fallback tọa độ Event khi Shift null")
    void getNearbyShifts_BoundingBoxPreFilter_RejectsFarCoordinatesAndPreservesEventVenueFallback() {
        // 1. Direct unit test of bounding-box helper
        assertThat(WorkerNearbyShiftQueryService.isWithinBoundingBox(10.7769, 106.7009, 15.0, 10.7800, 106.7050)).isTrue();
        assertThat(WorkerNearbyShiftQueryService.isWithinBoundingBox(10.7769, 106.7009, 15.0, 21.0285, 105.8542)).isFalse(); // Hà Nội vs TP.HCM
        assertThat(WorkerNearbyShiftQueryService.isWithinBoundingBox(10.7769, 106.7009, 15.0, Double.NaN, 106.7009)).isFalse();

        // 2. Shift có locationLat/locationLng = null -> fallback sang event.venueLat/venueLng (nằm trong bán kính 15km)
        Shift fallbackVenueShift = Shift.builder()
                .shiftId(UUID.randomUUID())
                .event(mockEvent)
                .jobType("Lễ tân fallback tọa độ Event")
                .locationLat(null)
                .locationLng(null)
                .startTime(Instant.now().plus(24, ChronoUnit.HOURS))
                .endTime(Instant.now().plus(28, ChronoUnit.HOURS))
                .requiredWorkers(3)
                .confirmedWorkers(1)
                .remainingWorkers(2)
                .hourlyWage(BigDecimal.valueOf(50000))
                .status(ShiftStatus.ACTIVE)
                .build();

        // 3. Shift ở Hà Nội (ngoài bounding box 15km của TP.HCM) -> bị loại ngay bởi bounding box
        Shift farHanoiShift = Shift.builder()
                .shiftId(UUID.randomUUID())
                .event(mockEvent)
                .jobType("Ca ở Hà Nội")
                .locationLat(21.0285)
                .locationLng(105.8542)
                .startTime(Instant.now().plus(24, ChronoUnit.HOURS))
                .endTime(Instant.now().plus(28, ChronoUnit.HOURS))
                .requiredWorkers(3)
                .confirmedWorkers(0)
                .remainingWorkers(3)
                .hourlyWage(BigDecimal.valueOf(50000))
                .status(ShiftStatus.ACTIVE)
                .build();

        when(shiftRepository.findNearbyCandidateShifts(any(Instant.class)))
                .thenReturn(List.of(fallbackVenueShift, farHanoiShift));

        List<NearbyShiftResponseDto> list = workerJobService.getNearbyShifts(10.7769, 106.7009, 15.0);

        assertThat(list).hasSize(1);
        assertThat(list.get(0).getShiftId()).isEqualTo(fallbackVenueShift.getShiftId());
        assertThat(list.get(0).getLocationLat()).isEqualTo(mockEvent.getVenueLat());
        assertThat(list.get(0).getLocationLng()).isEqualTo(mockEvent.getVenueLng());
    }

    @Test
    @DisplayName("UTC026e - getNearbyShifts() - Ẩn hoàn toàn các ca Worker đã nhận hoặc từng ứng tuyển khỏi danh sách gần bạn")
    void getNearbyShifts_ExcludesShiftsAlreadyAssignedToWorker() {
        Shift openShift = Shift.builder()
                .shiftId(UUID.randomUUID())
                .event(mockEvent)
                .jobType("Ca chưa nhận")
                .locationLat(10.7769)
                .locationLng(106.7009)
                .startTime(Instant.now().plus(24, ChronoUnit.HOURS))
                .endTime(Instant.now().plus(28, ChronoUnit.HOURS))
                .requiredWorkers(3)
                .confirmedWorkers(1)
                .remainingWorkers(2)
                .hourlyWage(BigDecimal.valueOf(50000))
                .status(ShiftStatus.ACTIVE)
                .emergency(true)
                .build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findByWorker_WorkerIdAndStatusIn(eq(worker.getWorkerId()), anyList()))
                .thenReturn(List.of());
        when(shiftAssignmentRepository.findShiftIdsByWorkerId(worker.getWorkerId()))
                .thenReturn(List.of(activeShift.getShiftId()));
        when(shiftRepository.findNearbyCandidateShifts(any(Instant.class)))
                .thenReturn(List.of(activeShift, openShift));

        List<NearbyShiftResponseDto> list = workerJobService.getNearbyShifts(userId, 10.7769, 106.7009, 15.0);

        assertThat(list).hasSize(1);
        assertThat(list.get(0).getShiftId()).isEqualTo(openShift.getShiftId());
    }

    @Test
    @DisplayName("UTC026f - getNearbyShifts() - Worker đang tạm tắt Nhận việc (isOnline=false) -> trả về rỗng")
    void getNearbyShifts_ReturnsEmpty_WhenWorkerIsOffline() {
        worker.setIsOnline(false);
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));

        List<NearbyShiftResponseDto> list = workerJobService.getNearbyShifts(userId, 10.7769, 106.7009, 15.0);

        assertThat(list).isEmpty();
        verify(shiftRepository, never()).findNearbyCandidateShifts(any(Instant.class));
    }

    @Test
    @DisplayName("UTC026g - getNearbyShifts() - Ca thường lọc theo lịch rảnh tuần; ca khẩn cấp (emergency=true) vẫn hiện trên Bản đồ để Worker tự quyết")
    void getNearbyShifts_FiltersOutShiftsOutsideWeeklyAvailability() {
        // Thứ 2 = dayOfWeek 1 (08:00 - 22:00)
        WorkerAvailability mondaySlot = WorkerAvailability.builder()
                .worker(worker)
                .dayOfWeek(1)
                .startTime(java.time.LocalTime.of(8, 0))
                .endTime(java.time.LocalTime.of(22, 0))
                .isAvailable(true)
                .build();

        java.time.ZoneId vnZone = java.time.ZoneId.of("Asia/Ho_Chi_Minh");
        java.time.ZonedDateTime nextMonday = java.time.ZonedDateTime.now(vnZone)
                .with(java.time.temporal.TemporalAdjusters.next(java.time.DayOfWeek.MONDAY))
                .withHour(9).withMinute(0).withSecond(0).withNano(0);
        java.time.ZonedDateTime nextTuesday = nextMonday.plusDays(1);

        Shift mondayNormalShift = Shift.builder()
                .shiftId(UUID.randomUUID())
                .event(mockEvent)
                .jobType("Ca Thứ 2 hợp lệ")
                .locationLat(10.7769)
                .locationLng(106.7009)
                .startTime(nextMonday.toInstant())
                .endTime(nextMonday.plusHours(4).toInstant())
                .requiredWorkers(3)
                .confirmedWorkers(1)
                .remainingWorkers(2)
                .hourlyWage(BigDecimal.valueOf(50000))
                .status(ShiftStatus.ACTIVE)
                .emergency(false)
                .build();

        Shift tuesdayNormalShift = Shift.builder()
                .shiftId(UUID.randomUUID())
                .event(mockEvent)
                .jobType("Ca Thứ 3 lệch lịch (thường)")
                .locationLat(10.7769)
                .locationLng(106.7009)
                .startTime(nextTuesday.toInstant())
                .endTime(nextTuesday.plusHours(4).toInstant())
                .requiredWorkers(3)
                .confirmedWorkers(1)
                .remainingWorkers(2)
                .hourlyWage(BigDecimal.valueOf(50000))
                .status(ShiftStatus.ACTIVE)
                .emergency(false)
                .build();

        Shift tuesdayEmergencyShift = Shift.builder()
                .shiftId(UUID.randomUUID())
                .event(mockEvent)
                .jobType("Ca Thứ 3 khẩn cấp")
                .locationLat(10.7769)
                .locationLng(106.7009)
                .startTime(nextTuesday.toInstant())
                .endTime(nextTuesday.plusHours(4).toInstant())
                .requiredWorkers(3)
                .confirmedWorkers(1)
                .remainingWorkers(2)
                .hourlyWage(BigDecimal.valueOf(50000))
                .status(ShiftStatus.ACTIVE)
                .emergency(true)
                .build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(workerAvailabilityRepository.findByWorker_WorkerIdOrderByDayOfWeekAscStartTimeAsc(worker.getWorkerId()))
                .thenReturn(List.of(mondaySlot));
        when(shiftRepository.findNearbyCandidateShifts(any(Instant.class)))
                .thenReturn(List.of(mondayNormalShift, tuesdayNormalShift, tuesdayEmergencyShift));

        List<NearbyShiftResponseDto> list = workerJobService.getNearbyShifts(userId, 10.7769, 106.7009, 15.0);

        assertThat(list).extracting(NearbyShiftResponseDto::getShiftId)
                .containsExactlyInAnyOrder(mondayNormalShift.getShiftId(), tuesdayEmergencyShift.getShiftId());
    }

    @Test
    @DisplayName("UTC026h - getNearbyShifts() - Ca thường lọc minWage; ca khẩn cấp bỏ qua minWage nhưng vẫn lọc cứng kỹ năng bắt buộc")
    void getNearbyShifts_FiltersOutShiftsBelowMinWageOrMissingRequiredSkill() {
        worker.setMinWage(BigDecimal.valueOf(60000));
        UUID requiredSkillId = UUID.randomUUID();
        Skill reqSkill = Skill.builder().skillId(requiredSkillId).name("Pha chế").build();

        Shift lowWageNormalShift = Shift.builder()
                .shiftId(UUID.randomUUID())
                .event(mockEvent)
                .jobType("Lương thấp (thường)")
                .locationLat(10.7769)
                .locationLng(106.7009)
                .startTime(Instant.now().plus(24, ChronoUnit.HOURS))
                .endTime(Instant.now().plus(28, ChronoUnit.HOURS))
                .requiredWorkers(3).confirmedWorkers(0).remainingWorkers(3)
                .hourlyWage(BigDecimal.valueOf(45000))
                .status(ShiftStatus.ACTIVE).emergency(false).build();

        Shift missingSkillShift = Shift.builder()
                .shiftId(UUID.randomUUID())
                .event(mockEvent)
                .jobType("Thiếu kỹ năng")
                .locationLat(10.7769)
                .locationLng(106.7009)
                .startTime(Instant.now().plus(24, ChronoUnit.HOURS))
                .endTime(Instant.now().plus(28, ChronoUnit.HOURS))
                .requiredWorkers(3).confirmedWorkers(0).remainingWorkers(3)
                .hourlyWage(BigDecimal.valueOf(70000))
                .requiredSkills(new UUID[]{requiredSkillId})
                .status(ShiftStatus.ACTIVE).emergency(true).build();

        Shift suitableShift = Shift.builder()
                .shiftId(UUID.randomUUID())
                .event(mockEvent)
                .jobType("Ca phù hợp")
                .locationLat(10.7769)
                .locationLng(106.7009)
                .startTime(Instant.now().plus(24, ChronoUnit.HOURS))
                .endTime(Instant.now().plus(28, ChronoUnit.HOURS))
                .requiredWorkers(3).confirmedWorkers(0).remainingWorkers(3)
                .hourlyWage(BigDecimal.valueOf(70000))
                .status(ShiftStatus.ACTIVE).emergency(true).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        WorkerSkillRepository mockWorkerSkillRepo = mock(WorkerSkillRepository.class);
        SkillRepository mockSkillRepo = mock(SkillRepository.class);
        when(mockWorkerSkillRepo.findByWorker_WorkerId(worker.getWorkerId())).thenReturn(List.of());
        when(mockSkillRepo.findAllById(any())).thenReturn(List.of(reqSkill));
        org.springframework.test.util.ReflectionTestUtils.setField(workerJobService, "workerSkillRepository", mockWorkerSkillRepo);
        org.springframework.test.util.ReflectionTestUtils.setField(workerJobService, "skillRepository", mockSkillRepo);
        when(shiftRepository.findNearbyCandidateShifts(any(Instant.class)))
                .thenReturn(List.of(lowWageNormalShift, missingSkillShift, suitableShift));

        List<NearbyShiftResponseDto> list = workerJobService.getNearbyShifts(userId, 10.7769, 106.7009, 15.0);

        assertThat(list).hasSize(1);
        assertThat(list.get(0).getShiftId()).isEqualTo(suitableShift.getShiftId());
    }

    // =========================================================================
    // 9. applyForShift() - UTC027 to UTC030
    // =========================================================================
    @Test
    @DisplayName("UTC027 - applyForShift() - Normal: Ứng tuyển trực tiếp thành công trên Job Radar")
    void applyForShift_Success_CreatesConfirmedAssignment() {
        UUID shiftId = activeShift.getShiftId();
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftRepository.findById(shiftId)).thenReturn(Optional.of(activeShift));
        when(shiftAssignmentRepository.existsByShift_ShiftIdAndWorker_WorkerId(shiftId, worker.getWorkerId())).thenReturn(false);
        when(shiftAssignmentRepository.findConflictingAssignments(any(), any(), any(), any())).thenReturn(List.of());
        when(shiftRepository.incrementConfirmedWorkersAtomic(shiftId)).thenReturn(1);
        when(shiftAssignmentRepository.save(any(ShiftAssignment.class))).thenAnswer(i -> {
            ShiftAssignment sa = i.getArgument(0);
            sa.setAssignmentId(UUID.randomUUID());
            return sa;
        });

        ShiftAssignmentResponseDto res = workerJobService.applyForShift(userId, shiftId);

        assertThat(res.getStatus()).isEqualTo(AssignmentStatus.CONFIRMED);
        assertThat(res.getSource()).isEqualTo(AssignmentSource.DIRECT);
        verify(directPaymentService, never()).createInitialPayment(any());
        verify(eventRepository).save(mockEvent);
    }

    @Test
    @DisplayName("UTC027c - applyForShift() - Abnormal: Ca chưa bật chế độ khẩn cấp (emergency=false) bị chặn ứng tuyển trực tiếp")
    void applyForShift_Abnormal_NotEmergencyShiftThrowsBadRequestException() {
        activeShift.setEmergency(false);
        UUID shiftId = activeShift.getShiftId();
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftRepository.findById(shiftId)).thenReturn(Optional.of(activeShift));

        assertThatThrownBy(() -> workerJobService.applyForShift(userId, shiftId))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Ca này chưa ở chế độ khẩn cấp");
    }

    @Test
    @DisplayName("UTC027b - applyForShift() - Abnormal: Worker chưa eKYC (kycStatus=PENDING) không được ứng tuyển ca")
    void applyForShift_Abnormal_UnverifiedEkycThrowsBadRequestException() {
        worker.setKycStatus(KycStatus.PENDING);
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));

        assertThatThrownBy(() -> workerJobService.applyForShift(userId, activeShift.getShiftId()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("chưa hoàn tất xác thực danh tính");
    }

    @Test
    @DisplayName("UTC028 - applyForShift() - Abnormal: Ca không mở tuyển (COMPLETED) ném BadRequestException")
    void applyForShift_Abnormal_ShiftNotActiveThrowsBadRequestException() {
        activeShift.setStatus(ShiftStatus.COMPLETED);
        UUID shiftId = activeShift.getShiftId();
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftRepository.findById(shiftId)).thenReturn(Optional.of(activeShift));

        assertThatThrownBy(() -> workerJobService.applyForShift(userId, shiftId))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("không còn mở tuyển nhân sự");
    }

    @Test
    @DisplayName("UTC029 - applyForShift() - Abnormal: Đã ứng tuyển ca này trước đó ném BadRequestException")
    void applyForShift_Abnormal_AlreadyAppliedThrowsBadRequestException() {
        UUID shiftId = activeShift.getShiftId();
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftRepository.findById(shiftId)).thenReturn(Optional.of(activeShift));
        when(shiftAssignmentRepository.existsByShift_ShiftIdAndWorker_WorkerId(shiftId, worker.getWorkerId())).thenReturn(true);

        assertThatThrownBy(() -> workerJobService.applyForShift(userId, shiftId))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Bạn đã nhận hoặc ứng tuyển vào ca làm việc này rồi");
    }

    @Test
    @DisplayName("UTC030 - applyForShift() - Boundary: Hết chỗ vào giây cuối (atomic increment = 0) ném BadRequestException")
    void applyForShift_Boundary_ShiftAlreadyFullThrowsBadRequestException() {
        UUID shiftId = activeShift.getShiftId();
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftRepository.findById(shiftId)).thenReturn(Optional.of(activeShift));
        when(shiftAssignmentRepository.existsByShift_ShiftIdAndWorker_WorkerId(shiftId, worker.getWorkerId())).thenReturn(false);
        when(shiftAssignmentRepository.findConflictingAssignments(any(), any(), any(), any())).thenReturn(List.of());
        when(shiftRepository.incrementConfirmedWorkersAtomic(shiftId)).thenReturn(0);

        assertThatThrownBy(() -> workerJobService.applyForShift(userId, shiftId))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("vừa đủ số lượng nhân sự");
    }

    // =========================================================================
    // 10. getWorkerAvailability() - UTC031 to UTC032
    // =========================================================================
    @Test
    @DisplayName("UTC031 - getWorkerAvailability() - Normal: Lấy danh sách lịch rảnh hàng tuần")
    void getWorkerAvailability_Success_ReturnsWeeklyScheduleList() {
        WorkerAvailability avail = WorkerAvailability.builder()
                .dayOfWeek(1).startTime(LocalTime.of(8, 0)).endTime(LocalTime.of(17, 0)).isAvailable(true).build();
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(workerAvailabilityRepository.findByWorker_WorkerIdOrderByDayOfWeekAscStartTimeAsc(worker.getWorkerId()))
                .thenReturn(List.of(avail));

        List<WorkerAvailabilityDto> list = workerJobService.getWorkerAvailability(userId);

        assertThat(list).hasSize(1);
        assertThat(list.get(0).getDayOfWeek()).isEqualTo(1);
        assertThat(list.get(0).getStartTime()).isEqualTo(LocalTime.of(8, 0));
    }

    @Test
    @DisplayName("UTC032 - getWorkerAvailability() - Boundary: Chưa cài lịch rảnh trả về danh sách rỗng")
    void getWorkerAvailability_Boundary_EmptyScheduleReturnsEmptyList() {
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(workerAvailabilityRepository.findByWorker_WorkerIdOrderByDayOfWeekAscStartTimeAsc(worker.getWorkerId()))
                .thenReturn(List.of());

        List<WorkerAvailabilityDto> list = workerJobService.getWorkerAvailability(userId);

        assertThat(list).isEmpty();
    }

    // =========================================================================
    // 11. updateWorkerAvailability() - UTC033 to UTC035
    // =========================================================================
    @Test
    @DisplayName("UTC033 - updateWorkerAvailability() - Normal: Cập nhật lịch rảnh thành công")
    void updateWorkerAvailability_Success_DeletesOldAndSavesNew() {
        UpdateAvailabilityRequestDto req = UpdateAvailabilityRequestDto.builder()
                .schedules(List.of(WorkerAvailabilityDto.builder().dayOfWeek(2).startTime(LocalTime.of(13, 0)).endTime(LocalTime.of(21, 0)).isAvailable(true).build()))
                .build();
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(workerAvailabilityRepository.findByWorker_WorkerIdOrderByDayOfWeekAscStartTimeAsc(worker.getWorkerId()))
                .thenReturn(List.of(WorkerAvailability.builder().dayOfWeek(2).startTime(LocalTime.of(13, 0)).endTime(LocalTime.of(21, 0)).isAvailable(true).build()));

        List<WorkerAvailabilityDto> res = workerJobService.updateWorkerAvailability(userId, req);

        verify(workerAvailabilityRepository).deleteByWorker_WorkerId(worker.getWorkerId());
        verify(workerAvailabilityRepository).saveAll(any());
        assertThat(res).hasSize(1);
    }

    @Test
    @DisplayName("UTC034 - updateWorkerAvailability() - Abnormal: Worker không tồn tại ném ResourceNotFoundException")
    void updateWorkerAvailability_Abnormal_WorkerNotFoundThrowsResourceNotFoundException() {
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> workerJobService.updateWorkerAvailability(userId, UpdateAvailabilityRequestDto.builder().build()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("UTC035 - updateWorkerAvailability() - Boundary: Danh sách rỗng xóa toàn bộ lịch rảnh")
    void updateWorkerAvailability_Boundary_EmptySchedulesListDeletesOldAndReturnsEmpty() {
        UpdateAvailabilityRequestDto req = UpdateAvailabilityRequestDto.builder().schedules(List.of()).build();
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(workerAvailabilityRepository.findByWorker_WorkerIdOrderByDayOfWeekAscStartTimeAsc(worker.getWorkerId()))
                .thenReturn(List.of());

        List<WorkerAvailabilityDto> res = workerJobService.updateWorkerAvailability(userId, req);

        verify(workerAvailabilityRepository).deleteByWorker_WorkerId(worker.getWorkerId());
        verify(workerAvailabilityRepository, never()).saveAll(any());
        assertThat(res).isEmpty();
    }

    // =========================================================================
    // 12. getWorkerPreferences() - UTC036 to UTC037
    // =========================================================================
    @Test
    @DisplayName("UTC036 - getWorkerPreferences() - Normal: Lấy tiêu chí matching tìm việc của Worker")
    void getWorkerPreferences_Success_ReturnsExistingPreferences() {
        worker.setBaseAddress("123 Lê Lợi");
        worker.setBaseLat(10.77);
        worker.setBaseLng(106.70);
        worker.setMinWage(BigDecimal.valueOf(40000));
        worker.setMaxDistanceKm(12.5);

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));

        WorkerPreferencesDto dto = workerJobService.getWorkerPreferences(userId);

        assertThat(dto.getBaseAddress()).isEqualTo("123 Lê Lợi");
        assertThat(dto.getMinWage()).isEqualTo(BigDecimal.valueOf(40000));
        assertThat(dto.getMaxDistanceKm()).isEqualTo(12.5);
    }

    @Test
    @DisplayName("UTC037 - getWorkerPreferences() - Boundary: Các trường null trả về giá trị mặc định")
    void getWorkerPreferences_Boundary_NullPreferencesReturnsDefaultValues() {
        worker.setMinWage(null);
        worker.setMaxDistanceKm(null);
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));

        WorkerPreferencesDto dto = workerJobService.getWorkerPreferences(userId);

        assertThat(dto.getMinWage()).isEqualTo(BigDecimal.ZERO);
        assertThat(dto.getMaxDistanceKm()).isEqualTo(20.0);
    }

    // =========================================================================
    // 13. updateWorkerPreferences() - UTC038 to UTC039
    // =========================================================================
    @Test
    @DisplayName("UTC038 - updateWorkerPreferences() - Normal: Cập nhật đầy đủ tiêu chí tìm việc")
    void updateWorkerPreferences_Success_UpdatesAllFields() {
        WorkerPreferencesDto req = WorkerPreferencesDto.builder()
                .baseAddress("Quận 1").baseLat(10.78).baseLng(106.69)
                .minWage(BigDecimal.valueOf(45000)).maxDistanceKm(10.0).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(workerRepository.save(any(Worker.class))).thenAnswer(i -> i.getArgument(0));

        WorkerPreferencesDto res = workerJobService.updateWorkerPreferences(userId, req);

        verify(workerRepository).save(worker);
        verify(matchingDispatchService).dispatchActiveShiftsForWorker(worker);
        assertThat(res.getBaseAddress()).isEqualTo("Quận 1");
        assertThat(res.getMinWage()).isEqualTo(BigDecimal.valueOf(45000));
        assertThat(res.getIsOnline()).isTrue();
    }

    @Test
    @DisplayName("UTC039 - updateWorkerPreferences() - Boundary: Chỉ cập nhật một vài trường không null")
    void updateWorkerPreferences_Boundary_PartialUpdateOnlyModifiesNonNullFields() {
        worker.setBaseAddress("Địa chỉ cũ");
        WorkerPreferencesDto req = WorkerPreferencesDto.builder()
                .minWage(BigDecimal.valueOf(50000)).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));

        WorkerPreferencesDto res = workerJobService.updateWorkerPreferences(userId, req);

        assertThat(res.getBaseAddress()).isEqualTo("Địa chỉ cũ");
        assertThat(res.getMinWage()).isEqualTo(BigDecimal.valueOf(50000));
    }

    // =========================================================================
    // 14. cancelAssignment() - UTC040 to UTC043
    // =========================================================================
    @Test
    @DisplayName("UTC040 - cancelAssignment() - Normal: Hủy ca sớm (>24h) bị trừ phạt 5 điểm uy tín, KHÔNG bật emergency mà chạy lại Matching thường")
    void cancelAssignment_Success_EarlyCancellationSmallPenalty() {
        UUID assignmentId = UUID.randomUUID();
        mockEvent.setMode(com.cani.entity.enums.EventMode.MATCHING);
        activeShift.setStartTime(Instant.now().plus(48, ChronoUnit.HOURS));
        activeShift.setEmergency(false);
        ShiftAssignment sa = ShiftAssignment.builder()
                .assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.CONFIRMED).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));

        workerJobService.cancelAssignment(userId, assignmentId, "Bận thi học kỳ");

        assertThat(sa.getStatus()).isEqualTo(AssignmentStatus.CANCELLED);
        assertThat(worker.getReliabilityScore()).isEqualTo(85); // 90 - 5 = 85
        assertThat(activeShift.getEmergency()).isFalse();
        verify(directPaymentService).deleteUndeclaredPaymentForAssignment(assignmentId);
        verify(shiftRepository).decrementConfirmedWorkersAtomic(eq(activeShift.getShiftId()));
        verify(matchingDispatchService, never()).triggerEmergencyDispatchForSystem(any(), any());
        verify(matchingDispatchService).dispatchForShift(activeShift.getShiftId());
    }

    @Test
    @DisplayName("UTC040b - cancelAssignment() - Ca vẫn đủ người sau khi hủy -> không bật emergency và không dispatch")
    void cancelAssignment_StillFullyStaffed_DoesNotTriggerEmergency() {
        UUID assignmentId = UUID.randomUUID();
        activeShift.setRequiredWorkers(1);
        activeShift.setConfirmedWorkers(2);
        activeShift.setRemainingWorkers(0);
        activeShift.setEmergency(false);
        activeShift.setStartTime(Instant.now().plus(24, ChronoUnit.HOURS));
        ShiftAssignment sa = ShiftAssignment.builder()
                .assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.CONFIRMED).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));

        workerJobService.cancelAssignment(userId, assignmentId, "Hủy khi ca dư người");

        assertThat(sa.getStatus()).isEqualTo(AssignmentStatus.CANCELLED);
        assertThat(activeShift.getEmergency()).isFalse();
        verify(matchingDispatchService, never()).triggerEmergencyDispatchForSystem(any(), any());
    }

    @Test
    @DisplayName("UTC041 - cancelAssignment() - Abnormal: Ca đã bị hủy trước đó ném BadRequestException")
    void cancelAssignment_Abnormal_AlreadyCancelledThrowsBadRequestException() {
        UUID assignmentId = UUID.randomUUID();
        ShiftAssignment sa = ShiftAssignment.builder()
                .assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.CANCELLED).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));

        assertThatThrownBy(() -> workerJobService.cancelAssignment(userId, assignmentId, "Lý do"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("đã được hủy trước đó");
    }

    @Test
    @DisplayName("UTC042 - cancelAssignment() - Abnormal: Ca đã hoàn thành ném BadRequestException")
    void cancelAssignment_Abnormal_AlreadyCompletedThrowsBadRequestException() {
        UUID assignmentId = UUID.randomUUID();
        ShiftAssignment sa = ShiftAssignment.builder()
                .assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.COMPLETED).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));

        assertThatThrownBy(() -> workerJobService.cancelAssignment(userId, assignmentId, "Lý do"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("không thể hủy");
    }

    @Test
    @DisplayName("UTC043 - cancelAssignment() - Boundary: Hủy sát giờ (<12h) trừ 20 điểm và không âm dưới 0")
    void cancelAssignment_Boundary_LateCancellationHeavyPenaltyAndScoreFloorZero() {
        UUID assignmentId = UUID.randomUUID();
        activeShift.setStartTime(Instant.now().plus(4, ChronoUnit.HOURS));
        worker.setReliabilityScore(10); // thấp hơn 20 điểm
        ShiftAssignment sa = ShiftAssignment.builder()
                .assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.CONFIRMED).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));

        workerJobService.cancelAssignment(userId, assignmentId, "Bệnh đột xuất");

        assertThat(worker.getReliabilityScore()).isEqualTo(0); // Không âm
        assertThat(workerUser.getStatus()).isEqualTo(UserStatus.LOCKED);
        verify(userRepository).save(workerUser);
    }

    @Test
    @DisplayName("UTC043b - cancelAssignment() - BR-49 Regression: Mốc ranh giới cố định 24h, 12h, đúng giờ và sau giờ bắt đầu")
    void cancelAssignment_Br49Boundaries_FixedClock_DeductsExpectedPenalty() {
        Instant fixedNow = Instant.parse("2026-06-01T10:00:00Z");

        try (org.mockito.MockedStatic<Instant> instantMock = mockStatic(Instant.class, CALLS_REAL_METHODS)) {
            instantMock.when(Instant::now).thenReturn(fixedNow);

            // 1. Đúng 24 giờ trước ca -> trừ 5 điểm
            assertCancellationPenaltyAtBoundary(fixedNow.plus(24, ChronoUnit.HOURS), 90, 85, UserStatus.ACTIVE);

            // 2. Dưới 24 giờ (23h59m) -> trừ 10 điểm
            assertCancellationPenaltyAtBoundary(
                    fixedNow.plus(23, ChronoUnit.HOURS).plus(59, ChronoUnit.MINUTES), 90, 80, UserStatus.ACTIVE);

            // 3. Đúng 12 giờ trước ca -> trừ 10 điểm
            assertCancellationPenaltyAtBoundary(fixedNow.plus(12, ChronoUnit.HOURS), 90, 80, UserStatus.ACTIVE);

            // 4. Dưới 12 giờ (11h59m) -> trừ 20 điểm
            assertCancellationPenaltyAtBoundary(
                    fixedNow.plus(11, ChronoUnit.HOURS).plus(59, ChronoUnit.MINUTES), 90, 70, UserStatus.ACTIVE);

            // 5. Đúng giờ bắt đầu ca (0h) -> trừ 20 điểm
            assertCancellationPenaltyAtBoundary(fixedNow, 90, 70, UserStatus.ACTIVE);

            // 6. Sau giờ bắt đầu ca (-30m và -2h) -> trừ 20 điểm
            assertCancellationPenaltyAtBoundary(fixedNow.minus(30, ChronoUnit.MINUTES), 90, 70, UserStatus.ACTIVE);
            assertCancellationPenaltyAtBoundary(fixedNow.minus(2, ChronoUnit.HOURS), 90, 70, UserStatus.ACTIVE);
        }
    }

    @Test
    @DisplayName("UTC043c - cancelAssignment() - BR-49 Regression: Hủy đúng/sau giờ bắt đầu không âm điểm và tự động khóa tài khoản khi RS < 20")
    void cancelAssignment_AtOrAfterStart_ScoreFloorZeroAndAutoLockThreshold() {
        Instant fixedNow = Instant.parse("2026-06-01T10:00:00Z");

        try (org.mockito.MockedStatic<Instant> instantMock = mockStatic(Instant.class, CALLS_REAL_METHODS)) {
            instantMock.when(Instant::now).thenReturn(fixedNow);

            // RS = 40 - 20 = 20 -> chưa dưới 20 nên KHÔNG khóa
            assertCancellationPenaltyAtBoundary(fixedNow, 40, 20, UserStatus.ACTIVE);
            verify(userRepository, never()).save(workerUser);

            // RS = 39 - 20 = 19 (< 20) -> tự động khóa LOCKED
            assertCancellationPenaltyAtBoundary(fixedNow, 39, 19, UserStatus.LOCKED);
            verify(userRepository, times(1)).save(workerUser);

            // RS = 10 - 20 -> sàn 0 (không âm) và khóa LOCKED
            assertCancellationPenaltyAtBoundary(fixedNow.minus(1, ChronoUnit.HOURS), 10, 0, UserStatus.LOCKED);
            verify(userRepository, times(2)).save(workerUser);
        }
    }

    private void assertCancellationPenaltyAtBoundary(
            Instant startTime,
            int initialScore,
            int expectedScore,
            UserStatus expectedUserStatus
    ) {
        UUID assignmentId = UUID.randomUUID();
        worker.setReliabilityScore(initialScore);
        workerUser.setStatus(UserStatus.ACTIVE);
        activeShift.setStartTime(startTime);
        activeShift.setEndTime(startTime.plus(4, ChronoUnit.HOURS));
        activeShift.setConfirmedWorkers(1);
        activeShift.setRemainingWorkers(3);
        activeShift.setEmergency(false);

        ShiftAssignment sa = ShiftAssignment.builder()
                .assignmentId(assignmentId)
                .shift(activeShift)
                .worker(worker)
                .status(AssignmentStatus.CONFIRMED)
                .build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));

        workerJobService.cancelAssignment(userId, assignmentId, "Hủy ca kiểm thử ranh giới");

        assertThat(sa.getStatus()).isEqualTo(AssignmentStatus.CANCELLED);
        assertThat(worker.getReliabilityScore()).isEqualTo(expectedScore);
        assertThat(workerUser.getStatus()).isEqualTo(expectedUserStatus);
    }

    // =========================================================================
    // 15. getShiftChecklist() - UTC044 to UTC046
    // =========================================================================
    @Test
    @DisplayName("UTC044 - getShiftChecklist() - Normal: Merge template với tiến độ cá nhân của Worker")
    void getShiftChecklist_Success_MergesTemplateWithWorkerProgress() {
        UUID assignmentId = UUID.randomUUID();
        activeShift.setChecklist("[\"Nhiệm vụ 1\", \"Nhiệm vụ 2\"]");
        ShiftAssignment sa = ShiftAssignment.builder()
                .assignmentId(assignmentId).shift(activeShift).worker(worker)
                .status(AssignmentStatus.CHECKED_IN)
                .checklistProgress("{\"chk_1\":{\"isCompleted\":true}}").build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));

        List<ShiftChecklistItemDto> items = workerJobService.getShiftChecklist(userId, assignmentId);

        assertThat(items).hasSize(2);
        assertThat(items.get(0).getId()).isEqualTo("chk_1");
        assertThat(items.get(0).getIsCompleted()).isTrue();
        assertThat(items.get(1).getIsCompleted()).isFalse();
    }

    @Test
    @DisplayName("UTC045 - getShiftChecklist() - Abnormal: Worker không sở hữu assignment ném BadRequestException")
    void getShiftChecklist_Abnormal_UnauthorizedWorkerThrowsBadRequestException() {
        UUID assignmentId = UUID.randomUUID();
        Worker anotherWorker = Worker.builder().workerId(UUID.randomUUID()).build();
        ShiftAssignment sa = ShiftAssignment.builder().assignmentId(assignmentId).worker(anotherWorker).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));

        assertThatThrownBy(() -> workerJobService.getShiftChecklist(userId, assignmentId))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("không có quyền");
    }

    @Test
    @DisplayName("UTC046 - getShiftChecklist() - Boundary: Shift không có template checklist trả về rỗng")
    void getShiftChecklist_Boundary_NullOrEmptyShiftChecklistReturnsEmptyList() {
        UUID assignmentId = UUID.randomUUID();
        activeShift.setChecklist(null);
        ShiftAssignment sa = ShiftAssignment.builder().assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.CONFIRMED).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));

        List<ShiftChecklistItemDto> items = workerJobService.getShiftChecklist(userId, assignmentId);

        assertThat(items).isEmpty();
    }

    @Test
    @DisplayName("UTC046b - getShiftChecklist() - Normal: Trạng thái CONFIRMED vẫn trả danh sách đầu việc ở chế độ xem trước")
    void getShiftChecklist_ConfirmedStatus_ReturnsTemplateItemsReadOnly() {
        UUID assignmentId = UUID.randomUUID();
        activeShift.setChecklist("[\"Đến trước 15 phút\", \"Mặc đồng phục đen\"]");
        ShiftAssignment sa = ShiftAssignment.builder()
                .assignmentId(assignmentId).shift(activeShift).worker(worker)
                .status(AssignmentStatus.CONFIRMED)
                .checklistProgress("{\"chk_1\":{\"isCompleted\":true}}").build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));

        List<ShiftChecklistItemDto> items = workerJobService.getShiftChecklist(userId, assignmentId);

        assertThat(items).hasSize(2);
        assertThat(items.get(0).getTitle()).isEqualTo("Đến trước 15 phút");
        assertThat(items.get(0).getIsCompleted()).isFalse();
        assertThat(items.get(1).getTitle()).isEqualTo("Mặc đồng phục đen");
        assertThat(items.get(1).getIsCompleted()).isFalse();
    }

    // =========================================================================
    // 16. updateShiftChecklist() - UTC047 to UTC049
    // =========================================================================
    @Test
    @DisplayName("UTC047 - updateShiftChecklist() - Normal: Cập nhật checklist progress vào Assignment khi đã CHECKED_IN")
    void updateShiftChecklist_Success_SavesProgressWithoutModifyingShift() {
        UUID assignmentId = UUID.randomUUID();
        activeShift.setChecklist("[\"Việc 1\"]");
        ShiftAssignment sa = ShiftAssignment.builder()
                .assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.CHECKED_IN).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));

        UpdateChecklistRequestDto req = UpdateChecklistRequestDto.builder()
                .items(List.of(ShiftChecklistItemDto.builder().id("chk_1").isCompleted(true).build())).build();

        List<ShiftChecklistItemDto> res = workerJobService.updateShiftChecklist(userId, assignmentId, req);

        verify(shiftAssignmentRepository, atLeastOnce()).save(sa);
        verify(shiftRepository, never()).save(any());
        assertThat(res.get(0).getIsCompleted()).isTrue();
    }

    @Test
    @DisplayName("UTC047b - updateShiftChecklist() - Abnormal: Chưa check-in (status=CONFIRMED/PENDING) bị chặn tích chọn checklist")
    void updateShiftChecklist_Abnormal_NotCheckedInThrowsBadRequestException() {
        UUID assignmentId = UUID.randomUUID();
        ShiftAssignment sa = ShiftAssignment.builder()
                .assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.CONFIRMED).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));

        assertThatThrownBy(() -> workerJobService.updateShiftChecklist(userId, assignmentId, UpdateChecklistRequestDto.builder().build()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Bạn phải điểm danh vào ca trước khi tích chọn đầu việc");
    }

    @Test
    @DisplayName("UTC048 - updateShiftChecklist() - Abnormal: Assignment không tìm thấy ném ResourceNotFoundException")
    void updateShiftChecklist_Abnormal_AssignmentNotFoundThrowsResourceNotFoundException() {
        UUID assignmentId = UUID.randomUUID();
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> workerJobService.updateShiftChecklist(userId, assignmentId, UpdateChecklistRequestDto.builder().build()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("UTC049 - updateShiftChecklist() - Boundary: Item ID không thuộc template bị bỏ qua")
    void updateShiftChecklist_Boundary_InvalidItemIdIgnored() {
        UUID assignmentId = UUID.randomUUID();
        activeShift.setChecklist("[\"Việc 1\"]");
        ShiftAssignment sa = ShiftAssignment.builder().assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.CHECKED_IN).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));

        UpdateChecklistRequestDto req = UpdateChecklistRequestDto.builder()
                .items(List.of(ShiftChecklistItemDto.builder().id("invalid_id").isCompleted(true).build())).build();

        List<ShiftChecklistItemDto> res = workerJobService.updateShiftChecklist(userId, assignmentId, req);

        assertThat(res.get(0).getIsCompleted()).isFalse();
    }

    // =========================================================================
    // 17. parseChecklistTemplate() - UTC050 to UTC051
    // =========================================================================
    @Test
    @DisplayName("UTC050 - parseChecklistTemplate() - Normal: Parse định dạng mảng chuỗi và mảng đối tượng")
    void parseChecklistTemplate_Success_ParsesStringAndObjectArrays() {
        String json = "[\"Nhiệm vụ A\", {\"id\":\"custom_1\", \"title\":\"Nhiệm vụ B\"}]";

        List<ShiftChecklistItemDto> list = workerJobService.parseChecklistTemplate(json);

        assertThat(list).hasSize(2);
        assertThat(list.get(0).getTitle()).isEqualTo("Nhiệm vụ A");
        assertThat(list.get(1).getId()).isEqualTo("custom_1");
    }

    @Test
    @DisplayName("UTC051 - parseChecklistTemplate() - Boundary: JSON lỗi cú pháp trả về mảng rỗng")
    void parseChecklistTemplate_Boundary_MalformedJsonReturnsEmptyList() {
        List<ShiftChecklistItemDto> list = workerJobService.parseChecklistTemplate("{invalid_json");

        assertThat(list).isEmpty();
    }

    // =========================================================================
    // 18. parseChecklistProgress() - UTC052 to UTC053
    // =========================================================================
    @Test
    @DisplayName("UTC052 - parseChecklistProgress() - Normal: Parse map tiến độ JSON hợp lệ")
    void parseChecklistProgress_Success_ParsesValidJsonMap() {
        String json = "{\"chk_1\":{\"isCompleted\":true}}";

        Map<String, ChecklistProgressDto> map = workerJobService.parseChecklistProgress(json);

        assertThat(map).containsKey("chk_1");
        assertThat(map.get("chk_1").getIsCompleted()).isTrue();
    }

    @Test
    @DisplayName("UTC053 - parseChecklistProgress() - Boundary: Chuỗi rỗng hoặc null trả về map rỗng")
    void parseChecklistProgress_Boundary_NullOrEmptyReturnsEmptyMap() {
        assertThat(workerJobService.parseChecklistProgress(null)).isEmpty();
        assertThat(workerJobService.parseChecklistProgress("")).isEmpty();
    }

    // =========================================================================
    // 19. createReview() - UTC054 to UTC055
    // =========================================================================
    @Test
    @DisplayName("UTC054 - createReview() - Normal: Worker gửi đánh giá EO thành công sau khi COMPLETED")
    void createReview_Success_CreatesReviewForOrganizer() {
        activeShift.setStartTime(Instant.now().minus(5, ChronoUnit.HOURS));
        activeShift.setEndTime(Instant.now().minus(1, ChronoUnit.HOURS));
        UUID assignmentId = UUID.randomUUID();
        ShiftAssignment sa = ShiftAssignment.builder().assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.COMPLETED).build();
        CreateReviewRequestDto req = CreateReviewRequestDto.builder()
                .rating(5).criteriaWorkEnvironment(5).criteriaSupport(5).criteriaPaymentTiming(5)
                .comment("Ban tổ chức hỗ trợ chu đáo").build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));
        when(reviewRepository.findByAssignmentIdAndReviewerId(assignmentId, userId)).thenReturn(Optional.empty());
        when(reviewRepository.save(any(Review.class))).thenAnswer(i -> {
            Review r = i.getArgument(0);
            r.setReviewId(UUID.randomUUID());
            return r;
        });

        ReviewResponseDto res = workerJobService.createReview(userId, assignmentId, req);

        assertThat(res.getRating()).isEqualTo(5);
        assertThat(res.getComment()).contains("chu đáo");
        verify(reviewRepository).save(any());
    }

    @Test
    @DisplayName("UTC054b - createReview() - Abnormal: Chưa hoàn thành ca (status != COMPLETED) bị chặn đánh giá")
    void createReview_Abnormal_NotCompletedThrowsBadRequestException() {
        UUID assignmentId = UUID.randomUUID();
        ShiftAssignment sa = ShiftAssignment.builder().assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.CHECKED_IN).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));

        assertThatThrownBy(() -> workerJobService.createReview(userId, assignmentId, CreateReviewRequestDto.builder().build()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Chỉ có thể đánh giá Ban tổ chức sau khi đã hoàn thành và kết ca");
    }

    @Test
    @DisplayName("UTC054c - createReview() - Normal: Cho phép đánh giá Ban tổ chức ngay sau khi Check-out dù chưa hết giờ ca")
    void createReview_Normal_AllowsImmediateReviewAfterCheckoutBeforeShiftEndTime() {
        UUID assignmentId = UUID.randomUUID();
        activeShift.setEndTime(Instant.now().plus(2, ChronoUnit.HOURS));
        ShiftAssignment sa = ShiftAssignment.builder().assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.COMPLETED).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));
        when(reviewRepository.findByAssignmentIdAndReviewerId(assignmentId, userId)).thenReturn(Optional.empty());
        when(reviewRepository.save(any(Review.class))).thenAnswer(inv -> {
            Review r = inv.getArgument(0);
            r.setReviewId(UUID.randomUUID());
            return r;
        });

        CreateReviewRequestDto req = CreateReviewRequestDto.builder()
                .rating(5)
                .criteriaWorkEnvironment(5)
                .criteriaSupport(5)
                .criteriaPaymentTiming(5)
                .comment("Check-out xong đánh giá luôn")
                .build();

        ReviewResponseDto res = workerJobService.createReview(userId, assignmentId, req);
        assertThat(res.getRating()).isEqualTo(5);
        assertThat(res.getComment()).contains("Check-out xong");
        verify(reviewRepository).save(any(Review.class));
    }

    @Test
    @DisplayName("UTC055 - createReview() - Abnormal: Đã đánh giá trước đó ném BadRequestException")
    void createReview_Abnormal_DuplicateReviewThrowsBadRequestException() {
        UUID assignmentId = UUID.randomUUID();
        ShiftAssignment sa = ShiftAssignment.builder().assignmentId(assignmentId).shift(activeShift).worker(worker).status(AssignmentStatus.COMPLETED).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));
        when(reviewRepository.findByAssignmentIdAndReviewerId(assignmentId, userId))
                .thenReturn(Optional.of(Review.builder().build()));

        assertThatThrownBy(() -> workerJobService.createReview(userId, assignmentId, CreateReviewRequestDto.builder().build()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Bạn đã gửi đánh giá");
    }

    // =========================================================================
    // 20. getAssignmentReview() - UTC056 to UTC057
    // =========================================================================
    @Test
    @DisplayName("UTC056 - getAssignmentReview() - Normal: Lấy đánh giá đã thực hiện cho ca làm việc")
    void getAssignmentReview_Success_ReturnsReviewDto() {
        UUID assignmentId = UUID.randomUUID();
        Review r = Review.builder().reviewId(UUID.randomUUID()).assignmentId(assignmentId).reviewerId(userId).rating(4).comment("Tốt").build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(reviewRepository.findByAssignmentIdAndReviewerId(assignmentId, userId)).thenReturn(Optional.of(r));

        Optional<ReviewResponseDto> opt = workerJobService.getAssignmentReview(userId, assignmentId);

        assertThat(opt).isPresent();
        assertThat(opt.get().getRating()).isEqualTo(4);
    }

    @Test
    @DisplayName("UTC057 - getAssignmentReview() - Boundary: Chưa có đánh giá trả về Optional.empty()")
    void getAssignmentReview_Boundary_NoReviewReturnsEmpty() {
        UUID assignmentId = UUID.randomUUID();
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(reviewRepository.findByAssignmentIdAndReviewerId(assignmentId, userId)).thenReturn(Optional.empty());

        Optional<ReviewResponseDto> opt = workerJobService.getAssignmentReview(userId, assignmentId);

        assertThat(opt).isEmpty();
    }

    // =========================================================================
    // 21. getIncomeSummary() - UTC058 to UTC060
    // =========================================================================
    @Test
    @DisplayName("UTC058 - getIncomeSummary() - Normal: Thống kê thu nhập đã nhận, đang chờ và tổng giờ làm")
    void getIncomeSummary_Success_CalculatesEarningsAndHours() {
        Payment paid = Payment.builder().declaredAmount(BigDecimal.valueOf(200000)).status(PaymentStatus.CONFIRMED_FULL).build();
        Payment pending = Payment.builder().agreedAmount(BigDecimal.valueOf(150000)).status(PaymentStatus.DECLARED_PENDING_WORKER).build();
        AttendanceLog log = AttendanceLog.builder().hoursWorked(BigDecimal.valueOf(4.5)).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(paymentRepository.findByWorker_WorkerIdOrderByCreatedAtDesc(worker.getWorkerId())).thenReturn(List.of(paid, pending));
        when(attendanceLogRepository.findByWorker_WorkerId(worker.getWorkerId())).thenReturn(List.of(log));

        WorkerIncomeSummaryDto summary = workerJobService.getIncomeSummary(userId);

        assertThat(summary.getTotalEarnings()).isEqualTo(BigDecimal.valueOf(200000));
        assertThat(summary.getPendingEarnings()).isEqualTo(BigDecimal.valueOf(150000));
        assertThat(summary.getTotalHoursWorked()).isEqualTo(BigDecimal.valueOf(4.5));
        assertThat(summary.getCompletedShiftsCount()).isEqualTo(5);
    }

    @Test
    @DisplayName("UTC059 - getIncomeSummary() - Boundary: Chưa có thanh toán nào trả về 0 thu nhập")
    void getIncomeSummary_Boundary_NoPaymentsOrLogsReturnsZero() {
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(paymentRepository.findByWorker_WorkerIdOrderByCreatedAtDesc(worker.getWorkerId())).thenReturn(List.of());
        when(attendanceLogRepository.findByWorker_WorkerId(worker.getWorkerId())).thenReturn(List.of());

        WorkerIncomeSummaryDto summary = workerJobService.getIncomeSummary(userId);

        assertThat(summary.getTotalEarnings()).isEqualTo(BigDecimal.ZERO);
        assertThat(summary.getPendingEarnings()).isEqualTo(BigDecimal.ZERO);
        assertThat(summary.getTotalHoursWorked()).isEqualTo(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("UTC060 - getIncomeSummary() - Boundary: RatingAvg null mặc định là BigDecimal.ZERO")
    void getIncomeSummary_Boundary_NullRatingDefaultsToZero() {
        worker.setRatingAvg(null);
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(paymentRepository.findByWorker_WorkerIdOrderByCreatedAtDesc(worker.getWorkerId())).thenReturn(List.of());
        when(attendanceLogRepository.findByWorker_WorkerId(worker.getWorkerId())).thenReturn(List.of());

        WorkerIncomeSummaryDto summary = workerJobService.getIncomeSummary(userId);

        assertThat(summary.getAvgRating()).isEqualTo(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("UTC060b - getIncomeSummary() - Boundary: Payment có cả declaredAmount và agreedAmount đều null tính bằng ZERO an toàn")
    void getIncomeSummary_Boundary_NullPaymentAmountsCalculatesZeroGracefully() {
        Payment nullAmountPayment = Payment.builder().declaredAmount(null).agreedAmount(null).status(PaymentStatus.CONFIRMED_FULL).build();
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(paymentRepository.findByWorker_WorkerIdOrderByCreatedAtDesc(worker.getWorkerId())).thenReturn(List.of(nullAmountPayment));
        when(attendanceLogRepository.findByWorker_WorkerId(worker.getWorkerId())).thenReturn(List.of());

        WorkerIncomeSummaryDto summary = workerJobService.getIncomeSummary(userId);

        assertThat(summary.getTotalEarnings()).isEqualTo(BigDecimal.ZERO);
    }

    // =========================================================================
    // UC-BANK: TESTS FOR GET & UPDATE WORKER BANK ACCOUNT (VIETQR INTEGRATION)
    // =========================================================================

    @Test
    @DisplayName("UTC095 - getBankAccount() - Success: Worker đã có tài khoản ngân hàng sinh mã VietQR chuẩn xác")
    void getBankAccount_Success_WithExistingBankInfo() {
        worker.setBankCode("MB");
        worker.setBankAccountNumber("0912345678");
        worker.setBankAccountName("NGUYEN VAN A");
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));

        WorkerBankAccountDto dto = workerJobService.getBankAccount(userId);

        assertThat(dto).isNotNull();
        assertThat(dto.getBankCode()).isEqualTo("MB");
        assertThat(dto.getBankAccountNumber()).isEqualTo("0912345678");
        assertThat(dto.getBankAccountName()).isEqualTo("NGUYEN VAN A");
        assertThat(dto.getVietQrUrl()).contains("https://img.vietqr.io/image/MB-0912345678-compact2.png");
        assertThat(dto.getVietQrUrl()).contains("accountName=NGUYEN+VAN+A");
    }

    @Test
    @DisplayName("UTC096 - getBankAccount() - Success: Worker chưa cài đặt ngân hàng trả về null và không có mã VietQR")
    void getBankAccount_Success_WithoutBankInfo() {
        worker.setBankCode(null);
        worker.setBankAccountNumber(null);
        worker.setBankAccountName(null);
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));

        WorkerBankAccountDto dto = workerJobService.getBankAccount(userId);

        assertThat(dto).isNotNull();
        assertThat(dto.getBankCode()).isNull();
        assertThat(dto.getBankAccountNumber()).isNull();
        assertThat(dto.getVietQrUrl()).isNull();
    }

    @Test
    @DisplayName("UTC097 - updateBankAccount() - Success: Chuẩn hóa chữ hoa bankCode, trim số tài khoản và lưu thành công")
    void updateBankAccount_Success() {
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(workerRepository.save(any(Worker.class))).thenAnswer(invocation -> invocation.getArgument(0));

        WorkerBankAccountDto request = WorkerBankAccountDto.builder()
                .bankCode("vcb")
                .bankAccountNumber("  1029384756  ")
                .bankAccountName("nguyen van b")
                .build();

        WorkerBankAccountDto result = workerJobService.updateBankAccount(userId, request);

        assertThat(result.getBankCode()).isEqualTo("VCB");
        assertThat(result.getBankAccountNumber()).isEqualTo("1029384756");
        assertThat(result.getBankAccountName()).isEqualTo("NGUYEN VAN B");
        assertThat(result.getVietQrUrl()).contains("https://img.vietqr.io/image/VCB-1029384756-compact2.png");
        verify(workerRepository).save(worker);
    }

    @Test
    @DisplayName("UTC098 - updateBankAccount() - Failure: Không tìm thấy hồ sơ Worker ném ResourceNotFoundException")
    void updateBankAccount_Failure_WorkerNotFound() {
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.empty());

        WorkerBankAccountDto request = WorkerBankAccountDto.builder()
                .bankCode("TCB")
                .bankAccountNumber("1900123456")
                .bankAccountName("PHAM DUY HUNG")
                .build();

        assertThatThrownBy(() -> workerJobService.updateBankAccount(userId, request))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Không tìm thấy thông tin Nhân sự");
    }

    @Test
    @DisplayName("UTC099 - getAssignmentHistory() - Success: Không có ca làm việc lịch sử trả về trang rỗng")
    void getAssignmentHistory_WhenEmpty_ReturnsEmptyPage() {
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        Pageable pageable = PageRequest.of(0, 10);
        when(shiftAssignmentRepository.findHistoryAssignments(eq(worker.getWorkerId()), isNull(), anyList(), eq(pageable)))
                .thenReturn(Page.empty(pageable));

        Page<ShiftAssignmentResponseDto> result = workerJobService.getAssignmentHistory(userId, null, pageable);

        assertThat(result).isNotNull();
        assertThat(result.isEmpty()).isTrue();
        assertThat(result.getTotalElements()).isZero();
    }

    @Test
    @DisplayName("UTC100 - getAssignmentHistory() - Success: Trả về danh sách phân trang làm giàu đầy đủ dữ liệu chấm công, thanh toán và đánh giá EO")
    void getAssignmentHistory_Success_ReturnsEnrichedDtoPage() {
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        Pageable pageable = PageRequest.of(0, 10);

        UUID assignmentId = UUID.randomUUID();
        ShiftAssignment sa = ShiftAssignment.builder()
                .assignmentId(assignmentId)
                .shift(activeShift)
                .worker(worker)
                .status(AssignmentStatus.COMPLETED)
                .source(AssignmentSource.MATCHING)
                .eoConfirmed(true)
                .createdAt(Instant.now())
                .build();

        Page<ShiftAssignment> assignmentPage = new PageImpl<>(List.of(sa), pageable, 1);
        when(shiftAssignmentRepository.findHistoryAssignments(eq(worker.getWorkerId()), isNull(), anyList(), eq(pageable)))
                .thenReturn(assignmentPage);

        AttendanceLog attendanceLog = AttendanceLog.builder()
                .shiftAssignment(sa)
                .worker(worker)
                .checkinTime(Instant.now().minus(Duration.ofHours(4)))
                .checkoutTime(Instant.now())
                .hoursWorked(BigDecimal.valueOf(4.0))
                .attendanceStatus(AttendanceStatus.CHECKED_OUT)
                .proofImageUrl("https://cani.vn/proof.jpg")
                .proofSubmittedAt(Instant.now())
                .build();
        when(attendanceLogRepository.findByShiftAssignment_AssignmentIdIn(anySet()))
                .thenReturn(List.of(attendanceLog));

        Payment payment = Payment.builder()
                .assignmentId(assignmentId)
                .worker(worker)
                .agreedAmount(BigDecimal.valueOf(240000))
                .declaredAmount(BigDecimal.valueOf(240000))
                .status(PaymentStatus.CONFIRMED_FULL)
                .paymentMethod("BANK_TRANSFER")
                .workerConfirmStatus("CONFIRMED")
                .build();
        when(paymentRepository.findByAssignmentIdIn(anySet()))
                .thenReturn(List.of(payment));

        UUID eoUserId = UUID.randomUUID();
        Review eoReview = Review.builder()
                .assignmentId(assignmentId)
                .reviewerId(eoUserId)
                .revieweeId(userId)
                .rating(5)
                .comment("Hoàn thành xuất sắc nhiệm vụ được giao")
                .createdAt(Instant.now())
                .build();
        Review workerReview = Review.builder()
                .assignmentId(assignmentId)
                .reviewerId(userId)
                .revieweeId(eoUserId)
                .rating(5)
                .comment("Ban tổ chức rất chuyên nghiệp")
                .createdAt(Instant.now())
                .build();
        when(reviewRepository.findByAssignmentIdIn(anySet()))
                .thenReturn(List.of(eoReview, workerReview));

        Page<ShiftAssignmentResponseDto> result = workerJobService.getAssignmentHistory(userId, null, pageable);

        assertThat(result).isNotNull();
        assertThat(result.getTotalElements()).isEqualTo(1);
        ShiftAssignmentResponseDto dto = result.getContent().get(0);
        assertThat(dto.getAssignmentId()).isEqualTo(assignmentId);
        assertThat(dto.getStatus()).isEqualTo(AssignmentStatus.COMPLETED);
        assertThat(dto.getAttendanceStatus()).isEqualTo("CHECKED_OUT");
        assertThat(dto.getHoursWorked()).isEqualByComparingTo(BigDecimal.valueOf(4.0));
        assertThat(dto.getPaymentStatus()).isEqualTo("CONFIRMED_FULL");
        assertThat(dto.getEoRating()).isEqualTo(5);
        assertThat(dto.getEoReviewComment()).isEqualTo("Hoàn thành xuất sắc nhiệm vụ được giao");
        assertThat(dto.getHasWorkerReviewed()).isTrue();

        // Kiểm tra Batch Loading: chỉ gọi findBy...In đúng 1 lần (loại bỏ N+1 query)
        verify(attendanceLogRepository, times(1)).findByShiftAssignment_AssignmentIdIn(anySet());
        verify(paymentRepository, times(1)).findByAssignmentIdIn(anySet());
        verify(reviewRepository, times(1)).findByAssignmentIdIn(anySet());
    }

    @Test
    @DisplayName("UTC101 - getAssignmentHistory() - Failure: Không tìm thấy Worker ném ResourceNotFoundException")
    void getAssignmentHistory_Failure_WorkerNotFound() {
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.empty());
        Pageable pageable = PageRequest.of(0, 10);

        assertThatThrownBy(() -> workerJobService.getAssignmentHistory(userId, null, pageable))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Không tìm thấy thông tin Nhân sự");
    }

    // =========================================================================
    // P10. Group info attachment - chỉ gán khi source=GROUP
    // =========================================================================
    private WorkerGroup groupFixture(UUID groupId) {
        return WorkerGroup.builder()
                .groupId(groupId)
                .name("Đội An Ninh")
                .leaderWorkerId(worker.getWorkerId())
                .build();
    }

    private WorkerGroupMembership membershipFixture(WorkerGroup group, GroupRole role) {
        return WorkerGroupMembership.builder()
                .membershipId(UUID.randomUUID())
                .workerGroup(group)
                .worker(worker)
                .roleInGroup(role)
                .status(MembershipStatus.ACTIVE)
                .build();
    }

    private DispatchProposal proposalFixture(UUID proposalId, AssignmentSource source, UUID groupId) {
        return DispatchProposal.builder()
                .proposalId(proposalId)
                .shift(activeShift)
                .worker(worker)
                .source(source)
                .groupId(groupId)
                .status(ProposalStatus.PENDING)
                .expiresAt(Instant.now().plus(2, ChronoUnit.HOURS))
                .build();
    }

    private void mockAcceptFlow(UUID proposalId, AssignmentSource source, UUID groupId) {
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(dispatchProposalRepository.findById(proposalId))
                .thenReturn(Optional.of(proposalFixture(proposalId, source, groupId)));
        when(shiftAssignmentRepository.findConflictingAssignments(any(), any(), any(), any())).thenReturn(List.of());
        when(shiftRepository.incrementConfirmedWorkersAtomic(activeShift.getShiftId())).thenReturn(1);
        when(shiftAssignmentRepository.save(any(ShiftAssignment.class))).thenAnswer(i -> {
            ShiftAssignment sa = i.getArgument(0);
            sa.setAssignmentId(UUID.randomUUID());
            return sa;
        });
    }

    @Test
    @DisplayName("P10 - acceptProposal() - Security/Isolation: Proposal source=GROUP bị chặn trên endpoint cá nhân")
    void acceptProposal_GroupSource_RejectsOnIndividualEndpoint() {
        UUID groupId = UUID.randomUUID();
        UUID proposalId = UUID.randomUUID();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(dispatchProposalRepository.findById(proposalId))
                .thenReturn(Optional.of(proposalFixture(proposalId, AssignmentSource.GROUP, groupId)));

        assertThatThrownBy(() -> workerJobService.acceptProposal(userId, proposalId))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Đội nhóm");
        verify(shiftAssignmentRepository, never()).save(any(ShiftAssignment.class));
        verify(shiftRepository, never()).incrementConfirmedWorkersAtomic(any());
    }

    @Test
    @DisplayName("P10 - getMyProposals() - Channel Isolation: Ẩn hoàn toàn Group Proposal khỏi danh sách cá nhân")
    void getMyProposals_FiltersOutGroupProposals() {
        UUID groupId = UUID.randomUUID();
        DispatchProposal groupProp = proposalFixture(UUID.randomUUID(), AssignmentSource.GROUP, groupId);
        DispatchProposal indProp = proposalFixture(UUID.randomUUID(), AssignmentSource.MATCHING, null);

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(dispatchProposalRepository.findByWorker_WorkerIdAndStatusOrderByCreatedAtDesc(
                worker.getWorkerId(), ProposalStatus.PENDING))
                .thenReturn(List.of(groupProp, indProp));

        List<JobProposalResponseDto> result = workerJobService.getMyProposals(userId);
        assertThat(result).hasSize(1);
        assertThat(result.get(0).getProposalId()).isEqualTo(indProp.getProposalId());
    }

    @Test
    @DisplayName("P10 - acceptProposal() - Regression: Proposal cá nhân source=MATCHING không gán groupId, không dò membership")
    void acceptProposal_MatchingSource_KeepsGroupIdNullAndDoesNotGuessGroup() {
        UUID proposalId = UUID.randomUUID();
        mockAcceptFlow(proposalId, AssignmentSource.MATCHING, null);

        workerJobService.acceptProposal(userId, proposalId);

        ArgumentCaptor<ShiftAssignment> captor = ArgumentCaptor.forClass(ShiftAssignment.class);
        verify(shiftAssignmentRepository).save(captor.capture());
        ShiftAssignment saved = captor.getValue();
        assertThat(saved.getGroupId()).isNull();
        assertThat(saved.getIsGroupLeader()).isFalse();
        verify(workerGroupMembershipRepository, never()).findByWorker_WorkerIdAndStatus(any(), any());
        verify(workerGroupMembershipRepository, never()).findByWorkerGroup_GroupIdAndWorker_WorkerId(any(), any());
    }

    @Test
    @DisplayName("UTC102 - acceptProposal() - Abnormal: Chặn nhận việc khi Shift CANCELLED/FULLY_STAFFED hoặc Event không ACTIVE")
    void acceptProposal_Abnormal_InactiveShiftOrEventThrowsBadRequest() {
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(dispatchProposalRepository.findById(pendingProposal.getProposalId())).thenReturn(Optional.of(pendingProposal));

        activeShift.setStatus(ShiftStatus.CANCELLED);
        assertThatThrownBy(() -> workerJobService.acceptProposal(userId, pendingProposal.getProposalId()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("không còn mở tuyển");

        activeShift.setStatus(ShiftStatus.ACTIVE);
        mockEvent.setStatus(EventStatus.CANCELLED);
        assertThatThrownBy(() -> workerJobService.acceptProposal(userId, pendingProposal.getProposalId()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Sự kiện của ca làm việc này không còn hoạt động");

        verify(shiftRepository, never()).incrementConfirmedWorkersAtomic(any());
        verify(shiftAssignmentRepository, never()).save(any());
    }

    @Test
    @DisplayName("UTC103 - acceptProposal() - Abnormal: Chặn khi User bị khóa hoặc RS giảm dưới ngưỡng tối thiểu")
    void acceptProposal_Abnormal_LockedUserOrLowRsThrowsBadRequest() {
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));

        workerUser.setStatus(UserStatus.LOCKED);
        assertThatThrownBy(() -> workerJobService.acceptProposal(userId, pendingProposal.getProposalId()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("không ở trạng thái hoạt động");

        workerUser.setStatus(UserStatus.ACTIVE);
        worker.setReliabilityScore(40);
        when(dispatchProposalRepository.findById(pendingProposal.getProposalId())).thenReturn(Optional.of(pendingProposal));
        assertThatThrownBy(() -> workerJobService.acceptProposal(userId, pendingProposal.getProposalId()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Điểm uy tín");

        verify(shiftAssignmentRepository, never()).save(any());
    }

    @Test
    @DisplayName("UTC104 - acceptProposal() - Abnormal: Chặn nếu đã có Assignment hoạt động cho cùng ca")
    void acceptProposal_Abnormal_DuplicateAssignmentThrowsBadRequest() {
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(dispatchProposalRepository.findById(pendingProposal.getProposalId())).thenReturn(Optional.of(pendingProposal));
        when(shiftAssignmentRepository.findByShift_ShiftIdAndWorker_WorkerId(activeShift.getShiftId(), worker.getWorkerId()))
                .thenReturn(Optional.of(ShiftAssignment.builder().status(AssignmentStatus.CONFIRMED).build()));

        assertThatThrownBy(() -> workerJobService.acceptProposal(userId, pendingProposal.getProposalId()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("đã xác nhận tham gia");

        verify(shiftRepository, never()).incrementConfirmedWorkersAtomic(any());
    }

    @Test
    @DisplayName("UTC105 - rejectProposal() & cancelAssignment() - INVITE mode: Không gọi lại Matching")
    void rejectAndCancel_InviteMode_DoNotTriggerRedispatch() {
        mockEvent.setMode(EventMode.INVITE);
        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(dispatchProposalRepository.findById(pendingProposal.getProposalId())).thenReturn(Optional.of(pendingProposal));

        workerJobService.rejectProposal(userId, pendingProposal.getProposalId(), "Không phù hợp");

        ShiftAssignment assignment = ShiftAssignment.builder()
                .assignmentId(UUID.randomUUID())
                .shift(activeShift)
                .worker(worker)
                .status(AssignmentStatus.CONFIRMED)
                .build();
        when(shiftAssignmentRepository.findById(assignment.getAssignmentId())).thenReturn(Optional.of(assignment));

        workerJobService.cancelAssignment(userId, assignment.getAssignmentId(), "Bận đột xuất");

        verify(matchingDispatchService, never()).dispatchForShift(any());
        verify(matchingDispatchService, never()).triggerEmergencyDispatchForSystem(any(), any());
    }

    @Test
    @DisplayName("Skill V3 - applyForShift() emergency: Không bypass kỹ năng/RS qua WorkerShiftEligibilityService")
    void applyForShift_SkillV3_EmergencyDoesNotBypassEligibility() {
        activeShift.setEmergency(true);
        WorkerShiftEligibilityService mockEligibility = mock(WorkerShiftEligibilityService.class);
        ReflectionTestUtils.setField(workerJobService, "workerShiftEligibilityService", mockEligibility);

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftRepository.findById(activeShift.getShiftId())).thenReturn(Optional.of(activeShift));
        when(shiftAssignmentRepository.existsByShift_ShiftIdAndWorker_WorkerId(activeShift.getShiftId(), worker.getWorkerId()))
                .thenReturn(false);
        when(mockEligibility.evaluate(worker, activeShift, WorkerShiftEligibilityService.MatchingChannel.EMERGENCY_APPLY))
                .thenReturn(WorkerShiftEligibilityService.EligibilityResult.fail(
                        "MISSING_REQUIRED_SKILL",
                        "Hồ sơ của bạn chưa có hoặc đã hết hạn kỹ năng bắt buộc: \"Phục vụ\"."
                ));

        assertThatThrownBy(() -> workerJobService.applyForShift(userId, activeShift.getShiftId()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("kỹ năng bắt buộc");

        verify(shiftRepository, never()).incrementConfirmedWorkersAtomic(any());
        verify(shiftAssignmentRepository, never()).save(any());
    }

    @Test
    @DisplayName("Skill V3 - acceptProposal(): Re-check eligibility khi chứng chỉ hết hạn sau lúc gửi đề xuất")
    void acceptProposal_SkillV3_RechecksStaleProposalWhenCertificateExpired() {
        WorkerShiftEligibilityService mockEligibility = mock(WorkerShiftEligibilityService.class);
        ReflectionTestUtils.setField(workerJobService, "workerShiftEligibilityService", mockEligibility);

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(dispatchProposalRepository.findById(pendingProposal.getProposalId())).thenReturn(Optional.of(pendingProposal));
        when(shiftAssignmentRepository.findByShift_ShiftIdAndWorker_WorkerId(activeShift.getShiftId(), worker.getWorkerId()))
                .thenReturn(Optional.empty());
        when(mockEligibility.evaluate(worker, activeShift, WorkerShiftEligibilityService.MatchingChannel.PROPOSAL_ACCEPTANCE))
                .thenReturn(WorkerShiftEligibilityService.EligibilityResult.fail(
                        "CERTIFICATE_REQUIRED_OR_EXPIRED",
                        "Ca làm việc yêu cầu chứng chỉ còn hiệu lực cho kỹ năng \"An toàn PCCC\"."
                ));

        assertThatThrownBy(() -> workerJobService.acceptProposal(userId, pendingProposal.getProposalId()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("chứng chỉ còn hiệu lực");

        verify(shiftRepository, never()).incrementConfirmedWorkersAtomic(any());
        verify(shiftAssignmentRepository, never()).save(any());
    }

    @Test
    @DisplayName("Checklist Notification - Chỉ thông báo cho EO khi Worker tích xong 100% đầu việc và đủ minh chứng")
    void updateShiftChecklist_NotifiesEoOnlyWhenAllItemsCompleted() {
        NotificationService mockNotificationService = mock(NotificationService.class);
        ReflectionTestUtils.setField(workerJobService, "notificationService", mockNotificationService);
        UUID eoUserId = mockEvent.getEventOrganizer().getUser().getUserId();

        UUID assignmentId = UUID.randomUUID();
        activeShift.setChecklist("[{\"id\":\"t1\",\"title\":\"Đầu việc 1\",\"isRequiredEvidence\":false},{\"id\":\"t2\",\"title\":\"Đầu việc 2\",\"isRequiredEvidence\":false}]");
        ShiftAssignment sa = ShiftAssignment.builder()
                .assignmentId(assignmentId)
                .shift(activeShift)
                .worker(worker)
                .status(AssignmentStatus.CHECKED_IN)
                .build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));

        // 1. Tích mới 1/2 đầu việc -> KHÔNG gửi thông báo cho EO
        UpdateChecklistRequestDto partialReq = UpdateChecklistRequestDto.builder()
                .items(List.of(ShiftChecklistItemDto.builder().id("t1").isCompleted(true).build()))
                .build();
        workerJobService.updateShiftChecklist(userId, assignmentId, partialReq);
        verify(mockNotificationService, never()).createAndSend(any(), any(), any(), any(), any(), any(), any());

        // 2. Tích nốt đầu việc còn lại (2/2) -> Gửi 1 thông báo chờ nghiệm thu cho EO
        UpdateChecklistRequestDto fullReq = UpdateChecklistRequestDto.builder()
                .items(List.of(
                        ShiftChecklistItemDto.builder().id("t1").isCompleted(true).build(),
                        ShiftChecklistItemDto.builder().id("t2").isCompleted(true).build()
                ))
                .build();
        workerJobService.updateShiftChecklist(userId, assignmentId, fullReq);
        verify(mockNotificationService, times(1)).createAndSend(
                eq(eoUserId),
                eq("Nhân sự hoàn thành công việc · Chờ nghiệm thu"),
                contains("100%"),
                eq(NotificationType.ASSIGNMENT),
                eq("SHIFT"),
                eq(activeShift.getShiftId()),
                any()
        );
    }

    @Test
    @DisplayName("submitProof() - Không gửi thông báo trùng cho EO khi ca có checklist đầu việc")
    void submitProof_SkipsDuplicateNotification_WhenShiftHasChecklist() {
        NotificationService mockNotificationService = mock(NotificationService.class);
        ReflectionTestUtils.setField(workerJobService, "notificationService", mockNotificationService);

        activeShift.setChecklist("[{\"id\":\"t1\",\"title\":\"Chụp ảnh\",\"isRequiredEvidence\":true}]");
        UUID assignmentId = UUID.randomUUID();
        ShiftAssignment sa = ShiftAssignment.builder()
                .assignmentId(assignmentId)
                .shift(activeShift)
                .worker(worker)
                .status(AssignmentStatus.CHECKED_IN)
                .build();
        AttendanceLog attLog = AttendanceLog.builder()
                .attendanceId(UUID.randomUUID())
                .shiftAssignment(sa)
                .build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));
        when(attendanceLogRepository.findByShiftAssignment_AssignmentId(assignmentId)).thenReturn(Optional.of(attLog));
        when(attendanceLogRepository.save(any(AttendanceLog.class))).thenAnswer(i -> i.getArgument(0));

        workerJobService.submitAssignmentProof(userId, assignmentId, "https://cdn.example.com/proof.jpg");

        verify(mockNotificationService, never()).createAndSend(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("UC-85 - checkoutAssignment() - Cập nhật Payment.agreedAmount theo giờ thực tế khi Payment ở trạng thái NOT_DECLARED")
    void checkoutAssignment_Uc85_UpdatesPaymentAgreedAmountWhenNotDeclared() {
        UUID assignmentId = UUID.randomUUID();
        ShiftAssignment sa = ShiftAssignment.builder()
                .assignmentId(assignmentId)
                .shift(activeShift)
                .worker(worker)
                .status(AssignmentStatus.CHECKED_IN)
                .emergencyBonus(BigDecimal.valueOf(20000))
                .build();
        AttendanceLog log = AttendanceLog.builder()
                .attendanceId(UUID.randomUUID())
                .shiftAssignment(sa)
                .worker(worker)
                .checkinTime(Instant.now().minus(120, ChronoUnit.MINUTES))
                .build();
        Payment payment = Payment.builder()
                .assignmentId(assignmentId)
                .status(PaymentStatus.NOT_DECLARED)
                .agreedAmount(BigDecimal.valueOf(170000))
                .build();
        AttendanceCheckRequestDto req = AttendanceCheckRequestDto.builder()
                .qrContent(makeValidQr("CANI_CHECKOUT:", activeShift.getShiftId()))
                .build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));
        when(paymentRepository.findByAssignmentId(assignmentId)).thenReturn(Optional.of(payment));
        when(attendanceLogRepository.findByShiftAssignment_AssignmentId(assignmentId)).thenReturn(Optional.of(log));

        AttendanceCheckResponseDto res = workerJobService.checkoutAssignment(userId, assignmentId, req);

        // 2.00h * 35,000 + 10,000 allowance + 20,000 emergencyBonus = 100,000
        assertThat(res.getHoursWorked()).isEqualByComparingTo(new BigDecimal("2.00"));
        assertThat(payment.getAgreedAmount()).isEqualByComparingTo(BigDecimal.valueOf(100000));
        verify(paymentRepository).save(payment);
    }

    @Test
    @DisplayName("UC-85 - checkoutAssignment() - Không ghi đè Payment.agreedAmount nếu đã DECLARED_PENDING_WORKER")
    void checkoutAssignment_Uc85_DoesNotOverwritePaymentWhenDeclaredPendingWorker() {
        UUID assignmentId = UUID.randomUUID();
        ShiftAssignment sa = ShiftAssignment.builder()
                .assignmentId(assignmentId)
                .shift(activeShift)
                .worker(worker)
                .status(AssignmentStatus.CHECKED_IN)
                .emergencyBonus(BigDecimal.valueOf(20000))
                .build();
        AttendanceLog log = AttendanceLog.builder()
                .attendanceId(UUID.randomUUID())
                .shiftAssignment(sa)
                .worker(worker)
                .checkinTime(Instant.now().minus(120, ChronoUnit.MINUTES))
                .build();
        Payment payment = Payment.builder()
                .assignmentId(assignmentId)
                .status(PaymentStatus.DECLARED_PENDING_WORKER)
                .workerConfirmStatus("RECEIVED_FULL")
                .agreedAmount(BigDecimal.valueOf(170000))
                .build();
        AttendanceCheckRequestDto req = AttendanceCheckRequestDto.builder()
                .qrContent(makeValidQr("CANI_CHECKOUT:", activeShift.getShiftId()))
                .build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));
        when(paymentRepository.findByAssignmentId(assignmentId)).thenReturn(Optional.of(payment));
        when(attendanceLogRepository.findByShiftAssignment_AssignmentId(assignmentId)).thenReturn(Optional.of(log));

        workerJobService.checkoutAssignment(userId, assignmentId, req);

        assertThat(payment.getAgreedAmount()).isEqualByComparingTo(BigDecimal.valueOf(170000));
        verify(paymentRepository, never()).save(any(Payment.class));
    }

    @Test
    @DisplayName("UC-85 - getMyAssignments() - Trả về đầy đủ allowance, plannedTotalPay, actualTotalPay và totalPay theo thực tế")
    void getMyAssignments_Uc85_ReturnsAllowancePlannedAndActualTotalPay() {
        UUID assignmentId = UUID.randomUUID();
        ShiftAssignment sa = ShiftAssignment.builder()
                .assignmentId(assignmentId)
                .shift(activeShift)
                .worker(worker)
                .status(AssignmentStatus.COMPLETED)
                .emergencyBonus(BigDecimal.valueOf(20000))
                .build();
        AttendanceLog log = AttendanceLog.builder()
                .shiftAssignment(sa)
                .worker(worker)
                .checkinTime(Instant.now().minus(2, ChronoUnit.HOURS))
                .checkoutTime(Instant.now())
                .hoursWorked(new BigDecimal("2.00"))
                .attendanceStatus(AttendanceStatus.CHECKED_OUT)
                .build();
        Payment payment = Payment.builder()
                .assignmentId(assignmentId)
                .agreedAmount(BigDecimal.valueOf(100000))
                .status(PaymentStatus.NOT_DECLARED)
                .build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findByWorker_WorkerIdOrderByCreatedAtDesc(worker.getWorkerId())).thenReturn(List.of(sa));
        when(attendanceLogRepository.findByShiftAssignment_AssignmentIdIn(any())).thenReturn(List.of(log));
        when(paymentRepository.findByAssignmentIdIn(any())).thenReturn(List.of(payment));
        when(reviewRepository.findByAssignmentIdIn(any())).thenReturn(List.of());

        List<ShiftAssignmentResponseDto> list = workerJobService.getMyAssignments(userId);

        assertThat(list).hasSize(1);
        ShiftAssignmentResponseDto dto = list.get(0);
        assertThat(dto.getAllowance()).isEqualByComparingTo(BigDecimal.valueOf(10000));
        // planned: 4h * 35,000 + 10,000 + 20,000 = 170,000
        assertThat(dto.getPlannedTotalPay()).isEqualByComparingTo(BigDecimal.valueOf(170000));
        assertThat(dto.getActualTotalPay()).isEqualByComparingTo(BigDecimal.valueOf(100000));
        assertThat(dto.getTotalPay()).isEqualByComparingTo(BigDecimal.valueOf(100000));
    }

    @Test
    @DisplayName("UC-87 - getIncomeSummary() bảo toàn confirmedReceivedAmount khi đợt bổ sung đang DECLARED_PENDING_WORKER hoặc DISPUTED")
    void getIncomeSummary_PreservesConfirmedAmountDuringSupplementalAndDisputedTranches() {
        Payment pendingSecondTranche = Payment.builder()
                .agreedAmount(new BigDecimal("220000"))
                .declaredAmount(new BigDecimal("220000"))
                .confirmedReceivedAmount(new BigDecimal("100000"))
                .remainingAmount(new BigDecimal("120000"))
                .status(PaymentStatus.DECLARED_PENDING_WORKER)
                .build();
        Payment disputedSecondTranche = Payment.builder()
                .agreedAmount(new BigDecimal("200000"))
                .declaredAmount(new BigDecimal("150000"))
                .confirmedReceivedAmount(new BigDecimal("50000"))
                .remainingAmount(new BigDecimal("150000"))
                .status(PaymentStatus.DISPUTED)
                .build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(paymentRepository.findByWorker_WorkerIdOrderByCreatedAtDesc(worker.getWorkerId()))
                .thenReturn(List.of(pendingSecondTranche, disputedSecondTranche));
        when(attendanceLogRepository.findByWorker_WorkerId(worker.getWorkerId())).thenReturn(List.of());

        WorkerIncomeSummaryDto summary = workerJobService.getIncomeSummary(userId);

        assertThat(summary.getTotalEarnings()).isEqualByComparingTo(new BigDecimal("150000"));
        assertThat(summary.getPendingEarnings()).isEqualByComparingTo(new BigDecimal("120000"));
    }

    @Test
    @DisplayName("Regression: getMyAssignments() ẩn VietQR, paymentStatus=null và actualTotalPay/remainingAmount=0 cho ca NO_SHOW / CANCELLED / CONFIRMED chưa điểm danh")
    void getMyAssignments_SuppressesUnpaidPaymentAndVietQrForNonAttendedAssignments() {
        worker.setBankCode("MB");
        worker.setBankAccountNumber("0912345678");
        worker.setBankAccountName("NGUYEN VAN A");

        UUID noShowId = UUID.randomUUID();
        UUID confirmedId = UUID.randomUUID();

        ShiftAssignment noShowSa = ShiftAssignment.builder()
                .assignmentId(noShowId).shift(activeShift).worker(worker).status(AssignmentStatus.NO_SHOW).build();
        ShiftAssignment confirmedSa = ShiftAssignment.builder()
                .assignmentId(confirmedId).shift(activeShift).worker(worker).status(AssignmentStatus.CONFIRMED).build();

        Payment phantomNoShowPay = Payment.builder()
                .assignmentId(noShowId).agreedAmount(BigDecimal.valueOf(150000)).remainingAmount(BigDecimal.valueOf(150000))
                .status(PaymentStatus.NOT_DECLARED).build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findByWorker_WorkerIdOrderByCreatedAtDesc(worker.getWorkerId()))
                .thenReturn(List.of(noShowSa, confirmedSa));
        when(attendanceLogRepository.findByShiftAssignment_AssignmentIdIn(any())).thenReturn(List.of());
        when(paymentRepository.findByAssignmentIdIn(any())).thenReturn(List.of(phantomNoShowPay));
        when(reviewRepository.findByAssignmentIdIn(any())).thenReturn(List.of());

        List<ShiftAssignmentResponseDto> list = workerJobService.getMyAssignments(userId);
        assertThat(list).hasSize(2);

        ShiftAssignmentResponseDto noShowDto = list.get(0);
        assertThat(noShowDto.getActualTotalPay()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(noShowDto.getRemainingAmount()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(noShowDto.getVietQrUrl()).isNull();
        assertThat(noShowDto.getPaymentStatus()).isNull();

        ShiftAssignmentResponseDto confirmedDto = list.get(1);
        assertThat(confirmedDto.getVietQrUrl()).isNull();
        assertThat(confirmedDto.getPaymentStatus()).isNull();
    }

    @Test
    @DisplayName("UC38-1 - getMyProposals() loại bỏ đề xuất từ Event Organizer nằm trong danh sách chặn hai chiều")
    void getMyProposals_ExcludesMutuallyBlockedOrganizers() {
        UUID blockedEoUserId = mockEvent.getEventOrganizer().getUser().getUserId();

        User allowedEoUser = User.builder().userId(UUID.randomUUID()).role(UserRole.EVENT_ORGANIZER).build();
        EventOrganizer allowedEo = EventOrganizer.builder().eoId(UUID.randomUUID()).user(allowedEoUser).build();
        Event allowedEvent = Event.builder()
                .eventId(UUID.randomUUID())
                .eventOrganizer(allowedEo)
                .name("Sự kiện hợp lệ")
                .venueAddress("10 Nguyễn Huệ, Q1")
                .venueLat(10.7769)
                .venueLng(106.7009)
                .status(EventStatus.ACTIVE)
                .build();
        Shift allowedShift = Shift.builder()
                .shiftId(UUID.randomUUID())
                .event(allowedEvent)
                .jobType("Lễ tân sự kiện")
                .locationLat(10.7769)
                .locationLng(106.7009)
                .startTime(Instant.now().plus(24, ChronoUnit.HOURS))
                .endTime(Instant.now().plus(28, ChronoUnit.HOURS))
                .requiredWorkers(2)
                .confirmedWorkers(0)
                .remainingWorkers(2)
                .hourlyWage(BigDecimal.valueOf(40000))
                .status(ShiftStatus.ACTIVE)
                .build();
        DispatchProposal allowedProposal = DispatchProposal.builder()
                .proposalId(UUID.randomUUID())
                .shift(allowedShift)
                .worker(worker)
                .matchScore(BigDecimal.valueOf(91.0))
                .status(ProposalStatus.PENDING)
                .expiresAt(Instant.now().plus(2, ChronoUnit.HOURS))
                .build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(blockListService.getMutuallyBlockedUserIds(userId)).thenReturn(Set.of(blockedEoUserId));
        when(dispatchProposalRepository.findByWorker_WorkerIdAndStatusOrderByCreatedAtDesc(worker.getWorkerId(), ProposalStatus.PENDING))
                .thenReturn(List.of(pendingProposal, allowedProposal));

        List<JobProposalResponseDto> result = workerJobService.getMyProposals(userId);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getProposalId()).isEqualTo(allowedProposal.getProposalId());
    }

    @Test
    @DisplayName("UC89-1 - cancelAssignment() ghi nhận ReliabilityLog WORKER_CANCEL cho 3 mức thời gian (>24h: -5, 12-24h: -10, <12h: -20)")
    void cancelAssignment_RecordsReliabilityLogForAllTimeBands() {
        Instant fixedNow = Instant.parse("2026-06-01T10:00:00Z");

        try (org.mockito.MockedStatic<Instant> instantMock = mockStatic(Instant.class, CALLS_REAL_METHODS)) {
            instantMock.when(Instant::now).thenReturn(fixedNow);

            // Band 1: > 24h -> -5 (80 -> 75)
            ReliabilityLog logOver24h = runCancelAndCaptureLog(fixedNow.plus(30, ChronoUnit.HOURS), 80);
            assertThat(logOver24h.getReferenceType()).isEqualTo("WORKER_CANCEL");
            assertThat(logOver24h.getChangeAmount()).isEqualTo(-5);
            assertThat(logOver24h.getScoreBefore()).isEqualTo(80);
            assertThat(logOver24h.getScoreAfter()).isEqualTo(75);
            assertThat(logOver24h.getReason()).contains("24 giờ");

            // Band 2: 12h - 24h -> -10 (80 -> 70)
            ReliabilityLog log12To24h = runCancelAndCaptureLog(fixedNow.plus(16, ChronoUnit.HOURS), 80);
            assertThat(log12To24h.getReferenceType()).isEqualTo("WORKER_CANCEL");
            assertThat(log12To24h.getChangeAmount()).isEqualTo(-10);
            assertThat(log12To24h.getScoreBefore()).isEqualTo(80);
            assertThat(log12To24h.getScoreAfter()).isEqualTo(70);
            assertThat(log12To24h.getReason()).contains("12 đến dưới 24 giờ");

            // Band 3: < 12h -> -20 (80 -> 60)
            ReliabilityLog logUnder12h = runCancelAndCaptureLog(fixedNow.plus(6, ChronoUnit.HOURS), 80);
            assertThat(logUnder12h.getReferenceType()).isEqualTo("WORKER_CANCEL");
            assertThat(logUnder12h.getChangeAmount()).isEqualTo(-20);
            assertThat(logUnder12h.getScoreBefore()).isEqualTo(80);
            assertThat(logUnder12h.getScoreAfter()).isEqualTo(60);
            assertThat(logUnder12h.getReason()).contains("dưới 12 giờ");

            // Floor at 0: 10 - 20 -> 0, changeAmount = -10
            ReliabilityLog logFloored = runCancelAndCaptureLog(fixedNow.plus(2, ChronoUnit.HOURS), 10);
            assertThat(logFloored.getChangeAmount()).isEqualTo(-10);
            assertThat(logFloored.getScoreBefore()).isEqualTo(10);
            assertThat(logFloored.getScoreAfter()).isEqualTo(0);
        }
    }

    private ReliabilityLog runCancelAndCaptureLog(Instant startTime, int initialScore) {
        clearInvocations(reliabilityLogRepository);
        UUID assignmentId = UUID.randomUUID();
        worker.setReliabilityScore(initialScore);
        workerUser.setStatus(UserStatus.ACTIVE);
        activeShift.setStartTime(startTime);
        activeShift.setEndTime(startTime.plus(4, ChronoUnit.HOURS));
        activeShift.setConfirmedWorkers(1);
        activeShift.setRemainingWorkers(3);
        activeShift.setEmergency(false);

        ShiftAssignment sa = ShiftAssignment.builder()
                .assignmentId(assignmentId)
                .shift(activeShift)
                .worker(worker)
                .status(AssignmentStatus.CONFIRMED)
                .build();

        when(workerRepository.findByUser_UserId(userId)).thenReturn(Optional.of(worker));
        when(shiftAssignmentRepository.findById(assignmentId)).thenReturn(Optional.of(sa));

        workerJobService.cancelAssignment(userId, assignmentId, "Hủy ca kiểm tra ReliabilityLog");

        ArgumentCaptor<ReliabilityLog> captor = ArgumentCaptor.forClass(ReliabilityLog.class);
        verify(reliabilityLogRepository).save(captor.capture());
        ReliabilityLog captured = captor.getValue();
        assertThat(captured.getReferenceId()).isEqualTo(assignmentId);
        assertThat(captured.getWorker()).isEqualTo(worker);
        return captured;
    }
}
