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
import com.medichannel.backend.dto.ActivateStaffRequest;
import com.medichannel.backend.exception.PasswordComplexityException;
import com.medichannel.backend.service.StaffActivationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.core.userdetails.UserDetailsService;

@WebMvcTest(StaffActivationController.class)
@Import(SecurityConfig.class)
class StaffActivationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private StaffActivationService staffActivationService;

    @MockitoBean
    private com.medichannel.backend.service.JwtService jwtService;

    @MockitoBean
    private com.medichannel.backend.service.RevokedTokenService revokedTokenService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @Test
    void publicActivationReturnsNoContentAndNoStoreWithoutTokenOrCookie() throws Exception {
        var result = mockMvc.perform(post("/api/v1/auth/activate-staff")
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
    }
}
