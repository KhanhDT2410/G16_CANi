package com.cani.controller;

import com.cani.dto.wagereview.WageReviewDecisionRequestDto;
import com.cani.dto.wagereview.WageReviewResponseDto;
import com.cani.entity.enums.WageReviewStatus;
import com.cani.repository.UserRepository;
import com.cani.service.WageReviewService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AdminWageReviewController.class)
@AutoConfigureMockMvc(addFilters = false)
@EnableMethodSecurity
class AdminWageReviewControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private WageReviewService wageReviewService;

    @MockitoBean
    private UserRepository userRepository;

    private static final String ADMIN_UUID = "550e8400-e29b-41d4-a716-446655440000";

    @Test
    @DisplayName("GET /api/v1/admin/wage-reviews - ADMIN truy cập thành công")
    @WithMockUser(username = ADMIN_UUID, roles = "ADMIN")
    void getWageReviews_adminAllowed() throws Exception {
        WageReviewResponseDto item = WageReviewResponseDto.builder()
                .shiftId(UUID.randomUUID())
                .requestId(UUID.randomUUID())
                .status(WageReviewStatus.PENDING)
                .eventName("Concert")
                .jobTitle("MC")
                .build();
        when(wageReviewService.getReviewList(any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of(item)));

        mockMvc.perform(get("/api/v1/admin/wage-reviews"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.content[0].jobTitle").value("MC"));
    }

    @Test
    @DisplayName("TC53/TC54: WORKER hoặc EVENT_ORGANIZER gọi API Admin Wage Review bị từ chối 403")
    @WithMockUser(username = ADMIN_UUID, roles = "EVENT_ORGANIZER")
    void nonAdminRole_forbidden() throws Exception {
        mockMvc.perform(get("/api/v1/admin/wage-reviews"))
                .andExpect(status().isForbidden());

        WageReviewDecisionRequestDto req = WageReviewDecisionRequestDto.builder()
                .requestId(UUID.randomUUID())
                .note("Attempt")
                .build();

        mockMvc.perform(post("/api/v1/admin/wage-reviews/" + UUID.randomUUID() + "/approve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("POST /api/v1/admin/wage-reviews/{shiftId}/approve - ADMIN phê duyệt thành công")
    @WithMockUser(username = ADMIN_UUID, roles = "ADMIN")
    void approve_adminAllowed() throws Exception {
        UUID shiftId = UUID.randomUUID();
        UUID reqId = UUID.randomUUID();
        when(wageReviewService.approveReview(eq(UUID.fromString(ADMIN_UUID)), eq(shiftId), eq(reqId), eq("OK")))
                .thenReturn(WageReviewResponseDto.builder()
                        .shiftId(shiftId)
                        .requestId(reqId)
                        .status(WageReviewStatus.APPROVED)
                        .build());

        WageReviewDecisionRequestDto req = WageReviewDecisionRequestDto.builder()
                .requestId(reqId)
                .note("OK")
                .build();

        mockMvc.perform(post("/api/v1/admin/wage-reviews/" + shiftId + "/approve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"));
    }
}
