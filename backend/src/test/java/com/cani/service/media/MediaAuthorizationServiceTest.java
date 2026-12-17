package com.cani.service.media;

import com.cani.entity.User;
import com.cani.entity.enums.UserRole;
import com.cani.exception.AppException;
import com.cani.exception.BadRequestException;
import com.cani.repository.AccountAppealRepository;
import com.cani.repository.AttendanceLogRepository;
import com.cani.repository.DisputeEvidenceRepository;
import com.cani.repository.PaymentRepository;
import com.cani.repository.ShiftAssignmentRepository;
import com.cani.repository.SupportMessageRepository;
import com.cani.repository.SupportTicketMessageRepository;
import com.cani.service.SupabaseStorageService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MediaAuthorizationServiceTest {

    @Mock
    private SupabaseStorageService supabaseStorageService;
    @Mock
    private AttendanceLogRepository attendanceLogRepository;
    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private DisputeEvidenceRepository disputeEvidenceRepository;
    @Mock
    private ShiftAssignmentRepository shiftAssignmentRepository;
    @Mock
    private SupportTicketMessageRepository supportTicketMessageRepository;
    @Mock
    private SupportMessageRepository supportMessageRepository;
    @Mock
    private AccountAppealRepository accountAppealRepository;

    @InjectMocks
    private MediaAuthorizationService mediaAuthorizationService;

    @Test
    @DisplayName("1. Admin được cấp Signed URL cho mọi tệp minh chứng riêng tư")
    void issueSignedUrl_AdminAllowed() {
        UUID uploaderId = UUID.randomUUID();
        User admin = User.builder().userId(UUID.randomUUID()).role(UserRole.ADMIN).build();
        String ref = "priv:evidence/payments/" + uploaderId + "/pay_1.jpg";

        when(supabaseStorageService.isEnabled()).thenReturn(true);
        when(supabaseStorageService.getEvidenceBucket()).thenReturn("cani-evidence-private");
        when(supabaseStorageService.getDefaultSignedUrlTtlSeconds()).thenReturn(900);
        when(supabaseStorageService.createSignedUrl("cani-evidence-private", "payments/" + uploaderId + "/pay_1.jpg", 900))
                .thenReturn(Optional.of("https://supa.co/storage/v1/object/sign/cani-evidence-private/pay_1.jpg?token=abc"));

        String url = mediaAuthorizationService.issueSignedUrl(admin, ref);
        assertThat(url).contains("token=abc");
    }

    @Test
    @DisplayName("2. Người upload tự xem lại tệp minh chứng của chính mình trước khi lưu DB")
    void issueSignedUrl_UploaderSelfAllowed() {
        UUID workerId = UUID.randomUUID();
        User worker = User.builder().userId(workerId).role(UserRole.WORKER).build();
        String ref = "priv:evidence/proofs/" + workerId + "/proof_1.jpg";

        when(supabaseStorageService.isEnabled()).thenReturn(true);
        when(supabaseStorageService.getEvidenceBucket()).thenReturn("cani-evidence-private");
        when(supabaseStorageService.getDefaultSignedUrlTtlSeconds()).thenReturn(900);
        when(supabaseStorageService.createSignedUrl("cani-evidence-private", "proofs/" + workerId + "/proof_1.jpg", 900))
                .thenReturn(Optional.of("https://supa.co/signed/proof_1.jpg"));

        String url = mediaAuthorizationService.issueSignedUrl(worker, ref);
        assertThat(url).isEqualTo("https://supa.co/signed/proof_1.jpg");
    }

    @Test
    @DisplayName("3. Chặn IDOR: Người dùng lạ không thể xin Signed URL chứng từ của người khác")
    void issueSignedUrl_UnrelatedUser_ThrowsForbidden() {
        UUID uploaderId = UUID.randomUUID();
        UUID strangerId = UUID.randomUUID();
        User stranger = User.builder().userId(strangerId).role(UserRole.WORKER).build();
        String ref = "priv:evidence/payments/" + uploaderId + "/pay_secret.jpg";

        when(paymentRepository.existsByPaymentProofUrlAndWorker_User_UserId(ref, strangerId)).thenReturn(false);
        when(paymentRepository.existsByPaymentProofUrlAndEventOrganizer_User_UserId(ref, strangerId)).thenReturn(false);

        assertThatThrownBy(() -> mediaAuthorizationService.issueSignedUrl(stranger, ref))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("không có quyền");
    }

    @Test
    @DisplayName("4. Worker liên quan được phép xem chứng từ thanh toán do EO tải lên")
    void issueSignedUrl_RelatedWorkerOnPayment_Allowed() {
        UUID eoUserId = UUID.randomUUID();
        UUID workerUserId = UUID.randomUUID();
        User worker = User.builder().userId(workerUserId).role(UserRole.WORKER).build();
        String ref = "priv:evidence/payments/" + eoUserId + "/pay_2.jpg";

        when(paymentRepository.existsByPaymentProofUrlAndWorker_User_UserId(ref, workerUserId)).thenReturn(true);
        when(supabaseStorageService.isEnabled()).thenReturn(true);
        when(supabaseStorageService.getEvidenceBucket()).thenReturn("cani-evidence-private");
        when(supabaseStorageService.getDefaultSignedUrlTtlSeconds()).thenReturn(900);
        when(supabaseStorageService.createSignedUrl("cani-evidence-private", "payments/" + eoUserId + "/pay_2.jpg", 900))
                .thenReturn(Optional.of("https://supa.co/signed/pay_2.jpg"));

        assertThat(mediaAuthorizationService.issueSignedUrl(worker, ref)).isEqualTo("https://supa.co/signed/pay_2.jpg");
    }

    @Test
    @DisplayName("5. Từ chối ref có Path Traversal hoặc không đúng prefix")
    void issueSignedUrl_InvalidRef_ThrowsBadRequest() {
        User admin = User.builder().userId(UUID.randomUUID()).role(UserRole.ADMIN).build();

        assertThatThrownBy(() -> mediaAuthorizationService.issueSignedUrl(admin, "priv:evidence/proofs/../secret.jpg"))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> mediaAuthorizationService.issueSignedUrl(admin, "https://example.com/a.jpg"))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    @DisplayName("6. Batch signing chỉ trả về các ref hợp lệ và đủ quyền")
    void issueSignedUrlsBatch_FiltersUnauthorizedRefs() {
        UUID userId = UUID.randomUUID();
        UUID otherId = UUID.randomUUID();
        User worker = User.builder().userId(userId).role(UserRole.WORKER).build();
        String ownRef = "priv:evidence/proofs/" + userId + "/p1.jpg";
        String otherRef = "priv:evidence/payments/" + otherId + "/p2.jpg";

        when(supabaseStorageService.isEnabled()).thenReturn(true);
        when(supabaseStorageService.getEvidenceBucket()).thenReturn("cani-evidence-private");
        when(supabaseStorageService.getDefaultSignedUrlTtlSeconds()).thenReturn(900);
        when(supabaseStorageService.createSignedUrl("cani-evidence-private", "proofs/" + userId + "/p1.jpg", 900))
                .thenReturn(Optional.of("https://supa.co/signed/p1.jpg"));
        when(paymentRepository.existsByPaymentProofUrlAndWorker_User_UserId(otherRef, userId)).thenReturn(false);
        when(paymentRepository.existsByPaymentProofUrlAndEventOrganizer_User_UserId(otherRef, userId)).thenReturn(false);

        Map<String, String> batch = mediaAuthorizationService.issueSignedUrlsBatch(
                worker, List.of(ownRef, otherRef, "https://res.cloudinary.com/demo/a.jpg")
        );

        assertThat(batch).containsOnlyKeys(ownRef);
        assertThat(batch.get(ownRef)).isEqualTo("https://supa.co/signed/p1.jpg");
    }

    @Test
    @DisplayName("7. Support Ticket/Live Chat: Chủ sở hữu được xem tệp công khai do CSKH gửi, chặn ghi chú nội bộ và người lạ")
    void issueSignedUrl_SupportDomain_ChecksOwnerAndInternalVisibility() {
        UUID ccUserId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        UUID strangerId = UUID.randomUUID();
        User owner = User.builder().userId(ownerId).role(UserRole.WORKER).build();
        User stranger = User.builder().userId(strangerId).role(UserRole.WORKER).build();
        String ref = "priv:evidence/support/" + ccUserId + "/reply.png";

        when(supportTicketMessageRepository.existsVisibleTicketAttachmentForUser(ref, ownerId)).thenReturn(true);
        when(supabaseStorageService.isEnabled()).thenReturn(true);
        when(supabaseStorageService.getEvidenceBucket()).thenReturn("cani-evidence-private");
        when(supabaseStorageService.getDefaultSignedUrlTtlSeconds()).thenReturn(900);
        when(supabaseStorageService.createSignedUrl("cani-evidence-private", "support/" + ccUserId + "/reply.png", 900))
                .thenReturn(Optional.of("https://supa.co/signed/reply.png"));

        assertThat(mediaAuthorizationService.issueSignedUrl(owner, ref))
                .isEqualTo("https://supa.co/signed/reply.png");

        when(supportTicketMessageRepository.existsVisibleTicketAttachmentForUser(ref, strangerId)).thenReturn(false);
        when(supportMessageRepository.existsSupportChatAttachmentForUser(ref, strangerId)).thenReturn(false);

        assertThatThrownBy(() -> mediaAuthorizationService.issueSignedUrl(stranger, ref))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("không có quyền");
    }

    @Test
    @DisplayName("8. Disputes: Bên tham gia được xem tệp đính kèm trong phòng chat khiếu nại do CSKH gửi")
    void issueSignedUrl_DisputeChatAttachment_ParticipantAllowed() {
        UUID ccUserId = UUID.randomUUID();
        UUID participantId = UUID.randomUUID();
        User participant = User.builder().userId(participantId).role(UserRole.EVENT_ORGANIZER).build();
        String ref = "priv:evidence/disputes/" + ccUserId + "/chat_evidence.jpg";

        when(disputeEvidenceRepository.isUserParticipantInEvidence(ref, participantId)).thenReturn(false);
        when(supportMessageRepository.existsDisputeChatAttachmentForParticipant(ref, participantId)).thenReturn(true);
        when(supabaseStorageService.isEnabled()).thenReturn(true);
        when(supabaseStorageService.getEvidenceBucket()).thenReturn("cani-evidence-private");
        when(supabaseStorageService.getDefaultSignedUrlTtlSeconds()).thenReturn(900);
        when(supabaseStorageService.createSignedUrl("cani-evidence-private", "disputes/" + ccUserId + "/chat_evidence.jpg", 900))
                .thenReturn(Optional.of("https://supa.co/signed/chat_evidence.jpg"));

        assertThat(mediaAuthorizationService.issueSignedUrl(participant, ref))
                .isEqualTo("https://supa.co/signed/chat_evidence.jpg");
    }

    @Test
    @DisplayName("9. Checklist Least Privilege: EO chỉ xem được ảnh gắn đúng trong checklistProgress ca của mình")
    void issueSignedUrl_ChecklistDomain_RequiresExactAssignmentEvidence() {
        UUID workerId = UUID.randomUUID();
        UUID eoId = UUID.randomUUID();
        User eo = User.builder().userId(eoId).role(UserRole.EVENT_ORGANIZER).build();
        String ref = "priv:evidence/checklist/" + workerId + "/task_photo.jpg";

        when(shiftAssignmentRepository.existsEoAssignmentWithChecklistEvidence(ref, eoId)).thenReturn(false);
        assertThatThrownBy(() -> mediaAuthorizationService.issueSignedUrl(eo, ref))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("không có quyền");

        when(shiftAssignmentRepository.existsEoAssignmentWithChecklistEvidence(ref, eoId)).thenReturn(true);
        when(supabaseStorageService.isEnabled()).thenReturn(true);
        when(supabaseStorageService.getEvidenceBucket()).thenReturn("cani-evidence-private");
        when(supabaseStorageService.getDefaultSignedUrlTtlSeconds()).thenReturn(900);
        when(supabaseStorageService.createSignedUrl("cani-evidence-private", "checklist/" + workerId + "/task_photo.jpg", 900))
                .thenReturn(Optional.of("https://supa.co/signed/task_photo.jpg"));

        assertThat(mediaAuthorizationService.issueSignedUrl(eo, ref))
                .isEqualTo("https://supa.co/signed/task_photo.jpg");
    }

    @Test
    @DisplayName("9b. Checklist uploaded via /upload-proof (domain proofs) vẫn cho EO chủ ca xem qua checklistProgress")
    void issueSignedUrl_ProofsDomainInChecklistProgress_AllowedForShiftEo() {
        UUID workerId = UUID.randomUUID();
        UUID eoId = UUID.randomUUID();
        UUID otherEoId = UUID.randomUUID();
        User eo = User.builder().userId(eoId).role(UserRole.EVENT_ORGANIZER).build();
        User otherEo = User.builder().userId(otherEoId).role(UserRole.EVENT_ORGANIZER).build();
        String ref = "priv:evidence/proofs/" + workerId + "/proof_task2.jpg";

        when(attendanceLogRepository.existsByProofImageUrlAndShiftAssignment_Shift_Event_EventOrganizer_User_UserId(ref, otherEoId))
                .thenReturn(false);
        when(attendanceLogRepository.existsByProofImageUrlAndWorker_User_UserId(ref, otherEoId))
                .thenReturn(false);
        when(shiftAssignmentRepository.existsEoAssignmentWithChecklistEvidence(ref, otherEoId)).thenReturn(false);
        assertThatThrownBy(() -> mediaAuthorizationService.issueSignedUrl(otherEo, ref))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("không có quyền");

        when(attendanceLogRepository.existsByProofImageUrlAndShiftAssignment_Shift_Event_EventOrganizer_User_UserId(ref, eoId))
                .thenReturn(false);
        when(attendanceLogRepository.existsByProofImageUrlAndWorker_User_UserId(ref, eoId))
                .thenReturn(false);
        when(shiftAssignmentRepository.existsEoAssignmentWithChecklistEvidence(ref, eoId)).thenReturn(true);
        when(supabaseStorageService.isEnabled()).thenReturn(true);
        when(supabaseStorageService.getEvidenceBucket()).thenReturn("cani-evidence-private");
        when(supabaseStorageService.getDefaultSignedUrlTtlSeconds()).thenReturn(900);
        when(supabaseStorageService.createSignedUrl("cani-evidence-private", "proofs/" + workerId + "/proof_task2.jpg", 900))
                .thenReturn(Optional.of("https://supa.co/signed/proof_task2.jpg"));

        assertThat(mediaAuthorizationService.issueSignedUrl(eo, ref))
                .isEqualTo("https://supa.co/signed/proof_task2.jpg");
    }

    @Test
    @DisplayName("10. Appeals: Chủ sở hữu kháng cáo được xem tệp minh chứng kháng cáo của mình, chặn người lạ")
    void issueSignedUrl_AppealsDomain_ChecksAppealOwnership() {
        UUID appealerId = UUID.randomUUID();
        UUID strangerId = UUID.randomUUID();
        User appealer = User.builder().userId(appealerId).role(UserRole.WORKER).build();
        User stranger = User.builder().userId(strangerId).role(UserRole.WORKER).build();
        String ref = "priv:evidence/appeals/anonymous/appeal_doc.jpg";

        when(accountAppealRepository.existsByUser_UserIdAndAttachmentUrlsContaining(appealerId, ref)).thenReturn(true);
        when(supabaseStorageService.isEnabled()).thenReturn(true);
        when(supabaseStorageService.getEvidenceBucket()).thenReturn("cani-evidence-private");
        when(supabaseStorageService.getDefaultSignedUrlTtlSeconds()).thenReturn(900);
        when(supabaseStorageService.createSignedUrl("cani-evidence-private", "appeals/anonymous/appeal_doc.jpg", 900))
                .thenReturn(Optional.of("https://supa.co/signed/appeal_doc.jpg"));

        assertThat(mediaAuthorizationService.issueSignedUrl(appealer, ref))
                .isEqualTo("https://supa.co/signed/appeal_doc.jpg");

        when(accountAppealRepository.existsByUser_UserIdAndAttachmentUrlsContaining(strangerId, ref)).thenReturn(false);
        assertThatThrownBy(() -> mediaAuthorizationService.issueSignedUrl(stranger, ref))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("không có quyền");
    }
}
