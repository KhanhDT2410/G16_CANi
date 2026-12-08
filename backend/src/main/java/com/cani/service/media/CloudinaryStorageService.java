package com.cani.service.media;

import com.cani.config.CloudinaryProperties;
import com.cani.service.SupabaseStorageService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Service đẩy tài sản công khai (avatar, ảnh sự kiện, FAQ) lên Cloudinary CDN.
 * Khi Cloudinary chưa được cấu hình (ví dụ chạy H2 offline / Unit Test), trả về Optional.empty()
 * để caller tự động chuyển về Supabase Storage hoặc lưu cục bộ.
 */
@Slf4j
@Service
public class CloudinaryStorageService {

    private static final String CLOUDINARY_API_BASE = "https://api.cloudinary.com/v1_1";

    private final CloudinaryProperties properties;
    private final RestClient restClient;

    @Autowired
    public CloudinaryStorageService(CloudinaryProperties properties) {
        this(properties, RestClient.builder().baseUrl(CLOUDINARY_API_BASE).build());
    }

    CloudinaryStorageService(CloudinaryProperties properties, RestClient restClient) {
        this.properties = properties;
        this.restClient = restClient;
    }

    public boolean isEnabled() {
        return properties != null && properties.isConfiguredAndEnabled();
    }

    /**
     * Tải tệp ảnh lên Cloudinary bằng Signed Upload API.
     *
     * @param subFolder thư mục con dưới folderPrefix (vd: "avatars", "events", "faqs")
     * @param publicId  mã định danh ảnh cố định (nếu muốn ghi đè ảnh cũ) hoặc null để Cloudinary tự sinh
     * @param file      tệp ảnh multipart
     * @return Secure HTTPS URL trên Cloudinary CDN hoặc Optional.empty() nếu chưa cấu hình / lỗi
     */
    @SuppressWarnings("unchecked")
    public Optional<String> uploadPublicImage(String subFolder, String publicId, MultipartFile file) {
        if (!isEnabled() || file == null || file.isEmpty()) {
            return Optional.empty();
        }

        String cloudName = properties.getCloudName().trim();
        String apiKey = properties.getApiKey().trim();
        String apiSecret = properties.getApiSecret().trim();
        String fullFolder = resolveFullFolder(subFolder);
        String timestamp = String.valueOf(Instant.now().getEpochSecond());

        TreeMap<String, String> signParams = new TreeMap<>();
        if (!fullFolder.isEmpty()) {
            signParams.put("folder", fullFolder);
        }
        if (hasText(publicId)) {
            signParams.put("invalidate", "true");
            signParams.put("overwrite", "true");
            signParams.put("public_id", publicId.trim());
        }
        signParams.put("timestamp", timestamp);

        String signature = signParams(signParams, apiSecret);

        try {
            byte[] bytes = file.getBytes();
            String safeFilename = hasText(file.getOriginalFilename()) ? file.getOriginalFilename() : "upload.jpg";
            ByteArrayResource fileResource = new ByteArrayResource(bytes) {
                @Override
                public String getFilename() {
                    return safeFilename;
                }
            };

            MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
            body.add("file", fileResource);
            body.add("api_key", apiKey);
            body.add("timestamp", timestamp);
            body.add("signature", signature);
            signParams.forEach((k, v) -> {
                if (!"timestamp".equals(k)) {
                    body.add(k, v);
                }
            });

            Map<String, Object> response = restClient.post()
                    .uri("/{cloudName}/image/upload", cloudName)
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(body)
                    .retrieve()
                    .body(Map.class);

            if (response != null && response.get("secure_url") instanceof String secureUrl && !secureUrl.isBlank()) {
                return Optional.of(secureUrl);
            }
            log.warn("Cloudinary trả về phản hồi thiếu secure_url cho thư mục {}", fullFolder);
            return Optional.empty();
        } catch (Exception e) {
            log.warn("Không thể upload ảnh lên Cloudinary ({}), chuyển sang fallback: {}", fullFolder, e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Đẩy ảnh lên Cloudinary trước; nếu chưa cấu hình hoặc lỗi, chuyển về Supabase Storage hoặc lưu cục bộ.
     */
    public String uploadWithFallback(
            String cloudinarySubFolder,
            String publicId,
            SupabaseStorageService supabaseStorageService,
            String supabaseFolder,
            String localDir,
            String localUrlPrefix,
            String savedFilename,
            MultipartFile file
    ) throws IOException {
        Optional<String> cloudinaryUrl = uploadPublicImage(cloudinarySubFolder, publicId, file);
        if (cloudinaryUrl.isPresent()) {
            return cloudinaryUrl.get();
        }
        if (supabaseStorageService != null) {
            return supabaseStorageService.uploadWithLocalFallback(
                    supabaseFolder, localDir, localUrlPrefix, savedFilename, file);
        }
        return SupabaseStorageService.saveLocally(localDir, localUrlPrefix, savedFilename, file);
    }

    /**
     * Best-effort xóa ảnh cũ trên Cloudinary nếu URL thuộc tài khoản Cloudinary hiện tại.
     */
    public void destroyByUrlQuietly(String imageUrl) {
        if (!isEnabled() || !hasText(imageUrl)) {
            return;
        }
        String cloudName = properties.getCloudName().trim();
        Optional<String> extractedPublicId = extractPublicId(imageUrl, cloudName);
        if (extractedPublicId.isEmpty()) {
            return;
        }

        String timestamp = String.valueOf(Instant.now().getEpochSecond());
        TreeMap<String, String> signParams = new TreeMap<>();
        signParams.put("invalidate", "true");
        signParams.put("public_id", extractedPublicId.get());
        signParams.put("timestamp", timestamp);

        String signature = signParams(signParams, properties.getApiSecret().trim());

        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("public_id", extractedPublicId.get());
        body.add("invalidate", "true");
        body.add("api_key", properties.getApiKey().trim());
        body.add("timestamp", timestamp);
        body.add("signature", signature);

        try {
            restClient.post()
                    .uri("/{cloudName}/image/destroy", cloudName)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception e) {
            log.warn("Không thể xóa ảnh cũ trên Cloudinary ({}): {}", extractedPublicId.get(), e.getMessage());
        }
    }

    Optional<String> extractPublicId(String url, String cloudName) {
        String marker = "res.cloudinary.com/" + cloudName + "/image/upload/";
        int idx = url.indexOf(marker);
        if (idx < 0) {
            return Optional.empty();
        }
        String rest = url.substring(idx + marker.length());
        int queryIdx = rest.indexOf('?');
        if (queryIdx >= 0) {
            rest = rest.substring(0, queryIdx);
        }
        // Bỏ segment version kiểu v1700000000/
        if (rest.matches("^v\\d+/.*")) {
            rest = rest.substring(rest.indexOf('/') + 1);
        }
        int dotIdx = rest.lastIndexOf('.');
        if (dotIdx > 0) {
            rest = rest.substring(0, dotIdx);
        }
        return rest.isBlank() ? Optional.empty() : Optional.of(rest);
    }

    String signParams(TreeMap<String, String> sortedParams, String apiSecret) {
        StringBuilder sb = new StringBuilder();
        boolean first = true;
        for (Map.Entry<String, String> entry : sortedParams.entrySet()) {
            if (!first) {
                sb.append('&');
            }
            sb.append(entry.getKey()).append('=').append(entry.getValue());
            first = false;
        }
        sb.append(apiSecret);

        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] digest = md.digest(sb.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException("Không thể tạo chữ ký Cloudinary", e);
        }
    }

    private String resolveFullFolder(String subFolder) {
        String prefix = properties != null && hasText(properties.getFolderPrefix())
                ? properties.getFolderPrefix().trim().replaceAll("^/+|/+$", "")
                : "";
        String cleanSub = hasText(subFolder) ? subFolder.trim().replaceAll("^/+|/+$", "") : "";
        if (prefix.isEmpty()) {
            return cleanSub;
        }
        return cleanSub.isEmpty() ? prefix : prefix + "/" + cleanSub;
    }

    private boolean hasText(String val) {
        return val != null && !val.isBlank();
    }
}
