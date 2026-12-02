package com.medichannel.backend.controller;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.medichannel.backend.config.SecurityConfig;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.service.DoctorConsultationService;
import com.medichannel.backend.service.DoctorQueueService;
import com.medichannel.backend.service.DoctorScheduleService;
import com.medichannel.backend.service.JwtService;
import com.medichannel.backend.service.RevokedTokenService;
import com.nimbusds.jwt.JWTClaimsSet;
import java.time.Instant;
import java.util.Date;
import java.util.List;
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

    @Test
    void sessionListRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/doctor/sessions"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void sessionListRejectsNonDoctorRoles() throws Exception {
        String token = "synthetic-CUSTOMER";
        when(jwtService.validateToken(token)).thenReturn(claims("CUSTOMER"));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);

        mockMvc.perform(get("/api/v1/doctor/sessions")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    void sessionListAllowsDoctorRole() throws Exception {
        String token = "synthetic-DOCTOR";
        when(jwtService.validateToken(token)).thenReturn(claims("DOCTOR"));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);
        when(doctorScheduleService.listSessions(anyLong(), anyInt(), anyInt()))
                .thenReturn(new PageResponse<>(List.of(), 0, 20, 0, 0));

        mockMvc.perform(get("/api/v1/doctor/sessions")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    void nonNumericSessionIdReturnsGenericBadRequest() throws Exception {
        String token = "synthetic-DOCTOR";
        when(jwtService.validateToken(token)).thenReturn(claims("DOCTOR"));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);

        mockMvc.perform(get("/api/v1/doctor/sessions/not-a-number/appointments")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Invalid request parameter"));
    }

    @Test
    void queueActionsAreForDoctorsOnly() throws Exception {
        for (String role : List.of("CUSTOMER", "MANAGER", "ADMIN")) {
            String token = "synthetic-" + role;
            when(jwtService.validateToken(token)).thenReturn(claims(role));
            when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);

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
            when(jwtService.validateToken(token)).thenReturn(claims(role));
            when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);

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
        when(jwtService.validateToken(token)).thenReturn(claims("DOCTOR"));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);

        mockMvc.perform(post("/api/v1/doctor/sessions/7/call-next")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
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
