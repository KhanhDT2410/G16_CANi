package com.cani.controller;

import com.cani.dto.admin.user.AdminAdjustReliabilityRequestDto;
import com.cani.dto.admin.user.AdminAdjustReliabilityResponseDto;
import com.cani.dto.admin.user.UpdateUserStatusRequestDto;
import com.cani.dto.admin.user.UserDetailResponseDto;
import com.cani.dto.admin.user.UserFilterRequest;
import com.cani.dto.admin.user.UserSummaryResponseDto;
import com.cani.dto.admin.user.UserViolationHistoryResponseDto;
import com.cani.dto.response.ApiResponse;
import com.cani.dto.response.PageResponse;
import com.cani.entity.User;
import com.cani.entity.enums.UserRole;
import com.cani.entity.enums.UserStatus;
import com.cani.service.AdminUserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * Controller phục vụ UC-87: Quản trị Người dùng (User Management) dành cho Admin.
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/admin/users")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminUserController {

    private final AdminUserService adminUserService;

    /**
     * API 1: Lấy danh sách người dùng có phân trang, tìm kiếm theo tên/email/phone, lọc theo role và trạng thái.
     * GET /api/v1/admin/users
     */
    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<UserSummaryResponseDto>>> getUsers(
            @RequestParam(value = "search", required = false) String search,
            @RequestParam(value = "role", required = false) UserRole role,
            @RequestParam(value = "status", required = false) UserStatus status,
            @PageableDefault(
                    page = 0,
                    size = 10,
                    sort = "createdAt",
                    direction = Sort.Direction.DESC
            ) Pageable pageable
    ) {
        // Khởi tạo bộ lọc tìm kiếm người dùng và truy vấn danh sách có phân trang
        UserFilterRequest filter = UserFilterRequest.builder()
                .search(search)
                .role(role)
                .status(status)
                .build();

        PageResponse<UserSummaryResponseDto> response = adminUserService.getUsers(filter, pageable);

        return ResponseEntity.ok(
                ApiResponse.ok(
                        response,
                        "Lấy danh sách người dùng thành công"
                )
        );
    }

    /**
     * API 2: Xem chi tiết thông tin tài khoản người dùng kèm thông tin mở rộng theo vai trò (Worker / Event Organizer).
     * GET /api/v1/admin/users/{id}
     */
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<UserDetailResponseDto>> getUserById(
            @PathVariable("id") UUID id
    ) {
        // Lấy thông tin chi tiết tài khoản kèm hồ sơ Worker/EO tương ứng
        UserDetailResponseDto response = adminUserService.getUserById(id);

        return ResponseEntity.ok(
                ApiResponse.ok(
                        response,
                        "Lấy thông tin chi tiết người dùng thành công"
                )
        );
    }

    @PatchMapping("/{id}/reliability-score")
    public ResponseEntity<ApiResponse<UserDetailResponseDto>> adjustWorkerReliabilityScore(
            @PathVariable("id") UUID id,
            @RequestBody java.util.Map<String, Object> body,
            Authentication authentication
    ) {
        UUID adminUserId = resolveAdminId(authentication);
        Object rawScore = body != null ? body.get("reliabilityScore") : null;
        Integer targetScore = rawScore instanceof Number
                ? ((Number) rawScore).intValue()
                : (rawScore != null ? Integer.valueOf(String.valueOf(rawScore)) : null);
        String reason = body != null && body.get("reason") != null ? String.valueOf(body.get("reason")) : null;

        UserDetailResponseDto updatedUser =
                adminUserService.adjustWorkerReliabilityScore(id, adminUserId, targetScore, reason);

        return ResponseEntity.ok(
                ApiResponse.ok(
                        updatedUser,
                        "Cập nhật điểm uy tín người dùng thành công"
                )
        );
    }

    /**
     * API 3: Cập nhật trạng thái tài khoản (Khóa LOCKED / Mở khóa ACTIVE) kèm lý do.
     * PATCH /api/v1/admin/users/{id}/status
     */
    @PatchMapping("/{id}/status")
    public ResponseEntity<ApiResponse<UserDetailResponseDto>> updateUserStatus(
            @PathVariable("id") UUID id,
            @Valid @RequestBody UpdateUserStatusRequestDto request,
            Authentication authentication
    ) {
        // Xác định ID Admin từ JWT principal và cập nhật trạng thái tài khoản (Khóa/Mở khóa)
        UUID adminUserId = resolveAdminId(authentication);
        UserDetailResponseDto updatedUser =
                adminUserService.updateUserStatus(id, adminUserId, request);

        String actionDesc = request.getStatus() == UserStatus.LOCKED
                ? "Khóa tài khoản"
                : "Mở khóa / Cập nhật trạng thái tài khoản";

        return ResponseEntity.ok(
                ApiResponse.ok(
                        updatedUser,
                        actionDesc + " người dùng thành công"
                )
        );
    }

    /**
     * API 4: Admin điều chỉnh điểm uy tín RS của Worker mức tùy ý.
     * POST /api/v1/admin/users/{userId}/reliability
     */
    @PostMapping("/{userId}/reliability")
    public ResponseEntity<ApiResponse<AdminAdjustReliabilityResponseDto>> adjustReliabilityScore(
            @PathVariable("userId") UUID userId,
            @Valid @RequestBody AdminAdjustReliabilityRequestDto request,
            Authentication authentication
    ) {
        // Xác định ID Admin từ JWT principal và điều chỉnh điểm uy tín RS của Worker
        UUID adminUserId = resolveAdminId(authentication);
        AdminAdjustReliabilityResponseDto response =
                adminUserService.adjustReliabilityScore(userId, adminUserId, request);

        return ResponseEntity.ok(
                ApiResponse.ok(
                        response,
                        "Điều chỉnh điểm uy tín thành công"
                )
        );
    }

    /**
     * API 5: Lấy lịch sử vi phạm của người dùng trong N ngày (để CC/Admin đếm tái phạm 60/90 ngày).
     * GET /api/v1/admin/users/{userId}/violation-history?days=60
     */
    @GetMapping("/{userId}/violation-history")
    public ResponseEntity<ApiResponse<UserViolationHistoryResponseDto>> getViolationHistory(
            @PathVariable("userId") UUID userId,
            @RequestParam(value = "days", defaultValue = "60") int days
    ) {
        // Lấy lịch sử vi phạm của người dùng trong N ngày gần nhất
        UserViolationHistoryResponseDto response = adminUserService.getViolationHistory(userId, days);

        return ResponseEntity.ok(
                ApiResponse.ok(
                        response,
                        "Lấy lịch sử vi phạm thành công"
                )
        );
    }

    private UUID resolveAdminId(Authentication authentication) {
        if (authentication != null && authentication.getPrincipal() instanceof User u) {
            return u.getUserId();
        }
        if (authentication != null && authentication.getName() != null) {
            try {
                return UUID.fromString(authentication.getName());
            } catch (Exception ignored) {
            }
        }
        return null;
    }
}
