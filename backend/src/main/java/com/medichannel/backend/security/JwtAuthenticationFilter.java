package com.medichannel.backend.security;

import com.medichannel.backend.service.JwtService;
import com.medichannel.backend.service.RevokedTokenService;
import com.medichannel.backend.repository.AuthenticatedUserView;
import com.medichannel.backend.repository.UserRepository;
import com.medichannel.backend.entity.AccountStatus;
import com.nimbusds.jwt.JWTClaimsSet;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.dao.DataAccessException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String AUTHORIZATION_HEADER = "Authorization";
    private static final String BEARER_SCHEME = "Bearer";
    private static final Set<String> CANONICAL_ROLES =
            Set.of("ADMIN", "CUSTOMER", "DOCTOR", "MANAGER");

    private final JwtService jwtService;
    private final RevokedTokenService revokedTokenService;
    private final UserRepository userRepository;

    public JwtAuthenticationFilter(
            JwtService jwtService,
            RevokedTokenService revokedTokenService,
            UserRepository userRepository) {
        this.jwtService = jwtService;
        this.revokedTokenService = revokedTokenService;
        this.userRepository = userRepository;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        SecurityContextHolder.clearContext();

        String authorizationHeader = request.getHeader(AUTHORIZATION_HEADER);
        if (authorizationHeader == null) {
            filterChain.doFilter(request, response);
            return;
        }

        String header = authorizationHeader.trim();
        int separator = firstWhitespaceIndex(header);
        String scheme = separator < 0 ? header : header.substring(0, separator);
        if (!BEARER_SCHEME.equalsIgnoreCase(scheme)) {
            filterChain.doFilter(request, response);
            return;
        }

        if (separator < 0) {
            reject(request, response);
            return;
        }

        String token = header.substring(separator).trim();
        if (token.isEmpty() || containsWhitespace(token)) {
            reject(request, response);
            return;
        }

        JWTClaimsSet claims;
        try {
            claims = jwtService.validateToken(token);
        } catch (JwtService.TokenValidationException exception) {
            reject(request, response);
            return;
        }

        Object purposeClaim = claims.getClaim(JwtService.PURPOSE_CLAIM);
        if (JwtService.PURPOSE_WEBSOCKET.equals(purposeClaim)) {
            reject(request, response);
            return;
        }

        Object roleClaim = claims.getClaim("role");
        if (!(roleClaim instanceof String role) || !CANONICAL_ROLES.contains(role)) {
            reject(request, response);
            return;
        }

        Long userId = parseUserId(claims.getSubject());
        if (userId == null) {
            reject(request, response);
            return;
        }

        String jti = claims.getJWTID();
        try {
            if (revokedTokenService.isRevoked(jti)) {
                reject(request, response);
                return;
            }
        } catch (DataAccessException exception) {
            rejectUnavailable(request, response);
            return;
        }

        Optional<AuthenticatedUserView> currentUser;
        try {
            currentUser = userRepository.findAuthenticationViewById(userId);
        } catch (DataAccessException exception) {
            rejectUnavailable(request, response);
            return;
        }

        if (currentUser.isEmpty()) {
            reject(request, response);
            return;
        }

        AuthenticatedUserView view = currentUser.orElseThrow();
        if (view.accountStatus() != AccountStatus.ACTIVE
                || view.mustChangePassword()
                || view.isCurrentlyLocked(Instant.now())
                || !CANONICAL_ROLES.contains(view.role())
                || !view.role().equals(role)) {
            reject(request, response);
            return;
        }

        String databaseRole = view.role();

        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(
                        userId,
                        null,
                        List.of(new SimpleGrantedAuthority("ROLE_" + databaseRole)));
        authentication.setDetails(new JwtAuthenticationDetails(
                jti, claims.getExpirationTime().toInstant()));
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        filterChain.doFilter(request, response);
    }

    private static int firstWhitespaceIndex(String value) {
        for (int index = 0; index < value.length(); index++) {
            if (Character.isWhitespace(value.charAt(index))) {
                return index;
            }
        }
        return -1;
    }

    private static boolean containsWhitespace(String value) {
        for (int index = 0; index < value.length(); index++) {
            if (Character.isWhitespace(value.charAt(index))) {
                return true;
            }
        }
        return false;
    }

    private static Long parseUserId(String subject) {
        if (subject == null) {
            return null;
        }

        try {
            long userId = Long.parseLong(subject);
            return userId > 0 && Long.toString(userId).equals(subject) ? userId : null;
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private static void reject(HttpServletRequest request, HttpServletResponse response) {
        SecurityContextHolder.clearContext();
        response.setHeader("Cache-Control", "no-store");
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
    }

    private static void rejectUnavailable(
            HttpServletRequest request,
            HttpServletResponse response) {
        SecurityContextHolder.clearContext();
        response.setHeader("Cache-Control", "no-store");
        response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
    }
}
