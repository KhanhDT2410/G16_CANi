package com.cani.service.ekyc.storage;

import com.cani.exception.AppException;
import com.cani.security.crypto.AesGcmCryptoUtil;
import com.cani.service.SupabaseStorageService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;

import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SupabaseEncryptedEkycImageStorageTest {

    @Test
    @DisplayName("1. Mã hóa AES-256-GCM trước khi đẩy lên Private Bucket và giải mã đúng khi tải về")
    void storeAndLoad_EncryptsAtRestAndDecryptsOnRead(@TempDir Path tempDir) throws Exception {
        SupabaseStorageService supabase = mock(SupabaseStorageService.class);
        LocalPrivateEkycImageStorage localFallback = new LocalPrivateEkycImageStorage(tempDir.toString());
        SupabaseEncryptedEkycImageStorage storage = new SupabaseEncryptedEkycImageStorage(supabase, localFallback);

        UUID workerId = UUID.randomUUID();
        byte[] rawJpeg = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x10, 0x20, 0x30};

        when(supabase.isEnabled()).thenReturn(true);
        when(supabase.getKycBucket()).thenReturn("cani-kyc-private");
        when(supabase.uploadPrivateBytes(eq("cani-kyc-private"), any(), any(), eq(MediaType.APPLICATION_OCTET_STREAM)))
                .thenReturn(true);

        EkycImageStorage.StoredObject stored = storage.store("worker", workerId, "front", rawJpeg, "jpg", "image/jpeg");

        assertThat(stored.getStorageProvider()).isEqualTo(SupabaseEncryptedEkycImageStorage.PROVIDER_NAME);
        assertThat(stored.getObjectKey()).startsWith("worker/" + workerId + "/");
        assertThat(stored.getObjectKey()).endsWith("_front.jpg");

        ArgumentCaptor<byte[]> bytesCaptor = ArgumentCaptor.forClass(byte[].class);
        verify(supabase).uploadPrivateBytes(
                eq("cani-kyc-private"), eq(stored.getObjectKey()), bytesCaptor.capture(), eq(MediaType.APPLICATION_OCTET_STREAM));
        byte[] uploadedPayload = bytesCaptor.getValue();
        assertThat(AesGcmCryptoUtil.isEncryptedBinary(uploadedPayload)).isTrue();
        assertThat(uploadedPayload).isNotEqualTo(rawJpeg);

        when(supabase.downloadPrivateBytes("cani-kyc-private", stored.getObjectKey()))
                .thenReturn(Optional.of(uploadedPayload));

        Resource loaded = storage.loadAsResource(stored.getObjectKey());
        assertThat(loaded.getContentAsByteArray()).isEqualTo(rawJpeg);
    }

    @Test
    @DisplayName("2. Khi Supabase chưa bật, tự động fallback lưu ở LocalPrivateEkycImageStorage")
    void store_WhenSupabaseDisabled_DelegatesToLocal(@TempDir Path tempDir) throws Exception {
        SupabaseStorageService supabase = mock(SupabaseStorageService.class);
        LocalPrivateEkycImageStorage localFallback = new LocalPrivateEkycImageStorage(tempDir.toString());
        SupabaseEncryptedEkycImageStorage storage = new SupabaseEncryptedEkycImageStorage(supabase, localFallback);

        when(supabase.isEnabled()).thenReturn(false);

        UUID eoId = UUID.randomUUID();
        byte[] rawPng = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A};
        EkycImageStorage.StoredObject stored = storage.store("eo", eoId, "selfie", rawPng, "png", "image/png");

        assertThat(stored.getStorageProvider()).isEqualTo(LocalPrivateEkycImageStorage.PROVIDER_NAME);
        assertThat(storage.exists(stored.getObjectKey())).isTrue();
        assertThat(storage.loadAsResource(stored.getObjectKey()).getContentAsByteArray()).isEqualTo(rawPng);
    }

    @Test
    @DisplayName("3. Fail-fast 500 khi Supabase upload thất bại (không lộ ảnh ra public/local)")
    void store_WhenCloudUploadFails_ThrowsAppException(@TempDir Path tempDir) {
        SupabaseStorageService supabase = mock(SupabaseStorageService.class);
        LocalPrivateEkycImageStorage localFallback = new LocalPrivateEkycImageStorage(tempDir.toString());
        SupabaseEncryptedEkycImageStorage storage = new SupabaseEncryptedEkycImageStorage(supabase, localFallback);

        when(supabase.isEnabled()).thenReturn(true);
        when(supabase.getKycBucket()).thenReturn("cani-kyc-private");
        when(supabase.uploadPrivateBytes(any(), any(), any(), any())).thenReturn(false);

        assertThatThrownBy(() -> storage.store("worker", UUID.randomUUID(), "back", new byte[]{1, 2, 3}, "jpg", "image/jpeg"))
                .isInstanceOf(AppException.class);
    }
}
