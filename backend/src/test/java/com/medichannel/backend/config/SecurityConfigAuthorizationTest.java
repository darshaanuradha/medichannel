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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.medichannel.backend.controller.AuthenticationController;
import com.medichannel.backend.controller.CrudTestController;
import com.medichannel.backend.controller.HealthController;
import com.medichannel.backend.dto.AuthenticationResult;
import com.medichannel.backend.dto.LoginRequest;
import com.medichannel.backend.dto.RegistrationRequest;
import com.medichannel.backend.exception.PasswordComplexityException;
import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.repository.AuthenticatedUserView;
import com.medichannel.backend.repository.UserRepository;
import com.medichannel.backend.service.AuthenticationService;
import com.medichannel.backend.service.CrudTestService;
import com.medichannel.backend.service.CustomerRegistrationService;
import com.medichannel.backend.service.JwtService;
import com.medichannel.backend.service.RevokedTokenService;
import com.medichannel.backend.service.UserCreationService;
import com.nimbusds.jwt.JWTClaimsSet;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Optional;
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
    private CustomerRegistrationService customerRegistrationService;

    @MockitoBean
    private RevokedTokenService revokedTokenService;

    @MockitoBean
    private UserRepository userRepository;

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
    void currentUserRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "CUSTOMER", "DOCTOR", "MANAGER"})
    void currentUserReturnsOnlyTheAuthenticatedIdAndCanonicalRole(String role) throws Exception {
        String token = "synthetic-" + role;
        when(jwtService.validateToken(token)).thenReturn(claims(role));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);
        when(userRepository.findAuthenticationViewById(42L))
                .thenReturn(Optional.of(new AuthenticatedUserView(role, AccountStatus.ACTIVE)));

        String response = mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value("42"))
                .andExpect(jsonPath("$.role").value(role))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertFalse(response.contains("token"));
        assertFalse(response.contains("email"));
        assertFalse(response.contains("password"));
    }

    @Test
    void registrationIsPublicCreatesCustomerAndReturnsNoSensitiveData() throws Exception {
        String email = "synthetic.customer@example.invalid";
        String password = "Synthetic-Password1";

        String response = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName":"Synthetic Patient",
                                  "nic":"912345678V",
                                  "dateOfBirth":"1991-05-14",
                                  "gender":"FEMALE",
                                  "phone":"0771234567",
                                  "email":"synthetic.customer@example.invalid",
                                  "address":"12 Sample Road, Colombo",
                                  "password":"Synthetic-Password1"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertFalse(response.contains(email));
        assertFalse(response.contains(password));
        assertFalse(response.contains("passwordHash"));
        assertFalse(response.contains("emailCiphertext"));
        assertFalse(response.contains("emailHmac"));
        verify(customerRegistrationService).registerCustomer(new RegistrationRequest(
                "Synthetic Patient",
                "912345678V",
                "1991-05-14",
                "FEMALE",
                "0771234567",
                email,
                "12 Sample Road, Colombo",
                password));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "DOCTOR", "MANAGER"})
    void suppliedPrivilegedRoleIsIgnoredAndAccountIsAlwaysCustomer(String role) throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName":"Synthetic Patient",
                                  "nic":"912345678V",
                                  "dateOfBirth":"1991-05-14",
                                  "gender":"FEMALE",
                                  "phone":"0771234567",
                                  "email":"synthetic.customer@example.invalid",
                                  "address":"12 Sample Road, Colombo",
                                  "password":"Synthetic-Password1",
                                  "role":"%s"
                                }
                                """.formatted(role)))
                .andExpect(status().isCreated());

        verify(customerRegistrationService).registerCustomer(any(RegistrationRequest.class));
    }

    @Test
    void duplicateEmailReturnsGenericConflict() throws Exception {
        when(customerRegistrationService.registerCustomer(any(RegistrationRequest.class)))
                .thenThrow(new UserCreationService.DuplicateEmailException());

        String response = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName":"Synthetic Patient",
                                  "nic":"912345678V",
                                  "dateOfBirth":"1991-05-14",
                                  "gender":"FEMALE",
                                  "phone":"0771234567",
                                  "email":"synthetic.customer@example.invalid",
                                  "address":"12 Sample Road, Colombo",
                                  "password":"Synthetic-Password1"
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Registration could not be completed"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertFalse(response.contains("synthetic.customer@example.invalid"));
        assertFalse(response.contains("Synthetic-Password1"));
    }

    @Test
    void invalidPasswordReturnsGenericValidationError() throws Exception {
        when(customerRegistrationService.registerCustomer(any(RegistrationRequest.class)))
                .thenThrow(new PasswordComplexityException());

        String response = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName":"Synthetic Patient",
                                  "nic":"912345678V",
                                  "dateOfBirth":"1991-05-14",
                                  "gender":"FEMALE",
                                  "phone":"0771234567",
                                  "email":"synthetic.customer@example.invalid",
                                  "address":"12 Sample Road, Colombo",
                                  "password":"weak"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Invalid registration request"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertFalse(response.contains("weak"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{}",
        "{\"email\":\"synthetic.customer@example.invalid\"}",
        "{\"password\":\"Synthetic-Password1\"}"
    })
    void missingRegistrationFieldsReturnValidationErrorsWithoutCallingService(String request)
            throws Exception {
        String response = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isBadRequest())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertFalse(response.contains("Synthetic-Password1"));
        verify(customerRegistrationService, never()).registerCustomer(any());
    }

    @Test
    void invalidEmailReturnsValidationErrorWithoutCallingService() throws Exception {
        String response = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName":"Synthetic Patient",
                                  "nic":"912345678V",
                                  "dateOfBirth":"1991-05-14",
                                  "gender":"FEMALE",
                                  "phone":"0771234567",
                                  "email":"not-an-email",
                                  "address":"12 Sample Road, Colombo",
                                  "password":"Synthetic-Password1"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertFalse(response.contains("not-an-email"));
        assertFalse(response.contains("Synthetic-Password1"));
        verify(customerRegistrationService, never()).registerCustomer(any());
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
        when(userRepository.findAuthenticationViewById(42L))
                .thenReturn(Optional.of(new AuthenticatedUserView("CUSTOMER", AccountStatus.ACTIVE)));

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
        when(userRepository.findAuthenticationViewById(42L))
                .thenReturn(Optional.of(new AuthenticatedUserView("CUSTOMER", AccountStatus.ACTIVE)));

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
        when(userRepository.findAuthenticationViewById(42L))
                .thenReturn(Optional.of(new AuthenticatedUserView("CUSTOMER", AccountStatus.ACTIVE)));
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

    @Test
    void everyCrudMethodRequiresAuthentication() throws Exception {
        mockMvc.perform(post("/api/v1/crud-tests")
                        .contentType(APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/crud-tests/1"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/v1/crud-tests/1")
                        .contentType(APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/v1/crud-tests/1"))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "CUSTOMER", "DOCTOR", "MANAGER"})
    void everyExplicitlyAllowedRoleCanAccessCrudEndpoint(String role) throws Exception {
        String token = "synthetic-" + role;
        when(jwtService.validateToken(token)).thenReturn(claims(role));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);
        when(userRepository.findAuthenticationViewById(42L))
                .thenReturn(Optional.of(new AuthenticatedUserView(role, AccountStatus.ACTIVE)));
        when(crudTestService.findAll()).thenReturn(List.of());

        var result = mockMvc.perform(get("/api/v1/crud-tests")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();

        assertNull(result.getRequest().getSession(false));
        verify(crudTestService).findAll();
    }

    @ParameterizedTest
    @ValueSource(strings = {"UNKNOWN", "GUEST", "admin", "patient", "staff"})
    void unknownOrNonCanonicalJwtRolesAreRejected(String role) throws Exception {
        String token = "synthetic-" + role;
        when(jwtService.validateToken(token)).thenReturn(claims(role));

        mockMvc.perform(get("/api/v1/crud-tests")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());

        verify(revokedTokenService, never()).isRevoked("synthetic-jti");
        verify(crudTestService, never()).findAll();
    }

    @Test
    void nonStringJwtRoleIsRejected() throws Exception {
        String token = "synthetic-numeric-role";
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject("42")
                .jwtID("synthetic-jti")
                .expirationTime(Date.from(TOKEN_EXPIRES_AT))
                .claim("role", 42)
                .build();
        when(jwtService.validateToken(token)).thenReturn(claims);

        mockMvc.perform(get("/api/v1/crud-tests")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());

        verify(revokedTokenService, never()).isRevoked("synthetic-jti");
        verify(crudTestService, never()).findAll();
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
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);
        when(userRepository.findAuthenticationViewById(42L))
                .thenReturn(Optional.of(new AuthenticatedUserView("ADMIN", AccountStatus.ACTIVE)));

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
