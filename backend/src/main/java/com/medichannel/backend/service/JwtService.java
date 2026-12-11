package com.medichannel.backend.service;

import com.medichannel.backend.config.JwtProperties;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.SecureRandom;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.text.ParseException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.Objects;
import java.util.Set;

public class JwtService {

    private static final String PRIVATE_KEY_PROPERTY = "medichannel.security.jwt.private-key-pem";
    private static final String PUBLIC_KEY_PROPERTY = "medichannel.security.jwt.public-key-pem";
    private static final String ROLE_CLAIM = "role";
    public static final String PURPOSE_CLAIM = "purpose";
    public static final String PURPOSE_WEBSOCKET = "ws";
    public static final String SESSION_JTI_CLAIM = "sid";
    private static final int MAX_JWT_ID_LENGTH = 128;
    private static final SecureRandom JTI_RANDOM = new SecureRandom();
    private static final Set<String> CANONICAL_ROLES =
            Set.of("ADMIN", "CUSTOMER", "DOCTOR", "MANAGER");

    private final JwtProperties properties;
    private final Clock clock;
    private volatile RSAPrivateKey cachedPrivateKey;
    private volatile String cachedPrivatePem;
    private volatile RSAPublicKey cachedPublicKey;
    private volatile String cachedPublicPem;

    public JwtService(JwtProperties properties) {
        this(properties, Clock.systemUTC());
    }

    JwtService(JwtProperties properties, Clock clock) {
        this.properties = Objects.requireNonNull(properties);
        this.clock = Objects.requireNonNull(clock);
    }

    public String generateToken(String subject) {
        return generateTokenInternal(subject, null, null, null, null);
    }

    public String generateToken(String subject, String role) {
        if (!CANONICAL_ROLES.contains(role)) {
            throw new IllegalArgumentException("JWT role must be canonical");
        }
        return generateTokenInternal(subject, role, null, null, null);
    }

    public String generateWebSocketToken(
            String subject,
            String role,
            String sessionJti,
            Instant sessionExpiresAt) {
        if (!CANONICAL_ROLES.contains(role)) {
            throw new IllegalArgumentException("JWT role must be canonical");
        }
        return generateTokenInternal(subject, role, PURPOSE_WEBSOCKET, sessionJti, sessionExpiresAt);
    }

    private String generateTokenInternal(
            String subject,
            String role,
            String purpose,
            String sessionJti,
            Instant customExpiry) {
        if (subject == null || subject.isBlank()) {
            throw new IllegalArgumentException("JWT subject must not be blank");
        }

        String issuer = requiredValue(properties.getIssuer(), "issuer");
        String audience = requiredValue(properties.getAudience(), "audience");
        Duration lifetime = requiredLifetime();
        Instant issuedAt = clock.instant();
        Instant maxExpiry = issuedAt.plus(lifetime);
        Instant expiresAt = (customExpiry != null && customExpiry.isAfter(issuedAt) && !customExpiry.isAfter(maxExpiry))
                ? customExpiry
                : maxExpiry;

        JWTClaimsSet.Builder claimsBuilder = new JWTClaimsSet.Builder()
                .issuer(issuer)
                .audience(audience)
                .subject(subject)
                .jwtID(generateJwtId())
                .issueTime(Date.from(issuedAt))
                .expirationTime(Date.from(expiresAt));
        if (role != null) {
            claimsBuilder.claim(ROLE_CLAIM, role);
        }
        if (purpose != null) {
            claimsBuilder.claim(PURPOSE_CLAIM, purpose);
        }
        if (sessionJti != null && !sessionJti.isBlank()) {
            claimsBuilder.claim(SESSION_JTI_CLAIM, sessionJti);
        }
        JWTClaimsSet claims = claimsBuilder.build();
        SignedJWT signedJwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256)
                        .type(JOSEObjectType.JWT)
                        .build(),
                claims);

        try {
            signedJwt.sign(new RSASSASigner(loadPrivateKey()));
            return signedJwt.serialize();
        } catch (JOSEException exception) {
            throw new IllegalStateException("Unable to sign JWT", exception);
        }
    }

    public JWTClaimsSet validateToken(String token) {
        if (token == null || token.isBlank()) {
            throw new TokenValidationException();
        }

        try {
            SignedJWT signedJwt = SignedJWT.parse(token);
            if (!JWSAlgorithm.RS256.equals(signedJwt.getHeader().getAlgorithm())
                    || !signedJwt.verify(new RSASSAVerifier(loadPublicKey()))) {
                throw new TokenValidationException();
            }

            JWTClaimsSet claims = signedJwt.getJWTClaimsSet();
            Instant now = clock.instant();
            Date issuedAt = claims.getIssueTime();
            Date expiration = claims.getExpirationTime();
            Duration lifetime = requiredLifetime();

            if (!Objects.equals(requiredValue(properties.getIssuer(), "issuer"), claims.getIssuer())
                    || claims.getAudience() == null
                    || !claims.getAudience().contains(requiredValue(properties.getAudience(), "audience"))
                    || claims.getSubject() == null
                    || claims.getSubject().isBlank()
                    || !isValidJwtId(claims.getJWTID())
                    || issuedAt == null
                    || issuedAt.toInstant().isAfter(now)
                    || expiration == null
                    || !expiration.toInstant().isAfter(now)
                    || expiration.toInstant().isAfter(issuedAt.toInstant().plus(lifetime))) {
                throw new TokenValidationException();
            }

            return claims;
        } catch (ParseException | JOSEException exception) {
            throw new TokenValidationException();
        }
    }

    private RSAPrivateKey loadPrivateKey() {
        String pem = properties.getPrivateKeyPem();
        if (cachedPrivateKey != null && Objects.equals(pem, cachedPrivatePem)) {
            return cachedPrivateKey;
        }
        byte[] keyBytes = decodePem(
                pem,
                "PRIVATE KEY",
                PRIVATE_KEY_PROPERTY);
        try {
            var key = KeyFactory.getInstance("RSA")
                    .generatePrivate(new PKCS8EncodedKeySpec(keyBytes));
            if (key instanceof RSAPrivateKey rsaPrivateKey) {
                cachedPrivatePem = pem;
                cachedPrivateKey = rsaPrivateKey;
                return rsaPrivateKey;
            }
            throw new IllegalStateException("Configured JWT private key is not an RSA key");
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException(
                    "Configured JWT private key is not valid PKCS#8 RSA PEM",
                    exception);
        }
    }

    private RSAPublicKey loadPublicKey() {
        String pem = properties.getPublicKeyPem();
        if (cachedPublicKey != null && Objects.equals(pem, cachedPublicPem)) {
            return cachedPublicKey;
        }
        byte[] keyBytes = decodePem(
                pem,
                "PUBLIC KEY",
                PUBLIC_KEY_PROPERTY);
        try {
            var key = KeyFactory.getInstance("RSA")
                    .generatePublic(new X509EncodedKeySpec(keyBytes));
            if (key instanceof RSAPublicKey rsaPublicKey) {
                cachedPublicPem = pem;
                cachedPublicKey = rsaPublicKey;
                return rsaPublicKey;
            }
            throw new IllegalStateException("Configured JWT public key is not an RSA key");
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException(
                    "Configured JWT public key is not valid X.509 RSA PEM",
                    exception);
        }
    }

    private static byte[] decodePem(String pem, String label, String propertyName) {
        if (pem == null || pem.isBlank()) {
            throw new IllegalStateException(
                    "Required JWT configuration property is missing: " + propertyName);
        }

        String normalizedPem = pem.replace("\\n", "\n").trim();
        String header = "-----BEGIN " + label + "-----";
        String footer = "-----END " + label + "-----";
        if (!normalizedPem.startsWith(header) || !normalizedPem.endsWith(footer)) {
            throw new IllegalStateException(
                    "JWT configuration property must contain " + label + " PEM: " + propertyName);
        }

        String encodedKey = normalizedPem
                .substring(header.length(), normalizedPem.length() - footer.length())
                .replaceAll("\\s", "");
        try {
            return Base64.getDecoder().decode(encodedKey);
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException(
                    "JWT configuration property contains invalid PEM data: " + propertyName,
                    exception);
        }
    }

    private static String requiredValue(String value, String propertyName) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Required JWT configuration value is missing: " + propertyName);
        }
        return value;
    }

    private Duration requiredLifetime() {
        Duration lifetime = properties.getTokenLifetime();
        if (lifetime == null || lifetime.isZero() || lifetime.isNegative()) {
            throw new IllegalStateException("JWT token lifetime must be a positive duration");
        }
        return lifetime;
    }

    private static String generateJwtId() {
        byte[] randomBytes = new byte[32];
        JTI_RANDOM.nextBytes(randomBytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
    }

    private static boolean isValidJwtId(String jwtId) {
        return jwtId != null
                && !jwtId.isBlank()
                && jwtId.length() <= MAX_JWT_ID_LENGTH;
    }

    public static final class TokenValidationException extends RuntimeException {

        private TokenValidationException() {
            super("JWT validation failed");
        }
    }
}
