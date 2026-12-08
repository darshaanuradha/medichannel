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

import com.medichannel.backend.controller.AppointmentController;
import com.medichannel.backend.controller.AuthenticationController;
import com.medichannel.backend.controller.ConsultationController;
import com.medichannel.backend.controller.ConsultationSummaryController;
import com.medichannel.backend.controller.CrudTestController;
import com.medichannel.backend.controller.CustomerDashboardController;
import com.medichannel.backend.controller.CustomerFeedbackController;
import com.medichannel.backend.controller.CustomerNotificationController;
import com.medichannel.backend.controller.CustomerProfileController;
import com.medichannel.backend.controller.HealthController;
import com.medichannel.backend.controller.PublicDiscoveryController;
import com.medichannel.backend.dto.AppointmentBookingRequest;
import com.medichannel.backend.dto.AppointmentBookingResponse;
import com.medichannel.backend.dto.AppointmentCancellationResponse;
import com.medichannel.backend.dto.AuthenticationResult;
import com.medichannel.backend.dto.ConsultationChatMessageResponse;
import com.medichannel.backend.dto.CustomerAppointmentDetailResponse;
import com.medichannel.backend.dto.CustomerAppointmentPageResponse;
import com.medichannel.backend.dto.CustomerAppointmentSummaryResponse;
import com.medichannel.backend.dto.CustomerConsultationRoomResponse;
import com.medichannel.backend.dto.CustomerConsultationSummaryResponse;
import com.medichannel.backend.dto.CustomerDashboardResponse;
import com.medichannel.backend.dto.CustomerFeedbackResponse;
import com.medichannel.backend.dto.CustomerNotificationPageResponse;
import com.medichannel.backend.dto.CustomerNotificationResponse;
import com.medichannel.backend.dto.CustomerProfileResponse;
import com.medichannel.backend.dto.CustomerProfileUpdateRequest;
import com.medichannel.backend.dto.LoginRequest;
import com.medichannel.backend.dto.PublicDoctorDiscoveryItemResponse;
import com.medichannel.backend.dto.PublicDoctorSearchResponse;
import com.medichannel.backend.dto.PublicSessionDetailResponse;
import com.medichannel.backend.dto.PublicSessionSummaryResponse;
import com.medichannel.backend.dto.PublicSpecialisationResponse;
import com.medichannel.backend.dto.RegistrationRequest;
import com.medichannel.backend.exception.PasswordComplexityException;
import com.medichannel.backend.service.AppointmentBookingService;
import com.medichannel.backend.service.AppointmentCancellationService;
import com.medichannel.backend.service.AuthenticationService;
import com.medichannel.backend.service.ConsultationRoomService;
import com.medichannel.backend.service.ConsultationSummaryService;
import com.medichannel.backend.service.CustomerDashboardService;
import com.medichannel.backend.service.CustomerFeedbackService;
import com.medichannel.backend.service.CustomerNotificationService;
import com.medichannel.backend.service.CrudTestService;
import com.medichannel.backend.service.CustomerAppointmentQueryService;
import com.medichannel.backend.service.CustomerProfileService;
import com.medichannel.backend.service.CustomerRegistrationService;
import com.medichannel.backend.service.JwtService;
import com.medichannel.backend.service.PublicDiscoveryService;
import com.medichannel.backend.service.RevokedTokenService;
import com.medichannel.backend.service.UserCreationService;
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
        AppointmentController.class,
        AuthenticationController.class,
        ConsultationController.class,
        ConsultationSummaryController.class,
        CustomerDashboardController.class,
        CustomerFeedbackController.class,
        CustomerNotificationController.class,
        CustomerProfileController.class,
        PublicDiscoveryController.class,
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
    private CustomerProfileService customerProfileService;

    @MockitoBean
    private CustomerDashboardService customerDashboardService;

    @MockitoBean
    private PublicDiscoveryService publicDiscoveryService;

    @MockitoBean
    private AppointmentBookingService appointmentBookingService;

    @MockitoBean
    private CustomerAppointmentQueryService customerAppointmentQueryService;

    @MockitoBean
    private AppointmentCancellationService appointmentCancellationService;

    @MockitoBean
    private ConsultationRoomService consultationRoomService;

    @MockitoBean
    private ConsultationSummaryService consultationSummaryService;

    @MockitoBean
    private CustomerFeedbackService customerFeedbackService;

    @MockitoBean
    private CustomerNotificationService customerNotificationService;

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
                        .content(validRegistrationJson()))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertFalse(response.contains(email));
        assertFalse(response.contains(password));
        assertFalse(response.contains("912345678V"));
        assertFalse(response.contains("0771234567"));
        assertFalse(response.contains("Synthetic Patient"));
        assertFalse(response.contains("passwordHash"));
        assertFalse(response.contains("emailCiphertext"));
        assertFalse(response.contains("emailHmac"));
        assertFalse(response.contains("nicHmac"));
        verify(customerRegistrationService).registerCustomer(validRegistrationRequest());
    }

    @ParameterizedTest
    @ValueSource(strings = {"912345678V", "912345678v", "912345678X", "912345678x", "199123456789"})
    void validSriLankanNicFormatsAreAccepted(String nic) throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(APPLICATION_JSON)
                        .content(validRegistrationJsonWithOverrides("nic", nic)))
                .andExpect(status().isCreated());

        verify(customerRegistrationService).registerCustomer(any(RegistrationRequest.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "12345678V",
        "912345678Z",
        "12345678901",
        "1234567890123",
        "12345678901V",
        "ABCDEFGHI"
    })
    void invalidSriLankanNicFormatsReturnFieldErrorWithoutCallingService(String nic) throws Exception {
        String response = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(APPLICATION_JSON)
                        .content(validRegistrationJsonWithOverrides("nic", nic)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.nic")
                        .value("NIC must be 9 digits followed by V or X, or 12 digits"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertFalse(response.contains(nic));
        verify(customerRegistrationService, never()).registerCustomer(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0701234567", "0712345678", "0779876543", "0780000000"})
    void validPhoneFormatsAreAccepted(String phone) throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(APPLICATION_JSON)
                        .content(validRegistrationJsonWithOverrides("phone", phone)))
                .andExpect(status().isCreated());

        verify(customerRegistrationService).registerCustomer(any(RegistrationRequest.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "0112345678",
        "071234567",
        "07123456789",
        "+94771234567",
        "07A1234567"
    })
    void invalidPhoneFormatsReturnFieldErrorWithoutCallingService(String phone) throws Exception {
        String response = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(APPLICATION_JSON)
                        .content(validRegistrationJsonWithOverrides("phone", phone)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.phone")
                        .value("Phone number must be in the format 07XXXXXXXX"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertFalse(response.contains(phone));
        verify(customerRegistrationService, never()).registerCustomer(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"2024-02-30", "2099-01-01", "1899-12-31", "14-05-1991", "not-a-date"})
    void invalidDateOfBirthReturnsFieldErrorWithoutCallingService(String dateOfBirth) throws Exception {
        String response = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(APPLICATION_JSON)
                        .content(validRegistrationJsonWithOverrides("dateOfBirth", dateOfBirth)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.dateOfBirth").exists())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertFalse(response.contains(dateOfBirth));
        verify(customerRegistrationService, never()).registerCustomer(any());
    }

    @Test
    void invalidGenderReturnsFieldErrorWithoutCallingService() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(APPLICATION_JSON)
                        .content(validRegistrationJsonWithOverrides("gender", "UNKNOWN")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.gender")
                        .value("Gender must be MALE, FEMALE, or OTHER"));

        verify(customerRegistrationService, never()).registerCustomer(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "DOCTOR", "MANAGER"})
    void suppliedPrivilegedRoleIsIgnoredAndAccountIsAlwaysCustomer(String role) throws Exception {
        String jsonWithRole = validRegistrationJson().replace(
                "}",
                ",\"role\":\"%s\"}".formatted(role));

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(APPLICATION_JSON)
                        .content(jsonWithRole))
                .andExpect(status().isCreated());

        verify(customerRegistrationService).registerCustomer(validRegistrationRequest());
    }

    @Test
    void duplicateEmailReturnsGenericConflict() throws Exception {
        when(customerRegistrationService.registerCustomer(any(RegistrationRequest.class)))
                .thenThrow(new UserCreationService.DuplicateEmailException());

        String response = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(APPLICATION_JSON)
                        .content(validRegistrationJson()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Registration could not be completed"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertFalse(response.contains("synthetic.customer@example.invalid"));
        assertFalse(response.contains("Synthetic-Password1"));
        assertFalse(response.contains("912345678V"));
    }

    @Test
    void duplicateNicReturnsSameGenericConflict() throws Exception {
        when(customerRegistrationService.registerCustomer(any(RegistrationRequest.class)))
                .thenThrow(new CustomerRegistrationService.DuplicateNicException());

        String response = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(APPLICATION_JSON)
                        .content(validRegistrationJson()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Registration could not be completed"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertFalse(response.contains("912345678V"));
        assertFalse(response.contains("NIC"));
    }

    @Test
    void invalidPasswordReturnsGenericValidationErrorWithPasswordFieldError() throws Exception {
        when(customerRegistrationService.registerCustomer(any(RegistrationRequest.class)))
                .thenThrow(new PasswordComplexityException());

        String response = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(APPLICATION_JSON)
                        .content(validRegistrationJsonWithOverrides("password", "weak")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Invalid registration request"))
                .andExpect(jsonPath("$.fieldErrors.password").exists())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertFalse(response.contains("weak"));
    }

    @Test
    void missingRegistrationFieldsReturnAllFieldErrorsWithoutCallingService() throws Exception {
        String response = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.fullName").value("Full name is required"))
                .andExpect(jsonPath("$.fieldErrors.nic").value("NIC is required"))
                .andExpect(jsonPath("$.fieldErrors.dateOfBirth").value("Date of birth is required"))
                .andExpect(jsonPath("$.fieldErrors.gender").value("Gender is required"))
                .andExpect(jsonPath("$.fieldErrors.phone").value("Phone number is required"))
                .andExpect(jsonPath("$.fieldErrors.email").value("Email is required"))
                .andExpect(jsonPath("$.fieldErrors.address").value("Address is required"))
                .andExpect(jsonPath("$.fieldErrors.password").value("Password is required"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertFalse(response.contains("Synthetic-Password1"));
        verify(customerRegistrationService, never()).registerCustomer(any());
    }

    @Test
    void invalidEmailReturnsFieldErrorWithoutCallingService() throws Exception {
        String response = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(APPLICATION_JSON)
                        .content(validRegistrationJsonWithOverrides("email", "not-an-email")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.email").value("Email must be valid"))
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

        mockMvc.perform(get("/api/v1/not-mapped")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    void customerProfileRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/customers/me/profile"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/v1/customers/me/profile")
                        .contentType(APPLICATION_JSON)
                        .content(validProfileUpdateJson()))
                .andExpect(status().isUnauthorized());

        verify(customerProfileService, never()).getProfile(any());
        verify(customerProfileService, never()).updateProfile(any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "DOCTOR", "MANAGER"})
    void nonCustomerRolesAreDeniedAccessToCustomerProfile(String role) throws Exception {
        String token = "synthetic-" + role;
        when(jwtService.validateToken(token)).thenReturn(claims(role));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);

        mockMvc.perform(get("/api/v1/customers/me/profile")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/customers/me/profile")
                        .header("Authorization", "Bearer " + token)
                        .contentType(APPLICATION_JSON)
                        .content(validProfileUpdateJson()))
                .andExpect(status().isForbidden());

        verify(customerProfileService, never()).getProfile(any());
        verify(customerProfileService, never()).updateProfile(any(), any());
    }

    @Test
    void crossUserProfileRouteIsDeniedEvenForAuthenticatedCustomer() throws Exception {
        String token = "synthetic-customer";
        when(jwtService.validateToken(token)).thenReturn(claims("CUSTOMER"));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);

        mockMvc.perform(get("/api/v1/customers/99/profile")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/customers/99/profile")
                        .header("Authorization", "Bearer " + token)
                        .contentType(APPLICATION_JSON)
                        .content(validProfileUpdateJson()))
                .andExpect(status().isForbidden());
    }

    @Test
    void authenticatedCustomerReadsOwnProfileWithNoStoreHeader() throws Exception {
        String token = "synthetic-customer";
        when(jwtService.validateToken(token)).thenReturn(claims("CUSTOMER"));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);
        when(customerProfileService.getProfile(42L)).thenReturn(sampleProfileResponse());

        String response = mockMvc.perform(get("/api/v1/customers/me/profile")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.fullName").value("Synthetic Patient"))
                .andExpect(jsonPath("$.nic").value("912345678V"))
                .andExpect(jsonPath("$.dateOfBirth").value("1991-05-14"))
                .andExpect(jsonPath("$.gender").value("FEMALE"))
                .andExpect(jsonPath("$.phone").value("0771234567"))
                .andExpect(jsonPath("$.email").value("synthetic.customer@example.invalid"))
                .andExpect(jsonPath("$.address").value("123 Synthetic Road, Colombo"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertFalse(response.contains("passwordHash"));
        assertFalse(response.contains("Ciphertext"));
        assertFalse(response.contains("Hmac"));
        verify(customerProfileService).getProfile(42L);
    }

    @Test
    void authenticatedCustomerUpdatesOwnProfileIgnoringSuppliedUserIdOrRole() throws Exception {
        String token = "synthetic-customer";
        when(jwtService.validateToken(token)).thenReturn(claims("CUSTOMER"));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);
        CustomerProfileUpdateRequest expected = new CustomerProfileUpdateRequest(
                "Synthetic Patient",
                "912345678V",
                "1991-05-14",
                "FEMALE",
                "0771234567",
                "synthetic.customer@example.invalid",
                "123 Synthetic Road, Colombo");
        when(customerProfileService.updateProfile(42L, expected))
                .thenReturn(sampleProfileResponse());

        String bodyWithSpoofedId = validProfileUpdateJson().replace(
                "}",
                ",\"userId\":999,\"customerId\":999,\"role\":\"ADMIN\"}");

        mockMvc.perform(put("/api/v1/customers/me/profile")
                        .header("Authorization", "Bearer " + token)
                        .contentType(APPLICATION_JSON)
                        .content(bodyWithSpoofedId))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.fullName").value("Synthetic Patient"));

        verify(customerProfileService).updateProfile(42L, expected);
    }

    @Test
    void invalidProfileUpdateReturnsFieldErrorsWithoutCallingService() throws Exception {
        String token = "synthetic-customer";
        when(jwtService.validateToken(token)).thenReturn(claims("CUSTOMER"));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);

        String response = mockMvc.perform(put("/api/v1/customers/me/profile")
                        .header("Authorization", "Bearer " + token)
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"fullName":"A","nic":"bad-nic","dateOfBirth":"2099-01-01","gender":"INVALID","phone":"0112345678","email":"bad-email","address":"123"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.fullName").exists())
                .andExpect(jsonPath("$.fieldErrors.nic").exists())
                .andExpect(jsonPath("$.fieldErrors.dateOfBirth").exists())
                .andExpect(jsonPath("$.fieldErrors.gender").exists())
                .andExpect(jsonPath("$.fieldErrors.phone").exists())
                .andExpect(jsonPath("$.fieldErrors.email").exists())
                .andExpect(jsonPath("$.fieldErrors.address").exists())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertFalse(response.contains("bad-nic"));
        assertFalse(response.contains("bad-email"));
        verify(customerProfileService, never()).updateProfile(any(), any());
    }

    @Test
    void profileNotFoundAndConflictReturnSafeGenericErrors() throws Exception {
        String token = "synthetic-customer";
        when(jwtService.validateToken(token)).thenReturn(claims("CUSTOMER"));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);
        when(customerProfileService.getProfile(42L))
                .thenThrow(new CustomerProfileService.ProfileNotFoundException());
        when(customerProfileService.updateProfile(any(), any()))
                .thenThrow(new CustomerProfileService.ProfileConflictException());

        mockMvc.perform(get("/api/v1/customers/me/profile")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Customer profile was not found"));

        String conflictResponse = mockMvc.perform(put("/api/v1/customers/me/profile")
                        .header("Authorization", "Bearer " + token)
                        .contentType(APPLICATION_JSON)
                        .content(validProfileUpdateJson()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Profile could not be updated"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertFalse(conflictResponse.contains("912345678V"));
        assertFalse(conflictResponse.contains("synthetic.customer@example.invalid"));
    }

    @Test
    void publicDiscoveryEndpointsAreAccessibleAnonymouslyAndOmitRoomForOnlineSessions()
            throws Exception {
        when(publicDiscoveryService.listActiveSpecialisations()).thenReturn(List.of(
                new PublicSpecialisationResponse(1L, "Cardiology", "Heart care")));

        PublicSessionSummaryResponse onlineSummary = new PublicSessionSummaryResponse(
                20L,
                java.time.LocalDate.of(2026, 12, 12),
                java.time.LocalTime.of(18, 0),
                java.time.LocalTime.of(20, 0),
                "ONLINE",
                null,
                null,
                new java.math.BigDecimal("4000.00"),
                "OPEN",
                12,
                10,
                0,
                10,
                true,
                java.time.OffsetDateTime.parse("2026-12-12T17:30:00+05:30"));

        when(publicDiscoveryService.searchDoctors(
                        "Perera", "Cardiology", "2026-12-12", "ONLINE", 0, 10, "name_asc"))
                .thenReturn(new PublicDoctorSearchResponse(
                        List.of(new PublicDoctorDiscoveryItemResponse(
                                10L,
                                "Dr. Nimal Perera",
                                "SLMC-SYN-1001",
                                1L,
                                "Cardiology",
                                "MBBS, MD",
                                new java.math.BigDecimal("4500.00"),
                                "Fictional bio",
                                List.of(onlineSummary))),
                        0,
                        10,
                        1,
                        1,
                        false,
                        false));

        when(publicDiscoveryService.getPublicSession(20L))
                .thenReturn(new PublicSessionDetailResponse(
                        20L,
                        10L,
                        "Dr. Nimal Perera",
                        "SLMC-SYN-1001",
                        1L,
                        "Cardiology",
                        "MBBS, MD",
                        java.time.LocalDate.of(2026, 12, 12),
                        java.time.LocalTime.of(18, 0),
                        java.time.LocalTime.of(20, 0),
                        "ONLINE",
                        null,
                        null,
                        new java.math.BigDecimal("4000.00"),
                        "OPEN",
                        12,
                        10,
                        0,
                        10,
                        true,
                        java.time.OffsetDateTime.parse("2026-12-12T17:30:00+05:30")));

        mockMvc.perform(get("/api/v1/public/specialisations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Cardiology"));

        String doctorsResponse = mockMvc.perform(get("/api/v1/public/doctors")
                        .param("name", "Perera")
                        .param("specialisation", "Cardiology")
                        .param("date", "2026-12-12")
                        .param("sessionType", "ONLINE")
                        .param("page", "0")
                        .param("size", "10")
                        .param("sort", "name_asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].displayName").value("Dr. Nimal Perera"))
                .andExpect(jsonPath("$.items[0].sessions[0].roomNumber").doesNotExist())
                .andExpect(jsonPath("$.items[0].sessions[0].numbersRemaining").value(10))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertFalse(doctorsResponse.contains("passwordHash"));
        assertFalse(doctorsResponse.contains("email"));
        assertFalse(doctorsResponse.contains("nic"));

        mockMvc.perform(get("/api/v1/public/sessions/20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionType").value("ONLINE"))
                .andExpect(jsonPath("$.roomNumber").doesNotExist())
                .andExpect(jsonPath("$.numbersRemaining").value(10));
    }

    @Test
    void publicDiscoveryReturnsBadRequestForInvalidFiltersAndNotFoundForMissingSession()
            throws Exception {
        when(publicDiscoveryService.searchDoctors(any(), any(), any(), any(), any(), any(), any()))
                .thenThrow(new PublicDiscoveryService.InvalidDiscoveryFilterException(
                        "Session type must be PHYSICAL or ONLINE"));
        when(publicDiscoveryService.getPublicSession(999L))
                .thenThrow(new PublicDiscoveryService.SessionNotFoundException());

        mockMvc.perform(get("/api/v1/public/doctors").param("sessionType", "INVALID"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Session type must be PHYSICAL or ONLINE"));

        mockMvc.perform(get("/api/v1/public/sessions/999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Session was not found"));

        mockMvc.perform(get("/api/v1/public/sessions/not-a-number"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void appointmentBookingRequiresAuthenticatedCustomerRole() throws Exception {
        mockMvc.perform(post("/api/v1/appointments")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"sessionId":20,"reason":"Synthetic visit reason"}
                                """))
                .andExpect(status().isUnauthorized());

        verify(appointmentBookingService, never()).bookAppointment(any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "DOCTOR", "MANAGER"})
    void nonCustomerRolesAreDeniedAppointmentBooking(String role) throws Exception {
        String token = "synthetic-" + role;
        when(jwtService.validateToken(token)).thenReturn(claims(role));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);

        mockMvc.perform(post("/api/v1/appointments")
                        .header("Authorization", "Bearer " + token)
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"sessionId":20,"reason":"Synthetic visit reason"}
                                """))
                .andExpect(status().isForbidden());

        verify(appointmentBookingService, never()).bookAppointment(any(), any());
    }

    @Test
    void authenticatedCustomerBooksAppointmentIgnoringSpoofedPatientIdAndNotEchoingReason()
            throws Exception {
        String token = "synthetic-customer";
        when(jwtService.validateToken(token)).thenReturn(claims("CUSTOMER"));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);

        AppointmentBookingRequest expectedRequest =
                new AppointmentBookingRequest(20L, "Synthetic private symptom note");
        when(appointmentBookingService.bookAppointment(42L, expectedRequest))
                .thenReturn(new AppointmentBookingResponse(
                        501L,
                        "MC-20261210-20-04-ABC123",
                        20L,
                        10L,
                        "Dr. Nimal Perera",
                        "Cardiology",
                        java.time.LocalDate.of(2026, 12, 10),
                        java.time.LocalTime.of(10, 0),
                        java.time.LocalTime.of(12, 0),
                        "PHYSICAL",
                        "C-204",
                        "2nd Floor",
                        4,
                        java.time.LocalTime.of(10, 30),
                        java.time.OffsetDateTime.parse("2026-12-10T10:30:00+05:30"),
                        new java.math.BigDecimal("4500.00"),
                        "BOOKED",
                        "PENDING",
                        java.time.OffsetDateTime.parse("2026-12-10T08:00:00+05:30")));

        String response = mockMvc.perform(post("/api/v1/appointments")
                        .header("Authorization", "Bearer " + token)
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"sessionId":20,"reason":"Synthetic private symptom note","patientId":999,"userId":999,"appointmentNumber":1,"status":"PAID"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.appointmentId").value(501))
                .andExpect(jsonPath("$.bookingReference").value("MC-20261210-20-04-ABC123"))
                .andExpect(jsonPath("$.appointmentNumber").value(4))
                .andExpect(jsonPath("$.roomNumber").value("C-204"))
                .andExpect(jsonPath("$.status").value("BOOKED"))
                .andExpect(jsonPath("$.paymentStatus").value("PENDING"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertFalse(response.contains("Synthetic private symptom note"));
        assertFalse(response.contains("reasonCiphertext"));
        verify(appointmentBookingService).bookAppointment(42L, expectedRequest);
    }

    @Test
    void invalidBookingPayloadAndConflictsReturnExpectedStatusCodes() throws Exception {
        String token = "synthetic-customer";
        when(jwtService.validateToken(token)).thenReturn(claims("CUSTOMER"));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);

        mockMvc.perform(post("/api/v1/appointments")
                        .header("Authorization", "Bearer " + token)
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"sessionId":0,"reason":"ab"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.sessionId").exists())
                .andExpect(jsonPath("$.fieldErrors.reason").exists());

        when(appointmentBookingService.bookAppointment(any(), any()))
                .thenThrow(new AppointmentBookingService.SessionFullException());

        mockMvc.perform(post("/api/v1/appointments")
                        .header("Authorization", "Bearer " + token)
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"sessionId":20,"reason":"Valid synthetic reason"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("This session is full"));
    }

    @Test
    void customerAppointmentHistoryRequiresCustomerRoleAndEnforcesOwnership() throws Exception {
        mockMvc.perform(get("/api/v1/appointments/me"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/appointments/me/501"))
                .andExpect(status().isUnauthorized());

        String managerToken = "synthetic-manager";
        when(jwtService.validateToken(managerToken)).thenReturn(claims("MANAGER"));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);

        mockMvc.perform(get("/api/v1/appointments/me")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/appointments/me/501")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isForbidden());

        verify(customerAppointmentQueryService, never()).listMyAppointments(any(), any(), any(), any());
        verify(customerAppointmentQueryService, never()).getMyAppointmentDetail(any(), any());
    }

    @Test
    void authenticatedCustomerReadsOwnAppointmentHistoryQueueAndDetail() throws Exception {
        String token = "synthetic-customer";
        when(jwtService.validateToken(token)).thenReturn(claims("CUSTOMER"));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);

        CustomerAppointmentSummaryResponse item = new CustomerAppointmentSummaryResponse(
                501L,
                "MC-20261210-20-04-ABC123",
                20L,
                10L,
                "Dr. Nimal Perera",
                "Cardiology",
                java.time.LocalDate.of(2026, 12, 10),
                java.time.LocalTime.of(10, 0),
                java.time.LocalTime.of(12, 0),
                "PHYSICAL",
                "C-204",
                "2nd Floor",
                4,
                java.time.LocalTime.of(10, 30),
                java.time.OffsetDateTime.parse("2026-12-10T10:30:00+05:30"),
                new java.math.BigDecimal("4500.00"),
                "BOOKED",
                "PENDING",
                "IN_PROGRESS",
                0,
                2,
                1,
                java.time.OffsetDateTime.parse("2026-12-09T08:00:00+05:30"),
                null);

        when(customerAppointmentQueryService.listMyAppointments(42L, "upcoming", 0, 10))
                .thenReturn(new CustomerAppointmentPageResponse(
                        List.of(item), "upcoming", 0, 10, 1, 1, false, false, 3, 1, 2, 2));

        when(customerAppointmentQueryService.getMyAppointmentDetail(42L, 501L))
                .thenReturn(new CustomerAppointmentDetailResponse(
                        501L,
                        "MC-20261210-20-04-ABC123",
                        20L,
                        10L,
                        "Dr. Nimal Perera",
                        "SLMC-SYN-1001",
                        "Cardiology",
                        "MBBS, MD",
                        java.time.LocalDate.of(2026, 12, 10),
                        java.time.LocalTime.of(10, 0),
                        java.time.LocalTime.of(12, 0),
                        "PHYSICAL",
                        "C-204",
                        "2nd Floor",
                        4,
                        java.time.LocalTime.of(10, 30),
                        java.time.OffsetDateTime.parse("2026-12-10T10:30:00+05:30"),
                        new java.math.BigDecimal("4500.00"),
                        "BOOKED",
                        "PENDING",
                        "IN_PROGRESS",
                        0,
                        2,
                        1,
                        "Synthetic own reason",
                        java.time.OffsetDateTime.parse("2026-12-09T08:00:00+05:30"),
                        null));

        when(customerAppointmentQueryService.getMyAppointmentDetail(42L, 999L))
                .thenThrow(new CustomerAppointmentQueryService.AppointmentNotFoundException());

        mockMvc.perform(get("/api/v1/appointments/me")
                        .header("Authorization", "Bearer " + token)
                        .param("view", "upcoming")
                        .param("page", "0")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.items[0].nowServingNumber").value(2))
                .andExpect(jsonPath("$.items[0].patientsAhead").value(1))
                .andExpect(jsonPath("$.upcomingCount").value(1));

        mockMvc.perform(get("/api/v1/appointments/me/501")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reason").value("Synthetic own reason"));

        mockMvc.perform(get("/api/v1/appointments/me/999")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Appointment was not found"));
    }

    @Test
    void appointmentCancellationRequiresAuthenticatedCustomerRole() throws Exception {
        mockMvc.perform(post("/api/v1/appointments/me/501/cancel"))
                .andExpect(status().isUnauthorized());

        String doctorToken = "synthetic-doctor";
        when(jwtService.validateToken(doctorToken)).thenReturn(claims("DOCTOR"));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);

        mockMvc.perform(post("/api/v1/appointments/me/501/cancel")
                        .header("Authorization", "Bearer " + doctorToken))
                .andExpect(status().isForbidden());

        verify(appointmentCancellationService, never()).cancelMyAppointment(any(), any());
    }

    @Test
    void authenticatedCustomerCancelsOwnAppointmentAndReceivesConflictOrNotFoundAppropriately()
            throws Exception {
        String token = "synthetic-customer";
        when(jwtService.validateToken(token)).thenReturn(claims("CUSTOMER"));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);

        when(appointmentCancellationService.cancelMyAppointment(42L, 501L))
                .thenReturn(new AppointmentCancellationResponse(
                        501L,
                        "MC-20261210-20-04-ABC123",
                        20L,
                        4,
                        "CANCELLED",
                        "PENDING",
                        java.time.OffsetDateTime.parse("2026-12-10T06:30:00+05:30")));
        when(appointmentCancellationService.cancelMyAppointment(42L, 502L))
                .thenThrow(new AppointmentCancellationService.PaidAppointmentCancellationException());
        when(appointmentCancellationService.cancelMyAppointment(42L, 999L))
                .thenThrow(new AppointmentCancellationService.AppointmentNotFoundException());

        mockMvc.perform(post("/api/v1/appointments/me/501/cancel")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.appointmentNumber").value(4));

        mockMvc.perform(post("/api/v1/appointments/me/502/cancel")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Paid appointments cannot be cancelled online"));

        mockMvc.perform(post("/api/v1/appointments/me/999/cancel")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Appointment was not found"));
    }

    @Test
    void customerConsultationEndpointsRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/appointments/me/501/consultation"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/appointments/me/501/consultation/messages")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"content":"Hello doctor"}
                                """))
                .andExpect(status().isUnauthorized());

        verify(consultationRoomService, never()).getCustomerConsultationRoom(any(), any());
        verify(consultationRoomService, never()).sendConsultationMessage(any(), any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "DOCTOR", "MANAGER"})
    void nonCustomerRolesAreDeniedCustomerConsultationEndpoints(String role) throws Exception {
        String token = "synthetic-" + role;
        when(jwtService.validateToken(token)).thenReturn(claims(role));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);

        mockMvc.perform(get("/api/v1/appointments/me/501/consultation")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/appointments/me/501/consultation/messages")
                        .header("Authorization", "Bearer " + token)
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"content":"Hello doctor"}
                                """))
                .andExpect(status().isForbidden());

        verify(consultationRoomService, never()).getCustomerConsultationRoom(any(), any());
        verify(consultationRoomService, never()).sendConsultationMessage(any(), any(), any(), any());
    }

    @Test
    void authenticatedCustomerReadsConsultationRoomAndSendsValidatedMessageWithNoStore()
            throws Exception {
        String token = "synthetic-customer";
        when(jwtService.validateToken(token)).thenReturn(claims("CUSTOMER"));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);

        ConsultationChatMessageResponse existingMessage = new ConsultationChatMessageResponse(
                801L,
                501L,
                "DOCTOR",
                "Dr. Synthetic Specialist",
                false,
                "Good evening, how can I help?",
                java.time.OffsetDateTime.parse("2026-12-12T18:06:00+05:30"));
        CustomerConsultationRoomResponse room = new CustomerConsultationRoomResponse(
                501L,
                "MC-20261212-20-01-SYNTH",
                "Dr. Synthetic Specialist",
                "Cardiology",
                java.time.LocalDate.of(2026, 12, 12),
                java.time.LocalTime.of(18, 0),
                java.time.LocalTime.of(20, 0),
                "ONLINE",
                "IN_PROGRESS",
                "OPEN",
                true,
                true,
                java.time.OffsetDateTime.parse("2026-12-12T18:05:00+05:30"),
                null,
                List.of(existingMessage));
        ConsultationChatMessageResponse createdMessage = new ConsultationChatMessageResponse(
                901L,
                501L,
                "CUSTOMER",
                "You",
                true,
                "Mild cough for two days.",
                java.time.OffsetDateTime.parse("2026-12-12T18:10:00+05:30"));

        when(consultationRoomService.getCustomerConsultationRoom(42L, 501L)).thenReturn(room);
        when(consultationRoomService.sendConsultationMessage(
                42L, "CUSTOMER", 501L, "Mild cough for two days."))
                .thenReturn(createdMessage);

        String roomBody = mockMvc.perform(get("/api/v1/appointments/me/501/consultation")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.roomStatus").value("OPEN"))
                .andExpect(jsonPath("$.canSendMessages").value(true))
                .andExpect(jsonPath("$.messages[0].content").value("Good evening, how can I help?"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertFalse(roomBody.contains("Ciphertext"));

        mockMvc.perform(post("/api/v1/appointments/me/501/consultation/messages")
                        .header("Authorization", "Bearer " + token)
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"content":"  Mild cough for two days.  ","senderUserId":999,"role":"DOCTOR"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.messageId").value(901))
                .andExpect(jsonPath("$.content").value("Mild cough for two days."));

        verify(consultationRoomService).sendConsultationMessage(
                42L, "CUSTOMER", 501L, "Mild cough for two days.");
    }

    @Test
    void customerConsultationHandlesValidationErrorsAndRoomStateConflictsSafely()
            throws Exception {
        String token = "synthetic-customer";
        when(jwtService.validateToken(token)).thenReturn(claims("CUSTOMER"));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);

        String overLimit = "s".repeat(1001);
        String overLimitResponse = mockMvc.perform(post("/api/v1/appointments/me/501/consultation/messages")
                        .header("Authorization", "Bearer " + token)
                        .contentType(APPLICATION_JSON)
                        .content("{\"content\":\"" + overLimit + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.content").exists())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertFalse(overLimitResponse.contains(overLimit));

        mockMvc.perform(post("/api/v1/appointments/me/501/consultation/messages")
                        .header("Authorization", "Bearer " + token)
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"content":"   "}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.content").exists());

        verify(consultationRoomService, never()).sendConsultationMessage(any(), any(), any(), any());

        when(consultationRoomService.sendConsultationMessage(42L, "CUSTOMER", 502L, "Hello"))
                .thenThrow(new ConsultationRoomService.ConsultationEndedException());
        when(consultationRoomService.getCustomerConsultationRoom(42L, 999L))
                .thenThrow(new ConsultationRoomService.AppointmentNotFoundException());
        when(consultationRoomService.getCustomerConsultationRoom(42L, 503L))
                .thenThrow(new org.springframework.security.access.AccessDeniedException("Access denied"));

        mockMvc.perform(post("/api/v1/appointments/me/502/consultation/messages")
                        .header("Authorization", "Bearer " + token)
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"content":"Hello"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.error").value("This consultation has ended and is now read-only"));

        mockMvc.perform(get("/api/v1/appointments/me/999/consultation")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Appointment was not found"));

        mockMvc.perform(get("/api/v1/appointments/me/503/consultation")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("Access denied"));
    }

    @Test
    void consultationSummaryAndFeedbackEndpointsRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/appointments/me/501/consultation/summary"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/appointments/me/501/feedback"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/appointments/me/501/feedback")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"rating":5,"comment":"Helpful visit"}
                                """))
                .andExpect(status().isUnauthorized());

        verify(consultationSummaryService, never())
                .getConsultationSummary(any(), any(), any(), any());
        verify(customerFeedbackService, never()).getMyFeedback(any(), any());
        verify(customerFeedbackService, never()).submitMyFeedback(any(), any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "DOCTOR", "MANAGER"})
    void nonCustomerRolesAreDeniedCustomerSummaryAndFeedbackEndpoints(String role)
            throws Exception {
        String token = "synthetic-" + role;
        when(jwtService.validateToken(token)).thenReturn(claims(role));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);

        mockMvc.perform(get("/api/v1/appointments/me/501/consultation/summary")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/appointments/me/501/feedback")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/appointments/me/501/feedback")
                        .header("Authorization", "Bearer " + token)
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"rating":5,"comment":"Helpful visit"}
                                """))
                .andExpect(status().isForbidden());

        verify(consultationSummaryService, never())
                .getConsultationSummary(any(), any(), any(), any());
        verify(customerFeedbackService, never()).getMyFeedback(any(), any());
        verify(customerFeedbackService, never()).submitMyFeedback(any(), any(), any(), any());
    }

    @Test
    void authenticatedCustomerReadsSummaryAndSubmitsSingleValidatedFeedbackWithNoStore()
            throws Exception {
        String token = "synthetic-customer";
        when(jwtService.validateToken(token)).thenReturn(claims("CUSTOMER"));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);

        CustomerConsultationSummaryResponse summary = new CustomerConsultationSummaryResponse(
                501L,
                "MC-20261212-20-04-SYNTH",
                4,
                "Synthetic Patient",
                "Dr. Synthetic Specialist",
                "SLMC-99881",
                "Cardiology",
                java.time.LocalDate.of(2026, 12, 12),
                java.time.LocalTime.of(18, 0),
                java.time.LocalTime.of(20, 0),
                "PHYSICAL",
                "COMPLETED",
                java.time.OffsetDateTime.parse("2026-12-12T18:10:00+05:30"),
                java.time.OffsetDateTime.parse("2026-12-12T18:25:00+05:30"),
                "Mild seasonal rhinitis",
                "Stay hydrated",
                "Cetirizine 10mg nightly",
                false);
        CustomerFeedbackResponse emptyFeedback = new CustomerFeedbackResponse(
                501L, "Dr. Synthetic Specialist", false, null, null, null, null, null);
        CustomerFeedbackResponse createdFeedback = new CustomerFeedbackResponse(
                501L,
                "Dr. Synthetic Specialist",
                true,
                701L,
                5,
                "Very attentive doctor",
                "PENDING",
                java.time.OffsetDateTime.parse("2026-12-12T19:30:00+05:30"));

        when(consultationSummaryService.getConsultationSummary(
                org.mockito.ArgumentMatchers.eq(42L),
                org.mockito.ArgumentMatchers.eq("CUSTOMER"),
                org.mockito.ArgumentMatchers.eq(501L),
                any()))
                .thenReturn(summary);
        when(customerFeedbackService.getMyFeedback(42L, 501L)).thenReturn(emptyFeedback);
        when(customerFeedbackService.submitMyFeedback(42L, 501L, 5, "Very attentive doctor"))
                .thenReturn(createdFeedback);

        String summaryBody = mockMvc.perform(get("/api/v1/appointments/me/501/consultation/summary")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.diagnosis").value("Mild seasonal rhinitis"))
                .andExpect(jsonPath("$.prescription").value("Cetirizine 10mg nightly"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertFalse(summaryBody.contains("Ciphertext"));

        mockMvc.perform(get("/api/v1/appointments/me/501/feedback")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.submitted").value(false));

        mockMvc.perform(post("/api/v1/appointments/me/501/feedback")
                        .header("Authorization", "Bearer " + token)
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"rating":5,"comment":"  Very attentive doctor  ","doctorId":99,"status":"approved"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.feedbackId").value(701))
                .andExpect(jsonPath("$.status").value("PENDING"));

        verify(customerFeedbackService).submitMyFeedback(42L, 501L, 5, "Very attentive doctor");
    }

    @Test
    void customerSummaryAndFeedbackRejectInvalidRatingsOverLengthCommentsAndConflicts()
            throws Exception {
        String token = "synthetic-customer";
        when(jwtService.validateToken(token)).thenReturn(claims("CUSTOMER"));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);

        String overLimit = "f".repeat(1001);
        mockMvc.perform(post("/api/v1/appointments/me/501/feedback")
                        .header("Authorization", "Bearer " + token)
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"rating":0,"comment":"Bad rating"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.rating").exists());

        String longCommentResponse = mockMvc.perform(post("/api/v1/appointments/me/501/feedback")
                        .header("Authorization", "Bearer " + token)
                        .contentType(APPLICATION_JSON)
                        .content("{\"rating\":5,\"comment\":\"" + overLimit + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.comment").exists())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertFalse(longCommentResponse.contains(overLimit));

        verify(customerFeedbackService, never()).submitMyFeedback(any(), any(), any(), any());

        when(consultationSummaryService.getConsultationSummary(
                org.mockito.ArgumentMatchers.eq(42L),
                org.mockito.ArgumentMatchers.eq("CUSTOMER"),
                org.mockito.ArgumentMatchers.eq(502L),
                any()))
                .thenThrow(new ConsultationSummaryService.ConsultationNotCompletedException());
        when(customerFeedbackService.submitMyFeedback(42L, 501L, 5, null))
                .thenThrow(new CustomerFeedbackService.DuplicateFeedbackException());

        mockMvc.perform(get("/api/v1/appointments/me/502/consultation/summary")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isConflict())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.error")
                        .value("Consultation summary is available only after the appointment is completed"));

        mockMvc.perform(post("/api/v1/appointments/me/501/feedback")
                        .header("Authorization", "Bearer " + token)
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"rating":5}
                                """))
                .andExpect(status().isConflict())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.error")
                        .value("Feedback has already been submitted for this appointment"));
    }

    @Test
    void customerNotificationEndpointsRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/notifications/me"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/notifications/me/701/read"))
                .andExpect(status().isUnauthorized());

        verify(customerNotificationService, never())
                .listMyNotifications(any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyBoolean());
        verify(customerNotificationService, never()).markAsRead(any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "DOCTOR", "MANAGER"})
    void nonCustomerRolesAreDeniedCustomerNotificationEndpoints(String role) throws Exception {
        String token = "synthetic-" + role;
        when(jwtService.validateToken(token)).thenReturn(claims(role));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);

        mockMvc.perform(get("/api/v1/notifications/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/notifications/me/701/read")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());

        verify(customerNotificationService, never())
                .listMyNotifications(any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyBoolean());
        verify(customerNotificationService, never()).markAsRead(any(), any());
    }

    @Test
    void authenticatedCustomerListsNotificationsAndMarksOwnNotificationReadWithNoStore()
            throws Exception {
        String token = "synthetic-customer";
        when(jwtService.validateToken(token)).thenReturn(claims("CUSTOMER"));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);

        CustomerNotificationResponse unreadItem = new CustomerNotificationResponse(
                701L,
                "APPOINTMENT_CALLED",
                "It is now your turn for appointment #4.",
                false,
                java.time.OffsetDateTime.parse("2026-12-12T18:30:00+05:30"));
        CustomerNotificationResponse readItem = new CustomerNotificationResponse(
                701L,
                "APPOINTMENT_CALLED",
                "It is now your turn for appointment #4.",
                true,
                java.time.OffsetDateTime.parse("2026-12-12T18:30:00+05:30"));
        CustomerNotificationPageResponse page = new CustomerNotificationPageResponse(
                List.of(unreadItem), 0, 10, 1, 1, false, false, 1);

        when(customerNotificationService.listMyNotifications(42L, 0, 10, false)).thenReturn(page);
        when(customerNotificationService.markAsRead(42L, 701L)).thenReturn(readItem);
        when(customerNotificationService.markAsRead(42L, 702L))
                .thenThrow(new org.springframework.security.access.AccessDeniedException("Access denied"));
        when(customerNotificationService.markAsRead(42L, 999L))
                .thenThrow(new CustomerNotificationService.NotificationNotFoundException());

        mockMvc.perform(get("/api/v1/notifications/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.unreadCount").value(1))
                .andExpect(jsonPath("$.items[0].notificationId").value(701));

        mockMvc.perform(post("/api/v1/notifications/me/701/read")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.read").value(true));

        mockMvc.perform(post("/api/v1/notifications/me/702/read")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("Access denied"));

        mockMvc.perform(post("/api/v1/notifications/me/999/read")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Notification was not found"));
    }

    @Test
    void customerDashboardRequiresAuthenticationAndDeniesCrossUserPaths() throws Exception {
        mockMvc.perform(get("/api/v1/customers/me/dashboard"))
                .andExpect(status().isUnauthorized());

        String token = "synthetic-customer";
        when(jwtService.validateToken(token)).thenReturn(claims("CUSTOMER"));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);

        mockMvc.perform(get("/api/v1/customers/99/dashboard")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());

        verify(customerDashboardService, never()).getMyDashboard(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "DOCTOR", "MANAGER"})
    void nonCustomerRolesAreDeniedCustomerDashboard(String role) throws Exception {
        String token = "synthetic-" + role;
        when(jwtService.validateToken(token)).thenReturn(claims(role));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);

        mockMvc.perform(get("/api/v1/customers/me/dashboard")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());

        verify(customerDashboardService, never()).getMyDashboard(any());
    }

    @Test
    void authenticatedCustomerReadsBackendCalculatedDashboardWithNoStore() throws Exception {
        String token = "synthetic-customer";
        when(jwtService.validateToken(token)).thenReturn(claims("CUSTOMER"));
        when(revokedTokenService.isRevoked("synthetic-jti")).thenReturn(false);

        CustomerDashboardResponse dashboard = new CustomerDashboardResponse(
                6L, 1L, 3L, 1L, 2L, 2L, List.of(), List.of(), List.of());
        when(customerDashboardService.getMyDashboard(42L)).thenReturn(dashboard);

        String body = mockMvc.perform(get("/api/v1/customers/me/dashboard")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.totalAppointments").value(6))
                .andExpect(jsonPath("$.upcomingAppointments").value(1))
                .andExpect(jsonPath("$.completedAppointments").value(3))
                .andExpect(jsonPath("$.cancelledAppointments").value(1))
                .andExpect(jsonPath("$.consultedDoctors").value(2))
                .andExpect(jsonPath("$.unreadNotifications").value(2))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertFalse(body.contains("diagnosis"));
        assertFalse(body.contains("prescription"));
        assertFalse(body.contains("Ciphertext"));
        verify(customerDashboardService).getMyDashboard(42L);
    }

    private static CustomerProfileResponse sampleProfileResponse() {
        return new CustomerProfileResponse(
                "Synthetic Patient",
                "912345678V",
                "1991-05-14",
                "FEMALE",
                "0771234567",
                "synthetic.customer@example.invalid",
                "123 Synthetic Road, Colombo");
    }

    private static String validProfileUpdateJson() {
        return """
                {"fullName":"Synthetic Patient","nic":"912345678V","dateOfBirth":"1991-05-14","gender":"FEMALE","phone":"0771234567","email":"synthetic.customer@example.invalid","address":"123 Synthetic Road, Colombo"}
                """.trim();
    }

    private static JWTClaimsSet claims(String role) {
        return new JWTClaimsSet.Builder()
                .subject("42")
                .jwtID("synthetic-jti")
                .expirationTime(Date.from(TOKEN_EXPIRES_AT))
                .claim("role", role)
                .build();
    }

    private static RegistrationRequest validRegistrationRequest() {
        return new RegistrationRequest(
                "Synthetic Patient",
                "912345678V",
                "1991-05-14",
                "FEMALE",
                "0771234567",
                "synthetic.customer@example.invalid",
                "123 Synthetic Road, Colombo",
                "Synthetic-Password1");
    }

    private static String validRegistrationJson() {
        return """
                {"fullName":"Synthetic Patient","nic":"912345678V","dateOfBirth":"1991-05-14","gender":"FEMALE","phone":"0771234567","email":"synthetic.customer@example.invalid","address":"123 Synthetic Road, Colombo","password":"Synthetic-Password1"}
                """.trim();
    }

    private static String validRegistrationJsonWithOverrides(String field, String value) {
        String fullName = "fullName".equals(field) ? value : "Synthetic Patient";
        String nic = "nic".equals(field) ? value : "912345678V";
        String dateOfBirth = "dateOfBirth".equals(field) ? value : "1991-05-14";
        String gender = "gender".equals(field) ? value : "FEMALE";
        String phone = "phone".equals(field) ? value : "0771234567";
        String email = "email".equals(field) ? value : "synthetic.customer@example.invalid";
        String address = "address".equals(field) ? value : "123 Synthetic Road, Colombo";
        String password = "password".equals(field) ? value : "Synthetic-Password1";

        return """
                {"fullName":"%s","nic":"%s","dateOfBirth":"%s","gender":"%s","phone":"%s","email":"%s","address":"%s","password":"%s"}
                """.formatted(fullName, nic, dateOfBirth, gender, phone, email, address, password).trim();
    }
}
