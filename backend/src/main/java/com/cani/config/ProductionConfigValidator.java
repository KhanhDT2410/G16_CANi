package com.cani.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Fail-fast validator cho cấu hình Production (profile "prod").
 * Ngăn hệ thống khởi động nếu thiếu secret/URL bắt buộc, còn giá trị localhost/127.0.0.1,
 * wildcard CORS "*", hoặc bật chế độ demo thanh toán trên production.
 */
@Component
@Profile("prod")
@Slf4j
public class ProductionConfigValidator implements InitializingBean {

    @Value("${cani.frontend-base-url:}")
    private String frontendBaseUrl;

    @Value("${cani.security.cors.allowed-origins:}")
    private String corsAllowedOrigins;

    @Value("${cani.payos.client-id:}")
    private String payosClientId;

    @Value("${cani.payos.api-key:}")
    private String payosApiKey;

    @Value("${cani.payos.checksum-key:}")
    private String payosChecksumKey;

    @Value("${cani.payos.return-url:}")
    private String payosReturnUrl;

    @Value("${cani.payos.cancel-url:}")
    private String payosCancelUrl;

    @Value("${cani.subscription.demo-enabled:false}")
    private boolean demoEnabled;

    @Override
    public void afterPropertiesSet() {
        validate(
                frontendBaseUrl,
                corsAllowedOrigins,
                payosClientId,
                payosApiKey,
                payosChecksumKey,
                payosReturnUrl,
                payosCancelUrl,
                demoEnabled
        );
        log.info("ProductionConfigValidator: Cấu hình production hợp lệ.");
    }

    public void validate(
            String frontendBaseUrl,
            String corsAllowedOrigins,
            String payosClientId,
            String payosApiKey,
            String payosChecksumKey,
            String payosReturnUrl,
            String payosCancelUrl,
            boolean demoEnabled
    ) {
        List<String> violations = new ArrayList<>();

        if (demoEnabled) {
            violations.add("cani.subscription.demo-enabled must be false in production");
        }

        validateProductionUrl(violations, "cani.frontend-base-url", frontendBaseUrl);
        validateProductionUrl(violations, "cani.payos.return-url", payosReturnUrl);
        validateProductionUrl(violations, "cani.payos.cancel-url", payosCancelUrl);
        validateCorsOrigins(violations, corsAllowedOrigins);

        requireNonBlank(violations, "cani.payos.client-id", payosClientId);
        requireNonBlank(violations, "cani.payos.api-key", payosApiKey);
        requireNonBlank(violations, "cani.payos.checksum-key", payosChecksumKey);

        if (!violations.isEmpty()) {
            throw new IllegalStateException(
                    "Invalid production configuration: " + String.join("; ", violations)
            );
        }
    }

    private static void requireNonBlank(List<String> violations, String propertyKey, String value) {
        if (value == null || value.isBlank()) {
            violations.add(propertyKey + " must not be blank");
        }
    }

    private static void validateProductionUrl(List<String> violations, String propertyKey, String value) {
        if (value == null || value.isBlank()) {
            violations.add(propertyKey + " must not be blank");
            return;
        }
        if (containsLoopbackHost(value)) {
            violations.add(propertyKey + " must not reference localhost or 127.0.0.1 in production");
        }
    }

    private static void validateCorsOrigins(List<String> violations, String rawOrigins) {
        if (rawOrigins == null || rawOrigins.isBlank()) {
            violations.add("cani.security.cors.allowed-origins must not be blank");
            return;
        }
        List<String> origins = Arrays.stream(rawOrigins.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();

        if (origins.isEmpty()) {
            violations.add("cani.security.cors.allowed-origins must contain at least one origin");
            return;
        }

        for (String origin : origins) {
            if ("*".equals(origin)) {
                violations.add("cani.security.cors.allowed-origins must not contain wildcard '*'");
            }
            if (containsLoopbackHost(origin)) {
                violations.add("cani.security.cors.allowed-origins must not reference localhost or 127.0.0.1 in production");
            }
        }
    }

    private static boolean containsLoopbackHost(String value) {
        String normalized = value.toLowerCase(Locale.ROOT);
        return normalized.contains("localhost") || normalized.contains("127.0.0.1");
    }
}
