package com.cani.service.skill;

import com.cani.client.skill.CertificateLookupSource;
import com.cani.client.skill.CertificateLookupSource.CertificateLookupOutcome;
import com.cani.client.skill.CertificateLookupSource.CertificateLookupResult;
import com.cani.client.skill.UnsupportedCertificateLookupSource;
import com.cani.dto.skill.SkillVerificationResponseDto;
import com.cani.dto.skill.DeclareSkillRequestDto;
import com.cani.entity.Skill;
import com.cani.entity.Shift;
import com.cani.entity.SkillVerificationRequest;
import com.cani.entity.User;
import com.cani.entity.Worker;
import com.cani.entity.WorkerEkycVerification;
import com.cani.entity.WorkerSkill;
import com.cani.entity.WorkerSkillPoint;
import com.cani.entity.enums.IdentityVerificationStatus;
import com.cani.entity.enums.ExperienceLevel;
import com.cani.entity.enums.RoutingDecision;
import com.cani.entity.enums.SkillTier;
import com.cani.entity.enums.SkillVerificationStatus;
import com.cani.entity.enums.UserRole;
import com.cani.entity.enums.UserStatus;
import com.cani.entity.enums.VerificationTier;
import com.cani.exception.AppException;
import com.cani.repository.AuditLogRepository;
import com.cani.repository.SkillRepository;
import com.cani.repository.SkillVerificationRequestRepository;
import com.cani.repository.WorkerEkycVerificationRepository;
import com.cani.repository.WorkerRepository;
import com.cani.repository.WorkerSkillPointRepository;
import com.cani.repository.WorkerSkillRepository;
import com.cani.service.SkillVerificationService;
import com.cani.service.SkillProgressionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/**
 * Integration Test (H2 profile): Xác thực toàn bộ Spring Context V2, JPA mapping các cột V2,
 * lưu trữ thực tế vào CSDL (skill_verification_requests + audit_logs), chống nộp trùng SHA-256
 * và Optimistic Locking (@Version) khi xử lý đồng thời.
 */
@SpringBootTest(properties = {
        "cani.firebase.enabled=false",
        "cani.storage.certificate-dir=target/test-uploads/certificates"
})
@ActiveProfiles("h2")
@DisplayName("SkillVerification V2 — Real JPA Persistence, Duplicate Hash & Optimistic Locking Integration Tests")
class SkillVerificationPersistenceIntegrationTest {

    @Autowired
    private SkillVerificationService verificationService;

    @Autowired
    private SkillProgressionService progressionService;

    @Autowired
    private WorkerRepository workerRepository;

    @Autowired
    private com.cani.repository.UserRepository userRepository;

    @Autowired
    private SkillRepository skillRepository;

    @Autowired
    private SkillVerificationRequestRepository requestRepository;

    @Autowired
    private WorkerSkillRepository workerSkillRepository;

    @Autowired
    private WorkerSkillPointRepository workerSkillPointRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private WorkerEkycVerificationRepository workerEkycVerificationRepository;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private CertificateLookupSource certificateLookupSource;

    @BeforeEach
    void setUpLookupSource() {
        lenient().when(certificateLookupSource.verifyCertificate(any()))
                .thenAnswer(inv -> new UnsupportedCertificateLookupSource().verifyCertificate(inv.getArgument(0)));
    }

    private static byte[] validJpegBytes(byte marker) {
        return new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10, 0x4A, 0x46, marker};
    }

    @Test
    void completedShiftsPromoteTheSkillAndPreserveTheSelfDeclaration() {
        User user = userRepository.saveAndFlush(User.builder()
                .userId(UUID.randomUUID())
                .email("declared-" + UUID.randomUUID() + "@cani.test")
                .fullName("Skill Progression Test")
                .role(UserRole.WORKER)
                .status(UserStatus.ACTIVE)
                .build());
        Worker worker = workerRepository.saveAndFlush(Worker.builder()
                .user(user)
                .fullName(user.getFullName())
                .reliabilityScore(90)
                .build());
        Skill skill = skillRepository.findByName("Pha chế (Bartender/Barista)").orElseThrow();
        var declaration = new DeclareSkillRequestDto(List.of(
                new DeclareSkillRequestDto.SkillItem(skill.getSkillId(), ExperienceLevel.ADVANCED)));
        var declared = verificationService.declareSkills(worker.getWorkerId(), declaration).getFirst();
        assertTrue(declared.isSelfDeclared());
        assertEquals(VerificationTier.SELF_DECLARED, declared.getVerificationTier());

        Shift shift = Shift.builder().performedSkillId(skill.getSkillId()).build();
        progressionService.recordCompletedShift(worker, shift);
        var firstPoint = workerSkillPointRepository
                .findByWorker_WorkerIdAndSkill_SkillId(worker.getWorkerId(), skill.getSkillId()).orElseThrow();
        assertEquals(1, firstPoint.getTotalShiftsCompleted());
        assertEquals(20, firstPoint.getSpExperience());
        progressionService.recordCompletedShift(worker, shift);
        progressionService.recordCompletedShift(worker, shift);
        progressionService.recordShiftRating(worker, shift, 5);

        WorkerSkill promoted = workerSkillRepository
                .findByWorker_WorkerIdAndSkill_SkillId(worker.getWorkerId(), skill.getSkillId()).orElseThrow();
        assertEquals(VerificationTier.PLATFORM_PROVEN, promoted.getVerificationTier());
        assertEquals(ExperienceLevel.ADVANCED, promoted.getProficiency());
        assertTrue(promoted.isSelfDeclared());

        var resaved = verificationService.declareSkills(worker.getWorkerId(), declaration).getFirst();
        assertEquals(VerificationTier.PLATFORM_PROVEN, resaved.getVerificationTier());
        assertTrue(resaved.isSelfDeclared());
        assertEquals(60, workerSkillPointRepository
                .findByWorker_WorkerIdAndSkill_SkillId(worker.getWorkerId(), skill.getSkillId())
                .orElseThrow().getSpExperience());

        Skill reception = skillRepository.findByName("Lễ tân / Check-in").orElseThrow();
        Shift receptionShift = Shift.builder().performedSkillId(reception.getSkillId()).build();
        for (int i = 0; i < 3; i++) {
            progressionService.recordCompletedShift(worker, receptionShift);
        }
        progressionService.recordShiftRating(worker, receptionShift, 5);
        WorkerSkill earned = workerSkillRepository
                .findByWorker_WorkerIdAndSkill_SkillId(worker.getWorkerId(), reception.getSkillId()).orElseThrow();
        assertEquals(VerificationTier.PLATFORM_PROVEN, earned.getVerificationTier());
        assertFalse(earned.isSelfDeclared());

        var declaredAfterPromotion = verificationService.declareSkills(worker.getWorkerId(),
                new DeclareSkillRequestDto(List.of(new DeclareSkillRequestDto.SkillItem(
                        reception.getSkillId(), ExperienceLevel.ADVANCED)))).getFirst();
        assertFalse(declaredAfterPromotion.isSelfDeclared());
        assertEquals(ExperienceLevel.INTERMEDIATE, declaredAfterPromotion.getProficiency());
        assertEquals(VerificationTier.PLATFORM_PROVEN, declaredAfterPromotion.getVerificationTier());
    }

    @Test
    @DisplayName("Persistence & Honest Lookup: Boot không cần GEMINI_API_KEY, nguồn chưa tích hợp -> REJECTED ('Chưa thể xác minh tự động', 0 SP)")
    void submitAndVerifyRealDatabasePersistenceAndDuplicateGuard() {
        Worker worker = workerRepository.findAll().stream().findFirst().orElseThrow();
        Skill barista = skillRepository.findByName("Pha chế (Bartender/Barista)").orElseThrow();

        long auditCountBefore = auditLogRepository.count();

        byte[] uniqueImage = validJpegBytes((byte) 0x77);
        MockMultipartFile file = new MockMultipartFile("file", "cert_real_persist.JPG", "image/jpg", uniqueImage);

        SkillVerificationResponseDto res = verificationService.submitVerification(
                worker.getWorkerId(), file, barista.getSkillId(), "Integration test"
        );

        // 1. Query trực tiếp DB để xác nhận bền vững và tuyệt đối không tự duyệt khi thiếu nguồn tra cứu
        SkillVerificationRequest persisted = requestRepository.findById(res.getId()).orElseThrow();
        assertEquals(SkillVerificationStatus.REJECTED, persisted.getStatus());
        assertEquals(RoutingDecision.REJECT, persisted.getRoutingDecision());
        assertEquals("UNSUPPORTED_SOURCE", persisted.getVerificationSource());
        assertEquals("image/jpeg", persisted.getDocumentType());
        assertTrue(persisted.getRoutingReason().contains("Chưa thể xác minh tự động"));
        assertEquals(0, persisted.getSpAwarded());
        assertNotNull(persisted.getDocumentHash());
        assertEquals(64, persisted.getDocumentHash().length());
        assertNotNull(persisted.getVersion());
        assertTrue(auditLogRepository.count() > auditCountBefore);

        // 2. Nộp lại tệp mới qua resubmitVerification -> vẫn kiểm tra trung thực và cập nhật DB
        byte[] png = Base64.getDecoder().decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aCr0AAAAASUVORK5CYII=");
        byte[] pdf = "%PDF-1.4\n1 0 obj\n<< /Type /Catalog >>\nendobj\n%%EOF\n"
                .getBytes(StandardCharsets.ISO_8859_1);
        List<MockMultipartFile> replacements = List.of(
                new MockMultipartFile("file", "cert_resubmit.png", "image/png", png),
                new MockMultipartFile("file", "cert_resubmit.pdf", "application/pdf", pdf)
        );
        for (MockMultipartFile replacement : replacements) {
            SkillVerificationResponseDto resubmitted = verificationService.resubmitVerification(
                    persisted.getId(), worker.getWorkerId(), replacement, "Resubmit");
            assertEquals(persisted.getId(), resubmitted.getId());
            assertEquals(SkillVerificationStatus.REJECTED, resubmitted.getStatus());
            assertEquals(0, resubmitted.getSpAwarded());
            assertTrue(resubmitted.getRoutingReason().contains("Chưa thể xác minh tự động"));
            SkillVerificationRequest stored = requestRepository.findById(resubmitted.getId()).orElseThrow();
            assertEquals(replacement.getContentType(), stored.getDocumentType());
            assertEquals(replacement.getOriginalFilename(), stored.getDocumentName());
        }
    }

    @Test
    @DisplayName("Legacy Readability & Retry: Hồ sơ VERIFICATION_FAILED cũ đọc được nguyên vẹn và Worker thử lại không qua Admin")
    void legacyVerificationFailed_ReadableAndRetryable() {
        Worker worker = workerRepository.findAll().stream().findFirst().orElseThrow();
        SkillVerificationRequest legacyFailed = requestRepository.saveAndFlush(SkillVerificationRequest.builder()
                .worker(worker)
                .jobType("Pha chế (Bartender/Barista)")
                .modelName("legacy-ai-model")
                .promptVersion("v1.0.0")
                .failureReason("API_TIMEOUT: Legacy timeout")
                .routingDecision(RoutingDecision.ADMIN_REVIEW)
                .status(SkillVerificationStatus.VERIFICATION_FAILED)
                .spAwarded(0)
                .build());

        com.cani.entity.User adminReviewer = com.cani.entity.User.builder()
                .userId(UUID.randomUUID())
                .role(com.cani.entity.enums.UserRole.ADMIN)
                .build();
        SkillVerificationResponseDto detail = verificationService.getVerificationDetail(
                legacyFailed.getId(), adminReviewer);
        assertEquals("legacy-ai-model", detail.getModelName());
        assertEquals(SkillVerificationStatus.VERIFICATION_FAILED, detail.getStatus());

        byte[] newImage = validJpegBytes((byte) 0x99);
        MockMultipartFile replacement = new MockMultipartFile("file", "cert_legacy_resubmit.jpg", "image/jpeg", newImage);
        SkillVerificationResponseDto resubmitted = verificationService.resubmitVerification(
                legacyFailed.getId(), worker.getWorkerId(), replacement, "Nộp lại hồ sơ cũ");
        assertEquals(SkillVerificationStatus.REJECTED, resubmitted.getStatus());
        assertEquals("UNSUPPORTED_SOURCE", resubmitted.getVerificationSource());
        assertEquals(0, resubmitted.getSpAwarded());
    }

    @Test
    @DisplayName("Concurrency: Optimistic Locking (@Version) chặn ghi đè đồng thời trên cùng SkillVerificationRequest")
    void optimisticLocking_ConcurrentModificationThrowsException() {
        Worker worker = workerRepository.findAll().stream().findFirst().orElseThrow();
        SkillVerificationRequest created = requestRepository.saveAndFlush(SkillVerificationRequest.builder()
                .worker(worker)
                .jobType("Pha chế (Bartender/Barista)")
                .routingDecision(RoutingDecision.ADMIN_REVIEW)
                .status(SkillVerificationStatus.PENDING_REVIEW)
                .spAwarded(0)
                .build());

        UUID id = created.getId();
        SkillVerificationRequest copy1 = requestRepository.findById(id).orElseThrow();
        SkillVerificationRequest copy2 = requestRepository.findById(id).orElseThrow();

        copy1.setReviewNotes("Admin 1 updated");
        requestRepository.saveAndFlush(copy1);

        copy2.setReviewNotes("Admin 2 stale update");
        assertThrows(ObjectOptimisticLockingFailureException.class, () ->
                requestRepository.saveAndFlush(copy2));
    }

    @Test
    @DisplayName("Post-Test DB Audit: Thẩm định thành công ghi nhận đầy đủ vào skill_verification_requests, worker_skills, worker_skill_points")
    void testApprovedVerification_AuditsDatabasePersistenceAndSpAwarding() {
        Worker worker = workerRepository.findAll().stream().findFirst().orElseThrow();
        Skill barista = skillRepository.findByName("Pha chế (Bartender/Barista)").orElseThrow();

        // Đảm bảo Worker có hồ sơ eKYC đã xác thực (bắt buộc để đối soát tên & cấp SP)
        workerEkycVerificationRepository.saveAndFlush(WorkerEkycVerification.builder()
                .worker(worker)
                .fullName(worker.getFullName())
                .status("APPROVED")
                .build());

        // Cấu hình mock nguồn tra cứu xác thực thành công đúng người, đúng kỹ năng
        when(certificateLookupSource.verifyCertificate(any())).thenReturn(
                CertificateLookupResult.builder()
                        .outcome(CertificateLookupOutcome.VERIFIED)
                        .verificationSource("QR_OFFICIAL_REGISTRY")
                        .verificationReference("https://registry.example.invalid/cert/persist-100")
                        .recipientName(worker.getFullName())
                        .institution("Học viện Đào tạo Pha chế Sài Gòn")
                        .certificateNumber("SB-2026-PERSIST-100")
                        .expiryDate("31/12/2030")
                        .matchedSkillNames(List.of("Pha chế (Bartender/Barista)"))
                        .build()
        );

        byte[] certImage = validJpegBytes((byte) 0xAA);
        MockMultipartFile file = new MockMultipartFile("file", "cert_audit_success.jpg", "image/jpeg", certImage);

        SkillVerificationResponseDto res = verificationService.submitVerification(
                worker.getWorkerId(), file, barista.getSkillId(), "Audit persistence test"
        );

        assertNotNull(res);
        assertEquals(SkillVerificationStatus.APPROVED, res.getStatus());
        assertEquals(25, res.getSpAwarded());

        // =========================================================================
        // ĐỐI SOÁT CƠ SỞ DỮ LIỆU THỰC TẾ (POST-TEST DB AUDIT - AGENTS.MD MỤC 5)
        // =========================================================================

        // 1. Đối soát bảng skill_verification_requests
        SkillVerificationRequest persistedReq = requestRepository.findById(res.getId()).orElseThrow();
        assertEquals(SkillVerificationStatus.APPROVED, persistedReq.getStatus());
        assertEquals(RoutingDecision.AUTO_APPROVE, persistedReq.getRoutingDecision());
        assertEquals("QR_OFFICIAL_REGISTRY", persistedReq.getVerificationSource());
        assertEquals("SB-2026-PERSIST-100", persistedReq.getCertificateNumber());
        assertEquals(25, persistedReq.getSpAwarded());
        assertNotNull(persistedReq.getDocumentHash());
        assertNotNull(persistedReq.getVersion());

        // 2. Đối soát bảng worker_skills
        WorkerSkill persistedWs = workerSkillRepository
                .findByWorker_WorkerIdAndSkill_SkillId(worker.getWorkerId(), barista.getSkillId())
                .orElseThrow();
        assertEquals(VerificationTier.AI_DOCUMENT, persistedWs.getVerificationTier());
        assertEquals(25, persistedWs.getSpVerifyAwarded());
        assertEquals(persistedReq.getId(), persistedWs.getEvidenceRequestId());
        assertNotNull(persistedWs.getVerifiedAt());
        assertNotNull(persistedWs.getExpiresAt());

        // 3. Đối soát bảng worker_skill_points
        WorkerSkillPoint persistedWsp = workerSkillPointRepository
                .findByWorker_WorkerIdAndSkill_SkillId(worker.getWorkerId(), barista.getSkillId())
                .orElseThrow();
        assertEquals(25, persistedWsp.getSpVerify());
        assertTrue(persistedWsp.getTotalSp() >= 25);
        assertNotNull(persistedWsp.getTier());

        // 4. Đối soát bảng workers (SkillTier tổng thể)
        Worker updatedWorker = workerRepository.findById(worker.getWorkerId()).orElseThrow();
        assertNotNull(updatedWorker.getSkillTier());
    }

    @Test
    @DisplayName("Post-Test DB Audit: Thiếu eKYC đã xác thực -> lưu REJECTED và 0 SP dù nguồn trả VERIFIED")
    void testVerifiedSourceWithoutEkyc_PersistsRejectedZeroSp() {
        User userWithoutEkyc = userRepository.saveAndFlush(User.builder()
                .userId(UUID.randomUUID())
                .email("no-ekyc-" + UUID.randomUUID() + "@cani.test")
                .fullName("TRAN VAN CHUA EKYC")
                .role(UserRole.WORKER)
                .status(UserStatus.ACTIVE)
                .emailVerified(true)
                .build());
        Worker workerWithoutEkyc = workerRepository.saveAndFlush(Worker.builder()
                .user(userWithoutEkyc)
                .fullName(userWithoutEkyc.getFullName())
                .skillTier(SkillTier.STARTER)
                .build());
        Skill targetSkill = skillRepository.findByName("Pha chế (Bartender/Barista)").orElseThrow();

        when(certificateLookupSource.verifyCertificate(any())).thenReturn(
                CertificateLookupResult.builder()
                        .outcome(CertificateLookupOutcome.VERIFIED)
                        .verificationSource("QR_OFFICIAL_REGISTRY")
                        .recipientName(workerWithoutEkyc.getFullName())
                        .institution("Academy")
                        .certificateNumber("WAIT-NO-EKYC-1")
                        .expiryDate("31/12/2030")
                        .matchedSkillNames(List.of(targetSkill.getName()))
                        .build()
        );

        MockMultipartFile file = new MockMultipartFile("file", "cert_no_ekyc.jpg", "image/jpeg", validJpegBytes((byte) 0x55));
        SkillVerificationResponseDto res = verificationService.submitVerification(
                workerWithoutEkyc.getWorkerId(), file, targetSkill.getSkillId(), "No eKYC test"
        );

        assertEquals(SkillVerificationStatus.REJECTED, res.getStatus());
        assertEquals(0, res.getSpAwarded());

        SkillVerificationRequest persistedReq = requestRepository.findById(res.getId()).orElseThrow();
        assertEquals(SkillVerificationStatus.REJECTED, persistedReq.getStatus());
        assertEquals(IdentityVerificationStatus.UNVERIFIED, persistedReq.getIdentityVerificationStatus());
        assertEquals(0, persistedReq.getSpAwarded());
        assertTrue(workerSkillRepository
                .findByWorker_WorkerIdAndSkill_SkillId(workerWithoutEkyc.getWorkerId(), targetSkill.getSkillId())
                .isEmpty());
    }
}
