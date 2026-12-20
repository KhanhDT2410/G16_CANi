package com.cani.controller;

import com.cani.dto.response.ApiResponse;
import com.cani.dto.response.PageResponse;
import com.cani.dto.wagereview.WageReviewDecisionRequestDto;
import com.cani.dto.wagereview.WageReviewResponseDto;
import com.cani.entity.enums.WageReviewStatus;
import com.cani.security.SecurityUtils;
import com.cani.service.WageReviewService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/wage-reviews")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminWageReviewController {

    private final WageReviewService wageReviewService;

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<WageReviewResponseDto>>> getWageReviews(
            @RequestParam(value = "status", required = false) WageReviewStatus status,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "page", defaultValue = "0") int page,
            @RequestParam(value = "size", defaultValue = "10") int size
    ) {
        Pageable pageable = PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size)));
        Page<WageReviewResponseDto> result = wageReviewService.getReviewList(status, keyword, pageable);
        return ResponseEntity.ok(ApiResponse.ok(PageResponse.from(result), "Lấy danh sách kiểm duyệt mức lương thành công"));
    }

    @GetMapping("/pending-count")
    public ResponseEntity<ApiResponse<Map<String, Long>>> getPendingCount() {
        long count = wageReviewService.getPendingCount();
        return ResponseEntity.ok(ApiResponse.ok(Map.of("pendingCount", count), "Lấy số lượng chờ kiểm duyệt thành công"));
    }

    @GetMapping("/{shiftId}")
    public ResponseEntity<ApiResponse<WageReviewResponseDto>> getWageReviewDetails(
            @PathVariable("shiftId") UUID shiftId
    ) {
        WageReviewResponseDto dto = wageReviewService.getReviewDetails(shiftId);
        return ResponseEntity.ok(ApiResponse.ok(dto, "Lấy chi tiết kiểm duyệt mức lương thành công"));
    }

    @PostMapping("/{shiftId}/approve")
    public ResponseEntity<ApiResponse<WageReviewResponseDto>> approveWageReview(
            @PathVariable("shiftId") UUID shiftId,
            @Valid @RequestBody WageReviewDecisionRequestDto request,
            Authentication authentication
    ) {
        UUID adminUserId = SecurityUtils.getCurrentUserId(authentication);
        WageReviewResponseDto dto = wageReviewService.approveReview(
                adminUserId,
                shiftId,
                request.getRequestId(),
                request.getNote()
        );
        return ResponseEntity.ok(ApiResponse.ok(dto, "Đã phê duyệt mức lương ca làm việc"));
    }

    @PostMapping("/{shiftId}/reject")
    public ResponseEntity<ApiResponse<WageReviewResponseDto>> rejectWageReview(
            @PathVariable("shiftId") UUID shiftId,
            @Valid @RequestBody WageReviewDecisionRequestDto request,
            Authentication authentication
    ) {
        UUID adminUserId = SecurityUtils.getCurrentUserId(authentication);
        String rejectReason = (request.getReason() != null && !request.getReason().isBlank())
                ? request.getReason()
                : request.getNote();
        WageReviewResponseDto dto = wageReviewService.rejectReview(
                adminUserId,
                shiftId,
                request.getRequestId(),
                rejectReason
        );
        return ResponseEntity.ok(ApiResponse.ok(dto, "Đã từ chối yêu cầu kiểm duyệt mức lương"));
    }
}
