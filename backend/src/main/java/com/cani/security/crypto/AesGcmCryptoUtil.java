package com.cani.security.crypto;

import lombok.extern.slf4j.Slf4j;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

/**
 * Tiện ích mã hóa mức trường (Field-Level Encryption - FLE) chuẩn AES-256-GCM.
 * Áp dụng cho dữ liệu nhạy cảm tài chính (Số tài khoản ngân hàng của Worker)
 * tuân thủ Nghị định 13/2023/NĐ-CP và tiêu chuẩn an toàn dữ liệu cá nhân.
 */
@Slf4j
public final class AesGcmCryptoUtil {

    public static final String MAGIC_PREFIX = "enc:v1:";
    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final int GCM_IV_LENGTH_BYTES = 12;
    private static final int GCM_TAG_LENGTH_BITS = 128;

    // Khóa fallback 256-bit (32 bytes) cho môi trường Dev/Test khi chưa cấu hình biến môi trường
    private static final String DEFAULT_DEV_KEY = "CANI_DEV_SECRET_BANK_KEY_32BYTES!";
    private static final byte[] BINARY_MAGIC = "CANIENC1".getBytes(StandardCharsets.US_ASCII);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private AesGcmCryptoUtil() {
    }

    private static SecretKey getSecretKey() {
        String envKey = System.getenv("CANI_BANK_CRYPTO_KEY");
        if (envKey != null && !envKey.isBlank()) {
            byte[] keyBytes = envKey.getBytes(StandardCharsets.UTF_8);
            if (keyBytes.length >= 32) {
                return new SecretKeySpec(keyBytes, 0, 32, "AES");
            }
        }
        String propKey = System.getProperty("cani.bank.crypto-key");
        if (propKey != null && !propKey.isBlank()) {
            byte[] keyBytes = propKey.getBytes(StandardCharsets.UTF_8);
            if (keyBytes.length >= 32) {
                return new SecretKeySpec(keyBytes, 0, 32, "AES");
            }
        }
        byte[] defaultBytes = DEFAULT_DEV_KEY.getBytes(StandardCharsets.UTF_8);
        return new SecretKeySpec(defaultBytes, 0, 32, "AES");
    }

    /**
     * Mã hóa chuỗi plaintext sang chuỗi ciphertext có tiền tố `enc:v1:` kèm IV ngẫu nhiên.
     */
    public static String encrypt(String plainText) {
        if (plainText == null || plainText.isBlank()) {
            return plainText;
        }
        if (plainText.startsWith(MAGIC_PREFIX)) {
            return plainText; // Đã mã hóa trước đó
        }
        try {
            byte[] iv = new byte[GCM_IV_LENGTH_BYTES];
            SECURE_RANDOM.nextBytes(iv);

            Cipher cipher = Cipher.getInstance(ALGORITHM);
            GCMParameterSpec spec = new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv);
            cipher.init(Cipher.ENCRYPT_MODE, getSecretKey(), spec);

            byte[] cipherBytes = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));

            ByteBuffer byteBuffer = ByteBuffer.allocate(iv.length + cipherBytes.length);
            byteBuffer.put(iv);
            byteBuffer.put(cipherBytes);

            return MAGIC_PREFIX + Base64.getEncoder().encodeToString(byteBuffer.array());
        } catch (Exception e) {
            log.error("Lỗi khi mã hóa dữ liệu tài chính AES-GCM: {}", e.getMessage());
            throw new IllegalStateException("Không thể mã hóa dữ liệu nhạy cảm", e);
        }
    }

    /**
     * Giải mã chuỗi ciphertext về plaintext gốc.
     * Có hỗ trợ tương thích ngược (Backward Compatibility): Nếu không có tiền tố `enc:v1:`,
     * coi đây là dữ liệu cũ chưa mã hóa và trả về nguyên bản.
     */
    public static String decrypt(String cipherText) {
        if (cipherText == null || cipherText.isBlank()) {
            return cipherText;
        }
        if (!cipherText.startsWith(MAGIC_PREFIX)) {
            // Tương thích ngược: dữ liệu plaintext cũ trong DB
            return cipherText;
        }
        try {
            String rawBase64 = cipherText.substring(MAGIC_PREFIX.length());
            byte[] combined = Base64.getDecoder().decode(rawBase64);

            if (combined.length < GCM_IV_LENGTH_BYTES + (GCM_TAG_LENGTH_BITS / 8)) {
                log.warn("Dữ liệu mã hóa không hợp lệ về độ dài: {}", cipherText);
                return cipherText;
            }

            byte[] iv = new byte[GCM_IV_LENGTH_BYTES];
            System.arraycopy(combined, 0, iv, 0, iv.length);

            Cipher cipher = Cipher.getInstance(ALGORITHM);
            GCMParameterSpec spec = new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv);
            cipher.init(Cipher.DECRYPT_MODE, getSecretKey(), spec);

            byte[] plainBytes = cipher.doFinal(combined, iv.length, combined.length - iv.length);
            return new String(plainBytes, StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.error("Lỗi khi giải mã dữ liệu tài chính AES-GCM: {}", e.getMessage());
            // Fallback an toàn tránh làm sập ứng dụng
            return cipherText;
        }
    }

    /**
     * Che mờ (Mask) số tài khoản ngân hàng để hiển thị an toàn trên giao diện UI:
     * Ví dụ: "1029384756" -> "••••••4756"
     */
    public static String mask(String accountNumber) {
        if (accountNumber == null || accountNumber.isBlank()) {
            return "";
        }
        String clean = accountNumber.trim().replaceAll("\\s+", "");
        if (clean.length() <= 4) {
            return clean;
        }
        int visibleCount = 4;
        int maskLength = Math.min(clean.length() - visibleCount, 8);
        return "•".repeat(maskLength) + clean.substring(clean.length() - visibleCount);
    }

    public static final int MIN_EKYC_KEY_LENGTH = 32;
    private static final String DEFAULT_EKYC_DEV_KEY = "CANI_DEV_SECRET_EKYC_KEY_32BYTES!";

    /**
     * Lấy khóa AES-256 riêng cho dữ liệu nhị phân eKYC / chứng chỉ (tách biệt với khóa ngân hàng).
     * Trên môi trường production (profile {@code prod}), bắt buộc phải cấu hình {@code CANI_EKYC_CRYPTO_KEY}
     * tối thiểu 32 ký tự và không được dùng khóa dev mặc định.
     */
    public static SecretKey getEkycSecretKey() {
        String raw = System.getenv("CANI_EKYC_CRYPTO_KEY");
        if (raw == null || raw.isBlank()) {
            raw = System.getProperty("cani.ekyc.crypto-key");
        }
        boolean prod = isProductionProfileActive();
        if (raw == null || raw.isBlank()) {
            if (prod) {
                throw new IllegalStateException(
                        "CANI_EKYC_CRYPTO_KEY must be configured (>= 32 chars) in production");
            }
            raw = DEFAULT_EKYC_DEV_KEY;
        } else {
            String trimmed = raw.trim();
            if (trimmed.length() < MIN_EKYC_KEY_LENGTH) {
                throw new IllegalStateException(
                        "CANI_EKYC_CRYPTO_KEY must be at least " + MIN_EKYC_KEY_LENGTH + " characters");
            }
            if (prod && isDefaultDevEkycKey(trimmed)) {
                throw new IllegalStateException(
                        "CANI_EKYC_CRYPTO_KEY must not use the default development key in production");
            }
            raw = trimmed;
        }
        try {
            byte[] keyBytes = MessageDigest.getInstance("SHA-256")
                    .digest(raw.getBytes(StandardCharsets.UTF_8));
            return new SecretKeySpec(keyBytes, "AES");
        } catch (Exception e) {
            throw new IllegalStateException("Không thể khởi tạo khóa AES-256 cho eKYC", e);
        }
    }

    public static boolean isDefaultDevEkycKey(String candidate) {
        return candidate != null && DEFAULT_EKYC_DEV_KEY.equals(candidate.trim());
    }

    private static boolean isProductionProfileActive() {
        String rawProfiles = System.getProperty("spring.profiles.active");
        if (rawProfiles == null || rawProfiles.isBlank()) {
            rawProfiles = System.getenv("SPRING_PROFILES_ACTIVE");
        }
        if (rawProfiles == null || rawProfiles.isBlank()) {
            return false;
        }
        for (String profile : rawProfiles.split(",")) {
            if ("prod".equalsIgnoreCase(profile.trim())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Mã hóa mảng byte nhị phân (ảnh CCCD / chứng chỉ) chuẩn AES-256-GCM kèm header nhận diện {@code CANIENC1}.
     */
    public static byte[] encryptBytes(byte[] plainBytes, SecretKey key) {
        if (plainBytes == null || plainBytes.length == 0) {
            throw new IllegalArgumentException("Dữ liệu nhị phân cần mã hóa không được rỗng");
        }
        if (startsWithBinaryMagic(plainBytes)) {
            return plainBytes;
        }
        try {
            byte[] iv = new byte[GCM_IV_LENGTH_BYTES];
            SECURE_RANDOM.nextBytes(iv);

            Cipher cipher = Cipher.getInstance(ALGORITHM);
            GCMParameterSpec spec = new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv);
            cipher.init(Cipher.ENCRYPT_MODE, key != null ? key : getEkycSecretKey(), spec);

            byte[] cipherBytes = cipher.doFinal(plainBytes);
            ByteBuffer buffer = ByteBuffer.allocate(BINARY_MAGIC.length + iv.length + cipherBytes.length);
            buffer.put(BINARY_MAGIC);
            buffer.put(iv);
            buffer.put(cipherBytes);
            return buffer.array();
        } catch (Exception e) {
            log.error("Lỗi khi mã hóa nhị phân AES-GCM: {}", e.getMessage());
            throw new IllegalStateException("Không thể mã hóa dữ liệu nhị phân bảo mật", e);
        }
    }

    /**
     * Giải mã mảng byte nhị phân đã mã hóa bằng {@link #encryptBytes(byte[], SecretKey)}.
     * Hỗ trợ tương thích ngược nếu tệp chưa gắn header {@code CANIENC1}.
     */
    public static byte[] decryptBytes(byte[] payload, SecretKey key) {
        if (payload == null || payload.length == 0) {
            throw new IllegalArgumentException("Dữ liệu nhị phân cần giải mã không được rỗng");
        }
        if (!startsWithBinaryMagic(payload)) {
            return payload;
        }
        int minLength = BINARY_MAGIC.length + GCM_IV_LENGTH_BYTES + (GCM_TAG_LENGTH_BITS / 8);
        if (payload.length < minLength) {
            throw new IllegalStateException("Dữ liệu mã hóa nhị phân không hợp lệ về độ dài");
        }
        try {
            int ivOffset = BINARY_MAGIC.length;
            byte[] iv = Arrays.copyOfRange(payload, ivOffset, ivOffset + GCM_IV_LENGTH_BYTES);
            int cipherOffset = ivOffset + GCM_IV_LENGTH_BYTES;

            Cipher cipher = Cipher.getInstance(ALGORITHM);
            GCMParameterSpec spec = new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv);
            cipher.init(Cipher.DECRYPT_MODE, key != null ? key : getEkycSecretKey(), spec);

            return cipher.doFinal(payload, cipherOffset, payload.length - cipherOffset);
        } catch (Exception e) {
            log.error("Lỗi khi giải mã nhị phân AES-GCM: {}", e.getMessage());
            throw new IllegalStateException("Không thể giải mã dữ liệu nhị phân bảo mật", e);
        }
    }

    public static boolean isEncryptedBinary(byte[] payload) {
        return startsWithBinaryMagic(payload);
    }

    private static boolean startsWithBinaryMagic(byte[] payload) {
        if (payload == null || payload.length < BINARY_MAGIC.length) {
            return false;
        }
        for (int i = 0; i < BINARY_MAGIC.length; i++) {
            if (payload[i] != BINARY_MAGIC[i]) {
                return false;
            }
        }
        return true;
    }
}
