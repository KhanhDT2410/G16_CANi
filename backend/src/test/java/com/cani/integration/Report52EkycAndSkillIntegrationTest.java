package com.cani.integration;

import com.cani.client.ekyc.EkycProvider;
import com.cani.client.skill.CertificateLookupSource;
import com.cani.client.skill.CertificateLookupSource.CertificateLookupOutcome;
import com.cani.client.skill.CertificateLookupSource.CertificateLookupResult;
import com.cani.dto.ekyc.EkycIdentityResultDto;
import com.cani.dto.ekyc.EkycIdentityResultDto.ExpiryDateStatus;
import com.cani.dto.ekyc.EkycIdentityResultDto.FaceCompareStatus;
import com.cani.dto.ekyc.EkycIdentityResultDto.LivenessStatus;
import com.cani.entity.*;
import com.cani.entity.enums.*;
import com.cani.repository.*;
import com.cani.service.SkillProgressionService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests covering eKYC (UC05-1, UC05-2, UC05-3, UC05-5, UC05-6)
 * and Skill Verification / Progression (UC43-1, UC43-2, UC44-1, UC44-2, UC46-1, UC46-2, UC48-1)
 * using real H2 JPA persistence and MockMvc, mocking only external VNPT/AI boundaries.
 */
@SpringBootTest(properties = {
        "cani.security.ekyc-hash-pepper=test-ekyc-hash-pepper-32chars!!"
})
@ActiveProfiles("h2")
@AutoConfigureMockMvc
@DisplayName("Report 5.2 Group C — eKYC & Skill Verification Integration Suite")
class Report52EkycAndSkillIntegrationTest {

    private static final String CONSENT_VERSION = "2026.11-nd13-v1";
    private static final byte[] VALID_JPEG = new byte[]{
            (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10, 0x4A, 0x46, 0x49, 0x46
    };

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    @Autowired private UserRepository userRepository;
    @Autowired private WorkerRepository workerRepository;
    @Autowired private EventOrganizerRepository eoRepository;
    @Autowired private WorkerEkycVerificationRepository workerEkycRepository;
    @Autowired private EoEkycVerificationRepository eoEkycRepository;
    @Autowired private SkillRepository skillRepository;
    @Autowired private WorkerSkillRepository workerSkillRepository;
    @Autowired private WorkerSkillPointRepository workerSkillPointRepository;
    @Autowired private SkillVerificationRequestRepository skillVerificationRepository;
    @Autowired private EventRepository eventRepository;
    @Autowired private ShiftRepository shiftRepository;
    @Autowired private ShiftAssignmentRepository assignmentRepository;
    @Autowired private AttendanceLogRepository attendanceLogRepository;
    @Autowired private SkillProgressionService skillProgressionService;

    @MockitoBean private EkycProvider ekycProvider;
    @MockitoBean private CertificateLookupSource certificateLookupSource;

    @Test
    void organizerBackgroundSubmissionReturnsAcceptedAndPersistsFinalResult() throws Exception {
        String tag = shortTag();
        EventOrganizer organizer = createEo("eo-bg-" + tag, VerificationStatus.PENDING);
        CountDownLatch providerStarted = new CountDownLatch(1);
        CountDownLatch releaseProvider = new CountDownLatch(1);
        when(ekycProvider.verifyIdentity(any(), any(), any(), any(), any(), any())).thenAnswer(call -> {
            providerStarted.countDown();
            if (!releaseProvider.await(20, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Background provider did not receive the test release signal");
            }
            return validMatchResult(uniqueCccd(tag), "SYNTHETIC ORGANIZER");
        });
        String auth = tokenFor(organizer.getUser());
        UUID id;
        try {
            MvcResult response = mockMvc.perform(multipart("/api/v1/eo/ekyc/submit")
                            .file(jpegFile("frontImage", (byte) 0x31))
                            .file(jpegFile("backImage", (byte) 0x32))
                            .file(jpegFile("selfieImage", (byte) 0x33))
                            .param("background", "true")
                            .param("consentAccepted", "true")
                            .param("consentNoticeVersion", CONSENT_VERSION)
                            .header("Authorization", auth))
                    .andExpect(status().isAccepted())
                    .andExpect(jsonPath("$.data.status").value("PROCESSING"))
                    .andReturn();
            id = UUID.fromString(objectMapper.readTree(response.getResponse().getContentAsString())
                    .path("data").path("verificationId").asText());
            var queued = eoEkycRepository.findById(id).orElseThrow();
            assertThat(queued.getBackgroundQueuedAt()).isNotNull();
            assertThat(List.of(queued.getFrontImageUrl(), queued.getBackImageUrl(), queued.getSelfieImageUrl()))
                    .allMatch(key -> key.startsWith("eo/"));
            assertThat(queued.getConsentNoticeVersion()).isEqualTo(CONSENT_VERSION);
            assertThat(providerStarted.await(10, TimeUnit.SECONDS)).isTrue();
            mockMvc.perform(get("/api/v1/eo/ekyc/status").header("Authorization", auth))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.verificationId").value(id.toString()))
                    .andExpect(jsonPath("$.data.status").value("PROCESSING"));
        } finally {
            releaseProvider.countDown();
        }
        await().atMost(java.time.Duration.ofSeconds(10)).untilAsserted(() -> {
            var completed = eoEkycRepository.findById(id).orElseThrow();
            assertThat(completed.getStatus()).isEqualTo("APPROVED");
            assertThat(completed.getBackgroundQueuedAt()).isNull();
        });
        mockMvc.perform(get("/api/v1/eo/ekyc/status").header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.verificationId").value(id.toString()))
                .andExpect(jsonPath("$.data.status").value("APPROVED"));
    }

    @Test
    @DisplayName("UC05-1 & UC05-3: Approve eligible Worker eKYC and reject reused citizen ID across EO role")
    void uc05_1_and_uc05_3_approveWorkerEkyc_and_rejectCrossRoleCccdReuse() throws Exception {
        String tag = shortTag();
        String sharedCccd = uniqueCccd(tag);
        Worker worker = createWorker("wk051-" + tag, "TRAN VAN MINH", KycStatus.PENDING);
        EventOrganizer eo = createEo("eo053-" + tag, VerificationStatus.PENDING);

        when(ekycProvider.verifyIdentity(any(), any(), any(), any(), any(), any()))
                .thenReturn(validMatchResult(sharedCccd, "TRAN VAN MINH"));

        mockMvc.perform(multipart("/api/v1/workers/ekyc/submit")
                        .file(jpegFile("frontImage", (byte) 0x11))
                        .file(jpegFile("backImage", (byte) 0x12))
                        .file(jpegFile("selfieImage", (byte) 0x13))
                        .param("consentAccepted", "true")
                        .param("consentNoticeVersion", CONSENT_VERSION)
                        .header("Authorization", tokenFor(worker.getUser())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"));

        Worker persistedWorker = workerRepository.findById(worker.getWorkerId()).orElseThrow();
        assertThat(persistedWorker.getKycStatus()).isEqualTo(KycStatus.APPROVED);
        WorkerEkycVerification wkVer = workerEkycRepository
                .findTopByWorker_WorkerIdOrderByCreatedAtDesc(worker.getWorkerId()).orElseThrow();
        assertThat(wkVer.getStatus()).isEqualTo("APPROVED");
        assertThat(wkVer.getDob()).isNull(); // OCR raw minimization preserved

        // UC05-3: Unverified EO attempts eKYC with identical citizen ID
        mockMvc.perform(multipart("/api/v1/eo/ekyc/submit")
                        .file(jpegFile("frontImage", (byte) 0x21))
                        .file(jpegFile("backImage", (byte) 0x22))
                        .file(jpegFile("selfieImage", (byte) 0x23))
                        .param("cccdNumber", sharedCccd)
                        .param("consentAccepted", "true")
                        .param("consentNoticeVersion", CONSENT_VERSION)
                        .header("Authorization", tokenFor(eo.getUser())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REJECTED"))
                .andExpect(jsonPath("$.data.fraudFlags.duplicateCccd").value(true));

        EventOrganizer persistedEo = eoRepository.findById(eo.getEoId()).orElseThrow();
        assertThat(persistedEo.getVerificationStatus()).isNotEqualTo(VerificationStatus.APPROVED);
    }

    @Test
    @DisplayName("UC05-2: Approve EO eKYC and unlock event creation")
    void uc05_2_approveEoIdentity_unlocksEventCreation() throws Exception {
        String tag = shortTag();
        EventOrganizer eo = createEo("eo052-" + tag, VerificationStatus.PENDING);
        String eventPayload = objectMapper.writeValueAsString(Map.of(
                "name", "Hội thảo kỹ năng tổ chức sự kiện",
                "description", "Chia sẻ kinh nghiệm điều phối nhân sự tại hội thảo.",
                "venueAddress", "1 Trang Tien, Ha Noi",
                "venueLat", 21.0245,
                "venueLng", 105.8574,
                "eventDate", LocalDate.now().plusDays(3).toString(),
                "startTime", Instant.now().plus(3, ChronoUnit.DAYS).toString(),
                "endTime", Instant.now().plus(3, ChronoUnit.DAYS).plus(5, ChronoUnit.HOURS).toString(),
                "mode", "INVITE"
        ));

        // Before verification: blocked from creating event
        mockMvc.perform(post("/api/v1/eo/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventPayload)
                        .header("Authorization", tokenFor(eo.getUser())))
                .andExpect(status().is4xxClientError());

        // Approve EO eKYC
        when(ekycProvider.verifyIdentity(any(), any(), any(), any(), any(), any()))
                .thenReturn(validMatchResult(uniqueCccd(tag), "NGUYEN THI LAN"));

        mockMvc.perform(multipart("/api/v1/eo/ekyc/submit")
                        .file(jpegFile("frontImage", (byte) 0x31))
                        .file(jpegFile("backImage", (byte) 0x32))
                        .file(jpegFile("selfieImage", (byte) 0x33))
                        .param("consentAccepted", "true")
                        .param("consentNoticeVersion", CONSENT_VERSION)
                        .header("Authorization", tokenFor(eo.getUser())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"));

        EventOrganizer persistedEo = eoRepository.findById(eo.getEoId()).orElseThrow();
        assertThat(persistedEo.getVerificationStatus()).isEqualTo(VerificationStatus.APPROVED);

        // After verification: event creation succeeds
        mockMvc.perform(post("/api/v1/eo/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventPayload)
                        .header("Authorization", tokenFor(eo.getUser())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DRAFT"));
    }

    @Test
    @DisplayName("UC05-5 & UC05-6: Recover from provider timeout and reject identity below face-match threshold")
    void uc05_5_and_uc05_6_timeoutRecovery_and_belowThresholdRejection() throws Exception {
        String tag = shortTag();
        Worker timeoutWorker = createWorker("wk055-" + tag, "LE VAN HUNG", KycStatus.PENDING);

        EkycIdentityResultDto timeoutResult = EkycIdentityResultDto.builder()
                .providerName("VNPT_EKYC")
                .faceCompareStatus(FaceCompareStatus.TIMEOUT)
                .technicalFailure(true)
                .technicalErrorCode("VNPT_FACE_COMPARE_TIMEOUT")
                .routingReason("VNPT timeout")
                .build();

        // Attempt 1: provider times out -> TECHNICAL_FAILURE, worker stays PENDING (recoverable)
        when(ekycProvider.verifyIdentity(any(), any(), any(), any(), any(), any()))
                .thenReturn(timeoutResult);

        mockMvc.perform(multipart("/api/v1/workers/ekyc/submit")
                        .file(jpegFile("frontImage", (byte) 0x41))
                        .file(jpegFile("backImage", (byte) 0x42))
                        .file(jpegFile("selfieImage", (byte) 0x43))
                        .param("consentAccepted", "true")
                        .param("consentNoticeVersion", CONSENT_VERSION)
                        .header("Authorization", tokenFor(timeoutWorker.getUser())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("TECHNICAL_FAILURE"))
                .andExpect(jsonPath("$.data.retryable").value(true));

        assertThat(workerRepository.findById(timeoutWorker.getWorkerId()).orElseThrow().getKycStatus())
                .isEqualTo(KycStatus.PENDING);

        // Attempt 2: provider recovers -> APPROVED
        when(ekycProvider.verifyIdentity(any(), any(), any(), any(), any(), any()))
                .thenReturn(validMatchResult(uniqueCccd(tag), "LE VAN HUNG"));

        mockMvc.perform(multipart("/api/v1/workers/ekyc/submit")
                        .file(jpegFile("frontImage", (byte) 0x41))
                        .file(jpegFile("backImage", (byte) 0x42))
                        .file(jpegFile("selfieImage", (byte) 0x43))
                        .param("consentAccepted", "true")
                        .param("consentNoticeVersion", CONSENT_VERSION)
                        .header("Authorization", tokenFor(timeoutWorker.getUser())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"));

        assertThat(workerRepository.findById(timeoutWorker.getWorkerId()).orElseThrow().getKycStatus())
                .isEqualTo(KycStatus.APPROVED);

        // UC05-6: Below face-match threshold (79%) -> REJECTED
        Worker lowMatchWorker = createWorker("wk056-" + tag, "PHAM THI MAI", KycStatus.PENDING);
        EkycIdentityResultDto lowMatchResult = validMatchResult(uniqueCccd("6" + tag.substring(1)), "PHAM THI MAI");
        lowMatchResult.setFaceMatchScore(79.0);
        lowMatchResult.setFaceCompareStatus(FaceCompareStatus.BELOW_THRESHOLD);
        lowMatchResult.setFaceCompareMessage("BELOW_THRESHOLD");
        when(ekycProvider.verifyIdentity(any(), any(), any(), any(), any(), any()))
                .thenReturn(lowMatchResult);

        mockMvc.perform(multipart("/api/v1/workers/ekyc/submit")
                        .file(jpegFile("frontImage", (byte) 0x51))
                        .file(jpegFile("backImage", (byte) 0x52))
                        .file(jpegFile("selfieImage", (byte) 0x53))
                        .param("consentAccepted", "true")
                        .param("consentNoticeVersion", CONSENT_VERSION)
                        .header("Authorization", tokenFor(lowMatchWorker.getUser())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REJECTED"));

        assertThat(workerRepository.findById(lowMatchWorker.getWorkerId()).orElseThrow().getKycStatus())
                .isNotEqualTo(KycStatus.APPROVED);
    }

    @Test
    @DisplayName("UC43-1, UC43-2, UC46-1, UC46-2: Certificate upload, duplicate hash block, AI match & wrong-owner reject")
    void uc43_and_uc46_certificateApiFlows() throws Exception {
        String tag = shortTag();
        Worker worker = createWorker("wk43-" + tag, "NGUYEN VAN BAO", KycStatus.APPROVED);
        workerEkycRepository.saveAndFlush(WorkerEkycVerification.builder()
                .worker(worker)
                .fullName(worker.getFullName())
                .status("APPROVED")
                .build());
        Skill barista = createSkill("Barista-" + tag);

        // UC43-1 & UC46-1: Eligible certificate matching verified owner
        when(certificateLookupSource.verifyCertificate(any())).thenReturn(
                CertificateLookupResult.builder()
                        .outcome(CertificateLookupOutcome.VERIFIED)
                        .verificationSource("QR_OFFICIAL_REGISTRY")
                        .verificationReference("https://registry.cani.test/cert/" + tag)
                        .recipientName(worker.getFullName())
                        .institution("Academy " + tag)
                        .certificateNumber("CERT-" + tag)
                        .expiryDate("31/12/2030")
                        .matchedSkillNames(List.of(barista.getName()))
                        .build()
        );

        MockMultipartFile validCert = jpegFile("file", (byte) 0x61);
        mockMvc.perform(multipart("/api/v1/workers/skills/verify")
                        .file(validCert)
                        .param("skillId", barista.getSkillId().toString())
                        .param("notes", "UC43-1 / UC46-1 valid upload")
                        .header("Authorization", tokenFor(worker.getUser())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("APPROVED"))
                .andExpect(jsonPath("$.data.spAwarded").value(25));

        WorkerSkill ws = workerSkillRepository
                .findByWorker_WorkerIdAndSkill_SkillId(worker.getWorkerId(), barista.getSkillId()).orElseThrow();
        assertThat(ws.getVerificationTier()).isEqualTo(VerificationTier.AI_DOCUMENT);

        // UC43-2: Re-uploading identical file bytes is rejected cleanly
        mockMvc.perform(multipart("/api/v1/workers/skills/verify")
                        .file(jpegFile("file", (byte) 0x61))
                        .param("skillId", barista.getSkillId().toString())
                        .header("Authorization", tokenFor(worker.getUser())))
                .andExpect(status().is4xxClientError());

        // UC46-2: Certificate belonging to a different person -> REJECTED, 0 SP
        Skill otherSkill = createSkill("MC-" + tag);
        when(certificateLookupSource.verifyCertificate(any())).thenReturn(
                CertificateLookupResult.builder()
                        .outcome(CertificateLookupOutcome.MISMATCH)
                        .verificationSource("QR_OFFICIAL_REGISTRY")
                        .recipientName("NGUOI LA HOAN TOAN")
                        .matchedSkillNames(List.of(otherSkill.getName()))
                        .reason("Tên trên chứng chỉ không khớp chủ tài khoản eKYC")
                        .build()
        );

        mockMvc.perform(multipart("/api/v1/workers/skills/verify")
                        .file(jpegFile("file", (byte) 0x62))
                        .param("skillId", otherSkill.getSkillId().toString())
                        .header("Authorization", tokenFor(worker.getUser())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("REJECTED"))
                .andExpect(jsonPath("$.data.spAwarded").value(0));

        assertThat(workerSkillRepository.findByWorker_WorkerIdAndSkill_SkillId(
                worker.getWorkerId(), otherSkill.getSkillId())).isEmpty();
    }

    @Test
    @DisplayName("UC44-1 & UC44-2: Promote to PLATFORM_PROVEN only when all six gates are satisfied")
    void uc44_1_and_uc44_2_platformProvenSixGates() {
        String tag = shortTag();
        Worker worker = createWorker("wk44-" + tag, "DOAN QUOC TUAN", KycStatus.APPROVED);
        worker.setReliabilityScore(85);
        worker.setTotalShiftsCompleted(3);
        worker.setTotalNoshows(0);
        worker = workerRepository.saveAndFlush(worker);

        Skill skill = createSkill("Logistics-" + tag);
        workerSkillRepository.saveAndFlush(WorkerSkill.builder()
                .worker(worker)
                .skill(skill)
                .proficiency(ExperienceLevel.INTERMEDIATE)
                .verificationTier(VerificationTier.SELF_DECLARED)
                .spVerifyAwarded(0)
                .build());

        // UC44-2: 5/6 gates met (only 2 completed shifts < min 3) -> stays SELF_DECLARED
        WorkerSkillPoint wsp = workerSkillPointRepository.saveAndFlush(WorkerSkillPoint.builder()
                .worker(worker)
                .skill(skill)
                .jobType(skill.getName())
                .totalShiftsCompleted(2)
                .totalShiftsCancelled(0)
                .ratingCount(1)
                .avgRating(new BigDecimal("4.80"))
                .spExperience(40)
                .spRating(10)
                .totalSp(50)
                .tier(SkillTier.BRONZE)
                .build());

        skillProgressionService.recheckTierProgression(worker);
        assertThat(workerSkillRepository.findByWorker_WorkerIdAndSkill_SkillId(
                worker.getWorkerId(), skill.getSkillId()).orElseThrow().getVerificationTier())
                .isEqualTo(VerificationTier.SELF_DECLARED);

        // UC44-1: Complete 3rd shift so all 6 gates are met -> promoted to PLATFORM_PROVEN
        wsp.setTotalShiftsCompleted(3);
        workerSkillPointRepository.saveAndFlush(wsp);

        skillProgressionService.recheckTierProgression(worker);
        WorkerSkill promoted = workerSkillRepository.findByWorker_WorkerIdAndSkill_SkillId(
                worker.getWorkerId(), skill.getSkillId()).orElseThrow();
        assertThat(promoted.getVerificationTier()).isEqualTo(VerificationTier.PLATFORM_PROVEN);
        assertThat(promoted.getSpVerifyAwarded()).isGreaterThanOrEqualTo(VerificationTier.PLATFORM_PROVEN.getSpVerify());
    }

    @Test
    @DisplayName("UC48-1: Confirm completion and 5-star review award Experience and Rating Skill Points strictly once")
    void uc48_1_verifyAndRateAwardSkillPointsOnce() throws Exception {
        String tag = shortTag();
        EventOrganizer eo = createEo("eo48-" + tag, VerificationStatus.APPROVED);
        Worker worker = createWorker("wk48-" + tag, "VO MINH TRI", KycStatus.APPROVED);
        Skill skill = createSkill("Setup-" + tag);

        Event event = eventRepository.saveAndFlush(Event.builder()
                .eventOrganizer(eo)
                .name("UC48 Event " + tag)
                .venueAddress("1 Trang Tien, Ha Noi")
                .venueLat(21.0245)
                .venueLng(105.8574)
                .eventDate(LocalDate.now())
                .startTime(Instant.now().minus(3, ChronoUnit.HOURS))
                .endTime(Instant.now().minus(1, ChronoUnit.HOURS))
                .mode(EventMode.INVITE)
                .status(EventStatus.COMPLETED)
                .build());
        Shift shift = shiftRepository.saveAndFlush(Shift.builder()
                .event(event)
                .jobType(skill.getName())
                .performedSkillId(skill.getSkillId())
                .startTime(Instant.now().minus(3, ChronoUnit.HOURS))
                .endTime(Instant.now().minus(1, ChronoUnit.HOURS))
                .hourlyWage(new BigDecimal("60000"))
                .requiredWorkers(1)
                .confirmedWorkers(1)
                .remainingWorkers(0)
                .status(ShiftStatus.COMPLETED)
                .build());
        ShiftAssignment assignment = assignmentRepository.saveAndFlush(ShiftAssignment.builder()
                .shift(shift)
                .worker(worker)
                .status(AssignmentStatus.COMPLETED)
                .eoConfirmed(false)
                .build());
        attendanceLogRepository.saveAndFlush(AttendanceLog.builder()
                .shiftAssignment(assignment)
                .worker(worker)
                .checkinTime(Instant.now().minus(3, ChronoUnit.HOURS))
                .checkoutTime(Instant.now().minus(1, ChronoUnit.HOURS))
                .hoursWorked(new BigDecimal("2.00"))
                .attendanceStatus(AttendanceStatus.CHECKED_OUT)
                .isOnTime(true)
                .build());

        // Confirm completion -> awards SP_experience once
        mockMvc.perform(post("/api/v1/eo/events/assignments/" + assignment.getAssignmentId() + "/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
                        .header("Authorization", tokenFor(eo.getUser())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.spExperienceAwarded").value(true));

        int expAfterFirstVerify = workerSkillPointRepository
                .findByWorker_WorkerIdAndSkill_SkillId(worker.getWorkerId(), skill.getSkillId())
                .orElseThrow().getSpExperience();
        assertThat(expAfterFirstVerify).isGreaterThan(0);

        // Second verify is rejected cleanly and does NOT double-award experience SP
        mockMvc.perform(post("/api/v1/eo/events/assignments/" + assignment.getAssignmentId() + "/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
                        .header("Authorization", tokenFor(eo.getUser())))
                .andExpect(status().is4xxClientError());

        int expAfterSecondVerify = workerSkillPointRepository
                .findByWorker_WorkerIdAndSkill_SkillId(worker.getWorkerId(), skill.getSkillId())
                .orElseThrow().getSpExperience();
        assertThat(expAfterSecondVerify).isEqualTo(expAfterFirstVerify);

        // Submit 5-star review -> awards SP_rating once; duplicate review rejected
        String reviewBody = objectMapper.writeValueAsString(Map.of(
                "rating", 5,
                "comment", "Xuất sắc",
                "criteriaWorkCompletion", 5,
                "criteriaPunctuality", 5,
                "criteriaProfessionalism", 5
        ));
        MvcResult revRes = mockMvc.perform(post("/api/v1/eo/events/assignments/" + assignment.getAssignmentId() + "/reviews")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(reviewBody)
                        .header("Authorization", tokenFor(eo.getUser())))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode revData = objectMapper.readTree(revRes.getResponse().getContentAsString()).path("data");
        assertThat(revData.path("rating").asInt()).isEqualTo(5);

        int ratingSpAfterReview = workerSkillPointRepository
                .findByWorker_WorkerIdAndSkill_SkillId(worker.getWorkerId(), skill.getSkillId())
                .orElseThrow().getSpRating();
        assertThat(ratingSpAfterReview).isGreaterThan(0);

        // Second review attempt is rejected cleanly -> rating SP awarded strictly once
        mockMvc.perform(post("/api/v1/eo/events/assignments/" + assignment.getAssignmentId() + "/reviews")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(reviewBody)
                        .header("Authorization", tokenFor(eo.getUser())))
                .andExpect(status().is4xxClientError());

        assertThat(workerSkillPointRepository
                .findByWorker_WorkerIdAndSkill_SkillId(worker.getWorkerId(), skill.getSkillId())
                .orElseThrow().getSpRating()).isEqualTo(ratingSpAfterReview);
    }

    // ---- Shared Test Helpers ----

    private Worker createWorker(String prefix, String fullName, KycStatus kycStatus) {
        User u = userRepository.saveAndFlush(User.builder()
                .userId(UUID.randomUUID())
                .email(prefix + "@cani.test")
                .fullName(fullName)
                .role(UserRole.WORKER)
                .status(UserStatus.ACTIVE)
                .emailVerified(true)
                .build());
        return workerRepository.saveAndFlush(Worker.builder()
                .user(u)
                .fullName(fullName)
                .kycStatus(kycStatus)
                .reliabilityScore(100)
                .baseLat(10.7769)
                .baseLng(106.7009)
                .build());
    }

    private EventOrganizer createEo(String prefix, VerificationStatus verificationStatus) {
        User u = userRepository.saveAndFlush(User.builder()
                .userId(UUID.randomUUID())
                .email(prefix + "@cani.test")
                .fullName("EO " + prefix)
                .role(UserRole.EVENT_ORGANIZER)
                .status(UserStatus.ACTIVE)
                .emailVerified(true)
                .build());
        return eoRepository.saveAndFlush(EventOrganizer.builder()
                .user(u)
                .companyName("Company " + prefix)
                .verificationStatus(verificationStatus)
                .build());
    }

    private Skill createSkill(String name) {
        return skillRepository.saveAndFlush(Skill.builder()
                .name(name)
                .category("Test")
                .description("Integration test skill")
                .isActive(true)
                .build());
    }

    private static MockMultipartFile jpegFile(String paramName, byte marker) {
        byte[] bytes = VALID_JPEG.clone();
        bytes[bytes.length - 1] = marker;
        return new MockMultipartFile(paramName, paramName + ".jpg", "image/jpeg", bytes);
    }

    private static EkycIdentityResultDto validMatchResult(String cccd, String fullName) {
        return EkycIdentityResultDto.builder()
                .providerName("VNPT_EKYC")
                .providerReference("REF_" + UUID.randomUUID().toString().substring(0, 8))
                .idNumber(cccd)
                .fullName(fullName)
                .dob("15/05/2001")
                .gender("Nam")
                .nationality("Việt Nam")
                .expiryDate("15/05/2041")
                .issueDate("10/05/2021")
                .expiryStatus(ExpiryDateStatus.VALID)
                .faceCompareStatus(FaceCompareStatus.MATCH)
                .faceCompareMessage("MATCH")
                .faceMatchScore(94.0)
                .livenessStatus(LivenessStatus.PASSED)
                .backCardVerified(true)
                .documentLegal(true)
                .fakeDocument(false)
                .technicalFailure(false)
                .build();
    }

    private static String shortTag() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    private static String uniqueCccd(String tag) {
        long val = Math.abs(tag.hashCode()) % 900_000_000L + 100_000_000L;
        return "079" + val;
    }

    private static String tokenFor(User user) {
        return "Bearer dev-token-" + user.getUserId();
    }
}
