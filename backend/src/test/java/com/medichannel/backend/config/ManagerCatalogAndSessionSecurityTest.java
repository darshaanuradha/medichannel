package com.medichannel.backend.config;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.medichannel.backend.controller.ManagerDoctorController;
import com.medichannel.backend.controller.ManagerRoomController;
import com.medichannel.backend.controller.ManagerSessionController;
import com.medichannel.backend.dto.CreateManagerDoctorRequest;
import com.medichannel.backend.dto.CreateManagerSessionRequest;
import com.medichannel.backend.dto.ManagerDoctorResponse;
import com.medichannel.backend.dto.ManagerRoomRequest;
import com.medichannel.backend.dto.ManagerRoomResponse;
import com.medichannel.backend.dto.ManagerSessionResponse;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.exception.InvalidRequestException;
import com.medichannel.backend.exception.ResourceConflictException;
import com.medichannel.backend.repository.AuthenticatedUserView;
import com.medichannel.backend.repository.UserRepository;
import com.medichannel.backend.service.JwtService;
import com.medichannel.backend.service.ManagerDoctorService;
import com.medichannel.backend.service.ManagerRoomService;
import com.medichannel.backend.service.ManagerSessionService;
import com.medichannel.backend.service.RevokedTokenService;
import com.nimbusds.jwt.JWTClaimsSet;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Date;
import java.util.List;
import java.util.Map;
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
    ManagerRoomController.class,
    ManagerDoctorController.class,
    ManagerSessionController.class
})
@Import(SecurityConfig.class)
class ManagerCatalogAndSessionSecurityTest {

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
    private ManagerRoomService roomService;

    @MockitoBean
    private ManagerDoctorService doctorService;

    @MockitoBean
    private ManagerSessionService sessionService;

    @Test
    void unauthenticatedRequestsAreRejectedWithUnauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/manager/rooms"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/manager/doctors"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/manager/sessions"))
                .andExpect(status().isUnauthorized());

        verify(roomService, never()).list(anyInt(), anyInt(), any(), any());
        verify(doctorService, never()).list(anyInt(), anyInt(), any(), any(), any());
        verify(sessionService, never()).list(anyInt(), anyInt(), any(), any(), any(), any());
    }

    @Test
    void nonManagerRolesReceiveForbiddenAcrossManagerCatalogAndSessionEndpoints() throws Exception {
        for (String role : List.of("CUSTOMER", "DOCTOR", "ADMIN")) {
            String token = authenticateAs(role);

            mockMvc.perform(get("/api/v1/manager/rooms")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post("/api/v1/manager/rooms")
                            .header("Authorization", "Bearer " + token)
                            .contentType(APPLICATION_JSON)
                            .content("{\"roomNumber\":\"R-101\",\"location\":\"Wing A\"}"))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/manager/doctors/eligible-users")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post("/api/v1/manager/doctors")
                            .header("Authorization", "Bearer " + token)
                            .contentType(APPLICATION_JSON)
                            .content("""
                                    {
                                      "userId": 10,
                                      "specialisationId": 2,
                                      "displayName": "Dr Test",
                                      "slmcNumber": "SLMC-100",
                                      "consultationFee": 2500.00
                                    }
                                    """))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/manager/sessions")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
            mockMvc.perform(patch("/api/v1/manager/sessions/5/cancel")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
        }

        verify(roomService, never()).create(any());
        verify(doctorService, never()).create(any());
        verify(sessionService, never()).cancelSession(anyLong(), any(), anyLong(), any());
    }

    @Test
    void managerRoomEndpointsSetNoStoreHeaderAndReturnConflictEnvelope() throws Exception {
        String managerToken = authenticateAs("MANAGER");

        when(roomService.list(0, 20, null, null))
                .thenReturn(new PageResponse<>(
                        List.of(new ManagerRoomResponse(1L, "R-101", "Ground Floor", true)),
                        0, 20, 1, 1));
        when(roomService.create(new ManagerRoomRequest("R-101", "Ground Floor", true)))
                .thenThrow(new ResourceConflictException(
                        "Room number already exists",
                        Map.of("roomNumber", "A room with this number already exists")));

        mockMvc.perform(get("/api/v1/manager/rooms")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(jsonPath("$.content[0].roomNumber").value("R-101"));

        mockMvc.perform(post("/api/v1/manager/rooms")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(APPLICATION_JSON)
                        .content("{\"roomNumber\":\"R-101\",\"location\":\"Ground Floor\",\"active\":true}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Room number already exists"))
                .andExpect(jsonPath("$.fieldErrors.roomNumber")
                        .value("A room with this number already exists"));
    }

    @Test
    void managerDoctorCreateValidatesInputAndPropagatesInactiveSpecialisationError() throws Exception {
        String managerToken = authenticateAs("MANAGER");

        mockMvc.perform(post("/api/v1/manager/doctors")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {
                                  "userId": 10,
                                  "specialisationId": 2,
                                  "displayName": " ",
                                  "slmcNumber": "SLMC-202",
                                  "consultationFee": 3000.00
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.displayName").exists());

        verify(doctorService, never()).create(any());

        when(doctorService.create(any(CreateManagerDoctorRequest.class)))
                .thenThrow(new InvalidRequestException(
                        "Selected specialisation is inactive",
                        Map.of("specialisationId", "Selected specialisation must be active")));

        mockMvc.perform(post("/api/v1/manager/doctors")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {
                                  "userId": 10,
                                  "specialisationId": 99,
                                  "displayName": "Dr Kavinda",
                                  "slmcNumber": "SLMC-202",
                                  "consultationFee": 3000.00
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Selected specialisation is inactive"))
                .andExpect(jsonPath("$.fieldErrors.specialisationId")
                        .value("Selected specialisation must be active"));

        when(doctorService.create(any(CreateManagerDoctorRequest.class)))
                .thenReturn(new ManagerDoctorResponse(
                        12L, 10L, 2L, "Cardiology", "Dr Kavinda", "SLMC-202",
                        "MBBS", new BigDecimal("3000.00"), null, true));

        mockMvc.perform(post("/api/v1/manager/doctors")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {
                                  "userId": 10,
                                  "specialisationId": 2,
                                  "displayName": "Dr Kavinda",
                                  "slmcNumber": "SLMC-202",
                                  "qualifications": "MBBS",
                                  "consultationFee": 3000.00
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(jsonPath("$.id").value(12))
                .andExpect(jsonPath("$.specialisationName").value("Cardiology"));
    }

    @Test
    void managerSessionLifecycleEndpointsSetNoStoreAndEnforceValidationAndConflicts() throws Exception {
        String managerToken = authenticateAs("MANAGER");
        ManagerSessionResponse sampleSession = new ManagerSessionResponse(
                55L,
                12L,
                "Dr Kavinda",
                "Cardiology",
                3L,
                "R-101",
                LocalDate.of(2026, 12, 15),
                LocalTime.of(9, 0),
                LocalTime.of(12, 0),
                "PHYSICAL",
                15,
                20,
                new BigDecimal("3500.00"),
                0L,
                "SCHEDULED",
                0,
                0);

        when(sessionService.create(any(CreateManagerSessionRequest.class), eq(42L), any()))
                .thenReturn(sampleSession);
        when(sessionService.delaySession(eq(55L), any(), eq(42L), any()))
                .thenReturn(new ManagerSessionResponse(
                        55L, 12L, "Dr Kavinda", "Cardiology", 3L, "R-101",
                        LocalDate.of(2026, 12, 15), LocalTime.of(9, 0), LocalTime.of(12, 0),
                        "PHYSICAL", 15, 20, new BigDecimal("3500.00"), 2L, "SCHEDULED", 20, 0));
        when(sessionService.cancelSession(eq(55L), isNull(), eq(42L), any()))
                .thenReturn(new ManagerSessionResponse(
                        55L, 12L, "Dr Kavinda", "Cardiology", 3L, "R-101",
                        LocalDate.of(2026, 12, 15), LocalTime.of(9, 0), LocalTime.of(12, 0),
                        "PHYSICAL", 15, 20, new BigDecimal("3500.00"), 0L, "CANCELLED", 20, 0));

        mockMvc.perform(post("/api/v1/manager/sessions")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {
                                  "doctorId": 12,
                                  "roomId": 3,
                                  "sessionDate": "2026-12-15",
                                  "startTime": "09:00:00",
                                  "endTime": "12:00:00",
                                  "sessionType": "PHYSICAL",
                                  "minutesPerPatient": 15,
                                  "maxPatients": 20,
                                  "fee": 3500.00
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(jsonPath("$.id").value(55))
                .andExpect(jsonPath("$.status").value("SCHEDULED"));

        mockMvc.perform(patch("/api/v1/manager/sessions/55/delay")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(APPLICATION_JSON)
                        .content("{\"delayMinutes\":20,\"delayReason\":\"Traffic\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(jsonPath("$.delayMinutes").value(20));

        mockMvc.perform(patch("/api/v1/manager/sessions/55/cancel")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.bookedCount").value(0));

        when(sessionService.update(eq(55L), any(), eq(42L), any()))
                .thenThrow(new ResourceConflictException(
                        "Doctor already has an overlapping session at this date and time",
                        Map.of("doctorId", "Doctor has an overlapping session in this time slot")));

        mockMvc.perform(put("/api/v1/manager/sessions/55")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {
                                  "doctorId": 12,
                                  "roomId": 3,
                                  "sessionDate": "2026-12-15",
                                  "startTime": "09:00:00",
                                  "endTime": "12:00:00",
                                  "sessionType": "PHYSICAL",
                                  "minutesPerPatient": 15,
                                  "maxPatients": 20,
                                  "fee": 3500.00
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.fieldErrors.doctorId").exists());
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
