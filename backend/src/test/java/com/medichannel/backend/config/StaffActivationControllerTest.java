package com.medichannel.backend.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.medichannel.backend.controller.StaffActivationController;
import com.medichannel.backend.config.RateLimitWebMvcConfiguration;
import com.medichannel.backend.dto.ActivateStaffRequest;
import com.medichannel.backend.exception.PasswordComplexityException;
import com.medichannel.backend.repository.UserRepository;
import com.medichannel.backend.service.RateLimitEnforcementService;
import com.medichannel.backend.service.RateLimitExceededException;
import com.medichannel.backend.service.RateLimitPurpose;
import com.medichannel.backend.service.RateLimitStoreUnavailableException;
import com.medichannel.backend.service.StaffActivationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.core.userdetails.UserDetailsService;

@WebMvcTest(StaffActivationController.class)
@Import({SecurityConfig.class, RateLimitWebMvcConfiguration.class})
class StaffActivationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private StaffActivationService staffActivationService;

    @MockitoBean
    private RateLimitEnforcementService rateLimitEnforcementService;

    @MockitoBean
    private com.medichannel.backend.service.JwtService jwtService;

    @MockitoBean
    private com.medichannel.backend.service.RevokedTokenService revokedTokenService;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @Test
    void publicActivationReturnsNoContentAndNoStoreWithoutTokenOrCookie() throws Exception {
        var result = mockMvc.perform(post("/api/v1/auth/activate-staff")
                        .with(request -> {
                            request.setRemoteAddr("198.51.100.27");
                            return request;
                        })
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {
                                  "email":"staff@example.invalid",
                                  "activationCode":"synthetic-code",
                                  "password":"Permanent-Password1"
                                }
                                """))
                .andExpect(status().isNoContent())
                .andExpect(header().string(
                        "Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andReturn();

        assertFalse(result.getResponse().getContentAsString().contains("token"));
        assertFalse(result.getResponse().getCookies().length > 0);
        verify(staffActivationService).activate(
                new ActivateStaffRequest(
                        "staff@example.invalid",
                        "synthetic-code",
                        "Permanent-Password1"));
        verify(rateLimitEnforcementService).check(
                RateLimitPurpose.ACTIVATION_ATTEMPT,
                "source-ip:c633641b");
    }

    @Test
    void invalidActivationReturnsGenericNoStoreBadRequest() throws Exception {
        org.mockito.Mockito.doThrow(
                        new StaffActivationService.InvalidStaffActivationException())
                .when(staffActivationService)
                .activate(any(ActivateStaffRequest.class));

        mockMvc.perform(post("/api/v1/auth/activate-staff")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {
                                  "email":"unknown@example.invalid",
                                  "activationCode":"wrong-code",
                                  "password":"Permanent-Password1"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(header().string(
                        "Cache-Control", org.hamcrest.Matchers.containsString("no-store")));
    }

    @Test
    void invalidPasswordReturnsSafeBadRequestAndNoStore() throws Exception {
        org.mockito.Mockito.doThrow(new PasswordComplexityException())
                .when(staffActivationService)
                .activate(any(ActivateStaffRequest.class));

        String response = mockMvc.perform(post("/api/v1/auth/activate-staff")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {
                                  "email":"staff@example.invalid",
                                  "activationCode":"synthetic-code",
                                  "password":"weak"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(header().string(
                        "Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertFalse(response.contains("weak"));
    }

    @Test
    void missingAndMalformedFieldsReturnNoStoreBadRequestWithoutServiceCall() throws Exception {
        mockMvc.perform(post("/api/v1/auth/activate-staff")
                        .contentType(APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(header().string(
                        "Cache-Control", org.hamcrest.Matchers.containsString("no-store")));

        mockMvc.perform(post("/api/v1/auth/activate-staff")
                        .contentType(APPLICATION_JSON)
                        .content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(header().string(
                        "Cache-Control", org.hamcrest.Matchers.containsString("no-store")));

        verify(staffActivationService, never()).activate(any());
        org.mockito.Mockito.verify(rateLimitEnforcementService, org.mockito.Mockito.times(2))
                .check(RateLimitPurpose.ACTIVATION_ATTEMPT, "source-ip:7f000001");
    }

    @Test
    void forwardedHeadersDoNotChangeTheSocketPeerRateLimitScope() throws Exception {
        for (String forwardedAddress : new String[] {"203.0.113.1", "198.51.100.99"}) {
            mockMvc.perform(post("/api/v1/auth/activate-staff")
                            .header("X-Forwarded-For", forwardedAddress)
                            .contentType(APPLICATION_JSON)
                            .content("""
                                    {
                                      "email":"staff@example.invalid",
                                      "activationCode":"synthetic-code",
                                      "password":"Permanent-Password1"
                                    }
                                    """))
                    .andExpect(status().isNoContent());
        }

        org.mockito.Mockito.verify(rateLimitEnforcementService, org.mockito.Mockito.times(2))
                .check(RateLimitPurpose.ACTIVATION_ATTEMPT, "source-ip:7f000001");
    }

    @Test
    void exceededActivationLimitReturnsRetryAfterWithoutCallingActivationService()
            throws Exception {
        org.mockito.Mockito.doThrow(new RateLimitExceededException(120))
                .when(rateLimitEnforcementService)
                .check(any(), any());

        mockMvc.perform(post("/api/v1/auth/activate-staff")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {
                                  "email":"staff@example.invalid",
                                  "activationCode":"synthetic-code",
                                  "password":"Permanent-Password1"
                                }
                                """))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "120"))
                .andExpect(header().string(
                        "Cache-Control", org.hamcrest.Matchers.containsString("no-store")));

        verify(staffActivationService, never()).activate(any());
    }

    @Test
    void unavailableRateLimitStorageFailsClosedWithNoStoreServiceUnavailable()
            throws Exception {
        org.mockito.Mockito.doThrow(new RateLimitStoreUnavailableException())
                .when(rateLimitEnforcementService)
                .check(any(), any());

        mockMvc.perform(post("/api/v1/auth/activate-staff")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {
                                  "email":"staff@example.invalid",
                                  "activationCode":"synthetic-code",
                                  "password":"Permanent-Password1"
                                }
                                """))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string(
                        "Cache-Control", org.hamcrest.Matchers.containsString("no-store")));

        verify(staffActivationService, never()).activate(any());
    }
}
