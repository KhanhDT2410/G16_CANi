package com.cani.service.skill;

import com.cani.security.crypto.AesGcmCryptoUtil;
import com.cani.service.SupabaseStorageService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Path;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CertificateStorageServiceCloudTest {

    @Test
    @DisplayName("1. Mã hóa AES-256-GCM chứng chỉ khi lưu lên Supabase Private Bucket và giải mã khi đọc lại")
    void storeAndReadCertificate_EncryptedCloudRoundTrip(@TempDir Path tempDir) throws Exception {
        SupabaseStorageService supabase = mock(SupabaseStorageService.class);
        CertificateStorageService service = new CertificateStorageService(tempDir.toString());
        ReflectionTestUtils.setField(service, "supabaseStorageService", supabase);

        when(supabase.isEnabled()).thenReturn(true);
        when(supabase.getKycBucket()).thenReturn("cani-kyc-private");
        when(supabase.uploadPrivateBytes(eq("cani-kyc-private"), any(), any(), eq(MediaType.APPLICATION_OCTET_STREAM)))
                .thenReturn(true);

        byte[] pdfBytes = "%PDF-1.4-fake-cert".getBytes();
        String path = service.storeDocument(pdfBytes, "pdf");

        assertThat(path).startsWith(DocumentAccessTokenService.DOCUMENT_BASE_PATH + "cert_");
        assertThat(path).endsWith(".pdf");

        String filename = path.substring(DocumentAccessTokenService.DOCUMENT_BASE_PATH.length());
        ArgumentCaptor<byte[]> bytesCaptor = ArgumentCaptor.forClass(byte[].class);
        verify(supabase).uploadPrivateBytes(
                eq("cani-kyc-private"), eq("cert/" + filename), bytesCaptor.capture(), eq(MediaType.APPLICATION_OCTET_STREAM));

        byte[] cipherBytes = bytesCaptor.getValue();
        assertThat(AesGcmCryptoUtil.isEncryptedBinary(cipherBytes)).isTrue();
        assertThat(cipherBytes).isNotEqualTo(pdfBytes);

        when(supabase.downloadPrivateBytes("cani-kyc-private", "cert/" + filename))
                .thenReturn(Optional.of(cipherBytes));

        assertThat(service.readBytes(filename)).isEqualTo(pdfBytes);
        Resource res = service.loadAsResource(filename);
        assertThat(res.getContentAsByteArray()).isEqualTo(pdfBytes);

        service.deleteQuietly(filename);
        verify(supabase).deletePrivateObject("cani-kyc-private", "cert/" + filename);
    }
}
