package com.medichannel.backend.controller;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.medichannel.backend.config.SecurityConfig;
import com.medichannel.backend.repository.UserRepository;
import com.medichannel.backend.dto.AdminAccountPageResponse;
import com.medichannel.backend.dto.AdminAccountResponse;
import com.medichannel.backend.exception.PasswordComplexityException;
import com.medichannel.backend.dto.AdminPasswordResetResponse;
import com.medichannel.backend.service.AdminAccountService;
import com.medichannel.backend.service.StaffPasswordService;
import java.time.OffsetDateTime;
import com.medichannel.backend.service.JwtService;
import com.medichannel.backend.service.RevokedTokenService;
import com.medichannel.backend.service.UserCreationService;
import com.nimbusds.jwt.JWTClaimsSet;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** AD-01 authorization, validation and no-leak tests for ADMIN staff provisioning. */
@WebMvcTest(controllers = AdminAccountController.class)
@Import(SecurityConfig.class)
@ExtendWith(OutputCaptureExtension.class)
class AdminAccountControllerSecurityTest {

    private static final String URL = "/api/v1/admin/accounts";
    private static final Instant TOKEN_EXPIRES_AT = Instant.parse("2099-01-01T00:00:00Z");
    private static final String EMAIL = "synthetic.doctor@example.invalid";
    private static final String PASSWORD = "Synthetic-Staff-Password1";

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

    @Test
    void anonymousRequestIsUnauthorized() throws Exception {
        mockMvc.perform(post(URL).contentType(APPLICATION_JSON).content(body("DOCTOR")))
                .andExpect(status().isUnauthorized());

        verify(adminAccountService, never()).createStaffAccount(any(), any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"CUSTOMER", "DOCTOR", "MANAGER"})
    void nonAdminRolesAreForbidden(String role) throws Exception {
        mockMvc.perform(post(URL)
                        .header("Authorization", "Bearer " + token(role))
                        .contentType(APPLICATION_JSON)
                        .content(body("DOCTOR")))
                .andExpect(status().isForbidden());

        verify(adminAccountService, never()).createStaffAccount(any(), any(), any(), any());
    }

    @Test
    void otherAdminPathsAndMethodsRemainDenied() throws Exception {
        String admin = token("ADMIN");
        mockMvc.perform(put(URL + "/10").header("Authorization", "Bearer " + admin))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete(URL + "/10").header("Authorization", "Bearer " + admin))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(URL + "/10").header("Authorization", "Bearer " + admin))
                .andExpect(status().isForbidden());
    }

    // ---- AD-02 ----

    @Test
    void anonymousCannotListOrChangeStatus() throws Exception {
        mockMvc.perform(get(URL)).andExpect(status().isUnauthorized());
        mockMvc.perform(post(URL + "/10/deactivate")).andExpect(status().isUnauthorized());
        mockMvc.perform(post(URL + "/10/activate")).andExpect(status().isUnauthorized());

        verify(adminAccountService, never()).listAccounts(anyInt(), anyInt(), any(), any());
        verify(adminAccountService, never()).setAccountActive(any(), any(), anyBoolean());
    }

    @ParameterizedTest
    @ValueSource(strings = {"CUSTOMER", "DOCTOR", "MANAGER"})
    void nonAdminRolesCannotListOrChangeStatus(String role) throws Exception {
        String bearer = "Bearer " + token(role);
        mockMvc.perform(get(URL).header("Authorization", bearer)).andExpect(status().isForbidden());
        mockMvc.perform(post(URL + "/10/deactivate").header("Authorization", bearer))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(URL + "/10/activate").header("Authorization", bearer))
                .andExpect(status().isForbidden());

        verify(adminAccountService, never()).listAccounts(anyInt(), anyInt(), any(), any());
        verify(adminAccountService, never()).setAccountActive(any(), any(), anyBoolean());
    }

    @Test
    void adminListsAccountsWithFiltersAndNoSensitiveFields() throws Exception {
        when(adminAccountService.listAccounts(1, 10, "DOCTOR", true))
                .thenReturn(new AdminAccountPageResponse(
                        List.of(new AdminAccountResponse(
                                "10", "DOCTOR", true, "ACTIVE", false, "Dr. Nimal Perera", "nimal@clinic.lk")),
                        1, 10, 11, 2));

        String response = mockMvc.perform(get(URL)
                        .param("page", "1").param("size", "10")
                        .param("role", "DOCTOR").param("active", "true")
                        .header("Authorization", "Bearer " + token("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.items[0].userId").value("10"))
                .andExpect(jsonPath("$.items[0].role").value("DOCTOR"))
                .andExpect(jsonPath("$.items[0].active").value(true))
                .andExpect(jsonPath("$.items[0].accountStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.items[0].locked").value(false))
                .andExpect(jsonPath("$.items[0].displayName").value("Dr. Nimal Perera"))
                .andExpect(jsonPath("$.items[0].email").value("nimal@clinic.lk"))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.totalElements").value(11))
                .andReturn().getResponse().getContentAsString();

        assertNoSensitiveData(response);
    }

    @Test
    void listUsesDefaultPaging() throws Exception {
        when(adminAccountService.listAccounts(0, 20, null, null))
                .thenReturn(new AdminAccountPageResponse(List.of(), 0, 20, 0, 0));

        mockMvc.perform(get(URL).header("Authorization", "Bearer " + token("ADMIN")))
                .andExpect(status().isOk());

        verify(adminAccountService).listAccounts(0, 20, null, null);
    }

    @Test
    void invalidListQueryReturnsBadRequest() throws Exception {
        when(adminAccountService.listAccounts(0, 500, null, null))
                .thenThrow(new AdminAccountService.InvalidAccountQueryException());

        mockMvc.perform(get(URL).param("size", "500")
                        .header("Authorization", "Bearer " + token("ADMIN")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Invalid account request"));
        mockMvc.perform(get(URL).param("page", "abc")
                        .header("Authorization", "Bearer " + token("ADMIN")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void adminDeactivatesAndActivatesUsingAuthenticatedAdminId() throws Exception {
        when(adminAccountService.setAccountActive(1L, 10L, false))
                .thenReturn(new AdminAccountResponse("10", "DOCTOR", false));
        when(adminAccountService.setAccountActive(1L, 10L, true))
                .thenReturn(new AdminAccountResponse("10", "DOCTOR", true));
        String bearer = "Bearer " + token("ADMIN");

        mockMvc.perform(post(URL + "/10/deactivate").header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        mockMvc.perform(post(URL + "/10/activate").header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));

        verify(adminAccountService).setAccountActive(1L, 10L, false);
        verify(adminAccountService).setAccountActive(1L, 10L, true);
    }

    @Test
    void blockedDeactivationReturnsGenericConflict() throws Exception {
        when(adminAccountService.setAccountActive(1L, 1L, false))
                .thenThrow(new AdminAccountService.AccountStatusChangeNotAllowedException());

        mockMvc.perform(post(URL + "/1/deactivate").header("Authorization", "Bearer " + token("ADMIN")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Account status could not be changed"));
    }

    @Test
    void unknownAccountReturnsNotFoundAndBadIdReturnsBadRequest() throws Exception {
        when(adminAccountService.setAccountActive(1L, 99L, false))
                .thenThrow(new AdminAccountService.AccountNotFoundException());
        String bearer = "Bearer " + token("ADMIN");

        mockMvc.perform(post(URL + "/99/deactivate").header("Authorization", bearer))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Account not found"));
        mockMvc.perform(post(URL + "/abc/deactivate").header("Authorization", bearer))
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings = {"DOCTOR", "MANAGER"})
    void adminCreatesStaffAccountAndResponseExposesNoSensitiveData(String role, CapturedOutput output)
            throws Exception {
        when(adminAccountService.createStaffAccount(1L, EMAIL, PASSWORD, role))
                .thenReturn(new AdminAccountResponse("101", role, true));

        String response = mockMvc.perform(post(URL)
                        .header("Authorization", "Bearer " + token("ADMIN"))
                        .contentType(APPLICATION_JSON)
                        .content(body(role)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value("101"))
                .andExpect(jsonPath("$.role").value(role))
                .andExpect(jsonPath("$.active").value(true))
                .andReturn().getResponse().getContentAsString();

        assertNoSensitiveData(response);
        assertFalse(output.getAll().contains(PASSWORD));
        verify(adminAccountService).createStaffAccount(1L, EMAIL, PASSWORD, role);
    }

    @Test
    void invalidRoleReturnsGenericBadRequest(CapturedOutput output) throws Exception {
        when(adminAccountService.createStaffAccount(1L, EMAIL, PASSWORD, "ADMIN"))
                .thenThrow(new AdminAccountService.InvalidStaffRoleException());

        String response = mockMvc.perform(post(URL)
                        .header("Authorization", "Bearer " + token("ADMIN"))
                        .contentType(APPLICATION_JSON)
                        .content(body("ADMIN")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Invalid account request"))
                .andReturn().getResponse().getContentAsString();

        assertNoSensitiveData(response);
        assertFalse(output.getAll().contains(PASSWORD));
    }

    @Test
    void duplicateIdentityReturnsGenericConflict() throws Exception {
        when(adminAccountService.createStaffAccount(1L, EMAIL, PASSWORD, "DOCTOR"))
                .thenThrow(new UserCreationService.DuplicateEmailException());

        String response = mockMvc.perform(post(URL)
                        .header("Authorization", "Bearer " + token("ADMIN"))
                        .contentType(APPLICATION_JSON)
                        .content(body("DOCTOR")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Account could not be created"))
                .andReturn().getResponse().getContentAsString();

        assertNoSensitiveData(response);
    }

    @Test
    void weakPasswordReturnsGenericBadRequest() throws Exception {
        when(adminAccountService.createStaffAccount(1L, EMAIL, "weak", "DOCTOR"))
                .thenThrow(new PasswordComplexityException());

        String response = mockMvc.perform(post(URL)
                        .header("Authorization", "Bearer " + token("ADMIN"))
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"weak","role":"DOCTOR"}
                                """.formatted(EMAIL)))
                .andExpect(status().isBadRequest())
                .andReturn().getResponse().getContentAsString();

        assertFalse(response.contains("weak"));
        assertFalse(response.contains(EMAIL));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{}",
        "{\"email\":\"synthetic.doctor@example.invalid\",\"password\":\"Synthetic-Staff-Password1\"}",
        "{\"email\":\"not-an-email\",\"password\":\"Synthetic-Staff-Password1\",\"role\":\"DOCTOR\"}",
        "{\"password\":\"Synthetic-Staff-Password1\",\"role\":\"DOCTOR\"}",
        "{"
    })
    void invalidBodiesAreRejectedWithoutCallingService(String requestBody) throws Exception {
        String response = mockMvc.perform(post(URL)
                        .header("Authorization", "Bearer " + token("ADMIN"))
                        .contentType(APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isBadRequest())
                .andReturn().getResponse().getContentAsString();

        assertFalse(response.contains(PASSWORD));
        assertFalse(response.contains("not-an-email"));
        verify(adminAccountService, never()).createStaffAccount(any(), any(), any(), any());
    }

    @Test
    void unexpectedFailureDoesNotExposeInternalDetails() throws Exception {
        when(adminAccountService.createStaffAccount(1L, EMAIL, PASSWORD, "DOCTOR"))
                .thenThrow(new IllegalStateException("private database detail"));

        String response = mockMvc.perform(post(URL)
                        .header("Authorization", "Bearer " + token("ADMIN"))
                        .contentType(APPLICATION_JSON)
                        .content(body("DOCTOR")))
                .andExpect(status().isInternalServerError())
                .andReturn().getResponse().getContentAsString();

        assertFalse(response.contains("private database detail"));
        assertNoSensitiveData(response);
    }

    // ---- AD-03 ----

    @Test
    void anonymousAndNonAdminCannotResetPasswords() throws Exception {
        mockMvc.perform(post(URL + "/10/reset-password")).andExpect(status().isUnauthorized());
        for (String role : List.of("CUSTOMER", "DOCTOR", "MANAGER")) {
            mockMvc.perform(post(URL + "/10/reset-password").header("Authorization", "Bearer " + token(role)))
                    .andExpect(status().isForbidden());
        }

        verify(staffPasswordService, never()).resetStaffPassword(any(), any());
    }

    @Test
    void adminResetReturnsOneTimeTemporaryPasswordWithNoStore(CapturedOutput output) throws Exception {
        String temporary = "Synthetic-Temp-9!";
        when(staffPasswordService.resetStaffPassword(1L, 10L)).thenReturn(new AdminPasswordResetResponse(
                "10", "DOCTOR", temporary, OffsetDateTime.parse("2099-01-01T00:00:00Z")));

        String response = mockMvc.perform(post(URL + "/10/reset-password")
                        .header("Authorization", "Bearer " + token("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.userId").value("10"))
                .andExpect(jsonPath("$.role").value("DOCTOR"))
                .andExpect(jsonPath("$.temporaryPassword").value(temporary))
                .andExpect(jsonPath("$.expiresAt").exists())
                .andReturn().getResponse().getContentAsString();

        assertFalse(response.contains("passwordHash"));
        assertFalse(response.contains("email"));
        assertFalse(output.getAll().contains(temporary));
        verify(staffPasswordService).resetStaffPassword(1L, 10L);
    }

    @Test
    void refusedResetReturnsGenericConflictAndUnknownReturnsNotFound() throws Exception {
        when(staffPasswordService.resetStaffPassword(1L, 1L))
                .thenThrow(new StaffPasswordService.PasswordResetNotAllowedException());
        when(staffPasswordService.resetStaffPassword(1L, 99L))
                .thenThrow(new AdminAccountService.AccountNotFoundException());
        String bearer = "Bearer " + token("ADMIN");

        mockMvc.perform(post(URL + "/1/reset-password").header("Authorization", bearer))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Password could not be reset for this account"));
        mockMvc.perform(post(URL + "/99/reset-password").header("Authorization", bearer))
                .andExpect(status().isNotFound());
        mockMvc.perform(post(URL + "/abc/reset-password").header("Authorization", bearer))
                .andExpect(status().isBadRequest());
    }

    private String token(String role) throws Exception {
        String token = "synthetic-" + role;
        when(jwtService.validateToken(token)).thenReturn(new JWTClaimsSet.Builder()
                .subject(String.valueOf(TestCallers.userIdFor(role)))
                .jwtID("synthetic-jti-" + role)
                .expirationTime(Date.from(TOKEN_EXPIRES_AT))
                .claim("role", role)
                .build());
        when(revokedTokenService.isRevoked("synthetic-jti-" + role)).thenReturn(false);
        TestCallers.stubActiveUser(userRepository, role);
        return token;
    }

    private static String body(String role) {
        return """
                {"email":"%s","password":"%s","role":"%s"}
                """.formatted(EMAIL, PASSWORD, role);
    }

    private static void assertNoSensitiveData(String response) {
        assertFalse(response.contains(EMAIL));
        assertFalse(response.contains(PASSWORD));
        assertFalse(response.contains("passwordHash"));
        assertFalse(response.contains("emailHmac"));
        assertFalse(response.contains("emailCiphertext"));
        assertFalse(response.contains("token"));
    }
}
