package com.cani.controller;

import com.cani.dto.response.ApiResponse;
import com.cani.security.SecurityUtils;
import com.cani.service.media.ProfileAvatarService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;
import java.util.UUID;

/**
 * Controller chuyên trách tải lên / xóa / phục vụ ảnh đại diện (Avatar) cho Worker và Event Organizer.
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Profile Avatar", description = "Quản lý ảnh đại diện người dùng trên Cloudinary CDN")
public class ProfileAvatarController {

    private final ProfileAvatarService profileAvatarService;

    @Operation(summary = "Worker tải lên ảnh đại diện")
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN')")
    @PostMapping(value = "/workers/me/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<Map<String, String>>> uploadWorkerAvatar(
            @RequestParam("file") MultipartFile file,
            Authentication authentication
    ) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        String url = profileAvatarService.uploadAvatar(userId, file);
        return ResponseEntity.ok(ApiResponse.ok(Map.of("avatarUrl", url), "Cập nhật ảnh đại diện thành công"));
    }

    @Operation(summary = "Worker xóa ảnh đại diện")
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN')")
    @DeleteMapping("/workers/me/avatar")
    public ResponseEntity<ApiResponse<Void>> removeWorkerAvatar(Authentication authentication) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        profileAvatarService.removeAvatar(userId);
        return ResponseEntity.ok(ApiResponse.ok(null, "Đã xóa ảnh đại diện"));
    }

    @Operation(summary = "EO tải lên ảnh đại diện")
    @PreAuthorize("hasAnyRole('EVENT_ORGANIZER', 'ADMIN')")
    @PostMapping(value = "/eo/profile/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<Map<String, String>>> uploadEoAvatar(
            @RequestParam("file") MultipartFile file,
            Authentication authentication
    ) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        String url = profileAvatarService.uploadAvatar(userId, file);
        return ResponseEntity.ok(ApiResponse.ok(Map.of("avatarUrl", url), "Cập nhật ảnh đại diện thành công"));
    }

    @Operation(summary = "EO xóa ảnh đại diện")
    @PreAuthorize("hasAnyRole('EVENT_ORGANIZER', 'ADMIN')")
    @DeleteMapping("/eo/profile/avatar")
    public ResponseEntity<ApiResponse<Void>> removeEoAvatar(Authentication authentication) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        profileAvatarService.removeAvatar(userId);
        return ResponseEntity.ok(ApiResponse.ok(null, "Đã xóa ảnh đại diện"));
    }

    @Operation(summary = "Phục vụ ảnh đại diện lưu cục bộ (fallback khi chạy offline/H2)")
    @GetMapping("/profile/avatars/{filename:.+}")
    public ResponseEntity<Resource> getLocalAvatar(@PathVariable("filename") String filename) {
        Resource resource = profileAvatarService.loadLocalAvatar(filename);
        String lower = filename.toLowerCase();
        MediaType mediaType = MediaType.IMAGE_JPEG;
        if (lower.endsWith(".png")) {
            mediaType = MediaType.IMAGE_PNG;
        } else if (lower.endsWith(".webp")) {
            mediaType = MediaType.parseMediaType("image/webp");
        } else if (lower.endsWith(".gif")) {
            mediaType = MediaType.IMAGE_GIF;
        }
        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + resource.getFilename() + "\"")
                .body(resource);
    }
}
