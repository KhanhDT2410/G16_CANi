package com.cani.security;

import com.cani.security.crypto.AesGcmCryptoUtil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AesGcmCryptoUtilTest {

    @Test
    @DisplayName("UTC-SEC-01: Round-trip Encryption & Decryption phải trả về đúng chuỗi ban đầu")
    void testRoundTripEncryption() {
        String plain = "1029384756";
        String encrypted = AesGcmCryptoUtil.encrypt(plain);

        assertThat(encrypted).isNotNull();
        assertThat(encrypted).startsWith(AesGcmCryptoUtil.MAGIC_PREFIX);
        assertThat(encrypted).isNotEqualTo(plain);

        String decrypted = AesGcmCryptoUtil.decrypt(encrypted);
        assertThat(decrypted).isEqualTo(plain);
    }

    @Test
    @DisplayName("UTC-SEC-02: IV ngẫu nhiên - Mã hóa 2 lần liên tiếp cùng 1 số tài khoản phải sinh ra 2 ciphertext khác nhau")
    void testIvRandomization() {
        String plain = "1029384756";
        String cipher1 = AesGcmCryptoUtil.encrypt(plain);
        String cipher2 = AesGcmCryptoUtil.encrypt(plain);

        assertThat(cipher1).isNotEqualTo(cipher2);
        assertThat(AesGcmCryptoUtil.decrypt(cipher1)).isEqualTo(plain);
        assertThat(AesGcmCryptoUtil.decrypt(cipher2)).isEqualTo(plain);
    }

    @Test
    @DisplayName("UTC-SEC-03: Backward Compatibility - Dữ liệu cũ chưa có tiền tố enc:v1: phải trả về nguyên bản")
    void testBackwardCompatibility() {
        String legacyPlain = "9988776655";
        String result = AesGcmCryptoUtil.decrypt(legacyPlain);

        assertThat(result).isEqualTo(legacyPlain);
    }

    @Test
    @DisplayName("UTC-SEC-04: Xử lý chuỗi null hoặc rỗng an toàn")
    void testNullOrEmptyHandling() {
        assertThat(AesGcmCryptoUtil.encrypt(null)).isNull();
        assertThat(AesGcmCryptoUtil.encrypt("")).isEmpty();
        assertThat(AesGcmCryptoUtil.encrypt("   ")).isEqualTo("   ");

        assertThat(AesGcmCryptoUtil.decrypt(null)).isNull();
        assertThat(AesGcmCryptoUtil.decrypt("")).isEmpty();
    }

    @Test
    @DisplayName("UTC-SEC-05: Masking số tài khoản ngân hàng để hiển thị an toàn trên giao diện")
    void testMasking() {
        assertThat(AesGcmCryptoUtil.mask("1029384756")).isEqualTo("••••••4756");
        assertThat(AesGcmCryptoUtil.mask("12345")).isEqualTo("•2345");
        assertThat(AesGcmCryptoUtil.mask("1234")).isEqualTo("1234");
        assertThat(AesGcmCryptoUtil.mask(null)).isEmpty();
        assertThat(AesGcmCryptoUtil.mask("")).isEmpty();
    }

    @Test
    @DisplayName("UTC-SEC-06: Round-trip mã hóa & giải mã nhị phân AES-256-GCM cho ảnh CCCD / chứng chỉ")
    void testBinaryRoundTripAndTamperDetection() {
        byte[] plainBytes = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x01, 0x02, 0x03, 0x04};
        javax.crypto.SecretKey key = AesGcmCryptoUtil.getEkycSecretKey();

        byte[] encrypted = AesGcmCryptoUtil.encryptBytes(plainBytes, key);
        assertThat(AesGcmCryptoUtil.isEncryptedBinary(encrypted)).isTrue();
        assertThat(encrypted).isNotEqualTo(plainBytes);

        byte[] decrypted = AesGcmCryptoUtil.decryptBytes(encrypted, key);
        assertThat(decrypted).isEqualTo(plainBytes);

        // Sửa 1 byte ciphertext -> GCM authentication tag phải từ chối
        byte[] tampered = encrypted.clone();
        tampered[tampered.length - 1] ^= 0x01;
        assertThatThrownBy(() -> AesGcmCryptoUtil.decryptBytes(tampered, key))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("UTC-SEC-07: Fail-fast trên profile prod nếu thiếu, quá ngắn hoặc dùng khóa eKYC dev mặc định")
    void testFailFastWhenProdProfileHasInvalidEkycKey() {
        String prevProfiles = System.getProperty("spring.profiles.active");
        String prevKey = System.getProperty("cani.ekyc.crypto-key");
        try {
            System.setProperty("spring.profiles.active", "prod");

            System.clearProperty("cani.ekyc.crypto-key");
            assertThatThrownBy(AesGcmCryptoUtil::getEkycSecretKey)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("CANI_EKYC_CRYPTO_KEY");

            System.setProperty("cani.ekyc.crypto-key", "CANI_DEV_SECRET_EKYC_KEY_32BYTES!");
            assertThatThrownBy(AesGcmCryptoUtil::getEkycSecretKey)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("CANI_EKYC_CRYPTO_KEY");

            System.setProperty("cani.ekyc.crypto-key", "too_short_key");
            assertThatThrownBy(AesGcmCryptoUtil::getEkycSecretKey)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("32");

            System.setProperty("cani.ekyc.crypto-key", "ProdStrongRandomKeyMaterial_AtLeast32Chars!");
            assertThat(AesGcmCryptoUtil.getEkycSecretKey()).isNotNull();
        } finally {
            if (prevProfiles == null) {
                System.clearProperty("spring.profiles.active");
            } else {
                System.setProperty("spring.profiles.active", prevProfiles);
            }
            if (prevKey == null) {
                System.clearProperty("cani.ekyc.crypto-key");
            } else {
                System.setProperty("cani.ekyc.crypto-key", prevKey);
            }
        }
    }
}
