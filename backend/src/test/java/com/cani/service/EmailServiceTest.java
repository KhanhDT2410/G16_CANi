package com.cani.service;

import jakarta.mail.BodyPart;
import jakarta.mail.Multipart;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("EmailService — Payment Proof Inline & Attachment Tests")
class EmailServiceTest {

    @Mock
    private JavaMailSender mailSender;

    @Mock
    private SupabaseStorageService supabaseStorageService;

    private EmailService emailService;
    private Path tempLocalProof;

    @BeforeEach
    void setUp() {
        emailService = new EmailService();
        ReflectionTestUtils.setField(emailService, "mailSender", mailSender);
        ReflectionTestUtils.setField(emailService, "supabaseStorageService", supabaseStorageService);
        ReflectionTestUtils.setField(emailService, "fromEmail", "noreply@cani.vn");

        when(mailSender.createMimeMessage())
                .thenAnswer(inv -> new MimeMessage(Session.getInstance(new Properties())));
    }

    @AfterEach
    void tearDown() throws Exception {
        if (tempLocalProof != null) {
            Files.deleteIfExists(tempLocalProof);
        }
    }

    @Test
    @DisplayName("Đính kèm inline & attachment cho chứng từ lưu local (/api/v1/payments/proofs/...)")
    void sendPaymentEmail_AttachesLocalPaymentProof() throws Exception {
        Path paymentsDir = Paths.get("uploads/payments").toAbsolutePath().normalize();
        Files.createDirectories(paymentsDir);
        String filename = "pay_test_" + UUID.randomUUID().toString().replace("-", "") + ".png";
        tempLocalProof = paymentsDir.resolve(filename);
        byte[] fakePng = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        Files.write(tempLocalProof, fakePng);

        emailService.sendPaymentEmail(
                "worker@cani.vn",
                "[CANi] Thanh toán",
                "Khai báo thanh toán",
                "Intro",
                Map.of("Số tiền", "300.000 VNĐ"),
                "/api/v1/payments/proofs/" + filename,
                "Footer"
        );

        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(captor.capture());

        String html = extractHtmlAndCheckCid(captor.getValue());
        assertTrue(html.contains("cid:paymentProof"));
        assertFalse(html.contains("Không có ảnh chứng từ đính kèm"));
        assertTrue(collectAttachmentNames(captor.getValue()).contains("chung-tu-thanh-toan.png"));
    }

    @Test
    @DisplayName("Tải & đính kèm ảnh chứng từ từ Supabase Private Bucket (priv:evidence/payments/...)")
    void sendPaymentEmail_AttachesSupabasePrivateEvidenceProof() throws Exception {
        String objectPath = "payments/eo-1/pay_cloud.jpg";
        byte[] fakeJpg = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0};

        when(supabaseStorageService.getEvidenceBucket()).thenReturn("cani-evidence-private");
        when(supabaseStorageService.downloadPrivateBytes("cani-evidence-private", objectPath))
                .thenReturn(Optional.of(fakeJpg));

        emailService.sendPaymentEmail(
                "worker@cani.vn",
                "[CANi] Thanh toán",
                "Khai báo thanh toán",
                "Intro",
                Map.of("Số tiền", "300.000 VNĐ"),
                SupabaseStorageService.EVIDENCE_REF_PREFIX + objectPath,
                "Footer"
        );

        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(captor.capture());

        String html = extractHtmlAndCheckCid(captor.getValue());
        assertTrue(html.contains("cid:paymentProof"));
        assertTrue(collectAttachmentNames(captor.getValue()).contains("chung-tu-thanh-toan.jpg"));
    }

    @Test
    @DisplayName("Chặn path traversal trên đường dẫn chứng từ local")
    void sendPaymentEmail_RejectsPathTraversal() throws Exception {
        emailService.sendPaymentEmail(
                "worker@cani.vn",
                "[CANi] Thanh toán",
                "Khai báo thanh toán",
                "Intro",
                Map.of("Số tiền", "300.000 VNĐ"),
                "/api/v1/payments/proofs/../application.yml",
                "Footer"
        );

        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(captor.capture());

        String html = extractHtmlAndCheckCid(captor.getValue());
        assertFalse(html.contains("cid:paymentProof"));
        assertTrue(html.contains("Không có ảnh chứng từ đính kèm"));
        assertTrue(collectAttachmentNames(captor.getValue()).isEmpty());
    }

    private MimeMessage materialize(MimeMessage raw) throws Exception {
        raw.saveChanges();
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        raw.writeTo(out);
        return new MimeMessage(Session.getInstance(new Properties()), new java.io.ByteArrayInputStream(out.toByteArray()));
    }

    private String extractHtmlAndCheckCid(MimeMessage message) throws Exception {
        List<String> htmlParts = new ArrayList<>();
        walkParts(materialize(message).getContent(), htmlParts, new ArrayList<>());
        return String.join("\n", htmlParts);
    }

    private List<String> collectAttachmentNames(MimeMessage message) throws Exception {
        List<String> names = new ArrayList<>();
        walkParts(materialize(message).getContent(), new ArrayList<>(), names);
        return names;
    }

    private void walkParts(Object content, List<String> htmlParts, List<String> attachmentNames) throws Exception {
        if (content instanceof Multipart mp) {
            for (int i = 0; i < mp.getCount(); i++) {
                BodyPart bp = mp.getBodyPart(i);
                if (bp.getFileName() != null) {
                    attachmentNames.add(bp.getFileName());
                }
                if (bp.isMimeType("text/html")) {
                    htmlParts.add(String.valueOf(bp.getContent()));
                } else if (bp.getContent() instanceof Multipart) {
                    walkParts(bp.getContent(), htmlParts, attachmentNames);
                }
            }
        }
    }
}
