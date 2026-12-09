package com.cani.controller;

import com.cani.dto.response.ApiResponse;
import com.cani.entity.User;
import com.cani.exception.AppException;
import com.cani.service.media.MediaAuthorizationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Controller cấp Pre-Signed URL ngắn hạn (15 phút) cho ảnh/tài liệu minh chứng riêng tư.
 */
@RestController
@RequestMapping("/api/v1/media")
@RequiredArgsConstructor
@Tag(name = "Private Media Access", description = "Cấp liên kết tạm thời có chữ ký cho ảnh minh chứng bảo mật")
public class MediaAccessController {

    private final MediaAuthorizationService mediaAuthorizationService;

    @Operation(summary = "Lấy Signed URL ngắn hạn cho 1 tệp minh chứng")
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/signed-url")
    public ResponseEntity<ApiResponse<Map<String, String>>> getSignedUrl(
            @RequestParam("ref") String ref,
            Authentication authentication
    ) {
        User currentUser = extractUser(authentication);
        String signedUrl = mediaAuthorizationService.issueSignedUrl(currentUser, ref);
        return ResponseEntity.ok(ApiResponse.ok(Map.of("signedUrl", signedUrl), "Cấp liên kết xem tệp thành công"));
    }

    @Operation(summary = "Lấy hàng loạt Signed URL cho danh sách tệp minh chứng")
    @PreAuthorize("isAuthenticated()")
    @PostMapping("/signed-urls")
    public ResponseEntity<ApiResponse<Map<String, String>>> getSignedUrlsBatch(
            @RequestBody Map<String, List<String>> body,
            Authentication authentication
    ) {
        User currentUser = extractUser(authentication);
        List<String> refs = body != null ? body.get("refs") : List.of();
        Map<String, String> urls = mediaAuthorizationService.issueSignedUrlsBatch(currentUser, refs);
        return ResponseEntity.ok(ApiResponse.ok(urls, "Cấp danh sách liên kết xem tệp thành công"));
    }

    private User extractUser(Authentication authentication) {
        if (authentication != null && authentication.getPrincipal() instanceof User user) {
            return user;
        }
        throw new AppException("Vui lòng đăng nhập để truy cập tệp minh chứng.", HttpStatus.UNAUTHORIZED);
    }
}
