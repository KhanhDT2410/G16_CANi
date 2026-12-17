package com.cani.service.auth;

import com.cani.client.SupabaseAuthClient;
import com.cani.entity.User;
import com.cani.entity.enums.UserRole;
import com.cani.entity.enums.UserStatus;
import com.cani.repository.EmailOtpVerificationRepository;
import com.cani.repository.UserRepository;
import com.cani.service.EmailService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "cani.firebase.enabled=false")
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class PasswordResetOtpIntegrationTest {
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;
    @Autowired private EmailOtpVerificationRepository otps;
    @Autowired private UserRepository users;
    @MockitoBean private EmailService emailService;
    @MockitoBean private SupabaseAuthClient supabaseAuthClient;
    @MockitoBean private JwtDecoder jwtDecoder;

    @Test
    void verifyBeforeSettingPasswordKeepsOtpUsableUntilSuccessfulUpdate() throws Exception {
        UUID userId = UUID.randomUUID();
        String email = "otp-" + userId + "@cani.test";
        users.saveAndFlush(User.builder()
                .userId(userId).email(email).fullName("OTP test")
                .role(UserRole.WORKER).status(UserStatus.ACTIVE).build());

        send("/send-otp", Map.of("email", email, "otpType", "RESET_PASSWORD"))
                .andExpect(status().isOk());
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(emailService).sendOtpEmail(eq(email), code.capture());
        String otp = code.getValue();
        String wrongOtp = otp.equals("000000") ? "111111" : "000000";
        var saved = otps.findTopByEmailIgnoreCaseAndOtpTypeAndIsUsedFalseOrderByCreatedAtDesc(
                email, "RESET_PASSWORD").orElseThrow();
        assertNotEquals(otp, saved.getOtpCode());

        send("/verify-reset-password-otp", Map.of("email", email, "token", wrongOtp))
                .andExpect(status().isBadRequest());
        assertEquals(1, otps.findById(saved.getId()).orElseThrow().getAttempts());
        send("/verify-reset-password-otp", Map.of("email", email, "token", otp))
                .andExpect(status().isOk());
        assertFalse(otps.findById(saved.getId()).orElseThrow().getIsUsed());
        verifyNoInteractions(supabaseAuthClient);

        var reset = Map.of("email", email, "otp", otp, "newPassword", "NewPassword1!");
        send("/confirm-reset-password", reset).andExpect(status().isOk());
        assertTrue(otps.findById(saved.getId()).orElseThrow().getIsUsed());
        send("/confirm-reset-password", reset).andExpect(status().isBadRequest());
        verify(supabaseAuthClient, times(1)).updateUserPassword(userId, "NewPassword1!");
    }

    private ResultActions send(String path, Map<String, String> body) throws Exception {
        return mvc.perform(post("/api/auth" + path)
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(body)));
    }
}
