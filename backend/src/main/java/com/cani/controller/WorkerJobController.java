package com.cani.controller;

import com.cani.dto.response.ApiResponse;
import com.cani.dto.response.PageResponse;
import com.cani.dto.worker.*;
import com.cani.entity.Worker;
import com.cani.entity.enums.AssignmentStatus;
import com.cani.security.SecurityUtils;
import com.cani.service.WorkerJobService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@Slf4j
@RestController
@RequestMapping("/api/v1/workers")
@RequiredArgsConstructor
public class WorkerJobController {

    private final WorkerJobService workerJobService;

    /**
     * Worker bật / tắt nút "Bắt đầu kiếm việc" (Online Status)
     */
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN')")
    @PostMapping("/status")
    public ResponseEntity<ApiResponse<Boolean>> setOnlineStatus(
            @Valid @RequestBody WorkerOnlineStatusRequestDto request,
            Authentication authentication
    ) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        Worker worker = workerJobService.setOnlineStatus(userId, request);
        String msg = Boolean.TRUE.equals(worker.getIsOnline())
                ? "Đã bật chế độ 'Bắt đầu kiếm việc'. Hệ thống sẽ tự động ghép nối và gửi đề xuất việc làm phù hợp cho bạn."
                : "Đã tắt chế độ kiếm việc. Bạn sẽ tạm thời không nhận thêm đề xuất mới.";
        return ResponseEntity.ok(ApiResponse.ok(worker.getIsOnline(), msg));
    }

    /**
     * Danh sách các đề xuất việc làm đang chờ Worker phản hồi (Proposals)
     */
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN')")
    @GetMapping("/proposals")
    public ResponseEntity<ApiResponse<List<JobProposalResponseDto>>> getMyProposals(
            Authentication authentication
    ) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        List<JobProposalResponseDto> proposals = workerJobService.getMyProposals(userId);
        return ResponseEntity.ok(ApiResponse.ok(proposals, "Lấy danh sách đề xuất việc làm thành công"));
    }

    /**
     * Worker chấp nhận lời mời làm việc (Accept Job Proposal)
     */
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN')")
    @PostMapping("/proposals/{proposalId}/accept")
    public ResponseEntity<ApiResponse<ShiftAssignmentResponseDto>> acceptProposal(
            @PathVariable("proposalId") UUID proposalId,
            Authentication authentication
    ) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        ShiftAssignmentResponseDto assignment = workerJobService.acceptProposal(userId, proposalId);
        return ResponseEntity.ok(ApiResponse.ok(assignment, "Chúc mừng! Bạn đã nhận thành công ca làm việc. Vui lòng có mặt đúng giờ theo yêu cầu của sự kiện."));
    }

    /**
     * Worker từ chối lời mời làm việc (Reject Job Proposal)
     */
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN')")
    @PostMapping("/proposals/{proposalId}/reject")
    public ResponseEntity<ApiResponse<Void>> rejectProposal(
            @PathVariable("proposalId") UUID proposalId,
            @RequestParam(value = "reason", required = false) String reason,
            Authentication authentication
    ) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        workerJobService.rejectProposal(userId, proposalId, reason);
        return ResponseEntity.ok(ApiResponse.ok(null, "Đã từ chối đề xuất việc làm thành công."));
    }

    /**
     * Lịch làm việc của tôi (Các ca làm việc đã xác nhận)
     */
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN')")
    @GetMapping("/assignments")
    public ResponseEntity<ApiResponse<List<ShiftAssignmentResponseDto>>> getMyAssignments(
            Authentication authentication
    ) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        List<ShiftAssignmentResponseDto> assignments = workerJobService.getMyAssignments(userId);
        return ResponseEntity.ok(ApiResponse.ok(assignments, "Lấy lịch làm việc thành công"));
    }

    /**
     * Lịch sử ca làm việc đã hoàn thành / kết thúc của Worker (Hỗ trợ phân trang và lọc trạng thái)
     */
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN')")
    @GetMapping("/assignments/history")
    public ResponseEntity<ApiResponse<PageResponse<ShiftAssignmentResponseDto>>> getAssignmentHistory(
            @RequestParam(value = "status", required = false) AssignmentStatus status,
            @PageableDefault(page = 0, size = 10, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable,
            Authentication authentication
    ) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        Page<ShiftAssignmentResponseDto> pageResult = workerJobService.getAssignmentHistory(userId, status, pageable);
        return ResponseEntity.ok(ApiResponse.ok(PageResponse.from(pageResult), "Lấy lịch sử ca làm việc thành công"));
    }

    /**
     * Worker quét QR Check-in điểm danh vào ca làm việc
     */
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN')")
    @PostMapping("/assignments/{assignmentId}/checkin")
    public ResponseEntity<ApiResponse<AttendanceCheckResponseDto>> checkin(
            @PathVariable("assignmentId") UUID assignmentId,
            @RequestBody AttendanceCheckRequestDto request,
            Authentication authentication
    ) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        AttendanceCheckResponseDto response = workerJobService.checkinAssignment(userId, assignmentId, request);
        return ResponseEntity.ok(ApiResponse.ok(response, response.getMessage()));
    }

    /**
     * Worker quét QR Check-out hoàn thành ca làm việc
     */
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN')")
    @PostMapping("/assignments/{assignmentId}/checkout")
    public ResponseEntity<ApiResponse<AttendanceCheckResponseDto>> checkout(
            @PathVariable("assignmentId") UUID assignmentId,
            @RequestBody AttendanceCheckRequestDto request,
            Authentication authentication
    ) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        AttendanceCheckResponseDto response = workerJobService.checkoutAssignment(userId, assignmentId, request);
        return ResponseEntity.ok(ApiResponse.ok(response, response.getMessage()));
    }

    /**
     * Quét và tìm kiếm các ca làm việc xung quanh vị trí Worker trên bản đồ (Job Radar Map)
     */
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN')")
    @GetMapping("/shifts/nearby")
    public ResponseEntity<ApiResponse<List<NearbyShiftResponseDto>>> getNearbyShifts(
            @RequestParam(value = "lat", required = false) Double lat,
            @RequestParam(value = "lng", required = false) Double lng,
            @RequestParam(value = "radiusKm", required = false, defaultValue = "15.0") Double radiusKm,
            Authentication authentication
    ) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        List<NearbyShiftResponseDto> shifts = workerJobService.getNearbyShifts(userId, lat, lng, radiusKm);
        return ResponseEntity.ok(ApiResponse.ok(shifts, "Quét tìm ca làm việc xung quanh thành công (Tìm thấy " + shifts.size() + " ca)"));
    }

    /**
     * Worker ứng tuyển trực tiếp vào ca làm việc từ Job Radar Map
     */
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN')")
    @PostMapping("/shifts/{shiftId}/apply")
    public ResponseEntity<ApiResponse<ShiftAssignmentResponseDto>> applyForShift(
            @PathVariable("shiftId") UUID shiftId,
            Authentication authentication
    ) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        ShiftAssignmentResponseDto assignment = workerJobService.applyForShift(userId, shiftId);
        return ResponseEntity.ok(ApiResponse.ok(assignment, "Ứng tuyển thành công! Ca làm đã được thêm vào Lịch làm việc của bạn."));
    }

    /**
     * UC-25: Lấy danh sách lịch rảnh tuần của Worker
     */
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN')")
    @GetMapping("/availability")
    public ResponseEntity<ApiResponse<List<WorkerAvailabilityDto>>> getAvailability(
            Authentication authentication
    ) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        List<WorkerAvailabilityDto> list = workerJobService.getWorkerAvailability(userId);
        return ResponseEntity.ok(ApiResponse.ok(list, "Lấy danh sách lịch rảnh thành công"));
    }

    /**
     * UC-25: Cập nhật lịch rảnh tuần của Worker (Atomic Replace)
     */
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN')")
    @PutMapping("/availability")
    public ResponseEntity<ApiResponse<List<WorkerAvailabilityDto>>> updateAvailability(
            @Valid @RequestBody UpdateAvailabilityRequestDto request,
            Authentication authentication
    ) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        List<WorkerAvailabilityDto> list = workerJobService.updateWorkerAvailability(userId, request);
        return ResponseEntity.ok(ApiResponse.ok(list, "Cập nhật lịch rảnh tuần thành công"));
    }

    /**
     * UC-26 & UC-34: Lấy cài đặt bán kính tìm việc và mức lương mong muốn
     */
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN')")
    @GetMapping("/preferences")
    public ResponseEntity<ApiResponse<WorkerPreferencesDto>> getPreferences(
            Authentication authentication
    ) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        WorkerPreferencesDto prefs = workerJobService.getWorkerPreferences(userId);
        return ResponseEntity.ok(ApiResponse.ok(prefs, "Lấy thông tin tiêu chí tìm việc thành công"));
    }

    /**
     * UC-26 & UC-34: Cập nhật tiêu chí tìm việc (Bán kính, lương, địa chỉ)
     */
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN')")
    @PutMapping("/preferences")
    public ResponseEntity<ApiResponse<WorkerPreferencesDto>> updatePreferences(
            @Valid @RequestBody WorkerPreferencesDto request,
            Authentication authentication
    ) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        WorkerPreferencesDto prefs = workerJobService.updateWorkerPreferences(userId, request);
        return ResponseEntity.ok(ApiResponse.ok(prefs, "Cập nhật tiêu chí tìm việc thành công"));
    }

    /**
     * UC-37 (WBS 100.0): Worker xem thông tin kinh nghiệm làm việc và hồ sơ nghề nghiệp
     */
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN')")
    @GetMapping("/experience")
    public ResponseEntity<ApiResponse<WorkerExperienceDto>> getExperience(Authentication authentication) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        WorkerExperienceDto exp = workerJobService.getWorkerExperience(userId);
        return ResponseEntity.ok(ApiResponse.ok(exp, "Lấy thông tin kinh nghiệm làm việc thành công"));
    }

    /**
     * UC-37 (WBS 100.0): Worker cập nhật số năm kinh nghiệm và giới thiệu bản thân
     */
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN')")
    @PutMapping("/experience")
    public ResponseEntity<ApiResponse<WorkerExperienceDto>> updateExperience(
            @Valid @RequestBody WorkerExperienceDto request,
            Authentication authentication
    ) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        WorkerExperienceDto exp = workerJobService.updateWorkerExperience(userId, request);
        return ResponseEntity.ok(ApiResponse.ok(exp, "Cập nhật hồ sơ kinh nghiệm làm việc thành công"));
    }

    /**
     * UC-BANK (Mục 11 & 12 SRS): Worker xem thông tin tài khoản ngân hàng thụ hưởng (VietQR)
     */
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN')")
    @GetMapping({"/bank-account", "/me/bank-account"})
    public ResponseEntity<ApiResponse<WorkerBankAccountDto>> getBankAccount(Authentication authentication) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        WorkerBankAccountDto dto = workerJobService.getBankAccount(userId);
        return ResponseEntity.ok(ApiResponse.ok(dto, "Lấy thông tin tài khoản ngân hàng thành công"));
    }

    /**
     * UC-BANK (Mục 11 & 12 SRS): Worker cập nhật thông tin tài khoản ngân hàng nhận thù lao
     */
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN')")
    @PutMapping({"/bank-account", "/me/bank-account"})
    public ResponseEntity<ApiResponse<WorkerBankAccountDto>> updateBankAccount(
            @Valid @RequestBody WorkerBankAccountDto request,
            Authentication authentication
    ) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        WorkerBankAccountDto dto = workerJobService.updateBankAccount(userId, request);
        return ResponseEntity.ok(ApiResponse.ok(dto, "Cập nhật tài khoản ngân hàng nhận thù lao thành công"));
    }

    /**
     * UC-53: Worker hủy ca làm việc đã nhận (Kèm trừ điểm uy tín theo quy định)
     * Hỗ trợ nhận reason từ cả query param lẫn JSON body ({@code {"reason": "..."}}) để tương thích Mobile/Web.
     */
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN')")
    @PostMapping("/assignments/{assignmentId}/cancel")
    public ResponseEntity<ApiResponse<Void>> cancelAssignment(
            @PathVariable("assignmentId") UUID assignmentId,
            @RequestParam(value = "reason", required = false) String reason,
            @RequestBody(required = false) java.util.Map<String, Object> body,
            Authentication authentication
    ) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        String resolvedReason = reason;
        if ((resolvedReason == null || resolvedReason.isBlank()) && body != null && body.get("reason") != null) {
            resolvedReason = body.get("reason").toString();
        }
        workerJobService.cancelAssignment(userId, assignmentId, resolvedReason);
        return ResponseEntity.ok(ApiResponse.ok(null, "Đã hủy nhận ca làm việc thành công. Điểm uy tín của bạn đã được cập nhật."));
    }

    /**
     * UC-45: Lấy checklist đầu việc của ca làm
     */
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN')")
    @GetMapping("/assignments/{assignmentId}/checklist")
    public ResponseEntity<ApiResponse<List<ShiftChecklistItemDto>>> getShiftChecklist(
            @PathVariable("assignmentId") UUID assignmentId,
            Authentication authentication
    ) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        List<ShiftChecklistItemDto> items = workerJobService.getShiftChecklist(userId, assignmentId);
        return ResponseEntity.ok(ApiResponse.ok(items, "Lấy danh sách checklist công việc thành công"));
    }

    /**
     * UC-45: Cập nhật tiến độ checklist đầu việc của ca làm
     */
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN')")
    @PutMapping("/assignments/{assignmentId}/checklist")
    public ResponseEntity<ApiResponse<List<ShiftChecklistItemDto>>> updateShiftChecklist(
            @PathVariable("assignmentId") UUID assignmentId,
            @Valid @RequestBody UpdateChecklistRequestDto request,
            Authentication authentication
    ) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        List<ShiftChecklistItemDto> items = workerJobService.updateShiftChecklist(userId, assignmentId, request);
        return ResponseEntity.ok(ApiResponse.ok(items, "Cập nhật checklist công việc thành công"));
    }

    /**
     * UC-69: Worker đánh giá Ban tổ chức (EO) sau khi hoàn thành ca
     */
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN')")
    @PostMapping("/assignments/{assignmentId}/reviews")
    public ResponseEntity<ApiResponse<ReviewResponseDto>> createReview(
            @PathVariable("assignmentId") UUID assignmentId,
            @Valid @RequestBody CreateReviewRequestDto request,
            Authentication authentication
    ) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        ReviewResponseDto review = workerJobService.createReview(userId, assignmentId, request);
        return ResponseEntity.ok(ApiResponse.ok(review, "Gửi đánh giá thành công! Cảm ơn bạn đã phản hồi."));
    }

    /**
     * UC-69: Xem đánh giá đã gửi cho ca làm
     */
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN')")
    @GetMapping("/assignments/{assignmentId}/reviews")
    public ResponseEntity<ApiResponse<ReviewResponseDto>> getAssignmentReview(
            @PathVariable("assignmentId") UUID assignmentId,
            Authentication authentication
    ) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        return workerJobService.getAssignmentReview(userId, assignmentId)
                .map(r -> ResponseEntity.ok(ApiResponse.ok(r, "Lấy đánh giá thành công")))
                .orElseGet(() -> ResponseEntity.ok(ApiResponse.ok(null, "Chưa có đánh giá cho ca này")));
    }

    /**
     * UC-60 / UC-64: Thống kê thu nhập và ví làm việc cá nhân
     */
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN')")
    @GetMapping("/income-summary")
    public ResponseEntity<ApiResponse<WorkerIncomeSummaryDto>> getIncomeSummary(
            Authentication authentication
    ) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        WorkerIncomeSummaryDto summary = workerJobService.getIncomeSummary(userId);
        return ResponseEntity.ok(ApiResponse.ok(summary, "Lấy thống kê thu nhập thành công"));
    }

    /**
     * Nộp hoặc cập nhật ảnh bằng chứng nghiệm thu ca làm trước khi EO duyệt công
     * PUT /api/v1/workers/assignments/{assignmentId}/proof
     */
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN')")
    @PutMapping("/assignments/{assignmentId}/proof")
    public ResponseEntity<ApiResponse<Void>> submitAssignmentProof(
            @PathVariable("assignmentId") UUID assignmentId,
            @RequestBody java.util.Map<String, String> body,
            Authentication authentication
    ) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        String proofImageUrl = body != null ? body.get("proofImageUrl") : null;
        workerJobService.submitAssignmentProof(userId, assignmentId, proofImageUrl);
        return ResponseEntity.ok(ApiResponse.ok(null, "Đã cập nhật ảnh bằng chứng nghiệm thu ca làm!"));
    }

    /**
     * Tải ảnh bằng chứng nghiệm thu hoàn thành ca làm việc lên máy chủ
     * POST /api/v1/workers/upload-proof
     */
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN')")
    @PostMapping(value = "/upload-proof", consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<java.util.Map<String, String>>> uploadProofImage(
            @RequestParam("file") org.springframework.web.multipart.MultipartFile file,
            Authentication authentication
    ) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        String url = workerJobService.uploadProofImage(file, userId);
        return ResponseEntity.ok(ApiResponse.ok(java.util.Map.of("url", url), "Tải ảnh bằng chứng nghiệm thu lên thành công!"));
    }

    /**
     * Tải ảnh minh họa checklist công việc trong ca (UC-45)
     * POST /api/v1/workers/checklist/upload-photo
     */
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN')")
    @PostMapping(value = "/checklist/upload-photo", consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<java.util.Map<String, String>>> uploadChecklistPhoto(
            @RequestParam("file") org.springframework.web.multipart.MultipartFile file,
            Authentication authentication
    ) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        String url = workerJobService.uploadChecklistPhoto(userId, file);
        return ResponseEntity.ok(ApiResponse.ok(java.util.Map.of("url", url), "Tải ảnh checklist lên thành công!"));
    }

    /**
     * Xem / phục vụ ảnh bằng chứng nghiệm thu
     * GET /api/v1/workers/proof/{filename}
     */
    @GetMapping("/proof/{filename:.+}")
    public ResponseEntity<org.springframework.core.io.Resource> getProofImage(@PathVariable("filename") String filename) {
        org.springframework.core.io.Resource resource = workerJobService.loadProofImage(filename);
        String contentType = "image/jpeg";
        if (filename.toLowerCase().endsWith(".png")) contentType = "image/png";
        else if (filename.toLowerCase().endsWith(".webp")) contentType = "image/webp";
        else if (filename.toLowerCase().endsWith(".gif")) contentType = "image/gif";

        return ResponseEntity.ok()
                .contentType(org.springframework.http.MediaType.parseMediaType(contentType))
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + resource.getFilename() + "\"")
                .body(resource);
    }
}
