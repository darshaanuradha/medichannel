
package com.medichannel.backend.config;

import com.medichannel.backend.security.JwtAuthenticationFilter;
import com.medichannel.backend.service.JwtService;
import com.medichannel.backend.service.RevokedTokenService;
import jakarta.servlet.http.HttpServletResponse;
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
            RevokedTokenService revokedTokenService) throws Exception {

        http
                .csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/auth/login",
                                "/api/v1/auth/register")
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/auth/me")
                        .hasAnyRole("ADMIN", "CUSTOMER", "DOCTOR", "MANAGER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/logout")
                        .authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/v1/health", "/api/v1/db-health")
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, "/ws")
                        .permitAll()
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/public/specialisations",
                                "/api/v1/public/doctors",
                                "/api/v1/public/sessions/*")
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/customers/me/profile")
                        .hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/customers/me/profile")
                        .hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.GET, "/api/v1/customers/me/dashboard")
                        .hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/appointments")
                        .hasRole("CUSTOMER")
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/appointments/me",
                                "/api/v1/appointments/me/*")
                        .hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/appointments/me/*/cancel")
                        .hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.GET, "/api/v1/appointments/me/*/consultation")
                        .hasRole("CUSTOMER")
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/appointments/me/*/consultation/summary")
                        .hasRole("CUSTOMER")
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/appointments/me/*/consultation/messages")
                        .hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.GET, "/api/v1/appointments/me/*/feedback")
                        .hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/appointments/me/*/feedback")
                        .hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.GET, "/api/v1/notifications/me")
                        .hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/notifications/me/*/read")
                        .hasRole("CUSTOMER")
                        .requestMatchers("/api/v1/crud-tests", "/api/v1/crud-tests/**")
                        .hasAnyRole("ADMIN", "CUSTOMER", "DOCTOR", "MANAGER")
                        .anyRequest().denyAll())
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable())
                .cors(Customizer.withDefaults())
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, exception) ->
                                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED)));

        http.addFilterBefore(
                new JwtAuthenticationFilter(jwtService, revokedTokenService),
                UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
}
