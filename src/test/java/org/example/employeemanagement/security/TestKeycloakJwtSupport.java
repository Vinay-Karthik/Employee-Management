package org.example.employeemanagement.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;

@Configuration
@Profile("test")
public class TestKeycloakJwtSupport {

    private static final RSAPublicKey PUBLIC_KEY;
    private static final RSAPrivateKey PRIVATE_KEY;

    static {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KeyPair pair = generator.generateKeyPair();
            PUBLIC_KEY = (RSAPublicKey) pair.getPublic();
            PRIVATE_KEY = (RSAPrivateKey) pair.getPrivate();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Failed to initialize test RSA key pair", e);
        }
    }

    @Bean
    public JwtDecoder jwtDecoder() {
        return NimbusJwtDecoder.withPublicKey(PUBLIC_KEY).build();
    }

    public static String token(String keycloakId, String... realmRoles) {
        Instant now = Instant.now();
        return sign(new JWTClaimsSet.Builder()
                .subject(keycloakId)
                .issuer("http://localhost:8180/realms/employee-management")
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(900)))
                .claim("realm_access", Map.of("roles", List.of(realmRoles)))
                .build());
    }

    public static String expiredToken(String keycloakId, String... realmRoles) {
        Instant now = Instant.now();
        return sign(new JWTClaimsSet.Builder()
                .subject(keycloakId)
                .issuer("http://localhost:8180/realms/employee-management")
                .issueTime(Date.from(now.minusSeconds(3600)))
                .expirationTime(Date.from(now.minusSeconds(60)))
                .claim("realm_access", Map.of("roles", List.of(realmRoles)))
                .build());
    }

    public static String tokenWithoutSubject(String... realmRoles) {
        Instant now = Instant.now();
        return sign(new JWTClaimsSet.Builder()
                .issuer("http://localhost:8180/realms/employee-management")
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(900)))
                .claim("realm_access", Map.of("roles", List.of(realmRoles)))
                .build());
    }

    private static String sign(JWTClaimsSet claimsSet) {
        try {
            SignedJWT signedJWT = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claimsSet);
            signedJWT.sign(new RSASSASigner(PRIVATE_KEY));
            return signedJWT.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException("Failed to sign test Keycloak JWT", e);
        }
    }
}
