package com.medichannel.backend.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.medichannel.backend.config.SecurityConfig;
import com.medichannel.backend.dto.AdminAuditEventPageResponse;
import com.medichannel.backend.dto.AdminAuditEventResponse;
import com.medichannel.backend.dto.AdminSystemOverviewResponse;
import com.medichannel.backend.repository.UserRepository;
import com.medichannel.backend.service.AdminAuditQueryService;
import com.medichannel.backend.service.JwtService;
import com.medichannel.backend.service.RevokedTokenService;
import com.nimbusds.jwt.JWTClaimsSet;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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

/** AD-04: role matrix, read-only surface, validation and safe output of the ADMIN audit API. */
@WebMvcTest(controllers = AdminAuditController.class)
@Import(SecurityConfig.class)
class AdminAuditControllerSecurityTest {

    private static final String EVENTS = "/api/v1/admin/audit-events";
    private static final String OVERVIEW = "/api/v1/admin/system-overview";
    private static final Instant TOKEN_EXPIRES_AT = Instant.parse("2099-01-01T00:00:00Z");
    private static final String ANONYMOUS = "ANONYMOUS";
    private static final List<String> CALLERS = List.of(ANONYMOUS, "CUSTOMER", "DOCTOR", "MANAGER", "ADMIN");
    private static final OffsetDateTime OCCURRED_AT = OffsetDateTime.parse("2026-12-05T08:00:00Z");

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
    private AdminAuditQueryService adminAuditQueryService;

    @BeforeEach
    void stubServiceAndTokens() throws Exception {
        when(adminAuditQueryService.listEvents(anyInt(), anyInt(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new AdminAuditEventPageResponse(
                        List.of(new AdminAuditEventResponse(
                                "5", OCCURRED_AT, "1", "STAFF_PASSWORD_RESET", "USER", "10", "127.0.0.1")),
                        0, 20, 1, 1));
        when(adminAuditQueryService.overview())
                .thenReturn(new AdminSystemOverviewResponse(OCCURRED_AT, 4, 1, 1, 2));
        for (String role : CALLERS) {
            if (!ANONYMOUS.equals(role)) {
                stubToken(role);
            }
        }
    }

    static Stream<Arguments> readMatrix() {
        List<Arguments> cases = new ArrayList<>();
        for (String path : List.of(EVENTS, OVERVIEW)) {
            for (String caller : CALLERS) {
                int expected = switch (caller) {
                    case ANONYMOUS -> 401;
                    case "ADMIN" -> 200;
                    default -> 403;
                };
                cases.add(Arguments.of(caller, path, expected));
            }
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "{0} GET {1} -> {2}")
    @MethodSource("readMatrix")
    void onlyAdminCanReadAuditAndOverview(String caller, String path, int expected) throws Exception {
        mockMvc.perform(as(caller, request(HttpMethod.GET, path))).andExpect(status().is(expected));

        if (!"ADMIN".equals(caller)) {
            verifyServiceNeverCalled();
        }
    }

    static Stream<Arguments> writeAttempts() {
        List<Arguments> cases = new ArrayList<>();
        for (String method : List.of("POST", "PUT", "PATCH", "DELETE")) {
            for (String path : List.of(EVENTS, EVENTS + "/5", OVERVIEW)) {
                for (String caller : CALLERS) {
                    cases.add(Arguments.of(caller, method, path, ANONYMOUS.equals(caller) ? 401 : 403));
                }
            }
        }
        cases.add(Arguments.of("ADMIN", "GET", EVENTS + "/5", 403));
        return cases.stream();
    }

    @ParameterizedTest(name = "{0} {1} {2} -> {3}")
    @MethodSource("writeAttempts")
    void auditEventsCannotBeCreatedChangedOrDeleted(String caller, String method, String path, int expected)
            throws Exception {
        mockMvc.perform(as(caller, request(HttpMethod.valueOf(method), path)))
                .andExpect(status().is(expected));

        verifyServiceNeverCalled();
    }

    @Test
    void adminListReturnsOnlyOperationalMetadataWithNoStore() throws Exception {
        mockMvc.perform(as("ADMIN", request(HttpMethod.GET, EVENTS)))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.items[0].id").value("5"))
                .andExpect(jsonPath("$.items[0].actorId").value("1"))
                .andExpect(jsonPath("$.items[0].action").value("STAFF_PASSWORD_RESET"))
                .andExpect(jsonPath("$.items[0].targetType").value("USER"))
                .andExpect(jsonPath("$.items[0].targetId").value("10"))
                .andExpect(jsonPath("$.items[0].occurredAt").exists())
                .andExpect(jsonPath("$.items[0].ipAddress").value("127.0.0.1"))
                .andExpect(jsonPath("$.items[0].email").doesNotExist())
                .andExpect(jsonPath("$.items[0].payload").doesNotExist())
                .andExpect(jsonPath("$.items[0].length()").value(7));
    }

    @Test
    void filtersArePassedToTheService() throws Exception {
        mockMvc.perform(as("ADMIN", request(HttpMethod.GET, EVENTS
                        + "?page=2&size=50&action=ACCOUNT_DEACTIVATED&actorId=1&targetType=USER&targetId=10"
                        + "&from=2026-12-01T00:00:00Z&to=2026-12-05T00:00:00Z")))
                .andExpect(status().isOk());

        verify(adminAuditQueryService).listEvents(
                2, 50, "ACCOUNT_DEACTIVATED", 1L, "USER", 10L,
                OffsetDateTime.parse("2026-12-01T00:00:00Z"),
                OffsetDateTime.parse("2026-12-05T00:00:00Z"));
    }

    @Test
    void overviewReturnsCountsOnlyWithNoStore() throws Exception {
        mockMvc.perform(as("ADMIN", request(HttpMethod.GET, OVERVIEW)))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.auditEvents").value(4))
                .andExpect(jsonPath("$.accountsCreated").value(1))
                .andExpect(jsonPath("$.accountsDeactivated").value(1))
                .andExpect(jsonPath("$.passwordResets").value(2));
    }

    @Test
    void rejectedQueryGetsGenericMessageWithoutEchoingInput() throws Exception {
        when(adminAuditQueryService.listEvents(anyInt(), anyInt(), eq("<script>"), any(), any(), any(), any(), any()))
                .thenThrow(new AdminAuditQueryService.InvalidAuditQueryException());

        mockMvc.perform(as("ADMIN", request(HttpMethod.GET, EVENTS + "?action=<script>")))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().json("{\"error\":\"Invalid audit request\"}", true));
    }

    @ParameterizedTest
    @ValueSource(strings = {"?page=abc", "?actorId=x", "?from=yesterday", "?to=2026-13-40T00:00:00Z"})
    void malformedParametersAreRejected(String query) throws Exception {
        mockMvc.perform(as("ADMIN", request(HttpMethod.GET, EVENTS + query)))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("{\"error\":\"Invalid audit request\"}", true));

        verifyServiceNeverCalled();
    }

    @Test
    void unexpectedFailureReturnsGenericMessage() throws Exception {
        when(adminAuditQueryService.overview())
                .thenThrow(new IllegalStateException("relation audit_logs host db-01 detail"));

        mockMvc.perform(as("ADMIN", request(HttpMethod.GET, OVERVIEW)))
                .andExpect(status().isInternalServerError())
                .andExpect(content().json("{\"error\":\"Audit request failed\"}", true));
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
        verify(adminAuditQueryService, never())
                .listEvents(anyInt(), anyInt(), any(), any(), any(), any(), any(), any());
        verify(adminAuditQueryService, never()).overview();
    }
}
