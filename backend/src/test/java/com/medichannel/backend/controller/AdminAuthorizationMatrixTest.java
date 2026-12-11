package com.medichannel.backend.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.medichannel.backend.config.SecurityConfig;
import com.medichannel.backend.repository.UserRepository;
import com.medichannel.backend.dto.AdminAccountPageResponse;
import com.medichannel.backend.dto.AdminAccountResponse;
import com.medichannel.backend.dto.AdminPasswordResetResponse;
import com.medichannel.backend.service.AdminAccountService;
import com.medichannel.backend.service.StaffPasswordService;
import java.time.OffsetDateTime;
import com.medichannel.backend.service.JwtService;
import com.medichannel.backend.service.RevokedTokenService;
import com.nimbusds.jwt.JWTClaimsSet;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * AD-06 role matrix: every ADMIN account operation against every caller type, plus
 * clinical-path denial for ADMIN. Clinical controllers do not exist yet, so the clinical
 * cases guard the deny-by-default rule: they must keep failing for ADMIN once those
 * modules add their own security rules.
 */
@WebMvcTest(controllers = AdminAccountController.class)
@Import(SecurityConfig.class)
class AdminAuthorizationMatrixTest {

    private static final String URL = "/api/v1/admin/accounts";
    private static final Instant TOKEN_EXPIRES_AT = Instant.parse("2099-01-01T00:00:00Z");
    private static final String ANONYMOUS = "ANONYMOUS";
    private static final List<String> CALLERS = List.of(ANONYMOUS, "CUSTOMER", "DOCTOR", "MANAGER", "ADMIN");
    private static final String CREATE_BODY = """
            {"email":"synthetic.matrix@example.invalid","password":"Synthetic-Staff-Password1","role":"DOCTOR"}
            """;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private RevokedTokenService revokedTokenService;

    @MockitoBean
    private AdminAccountService adminAccountService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private StaffPasswordService staffPasswordService;

    @BeforeEach
    void stubAdminServiceAndTokens() throws Exception {
        when(adminAccountService.listAccounts(anyInt(), anyInt(), any(), any()))
                .thenReturn(new AdminAccountPageResponse(List.of(), 0, 20, 0, 0));
        when(adminAccountService.createStaffAccount(any(), anyString(), anyString(), anyString()))
                .thenReturn(new AdminAccountResponse("101", "DOCTOR", true));
        when(adminAccountService.setAccountActive(any(), anyLong(), anyBoolean()))
                .thenReturn(new AdminAccountResponse("10", "DOCTOR", true));
        when(staffPasswordService.resetStaffPassword(any(), anyLong()))
                .thenReturn(new AdminPasswordResetResponse(
                        "10", "DOCTOR", "Synthetic-Temp-1!", OffsetDateTime.parse("2099-01-01T00:00:00Z")));
        for (String role : CALLERS) {
            if (!ANONYMOUS.equals(role)) {
                stubToken(role);
            }
        }
    }

    // ---- Account operations: every operation x every caller ----

    static Stream<Arguments> accountOperationMatrix() {
        List<Arguments> cases = new ArrayList<>();
        Object[][] operations = {
            {"GET", URL, 200},
            {"POST", URL, 201},
            {"POST", URL + "/10/activate", 200},
            {"POST", URL + "/10/deactivate", 200},
            {"POST", URL + "/10/reset-password", 200},
        };
        for (Object[] operation : operations) {
            for (String caller : CALLERS) {
                int expected = switch (caller) {
                    case ANONYMOUS -> 401;
                    case "ADMIN" -> (int) operation[2];
                    default -> 403;
                };
                cases.add(Arguments.of(caller, operation[0], operation[1], expected));
            }
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "{0} {1} {2} -> {3}")
    @MethodSource("accountOperationMatrix")
    void accountOperationRoleMatrix(String caller, String method, String path, int expected) throws Exception {
        MockHttpServletRequestBuilder builder = as(caller, request(HttpMethod.valueOf(method), path));
        if (path.equals(URL) && method.equals("POST")) {
            builder.contentType(APPLICATION_JSON).content(CREATE_BODY);
        }

        mockMvc.perform(builder).andExpect(status().is(expected));

        if (!"ADMIN".equals(caller)) {
            verifyServiceNeverCalled();
        }
    }

    // ---- Methods and paths outside the approved account API stay denied ----

    static Stream<Arguments> unlistedAdminRequests() {
        List<Arguments> cases = new ArrayList<>();
        String[][] requests = {
            {"PUT", URL},
            {"PATCH", URL},
            {"DELETE", URL},
            {"GET", URL + "/10"},
            {"PUT", URL + "/10"},
            {"PATCH", URL + "/10"},
            {"DELETE", URL + "/10"},
            {"GET", URL + "/10/activate"},
            {"GET", URL + "/10/deactivate"},
            {"GET", URL + "/10/reset-password"},
            {"PUT", URL + "/10/reset-password"},
            {"POST", URL + "/10/role"},
            {"POST", URL + "/10/password"},
            {"POST", URL + "/10/activate/extra"},
            {"GET", "/api/v1/admin"},
            {"GET", "/api/v1/admin/audit"},
            {"GET", "/api/v1/admin/users"},
        };
        for (String[] r : requests) {
            for (String caller : CALLERS) {
                cases.add(Arguments.of(caller, r[0], r[1], ANONYMOUS.equals(caller) ? 401 : 403));
            }
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "{0} {1} {2} -> {3}")
    @MethodSource("unlistedAdminRequests")
    void unlistedAdminMethodsAndPathsAreDenied(String caller, String method, String path, int expected)
            throws Exception {
        mockMvc.perform(as(caller, request(HttpMethod.valueOf(method), path)))
                .andExpect(status().is(expected));

        verifyServiceNeverCalled();
    }

    // ---- ADMIN must never reach clinical data ----

    @ParameterizedTest(name = "ADMIN {0} {1} -> 403")
    @MethodSource("clinicalRequests")
    void adminIsRefusedOnClinicalEndpoints(String method, String path) throws Exception {
        mockMvc.perform(as("ADMIN", request(HttpMethod.valueOf(method), path)))
                .andExpect(status().isForbidden());
    }

    static Stream<Arguments> clinicalRequests() {
        return Stream.of(
                Arguments.of("GET", "/api/v1/appointments"),
                Arguments.of("GET", "/api/v1/appointments/me"),
                Arguments.of("GET", "/api/v1/appointments/1"),
                Arguments.of("GET", "/api/v1/appointments/1/reason"),
                Arguments.of("GET", "/api/v1/consultations/1"),
                Arguments.of("GET", "/api/v1/consultations/1/notes"),
                Arguments.of("GET", "/api/v1/clinical-notes"),
                Arguments.of("GET", "/api/v1/clinical-notes/1"),
                Arguments.of("GET", "/api/v1/prescriptions"),
                Arguments.of("GET", "/api/v1/prescriptions/1"),
                Arguments.of("GET", "/api/v1/chat/1/messages"),
                Arguments.of("GET", "/api/v1/chats/1/messages"),
                Arguments.of("GET", "/api/v1/customers/me/profile"),
                Arguments.of("GET", "/api/v1/customers/me/dashboard"),
                Arguments.of("GET", "/api/v1/appointments/1/consultation"),
                Arguments.of("GET", "/api/v1/appointments/1/messages"),
                Arguments.of("GET", "/api/v1/appointments/1/feedback"),
                Arguments.of("POST", "/api/v1/appointments"),
                Arguments.of("POST", "/api/v1/prescriptions"),
                Arguments.of("POST", "/api/v1/clinical-notes"),
                Arguments.of("GET", "/api/v1/doctor/sessions/1/appointments/1/consultation"),
                Arguments.of("GET", "/api/v1/doctor/sessions/1/appointments/1/messages"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/admin/accounts/1/clinical-notes", "/api/v1/admin/accounts/1/prescriptions",
        "/api/v1/admin/accounts/1/appointments", "/api/v1/admin/accounts/1/chat"})
    void adminCannotReachClinicalDataThroughAccountPaths(String path) throws Exception {
        mockMvc.perform(as("ADMIN", request(HttpMethod.GET, path))).andExpect(status().isForbidden());

        verifyServiceNeverCalled();
    }

    private MockHttpServletRequestBuilder as(String caller, MockHttpServletRequestBuilder builder) {
        return ANONYMOUS.equals(caller) ? builder : builder.header("Authorization", "Bearer synthetic-" + caller);
    }

    private void stubToken(String role) throws Exception {
        when(jwtService.validateToken("synthetic-" + role)).thenReturn(new JWTClaimsSet.Builder()
                .subject(String.valueOf(TestCallers.userIdFor(role)))
                .jwtID("synthetic-jti-" + role)
                .expirationTime(Date.from(TOKEN_EXPIRES_AT))
                .claim("role", role)
                .build());
        when(revokedTokenService.isRevoked("synthetic-jti-" + role)).thenReturn(false);
        TestCallers.stubActiveUser(userRepository, role);
    }

    private void verifyServiceNeverCalled() {
        verify(adminAccountService, never()).listAccounts(anyInt(), anyInt(), any(), any());
        verify(adminAccountService, never()).createStaffAccount(any(), any(), any(), any());
        verify(adminAccountService, never()).setAccountActive(any(), any(), anyBoolean());
        verify(staffPasswordService, never()).resetStaffPassword(any(), any());
    }
}
