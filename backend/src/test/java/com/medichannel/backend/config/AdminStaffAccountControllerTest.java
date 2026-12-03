package com.medichannel.backend.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.medichannel.backend.controller.AdminStaffAccountController;
import com.medichannel.backend.dto.CreateStaffAccountRequest;
import com.medichannel.backend.dto.CreatedStaffAccountResponse;
import com.medichannel.backend.dto.ReissuedStaffActivationCodeResponse;
import com.medichannel.backend.dto.StaffAccountPageResponse;
import com.medichannel.backend.dto.StaffAccountRole;
import com.medichannel.backend.dto.StaffAccountSummary;
import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.repository.AuthenticatedUserView;
import com.medichannel.backend.repository.UserRepository;
import com.medichannel.backend.service.AdminStaffAccountService;
import com.medichannel.backend.service.JwtService;
import com.medichannel.backend.service.RateLimitExceededException;
import com.medichannel.backend.service.RateLimitStoreUnavailableException;
import com.medichannel.backend.service.RevokedTokenService;
import com.medichannel.backend.service.UserCreationService;
import com.nimbusds.jwt.JWTClaimsSet;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.core.userdetails.UserDetailsService;

@WebMvcTest(AdminStaffAccountController.class)
@Import(SecurityConfig.class)
class AdminStaffAccountControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private RevokedTokenService revokedTokenService;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private AdminStaffAccountService staffAccountService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @Test
    void anonymousUsersCannotCreateOrListStaffAccounts() throws Exception {
        mockMvc.perform(post("/api/v1/admin/staff-accounts")
                        .contentType(APPLICATION_JSON)
                        .content(validRequest("DOCTOR")))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(
                        "Cache-Control", org.hamcrest.Matchers.containsString("no-store")));
        mockMvc.perform(get("/api/v1/admin/staff-accounts"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(
                        "Cache-Control", org.hamcrest.Matchers.containsString("no-store")));
        mockMvc.perform(post("/api/v1/admin/staff-accounts/87/activation-code"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(
                        "Cache-Control", org.hamcrest.Matchers.containsString("no-store")));

        verify(staffAccountService, never()).create(any(), any(Long.class));
        verify(staffAccountService, never()).list(any(Integer.class), any(Integer.class), any());
        verify(staffAccountService, never())
                .reissueActivationCode(any(Long.class), any(Long.class));
    }

    @Test
    void malformedBearerTokenGetsNoStoreForStaffEndpoints() throws Exception {
        mockMvc.perform(post("/api/v1/admin/staff-accounts")
                        .header("Authorization", "Bearer")
                        .contentType(APPLICATION_JSON)
                        .content(validRequest("DOCTOR")))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(
                        "Cache-Control", org.hamcrest.Matchers.containsString("no-store")));
        mockMvc.perform(get("/api/v1/admin/staff-accounts")
                        .header("Authorization", "Bearer"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(
                        "Cache-Control", org.hamcrest.Matchers.containsString("no-store")));
        mockMvc.perform(post("/api/v1/admin/staff-accounts/87/activation-code")
                        .header("Authorization", "Bearer"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(
                        "Cache-Control", org.hamcrest.Matchers.containsString("no-store")));
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
        "CUSTOMER", "DOCTOR", "MANAGER"
    })
    void nonAdminAccountsCannotCreateOrListStaff(String role) throws Exception {
        String token = authenticateAs(role);
        mockMvc.perform(post("/api/v1/admin/staff-accounts")
                        .header("Authorization", "Bearer " + token)
                        .contentType(APPLICATION_JSON)
                        .content(validRequest("DOCTOR")))
                .andExpect(status().isForbidden())
                .andExpect(header().string(
                        "Cache-Control", org.hamcrest.Matchers.containsString("no-store")));
        mockMvc.perform(get("/api/v1/admin/staff-accounts")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(header().string(
                        "Cache-Control", org.hamcrest.Matchers.containsString("no-store")));
        mockMvc.perform(post("/api/v1/admin/staff-accounts/87/activation-code")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(header().string(
                        "Cache-Control", org.hamcrest.Matchers.containsString("no-store")));

        verify(staffAccountService, never()).create(any(), any(Long.class));
        verify(staffAccountService, never()).list(any(Integer.class), any(Integer.class), any());
        verify(staffAccountService, never())
                .reissueActivationCode(any(Long.class), any(Long.class));
    }

    @Test
    void adminCanReissueCodeAndReceivesNoStoreResponse() throws Exception {
        String token = authenticateAs("ADMIN");
        when(staffAccountService.reissueActivationCode(87L, 42L))
                .thenReturn(new ReissuedStaffActivationCodeResponse(
                        87L,
                        "synthetic-one-time-code",
                        OffsetDateTime.ofInstant(
                                Instant.parse("2026-12-02T12:00:00Z"), ZoneOffset.UTC)));

        String response = mockMvc.perform(post(
                        "/api/v1/admin/staff-accounts/87/activation-code")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(header().string(
                        "Cache-Control",
                        org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.staffAccountId").value(87))
                .andExpect(jsonPath("$.activationCode").value("synthetic-one-time-code"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertFalse(response.contains("email"));
        assertFalse(response.contains("emailHmac"));
        verify(staffAccountService).reissueActivationCode(87L, 42L);
    }

    @Test
    void reissueRateLimitReturnsRetryAfterAndNoStore() throws Exception {
        String token = authenticateAs("ADMIN");
        when(staffAccountService.reissueActivationCode(87L, 42L))
                .thenThrow(new RateLimitExceededException(3600));

        mockMvc.perform(post("/api/v1/admin/staff-accounts/87/activation-code")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "3600"))
                .andExpect(header().string(
                        "Cache-Control", org.hamcrest.Matchers.containsString("no-store")));
    }

    @Test
    void unavailableRateLimitStorageReturnsNoStoreServiceUnavailable() throws Exception {
        String token = authenticateAs("ADMIN");
        when(staffAccountService.reissueActivationCode(87L, 42L))
                .thenThrow(new RateLimitStoreUnavailableException());

        mockMvc.perform(post("/api/v1/admin/staff-accounts/87/activation-code")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string(
                        "Cache-Control", org.hamcrest.Matchers.containsString("no-store")));
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"DOCTOR", "MANAGER"})
    void adminCanCreateOnlyStaffRolesAndReceivesNoStoreResponse(String role) throws Exception {
        String token = authenticateAs("ADMIN");
        StaffAccountRole staffRole = StaffAccountRole.valueOf(role);
        when(staffAccountService.create(any(CreateStaffAccountRequest.class), eq(42L)))
                .thenReturn(new CreatedStaffAccountResponse(
                        87L,
                        "Doctor Example",
                        "doctor@example.invalid",
                        staffRole,
                        AccountStatus.PENDING_ACTIVATION,
                        "synthetic-activation-code",
                        OffsetDateTime.ofInstant(
                                Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC)));

        String response = mockMvc.perform(post("/api/v1/admin/staff-accounts")
                        .header("Authorization", "Bearer " + token)
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {
                                  "displayName":"  Doctor Example  ",
                                  "email":" DOCTOR@example.invalid ",
                                  "role":"%s",
                                  "userId":999,
                                  "accountStatus":"ACTIVE",
                                  "passwordHash":"untrusted",
                                  "activationDigest":"untrusted",
                                  "issuerId":999
                                }
                                """.formatted(role)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.id").value(87))
                .andExpect(jsonPath("$.displayName").value("Doctor Example"))
                .andExpect(jsonPath("$.email").value("doctor@example.invalid"))
                .andExpect(jsonPath("$.role").value(role))
                .andExpect(jsonPath("$.accountStatus").value("PENDING_ACTIVATION"))
                .andExpect(jsonPath("$.activationCode").value("synthetic-activation-code"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertFalse(response.contains("passwordHash"));
        assertFalse(response.contains("activationDigest"));
        verify(staffAccountService).create(
                new CreateStaffAccountRequest(
                        "Doctor Example", "DOCTOR@example.invalid", staffRole),
                42L);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"CUSTOMER", "ADMIN"})
    void adminCannotSelectCustomerOrAdminAsStaffRole(String role) throws Exception {
        String token = authenticateAs("ADMIN");
        mockMvc.perform(post("/api/v1/admin/staff-accounts")
                        .header("Authorization", "Bearer " + token)
                        .contentType(APPLICATION_JSON)
                        .content(validRequest(role)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Invalid staff account request"))
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")));

        verify(staffAccountService, never()).create(any(), any(Long.class));
    }

    @Test
    void invalidDisplayNameAndEmailAreRejectedWithoutLeakingInput() throws Exception {
        String token = authenticateAs("ADMIN");
        String response = mockMvc.perform(post("/api/v1/admin/staff-accounts")
                        .header("Authorization", "Bearer " + token)
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"displayName":"   ","email":"not-an-email","role":"DOCTOR"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Invalid staff account request"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertFalse(response.contains("not-an-email"));
        verify(staffAccountService, never()).create(any(), any(Long.class));
    }

    @Test
    void acceptsEmailAtThe254CharacterBoundary() throws Exception {
        String token = authenticateAs("ADMIN");
        String email = emailWithLength(254);
        assertEquals(254, email.length());
        when(staffAccountService.create(any(CreateStaffAccountRequest.class), eq(42L)))
                .thenReturn(new CreatedStaffAccountResponse(
                        87L,
                        "Doctor Example",
                        email,
                        StaffAccountRole.DOCTOR,
                        AccountStatus.PENDING_ACTIVATION,
                        "synthetic-activation-code",
                        OffsetDateTime.ofInstant(
                                Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC)));

        mockMvc.perform(post("/api/v1/admin/staff-accounts")
                        .header("Authorization", "Bearer " + token)
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"displayName":"Doctor Example","email":"%s","role":"DOCTOR"}
                                """.formatted(email)))
                .andExpect(status().isCreated());

        verify(staffAccountService).create(
                new CreateStaffAccountRequest("Doctor Example", email, StaffAccountRole.DOCTOR),
                42L);
    }

    @Test
    void rejectsEmailAt255CharactersBeforeCallingService() throws Exception {
        String token = authenticateAs("ADMIN");
        String email = emailWithLength(255);
        assertEquals(255, email.length());

        mockMvc.perform(post("/api/v1/admin/staff-accounts")
                        .header("Authorization", "Bearer " + token)
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"displayName":"Doctor Example","email":"%s","role":"DOCTOR"}
                                """.formatted(email)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Invalid staff account request"));

        verify(staffAccountService, never()).create(any(), any(Long.class));
    }

    @Test
    void enforcesTheDisplayNameLengthBoundary() throws Exception {
        String token = authenticateAs("ADMIN");
        String maxLengthName = "x".repeat(200);
        when(staffAccountService.create(any(CreateStaffAccountRequest.class), eq(42L)))
                .thenReturn(new CreatedStaffAccountResponse(
                        87L,
                        maxLengthName,
                        "doctor@example.invalid",
                        StaffAccountRole.DOCTOR,
                        AccountStatus.PENDING_ACTIVATION,
                        "synthetic-activation-code",
                        OffsetDateTime.ofInstant(
                                Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC)));

        mockMvc.perform(post("/api/v1/admin/staff-accounts")
                        .header("Authorization", "Bearer " + token)
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"displayName":"%s","email":"doctor@example.invalid","role":"DOCTOR"}
                                """.formatted(maxLengthName)))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/admin/staff-accounts")
                        .header("Authorization", "Bearer " + token)
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"displayName":"%s","email":"doctor@example.invalid","role":"DOCTOR"}
                                """.formatted("x".repeat(201))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void duplicateEmailReturnsSafeConflict() throws Exception {
        String token = authenticateAs("ADMIN");
        when(staffAccountService.create(any(CreateStaffAccountRequest.class), eq(42L)))
                .thenThrow(new UserCreationService.DuplicateEmailException());

        String response = mockMvc.perform(post("/api/v1/admin/staff-accounts")
                        .header("Authorization", "Bearer " + token)
                        .contentType(APPLICATION_JSON)
                        .content(validRequest("DOCTOR")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Staff account could not be created"))
                .andExpect(header().string(
                        "Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertFalse(response.contains("doctor@example.invalid"));
    }

    @Test
    void adminCanListPagedStaffSummariesWithoutSensitiveFields() throws Exception {
        String token = authenticateAs("ADMIN");
        when(staffAccountService.list(1, 5, AccountStatus.PENDING_ACTIVATION))
                .thenReturn(new StaffAccountPageResponse(
                        List.of(new StaffAccountSummary(
                                87L,
                                "Doctor Example",
                                "doctor@example.invalid",
                                "DOCTOR",
                                AccountStatus.PENDING_ACTIVATION,
                                OffsetDateTime.ofInstant(
                                        Instant.parse("2026-11-30T12:00:00Z"), ZoneOffset.UTC))),
                        1,
                        5,
                        6,
                        2));

        String response = mockMvc.perform(get("/api/v1/admin/staff-accounts")
                        .header("Authorization", "Bearer " + token)
                        .param("page", "1")
                        .param("size", "5")
                        .param("status", "PENDING_ACTIVATION"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.content[0].id").value(87))
                .andExpect(jsonPath("$.content[0].displayName").value("Doctor Example"))
                .andExpect(jsonPath("$.content[0].email").value("doctor@example.invalid"))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(5))
                .andExpect(jsonPath("$.totalElements").value(6))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertFalse(response.contains("passwordHash"));
        assertFalse(response.contains("activationCode"));
        assertFalse(response.contains("codeHmac"));
        assertFalse(response.contains("keyVersion"));
        verify(staffAccountService).list(1, 5, AccountStatus.PENDING_ACTIVATION);
    }

    @Test
    void listingUsesDefaultsAndRejectsUnsupportedPageSize() throws Exception {
        String token = authenticateAs("ADMIN");
        when(staffAccountService.list(0, 20, null))
                .thenReturn(new StaffAccountPageResponse(List.of(), 0, 20, 0, 0));
        mockMvc.perform(get("/api/v1/admin/staff-accounts")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        verify(staffAccountService).list(0, 20, null);

        mockMvc.perform(get("/api/v1/admin/staff-accounts")
                        .header("Authorization", "Bearer " + token)
                        .param("size", "101"))
                .andExpect(status().isBadRequest());
    }

    private String authenticateAs(String role) {
        String token = "synthetic-" + role;
        when(jwtService.validateToken(token)).thenReturn(new JWTClaimsSet.Builder()
                .subject("42")
                .jwtID("synthetic-" + role + "-jti")
                .expirationTime(Date.from(Instant.parse("2099-01-01T00:00:00Z")))
                .claim("role", role)
                .build());
        when(revokedTokenService.isRevoked("synthetic-" + role + "-jti"))
                .thenReturn(false);
        when(userRepository.findAuthenticationViewById(42L))
                .thenReturn(Optional.of(new AuthenticatedUserView(role, AccountStatus.ACTIVE)));
        return token;
    }

    private static String validRequest(String role) {
        return """
                {"displayName":"Doctor Example","email":"doctor@example.invalid","role":"%s"}
                """.formatted(role);
    }

    private static String emailWithLength(int length) {
        int finalLabelLength = length - 193;
        if (finalLabelLength < 1 || finalLabelLength > 63) {
            throw new IllegalArgumentException("Unsupported email length for test");
        }
        return "a".repeat(64)
                + "@"
                + "b".repeat(63)
                + "."
                + "c".repeat(63)
                + "."
                + "d".repeat(finalLabelLength);
    }
}
