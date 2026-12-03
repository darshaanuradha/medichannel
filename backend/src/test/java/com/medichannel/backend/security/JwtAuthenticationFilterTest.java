package com.medichannel.backend.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.medichannel.backend.config.JwtProperties;
import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.repository.AuthenticatedUserView;
import com.medichannel.backend.repository.UserRepository;
import com.medichannel.backend.service.JwtService;
import com.medichannel.backend.service.RevokedTokenService;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletResponse;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

class JwtAuthenticationFilterTest {

    private static final String ISSUER = "medichannel-api";
    private static final String AUDIENCE = "medichannel-bff";
    private static final String USER_ID = "42";

    private JwtService jwtService;
    private RevokedTokenService revokedTokenService;
    private UserRepository userRepository;
    private JwtAuthenticationFilter filter;
    private KeyPair keyPair;

    @BeforeEach
    void setUp() throws Exception {
        SecurityContextHolder.clearContext();
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        keyPair = generator.generateKeyPair();

        JwtProperties properties = new JwtProperties();
        properties.setPrivateKeyPem(toPem("PRIVATE KEY", keyPair.getPrivate().getEncoded()));
        properties.setPublicKeyPem(toPem("PUBLIC KEY", keyPair.getPublic().getEncoded()));
        properties.setIssuer(ISSUER);
        properties.setAudience(AUDIENCE);
        jwtService = new JwtService(properties);
        revokedTokenService = mock(RevokedTokenService.class);
        userRepository = mock(UserRepository.class);
        filter = new JwtAuthenticationFilter(jwtService, revokedTokenService, userRepository);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void validTokenCreatesAuthenticatedPrincipalAndRoleAuthority() throws Exception {
        String token = jwtService.generateToken(USER_ID, "DOCTOR");
        JWTClaimsSet validatedClaims = jwtService.validateToken(token);
        when(revokedTokenService.isRevoked(validatedClaims.getJWTID())).thenReturn(false);
        when(userRepository.findAuthenticationViewById(42L))
                .thenReturn(Optional.of(new AuthenticatedUserView("DOCTOR", AccountStatus.ACTIVE)));
        MockHttpServletRequest request = requestWithBearer(token);
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        assertTrue(authentication.isAuthenticated());
        assertEquals(42L, authentication.getPrincipal());
        assertEquals(
                List.of(new SimpleGrantedAuthority("ROLE_DOCTOR")),
                authentication.getAuthorities());
        assertEquals(
                new JwtAuthenticationDetails(
                        validatedClaims.getJWTID(),
                        validatedClaims.getExpirationTime().toInstant()),
                authentication.getDetails());
        verify(revokedTokenService).isRevoked(validatedClaims.getJWTID());
        verify(userRepository).findAuthenticationViewById(42L);
        verify(chain).doFilter(request, response);
    }

    @Test
    void missingTokenContinuesUnauthenticated() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(existingAuthentication());
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        assertNull(SecurityContextHolder.getContext().getAuthentication());
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        verify(chain).doFilter(request, response);
    }

    @Test
    void expiredTokenIsRejectedWithoutAuthentication() throws Exception {
        assertRejected(signedToken("CUSTOMER", Instant.now().minusSeconds(120), Instant.now().minusSeconds(60)));
        verify(revokedTokenService, never()).isRevoked("filter-test-jti");
    }

    @Test
    void revokedTokenIsRejectedWithoutAuthentication() throws Exception {
        String token = signedToken(
                "CUSTOMER", Instant.now().minusSeconds(1), Instant.now().plusSeconds(60));
        when(revokedTokenService.isRevoked("filter-test-jti")).thenReturn(true);

        assertRejected(token);
        verify(userRepository, never()).findAuthenticationViewById(42L);
    }

    @Test
    void missingDatabaseUserIsRejected() throws Exception {
        String token = jwtService.generateToken(USER_ID, "CUSTOMER");
        String jti = jwtService.validateToken(token).getJWTID();
        when(revokedTokenService.isRevoked(jti)).thenReturn(false);
        when(userRepository.findAuthenticationViewById(42L)).thenReturn(Optional.empty());

        assertRejected(token);
        verify(userRepository).findAuthenticationViewById(42L);
    }

    @Test
    void pendingActivationUserIsRejected() throws Exception {
        assertCurrentAccountRejected("CUSTOMER", AccountStatus.PENDING_ACTIVATION, "CUSTOMER");
    }

    @Test
    void deactivatedUserIsRejected() throws Exception {
        assertCurrentAccountRejected("CUSTOMER", AccountStatus.DEACTIVATED, "CUSTOMER");
    }

    @Test
    void databaseRoleMismatchIsRejected() throws Exception {
        assertCurrentAccountRejected("CUSTOMER", AccountStatus.ACTIVE, "DOCTOR");
    }

    @Test
    void currentUserLookupFailureFailsClosedWith503() throws Exception {
        String token = jwtService.generateToken(USER_ID, "CUSTOMER");
        String jti = jwtService.validateToken(token).getJWTID();
        when(revokedTokenService.isRevoked(jti)).thenReturn(false);
        when(userRepository.findAuthenticationViewById(42L))
                .thenThrow(new DataAccessResourceFailureException("database unavailable"));

        MockHttpServletRequest request = requestWithBearer(token);
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        assertEquals(HttpServletResponse.SC_SERVICE_UNAVAILABLE, response.getStatus());
        assertEquals("no-store", response.getHeader("Cache-Control"));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        verify(chain, never()).doFilter(request, response);
    }

    @Test
    void revocationLookupFailureFailsClosed() throws Exception {
        String token = jwtService.generateToken(USER_ID, "CUSTOMER");
        String jti = jwtService.validateToken(token).getJWTID();
        when(revokedTokenService.isRevoked(jti))
                .thenThrow(new DataAccessResourceFailureException("database unavailable"));
        MockHttpServletRequest request = requestWithBearer(token);
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        SecurityContextHolder.getContext().setAuthentication(existingAuthentication());
        filter.doFilter(request, response, chain);

        assertEquals(HttpServletResponse.SC_SERVICE_UNAVAILABLE, response.getStatus());
        assertEquals("", response.getContentAsString());
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        verify(chain, never()).doFilter(request, response);
    }

    @Test
    void malformedTokenIsRejectedWithoutLeakingValidationDetails() throws Exception {
        assertRejected("not.a.jwt");
    }

    @Test
    void unsupportedRoleIsRejectedAfterSignatureValidation() throws Exception {
        String token = signedToken("staff", Instant.now().minusSeconds(1), Instant.now().plusSeconds(60));

        assertRejected(token);
    }

    @Test
    void missingSubjectIsRejected() throws Exception {
        assertRejected(signedTokenWithClaims(
                null,
                "CUSTOMER",
                Instant.now().minusSeconds(1),
                Instant.now().plusSeconds(60)));
        verify(userRepository, never()).findAuthenticationViewById(org.mockito.ArgumentMatchers.anyLong());
    }

    @Test
    void missingRoleClaimIsRejected() throws Exception {
        assertRejected(signedTokenWithClaims(
                USER_ID,
                null,
                Instant.now().minusSeconds(1),
                Instant.now().plusSeconds(60)));
        verify(revokedTokenService, never()).isRevoked("filter-test-jti");
        verify(userRepository, never()).findAuthenticationViewById(42L);
    }

    @Test
    void nonBearerAuthorizationSchemeIsNotAccepted() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Basic synthetic");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        assertNull(SecurityContextHolder.getContext().getAuthentication());
        verify(chain).doFilter(request, response);
    }

    private void assertCurrentAccountRejected(
            String tokenRole,
            AccountStatus accountStatus,
            String databaseRole) throws Exception {
        String token = jwtService.generateToken(USER_ID, tokenRole);
        String jti = jwtService.validateToken(token).getJWTID();
        when(revokedTokenService.isRevoked(jti)).thenReturn(false);
        when(userRepository.findAuthenticationViewById(42L))
                .thenReturn(Optional.of(new AuthenticatedUserView(databaseRole, accountStatus)));

        assertRejected(token);
        verify(userRepository).findAuthenticationViewById(42L);
    }

    private void assertRejected(String token) throws Exception {
        SecurityContextHolder.getContext().setAuthentication(existingAuthentication());
        MockHttpServletRequest request = requestWithBearer(token);
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
        assertEquals("", response.getContentAsString());
        assertEquals("no-store", response.getHeader("Cache-Control"));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        verify(chain, never()).doFilter(request, response);
    }

    private String signedToken(String role, Instant issuedAt, Instant expiresAt) throws Exception {
        return signedTokenWithClaims(USER_ID, role, issuedAt, expiresAt);
    }

    private String signedTokenWithClaims(
            String subject,
            String role,
            Instant issuedAt,
            Instant expiresAt) throws Exception {
        JWTClaimsSet.Builder claimsBuilder = new JWTClaimsSet.Builder()
                .issuer(ISSUER)
                .audience(AUDIENCE)
                .subject(subject)
                .jwtID("filter-test-jti")
                .issueTime(Date.from(issuedAt))
                .expirationTime(Date.from(expiresAt));
        if (role != null) {
            claimsBuilder.claim("role", role);
        }
        JWTClaimsSet claims = claimsBuilder.build();
        SignedJWT signedJwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
        signedJwt.sign(new RSASSASigner((RSAPrivateKey) keyPair.getPrivate()));
        return signedJwt.serialize();
    }

    private static MockHttpServletRequest requestWithBearer(String token) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + token);
        return request;
    }

    private static Authentication existingAuthentication() {
        return UsernamePasswordAuthenticationToken.authenticated(
                "prior-principal", null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
    }

    private static String toPem(String label, byte[] encodedKey) {
        String body = Base64.getMimeEncoder(64, new byte[] {'\n'}).encodeToString(encodedKey);
        return "-----BEGIN " + label + "-----\n"
                + body
                + "\n-----END " + label + "-----";
    }
}
