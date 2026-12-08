package com.cani.service;

import com.cani.config.AuthProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Service đẩy và quản lý tệp media trên Supabase Storage (cả Public Bucket và Private Bucket).
 * Khi chưa cấu hình serviceRoleKey (ví dụ chạy H2 offline hoặc Unit Test), trả về Optional.empty()
 * để các service gọi tự động fallback về lưu local disk.
 */
@Slf4j
@Service
public class SupabaseStorageService {

    public static final String MEDIA_BUCKET = "cani-media";
    public static final String EVIDENCE_PRIVATE_BUCKET = "cani-evidence-private";
    public static final String KYC_PRIVATE_BUCKET = "cani-kyc-private";
    public static final String EVIDENCE_REF_PREFIX = "priv:evidence/";

    private final AuthProperties authProperties;
    private final RestClient restClient;
    private final Set<String> verifiedBuckets = ConcurrentHashMap.newKeySet();

    @Value("${cani.storage.supabase.evidence-bucket:" + EVIDENCE_PRIVATE_BUCKET + "}")
    private String evidenceBucket = EVIDENCE_PRIVATE_BUCKET;

    @Value("${cani.storage.supabase.kyc-bucket:" + KYC_PRIVATE_BUCKET + "}")
    private String kycBucket = KYC_PRIVATE_BUCKET;

    @Value("${cani.storage.supabase.signed-url-ttl-seconds:900}")
    private int defaultSignedUrlTtlSeconds = 900;

    @Autowired
    public SupabaseStorageService(AuthProperties authProperties) {
        this.authProperties = authProperties;
        String baseUrl = normalizeBaseUrl(authProperties != null ? authProperties.getUrl() : null);
        this.restClient = baseUrl.isEmpty()
                ? null
                : RestClient.builder().baseUrl(baseUrl).build();
    }

    SupabaseStorageService(AuthProperties authProperties, RestClient restClient) {
        this.authProperties = authProperties;
        this.restClient = restClient;
    }

    public boolean isEnabled() {
        return restClient != null
                && authProperties != null
                && hasText(authProperties.getUrl())
                && hasText(authProperties.getServiceRoleKey())
                && !"dummy".equalsIgnoreCase(authProperties.getServiceRoleKey().trim());
    }

    public String getEvidenceBucket() {
        return hasText(evidenceBucket) ? evidenceBucket.trim() : EVIDENCE_PRIVATE_BUCKET;
    }

    public String getKycBucket() {
        return hasText(kycBucket) ? kycBucket.trim() : KYC_PRIVATE_BUCKET;
    }

    public int getDefaultSignedUrlTtlSeconds() {
        return defaultSignedUrlTtlSeconds > 0 ? defaultSignedUrlTtlSeconds : 900;
    }

    /**
     * Tải tệp lên public bucket trên Supabase Storage.
     */
    public Optional<String> uploadPublicFile(String folder, String filename, MultipartFile file) {
        if (!isEnabled() || file == null || file.isEmpty() || !hasText(filename)) {
            return Optional.empty();
        }
        String baseUrl = normalizeBaseUrl(authProperties.getUrl());
        String cleanFolder = folder != null ? folder.replaceAll("^/+|/+$", "") : "";
        String objectPath = cleanFolder.isEmpty() ? filename : cleanFolder + "/" + filename;

        try {
            byte[] bytes = file.getBytes();
            MediaType mediaType = resolveMediaType(file.getContentType(), filename);
            boolean uploaded = uploadObject(MEDIA_BUCKET, true, objectPath, bytes, mediaType);
            if (!uploaded) {
                return Optional.empty();
            }
            return Optional.of(baseUrl + "/storage/v1/object/public/" + MEDIA_BUCKET + "/" + objectPath);
        } catch (Exception e) {
            log.warn("Không thể upload lên Supabase Storage ({}), chuyển về lưu cục bộ: {}", objectPath, e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Đẩy tệp lên Public Bucket trước; nếu chưa cấu hình hoặc lỗi mạng, tự động lưu cục bộ.
     */
    public String uploadWithLocalFallback(
            String folder, String localDir, String localUrlPrefix, String savedFilename, MultipartFile file)
            throws IOException {
        Optional<String> cloudUrl = uploadPublicFile(folder, savedFilename, file);
        if (cloudUrl.isPresent()) {
            return cloudUrl.get();
        }
        return saveLocally(localDir, localUrlPrefix, savedFilename, file);
    }

    /**
     * Tải tệp minh chứng lên Private Bucket (public: false) và trả về objectKey chuẩn hóa
     * {@code priv:evidence/{domain}/{uploaderScope}/{filename}}.
     * Nếu Supabase chưa bật hoặc lỗi mạng, tự động fallback về lưu cục bộ.
     */
    public String uploadEvidenceWithLocalFallback(
            String domain,
            UUID uploaderUserId,
            String localDir,
            String localUrlPrefix,
            String savedFilename,
            MultipartFile file
    ) throws IOException {
        if (isEnabled() && file != null && !file.isEmpty() && hasText(savedFilename)) {
            String cleanDomain = domain != null ? domain.replaceAll("^/+|/+$", "") : "misc";
            String scope = uploaderUserId != null ? uploaderUserId.toString() : "anonymous";
            String objectPath = cleanDomain + "/" + scope + "/" + savedFilename;
            try {
                byte[] bytes = file.getBytes();
                MediaType mediaType = resolveMediaType(file.getContentType(), savedFilename);
                if (uploadObject(getEvidenceBucket(), false, objectPath, bytes, mediaType)) {
                    return EVIDENCE_REF_PREFIX + objectPath;
                }
            } catch (Exception e) {
                log.warn("Không thể upload minh chứng lên Private Bucket ({}), chuyển về lưu cục bộ: {}",
                        objectPath, e.getMessage());
            }
        }
        return saveLocally(localDir, localUrlPrefix, savedFilename, file);
    }

    /**
     * Đẩy mảng byte lên Private Bucket bất kỳ (dùng cho cả minh chứng và eKYC mã hóa).
     */
    public boolean uploadPrivateBytes(String bucket, String objectPath, byte[] bytes, MediaType mediaType) {
        if (!isEnabled() || !hasText(bucket) || !hasText(objectPath) || bytes == null || bytes.length == 0) {
            return false;
        }
        return uploadObject(bucket.trim(), false, objectPath.replaceAll("^/+", ""), bytes, mediaType);
    }

    /**
     * Tạo Pre-Signed URL ngắn hạn cho đối tượng trong Private Bucket.
     */
    @SuppressWarnings("unchecked")
    public Optional<String> createSignedUrl(String bucket, String objectPath, int ttlSeconds) {
        if (!isEnabled() || !hasText(bucket) || !hasText(objectPath)) {
            return Optional.empty();
        }
        String baseUrl = normalizeBaseUrl(authProperties.getUrl());
        String serviceKey = authProperties.getServiceRoleKey().trim();
        String cleanPath = objectPath.replaceAll("^/+", "");
        int effectiveTtl = ttlSeconds > 0 ? ttlSeconds : getDefaultSignedUrlTtlSeconds();

        try {
            Map<String, Object> response = restClient.post()
                    .uri("/storage/v1/object/sign/" + bucket.trim() + "/" + cleanPath)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + serviceKey)
                    .header("apikey", serviceKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("expiresIn", effectiveTtl))
                    .retrieve()
                    .body(Map.class);

            if (response != null && response.get("signedURL") instanceof String rawSigned && !rawSigned.isBlank()) {
                if (rawSigned.startsWith("http://") || rawSigned.startsWith("https://")) {
                    return Optional.of(rawSigned);
                }
                if (rawSigned.startsWith("/storage/v1/")) {
                    return Optional.of(baseUrl + rawSigned);
                }
                String normalized = rawSigned.startsWith("/") ? rawSigned : "/" + rawSigned;
                return Optional.of(baseUrl + "/storage/v1" + normalized);
            }
            return Optional.empty();
        } catch (Exception e) {
            log.warn("Không thể tạo Signed URL cho {}/{}: {}", bucket, cleanPath, e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Tải dữ liệu nhị phân từ Private Bucket về RAM Backend.
     */
    public Optional<byte[]> downloadPrivateBytes(String bucket, String objectPath) {
        if (!isEnabled() || !hasText(bucket) || !hasText(objectPath)) {
            return Optional.empty();
        }
        String serviceKey = authProperties.getServiceRoleKey().trim();
        String cleanPath = objectPath.replaceAll("^/+", "");
        try {
            byte[] data = restClient.get()
                    .uri("/storage/v1/object/" + bucket.trim() + "/" + cleanPath)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + serviceKey)
                    .header("apikey", serviceKey)
                    .retrieve()
                    .body(byte[].class);
            return Optional.ofNullable(data);
        } catch (Exception e) {
            log.warn("Không thể tải object từ Private Bucket {}/{}: {}", bucket, cleanPath, e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Kiểm tra sự tồn tại của object trong Private Bucket bằng HTTP HEAD (không tải nội dung).
     */
    public boolean privateObjectExists(String bucket, String objectPath) {
        if (!isEnabled() || !hasText(bucket) || !hasText(objectPath)) {
            return false;
        }
        String serviceKey = authProperties.getServiceRoleKey().trim();
        String cleanPath = objectPath.replaceAll("^/+", "");
        try {
            restClient.head()
                    .uri("/storage/v1/object/" + bucket.trim() + "/" + cleanPath)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + serviceKey)
                    .header("apikey", serviceKey)
                    .retrieve()
                    .toBodilessEntity();
            return true;
        } catch (HttpClientErrorException.NotFound notFound) {
            return false;
        } catch (Exception e) {
            log.debug("Lỗi kiểm tra tồn tại object {}/{}: {}", bucket, cleanPath, e.getMessage());
            return false;
        }
    }

    /**
     * Xóa object khỏi Private Bucket (idempotent: trả về true nếu đã không tồn tại).
     */
    public boolean deletePrivateObject(String bucket, String objectPath) {
        if (!isEnabled() || !hasText(bucket) || !hasText(objectPath)) {
            return false;
        }
        String serviceKey = authProperties.getServiceRoleKey().trim();
        String cleanPath = objectPath.replaceAll("^/+", "");
        try {
            restClient.delete()
                    .uri("/storage/v1/object/" + bucket.trim() + "/" + cleanPath)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + serviceKey)
                    .header("apikey", serviceKey)
                    .retrieve()
                    .toBodilessEntity();
            return true;
        } catch (HttpClientErrorException.NotFound notFound) {
            return true;
        } catch (Exception e) {
            log.warn("Không thể xóa object khỏi Private Bucket {}/{}: {}", bucket, cleanPath, e.getMessage());
            return false;
        }
    }

    /**
     * Lưu tệp cục bộ (dùng cho fallback hoặc unit test không có bean SupabaseStorageService).
     */
    public static String saveLocally(String localDir, String localUrlPrefix, String savedFilename, MultipartFile file)
            throws IOException {
        Path uploadPath = Paths.get(localDir);
        if (!Files.exists(uploadPath)) {
            Files.createDirectories(uploadPath);
        }
        Path targetPath = uploadPath.resolve(savedFilename);
        Files.copy(file.getInputStream(), targetPath, StandardCopyOption.REPLACE_EXISTING);
        return localUrlPrefix + savedFilename;
    }

    private boolean uploadObject(String bucket, boolean isPublic, String objectPath, byte[] bytes, MediaType mediaType) {
        String serviceKey = authProperties.getServiceRoleKey().trim();
        ensureBucketExists(bucket, isPublic, serviceKey);
        restClient.post()
                .uri("/storage/v1/object/" + bucket + "/" + objectPath)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + serviceKey)
                .header("apikey", serviceKey)
                .header("x-upsert", "true")
                .contentType(mediaType != null ? mediaType : MediaType.APPLICATION_OCTET_STREAM)
                .body(bytes)
                .retrieve()
                .toBodilessEntity();
        return true;
    }

    private void ensureBucketExists(String bucket, boolean isPublic, String serviceKey) {
        if (verifiedBuckets.contains(bucket)) {
            return;
        }
        synchronized (this) {
            if (verifiedBuckets.contains(bucket)) {
                return;
            }
            try {
                restClient.get()
                        .uri("/storage/v1/bucket/" + bucket)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + serviceKey)
                        .header("apikey", serviceKey)
                        .retrieve()
                        .toBodilessEntity();
                verifiedBuckets.add(bucket);
            } catch (HttpClientErrorException.NotFound notFound) {
                try {
                    restClient.post()
                            .uri("/storage/v1/bucket")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + serviceKey)
                            .header("apikey", serviceKey)
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(Map.of("id", bucket, "name", bucket, "public", isPublic))
                            .retrieve()
                            .toBodilessEntity();
                    verifiedBuckets.add(bucket);
                } catch (HttpClientErrorException.Conflict conflict) {
                    verifiedBuckets.add(bucket);
                }
            }
        }
    }

    private MediaType resolveMediaType(String rawContentType, String filename) {
        if (hasText(rawContentType)) {
            try {
                return MediaType.parseMediaType(rawContentType);
            } catch (Exception ignored) {
            }
        }
        String lower = filename.toLowerCase();
        if (lower.endsWith(".png")) return MediaType.IMAGE_PNG;
        if (lower.endsWith(".gif")) return MediaType.IMAGE_GIF;
        if (lower.endsWith(".webp")) return MediaType.parseMediaType("image/webp");
        if (lower.endsWith(".pdf")) return MediaType.APPLICATION_PDF;
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return MediaType.IMAGE_JPEG;
        return MediaType.APPLICATION_OCTET_STREAM;
    }

    private String normalizeBaseUrl(String raw) {
        return raw == null ? "" : raw.trim().replaceAll("/+$", "");
    }

    private boolean hasText(String val) {
        return val != null && !val.isBlank();
    }
}
