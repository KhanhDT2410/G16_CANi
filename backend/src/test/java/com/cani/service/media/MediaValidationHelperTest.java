package com.cani.service.media;

import com.cani.exception.BadRequestException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MediaValidationHelperTest {

    @Test
    @DisplayName("1. Chấp nhận ảnh PNG có magic bytes hợp lệ")
    void validateImage_ValidPngMagicBytes_ReturnsPng() {
        byte[] pngBytes = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00};
        MockMultipartFile file = new MockMultipartFile("file", "avatar.PNG", "image/png", pngBytes);

        String ext = MediaValidationHelper.validateImage(
                file,
                MediaValidationHelper.MAX_IMAGE_5MB,
                MediaValidationHelper.STANDARD_IMAGE_EXTS,
                true,
                "Trống"
        );

        assertThat(ext).isEqualTo("png");
    }

    @Test
    @DisplayName("2. Từ chối tệp giả mạo đuôi .png nhưng sai magic bytes khi bật strict")
    void validateImage_SpoofedPngStrict_ThrowsBadRequest() {
        MockMultipartFile file = new MockMultipartFile("file", "fake.png", "image/png", "not-a-png".getBytes());

        assertThatThrownBy(() -> MediaValidationHelper.validateImage(
                file,
                MediaValidationHelper.MAX_IMAGE_5MB,
                MediaValidationHelper.STANDARD_IMAGE_EXTS,
                true,
                "Trống"
        ))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("không đúng định dạng ảnh thực tế");
    }

    @Test
    @DisplayName("3. Chặn payload HTML/SVG nguy hiểm dù đặt đuôi ảnh")
    void validateImage_HtmlPayload_ThrowsBadRequest() {
        MockMultipartFile file = new MockMultipartFile("file", "xss.jpg", "image/jpeg", "<script>alert(1)</script>".getBytes());

        assertThatThrownBy(() -> MediaValidationHelper.validateImage(
                file,
                MediaValidationHelper.MAX_IMAGE_5MB,
                MediaValidationHelper.STANDARD_IMAGE_EXTS,
                false,
                "Trống"
        ))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("nguy cơ mất an toàn");
    }

    @Test
    @DisplayName("4. Phát hiện chuỗi Base64 Data URI")
    void isBase64DataUri_DetectsCorrectly() {
        assertThat(MediaValidationHelper.isBase64DataUri("data:image/png;base64,iVBOR")).isTrue();
        assertThat(MediaValidationHelper.isBase64DataUri("https://res.cloudinary.com/demo/image/upload/a.jpg")).isFalse();
        assertThat(MediaValidationHelper.isBase64DataUri(null)).isFalse();
    }
}
