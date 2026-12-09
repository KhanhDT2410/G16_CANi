package com.cani.service.media;

import com.cani.entity.User;
import com.cani.exception.BadRequestException;
import com.cani.exception.ResourceNotFoundException;
import com.cani.repository.UserRepository;
import com.cani.service.SupabaseStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.MalformedURLException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;

/**
 * Service quản lý tải lên / gỡ bỏ ảnh đại diện (Avatar) người dùng lên Cloudinary CDN
 * (có fallback Supabase Storage / Local Disk cho môi trường H2/offline).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProfileAvatarService {

    public static final String LOCAL_AVATAR_DIR = "uploads/avatars";
    public static final String LOCAL_AVATAR_URL_PREFIX = "/api/v1/profile/avatars/";

    private final UserRepository userRepository;

    @Autowired(required = false)
    private CloudinaryStorageService cloudinaryStorageService;

    @Autowired(required = false)
    private SupabaseStorageService supabaseStorageService;

    @Transactional
    public String uploadAvatar(UUID userId, MultipartFile file) {
        String ext = MediaValidationHelper.validateImage(
                file,
                MediaValidationHelper.MAX_IMAGE_5MB,
                MediaValidationHelper.STANDARD_IMAGE_EXTS,
                true,
                "Tệp ảnh đại diện không được để trống"
        );

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Người dùng", "userId", userId));

        String oldAvatarUrl = user.getAvatarUrl();
        String savedFilename = "avatar_" + userId + "_" + UUID.randomUUID().toString().replace("-", "") + "." + ext;
        String publicId = "user_" + userId;

        try {
            String uploadedUrl = cloudinaryStorageService != null
                    ? cloudinaryStorageService.uploadWithFallback(
                            "avatars",
                            publicId,
                            supabaseStorageService,
                            "avatars",
                            LOCAL_AVATAR_DIR,
                            LOCAL_AVATAR_URL_PREFIX,
                            savedFilename,
                            file)
                    : (supabaseStorageService != null
                            ? supabaseStorageService.uploadWithLocalFallback(
                                    "avatars", LOCAL_AVATAR_DIR, LOCAL_AVATAR_URL_PREFIX, savedFilename, file)
                            : SupabaseStorageService.saveLocally(
                                    LOCAL_AVATAR_DIR, LOCAL_AVATAR_URL_PREFIX, savedFilename, file));

            user.setAvatarUrl(uploadedUrl);
            userRepository.save(user);
            deleteOldLocalAvatarIfNeeded(oldAvatarUrl, uploadedUrl);
            return uploadedUrl;
        } catch (IOException e) {
            log.error("Lỗi khi lưu ảnh đại diện cho user {}: {}", userId, e.getMessage(), e);
            throw new BadRequestException("Không thể lưu ảnh đại diện. Vui lòng thử lại.");
        }
    }

    @Transactional
    public void removeAvatar(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Người dùng", "userId", userId));

        String oldAvatarUrl = user.getAvatarUrl();
        user.setAvatarUrl(null);
        userRepository.save(user);

        if (cloudinaryStorageService != null) {
            cloudinaryStorageService.destroyByUrlQuietly(oldAvatarUrl);
        }
        deleteOldLocalAvatarIfNeeded(oldAvatarUrl, null);
    }

    public Resource loadLocalAvatar(String filename) {
        if (filename == null || filename.isBlank()
                || filename.contains("..") || filename.contains("/") || filename.contains("\\")) {
            throw new BadRequestException("Tên tệp ảnh đại diện không hợp lệ");
        }
        try {
            Path basePath = Paths.get(LOCAL_AVATAR_DIR).toAbsolutePath().normalize();
            Path filePath = basePath.resolve(filename).normalize();
            if (!filePath.startsWith(basePath)) {
                throw new BadRequestException("Đường dẫn ảnh đại diện không hợp lệ");
            }
            Resource resource = new UrlResource(filePath.toUri());
            if (resource.exists() && resource.isReadable()) {
                return resource;
            }
            throw new ResourceNotFoundException("Không tìm thấy ảnh đại diện: " + filename);
        } catch (MalformedURLException e) {
            throw new ResourceNotFoundException("Đường dẫn ảnh đại diện không hợp lệ: " + filename);
        }
    }

    private void deleteOldLocalAvatarIfNeeded(String oldAvatarUrl, String newAvatarUrl) {
        if (oldAvatarUrl == null || !oldAvatarUrl.startsWith(LOCAL_AVATAR_URL_PREFIX)) {
            return;
        }
        if (oldAvatarUrl.equals(newAvatarUrl)) {
            return;
        }
        String oldFilename = oldAvatarUrl.substring(LOCAL_AVATAR_URL_PREFIX.length());
        if (oldFilename.contains("..") || oldFilename.contains("/") || oldFilename.contains("\\")) {
            return;
        }
        try {
            Path basePath = Paths.get(LOCAL_AVATAR_DIR).toAbsolutePath().normalize();
            Path oldPath = basePath.resolve(oldFilename).normalize();
            if (oldPath.startsWith(basePath)) {
                Files.deleteIfExists(oldPath);
            }
        } catch (Exception e) {
            log.warn("Không thể xóa ảnh đại diện cũ {}: {}", oldFilename, e.getMessage());
        }
    }
}
