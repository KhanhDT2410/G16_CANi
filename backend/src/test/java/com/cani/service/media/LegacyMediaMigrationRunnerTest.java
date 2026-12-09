package com.cani.service.media;

import com.cani.entity.AttendanceLog;
import com.cani.entity.DisputeEvidence;
import com.cani.entity.EventOrganizer;
import com.cani.entity.Payment;
import com.cani.entity.User;
import com.cani.entity.Worker;
import com.cani.repository.AttendanceLogRepository;
import com.cani.repository.DisputeEvidenceRepository;
import com.cani.repository.PaymentRepository;
import com.cani.repository.UserRepository;
import com.cani.service.SupabaseStorageService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LegacyMediaMigrationRunnerTest {

    @Mock private UserRepository userRepository;
    @Mock private PaymentRepository paymentRepository;
    @Mock private AttendanceLogRepository attendanceLogRepository;
    @Mock private DisputeEvidenceRepository disputeEvidenceRepository;
    @Mock private CloudinaryStorageService cloudinaryStorageService;
    @Mock private SupabaseStorageService supabaseStorageService;

    @InjectMocks
    private LegacyMediaMigrationRunner runner;

    @Test
    @DisplayName("1. Chuyển đổi avatar Base64 sang Cloudinary và bỏ qua URL đã chuẩn")
    void runMigration_MigratesLegacyBase64AndSkipsCleanUrls() throws Exception {
        String pngBase64 = "data:image/png;base64," + Base64.getEncoder().encodeToString(new byte[]{1, 2, 3, 4});
        UUID u1Id = UUID.randomUUID();
        User legacyUser = User.builder().userId(u1Id).avatarUrl(pngBase64).build();
        User cleanUser = User.builder().userId(UUID.randomUUID()).avatarUrl("https://res.cloudinary.com/demo/a.png").build();

        UUID eoUserId = UUID.randomUUID();
        User eoUser = User.builder().userId(eoUserId).build();
        EventOrganizer eo = EventOrganizer.builder().user(eoUser).build();
        Payment legacyPay = Payment.builder().eventOrganizer(eo).paymentProofUrl(pngBase64).build();

        UUID workerUserId = UUID.randomUUID();
        User workerUser = User.builder().userId(workerUserId).build();
        Worker worker = Worker.builder().user(workerUser).build();
        AttendanceLog legacyAtt = AttendanceLog.builder().worker(worker).proofImageUrl(pngBase64).build();

        UUID partyId = UUID.randomUUID();
        DisputeEvidence legacyEv = DisputeEvidence.builder().party(partyId).fileUrl(pngBase64).build();

        when(cloudinaryStorageService.isEnabled()).thenReturn(true);
        when(supabaseStorageService.isEnabled()).thenReturn(true);
        when(userRepository.findAll()).thenReturn(List.of(legacyUser, cleanUser));
        when(paymentRepository.findAll()).thenReturn(List.of(legacyPay));
        when(attendanceLogRepository.findAll()).thenReturn(List.of(legacyAtt));
        when(disputeEvidenceRepository.findAll()).thenReturn(List.of(legacyEv));

        when(cloudinaryStorageService.uploadPublicImage(eq("avatars"), eq("user_" + u1Id), any()))
                .thenReturn(Optional.of("https://res.cloudinary.com/demo/user_" + u1Id + ".png"));
        when(supabaseStorageService.uploadEvidenceWithLocalFallback(eq("payments"), eq(eoUserId), any(), any(), any(), any()))
                .thenReturn("priv:evidence/payments/" + eoUserId + "/pay_1.png");
        when(supabaseStorageService.uploadEvidenceWithLocalFallback(eq("proofs"), eq(workerUserId), any(), any(), any(), any()))
                .thenReturn("priv:evidence/proofs/" + workerUserId + "/proof_1.png");
        when(supabaseStorageService.uploadEvidenceWithLocalFallback(eq("disputes"), eq(partyId), any(), any(), any(), any()))
                .thenReturn("priv:evidence/disputes/" + partyId + "/dsp_1.png");

        LegacyMediaMigrationRunner.MigrationStats stats = runner.runMigration();

        assertThat(stats.migrated()).isEqualTo(4);
        assertThat(stats.skipped()).isEqualTo(1);
        assertThat(stats.failed()).isZero();
        assertThat(legacyUser.getAvatarUrl()).startsWith("https://res.cloudinary.com/");
        assertThat(legacyPay.getPaymentProofUrl()).startsWith("priv:evidence/payments/");
        assertThat(legacyAtt.getProofImageUrl()).startsWith("priv:evidence/proofs/");
        assertThat(legacyEv.getFileUrl()).startsWith("priv:evidence/disputes/");
        verify(userRepository).save(legacyUser);
        verify(paymentRepository).save(legacyPay);
        verify(attendanceLogRepository).save(legacyAtt);
        verify(disputeEvidenceRepository).save(legacyEv);
    }
}
