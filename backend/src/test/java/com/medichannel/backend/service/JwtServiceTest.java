package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.medichannel.backend.config.JwtConfiguration;
import com.medichannel.backend.config.JwtProperties;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Date;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

@SpringJUnitConfig(JwtConfiguration.class)
class JwtServiceTest {

    private static final Instant ISSUED_AT = Instant.parse("2026-11-28T00:00:00Z");
    private static final Clock ISSUANCE_CLOCK = Clock.fixed(ISSUED_AT, ZoneOffset.UTC);

    private static KeyPair signingKeyPair;
    private static KeyPair otherKeyPair;

    private JwtProperties properties;
    private JwtService jwtService;

    @Autowired
    private JwtProperties configuredProperties;

    @Autowired
    private JwtService configuredJwtService;

    @BeforeAll
    static void generateEphemeralKeyPairs() throws NoSuchAlgorithmException {
        signingKeyPair = generateRsaKeyPair();
        otherKeyPair = generateRsaKeyPair();
    }

    @BeforeEach
    void setUp() {
        properties = propertiesFor(signingKeyPair);
        jwtService = new JwtService(properties, ISSUANCE_CLOCK);
    }

    @Test
    void registersSpringServiceWithApprovedDefaultsWithoutKeyMaterial() {
        assertNotNull(configuredJwtService);
        assertEquals("medichannel-api", configuredProperties.getIssuer());
        assertEquals("medichannel-bff", configuredProperties.getAudience());
        assertEquals(Duration.ofMinutes(15), configuredProperties.getTokenLifetime());
    }

    @Test
    void generatesRs256TokenWithApprovedClaimsAndLifetime() throws Exception {
        String token = jwtService.generateToken("synthetic-subject");
        SignedJWT signedJwt = SignedJWT.parse(token);
        JWTClaimsSet claims = signedJwt.getJWTClaimsSet();

        assertEquals(JWSAlgorithm.RS256, signedJwt.getHeader().getAlgorithm());
        assertEquals("medichannel-api", claims.getIssuer());
        assertEquals("medichannel-bff", claims.getAudience().getFirst());
        assertEquals("synthetic-subject", claims.getSubject());
        assertNotNull(claims.getJWTID());
        assertEquals(ISSUED_AT, claims.getIssueTime().toInstant());
        assertEquals(ISSUED_AT.plus(Duration.ofMinutes(15)), claims.getExpirationTime().toInstant());
    }

    @Test
    void generatesTokenWithCanonicalRoleClaim() throws Exception {
        String token = jwtService.generateToken("42", "DOCTOR");
        SignedJWT signedJwt = SignedJWT.parse(token);
        JWTClaimsSet claims = signedJwt.getJWTClaimsSet();

        assertEquals(JWSAlgorithm.RS256, signedJwt.getHeader().getAlgorithm());
        assertEquals("42", claims.getSubject());
        assertEquals("DOCTOR", claims.getStringClaim("role"));
        assertEquals("medichannel-api", claims.getIssuer());
        assertEquals("medichannel-bff", claims.getAudience().getFirst());
        assertEquals(ISSUED_AT, claims.getIssueTime().toInstant());
        assertEquals(ISSUED_AT.plus(Duration.ofMinutes(15)), claims.getExpirationTime().toInstant());
    }

    @Test
    void rejectsNonCanonicalRoleClaim() {
        assertThrows(IllegalArgumentException.class, () -> jwtService.generateToken("42", "doctor"));
    }

    @Test
    void validatesSignatureAndReturnsClaims() {
        String token = jwtService.generateToken("synthetic-subject");

        JWTClaimsSet claims = jwtService.validateToken(token);

        assertEquals("synthetic-subject", claims.getSubject());
        assertNotNull(claims.getJWTID());
        assertEquals("medichannel-api", claims.getIssuer());
        assertEquals("medichannel-bff", claims.getAudience().getFirst());
    }

    @Test
    void everyIssuedTokenHasAUniqueJwtId() throws Exception {
        String first = jwtService.generateToken("synthetic-subject");
        String second = jwtService.generateToken("synthetic-subject");

        String firstJti = SignedJWT.parse(first).getJWTClaimsSet().getJWTID();
        String secondJti = SignedJWT.parse(second).getJWTClaimsSet().getJWTID();

        assertNotNull(firstJti);
        assertNotNull(secondJti);
        assertNotEquals(firstJti, secondJti);
        assertEquals(43, firstJti.length());
    }

    @Test
    void rejectsMissingOrInvalidJwtId() throws Exception {
        JWTClaimsSet baseClaims = new JWTClaimsSet.Builder()
                .issuer("medichannel-api")
                .audience("medichannel-bff")
                .subject("synthetic-subject")
                .issueTime(Date.from(ISSUED_AT))
                .expirationTime(Date.from(ISSUED_AT.plus(Duration.ofMinutes(15))))
                .build();

        String missingId = signClaims(baseClaims);
        String blankId = signClaims(new JWTClaimsSet.Builder(baseClaims).jwtID(" ").build());
        String oversizedId = signClaims(
                new JWTClaimsSet.Builder(baseClaims).jwtID("x".repeat(129)).build());

        assertThrows(JwtService.TokenValidationException.class,
                () -> jwtService.validateToken(missingId));
        assertThrows(JwtService.TokenValidationException.class,
                () -> jwtService.validateToken(blankId));
        assertThrows(JwtService.TokenValidationException.class,
                () -> jwtService.validateToken(oversizedId));
    }

    @Test
    void rejectsTokenAtExpirationTime() {
        String token = jwtService.generateToken("synthetic-subject");
        JwtService expiredValidator = new JwtService(
                properties,
                Clock.fixed(ISSUED_AT.plus(Duration.ofMinutes(15)), ZoneOffset.UTC));

        assertThrows(JwtService.TokenValidationException.class,
                () -> expiredValidator.validateToken(token));
    }

    @Test
    void rejectsTamperedSignature() {
        String token = jwtService.generateToken("synthetic-subject");
        String[] parts = token.split("\\.");
        String replacement = parts[2].startsWith("A") ? "B" : "A";
        parts[2] = replacement + parts[2].substring(1);

        assertThrows(JwtService.TokenValidationException.class,
                () -> jwtService.validateToken(String.join(".", parts)));
    }

    @Test
    void rejectsIncorrectIssuer() {
        JwtProperties wrongIssuerProperties = propertiesFor(signingKeyPair);
        wrongIssuerProperties.setIssuer("wrong-issuer");
        String token = new JwtService(wrongIssuerProperties, ISSUANCE_CLOCK)
                .generateToken("synthetic-subject");

        assertThrows(JwtService.TokenValidationException.class,
                () -> jwtService.validateToken(token));
    }

    @Test
    void rejectsIncorrectAudience() {
        JwtProperties wrongAudienceProperties = propertiesFor(signingKeyPair);
        wrongAudienceProperties.setAudience("wrong-audience");
        String token = new JwtService(wrongAudienceProperties, ISSUANCE_CLOCK)
                .generateToken("synthetic-subject");

        assertThrows(JwtService.TokenValidationException.class,
                () -> jwtService.validateToken(token));
    }

    @Test
    void rejectsTokenSignedByAnotherRsaKey() {
        String token = new JwtService(propertiesFor(otherKeyPair), ISSUANCE_CLOCK)
                .generateToken("synthetic-subject");

        assertThrows(JwtService.TokenValidationException.class,
                () -> jwtService.validateToken(token));
    }

    private static KeyPair generateRsaKeyPair() throws NoSuchAlgorithmException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        return generator.generateKeyPair();
    }

    private static JwtProperties propertiesFor(KeyPair keyPair) {
        JwtProperties jwtProperties = new JwtProperties();
        jwtProperties.setPrivateKeyPem(toPem("PRIVATE KEY", keyPair.getPrivate().getEncoded()));
        jwtProperties.setPublicKeyPem(toPem("PUBLIC KEY", keyPair.getPublic().getEncoded()));
        return jwtProperties;
    }

    private static String toPem(String label, byte[] encodedKey) {
        String body = Base64.getMimeEncoder(64, new byte[] {'\n'}).encodeToString(encodedKey);
        return "-----BEGIN " + label + "-----\n"
                + body
                + "\n-----END " + label + "-----";
    }

    private static String signClaims(JWTClaimsSet claims) throws Exception {
        SignedJWT signedJwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
        signedJwt.sign(new RSASSASigner(signingKeyPair.getPrivate()));
        return signedJwt.serialize();
    }
}
