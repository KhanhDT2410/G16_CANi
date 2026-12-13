package com.cani.config;

import com.cani.security.RestAccessDeniedHandler;
import com.cani.security.RestAuthenticationEntryPoint;
import com.cani.security.UserAuthorityFilter;
import com.cani.service.ekyc.storage.EkycImageAccessTokenService;
import com.cani.service.skill.DocumentAccessTokenService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
@Slf4j
public class SecurityConfig {

    private final UserAuthorityFilter userAuthorityFilter;
    private final RestAuthenticationEntryPoint authenticationEntryPoint;
    private final RestAccessDeniedHandler accessDeniedHandler;
    private final ObjectProvider<DocumentAccessTokenService> documentAccessTokenServiceProvider;
    private final ObjectProvider<EkycImageAccessTokenService> ekycImageAccessTokenServiceProvider;

    @Value("${cani.security.cors.allowed-origins:http://localhost:*,http://127.0.0.1:*}")
    private String corsAllowedOriginsRaw;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .cors(Customizer.withDefaults())
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(session -> session
                .sessionCreationPolicy(SessionCreationPolicy.STATELESS)
            )
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(
                    "/api/health",
                    "/actuator/health",
                    "/api/auth/**",
                    "/v3/api-docs",
                    "/v3/api-docs/**",
                    "/swagger-ui/**",
                    "/swagger-ui.html",
                    "/api/v1/workers/skills/taxonomy",
                    "/api/v1/workers/skills/tiers/config",
                    "/api/v1/eo/subscriptions/payos-webhook",
                    "/api/v1/eo/events/images/**",
                    "/api/v1/profile/avatars/**",
                    "/api/v1/public/account-appeals/**"
                ).permitAll()
                .requestMatchers("/api/v1/media/**").authenticated()
                // Tài liệu chứng chỉ cá nhân (PII): TUYỆT ĐỐI KHÔNG permitAll.
                // Chỉ cho phép user đã đăng nhập (kiểm tra ownership tại Controller/Service)
                // HOẶC Signed URL HMAC-SHA256 còn hiệu lực cho đúng filename.
                .requestMatchers(HttpMethod.GET, "/api/v1/workers/skills/documents/**")
                    .access((authenticationSupplier, context) -> {
                        Authentication authentication = authenticationSupplier.get();
                        boolean authenticated = authentication != null
                                && authentication.isAuthenticated()
                                && !(authentication instanceof AnonymousAuthenticationToken);
                        if (authenticated) {
                            return new AuthorizationDecision(true);
                        }
                        DocumentAccessTokenService tokenService =
                                documentAccessTokenServiceProvider.getIfAvailable();
                        if (tokenService == null) {
                            return new AuthorizationDecision(false);
                        }
                        HttpServletRequest request = context.getRequest();
                        String uri = request.getRequestURI();
                        String filename = tokenService.extractFilename(uri);
                        boolean validSigned = tokenService.isValidSignature(
                                filename,
                                request.getParameter("expires"),
                                request.getParameter("sig")
                        );
                        return new AuthorizationDecision(validSigned);
                    })
                // Ảnh eKYC CCCD / Selfie riêng tư (PII đặc biệt nhạy cảm): TUYỆT ĐỐI KHÔNG permitAll.
                // Chỉ cho phép user đã đăng nhập (kiểm tra vai trò Admin/CSKH hoặc đúng chủ sở hữu tại Controller)
                // HOẶC Signed URL HMAC-SHA256 còn hiệu lực cho đúng targetType + verificationId + slot.
                .requestMatchers(HttpMethod.GET, "/api/v1/ekyc/images/*/*/*")
                    .access((authenticationSupplier, context) -> {
                        Authentication authentication = authenticationSupplier.get();
                        boolean authenticated = authentication != null
                                && authentication.isAuthenticated()
                                && !(authentication instanceof AnonymousAuthenticationToken);
                        if (authenticated) {
                            return new AuthorizationDecision(true);
                        }
                        EkycImageAccessTokenService ekycTokenService =
                                ekycImageAccessTokenServiceProvider.getIfAvailable();
                        if (ekycTokenService == null) {
                            return new AuthorizationDecision(false);
                        }
                        HttpServletRequest request = context.getRequest();
                        boolean validSigned = ekycTokenService.isValidRequestUri(
                                request.getRequestURI(),
                                request.getParameter("expires"),
                                request.getParameter("sig")
                        );
                        return new AuthorizationDecision(validSigned);
                    })
                .requestMatchers("/api/v1/ekyc/images/**").authenticated()
                // Thẩm định chứng chỉ kỹ năng (UC-47): Customer Care cùng quyền kiểm duyệt với Admin
                .requestMatchers("/api/v1/workers/skills/admin/**").hasAnyRole("ADMIN", "CUSTOMER_CARE")
                // Module tranh chấp (UC-99/100/102/109): Customer Care cùng quyền với Admin
                // (BR-59: CC có thẩm quyền quyết định Level-1; Admin quyết định cuối).
                // Bộ quy tắc hướng dẫn (UC-103-2): CSKH chỉ có quyền đọc (GET); thêm/sửa/xóa chỉ ADMIN.
                .requestMatchers(HttpMethod.GET, "/api/v1/admin/dispute-rules/**").hasAnyRole("ADMIN", "CUSTOMER_CARE")
                .requestMatchers("/api/v1/admin/disputes/**").hasAnyRole("ADMIN", "CUSTOMER_CARE")
                .requestMatchers("/api/v1/disputes/**").authenticated()
                // Module phiếu hỗ trợ (UC-105/106, SCR-25/26): Customer Care & Admin quản lý queue & detail
                .requestMatchers("/api/v1/admin/support/**").hasAnyRole("ADMIN", "CUSTOMER_CARE")
                .requestMatchers("/api/v1/support/**").authenticated()
                // Module FAQ (UC-110): Customer Care cùng quyền với Admin
                // Đặt TRƯỚC wildcard /api/v1/admin/** — nếu không CC sẽ bị 403.
                .requestMatchers("/api/v1/admin/faqs/**").hasAnyRole("ADMIN", "CUSTOMER_CARE")
                .requestMatchers("/api/v1/faqs/**").permitAll()
                // Module Quản trị danh mục kỹ năng (Skills): Admin & Customer Care
                .requestMatchers("/api/v1/admin/skills/**").hasAnyRole("ADMIN", "CUSTOMER_CARE")
                // Thẩm định hồ sơ eKYC Worker và Doanh nghiệp: Customer Care cùng quyền kiểm duyệt với Admin
                .requestMatchers("/api/v1/admin/ekyc/**", "/api/v1/admin/eo-ekyc/**")
                    .hasAnyRole("ADMIN", "CUSTOMER_CARE")
                // Module Kháng cáo điểm uy tín Worker (UC-94, SRS FE-10): Customer Care cùng quyền xử lý với Admin
                // ĐẶT TRƯỚC wildcard /api/v1/admin/** để Customer Care không bị 403 Forbidden.
                .requestMatchers("/api/v1/admin/account-appeals/**").hasAnyRole("ADMIN", "CUSTOMER_CARE")
                .requestMatchers("/api/v1/admin/appeals/**").hasAnyRole("ADMIN", "CUSTOMER_CARE")
                .requestMatchers("/api/v1/workers/appeals/**").hasRole("WORKER")
                // Module Quản lý vi phạm No-show (UC-88, SRS FE-09): Customer Care cùng quyền xử lý với Admin
                // ĐẶT TRƯỚC wildcard /api/v1/admin/** để Customer Care không bị 403 Forbidden.
                .requestMatchers("/api/v1/admin/no-shows/**").hasAnyRole("ADMIN", "CUSTOMER_CARE")
                // Module Doanh thu (UC-108, SRS FE-12): Admin / Finance quản lý bảng doanh thu
                // Ghi chú: Hệ thống hiện tại chưa cấu hình role FINANCE riêng biệt, phân quyền sử dụng ADMIN theo quy ước
                .requestMatchers("/api/v1/admin/revenue/**").hasRole("ADMIN")
                .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                .requestMatchers(
                    "/api/v1/workers/skills/**",
                    "/api/v1/workers/ekyc/**",
                    "/api/v1/eo/ekyc/**",
                    "/api/v1/devices/**",
                    "/api/v1/notifications/**"
                ).authenticated()
                .anyRequest().authenticated()
            )
            .oauth2ResourceServer(oauth2 -> oauth2
                .jwt(Customizer.withDefaults())
                .authenticationEntryPoint(authenticationEntryPoint)
                .accessDeniedHandler(accessDeniedHandler)
            )
            .addFilterAfter(userAuthorityFilter, BearerTokenAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOriginPatterns(parseAllowedOriginPatterns(corsAllowedOriginsRaw));
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    static List<String> parseAllowedOriginPatterns(String rawOrigins) {
        if (rawOrigins == null || rawOrigins.isBlank()) {
            return List.of();
        }
        return Arrays.stream(rawOrigins.split(","))
                .map(String::trim)
                .filter(origin -> {
                    if (origin.isEmpty()) {
                        return false;
                    }
                    if ("*".equals(origin)) {
                        log.warn("Từ chối CORS origin wildcard '*' khi allowCredentials=true");
                        return false;
                    }
                    return true;
                })
                .toList();
    }
}
