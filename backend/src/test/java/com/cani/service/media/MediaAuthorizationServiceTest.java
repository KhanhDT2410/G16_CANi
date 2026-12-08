package com.cani.service.media;

import com.cani.entity.User;
import com.cani.entity.enums.UserRole;
import com.cani.exception.AppException;
import com.cani.exception.BadRequestException;
import com.cani.repository.AttendanceLogRepository;
import com.cani.repository.DisputeEvidenceRepository;
import com.cani.repository.PaymentRepository;
import com.cani.repository.ShiftAssignmentRepository;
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
}
