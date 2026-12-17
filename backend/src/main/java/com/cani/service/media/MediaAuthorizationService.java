package com.cani.service.media;

import com.cani.entity.User;
import com.cani.entity.enums.UserRole;
import com.cani.exception.AppException;
import com.cani.exception.BadRequestException;
import com.cani.exception.ResourceNotFoundException;
import com.cani.repository.AccountAppealRepository;
import com.cani.repository.AttendanceLogRepository;
import com.cani.repository.DisputeEvidenceRepository;
import com.cani.repository.PaymentRepository;
import com.cani.repository.ShiftAssignmentRepository;
import com.cani.repository.SupportMessageRepository;
import com.cani.repository.SupportTicketMessageRepository;
import com.cani.service.SupabaseStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Service kiểm tra phân quyền (chống IDOR/BOLA) và cấp Pre-Signed URL ngắn hạn
 * cho các ảnh/tài liệu minh chứng lưu trong Supabase Private Bucket ({@code priv:evidence/...}).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MediaAuthorizationService {

    private static final Set<String> ALLOWED_DOMAINS = Set.of(
            "proofs", "checklist", "payments", "disputes", "support", "appeals"
    );

    private final SupabaseStorageService supabaseStorageService;
    private final AttendanceLogRepository attendanceLogRepository;
    private final PaymentRepository paymentRepository;
    private final DisputeEvidenceRepository disputeEvidenceRepository;
    private final ShiftAssignmentRepository shiftAssignmentRepository;
    private final SupportTicketMessageRepository supportTicketMessageRepository;
    private final SupportMessageRepository supportMessageRepository;
    private final AccountAppealRepository accountAppealRepository;

    /**
     * Cấp Signed URL cho 1 tham chiếu {@code priv:evidence/...}.
     */
    public String issueSignedUrl(User currentUser, String rawRef) {
        if (currentUser == null || currentUser.getUserId() == null) {
            throw new AppException("Vui lòng đăng nhập để xem tệp minh chứng.", HttpStatus.UNAUTHORIZED);
        }
        ParsedEvidenceRef parsed = parseRef(rawRef);
        enforceAccess(currentUser, parsed);

        if (!supabaseStorageService.isEnabled()) {
            throw new AppException("Kho lưu trữ riêng tư chưa được cấu hình.", HttpStatus.SERVICE_UNAVAILABLE);
        }

        return supabaseStorageService.createSignedUrl(
                        supabaseStorageService.getEvidenceBucket(),
                        parsed.objectPath(),
                        supabaseStorageService.getDefaultSignedUrlTtlSeconds()
                )
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tệp minh chứng hoặc liên kết đã hết hạn."));
    }

    /**
     * Cấp hàng loạt Signed URL (tránh N+1 HTTP calls trên Web/Mobile).
     * Bỏ qua các ref không hợp lệ hoặc người dùng không có quyền xem.
     */
    public Map<String, String> issueSignedUrlsBatch(User currentUser, List<String> rawRefs) {
        Map<String, String> result = new LinkedHashMap<>();
        if (currentUser == null || rawRefs == null || rawRefs.isEmpty()) {
            return result;
        }
        for (String ref : rawRefs) {
            if (ref == null || !ref.trim().startsWith(SupabaseStorageService.EVIDENCE_REF_PREFIX)) {
                continue;
            }
            try {
                String signed = issueSignedUrl(currentUser, ref);
                result.put(ref.trim(), signed);
            } catch (Exception e) {
                log.debug("Bỏ qua ref không đủ quyền hoặc không tồn tại [{}]: {}", ref, e.getMessage());
            }
        }
        return result;
    }

    ParsedEvidenceRef parseRef(String rawRef) {
        if (rawRef == null || rawRef.isBlank()) {
            throw new BadRequestException("Thiếu mã tham chiếu tệp minh chứng.");
        }
        String trimmed = rawRef.trim();
        if (!trimmed.startsWith(SupabaseStorageService.EVIDENCE_REF_PREFIX)) {
            throw new BadRequestException("Mã tham chiếu tệp không thuộc kho lưu trữ riêng tư.");
        }
        String objectPath = trimmed.substring(SupabaseStorageService.EVIDENCE_REF_PREFIX.length());
        if (objectPath.contains("..") || objectPath.contains("\\") || objectPath.contains("\0")) {
            throw new BadRequestException("Đường dẫn tệp minh chứng không hợp lệ.");
        }
        String[] parts = objectPath.split("/", 3);
        if (parts.length < 3 || !ALLOWED_DOMAINS.contains(parts[0]) || parts[2].isBlank()) {
            throw new BadRequestException("Cấu trúc mã tham chiếu tệp minh chứng không hợp lệ.");
        }
        UUID uploaderId = null;
        try {
            uploaderId = UUID.fromString(parts[1]);
        } catch (IllegalArgumentException ignored) {
            // Ví dụ: "anonymous" cho account-appeals trước khi đăng nhập
        }
        return new ParsedEvidenceRef(trimmed, objectPath, parts[0], uploaderId);
    }

    private void enforceAccess(User currentUser, ParsedEvidenceRef parsed) {
        UserRole role = currentUser.getRole();
        if (role == UserRole.ADMIN || role == UserRole.CUSTOMER_CARE) {
            return;
        }

        UUID userId = currentUser.getUserId();
        if (parsed.uploaderUserId() != null && parsed.uploaderUserId().equals(userId)) {
            return;
        }

        boolean allowed = switch (parsed.domain()) {
            case "proofs" -> attendanceLogRepository
                    .existsByProofImageUrlAndShiftAssignment_Shift_Event_EventOrganizer_User_UserId(parsed.fullRef(), userId)
                    || attendanceLogRepository.existsByProofImageUrlAndWorker_User_UserId(parsed.fullRef(), userId)
                    || shiftAssignmentRepository.existsEoAssignmentWithChecklistEvidence(parsed.fullRef(), userId)
                    || disputeEvidenceRepository.isUserParticipantInEvidence(parsed.fullRef(), userId)
                    || supportMessageRepository.existsDisputeChatAttachmentForParticipant(parsed.fullRef(), userId);
            case "checklist" -> shiftAssignmentRepository
                    .existsEoAssignmentWithChecklistEvidence(parsed.fullRef(), userId)
                    || attendanceLogRepository
                    .existsByProofImageUrlAndShiftAssignment_Shift_Event_EventOrganizer_User_UserId(parsed.fullRef(), userId)
                    || attendanceLogRepository.existsByProofImageUrlAndWorker_User_UserId(parsed.fullRef(), userId)
                    || disputeEvidenceRepository.isUserParticipantInEvidence(parsed.fullRef(), userId);
            case "payments" -> paymentRepository.existsByPaymentProofUrlAndWorker_User_UserId(parsed.fullRef(), userId)
                    || paymentRepository.existsByPaymentProofUrlAndEventOrganizer_User_UserId(parsed.fullRef(), userId);
            case "disputes" -> disputeEvidenceRepository.isUserParticipantInEvidence(parsed.fullRef(), userId)
                    || supportMessageRepository.existsDisputeChatAttachmentForParticipant(parsed.fullRef(), userId);
            case "support" -> supportTicketMessageRepository.existsVisibleTicketAttachmentForUser(parsed.fullRef(), userId)
                    || supportMessageRepository.existsSupportChatAttachmentForUser(parsed.fullRef(), userId);
            case "appeals" -> accountAppealRepository.existsByUser_UserIdAndAttachmentUrlsContaining(userId, parsed.fullRef());
            default -> false;
        };

        if (!allowed) {
            throw new AppException("Bạn không có quyền truy cập tệp minh chứng này.", HttpStatus.FORBIDDEN);
        }
    }

    record ParsedEvidenceRef(String fullRef, String objectPath, String domain, UUID uploaderUserId) {
    }
}
