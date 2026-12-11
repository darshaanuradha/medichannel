
package com.medichannel.backend.config;

import com.medichannel.backend.security.JwtAuthenticationFilter;
import com.medichannel.backend.repository.UserRepository;
import com.medichannel.backend.service.JwtService;
import com.medichannel.backend.service.RevokedTokenService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            JwtService jwtService,
            RevokedTokenService revokedTokenService,
            UserRepository userRepository) throws Exception {

        http
                .csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/auth/login",
                                "/api/v1/auth/register",
                                "/api/v1/auth/activate-staff")
                        .permitAll()
                        // AD-03 (proposed — pending TL-02 review): replace a temporary password.
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/first-login-password")
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/auth/me")
                        .hasAnyRole("ADMIN", "CUSTOMER", "DOCTOR", "MANAGER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/ws-token")
                        .hasAnyRole("ADMIN", "CUSTOMER", "DOCTOR", "MANAGER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/logout")
                        .authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/v1/sessions")
                        .permitAll()
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/public/specialisations",
                                "/api/v1/public/doctors",
                                "/api/v1/public/sessions/*",
                                "/api/v1/public/availability/stream",
                                "/api/v1/public/notices",
                                "/api/v1/public/feedback")
                        .permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/appointments")
                        .hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.GET, "/api/v1/appointments/me")
                        .hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/appointments/*/cancel")
                        .hasRole("CUSTOMER")
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/appointments/*/consultation",
                                "/api/v1/appointments/*/messages",
                                "/api/v1/appointments/*/feedback")
                        .hasRole("CUSTOMER")
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/appointments/*/messages",
                                "/api/v1/appointments/*/feedback")
                        .hasRole("CUSTOMER")
                        .requestMatchers("/ws", "/ws/**", "/ws-sockjs", "/ws-sockjs/**")
                        .permitAll()
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/customers/me/profile",
                                "/api/v1/customers/me/dashboard")
                        .hasRole("CUSTOMER")
                        .requestMatchers(
                                HttpMethod.PUT,
                                "/api/v1/customers/me/profile")
                        .hasRole("CUSTOMER")
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/doctor/sessions/*/appointments")
                        .hasRole("DOCTOR")
                        .requestMatchers(
                                HttpMethod.PATCH,
                                "/api/v1/doctor/appointments/*/status")
                        .hasRole("DOCTOR")
                        .requestMatchers("/api/v1/manager/**")
                        .hasRole("MANAGER")
                        .requestMatchers("/api/v1/notifications", "/api/v1/notifications/**")
                        .hasAnyRole("ADMIN", "CUSTOMER", "DOCTOR", "MANAGER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/admin/staff-accounts")
                        .hasRole("ADMIN")
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/admin/staff-accounts/*/activation-code")
                        .hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/staff-accounts")
                        .hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/health", "/api/v1/db-health")
                        .permitAll()
                        .requestMatchers("/api/v1/doctor/**")
                        .hasRole("DOCTOR")
                        .requestMatchers("/api/v1/crud-tests", "/api/v1/crud-tests/**")
                        .hasAnyRole("ADMIN", "CUSTOMER", "DOCTOR", "MANAGER")
                        // AD-01/AD-02 (proposed — pending TL-01/TL-02 review): ADMIN-only account administration.
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/accounts")
                        .hasRole("ADMIN")
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/admin/accounts",
                                "/api/v1/admin/accounts/*/activate",
                                "/api/v1/admin/accounts/*/deactivate",
                                "/api/v1/admin/accounts/*/unlock",
                                "/api/v1/admin/accounts/*/reset-password")
                        .hasRole("ADMIN")
                        // AD-04 (proposed — pending TL-01/TL-02 review): read-only ADMIN audit and overview.
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/admin/audit-events",
                                "/api/v1/admin/system-overview")
                        .hasRole("ADMIN")
                        .anyRequest().denyAll())
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable())
                .cors(Customizer.withDefaults())
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, exception) -> {
                            if (requiresNoStoreError(request)) {
                                response.setHeader("Cache-Control", "no-store");
                            }
                            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                        })
                        .accessDeniedHandler((request, response, exception) -> {
                            if (requiresNoStoreError(request)) {
                                response.setHeader("Cache-Control", "no-store");
                            }
                            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                        }));

        http.addFilterBefore(
                new JwtAuthenticationFilter(jwtService, revokedTokenService, userRepository),
                UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    private static boolean requiresNoStoreError(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path != null
                && (path.startsWith("/api/v1/admin/staff-accounts")
                        || path.startsWith("/api/v1/manager")
                        || path.startsWith("/api/v1/notifications"));
    }
}
