package com.medichannel.backend.controller;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.medichannel.backend.config.SecurityConfig;
import com.medichannel.backend.repository.UserRepository;
import com.medichannel.backend.dto.LoginRequest;
import com.medichannel.backend.exception.PasswordComplexityException;
import com.medichannel.backend.service.AuthenticationService;
import com.medichannel.backend.service.CustomerRegistrationService;
import com.medichannel.backend.service.JwtService;
import com.medichannel.backend.service.RevokedTokenService;
import com.medichannel.backend.service.StaffPasswordService;
import com.medichannel.backend.service.UserCreationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** AD-03: first-login password change endpoint and the login "change required" response. */
@WebMvcTest(controllers = {FirstLoginPasswordController.class, AuthenticationController.class})
@Import(SecurityConfig.class)
@ExtendWith(OutputCaptureExtension.class)
class FirstLoginPasswordControllerTest {

    private static final String URL = "/api/v1/auth/first-login-password";
    private static final String EMAIL = "synthetic.doctor@example.invalid";
    private static final String TEMPORARY = "Synthetic-Temp-1!";
    private static final String NEW_PASSWORD = "Synthetic-New-Password2";
    private static final String BODY = """
            {"email":"%s","temporaryPassword":"%s","newPassword":"%s"}
            """.formatted(EMAIL, TEMPORARY, NEW_PASSWORD);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private StaffPasswordService staffPasswordService;

    @MockitoBean
    private AuthenticationService authenticationService;

    @MockitoBean
    private UserCreationService userCreationService;

    @MockitoBean
    private CustomerRegistrationService customerRegistrationService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private RevokedTokenService revokedTokenService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @MockitoBean
    private UserRepository userRepository;

    @Test
    void anonymousCanChangeTemporaryPassword(CapturedOutput output) throws Exception {
        mockMvc.perform(post(URL).contentType(APPLICATION_JSON).content(BODY))
                .andExpect(status().isNoContent());

        verify(staffPasswordService).completeFirstLoginChange(EMAIL, TEMPORARY, NEW_PASSWORD);
        assertFalse(output.getAll().contains(TEMPORARY));
        assertFalse(output.getAll().contains(NEW_PASSWORD));
    }

    @Test
    void invalidCredentialsReturnGenericUnauthorized() throws Exception {
        doThrow(new BadCredentialsException("x"))
                .when(staffPasswordService).completeFirstLoginChange(EMAIL, TEMPORARY, NEW_PASSWORD);

        String response = mockMvc.perform(post(URL).contentType(APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Invalid email or password"))
                .andReturn().getResponse().getContentAsString();

        assertNoEcho(response);
    }

    @Test
    void weakOrReusedNewPasswordReturnsBadRequest() throws Exception {
        doThrow(new PasswordComplexityException())
                .when(staffPasswordService).completeFirstLoginChange(EMAIL, TEMPORARY, NEW_PASSWORD);
        String response = mockMvc.perform(post(URL).contentType(APPLICATION_JSON).content(BODY))
                .andExpect(status().isBadRequest())
                .andReturn().getResponse().getContentAsString();
        assertNoEcho(response);

        doThrow(new StaffPasswordService.NewPasswordReusedException())
                .when(staffPasswordService).completeFirstLoginChange(EMAIL, TEMPORARY, NEW_PASSWORD);
        mockMvc.perform(post(URL).contentType(APPLICATION_JSON).content(BODY))
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{", "{\"email\":\"a@example.invalid\",\"temporaryPassword\":\"x\"}"})
    void malformedBodiesAreRejectedWithoutCallingService(String body) throws Exception {
        mockMvc.perform(post(URL).contentType(APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());

        verify(staffPasswordService, never()).completeFirstLoginChange(any(), any(), any());
    }

    @Test
    void otherMethodsAreDenied() throws Exception {
        mockMvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }

    @Test
    void loginWithValidTemporaryPasswordReturnsChangeRequiredWithoutToken() throws Exception {
        when(authenticationService.authenticate(new LoginRequest(EMAIL, TEMPORARY)))
                .thenThrow(new StaffPasswordService.PasswordChangeRequiredException());

        String response = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"%s"}
                                """.formatted(EMAIL, TEMPORARY)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"))
                .andExpect(jsonPath("$.token").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        assertNoEcho(response);
    }

    private static void assertNoEcho(String response) {
        assertFalse(response.contains(EMAIL));
        assertFalse(response.contains(TEMPORARY));
        assertFalse(response.contains(NEW_PASSWORD));
    }
}
