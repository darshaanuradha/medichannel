package com.medichannel.backend.config;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.medichannel.backend.controller.NotificationController;
import com.medichannel.backend.dto.NotificationFeedResponse;
import com.medichannel.backend.dto.NotificationResponse;
import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.exception.ResourceNotFoundException;
import com.medichannel.backend.repository.AuthenticatedUserView;
import com.medichannel.backend.repository.UserRepository;
import com.medichannel.backend.service.JwtService;
import com.medichannel.backend.service.NotificationService;
import com.medichannel.backend.service.RevokedTokenService;
import com.nimbusds.jwt.JWTClaimsSet;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(NotificationController.class)
@Import(SecurityConfig.class)
class NotificationControllerSecurityTest {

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
    private NotificationService notificationService;

    @Test
    void unauthenticatedRequestsToNotificationsReturnUnauthorizedWithNoStore() throws Exception {
        mockMvc.perform(get("/api/v1/notifications"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")));
        mockMvc.perform(get("/api/v1/notifications/unread-count"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")));
        mockMvc.perform(patch("/api/v1/notifications/15/read"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")));
        mockMvc.perform(patch("/api/v1/notifications/read-all"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")));

        verify(notificationService, never())
                .listMyNotifications(anyLong(), eq(false), anyInt(), anyInt());
    }

    @Test
    void authenticatedUserReadsAndMarksOnlyOwnNotificationsWithNoStore() throws Exception {
        String token = authenticateAs(42L, "CUSTOMER");
        NotificationResponse item = new NotificationResponse(
                15L,
                "SESSION_DELAYED",
                "Session delayed by 15 minutes.",
                false,
                OffsetDateTime.of(2026, 12, 18, 9, 0, 0, 0, ZoneOffset.UTC));

        when(notificationService.listMyNotifications(42L, false, 0, 20))
                .thenReturn(new NotificationFeedResponse(List.of(item), 0, 20, 1, 1, 1));
        when(notificationService.countUnread(42L)).thenReturn(1L);
        when(notificationService.markRead(42L, 15L))
                .thenReturn(new NotificationResponse(
                        15L, item.notificationType(), item.message(), true, item.createdAt()));
        when(notificationService.markRead(42L, 999L))
                .thenThrow(new ResourceNotFoundException("Notification was not found"));
        when(notificationService.markAllRead(42L)).thenReturn(1);

        mockMvc.perform(get("/api/v1/notifications")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(jsonPath("$.unreadCount").value(1))
                .andExpect(jsonPath("$.content[0].id").value(15));

        mockMvc.perform(get("/api/v1/notifications/unread-count")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(jsonPath("$.unreadCount").value(1));

        mockMvc.perform(patch("/api/v1/notifications/15/read")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(jsonPath("$.read").value(true));

        mockMvc.perform(patch("/api/v1/notifications/999/read")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());

        mockMvc.perform(patch("/api/v1/notifications/read-all")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(jsonPath("$.updatedCount").value(1));
    }

    private String authenticateAs(long userId, String role) {
        String token = "synthetic-" + role + "-" + userId;
        String jti = "synthetic-jti-" + userId;
        when(jwtService.validateToken(token)).thenReturn(new JWTClaimsSet.Builder()
                .subject(String.valueOf(userId))
                .jwtID(jti)
                .expirationTime(Date.from(Instant.parse("2099-01-01T00:00:00Z")))
                .claim("role", role)
                .build());
        when(revokedTokenService.isRevoked(jti)).thenReturn(false);
        when(userRepository.findAuthenticationViewById(userId))
                .thenReturn(Optional.of(new AuthenticatedUserView(role, AccountStatus.ACTIVE)));
        return token;
    }
}
