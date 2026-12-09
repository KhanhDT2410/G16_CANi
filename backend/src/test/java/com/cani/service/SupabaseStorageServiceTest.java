package com.cani.service;

import com.cani.config.AuthProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class SupabaseStorageServiceTest {

    @Test
    void isEnabled_falseWhenServiceKeyMissing() {
        AuthProperties props = new AuthProperties();
        props.setUrl("https://example.supabase.co");
        props.setServiceRoleKey("");

        SupabaseStorageService service = new SupabaseStorageService(props);

        assertThat(service.isEnabled()).isFalse();
        MockMultipartFile file = new MockMultipartFile("file", "test.jpg", "image/jpeg", "abc".getBytes());
        Optional<String> result = service.uploadPublicFile("proofs", "proof_1.jpg", file);
        assertThat(result).isEmpty();
    }

    @Test
    void uploadWithLocalFallback_savesToLocalDirWhenSupabaseDisabled(@TempDir Path tempDir) throws Exception {
        AuthProperties props = new AuthProperties();
        SupabaseStorageService service = new SupabaseStorageService(props);

        MockMultipartFile file = new MockMultipartFile("file", "proof.png", "image/png", "png-bytes".getBytes());
        String url = service.uploadWithLocalFallback(
                "proofs", tempDir.toString(), "/api/v1/workers/proof/", "proof_abc.png", file);

        assertThat(url).isEqualTo("/api/v1/workers/proof/proof_abc.png");
        assertThat(Files.readString(tempDir.resolve("proof_abc.png"))).isEqualTo("png-bytes");
    }

    @Test
    void uploadEvidenceWithLocalFallback_savesLocallyWhenDisabled(@TempDir Path tempDir) throws Exception {
        AuthProperties props = new AuthProperties();
        SupabaseStorageService service = new SupabaseStorageService(props);

        MockMultipartFile file = new MockMultipartFile("file", "pay.png", "image/png", "pay-bytes".getBytes());
        String url = service.uploadEvidenceWithLocalFallback(
                "payments", java.util.UUID.randomUUID(), tempDir.toString(), "/api/v1/payments/proofs/", "pay_abc.png", file);

        assertThat(url).isEqualTo("/api/v1/payments/proofs/pay_abc.png");
        assertThat(Files.readString(tempDir.resolve("pay_abc.png"))).isEqualTo("pay-bytes");
    }
}
