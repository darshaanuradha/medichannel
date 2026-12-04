package com.medichannel.backend.config;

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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.medichannel.backend.controller.AppointmentController;
import com.medichannel.backend.controller.DoctorAppointmentController;
import com.medichannel.backend.controller.SessionController;
import com.medichannel.backend.dto.AppointmentResponse;
import com.medichannel.backend.dto.BookAppointmentRequest;
import com.medichannel.backend.dto.DoctorAppointmentQueueItem;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.dto.SessionDiscoveryResponse;
import com.medichannel.backend.dto.UpdateAppointmentStatusRequest;
import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.repository.AuthenticatedUserView;
import com.medichannel.backend.repository.UserRepository;
import com.medichannel.backend.service.AppointmentService;
import com.medichannel.backend.service.DoctorAppointmentService;
import com.medichannel.backend.service.JwtService;
import com.medichannel.backend.service.RevokedTokenService;
import com.medichannel.backend.service.SessionDiscoveryService;
import com.nimbusds.jwt.JWTClaimsSet;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest({
    SessionController.class,
    AppointmentController.class,
    DoctorAppointmentController.class
})
@Import(SecurityConfig.class)
class BookingApiSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private RevokedTokenService revokedTokenService;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private AppointmentService appointmentService;

    @MockitoBean
    private DoctorAppointmentService doctorAppointmentService;

    @MockitoBean
    private SessionDiscoveryService sessionDiscoveryService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @Test
    void sessionDiscoveryIsPublic() throws Exception {
        when(sessionDiscoveryService.findBookableSessions(null, null, null, null, 0, 20))
                .thenReturn(new PageResponse<>(List.<SessionDiscoveryResponse>of(), 0, 20, 0, 0));

        mockMvc.perform(get("/api/v1/sessions"))
                .andExpect(status().isOk());

        verify(sessionDiscoveryService).findBookableSessions(null, null, null, null, 0, 20);
    }

    @Test
    void anonymousCustomersCannotBook() throws Exception {
        mockMvc.perform(post("/api/v1/appointments")
                        .contentType(APPLICATION_JSON)
                        .content("{\"sessionId\":73}"))
                .andExpect(status().isUnauthorized());

        verify(appointmentService, never()).book(any(), any());
    }

    @Test
    void invalidBookingRequestIsRejectedBeforeServiceInvocation() throws Exception {
        String customerToken = authenticateAs("CUSTOMER");

        mockMvc.perform(post("/api/v1/appointments")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(APPLICATION_JSON)
                        .content("{\"sessionId\":0}"))
                .andExpect(status().isBadRequest());

        verify(appointmentService, never()).book(any(), any());
    }

    @Test
    void onlyCustomerRoleCanBookAndPrincipalIdIsPassedToService() throws Exception {
        String customerToken = authenticateAs("CUSTOMER");
        when(appointmentService.book(42L, new BookAppointmentRequest(73L)))
                .thenReturn(new AppointmentResponse(
                        101L,
                        73L,
                        "d9ca8266-b927-4e50-a1c4-badb1aeb2792",
                        1,
                        "BOOKED",
                        "pending",
                        null,
                        null,
                        null,
                        null,
                        null,
                        "ONLINE",
                        "OPEN",
                        null,
                        91L,
                        "Dr Example",
                        "General Medicine",
                        null,
                        null,
                        null));

        mockMvc.perform(post("/api/v1/appointments")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(APPLICATION_JSON)
                        .content("{\"sessionId\":73}"))
                .andExpect(status().isCreated());

        verify(appointmentService).book(42L, new BookAppointmentRequest(73L));

        String doctorToken = authenticateAs("DOCTOR");
        mockMvc.perform(post("/api/v1/appointments")
                        .header("Authorization", "Bearer " + doctorToken)
                        .contentType(APPLICATION_JSON)
                        .content("{\"sessionId\":73}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void customerHistoryUsesPrincipalIdRatherThanAClientSuppliedPatientId() throws Exception {
        String token = authenticateAs("CUSTOMER");
        when(appointmentService.findMyAppointments(42L, 0, 20))
                .thenReturn(new PageResponse<>(List.of(), 0, 20, 0, 0));

        mockMvc.perform(get("/api/v1/appointments/me")
                        .header("Authorization", "Bearer " + token)
                        .param("patientId", "999"))
                .andExpect(status().isOk());

        verify(appointmentService).findMyAppointments(42L, 0, 20);
    }

    @Test
    void nonCustomersCannotReadCustomerAppointmentHistory() throws Exception {
        String token = authenticateAs("MANAGER");

        mockMvc.perform(get("/api/v1/appointments/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());

        verify(appointmentService, never())
                .findMyAppointments(anyLong(), anyInt(), anyInt());
    }

    @Test
    void onlyCustomerCanCancelAndPrincipalIsPassedToService() throws Exception {
        String customerToken = authenticateAs("CUSTOMER");

        mockMvc.perform(post("/api/v1/appointments/101/cancel")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isNoContent());

        verify(appointmentService).cancel(42L, 101L);

        String doctorToken = authenticateAs("DOCTOR");
        mockMvc.perform(post("/api/v1/appointments/101/cancel")
                        .header("Authorization", "Bearer " + doctorToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void onlyDoctorCanReadOwnAppointmentQueue() throws Exception {
        String doctorToken = authenticateAs("DOCTOR");
        when(doctorAppointmentService.findSessionQueue(42L, 73L, 0, 20))
                .thenReturn(new PageResponse<>(
                        List.<DoctorAppointmentQueueItem>of(), 0, 20, 0, 0));

        mockMvc.perform(get("/api/v1/doctor/sessions/73/appointments")
                        .header("Authorization", "Bearer " + doctorToken))
                .andExpect(status().isOk());

        verify(doctorAppointmentService).findSessionQueue(42L, 73L, 0, 20);

        String customerToken = authenticateAs("CUSTOMER");
        mockMvc.perform(get("/api/v1/doctor/sessions/73/appointments")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void onlyDoctorCanUpdateAppointmentStatus() throws Exception {
        String doctorToken = authenticateAs("DOCTOR");

        mockMvc.perform(patch("/api/v1/doctor/appointments/101/status")
                        .header("Authorization", "Bearer " + doctorToken)
                        .contentType(APPLICATION_JSON)
                        .content("{\"status\":\"IN_CONSULTATION\"}"))
                .andExpect(status().isNoContent());

        verify(doctorAppointmentService).updateAppointmentStatus(
                42L, 101L, new UpdateAppointmentStatusRequest("IN_CONSULTATION"));

        String managerToken = authenticateAs("MANAGER");
        mockMvc.perform(patch("/api/v1/doctor/appointments/101/status")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(APPLICATION_JSON)
                        .content("{\"status\":\"IN_CONSULTATION\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void statusRequestRejectsStatesNotAvailableAsDoctorActions() throws Exception {
        String doctorToken = authenticateAs("DOCTOR");

        mockMvc.perform(patch("/api/v1/doctor/appointments/101/status")
                        .header("Authorization", "Bearer " + doctorToken)
                        .contentType(APPLICATION_JSON)
                        .content("{\"status\":\"ARRIVED\"}"))
                .andExpect(status().isBadRequest());

        verify(doctorAppointmentService, never())
                .updateAppointmentStatus(anyLong(), anyLong(), any());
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
