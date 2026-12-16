package com.cani.controller;

import com.cani.dto.dispute.*;
import com.cani.dto.response.ApiResponse;
import com.cani.entity.User;
import com.cani.service.DisputeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * Controller Dispute — phía Customer Care & Admin (SRS UC-99/100/102/109).
 * UC-100 (CC ra quyết định) và UC-102 (Admin final decision) dùng chung
 * {@link DisputeService#issueDecision} — service tự kiểm tra role + trạng thái hợp lệ.
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/admin/disputes")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN', 'CUSTOMER_CARE')")
public class AdminDisputeController {

    private final DisputeService disputeService;

    /**
     * UC-109: Hàng đợi tranh chấp chưa xử lý (ưu tiên theo BR-57).
     * Bao gồm cả đơn ESCALATED để Admin ra quyết định cuối (UC-102).
     * GET /api/v1/admin/disputes/queue
     */
    @GetMapping("/queue")
    public ResponseEntity<ApiResponse<List<DisputeQueueItemDto>>> getQueue(
            @RequestParam(name = "limit", defaultValue = "50") int limit
    ) {
        int safeLimit = Math.max(1, Math.min(limit, 200));
        // Lấy danh sách hàng đợi tranh chấp chưa xử lý (ưu tiên theo SLA, giới hạn theo UC-109)
        List<DisputeQueueItemDto> queue = disputeService.getDisputeQueue(safeLimit);

        return ResponseEntity.ok(
                ApiResponse.ok(
                        queue,
                        "Lấy hàng đợi tranh chấp thành công"
                )
        );
    }

    /**
     * Danh sách tranh chấp đã giải quyết / hoàn thiện (RESOLVED, FINAL_RESOLVED, UNVERIFIED).
     * GET /api/v1/admin/disputes/resolved
     */
    @GetMapping("/resolved")
    public ResponseEntity<ApiResponse<List<DisputeQueueItemDto>>> getResolvedDisputes(
            @RequestParam(name = "limit", defaultValue = "50") int limit
    ) {
        int safeLimit = Math.max(1, Math.min(limit, 200));
        // Lấy danh sách tranh chấp đã giải quyết xong
        List<DisputeQueueItemDto> resolved = disputeService.getResolvedDisputes(safeLimit);

        return ResponseEntity.ok(
                ApiResponse.ok(
                        resolved,
                        "Lấy danh sách tranh chấp đã giải quyết thành công"
                )
        );
    }

    /**
     * UC-109 (phân tầng CC): Hàng đợi chỉ gồm đơn đang được giao cho CC này.
     * GET /api/v1/admin/disputes/queue/mine
     */
    @GetMapping("/queue/mine")
    public ResponseEntity<ApiResponse<List<DisputeQueueItemDto>>> getMyQueue(
            @RequestParam(name = "limit", defaultValue = "50") int limit,
            Authentication authentication
    ) {
        int safeLimit = Math.max(1, Math.min(limit, 200));
        // Lấy danh sách tranh chấp đang được giao riêng cho CC hiện tại
        UUID actorId = currentUserId(authentication);

        List<DisputeQueueItemDto> queue = disputeService.getDisputeQueueForCc(actorId, safeLimit);

        return ResponseEntity.ok(
                ApiResponse.ok(
                        queue,
                        "Lấy hàng đợi tranh chấp được giao thành công"
                )
        );
    }

    /**
     * UC-99: Danh sách nhân sự Customer Care để chuyển đơn.
     * GET /api/v1/admin/disputes/customer-care-staff
     */
    @GetMapping("/customer-care-staff")
    public ResponseEntity<ApiResponse<List<CustomerCareStaffDto>>> getCustomerCareStaff() {
        // Lấy danh sách nhân sự Chăm sóc khách hàng để phân công/chuyển đơn
        List<CustomerCareStaffDto> staff = disputeService.getCustomerCareStaff();

        return ResponseEntity.ok(
                ApiResponse.ok(
                        staff,
                        "Lấy danh sách nhân sự Chăm sóc khách hàng thành công"
                )
        );
    }

    /**
     * UC-99: CC tự nhận đơn hoặc chuyển cho CC khác (chuyển đơn → INVESTIGATING nếu đang OPEN).
     * POST /api/v1/admin/disputes/{id}/assign
     */
    @PostMapping("/{id}/assign")
    public ResponseEntity<ApiResponse<DisputeDetailResponseDto>> assign(
            @PathVariable("id") UUID id,
            @RequestBody(required = false) AssignDisputeRequestDto request,
            Authentication authentication
    ) {
        // Xác định người thao tác và phân công tranh chấp cho CC
        UUID actorId = currentUserId(authentication);
        UUID target = request != null ? request.getTargetCcUserId() : null;

        DisputeDetailResponseDto response = disputeService.assignDispute(actorId, id, target);

        return ResponseEntity.ok(
                ApiResponse.ok(
                        response,
                        "Đã phân công tranh chấp thành công"
                )
        );
    }

    /**
     * UC-100 (CC) / UC-102 (Admin): Ra quyết định xử lý tranh chấp.
     * POST /api/v1/admin/disputes/{id}/decision
     */
    @PostMapping("/{id}/decision")
    public ResponseEntity<ApiResponse<DisputeDetailResponseDto>> issueDecision(
            @PathVariable("id") UUID id,
            @Valid @RequestBody IssueDecisionRequestDto request,
            Authentication authentication
    ) {
        // Ghi nhận quyết định xử lý tranh chấp (CC cấp 1 hoặc Admin cấp cuối)
        UUID actorId = currentUserId(authentication);

        DisputeDetailResponseDto response = disputeService.issueDecision(actorId, id, request);

        return ResponseEntity.ok(
                ApiResponse.ok(
                        response,
                        "Đã ghi nhận quyết định xử lý tranh chấp"
                )
        );
    }

    /**
     * Lấy danh sách và đếm số Strike của Nhà tổ chức sự kiện liên quan trong 90 ngày.
     * GET /api/v1/admin/disputes/{id}/eo-strikes
     */
    @GetMapping("/{id}/eo-strikes")
    public ResponseEntity<ApiResponse<EoStrikeSummaryDto>> getEoStrikes(
            @PathVariable("id") UUID id
    ) {
        // Lấy thống kê số lần vi phạm (Strike) của EO liên quan trong 90 ngày
        EoStrikeSummaryDto summary = disputeService.getEoStrikesForDispute(id);

        return ResponseEntity.ok(
                ApiResponse.ok(
                        summary,
                        "Lấy thông tin strike của Nhà tổ chức thành công"
                )
        );
    }

    private UUID currentUserId(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof User u)) {
            return null;
        }
        return u.getUserId();
    }
}
