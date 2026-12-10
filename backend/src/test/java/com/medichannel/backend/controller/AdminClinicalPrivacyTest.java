package com.medichannel.backend.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.medichannel.backend.config.SecurityConfig;
import com.medichannel.backend.dto.AdminAccountPageResponse;
import com.medichannel.backend.dto.AdminAccountResponse;
import com.medichannel.backend.dto.AdminAuditEventPageResponse;
import com.medichannel.backend.dto.AdminAuditEventResponse;
import com.medichannel.backend.dto.AdminPasswordResetResponse;
import com.medichannel.backend.dto.AdminSystemOverviewResponse;
import com.medichannel.backend.repository.UserRepository;
import com.medichannel.backend.service.DoctorConsultationService;
import com.medichannel.backend.service.DoctorQueueService;
import com.medichannel.backend.service.DoctorScheduleService;
import com.medichannel.backend.service.JwtService;
import com.medichannel.backend.service.RevokedTokenService;
import com.nimbusds.jwt.JWTClaimsSet;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.time.Instant;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.http.HttpMethod;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

/**
 * AD-06 privacy: ADMIN cannot reach clinical data.
 *
 * <p>Endpoints are discovered from every {@code @RestController}, so an endpoint added later by
 * another module is checked without editing this test. If one is meant to be open to ADMIN, add
 * it to {@link #ADMIN_ALLOWED} only after confirming that it returns no clinical data.
 */
@WebMvcTest(controllers = {
        DoctorScheduleController.class,
        DoctorQueueController.class,
        DoctorConsultationController.class})
@Import(SecurityConfig.class)
class AdminClinicalPrivacyTest {

    private static final Instant TOKEN_EXPIRES_AT = Instant.parse("2099-01-01T00:00:00Z");
    private static final String BASE_PACKAGE = "com.medichannel.backend";
    private static final String CONSULTATION =
            "/api/v1/doctor/sessions/{sessionId}/appointments/{appointmentId}";

    /** Non-clinical endpoints an ADMIN may call. */
    private static final Set<String> ADMIN_ALLOWED = Set.of(
            "POST /api/v1/auth/login",
            "POST /api/v1/auth/register",
            "POST /api/v1/auth/activate-staff",
            "POST /api/v1/auth/first-login-password",
            "GET /api/v1/auth/me",
            "POST /api/v1/auth/logout",
            "GET /api/v1/health",
            "GET /api/v1/db-health",
            "GET /api/v1/crud-tests",
            "POST /api/v1/crud-tests",
            "GET /api/v1/crud-tests/{id}",
            "PUT /api/v1/crud-tests/{id}",
            "DELETE /api/v1/crud-tests/{id}",
            "GET /api/v1/admin/accounts",
            "POST /api/v1/admin/accounts",
            "POST /api/v1/admin/accounts/{userId}/activate",
            "POST /api/v1/admin/accounts/{userId}/deactivate",
            "POST /api/v1/admin/accounts/{userId}/reset-password",
            "GET /api/v1/admin/staff-accounts",
            "POST /api/v1/admin/staff-accounts",
            "POST /api/v1/admin/staff-accounts/{id}/activation-code",
            "GET /api/v1/admin/audit-events",
            "GET /api/v1/admin/system-overview");

    /** Known clinical endpoints: guards against the discovery silently finding nothing. */
    private static final Set<String> KNOWN_CLINICAL = Set.of(
            "GET /api/v1/doctor/sessions",
            "GET /api/v1/doctor/sessions/{sessionId}/appointments",
            "GET " + CONSULTATION + "/consultation",
            "PUT " + CONSULTATION + "/consultation",
            "GET " + CONSULTATION + "/consultation/history",
            "GET " + CONSULTATION + "/messages",
            "POST " + CONSULTATION + "/messages");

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
    private DoctorScheduleService doctorScheduleService;

    @MockitoBean
    private DoctorQueueService doctorQueueService;

    @MockitoBean
    private DoctorConsultationService doctorConsultationService;

    // ---- Discovery ----

    @Test
    void discoveryFindsTheKnownClinicalEndpoints() {
        Set<String> missing = new TreeSet<>(KNOWN_CLINICAL);
        missing.removeAll(restrictedEndpoints().toList());

        assertEquals(Set.of(), missing);
    }

    // ---- Every endpoint outside the allow-list refuses ADMIN ----

    @ParameterizedTest(name = "ADMIN {0} -> 403")
    @MethodSource("restrictedEndpoints")
    void adminIsRefusedOnEveryRestrictedEndpoint(String endpoint) throws Exception {
        mockMvc.perform(call(endpoint).header("Authorization", bearer("ADMIN")))
                .andExpect(status().isForbidden())
                .andExpect(content().string(""));

        verifyNoInteractions(doctorScheduleService, doctorQueueService, doctorConsultationService);
    }

    @ParameterizedTest(name = "{0} {1} -> {2}")
    @MethodSource("otherCallersOnDoctorEndpoints")
    void otherNonDoctorCallersAreRefusedOnDoctorEndpoints(String caller, String endpoint, int expected)
            throws Exception {
        MockHttpServletRequestBuilder call = call(endpoint);
        if (!"ANONYMOUS".equals(caller)) {
            call.header("Authorization", bearer(caller));
        }

        mockMvc.perform(call).andExpect(status().is(expected));

        verifyNoInteractions(doctorScheduleService, doctorQueueService, doctorConsultationService);
    }

    /** Positive control: the same requests get past security for a DOCTOR, so 403 is about role. */
    @ParameterizedTest(name = "DOCTOR {0} passes security")
    @MethodSource("doctorEndpoints")
    void doctorPassesSecurityOnTheSameEndpoints(String endpoint) throws Exception {
        MvcResult result = mockMvc.perform(call(endpoint).header("Authorization", bearer("DOCTOR")))
                .andReturn();

        int status = result.getResponse().getStatus();
        assertTrue(status >= 200 && status < 300, () -> endpoint + " returned " + status);
    }

    // ---- ADMIN cannot gain clinical access by changing the request ----

    @Test
    void roleHintsInTheRequestDoNotGiveAdminClinicalAccess() throws Exception {
        mockMvc.perform(call("GET " + CONSULTATION + "/consultation")
                        .header("Authorization", bearer("ADMIN"))
                        .header("X-Role", "DOCTOR")
                        .param("role", "DOCTOR")
                        .param("userId", "3"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(doctorConsultationService);
    }

    @Test
    void tokenClaimingDoctorForAnAdminUserIsRefused() throws Exception {
        String token = "synthetic-forged-role";
        when(jwtService.validateToken(token)).thenReturn(claims("DOCTOR", TestCallers.userIdFor("ADMIN")));
        TestCallers.stubActiveUser(userRepository, "ADMIN");

        int status = mockMvc.perform(call("GET " + CONSULTATION + "/consultation")
                        .header("Authorization", "Bearer " + token))
                .andReturn().getResponse().getStatus();

        assertTrue(status == 401 || status == 403, () -> "returned " + status);
        verifyNoInteractions(doctorConsultationService);
    }

    // ---- ADMIN responses carry no clinical or personal fields ----

    @ParameterizedTest(name = "{0}")
    @MethodSource("adminResponses")
    void adminResponsesExposeOnlyApprovedFields(Class<?> type, Set<String> approved) {
        Set<String> actual = Arrays.stream(type.getRecordComponents())
                .map(RecordComponent::getName)
                .collect(Collectors.toSet());

        assertEquals(approved, actual);
    }

    @Test
    void passwordResetResponseDoesNotPrintThePassword() {
        String printed = new AdminPasswordResetResponse("10", "DOCTOR", "Synthetic-Temp-1!", null).toString();

        assertFalse(printed.contains("Synthetic-Temp-1!"));
    }

    static Stream<Arguments> adminResponses() {
        Set<String> page = Set.of("items", "page", "size", "totalElements", "totalPages");
        return Stream.of(
                Arguments.of(AdminAccountResponse.class, Set.of("userId", "role", "active")),
                Arguments.of(AdminAccountPageResponse.class, page),
                Arguments.of(AdminAuditEventResponse.class,
                        Set.of("id", "occurredAt", "actorId", "action", "targetType", "targetId")),
                Arguments.of(AdminAuditEventPageResponse.class, page),
                Arguments.of(AdminSystemOverviewResponse.class,
                        Set.of("since", "auditEvents", "accountsCreated", "accountsDeactivated", "passwordResets")),
                Arguments.of(AdminPasswordResetResponse.class,
                        Set.of("userId", "role", "temporaryPassword", "expiresAt")));
    }

    // ---- Helpers ----

    static Stream<String> restrictedEndpoints() {
        return allEndpoints().stream().filter(endpoint -> !ADMIN_ALLOWED.contains(endpoint));
    }

    static Stream<String> doctorEndpoints() {
        return allEndpoints().stream().filter(endpoint -> endpoint.contains(" /api/v1/doctor/"));
    }

    static Stream<Arguments> otherCallersOnDoctorEndpoints() {
        return doctorEndpoints().flatMap(endpoint -> Stream.of(
                Arguments.of("ANONYMOUS", endpoint, 401),
                Arguments.of("CUSTOMER", endpoint, 403),
                Arguments.of("MANAGER", endpoint, 403)));
    }

    private static Set<String> allEndpoints() {
        ClassPathScanningCandidateComponentProvider scanner =
                new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        Set<String> endpoints = new TreeSet<>();
        for (BeanDefinition definition : scanner.findCandidateComponents(BASE_PACKAGE)) {
            Class<?> controller;
            try {
                controller = Class.forName(definition.getBeanClassName());
            } catch (ClassNotFoundException exception) {
                throw new IllegalStateException(exception);
            }
            List<String> prefixes = paths(
                    AnnotatedElementUtils.findMergedAnnotation(controller, RequestMapping.class));
            for (Method method : controller.getDeclaredMethods()) {
                RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
                if (mapping == null) {
                    continue;
                }
                RequestMethod[] verbs = mapping.method().length == 0 ? RequestMethod.values() : mapping.method();
                for (String prefix : prefixes) {
                    for (String path : paths(mapping)) {
                        for (RequestMethod verb : verbs) {
                            endpoints.add(verb + " " + prefix + path);
                        }
                    }
                }
            }
        }
        return endpoints;
    }

    private static List<String> paths(RequestMapping mapping) {
        return mapping == null || mapping.path().length == 0 ? List.of("") : List.of(mapping.path());
    }

    private static MockHttpServletRequestBuilder call(String endpoint) {
        String[] parts = endpoint.split(" ", 2);
        MockHttpServletRequestBuilder builder =
                request(HttpMethod.valueOf(parts[0]), parts[1].replaceAll("\\{[^}]+}", "1"));
        if (!"GET".equals(parts[0])) {
            builder.contentType(APPLICATION_JSON)
                    .content("{\"message\":\"synthetic\",\"notes\":\"synthetic\"}");
        }
        return builder;
    }

    private String bearer(String role) throws Exception {
        String token = "synthetic-" + role;
        when(jwtService.validateToken(token)).thenReturn(claims(role, TestCallers.userIdFor(role)));
        TestCallers.stubActiveUser(userRepository, role);
        return "Bearer " + token;
    }

    private static JWTClaimsSet claims(String role, long userId) {
        return new JWTClaimsSet.Builder()
                .subject(String.valueOf(userId))
                .jwtID("synthetic-jti-" + role)
                .expirationTime(Date.from(TOKEN_EXPIRES_AT))
                .claim("role", role)
                .build();
    }
}
