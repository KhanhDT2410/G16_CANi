package com.cani.service;

import com.cani.dto.admin.dashboard.*;
import com.cani.entity.AuditLog;
import com.cani.entity.User;
import com.cani.entity.enums.EventStatus;
import com.cani.entity.enums.ShiftStatus;
import com.cani.entity.enums.SkillVerificationStatus;
import com.cani.entity.enums.UserRole;
import com.cani.entity.enums.UserStatus;
import com.cani.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Service xử lý logic nghiệp vụ cho UC-86: Bảng Điều Khiển & Số Liệu Vận Hành Admin.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminDashboardService {

    private final UserRepository userRepository;
    private final WorkerEkycVerificationRepository workerEkycRepository;
    private final EoEkycVerificationRepository eoEkycRepository;
    private final SkillVerificationRequestRepository skillVerificationRepository;
    private final EventRepository eventRepository;
    private final ShiftRepository shiftRepository;
    private final AuditLogRepository auditLogRepository;

    /**
     * Tổng hợp và trả về các chỉ số vận hành nền tảng:
     * - User: Tổng số người dùng, số lượng theo từng vai trò, số tài khoản bị khóa.
     * - Pending Verifications: eKYC Worker chờ duyệt, eKYC Doanh nghiệp chờ duyệt, Chứng chỉ kỹ năng chờ thẩm định.
     * - Operations: Tổng số sự kiện & sự kiện đang hoạt động, tổng số ca làm việc & ca đang mở tuyển.
     * 
     * Toàn bộ các chỉ số được truy vấn trực tiếp qua count() tại database, không tải Entity lên bộ nhớ.
     */
    public AdminDashboardMetricsResponseDto getDashboardMetrics() {
        // 1. Thống kê User
        long totalUsers = userRepository.count();
        long workerCount = userRepository.countByRole(UserRole.WORKER);
        long eoCount = userRepository.countByRole(UserRole.EVENT_ORGANIZER);
        long customerCareCount = userRepository.countByRole(UserRole.CUSTOMER_CARE);
        long adminCount = userRepository.countByRole(UserRole.ADMIN);
        long lockedUsersCount = userRepository.countByStatus(UserStatus.LOCKED);

        UserMetricsDto users = UserMetricsDto.builder()
                .totalUsers(totalUsers)
                .workerCount(workerCount)
                .eventOrganizerCount(eoCount)
                .customerCareCount(customerCareCount)
                .adminCount(adminCount)
                .lockedUsersCount(lockedUsersCount)
                .build();

        // 2. Thống kê Thẩm định chờ xử lý (Pending Verifications)
        long pendingWorkerEkyc = workerEkycRepository.countByStatus("PENDING_REVIEW");
        long pendingEoEkyc = eoEkycRepository.countByStatus("PENDING_REVIEW");
        long pendingSkill = skillVerificationRepository.countByStatus(SkillVerificationStatus.PENDING_REVIEW);
        long totalPending = pendingWorkerEkyc + pendingEoEkyc + pendingSkill;

        PendingVerificationMetricsDto verifications = PendingVerificationMetricsDto.builder()
                .pendingWorkerEkycCount(pendingWorkerEkyc)
                .pendingEoEkycCount(pendingEoEkyc)
                .pendingSkillVerificationsCount(pendingSkill)
                .totalPendingCount(totalPending)
                .build();

        // 3. Thống kê Vận hành Sự kiện & Ca làm việc
        long totalEvents = eventRepository.count();
        long activeEvents = eventRepository.countByStatus(EventStatus.ACTIVE);
        long totalShifts = shiftRepository.count();
        long activeShifts = shiftRepository.countByStatus(ShiftStatus.ACTIVE);

        OperationMetricsDto operations = OperationMetricsDto.builder()
                .totalEventsCount(totalEvents)
                .activeEventsCount(activeEvents)
                .totalShiftsCount(totalShifts)
                .activeShiftsCount(activeShifts)
                .build();

        return AdminDashboardMetricsResponseDto.builder()
                .users(users)
                .verifications(verifications)
                .operations(operations)
                .build();
    }

    /**
     * Lấy 10 hoạt động quản trị gần nhất từ bảng audit_logs, kết hợp thông tin người thực hiện (Admin)
     * và thông tin đối tượng người dùng bị tác động (Target User).
     */
    public List<AdminRecentActivityResponseDto> getRecentActivities() {
        List<AuditLog> auditLogs = auditLogRepository.findTop10ByOrderByCreatedAtDesc();
        return mapAuditLogsToActivityDtos(auditLogs);
    }

    /**
     * Lấy danh sách nhật ký quản trị có phân trang (mặc định 10 bản ghi/trang, mới nhất trước).
     */
    public Page<AdminRecentActivityResponseDto> getActivitiesPage(Pageable pageable) {
        Page<AuditLog> pageResult = auditLogRepository.findAllByOrderByCreatedAtDesc(pageable);
        List<AdminRecentActivityResponseDto> dtos = mapAuditLogsToActivityDtos(pageResult.getContent());
        return new PageImpl<>(dtos, pageable, pageResult.getTotalElements());
    }

    private List<AdminRecentActivityResponseDto> mapAuditLogsToActivityDtos(List<AuditLog> auditLogs) {
        if (auditLogs == null || auditLogs.isEmpty()) {
            return Collections.emptyList();
        }

        // Batch lookup danh sách người thực hiện (Admin/CSKH/Hệ thống)
        Set<UUID> actorUserIds = auditLogs.stream()
                .map(AuditLog::getUserId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        // Batch lookup danh sách đối tượng người dùng bị tác động (Target User khi entityType == "USER")
        Set<UUID> targetUserIds = auditLogs.stream()
                .filter(log -> "USER".equalsIgnoreCase(log.getEntityType()))
                .map(AuditLog::getEntityId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Set<UUID> allUserIds = new HashSet<>(actorUserIds);
        allUserIds.addAll(targetUserIds);

        Map<UUID, User> userMap = allUserIds.isEmpty()
                ? Collections.emptyMap()
                : userRepository.findAllById(allUserIds).stream()
                    .collect(Collectors.toMap(User::getUserId, Function.identity()));

        return auditLogs.stream()
                .map(logEntry -> toActivityDto(
                        logEntry,
                        userMap.get(logEntry.getUserId()),
                        userMap.get(logEntry.getEntityId())
                ))
                .collect(Collectors.toList());
    }

    private AdminRecentActivityResponseDto toActivityDto(AuditLog logEntry, User adminUser, User targetUser) {
        String adminName = adminUser != null ? adminUser.getFullName() : "Hệ thống";
        String adminEmail = adminUser != null ? adminUser.getEmail() : null;
        String adminAvatarUrl = adminUser != null ? adminUser.getAvatarUrl() : null;

        String targetEntityName = null;
        String targetEntityEmail = null;
        if ("USER".equalsIgnoreCase(logEntry.getEntityType()) && targetUser != null) {
            targetEntityName = targetUser.getFullName();
            targetEntityEmail = targetUser.getEmail();
        }

        return AdminRecentActivityResponseDto.builder()
                .id(logEntry.getAuditId())
                .userId(logEntry.getUserId())
                .adminName(adminName)
                .adminEmail(adminEmail)
                .adminAvatarUrl(adminAvatarUrl)
                .action(logEntry.getAction())
                .actionDescription(formatActionDescription(logEntry.getAction(), logEntry.getEntityType()))
                .entityType(logEntry.getEntityType())
                .entityId(logEntry.getEntityId())
                .targetEntityName(targetEntityName)
                .targetEntityEmail(targetEntityEmail)
                .oldValues(logEntry.getOldValues())
                .newValues(logEntry.getNewValues())
                .ipAddress(logEntry.getIpAddress())
                .createdAt(logEntry.getCreatedAt())
                .build();
    }

    private String formatActionDescription(String action, String entityType) {
        if (action == null) {
            return "Hoạt động hệ thống";
        }
        return switch (action) {
            case "UPDATE_USER_STATUS" -> "Cập nhật trạng thái người dùng";
            case "LOCK_USER" -> "Khóa tài khoản người dùng";
            case "UNLOCK_USER" -> "Mở khóa tài khoản người dùng";
            case "APPROVE_SKILL_VERIFICATION", "REVIEW_SKILL_VERIFICATION" -> "Thẩm định chứng chỉ kỹ năng";
            case "APPROVE_WORKER_EKYC", "REVIEW_WORKER_EKYC" -> "Thẩm định hồ sơ xác thực danh tính Nhân sự";
            case "APPROVE_EO_EKYC", "REVIEW_EO_EKYC" -> "Thẩm định hồ sơ xác thực danh tính Doanh nghiệp";
            case "REJECT_SKILL_VERIFICATION" -> "Từ chối chứng chỉ kỹ năng";
            case "REJECT_WORKER_EKYC" -> "Từ chối hồ sơ xác thực danh tính Nhân sự";
            case "REJECT_EO_EKYC" -> "Từ chối hồ sơ xác thực danh tính Doanh nghiệp";
            case "SUBMIT_DISPUTE" -> "Nộp mới tranh chấp";
            case "ADD_DISPUTE_EVIDENCE" -> "Bổ sung bằng chứng tranh chấp";
            case "ASSIGN_DISPUTE" -> "Phân công tranh chấp cho Bộ phận Chăm sóc khách hàng";
            case "ISSUE_DISPUTE_DECISION" -> "Bộ phận Chăm sóc khách hàng ra quyết định xử lý tranh chấp";
            case "ESCALATE_DISPUTE" -> "Kháng nghị quyết định tranh chấp lên Quản trị viên";
            case "DISPUTE_FINAL_DECISION" -> "Quản trị viên quyết định cuối tranh chấp";
            case "SUBMIT_TICKET" -> "Nộp phiếu hỗ trợ";
            case "REPLY_TICKET" -> "Trả lời phiếu hỗ trợ";
            case "ASSIGN_TICKET" -> "Phân công phiếu hỗ trợ";
            case "CLOSE_TICKET" -> "Đóng phiếu hỗ trợ";
            case "CREATE_FAQ" -> "Tạo câu hỏi thường gặp";
            case "UPDATE_FAQ" -> "Cập nhật câu hỏi thường gặp";
            case "PUBLISH_FAQ" -> "Xuất bản câu hỏi thường gặp";
            case "ARCHIVE_FAQ" -> "Lưu trữ câu hỏi thường gặp";
            case "SUBMIT_RS_APPEAL" -> "Nộp kháng cáo điểm uy tín";
            case "APPROVE_RS_APPEAL" -> "Chấp thuận kháng cáo điểm uy tín";
            case "REJECT_RS_APPEAL" -> "Từ chối kháng cáo điểm uy tín";
            case "MARK_NO_SHOW" -> "Xác nhận nhân sự vắng mặt không báo trước";
            case "AUTO_NO_SHOW_SCAN" -> "Hệ thống tự động quét vi phạm vắng mặt không báo trước";
            case "SLA_BREACH_TICKET" -> "Cảnh báo quá hạn xử lý phiếu hỗ trợ";
            case "SLA_BREACH_DISPUTE_CC" -> "Cảnh báo quá hạn xử lý tranh chấp (Bộ phận Chăm sóc khách hàng)";
            case "SLA_BREACH_DISPUTE_ESCALATED" -> "Cảnh báo quá hạn xử lý tranh chấp khiếu nại (Quản trị viên)";
            default -> {
                if (action.contains("USER")) yield "Quản trị người dùng";
                if (action.contains("EKYC")) yield "Xử lý hồ sơ xác thực danh tính";
                if (action.contains("SKILL")) yield "Xử lý hồ sơ kỹ năng";
                yield action;
            }
        };
    }
}
