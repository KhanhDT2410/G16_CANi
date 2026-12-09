package com.cani.service.ekyc.storage;

import com.cani.exception.AppException;
import com.cani.exception.BadRequestException;
import com.cani.exception.ResourceNotFoundException;
import com.cani.security.crypto.AesGcmCryptoUtil;
import com.cani.service.SupabaseStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Triển khai Private Storage trên Supabase Private Bucket ({@code cani-kyc-private})
 * kết hợp mã hóa nhị phân AES-256-GCM at-rest trước khi ghi object (tuân thủ Nghị định 13/2023/NĐ-CP).
 * Khi chạy offline / H2 / Unit Test (Supabase disabled), tự động ủy quyền về {@link LocalPrivateEkycImageStorage}.
 */
@Slf4j
@Primary
@Component
@RequiredArgsConstructor
public class SupabaseEncryptedEkycImageStorage implements EkycImageStorage {

    public static final String PROVIDER_NAME = "SUPABASE_PRIVATE_AES256";
    private static final Set<String> SAFE_EXTENSIONS = Set.of("jpg", "jpeg", "png", "webp");
    private static final Set<String> ALLOWED_SCOPES = Set.of("worker", "eo");
    private static final Set<String> ALLOWED_SLOTS = Set.of("front", "back", "selfie");

    private final SupabaseStorageService supabaseStorageService;
    private final LocalPrivateEkycImageStorage localFallback;

    @Override
    public StoredObject store(
            String ownerScope,
            UUID ownerId,
            String slot,
            byte[] bytes,
            String extension,
            String mimeType
    ) {
        if (bytes == null || bytes.length == 0) {
            throw new BadRequestException("Nội dung ảnh eKYC không được trống.");
        }
        String scope = ownerScope != null ? ownerScope.trim().toLowerCase(Locale.ROOT) : "";
        String normalizedSlot = slot != null ? slot.trim().toLowerCase(Locale.ROOT) : "";
        if (!ALLOWED_SCOPES.contains(scope) || !ALLOWED_SLOTS.contains(normalizedSlot) || ownerId == null) {
            throw new BadRequestException("Tham số phân vùng lưu trữ ảnh eKYC không hợp lệ.");
        }

        if (supabaseStorageService == null || !supabaseStorageService.isEnabled()) {
            return localFallback.store(scope, ownerId, normalizedSlot, bytes, extension, mimeType);
        }

        String ext = (extension != null && SAFE_EXTENSIONS.contains(extension.toLowerCase(Locale.ROOT)))
                ? extension.toLowerCase(Locale.ROOT)
                : "jpg";
        String objectKey = scope + "/" + ownerId + "/" + UUID.randomUUID().toString().replace("-", "")
                + "_" + normalizedSlot + "." + ext;

        try {
            byte[] encryptedBytes = AesGcmCryptoUtil.encryptBytes(bytes, AesGcmCryptoUtil.getEkycSecretKey());
            boolean uploaded = supabaseStorageService.uploadPrivateBytes(
                    supabaseStorageService.getKycBucket(),
                    objectKey,
                    encryptedBytes,
                    MediaType.APPLICATION_OCTET_STREAM
            );
            if (!uploaded) {
                throw new IllegalStateException("Upload trả về false");
            }
            return StoredObject.builder()
                    .objectKey(objectKey)
                    .sha256Hash(computeSha256(bytes))
                    .sizeBytes(bytes.length)
                    .contentType(mimeType != null ? mimeType : "image/jpeg")
                    .storageProvider(PROVIDER_NAME)
                    .build();
        } catch (Exception e) {
            log.error("Lỗi nghiêm trọng khi mã hóa/lưu ảnh eKYC lên Supabase Private Bucket [scope={}, slot={}]: {}",
                    scope, normalizedSlot, e.getMessage());
            throw new AppException("Không thể lưu trữ ảnh xác minh danh tính vào kho bảo mật. Vui lòng thử lại sau.",
                    HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    @Override
    public Resource loadAsResource(String objectKey) {
        if (!isManagedObjectKey(objectKey)) {
            throw new ResourceNotFoundException("Không tìm thấy tệp ảnh eKYC trong kho lưu trữ bảo mật.");
        }
        if (supabaseStorageService != null && supabaseStorageService.isEnabled()) {
            Optional<byte[]> rawOpt = supabaseStorageService.downloadPrivateBytes(
                    supabaseStorageService.getKycBucket(),
                    objectKey.trim()
            );
            if (rawOpt.isPresent()) {
                byte[] plainBytes = AesGcmCryptoUtil.decryptBytes(rawOpt.get(), AesGcmCryptoUtil.getEkycSecretKey());
                String filename = extractFilename(objectKey);
                return new ByteArrayResource(plainBytes) {
                    @Override
                    public String getFilename() {
                        return filename;
                    }
                };
            }
        }
        if (localFallback.exists(objectKey)) {
            return localFallback.loadAsResource(objectKey);
        }
        throw new ResourceNotFoundException("Ảnh xác minh eKYC không tồn tại hoặc đã bị xóa theo chính sách lưu giữ.");
    }

    @Override
    public boolean exists(String objectKey) {
        if (!isManagedObjectKey(objectKey)) {
            return false;
        }
        if (supabaseStorageService != null && supabaseStorageService.isEnabled()
                && supabaseStorageService.privateObjectExists(supabaseStorageService.getKycBucket(), objectKey.trim())) {
            return true;
        }
        return localFallback.exists(objectKey);
    }

    @Override
    public boolean deleteIfPresent(String objectKey) {
        if (!isManagedObjectKey(objectKey)) {
            return true;
        }
        boolean cloudDeleted = true;
        if (supabaseStorageService != null && supabaseStorageService.isEnabled()) {
            cloudDeleted = supabaseStorageService.deletePrivateObject(
                    supabaseStorageService.getKycBucket(),
                    objectKey.trim()
            );
        }
        boolean localDeleted = localFallback.deleteIfPresent(objectKey);
        return cloudDeleted && localDeleted;
    }

    @Override
    public boolean isManagedObjectKey(String storedValue) {
        return localFallback.isManagedObjectKey(storedValue);
    }

    @Override
    public String getProviderName() {
        return (supabaseStorageService != null && supabaseStorageService.isEnabled())
                ? PROVIDER_NAME
                : localFallback.getProviderName();
    }

    private String extractFilename(String objectKey) {
        int idx = objectKey.lastIndexOf('/');
        return idx >= 0 && idx < objectKey.length() - 1 ? objectKey.substring(idx + 1) : objectKey;
    }

    private String computeSha256(byte[] bytes) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            return null;
        }
    }
}
