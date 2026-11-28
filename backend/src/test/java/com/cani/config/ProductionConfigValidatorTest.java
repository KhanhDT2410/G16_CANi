package com.cani.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("ProductionConfigValidator & SecurityConfig CORS Parsing Tests")
class ProductionConfigValidatorTest {

    private static final String VALID_FRONTEND_URL = "https://app.cani.vn";
    private static final String VALID_CORS = "https://app.cani.vn, https://admin.cani.vn";
    private static final String VALID_CLIENT_ID = "payos-client-id";
    private static final String VALID_API_KEY = "payos-api-key";
    private static final String VALID_CHECKSUM_KEY = "payos-checksum-key";
    private static final String VALID_RETURN_URL = "https://app.cani.vn/eo";
    private static final String VALID_CANCEL_URL = "https://app.cani.vn/eo?cancel=true";

    private final ProductionConfigValidator validator = new ProductionConfigValidator();

    @Test
    @DisplayName("Pass khi toàn bộ cấu hình production hợp lệ và demoEnabled=false")
    void validate_ValidProductionConfig_Passes() {
        assertThatCode(() -> validator.validate(
                VALID_FRONTEND_URL,
                VALID_CORS,
                VALID_CLIENT_ID,
                VALID_API_KEY,
                VALID_CHECKSUM_KEY,
                VALID_RETURN_URL,
                VALID_CANCEL_URL,
                false
        )).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Fail-fast khi afterPropertiesSet chạy với field hợp lệ qua Spring property injection")
    void afterPropertiesSet_ValidInjectedProperties_Passes() {
        ReflectionTestUtils.setField(validator, "frontendBaseUrl", VALID_FRONTEND_URL);
        ReflectionTestUtils.setField(validator, "corsAllowedOrigins", VALID_CORS);
        ReflectionTestUtils.setField(validator, "payosClientId", VALID_CLIENT_ID);
        ReflectionTestUtils.setField(validator, "payosApiKey", VALID_API_KEY);
        ReflectionTestUtils.setField(validator, "payosChecksumKey", VALID_CHECKSUM_KEY);
        ReflectionTestUtils.setField(validator, "payosReturnUrl", VALID_RETURN_URL);
        ReflectionTestUtils.setField(validator, "payosCancelUrl", VALID_CANCEL_URL);
        ReflectionTestUtils.setField(validator, "demoEnabled", false);

        assertThatCode(validator::afterPropertiesSet).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Fail khi demoEnabled=true trên môi trường production")
    void validate_DemoEnabledTrue_ThrowsIllegalStateException() {
        assertThatThrownBy(() -> validator.validate(
                VALID_FRONTEND_URL,
                VALID_CORS,
                VALID_CLIENT_ID,
                VALID_API_KEY,
                VALID_CHECKSUM_KEY,
                VALID_RETURN_URL,
                VALID_CANCEL_URL,
                true
        ))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("cani.subscription.demo-enabled");
    }

    @Test
    @DisplayName("Fail khi frontendBaseUrl rỗng hoặc chứa localhost / 127.0.0.1")
    void validate_InvalidFrontendBaseUrl_ThrowsIllegalStateException() {
        assertThatThrownBy(() -> validator.validate(
                " ",
                VALID_CORS,
                VALID_CLIENT_ID,
                VALID_API_KEY,
                VALID_CHECKSUM_KEY,
                VALID_RETURN_URL,
                VALID_CANCEL_URL,
                false
        ))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("cani.frontend-base-url");

        assertThatThrownBy(() -> validator.validate(
                "http://localhost:5173",
                VALID_CORS,
                VALID_CLIENT_ID,
                VALID_API_KEY,
                VALID_CHECKSUM_KEY,
                VALID_RETURN_URL,
                VALID_CANCEL_URL,
                false
        ))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("cani.frontend-base-url");

        assertThatThrownBy(() -> validator.validate(
                "http://127.0.0.1:5173",
                VALID_CORS,
                VALID_CLIENT_ID,
                VALID_API_KEY,
                VALID_CHECKSUM_KEY,
                VALID_RETURN_URL,
                VALID_CANCEL_URL,
                false
        ))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("cani.frontend-base-url");
    }

    @Test
    @DisplayName("Fail khi payosReturnUrl hoặc payosCancelUrl rỗng hoặc chứa localhost / 127.0.0.1")
    void validate_InvalidPayosUrls_ThrowsIllegalStateException() {
        assertThatThrownBy(() -> validator.validate(
                VALID_FRONTEND_URL,
                VALID_CORS,
                VALID_CLIENT_ID,
                VALID_API_KEY,
                VALID_CHECKSUM_KEY,
                "http://localhost:5173/eo",
                VALID_CANCEL_URL,
                false
        ))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("cani.payos.return-url");

        assertThatThrownBy(() -> validator.validate(
                VALID_FRONTEND_URL,
                VALID_CORS,
                VALID_CLIENT_ID,
                VALID_API_KEY,
                VALID_CHECKSUM_KEY,
                VALID_RETURN_URL,
                "http://127.0.0.1:5173/eo?cancel=true",
                false
        ))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("cani.payos.cancel-url");
    }

    @Test
    @DisplayName("Fail khi corsAllowedOrigins rỗng, chứa '*', hoặc chứa localhost / 127.0.0.1")
    void validate_InvalidCorsOrigins_ThrowsIllegalStateException() {
        assertThatThrownBy(() -> validator.validate(
                VALID_FRONTEND_URL,
                "",
                VALID_CLIENT_ID,
                VALID_API_KEY,
                VALID_CHECKSUM_KEY,
                VALID_RETURN_URL,
                VALID_CANCEL_URL,
                false
        ))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("cani.security.cors.allowed-origins");

        assertThatThrownBy(() -> validator.validate(
                VALID_FRONTEND_URL,
                "https://app.cani.vn,*",
                VALID_CLIENT_ID,
                VALID_API_KEY,
                VALID_CHECKSUM_KEY,
                VALID_RETURN_URL,
                VALID_CANCEL_URL,
                false
        ))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("wildcard '*'");

        assertThatThrownBy(() -> validator.validate(
                VALID_FRONTEND_URL,
                "https://app.cani.vn,http://localhost:5173",
                VALID_CLIENT_ID,
                VALID_API_KEY,
                VALID_CHECKSUM_KEY,
                VALID_RETURN_URL,
                VALID_CANCEL_URL,
                false
        ))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("cani.security.cors.allowed-origins");
    }

    @Test
    @DisplayName("Fail khi thiếu PayOS credentials (clientId, apiKey, checksumKey)")
    void validate_MissingPayosCredentials_ThrowsIllegalStateException() {
        assertThatThrownBy(() -> validator.validate(
                VALID_FRONTEND_URL,
                VALID_CORS,
                "",
                VALID_API_KEY,
                VALID_CHECKSUM_KEY,
                VALID_RETURN_URL,
                VALID_CANCEL_URL,
                false
        ))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("cani.payos.client-id");

        assertThatThrownBy(() -> validator.validate(
                VALID_FRONTEND_URL,
                VALID_CORS,
                VALID_CLIENT_ID,
                null,
                VALID_CHECKSUM_KEY,
                VALID_RETURN_URL,
                VALID_CANCEL_URL,
                false
        ))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("cani.payos.api-key");

        assertThatThrownBy(() -> validator.validate(
                VALID_FRONTEND_URL,
                VALID_CORS,
                VALID_CLIENT_ID,
                VALID_API_KEY,
                "   ",
                VALID_RETURN_URL,
                VALID_CANCEL_URL,
                false
        ))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("cani.payos.checksum-key");
    }

    @Test
    @DisplayName("SecurityConfig.parseAllowedOriginPatterns loại bỏ '*' và phần tử rỗng")
    void securityConfig_ParseAllowedOriginPatterns_FiltersWildcardAndBlanks() {
        List<String> parsed = SecurityConfig.parseAllowedOriginPatterns(" https://app.cani.vn , , * , https://admin.cani.vn ");
        assertThat(parsed).containsExactly("https://app.cani.vn", "https://admin.cani.vn");

        assertThat(SecurityConfig.parseAllowedOriginPatterns("*")).isEmpty();
        assertThat(SecurityConfig.parseAllowedOriginPatterns("   ")).isEmpty();
        assertThat(SecurityConfig.parseAllowedOriginPatterns(null)).isEmpty();
    }
}
