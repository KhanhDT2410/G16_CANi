package com.cani.controller;

import com.cani.dto.dispute.*;
import com.cani.dto.response.ApiResponse;
import com.cani.security.SecurityUtils;
import com.cani.service.DisputeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * Controller Dispute — endpoint cho hai bên liên quan (Worker / Event
 * Organizer).
 * SRS UC-96 (nộp), UC-97/104 (xem chi tiết + lịch sử), UC-98 (bằng chứng),
 * UC-101 (kháng nghị).
 */
@Slf4j
@RestController
@RequestMapping({ "/api/v1/disputes", "/v1/disputes" })
@RequiredArgsConstructor
public class DisputeController {

    private final DisputeService disputeService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.cani.service.DisputeChatService disputeChatService;

    /**
     * UC-96: Nộp tranh chấp.
     * POST /api/v1/disputes
     */
    @PostMapping
    public ResponseEntity<ApiResponse<DisputeDetailResponseDto>> createDispute(
            @Valid @RequestBody CreateDisputeRequestDto request,
            Authentication authentication) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        DisputeDetailResponseDto response = disputeService.createDispute(userId, request);

        return ResponseEntity.ok(
                ApiResponse.ok(
                        response,
                        "Tranh chấp đã được tạo và chuyển đến bộ phận Chăm sóc khách hàng"
                )
        );
    }

    /**
     * UC-97: Xem chi tiết tranh chấp (2 bên liên quan / CC / Admin).
     * GET /api/v1/disputes/{id}
     */
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<DisputeDetailResponseDto>> getDisputeDetail(
            @PathVariable("id") UUID id,
            Authentication authentication) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        DisputeDetailResponseDto response = disputeService.getDisputeDetail(id, userId);

        return ResponseEntity.ok(
                ApiResponse.ok(
                        response,
                        "Lấy chi tiết tranh chấp thành công"
                )
        );
    }

    /**
     * UC-104: Lịch sử tranh chấp của người dùng.
     * GET /api/v1/disputes/my
     */
    @GetMapping("/my")
    public ResponseEntity<ApiResponse<List<DisputeDetailResponseDto>>> getMyDisputes(
            @RequestParam(name = "limit", defaultValue = "50") int limit,
            Authentication authentication) {
        int safeLimit = Math.max(1, Math.min(limit, 200));
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        List<DisputeDetailResponseDto> response = disputeService.getMyDisputes(userId, safeLimit);

        return ResponseEntity.ok(
                ApiResponse.ok(
                        response,
                        "Lấy lịch sử tranh chấp thành công"
                )
        );
    }

    /**
     * Danh sách ca làm việc liên quan để hiển thị trong dropdown tạo tranh chấp.
     * GET /api/v1/disputes/my-assignments
     */
    @GetMapping("/my-assignments")
    public ResponseEntity<ApiResponse<List<DisputeEligibleAssignmentDto>>> getMyEligibleAssignments(
            @RequestParam(required = false) com.cani.entity.enums.DisputeType type,
            Authentication authentication) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        List<DisputeEligibleAssignmentDto> response =
                disputeService.getEligibleAssignmentsForDispute(userId, type);

        return ResponseEntity.ok(
                ApiResponse.ok(
                        response,
                        "Lấy danh sách ca làm việc thành công"
                )
        );
    }

    /**
     * Tải lên tệp bằng chứng tranh chấp vào kho riêng tư (Private Bucket).
     * POST /api/v1/disputes/upload-evidence
     */
    @PostMapping(value = "/upload-evidence", consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<java.util.Map<String, String>>> uploadDisputeEvidence(
            @RequestParam("file") org.springframework.web.multipart.MultipartFile file,
            Authentication authentication) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        if (disputeChatService == null) {
            throw new com.cani.exception.BadRequestException("Dịch vụ lưu trữ bằng chứng chưa sẵn sàng.");
        }
        String url = disputeChatService.uploadAttachment(null, file, userId);
        return ResponseEntity.ok(ApiResponse.ok(java.util.Map.of("url", url), "Tải bằng chứng tranh chấp thành công"));
    }

    /**
     * UC-98: Nạp bằng chứng (bên liên quan).
     * POST /api/v1/disputes/{id}/evidence
     */
    @PostMapping("/{id}/evidence")
    public ResponseEntity<ApiResponse<DisputeDetailResponseDto>> addEvidence(
            @PathVariable("id") UUID id,
            @Valid @RequestBody AddDisputeEvidenceRequestDto request,
            Authentication authentication) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        DisputeDetailResponseDto response = disputeService.addEvidence(id, userId, request);

        return ResponseEntity.ok(
                ApiResponse.ok(
                        response,
                        "Đã nạp bằng chứng cho tranh chấp"
                )
        );
    }

    /**
     * UC-101: Kháng nghị quyết định CC lên Admin (BR-54: 7 ngày).
     * POST /api/v1/disputes/{id}/escalate
     */
    @PostMapping("/{id}/escalate")
    public ResponseEntity<ApiResponse<DisputeDetailResponseDto>> escalateDispute(
            @PathVariable("id") UUID id,
            @Valid @RequestBody EscalateDisputeRequestDto request,
            Authentication authentication) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        DisputeDetailResponseDto response = disputeService.escalateDispute(id, userId, request);

        return ResponseEntity.ok(
                ApiResponse.ok(
                        response,
                        "Đã kháng nghị lên quản trị viên. Quyết định cuối sẽ được thông báo sớm"
                )
        );
    }
}
