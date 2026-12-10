package com.medichannel.backend.config;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.medichannel.backend.controller.ManagerFeedbackController;
import com.medichannel.backend.controller.ManagerNoticeController;
import com.medichannel.backend.controller.PublicFeedbackController;
import com.medichannel.backend.dto.ManagerFeedbackResponse;
import com.medichannel.backend.dto.ManagerNoticeResponse;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.dto.PublicFeedbackResponse;
import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.repository.AuthenticatedUserView;
import com.medichannel.backend.repository.UserRepository;
import com.medichannel.backend.service.JwtService;
import com.medichannel.backend.service.ManagerFeedbackService;
import com.medichannel.backend.service.ManagerNoticeService;
import com.medichannel.backend.service.PublicFeedbackService;
import com.medichannel.backend.service.RevokedTokenService;
import com.nimbusds.jwt.JWTClaimsSet;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest({
    ManagerNoticeController.class,
    ManagerFeedbackController.class,
    PublicFeedbackController.class
})
@Import(SecurityConfig.class)
class ManagerNoticeAndFeedbackSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private RevokedTokenService revokedTokenService;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @MockitoBean
    private ManagerNoticeService noticeService;

    @MockitoBean
    private ManagerFeedbackService feedbackService;

    @MockitoBean
    private PublicFeedbackService publicFeedbackService;

    @Test
    void publicFeedbackEndpointIsAccessibleWithoutAuthentication() throws Exception {
        when(publicFeedbackService.listApproved(null, 0, 20))
                .thenReturn(new PageResponse<>(
                        List.of(new PublicFeedbackResponse(
                                31L, 12L, "Dr Kavinda", "Cardiology", 5,
                                "Helpful doctor", OffsetDateTime.now(ZoneOffset.UTC))),
                        0, 20, 1, 1));

        mockMvc.perform(get("/api/v1/public/feedback"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(jsonPath("$.content[0].doctorName").value("Dr Kavinda"));
    }

    @Test
    void unauthenticatedRequestsToManagerNoticeAndFeedbackReturnUnauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/manager/notices"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")));
        mockMvc.perform(get("/api/v1/manager/feedback"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")));

        verify(noticeService, never()).list(anyInt(), anyInt(), any(), any());
        verify(feedbackService, never()).list(anyInt(), anyInt(), any(), any());
    }

    @Test
    void nonManagerRolesReceiveForbiddenOnNoticesAndFeedbackEndpoints() throws Exception {
        for (String role : List.of("CUSTOMER", "DOCTOR", "ADMIN")) {
            String token = authenticateAs(role);

            mockMvc.perform(get("/api/v1/manager/notices")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post("/api/v1/manager/notices")
                            .header("Authorization", "Bearer " + token)
                            .contentType(APPLICATION_JSON)
                            .content("{\"title\":\"Notice\",\"content\":\"Body\",\"published\":true}"))
                    .andExpect(status().isForbidden());
            mockMvc.perform(patch("/api/v1/manager/notices/11/publish")
                            .header("Authorization", "Bearer " + token)
                            .contentType(APPLICATION_JSON)
                            .content("{\"published\":true}"))
                    .andExpect(status().isForbidden());
            mockMvc.perform(delete("/api/v1/manager/notices/11")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/manager/feedback")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
            mockMvc.perform(patch("/api/v1/manager/feedback/31/approve")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
            mockMvc.perform(patch("/api/v1/manager/feedback/31/hide")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
            mockMvc.perform(delete("/api/v1/manager/feedback/31")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
        }

        verify(noticeService, never()).create(any(), anyLong(), any());
        verify(noticeService, never()).updatePublishStatus(anyLong(), anyBoolean(), anyLong(), any());
        verify(noticeService, never()).delete(anyLong(), anyLong(), any());
        verify(feedbackService, never()).approve(anyLong(), anyLong(), any());
        verify(feedbackService, never()).hide(anyLong(), anyLong(), any());
        verify(feedbackService, never()).delete(anyLong(), anyLong(), any());
    }

    @Test
    void managerNoticesAndFeedbackEndpointsReturnNoStoreAndExpectedStatuses() throws Exception {
        String managerToken = authenticateAs("MANAGER");

        when(noticeService.list(0, 20, null, null))
                .thenReturn(new PageResponse<ManagerNoticeResponse>(List.of(), 0, 20, 0, 0));
        when(feedbackService.list(0, 20, null, null))
                .thenReturn(new PageResponse<ManagerFeedbackResponse>(List.of(), 0, 20, 0, 0));

        mockMvc.perform(get("/api/v1/manager/notices")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")));

        mockMvc.perform(get("/api/v1/manager/feedback")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")));
    }

    private String authenticateAs(String role) {
        String token = "synthetic-" + role;
        String jti = "synthetic-" + role + "-jti";
        when(jwtService.validateToken(token)).thenReturn(new JWTClaimsSet.Builder()
                .subject("42")
                .jwtID(jti)
                .expirationTime(Date.from(Instant.parse("2099-01-01T00:00:00Z")))
                .claim("role", role)
                .build());
        when(revokedTokenService.isRevoked(jti)).thenReturn(false);
        when(userRepository.findAuthenticationViewById(42L))
                .thenReturn(Optional.of(new AuthenticatedUserView(role, AccountStatus.ACTIVE)));
        return token;
    }
}
