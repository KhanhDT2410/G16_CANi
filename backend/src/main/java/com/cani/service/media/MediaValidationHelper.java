package com.cani.service.media;

import com.cani.exception.BadRequestException;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;

/**
 * Tiện ích kiểm tra hợp lệ tệp ảnh tải lên và ngăn chặn chuỗi Base64 Data URI inline.
 */
public final class MediaValidationHelper {

    public static final Set<String> STANDARD_IMAGE_EXTS = Set.of("jpg", "jpeg", "png", "webp", "gif");
    public static final Set<String> DISPUTE_ATTACHMENT_EXTS = Set.of(
            "jpg", "jpeg", "png", "webp", "gif", "pdf", "doc", "docx", "mp4", "mov", "webm"
    );
    public static final long MAX_IMAGE_5MB = 5L * 1024L * 1024L;

    private MediaValidationHelper() {
    }

    /**
     * Kiểm tra định dạng, dung lượng và chữ ký byte đầu tệp ảnh.
     *
     * @param file             tệp tải lên
     * @param maxBytes         dung lượng tối đa (bytes)
     * @param allowedExts      tập đuôi file hợp lệ (viết thường)
     * @param strictMagicBytes true nếu bắt buộc khớp header ảnh nhị phân (JPEG/PNG/WEBP/GIF)
     * @param emptyMessage     thông báo khi file rỗng
     * @return phần mở rộng đã chuẩn hóa viết thường
     */
    public static String validateImage(
            MultipartFile file,
            long maxBytes,
            Set<String> allowedExts,
            boolean strictMagicBytes,
            String emptyMessage
    ) {
        if (file == null || file.isEmpty()) {
            throw new BadRequestException(emptyMessage != null ? emptyMessage : "Tệp ảnh tải lên không được để trống");
        }

        String originalFilename = file.getOriginalFilename();
        String ext = "";
        if (originalFilename != null && originalFilename.contains(".")) {
            ext = originalFilename.substring(originalFilename.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        }

        if (!allowedExts.contains(ext)) {
            throw new BadRequestException("Chỉ chấp nhận các định dạng ảnh: " + String.join(", ", allowedExts));
        }

        if (file.getSize() > maxBytes) {
            long maxMb = Math.max(1L, maxBytes / (1024L * 1024L));
            throw new BadRequestException("Dung lượng tệp ảnh không được vượt quá " + maxMb + "MB");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new BadRequestException("Không thể đọc nội dung tệp ảnh tải lên.");
        }

        if (bytes.length == 0) {
            throw new BadRequestException(emptyMessage != null ? emptyMessage : "Tệp ảnh tải lên không được để trống");
        }

        if (containsDangerousPayloadSignature(bytes)) {
            throw new BadRequestException("Nội dung tệp không hợp lệ hoặc có nguy cơ mất an toàn.");
        }

        if (strictMagicBytes && !matchesImageMagicBytes(bytes, ext)) {
            throw new BadRequestException("Tệp không đúng định dạng ảnh thực tế (JPG, PNG, WEBP hoặc GIF).");
        }

        return ext;
    }

    /**
     * Kiểm tra tệp đính kèm/bằng chứng tranh chấp theo BR-76 (ảnh, PDF, tài liệu, video <= 10 MB).
     */
    public static String validateDisputeAttachment(MultipartFile file, long maxBytes) {
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("Tệp đính kèm không được để trống");
        }
        String originalFilename = file.getOriginalFilename();
        String ext = "";
        if (originalFilename != null && originalFilename.contains(".")) {
            ext = originalFilename.substring(originalFilename.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        }
        if (!DISPUTE_ATTACHMENT_EXTS.contains(ext)) {
            throw new BadRequestException(
                    "Định dạng tệp không được hỗ trợ. Chỉ chấp nhận ảnh (JPG, PNG, WEBP, GIF), PDF, DOC/DOCX hoặc video (MP4, MOV, WEBM).");
        }
        if (file.getSize() > maxBytes) {
            long maxMb = Math.max(1L, maxBytes / (1024L * 1024L));
            throw new BadRequestException("Dung lượng tệp tối đa là " + maxMb + "MB");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new BadRequestException("Không thể đọc nội dung tệp đính kèm.");
        }
        if (bytes.length == 0) {
            throw new BadRequestException("Tệp đính kèm không được để trống");
        }
        if (containsDangerousPayloadSignature(bytes)) {
            throw new BadRequestException("Nội dung tệp không hợp lệ hoặc có nguy cơ mất an toàn.");
        }
        if (STANDARD_IMAGE_EXTS.contains(ext) && !matchesImageMagicBytes(bytes, ext)) {
            throw new BadRequestException("Tệp ảnh không khớp định dạng thực tế (JPG, PNG, WEBP hoặc GIF).");
        }
        if ("pdf".equals(ext)
                && !(bytes.length >= 4 && bytes[0] == '%' && bytes[1] == 'P' && bytes[2] == 'D' && bytes[3] == 'F')) {
            throw new BadRequestException("Tệp PDF không hợp lệ.");
        }
        return ext;
    }

    public static boolean isBase64DataUri(String value) {
        if (value == null) {
            return false;
        }
        return value.trim().toLowerCase(Locale.ROOT).startsWith("data:");
    }

    private static boolean containsDangerousPayloadSignature(byte[] bytes) {
        int probeLen = Math.min(bytes.length, 64);
        String prefix = new String(bytes, 0, probeLen, StandardCharsets.US_ASCII).trim().toLowerCase(Locale.ROOT);
        if (prefix.startsWith("<svg") || prefix.startsWith("<html") || prefix.startsWith("<!doctype") || prefix.startsWith("<script")) {
            return true;
        }
        // MZ (PE executable) hoặc ELF
        return (bytes.length >= 2 && bytes[0] == 'M' && bytes[1] == 'Z')
                || (bytes.length >= 4 && bytes[0] == 0x7F && bytes[1] == 'E' && bytes[2] == 'L' && bytes[3] == 'F');
    }

    private static boolean matchesImageMagicBytes(byte[] bytes, String ext) {
        return switch (ext) {
            case "jpg", "jpeg" -> bytes.length >= 3
                    && bytes[0] == (byte) 0xFF
                    && bytes[1] == (byte) 0xD8
                    && bytes[2] == (byte) 0xFF;
            case "png" -> bytes.length >= 4
                    && bytes[0] == (byte) 0x89
                    && bytes[1] == 0x50
                    && bytes[2] == 0x4E
                    && bytes[3] == 0x47;
            case "gif" -> bytes.length >= 4
                    && bytes[0] == 'G'
                    && bytes[1] == 'I'
                    && bytes[2] == 'F'
                    && bytes[3] == '8';
            case "webp" -> bytes.length >= 12
                    && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                    && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P';
            default -> false;
        };
    }
}
