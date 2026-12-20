package com.cani.controller;

import com.cani.dto.admin.dashboard.AdminDashboardMetricsResponseDto;
import com.cani.dto.admin.dashboard.AdminRecentActivityResponseDto;
import com.cani.dto.response.ApiResponse;
import com.cani.dto.response.PageResponse;
import com.cani.service.AdminDashboardService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Controller phục vụ UC-86: Bảng Điều Khiển & Số Liệu Vận Hành Admin (Admin Dashboard & Metrics Analytics).
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/admin/dashboard")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminDashboardController {

    private final AdminDashboardService adminDashboardService;

    /**
     * API 1: Tổng hợp và trả về các chỉ số vận hành nền tảng:
     * - Thống kê User (Tổng người dùng, Worker, Event Organizer, Customer Care, Locked)
     * - Thống kê Thẩm định chờ xử lý (Worker eKYC, EO eKYC, Skill Certs)
     * - Thống kê Sự kiện & Ca làm việc (Tổng ca, ca đang tuyển, tổng sự kiện, sự kiện hoạt động)
     * 
     * GET /api/v1/admin/dashboard/metrics
     */
    @GetMapping("/metrics")
    public ResponseEntity<ApiResponse<AdminDashboardMetricsResponseDto>> getDashboardMetrics() {
        // Tổng hợp các chỉ số vận hành nền tảng cho màn hình Dashboard
        AdminDashboardMetricsResponseDto metrics = adminDashboardService.getDashboardMetrics();

        return ResponseEntity.ok(
                ApiResponse.ok(
                        metrics,
                        "Lấy số liệu vận hành dashboard thành công"
                )
        );
    }

    /**
     * API 2: Lấy 10 hoạt động quản trị gần nhất từ bảng audit_logs kèm thông tin Admin thực hiện.
     *
     * GET /api/v1/admin/dashboard/recent-activities
     */
    @GetMapping("/recent-activities")
    public ResponseEntity<ApiResponse<List<AdminRecentActivityResponseDto>>> getRecentActivities() {
        // Lấy 10 hoạt động quản trị gần nhất từ AuditLog
        List<AdminRecentActivityResponseDto> activities =
                adminDashboardService.getRecentActivities();

        return ResponseEntity.ok(
                ApiResponse.ok(
                        activities,
                        "Lấy danh sách hoạt động gần nhất thành công"
                )
        );
    }

    /**
     * API 3: Lấy danh sách nhật ký quản trị có phân trang (mỗi trang mặc định 10 bản ghi gần nhất).
     *
     * GET /api/v1/admin/dashboard/activities?page=0&size=10
     */
    @GetMapping("/activities")
    public ResponseEntity<ApiResponse<PageResponse<AdminRecentActivityResponseDto>>> getActivitiesPage(
            @RequestParam(value = "page", defaultValue = "0") int page,
            @RequestParam(value = "size", defaultValue = "10") int size
    ) {
        Pageable pageable = PageRequest.of(Math.max(0, page), Math.min(50, Math.max(1, size)));
        Page<AdminRecentActivityResponseDto> pageResult = adminDashboardService.getActivitiesPage(pageable);
        return ResponseEntity.ok(
                ApiResponse.ok(
                        PageResponse.from(pageResult),
                        "Lấy nhật ký quản trị thành công"
                )
        );
    }
}
