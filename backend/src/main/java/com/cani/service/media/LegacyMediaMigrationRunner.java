package com.cani.service.media;

import com.cani.entity.AttendanceLog;
import com.cani.entity.DisputeEvidence;
import com.cani.entity.Payment;
import com.cani.entity.User;
import com.cani.repository.AttendanceLogRepository;
import com.cani.repository.DisputeEvidenceRepository;
import com.cani.repository.PaymentRepository;
import com.cani.repository.UserRepository;
import com.cani.service.SupabaseStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Runner chạy một lần (chỉ kích hoạt khi {@code cani.migration.media.enabled=true})
 * để chuyển đổi dữ liệu ảnh Base64 {@code data:image/...} cũ trong DB sang Cloudinary (avatar)
 * và Supabase Private Bucket ({@code priv:evidence/...}).
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "cani.migration.media.enabled", havingValue = "true")
public class LegacyMediaMigrationRunner implements ApplicationRunner {

    private final UserRepository userRepository;
    private final PaymentRepository paymentRepository;
    private final AttendanceLogRepository attendanceLogRepository;
    private final DisputeEvidenceRepository disputeEvidenceRepository;
    private final CloudinaryStorageService cloudinaryStorageService;
    private final SupabaseStorageService supabaseStorageService;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        MigrationStats stats = runMigration();
        log.info(
                "Hoàn tất dọn dữ liệu ảnh Base64 cũ: migrated={}, skipped={}, failed={}",
                stats.migrated(), stats.skipped(), stats.failed()
        );
    }

    public MigrationStats runMigration() {
        int migrated = 0;
        int skipped = 0;
        int failed = 0;

        if (cloudinaryStorageService.isEnabled()) {
            for (User user : userRepository.findAll()) {
                if (!MediaValidationHelper.isBase64DataUri(user.getAvatarUrl())) {
                    skipped++;
                    continue;
                }
                Optional<MultipartFile> decoded = decodeDataUri(user.getAvatarUrl(), "avatar_" + user.getUserId());
                if (decoded.isEmpty()) {
                    failed++;
                    continue;
                }
                Optional<String> url = cloudinaryStorageService.uploadPublicImage(
                        "avatars", "user_" + user.getUserId(), decoded.get());
                if (url.isPresent()) {
                    user.setAvatarUrl(url.get());
                    userRepository.save(user);
                    migrated++;
                } else {
                    failed++;
                }
            }
        }

        if (supabaseStorageService.isEnabled()) {
            for (Payment payment : paymentRepository.findAll()) {
                if (!MediaValidationHelper.isBase64DataUri(payment.getPaymentProofUrl())) {
                    skipped++;
                    continue;
                }
                UUID eoUserId = payment.getEventOrganizer() != null && payment.getEventOrganizer().getUser() != null
                        ? payment.getEventOrganizer().getUser().getUserId()
                        : null;
                Optional<String> ref = migrateEvidence("payments", eoUserId, "pay", payment.getPaymentProofUrl());
                if (ref.isPresent()) {
                    payment.setPaymentProofUrl(ref.get());
                    paymentRepository.save(payment);
                    migrated++;
                } else {
                    failed++;
                }
            }

            for (AttendanceLog logRow : attendanceLogRepository.findAll()) {
                if (!MediaValidationHelper.isBase64DataUri(logRow.getProofImageUrl())) {
                    skipped++;
                    continue;
                }
                UUID workerUserId = logRow.getWorker() != null && logRow.getWorker().getUser() != null
                        ? logRow.getWorker().getUser().getUserId()
                        : null;
                Optional<String> ref = migrateEvidence("proofs", workerUserId, "proof", logRow.getProofImageUrl());
                if (ref.isPresent()) {
                    logRow.setProofImageUrl(ref.get());
                    attendanceLogRepository.save(logRow);
                    migrated++;
                } else {
                    failed++;
                }
            }

            for (DisputeEvidence evidence : disputeEvidenceRepository.findAll()) {
                if (!MediaValidationHelper.isBase64DataUri(evidence.getFileUrl())) {
                    skipped++;
                    continue;
                }
                Optional<String> ref = migrateEvidence("disputes", evidence.getParty(), "dsp", evidence.getFileUrl());
                if (ref.isPresent()) {
                    evidence.setFileUrl(ref.get());
                    disputeEvidenceRepository.save(evidence);
                    migrated++;
                } else {
                    failed++;
                }
            }
        }

        return new MigrationStats(migrated, skipped, failed);
    }

    private Optional<String> migrateEvidence(String domain, UUID uploaderUserId, String prefix, String dataUri) {
        Optional<MultipartFile> decoded = decodeDataUri(dataUri, prefix + "_" + UUID.randomUUID().toString().replace("-", ""));
        if (decoded.isEmpty()) {
            return Optional.empty();
        }
        MultipartFile file = decoded.get();
        String filename = file.getOriginalFilename();
        try {
            String stored = supabaseStorageService.uploadEvidenceWithLocalFallback(
                    domain, uploaderUserId, "uploads/" + domain, "/api/v1/media/local/", filename, file);
            return stored.startsWith(SupabaseStorageService.EVIDENCE_REF_PREFIX)
                    ? Optional.of(stored)
                    : Optional.empty();
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    Optional<MultipartFile> decodeDataUri(String raw, String baseName) {
        if (!MediaValidationHelper.isBase64DataUri(raw)) {
            return Optional.empty();
        }
        int commaIdx = raw.indexOf(',');
        if (commaIdx <= 0 || commaIdx >= raw.length() - 1) {
            return Optional.empty();
        }
        String header = raw.substring(0, commaIdx).toLowerCase(Locale.ROOT);
        String mime = "image/jpeg";
        String ext = "jpg";
        if (header.contains("image/png")) {
            mime = "image/png";
            ext = "png";
        } else if (header.contains("image/webp")) {
            mime = "image/webp";
            ext = "webp";
        } else if (header.contains("image/gif")) {
            mime = "image/gif";
            ext = "gif";
        }
        try {
            String base64Body = raw.substring(commaIdx + 1).replaceAll("\\s+", "");
            byte[] bytes = Base64.getDecoder().decode(base64Body);
            if (bytes.length == 0) {
                return Optional.empty();
            }
            return Optional.of(new InMemoryMultipartFile("file", baseName + "." + ext, mime, bytes));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public record MigrationStats(int migrated, int skipped, int failed) {
    }

    private static final class InMemoryMultipartFile implements MultipartFile {
        private final String name;
        private final String originalFilename;
        private final String contentType;
        private final byte[] bytes;

        private InMemoryMultipartFile(String name, String originalFilename, String contentType, byte[] bytes) {
            this.name = name;
            this.originalFilename = originalFilename;
            this.contentType = contentType;
            this.bytes = bytes;
        }

        @Override public String getName() { return name; }
        @Override public String getOriginalFilename() { return originalFilename; }
        @Override public String getContentType() { return contentType; }
        @Override public boolean isEmpty() { return bytes.length == 0; }
        @Override public long getSize() { return bytes.length; }
        @Override public byte[] getBytes() { return bytes; }
        @Override public InputStream getInputStream() { return new ByteArrayInputStream(bytes); }
        @Override public void transferTo(File dest) throws IOException { Files.write(dest.toPath(), bytes); }
    }
}
