package com.medichannel.backend.controller;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.medichannel.backend.config.SecurityConfig;
import com.medichannel.backend.dto.AdminAccountResponse;
import com.medichannel.backend.exception.PasswordComplexityException;
import com.medichannel.backend.service.AdminAccountService;
import com.medichannel.backend.service.JwtService;
import com.medichannel.backend.service.RevokedTokenService;
import com.medichannel.backend.service.UserCreationService;
import com.nimbusds.jwt.JWTClaimsSet;
import java.time.Instant;
import java.util.Date;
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

    @Test
    void anonymousRequestIsUnauthorized() throws Exception {
        mockMvc.perform(post(URL).contentType(APPLICATION_JSON).content(body("DOCTOR")))
                .andExpect(status().isUnauthorized());

        verify(adminAccountService, never()).createStaffAccount(any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"CUSTOMER", "DOCTOR", "MANAGER"})
    void nonAdminRolesAreForbidden(String role) throws Exception {
        mockMvc.perform(post(URL)
                        .header("Authorization", "Bearer " + token(role))
                        .contentType(APPLICATION_JSON)
                        .content(body("DOCTOR")))
                .andExpect(status().isForbidden());

        verify(adminAccountService, never()).createStaffAccount(any(), any(), any());
    }

    @Test
    void otherAdminPathsAndMethodsRemainDenied() throws Exception {
        mockMvc.perform(get(URL).header("Authorization", "Bearer " + token("ADMIN")))
                .andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @ValueSource(strings = {"DOCTOR", "MANAGER"})
    void adminCreatesStaffAccountAndResponseExposesNoSensitiveData(String role, CapturedOutput output)
            throws Exception {
        when(adminAccountService.createStaffAccount(EMAIL, PASSWORD, role))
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
        verify(adminAccountService).createStaffAccount(EMAIL, PASSWORD, role);
    }

    @Test
    void invalidRoleReturnsGenericBadRequest(CapturedOutput output) throws Exception {
        when(adminAccountService.createStaffAccount(EMAIL, PASSWORD, "ADMIN"))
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
        when(adminAccountService.createStaffAccount(EMAIL, PASSWORD, "DOCTOR"))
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
        when(adminAccountService.createStaffAccount(EMAIL, "weak", "DOCTOR"))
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
        verify(adminAccountService, never()).createStaffAccount(any(), any(), any());
    }

    @Test
    void unexpectedFailureDoesNotExposeInternalDetails() throws Exception {
        when(adminAccountService.createStaffAccount(EMAIL, PASSWORD, "DOCTOR"))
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

    private String token(String role) throws Exception {
        String token = "synthetic-" + role;
        when(jwtService.validateToken(token)).thenReturn(new JWTClaimsSet.Builder()
                .subject("1")
                .jwtID("synthetic-jti-" + role)
                .expirationTime(Date.from(TOKEN_EXPIRES_AT))
                .claim("role", role)
                .build());
        when(revokedTokenService.isRevoked("synthetic-jti-" + role)).thenReturn(false);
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
