package com.medichannel.backend.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.medichannel.backend.controller.AuthenticationController;
import com.medichannel.backend.controller.CrudTestController;
import com.medichannel.backend.controller.HealthController;
import com.medichannel.backend.dto.AuthenticationResult;
import com.medichannel.backend.dto.LoginRequest;
import com.medichannel.backend.service.AuthenticationService;
import com.medichannel.backend.service.CrudTestService;
import com.medichannel.backend.service.JwtService;
import com.medichannel.backend.service.RevokedTokenService;
import com.nimbusds.jwt.JWTClaimsSet;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = {
        AuthenticationController.class,
        HealthController.class,
        CrudTestController.class
})
@Import(SecurityConfig.class)
class SecurityConfigAuthorizationTest {

    private static final Instant TOKEN_EXPIRES_AT = Instant.parse("2099-01-01T00:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private AuthenticationService authenticationService;

    @MockitoBean
    private RevokedTokenService revokedTokenService;

    @MockitoBean
    private CrudTestService crudTestService;

    @MockitoBean
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @Test
    void loginReturnsJwtWithoutExistingTokenAndExposesNoOtherFields() throws Exception {
        LoginRequest request = new LoginRequest("synthetic.user@example.invalid", "synthetic-password");
        when(authenticationService.authenticate(request))
                .thenReturn(new AuthenticationResult("synthetic.jwt"));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"email":"synthetic.user@example.invalid","password":"synthetic-password"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").value("synthetic.jwt"))
                .andExpect(jsonPath("$.emailHmac").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        verify(authenticationService).authenticate(request);
    }

    @Test
    void invalidCredentialsReturnGenericUnauthorizedResponse() throws Exception {
        when(authenticationService.authenticate(any(LoginRequest.class)))
                .thenThrow(new BadCredentialsException("sensitive internal details"));

        String response = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"email":"synthetic.user@example.invalid","password":"wrong"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Invalid email or password"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertFalse(response.contains("sensitive internal details"));
        assertFalse(response.contains("passwordHash"));
        assertFalse(response.contains("emailHmac"));
    }

    @Test
    void missingLoginFieldsReturnValidationError() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").exists());

        verify(authenticationService, never()).authenticate(any(LoginRequest.class));
    }

    @Test
    void malformedLoginBodyReturnsGenericBadRequest() throws Exception {
        String response = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(APPLICATION_JSON)
                        .content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Invalid request"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertFalse(response.contains("JSON parse"));
        assertFalse(response.contains("password"));
    }

    @Test
    void logoutRequiresAuthentication() throws Exception {
        mockMvc.perform(post("/api/v1/auth/logout"))
                .andExpect(status().isUnauthorized());

        verify(revokedTokenService, never()).revoke(any(), any());
    }

    @Test
    void logoutRevokesOnlyValidatedCurrentToken() throws Exception {
        String token = "synthetic-customer";
        when(jwtService.validateToken(token)).thenReturn(claims("CUSTOMER"));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);

        mockMvc.perform(post("/api/v1/auth/logout")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        verify(revokedTokenService).revoke("synthetic-jti", TOKEN_EXPIRES_AT);
    }

    @Test
    void repeatedLogoutRequestsAreSafe() throws Exception {
        String token = "synthetic-customer";
        when(jwtService.validateToken(token)).thenReturn(claims("CUSTOMER"));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false, true);

        mockMvc.perform(post("/api/v1/auth/logout")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/api/v1/auth/logout")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());

        verify(revokedTokenService).revoke("synthetic-jti", TOKEN_EXPIRES_AT);
    }

    @Test
    void logoutFailureDoesNotExposeInternalDetails() throws Exception {
        String token = "synthetic-customer";
        when(jwtService.validateToken(token)).thenReturn(claims("CUSTOMER"));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);
        doThrow(new IllegalStateException("private database detail"))
                .when(revokedTokenService)
                .revoke("synthetic-jti", TOKEN_EXPIRES_AT);

        String response = mockMvc.perform(post("/api/v1/auth/logout")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error").value("Authentication failed"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertFalse(response.contains("private database detail"));
    }

    @Test
    void unexpectedLoginFailureDoesNotExposeInternalException() throws Exception {
        when(authenticationService.authenticate(any(LoginRequest.class)))
                .thenThrow(new IllegalStateException("private signing key material"));

        String response = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"email":"synthetic.user@example.invalid","password":"synthetic-password"}
                                """))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error").value("Authentication failed"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertFalse(response.contains("private signing key material"));
    }

    @Test
    void unauthenticatedCrudEndpointReturnsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/crud-tests"))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "CUSTOMER", "DOCTOR", "MANAGER"})
    void everyExplicitlyAllowedRoleCanAccessCrudEndpoint(String role) throws Exception {
        String token = "synthetic-" + role;
        when(jwtService.validateToken(token)).thenReturn(claims(role));
        when(crudTestService.findAll()).thenReturn(List.of());

        var result = mockMvc.perform(get("/api/v1/crud-tests")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();

        assertNull(result.getRequest().getSession(false));
        verify(crudTestService).findAll();
    }

    @Test
    void publicHealthEndpointsRemainAccessibleWithoutToken() throws Exception {
        when(jdbcTemplate.queryForObject("SELECT 1", Integer.class)).thenReturn(1);

        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
        mockMvc.perform(get("/api/v1/db-health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONNECTED"));
    }

    @Test
    void unknownRouteIsDeniedEvenForAuthenticatedUser() throws Exception {
        String token = "synthetic-admin";
        when(jwtService.validateToken(token)).thenReturn(claims("ADMIN"));

        mockMvc.perform(get("/api/v1/not-mapped")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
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
