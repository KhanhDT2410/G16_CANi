package com.cani.controller;

import com.cani.dto.response.ApiResponse;
import com.cani.dto.subscription.SubscriptionResponseDto;
import com.cani.entity.User;
import com.cani.entity.enums.PlanType;
import com.cani.entity.enums.SubscriptionStatus;
import com.cani.entity.enums.UserRole;
import com.cani.entity.enums.UserStatus;
import com.cani.exception.AppException;
import com.cani.service.SubscriptionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("SubscriptionController Demo Guard Tests")
class SubscriptionControllerTest {

    @Mock
    private SubscriptionService subscriptionService;

    private UUID userId;
    private Authentication authentication;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        User user = User.builder()
                .userId(userId)
                .email("eo@cani.vn")
                .role(UserRole.EVENT_ORGANIZER)
                .status(UserStatus.ACTIVE)
                .build();
        authentication = new UsernamePasswordAuthenticationToken(user, null, List.of());
    }

    @Test
    @DisplayName("simulateDemo trả 403 FORBIDDEN khi profile 'prod' đang active dù demoEnabled=true")
    void simulateDemo_ProdProfileActive_Throws403Forbidden() {
        MockEnvironment prodEnv = new MockEnvironment();
        prodEnv.setActiveProfiles("prod");
        SubscriptionController controller = new SubscriptionController(subscriptionService, prodEnv);
        ReflectionTestUtils.setField(controller, "demoEnabled", true);

        assertThatThrownBy(() -> controller.simulateDemo(PlanType.MATCHING_PLUS, authentication))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        verifyNoInteractions(subscriptionService);
    }

    @Test
    @DisplayName("simulateDemo trả 403 FORBIDDEN khi demoEnabled=false ở môi trường local")
    void simulateDemo_DemoDisabled_Throws403Forbidden() {
        MockEnvironment localEnv = new MockEnvironment();
        localEnv.setActiveProfiles("local");
        SubscriptionController controller = new SubscriptionController(subscriptionService, localEnv);
        ReflectionTestUtils.setField(controller, "demoEnabled", false);

        assertThatThrownBy(() -> controller.simulateDemo(PlanType.MATCHING_PLUS, authentication))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        verifyNoInteractions(subscriptionService);
    }

    @Test
    @DisplayName("simulateDemo cho phép thực thi ở môi trường non-prod khi demoEnabled=true")
    void simulateDemo_NonProdAndDemoEnabled_CallsService() {
        MockEnvironment h2Env = new MockEnvironment();
        h2Env.setActiveProfiles("h2");
        SubscriptionController controller = new SubscriptionController(subscriptionService, h2Env);
        ReflectionTestUtils.setField(controller, "demoEnabled", true);

        SubscriptionResponseDto dto = SubscriptionResponseDto.builder()
                .planType(PlanType.MATCHING_PLUS)
                .status(SubscriptionStatus.ACTIVE)
                .build();
        when(subscriptionService.simulatePurchaseDemo(userId, PlanType.MATCHING_PLUS)).thenReturn(dto);

        ResponseEntity<ApiResponse<SubscriptionResponseDto>> response =
                controller.simulateDemo(PlanType.MATCHING_PLUS, authentication);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getData().getPlanType()).isEqualTo(PlanType.MATCHING_PLUS);
        verify(subscriptionService).simulatePurchaseDemo(userId, PlanType.MATCHING_PLUS);
    }
}
