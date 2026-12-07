package com.cani.service;

import com.cani.config.AuthProperties;
import lombok.extern.slf4j.Slf4j;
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

/**
 * Service đẩy tệp media lên Supabase Storage (public bucket) dùng chung giữa các máy trong nhóm.
 * Khi chưa cấu hình serviceRoleKey (ví dụ chạy H2 offline hoặc Unit Test), trả về Optional.empty()
 * để các service gọi tự động fallback về lưu local disk như cũ.
 */
@Slf4j
@Service
public class SupabaseStorageService {

    public static final String MEDIA_BUCKET = "cani-media";

    private final AuthProperties authProperties;
    private final RestClient restClient;
    private volatile boolean bucketVerified = false;

    public SupabaseStorageService(AuthProperties authProperties) {
        this.authProperties = authProperties;
        String baseUrl = normalizeBaseUrl(authProperties != null ? authProperties.getUrl() : null);
        this.restClient = baseUrl.isEmpty()
                ? null
                : RestClient.builder().baseUrl(baseUrl).build();
    }

    public boolean isEnabled() {
        return restClient != null
                && authProperties != null
                && hasText(authProperties.getUrl())
                && hasText(authProperties.getServiceRoleKey());
    }

    /**
     * Tải tệp lên public bucket trên Supabase Storage.
     *
     * @param folder   thư mục con trong bucket (vd: "proofs", "events", "disputes")
     * @param filename tên tệp duy nhất đã làm sạch
     * @param file     tệp upload
     * @return Public URL nếu thành công, hoặc Optional.empty() để caller fallback lưu local
     */
    public Optional<String> uploadPublicFile(String folder, String filename, MultipartFile file) {
        if (!isEnabled() || file == null || file.isEmpty() || !hasText(filename)) {
            return Optional.empty();
        }
        String baseUrl = normalizeBaseUrl(authProperties.getUrl());
        String serviceKey = authProperties.getServiceRoleKey().trim();
        String cleanFolder = folder != null ? folder.replaceAll("^/+|/+$", "") : "";
        String objectPath = cleanFolder.isEmpty() ? filename : cleanFolder + "/" + filename;

        try {
            ensurePublicBucketExists(serviceKey);
            byte[] bytes = file.getBytes();
            MediaType mediaType = resolveMediaType(file.getContentType(), filename);

            restClient.post()
                    .uri("/storage/v1/object/" + MEDIA_BUCKET + "/" + objectPath)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + serviceKey)
                    .header("apikey", serviceKey)
                    .header("x-upsert", "true")
                    .contentType(mediaType)
                    .body(bytes)
                    .retrieve()
                    .toBodilessEntity();

            String publicUrl = baseUrl + "/storage/v1/object/public/" + MEDIA_BUCKET + "/" + objectPath;
            return Optional.of(publicUrl);
        } catch (Exception e) {
            log.warn(
                    "Không thể upload lên Supabase Storage ({}), chuyển về lưu cục bộ: {}",
                    objectPath,
                    e.getMessage()
            );
            return Optional.empty();
        }
    }

    /**
     * Đẩy tệp lên Supabase Storage trước; nếu chưa cấu hình hoặc lỗi mạng, tự động lưu cục bộ.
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

    private void ensurePublicBucketExists(String serviceKey) {
        if (bucketVerified) {
            return;
        }
        synchronized (this) {
            if (bucketVerified) {
                return;
            }
            try {
                restClient.get()
                        .uri("/storage/v1/bucket/" + MEDIA_BUCKET)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + serviceKey)
                        .header("apikey", serviceKey)
                        .retrieve()
                        .toBodilessEntity();
                bucketVerified = true;
            } catch (HttpClientErrorException.NotFound notFound) {
                try {
                    restClient.post()
                            .uri("/storage/v1/bucket")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + serviceKey)
                            .header("apikey", serviceKey)
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(Map.of("id", MEDIA_BUCKET, "name", MEDIA_BUCKET, "public", true))
                            .retrieve()
                            .toBodilessEntity();
                    bucketVerified = true;
                } catch (HttpClientErrorException.Conflict conflict) {
                    bucketVerified = true;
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
