package com.medichannel.backend.config;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.medichannel.backend.controller.ManagerReceptionController;
import com.medichannel.backend.controller.ManagerReportController;
import com.medichannel.backend.dto.ManagerDailyRevenueReportResponse;
import com.medichannel.backend.dto.ManagerDoctorLoadReportResponse;
import com.medichannel.backend.dto.ManagerOperationalSummaryReportResponse;
import com.medichannel.backend.dto.ManagerReceptionAppointmentResponse;
import com.medichannel.backend.dto.NoShowRateSummary;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.dto.SessionModeSplitSummary;
import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.repository.AuthenticatedUserView;
import com.medichannel.backend.repository.UserRepository;
import com.medichannel.backend.service.JwtService;
import com.medichannel.backend.service.ManagerReceptionService;
import com.medichannel.backend.service.ManagerReportService;
import com.medichannel.backend.service.RevokedTokenService;
import com.nimbusds.jwt.JWTClaimsSet;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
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
    ManagerReceptionController.class,
    ManagerReportController.class
})
@Import(SecurityConfig.class)
class ManagerReceptionAndReportSecurityTest {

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
    private ManagerReceptionService receptionService;

    @MockitoBean
    private ManagerReportService reportService;

    @Test
    void unauthenticatedRequestsAreRejectedWithUnauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/manager/appointments"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/manager/reports/daily-revenue"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/manager/reports/doctor-load"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/manager/reports/operational-summary"))
                .andExpect(status().isUnauthorized());

        verify(receptionService, never()).list(anyInt(), anyInt(), any(), any(), any(), any());
        verify(reportService, never()).getDailyRevenue(any(), any());
        verify(reportService, never()).getDoctorLoad(any(), any(), any());
        verify(reportService, never()).getOperationalSummary(any(), any());
    }

    @Test
    void nonManagerRolesReceiveForbiddenOnReceptionAndReportEndpoints() throws Exception {
        for (String role : List.of("CUSTOMER", "DOCTOR", "ADMIN")) {
            String token = authenticateAs(role);

            mockMvc.perform(get("/api/v1/manager/appointments")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
            mockMvc.perform(patch("/api/v1/manager/appointments/201/arrive")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post("/api/v1/manager/appointments/201/payment")
                            .header("Authorization", "Bearer " + token)
                            .contentType(APPLICATION_JSON)
                            .content("{\"amount\":3500.00,\"paymentMethod\":\"CASH\"}"))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post("/api/v1/manager/appointments/walk-in")
                            .header("Authorization", "Bearer " + token)
                            .contentType(APPLICATION_JSON)
                            .content("{\"sessionId\":55,\"patientUserId\":401}"))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/manager/reports/daily-revenue")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/manager/reports/doctor-load")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/manager/reports/operational-summary")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
        }

        verify(receptionService, never()).markArrived(anyLong(), anyLong(), any());
        verify(receptionService, never()).recordPayment(anyLong(), any(), anyLong(), any());
        verify(receptionService, never()).createWalkIn(any(), anyLong(), any());
        verify(reportService, never()).getDailyRevenue(any(), any());
        verify(reportService, never()).getDoctorLoad(any(), any(), any());
        verify(reportService, never()).getOperationalSummary(any(), any());
    }

    @Test
    void managerEndpointsReturnNoStoreAndValidateInputs() throws Exception {
        String managerToken = authenticateAs("MANAGER");

        when(receptionService.list(0, 20, null, null, null, null))
                .thenReturn(new PageResponse<ManagerReceptionAppointmentResponse>(List.of(), 0, 20, 0, 0));
        when(reportService.getDailyRevenue(null, null))
                .thenReturn(new ManagerDailyRevenueReportResponse(
                        LocalDate.of(2026, 12, 5),
                        LocalDate.of(2026, 12, 11),
                        0L,
                        BigDecimal.ZERO.setScale(2),
                        BigDecimal.ZERO.setScale(2),
                        BigDecimal.ZERO.setScale(2),
                        List.of()));
        when(reportService.getDoctorLoad(null, null, null))
                .thenReturn(new ManagerDoctorLoadReportResponse(
                        LocalDate.of(2026, 12, 5),
                        LocalDate.of(2026, 12, 11),
                        List.of()));
        when(reportService.getOperationalSummary(null, null))
                .thenReturn(new ManagerOperationalSummaryReportResponse(
                        LocalDate.of(2026, 12, 5),
                        LocalDate.of(2026, 12, 11),
                        List.of(),
                        new SessionModeSplitSummary(
                                0L, 0L, 0L, 0L,
                                BigDecimal.ZERO.setScale(2), BigDecimal.ZERO.setScale(2),
                                BigDecimal.ZERO.setScale(2), BigDecimal.ZERO.setScale(2)),
                        new NoShowRateSummary(0L, 0L, BigDecimal.ZERO.setScale(2)),
                        List.of(),
                        List.of()));

        mockMvc.perform(get("/api/v1/manager/appointments")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")));

        mockMvc.perform(post("/api/v1/manager/appointments/201/payment")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(APPLICATION_JSON)
                        .content("{\"amount\":3500.00,\"paymentMethod\":\"BITCOIN\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.paymentMethod").exists());

        mockMvc.perform(get("/api/v1/manager/reports/daily-revenue")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")));

        mockMvc.perform(get("/api/v1/manager/reports/doctor-load")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")));

        mockMvc.perform(get("/api/v1/manager/reports/operational-summary")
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
