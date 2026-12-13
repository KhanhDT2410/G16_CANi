package com.cani.service.eo;

import com.cani.dto.team.AddMyTeamMemberRequestDto;
import com.cani.dto.team.MyTeamMemberResponseDto;
import com.cani.dto.team.UpdateMyTeamMemberRequestDto;
import com.cani.entity.EoWorker;
import com.cani.entity.EventOrganizer;
import com.cani.entity.Shift;
import com.cani.entity.ShiftAssignment;
import com.cani.entity.User;
import com.cani.entity.Worker;
import com.cani.entity.enums.AssignmentStatus;
import com.cani.entity.enums.SkillTier;
import com.cani.entity.enums.UserRole;
import com.cani.exception.BadRequestException;
import com.cani.exception.ResourceNotFoundException;
import com.cani.repository.EoWorkerRepository;
import com.cani.repository.EventOrganizerRepository;
import com.cani.repository.ShiftAssignmentRepository;
import com.cani.repository.UserRepository;
import com.cani.repository.WorkerRepository;
import com.cani.service.BlockListService;
import com.cani.service.MyTeamService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Unit Tests for MyTeamService (UC-65, UC-66, UC-67)")
class MyTeamServiceTest {

    @Mock
    private EoWorkerRepository eoWorkerRepository;

    @Mock
    private EventOrganizerRepository eventOrganizerRepository;

    @Mock
    private WorkerRepository workerRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private ShiftAssignmentRepository shiftAssignmentRepository;

    @Mock
    private BlockListService blockListService;

    @InjectMocks
    private MyTeamService myTeamService;

    private UUID eoUserId;
    private UUID eoId;
    private UUID workerId;
    private UUID workerUserId;

    private EventOrganizer mockEo;
    private Worker mockWorker;
    private User mockWorkerUser;
    private EoWorker mockEoWorker;

    @BeforeEach
    void setUp() {
        eoUserId = UUID.randomUUID();
        eoId = UUID.randomUUID();
        workerId = UUID.randomUUID();
        workerUserId = UUID.randomUUID();

        User mockEoUser = User.builder()
                .userId(eoUserId)
                .email("eo@cani.vn")
                .fullName("Công ty Sự kiện Sao Mai")
                .role(UserRole.EVENT_ORGANIZER)
                .build();

        mockEo = EventOrganizer.builder()
                .eoId(eoId)
                .user(mockEoUser)
                .companyName("Sao Mai Event")
                .build();

        mockWorkerUser = User.builder()
                .userId(workerUserId)
                .email("worker@cani.vn")
                .phone("0987654321")
                .fullName("Nguyễn Văn An")
                .avatarUrl("https://cani.vn/avatar/an.png")
                .role(UserRole.WORKER)
                .build();

        mockWorker = Worker.builder()
                .workerId(workerId)
                .user(mockWorkerUser)
                .fullName("Nguyễn Văn An")
                .skillTier(SkillTier.SILVER)
                .reliabilityScore(95)
                .ratingAvg(new BigDecimal("4.80"))
                .isOnline(true)
                .build();

        mockEoWorker = EoWorker.builder()
                .eoWorkerId(UUID.randomUUID())
                .eventOrganizer(mockEo)
                .worker(mockWorker)
                .internalNote("Thợ chăm chỉ, đúng giờ")
                .isFavorited(true)
                .isBlacklisted(false)
                .totalShiftsTogether(5)
                .completionRate(new BigDecimal("100.00"))
                .avgRatingGiven(new BigDecimal("5.00"))
                .lastWorkedAt(Instant.now())
                .build();

        ReflectionTestUtils.setField(myTeamService, "blockListService", blockListService);
    }

    @Nested
    @DisplayName("UC-65: Xem danh sách My Team (getMyTeam)")
    class GetMyTeamTests {

        @Test
        @DisplayName("Thành công: Trả về danh sách thành viên My Team đầy đủ thông tin")
        void getMyTeam_Success() {
            // Arrange
            when(eventOrganizerRepository.findByUser_UserId(eoUserId)).thenReturn(Optional.of(mockEo));
            when(eoWorkerRepository.findMyTeamMembers(eoId, "An", true)).thenReturn(List.of(mockEoWorker));

            // Act
            List<MyTeamMemberResponseDto> result = myTeamService.getMyTeam(eoUserId, "An", true);

            // Assert
            assertNotNull(result);
            assertEquals(1, result.size());
            MyTeamMemberResponseDto member = result.get(0);
            assertEquals(workerId, member.getWorkerId());
            assertEquals("Nguyễn Văn An", member.getFullName());
            assertEquals("0987654321", member.getPhone());
            assertEquals(SkillTier.SILVER, member.getSkillTier());
            assertEquals(95, member.getReliabilityScore());
            assertTrue(member.getIsFavorited());
            assertEquals("Thợ chăm chỉ, đúng giờ", member.getInternalNote());

            // Verify
            verify(eventOrganizerRepository, times(1)).findByUser_UserId(eoUserId);
            verify(eoWorkerRepository, times(1)).findMyTeamMembers(eoId, "An", true);
        }

        @Test
        @DisplayName("Thành công: Trả về danh sách rỗng khi chưa có thợ nào")
        void getMyTeam_EmptyList() {
            // Arrange
            when(eventOrganizerRepository.findByUser_UserId(eoUserId)).thenReturn(Optional.of(mockEo));
            when(eoWorkerRepository.findMyTeamMembers(eoId, null, null)).thenReturn(Collections.emptyList());

            // Act
            List<MyTeamMemberResponseDto> result = myTeamService.getMyTeam(eoUserId, null, null);

            // Assert
            assertNotNull(result);
            assertTrue(result.isEmpty());
        }

        @Test
        @DisplayName("Thất bại: EO không tồn tại ném ResourceNotFoundException")
        void getMyTeam_EoNotFound() {
            // Arrange
            when(eventOrganizerRepository.findByUser_UserId(eoUserId)).thenReturn(Optional.empty());

            // Act & Assert
            assertThrows(ResourceNotFoundException.class, () -> myTeamService.getMyTeam(eoUserId, null, null));
            verify(eoWorkerRepository, never()).findMyTeamMembers(any(), any(), any());
        }
    }

    @Nested
    @DisplayName("UC-66: Thêm Worker vào My Team (addWorkerToMyTeam)")
    class AddWorkerToMyTeamTests {

        @Test
        @DisplayName("Thành công: Thêm bằng workerId hợp lệ")
        void addWorker_Success_WithWorkerId() {
            // Arrange
            AddMyTeamMemberRequestDto request = AddMyTeamMemberRequestDto.builder()
                    .workerId(workerId)
                    .internalNote("Thợ phụ trách set âm thanh")
                    .isFavorited(true)
                    .build();

            when(eventOrganizerRepository.findByUser_UserId(eoUserId)).thenReturn(Optional.of(mockEo));
            when(workerRepository.findById(workerId)).thenReturn(Optional.of(mockWorker));
            when(eoWorkerRepository.existsByEventOrganizer_EoIdAndWorker_WorkerId(eoId, workerId)).thenReturn(false);
            when(eoWorkerRepository.save(any(EoWorker.class))).thenAnswer(invocation -> invocation.getArgument(0));

            // Act
            MyTeamMemberResponseDto result = myTeamService.addWorkerToMyTeam(eoUserId, request);

            // Assert
            assertNotNull(result);
            assertEquals(workerId, result.getWorkerId());
            assertEquals("Nguyễn Văn An", result.getFullName());
            assertEquals("Thợ phụ trách set âm thanh", result.getInternalNote());
            assertTrue(result.getIsFavorited());
            assertFalse(result.getIsBlacklisted());

            // Verify
            verify(eoWorkerRepository, times(1)).save(any(EoWorker.class));
        }

        @Test
        @DisplayName("Thành công: Thêm bằng số điện thoại khi không có workerId")
        void addWorker_Success_WithPhoneNumber() {
            // Arrange
            AddMyTeamMemberRequestDto request = AddMyTeamMemberRequestDto.builder()
                    .phone("0987654321")
                    .internalNote("Tìm kiếm qua SĐT")
                    .build();

            when(eventOrganizerRepository.findByUser_UserId(eoUserId)).thenReturn(Optional.of(mockEo));
            when(userRepository.findByPhone("0987654321")).thenReturn(Optional.of(mockWorkerUser));
            when(workerRepository.findByUser_UserId(workerUserId)).thenReturn(Optional.of(mockWorker));
            when(eoWorkerRepository.existsByEventOrganizer_EoIdAndWorker_WorkerId(eoId, workerId)).thenReturn(false);
            when(eoWorkerRepository.save(any(EoWorker.class))).thenAnswer(invocation -> invocation.getArgument(0));

            // Act
            MyTeamMemberResponseDto result = myTeamService.addWorkerToMyTeam(eoUserId, request);

            // Assert
            assertNotNull(result);
            assertEquals("Nguyễn Văn An", result.getFullName());
            verify(userRepository, times(1)).findByPhone("0987654321");
            verify(workerRepository, times(1)).findByUser_UserId(workerUserId);
        }

        @Test
        @DisplayName("Thất bại: Worker đã có trong My Team ném BadRequestException")
        void addWorker_AlreadyExists_ThrowsBadRequest() {
            // Arrange
            AddMyTeamMemberRequestDto request = AddMyTeamMemberRequestDto.builder()
                    .workerId(workerId)
                    .build();

            when(eventOrganizerRepository.findByUser_UserId(eoUserId)).thenReturn(Optional.of(mockEo));
            when(workerRepository.findById(workerId)).thenReturn(Optional.of(mockWorker));
            when(eoWorkerRepository.existsByEventOrganizer_EoIdAndWorker_WorkerId(eoId, workerId)).thenReturn(true);

            // Act & Assert
            BadRequestException ex = assertThrows(BadRequestException.class,
                    () -> myTeamService.addWorkerToMyTeam(eoUserId, request));
            assertTrue(ex.getMessage().contains("đã có trong danh sách nhân sự quen thuộc"));
            verify(eoWorkerRepository, never()).save(any());
        }

        @Test
        @DisplayName("Thất bại: Không truyền cả workerId lẫn phone ném BadRequestException")
        void addWorker_MissingIdentifier_ThrowsBadRequest() {
            // Arrange
            AddMyTeamMemberRequestDto request = AddMyTeamMemberRequestDto.builder().build();
            when(eventOrganizerRepository.findByUser_UserId(eoUserId)).thenReturn(Optional.of(mockEo));

            // Act & Assert
            assertThrows(BadRequestException.class, () -> myTeamService.addWorkerToMyTeam(eoUserId, request));
        }

        @Test
        @DisplayName("Thất bại: WorkerId không tồn tại ném ResourceNotFoundException")
        void addWorker_WorkerNotFound() {
            // Arrange
            AddMyTeamMemberRequestDto request = AddMyTeamMemberRequestDto.builder()
                    .workerId(workerId)
                    .build();
            when(eventOrganizerRepository.findByUser_UserId(eoUserId)).thenReturn(Optional.of(mockEo));
            when(workerRepository.findById(workerId)).thenReturn(Optional.empty());

            // Act & Assert
            assertThrows(ResourceNotFoundException.class, () -> myTeamService.addWorkerToMyTeam(eoUserId, request));
        }
    }

    @Nested
    @DisplayName("Cập nhật thông tin thành viên (updateMyTeamMember)")
    class UpdateMyTeamMemberTests {

        @Test
        @DisplayName("Thành công: Cập nhật ghi chú và gắn cờ blacklist")
        void updateMember_Success() {
            // Arrange
            UpdateMyTeamMemberRequestDto request = UpdateMyTeamMemberRequestDto.builder()
                    .internalNote("Thợ đến muộn, cần theo dõi thêm")
                    .isFavorited(false)
                    .isBlacklisted(true)
                    .build();

            when(eventOrganizerRepository.findByUser_UserId(eoUserId)).thenReturn(Optional.of(mockEo));
            when(eoWorkerRepository.findByEventOrganizer_EoIdAndWorker_WorkerId(eoId, workerId))
                    .thenReturn(Optional.of(mockEoWorker));
            when(eoWorkerRepository.save(any(EoWorker.class))).thenAnswer(invocation -> invocation.getArgument(0));

            // Act
            MyTeamMemberResponseDto result = myTeamService.updateMyTeamMember(eoUserId, workerId, request);

            // Assert
            assertNotNull(result);
            assertEquals("Thợ đến muộn, cần theo dõi thêm", result.getInternalNote());
            assertFalse(result.getIsFavorited());
            assertTrue(result.getIsBlacklisted());
            verify(eoWorkerRepository, times(1)).save(mockEoWorker);
        }

        @Test
        @DisplayName("Thất bại: Thành viên không trong team ném ResourceNotFoundException")
        void updateMember_NotFound() {
            // Arrange
            UpdateMyTeamMemberRequestDto request = UpdateMyTeamMemberRequestDto.builder().build();
            when(eventOrganizerRepository.findByUser_UserId(eoUserId)).thenReturn(Optional.of(mockEo));
            when(eoWorkerRepository.findByEventOrganizer_EoIdAndWorker_WorkerId(eoId, workerId))
                    .thenReturn(Optional.empty());

            // Act & Assert
            assertThrows(ResourceNotFoundException.class,
                    () -> myTeamService.updateMyTeamMember(eoUserId, workerId, request));
        }
    }

    @Nested
    @DisplayName("UC-67: Xóa Worker khỏi My Team (removeWorkerFromMyTeam)")
    class RemoveWorkerFromMyTeamTests {

        @Test
        @DisplayName("Thành công: Xóa êm dịu Worker khỏi My Team")
        void removeWorker_Success() {
            // Arrange
            when(eventOrganizerRepository.findByUser_UserId(eoUserId)).thenReturn(Optional.of(mockEo));
            when(eoWorkerRepository.findByEventOrganizer_EoIdAndWorker_WorkerId(eoId, workerId))
                    .thenReturn(Optional.of(mockEoWorker));

            // Act
            myTeamService.removeWorkerFromMyTeam(eoUserId, workerId);

            // Assert & Verify
            verify(eoWorkerRepository, times(1)).delete(mockEoWorker);
        }

        @Test
        @DisplayName("Thất bại: Xóa thợ không tồn tại trong team ném ResourceNotFoundException")
        void removeWorker_NotFound() {
            // Arrange
            when(eventOrganizerRepository.findByUser_UserId(eoUserId)).thenReturn(Optional.of(mockEo));
            when(eoWorkerRepository.findByEventOrganizer_EoIdAndWorker_WorkerId(eoId, workerId))
                    .thenReturn(Optional.empty());

            // Act & Assert
            assertThrows(ResourceNotFoundException.class,
                    () -> myTeamService.removeWorkerFromMyTeam(eoUserId, workerId));
            verify(eoWorkerRepository, never()).delete(any());
        }
    }

    @Nested
    @DisplayName("UC65-1: Cộng tác viên trước đây (getPastCollaborators)")
    class GetPastCollaboratorsTests {

        private Worker buildWorker(UUID id, UUID userId, String fullName, String phone, String email) {
            User user = User.builder()
                    .userId(userId)
                    .fullName(fullName)
                    .phone(phone)
                    .email(email)
                    .role(UserRole.WORKER)
                    .build();
            return Worker.builder()
                    .workerId(id)
                    .user(user)
                    .fullName(fullName)
                    .skillTier(SkillTier.GOLD)
                    .reliabilityScore(90)
                    .ratingAvg(new BigDecimal("4.50"))
                    .isOnline(false)
                    .build();
        }

        private ShiftAssignment buildCompletedAssignment(Worker worker) {
            Shift shift = Shift.builder()
                    .shiftId(UUID.randomUUID())
                    .jobType("Điều phối sự kiện")
                    .startTime(Instant.now())
                    .build();
            return ShiftAssignment.builder()
                    .assignmentId(UUID.randomUUID())
                    .shift(shift)
                    .worker(worker)
                    .status(AssignmentStatus.COMPLETED)
                    .createdAt(Instant.now())
                    .build();
        }

        @Test
        @DisplayName("Loại bỏ worker bị blacklist trong EoWorker dù có lịch sử COMPLETED")
        void getPastCollaborators_ExcludesBlacklistedWorker() {
            UUID blacklistedWorkerId = UUID.randomUUID();
            Worker blacklistedWorker = buildWorker(
                    blacklistedWorkerId, UUID.randomUUID(), "Trần Văn Bị Chặn", "0911222333", "blocked@cani.vn"
            );
            EoWorker blacklistedEoWorker = EoWorker.builder()
                    .eoWorkerId(UUID.randomUUID())
                    .eventOrganizer(mockEo)
                    .worker(blacklistedWorker)
                    .isBlacklisted(true)
                    .isFavorited(false)
                    .build();

            UUID unsavedWorkerId = UUID.randomUUID();
            Worker unsavedWorker = buildWorker(
                    unsavedWorkerId, UUID.randomUUID(), "Lê Thị Mới", "0933444555", "moi@cani.vn"
            );

            when(eventOrganizerRepository.findByUser_UserId(eoUserId)).thenReturn(Optional.of(mockEo));
            when(shiftAssignmentRepository.findCollaboratedWorkersByEoId(eq(eoId), anyList()))
                    .thenReturn(List.of(
                            buildCompletedAssignment(mockWorker),
                            buildCompletedAssignment(blacklistedWorker),
                            buildCompletedAssignment(unsavedWorker)
                    ));
            when(eoWorkerRepository.findByEventOrganizer_EoId(eoId))
                    .thenReturn(List.of(mockEoWorker, blacklistedEoWorker));
            when(blockListService.getMutuallyBlockedUserIds(eoUserId)).thenReturn(Collections.emptySet());

            List<MyTeamMemberResponseDto> result = myTeamService.getPastCollaborators(eoUserId, null);

            assertEquals(2, result.size());
            List<UUID> returnedIds = result.stream().map(MyTeamMemberResponseDto::getWorkerId).toList();
            assertTrue(returnedIds.contains(workerId));
            assertTrue(returnedIds.contains(unsavedWorkerId));
            assertFalse(returnedIds.contains(blacklistedWorkerId));
        }

        @Test
        @DisplayName("Chuẩn hóa tìm kiếm SĐT Việt Nam (0 / 84 / +84) trong getPastCollaborators")
        void getPastCollaborators_NormalizesVietnamesePhoneSearch() {
            UUID intlWorkerId = UUID.randomUUID();
            Worker intlWorker = buildWorker(
                    intlWorkerId, UUID.randomUUID(), "Phạm Quốc tế", "+84912345678", "intl@cani.vn"
            );
            UUID otherWorkerId = UUID.randomUUID();
            Worker otherWorker = buildWorker(
                    otherWorkerId, UUID.randomUUID(), "Ngô Văn Khác", "0900111222", "khac@cani.vn"
            );

            when(eventOrganizerRepository.findByUser_UserId(eoUserId)).thenReturn(Optional.of(mockEo));
            when(shiftAssignmentRepository.findCollaboratedWorkersByEoId(eq(eoId), anyList()))
                    .thenReturn(List.of(
                            buildCompletedAssignment(mockWorker),
                            buildCompletedAssignment(intlWorker),
                            buildCompletedAssignment(otherWorker)
                    ));
            when(eoWorkerRepository.findByEventOrganizer_EoId(eoId)).thenReturn(List.of(mockEoWorker));
            when(blockListService.getMutuallyBlockedUserIds(eoUserId)).thenReturn(Collections.emptySet());

            // Tìm "+84987654321" khớp với "0987654321"
            List<MyTeamMemberResponseDto> plus84Result =
                    myTeamService.getPastCollaborators(eoUserId, "+84987654321");
            assertEquals(1, plus84Result.size());
            assertEquals(workerId, plus84Result.get(0).getWorkerId());

            // Tìm "84987654321" hoặc "+84 987 654 321" khớp với "0987654321"
            List<MyTeamMemberResponseDto> spaced84Result =
                    myTeamService.getPastCollaborators(eoUserId, "+84 987 654 321");
            assertEquals(1, spaced84Result.size());
            assertEquals(workerId, spaced84Result.get(0).getWorkerId());

            // Tìm "0912345678" khớp với "+84912345678"
            List<MyTeamMemberResponseDto> localZeroResult =
                    myTeamService.getPastCollaborators(eoUserId, "0912345678");
            assertEquals(1, localZeroResult.size());
            assertEquals(intlWorkerId, localZeroResult.get(0).getWorkerId());
        }

        @Test
        @DisplayName("Loại bỏ worker nằm trong block_list hai chiều (BR-83)")
        void getPastCollaborators_ExcludesMutuallyBlockedWorker() {
            UUID blockedUserId = UUID.randomUUID();
            UUID blockedWorkerId = UUID.randomUUID();
            Worker blockedWorker = buildWorker(
                    blockedWorkerId, blockedUserId, "Worker BlockList", "0977888999", "bl@cani.vn"
            );

            when(eventOrganizerRepository.findByUser_UserId(eoUserId)).thenReturn(Optional.of(mockEo));
            when(shiftAssignmentRepository.findCollaboratedWorkersByEoId(eq(eoId), anyList()))
                    .thenReturn(List.of(
                            buildCompletedAssignment(mockWorker),
                            buildCompletedAssignment(blockedWorker)
                    ));
            when(eoWorkerRepository.findByEventOrganizer_EoId(eoId)).thenReturn(List.of(mockEoWorker));
            when(blockListService.getMutuallyBlockedUserIds(eoUserId)).thenReturn(Set.of(blockedUserId));

            List<MyTeamMemberResponseDto> result = myTeamService.getPastCollaborators(eoUserId, null);

            assertEquals(1, result.size());
            assertEquals(workerId, result.get(0).getWorkerId());
        }
    }

    @Nested
    @DisplayName("UC65-1: Tìm kiếm Worker toàn hệ thống (searchWorkers)")
    class SearchWorkersTests {

        @Test
        @DisplayName("Loại bỏ worker bị blacklist trong EoWorker và chuẩn hóa SĐT +84 -> 0")
        void searchWorkers_ExcludesBlacklistedWorker() {
            UUID blacklistedWorkerId = UUID.randomUUID();
            User blacklistedUser = User.builder()
                    .userId(UUID.randomUUID())
                    .phone("0987654322")
                    .email("blacklisted@cani.vn")
                    .fullName("Nguyễn Blacklist")
                    .role(UserRole.WORKER)
                    .build();
            Worker blacklistedWorker = Worker.builder()
                    .workerId(blacklistedWorkerId)
                    .user(blacklistedUser)
                    .fullName("Nguyễn Blacklist")
                    .skillTier(SkillTier.BRONZE)
                    .isOnline(false)
                    .build();
            EoWorker blacklistedEoWorker = EoWorker.builder()
                    .eoWorkerId(UUID.randomUUID())
                    .eventOrganizer(mockEo)
                    .worker(blacklistedWorker)
                    .isBlacklisted(true)
                    .build();

            when(eventOrganizerRepository.findByUser_UserId(eoUserId)).thenReturn(Optional.of(mockEo));
            when(eoWorkerRepository.findByEventOrganizer_EoId(eoId))
                    .thenReturn(List.of(mockEoWorker, blacklistedEoWorker));
            when(blockListService.getMutuallyBlockedUserIds(eoUserId)).thenReturn(Collections.emptySet());
            when(workerRepository.searchWorkersByKeyword("+8498765432", "098765432"))
                    .thenReturn(List.of(mockWorker, blacklistedWorker));

            List<MyTeamMemberResponseDto> result = myTeamService.searchWorkers(eoUserId, "+8498765432");

            assertEquals(1, result.size());
            assertEquals(workerId, result.get(0).getWorkerId());
            assertTrue(result.get(0).getIsSavedInMyTeam());
            verify(workerRepository).searchWorkersByKeyword("+8498765432", "098765432");
        }

        @Test
        @DisplayName("Loại bỏ worker bị chặn hai chiều trong block_list khi searchWorkers")
        void searchWorkers_ExcludesMutuallyBlockedWorker() {
            UUID blockedUserId = UUID.randomUUID();
            Worker blockedWorker = Worker.builder()
                    .workerId(UUID.randomUUID())
                    .user(User.builder()
                            .userId(blockedUserId)
                            .phone("0987654399")
                            .fullName("Blocked User")
                            .role(UserRole.WORKER)
                            .build())
                    .fullName("Blocked User")
                    .isOnline(false)
                    .build();

            when(eventOrganizerRepository.findByUser_UserId(eoUserId)).thenReturn(Optional.of(mockEo));
            when(eoWorkerRepository.findByEventOrganizer_EoId(eoId)).thenReturn(List.of(mockEoWorker));
            when(blockListService.getMutuallyBlockedUserIds(eoUserId)).thenReturn(Set.of(blockedUserId));
            when(workerRepository.searchWorkersByKeyword("09876543", "849876543"))
                    .thenReturn(List.of(mockWorker, blockedWorker));

            List<MyTeamMemberResponseDto> result = myTeamService.searchWorkers(eoUserId, "09876543");

            assertEquals(1, result.size());
            assertEquals(workerId, result.get(0).getWorkerId());
        }
    }
}
