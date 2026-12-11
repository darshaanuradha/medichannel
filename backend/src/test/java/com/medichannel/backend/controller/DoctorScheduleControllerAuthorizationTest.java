package com.medichannel.backend.controller;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.medichannel.backend.config.SecurityConfig;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.repository.AuthenticatedUserView;
import com.medichannel.backend.repository.UserRepository;
import com.medichannel.backend.service.DoctorConsultationService;
import com.medichannel.backend.service.DoctorQueueService;
import com.medichannel.backend.service.DoctorScheduleService;
import com.medichannel.backend.service.JwtService;
import com.medichannel.backend.service.RevokedTokenService;
import com.nimbusds.jwt.JWTClaimsSet;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.jdbc.core.JdbcTemplate;

@WebMvcTest(controllers = {
        DoctorScheduleController.class,
        DoctorQueueController.class,
        DoctorConsultationController.class})
@Import(SecurityConfig.class)
class DoctorScheduleControllerAuthorizationTest {

    private static final Instant TOKEN_EXPIRES_AT = Instant.parse("2099-01-01T00:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private RevokedTokenService revokedTokenService;

    @MockitoBean
    private DoctorScheduleService doctorScheduleService;

    @MockitoBean
    private DoctorQueueService doctorQueueService;

    @MockitoBean
    private DoctorConsultationService doctorConsultationService;

    @MockitoBean
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @MockitoBean
    private UserRepository userRepository;

    @Test
    void sessionListRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/doctor/sessions"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void sessionListRejectsNonDoctorRoles() throws Exception {
        String token = "synthetic-CUSTOMER";
        stubActiveUser(token, "CUSTOMER");

        mockMvc.perform(get("/api/v1/doctor/sessions")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    void sessionListAllowsDoctorRole() throws Exception {
        String token = "synthetic-DOCTOR";
        stubActiveUser(token, "DOCTOR");
        when(doctorScheduleService.listSessions(anyLong(), anyInt(), anyInt()))
                .thenReturn(new PageResponse<>(List.of(), 0, 20, 0, 0));

        mockMvc.perform(get("/api/v1/doctor/sessions")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    void nonNumericSessionIdReturnsGenericBadRequest() throws Exception {
        String token = "synthetic-DOCTOR";
        stubActiveUser(token, "DOCTOR");

        mockMvc.perform(get("/api/v1/doctor/sessions/not-a-number/appointments")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Invalid request parameters"));
    }

    @Test
    void queueActionsAreForDoctorsOnly() throws Exception {
        for (String role : List.of("CUSTOMER", "MANAGER", "ADMIN")) {
            String token = "synthetic-" + role;
            stubActiveUser(token, role);

            mockMvc.perform(post("/api/v1/doctor/sessions/7/call-next")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post("/api/v1/doctor/sessions/7/appointments/9/complete")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void consultationNotesAndChatAreNotReadableByManagerOrAdmin() throws Exception {
        for (String role : List.of("MANAGER", "ADMIN")) {
            String token = "synthetic-" + role;
            stubActiveUser(token, role);

            mockMvc.perform(get("/api/v1/doctor/sessions/7/appointments/9/consultation")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/doctor/sessions/7/appointments/9/messages")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void queueActionAllowsDoctorRole() throws Exception {
        String token = "synthetic-DOCTOR";
        stubActiveUser(token, "DOCTOR");

        mockMvc.perform(post("/api/v1/doctor/sessions/7/call-next")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    void consultationResponsesIncludeNoStoreCacheControl() throws Exception {
        String token = "synthetic-DOCTOR";
        stubActiveUser(token, "DOCTOR");
        when(doctorConsultationService.noteHistory(42L, 7L, 9L)).thenReturn(List.of());
        when(doctorConsultationService.chatHistory(42L, 7L, 9L)).thenReturn(List.of());

        mockMvc.perform(get("/api/v1/doctor/sessions/7/appointments/9/consultation/history")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"));

        mockMvc.perform(get("/api/v1/doctor/sessions/7/appointments/9/messages")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"));
    }

    private void stubActiveUser(String token, String role) throws Exception {
        when(jwtService.validateToken(token)).thenReturn(claims(role));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);
        when(userRepository.findAuthenticationViewById(42L))
                .thenReturn(Optional.of(new AuthenticatedUserView(role, AccountStatus.ACTIVE)));
    }

    private static JWTClaimsSet claims(String role) {
        return new JWTClaimsSet.Builder()
                .subject("42")
                .jwtID("synthetic-jti")
                .expirationTime(Date.from(TOKEN_EXPIRES_AT))
                .claim("role", role)
                .build();
    }
}
