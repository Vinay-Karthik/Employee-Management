package org.example.employeemanagement.service;

import org.example.employeemanagement.entity.Employee;
import org.example.employeemanagement.entity.RefreshToken;
import org.example.employeemanagement.exception.InvalidRefreshTokenException;
import org.example.employeemanagement.repository.RefreshTokenRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;

@Service
public class RefreshTokenService {

    private static final int TOKEN_BYTE_LENGTH = 32;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final RefreshTokenRepository refreshTokenRepository;
    private final long refreshExpirationMs;

    public RefreshTokenService(
            RefreshTokenRepository refreshTokenRepository,
            @Value("${security.jwt.refresh-expiration-ms:604800000}") long refreshExpirationMs) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.refreshExpirationMs = refreshExpirationMs;
    }

    public record RotatedToken(Employee employee, String refreshToken) {
    }

    @Transactional
    public String createToken(Employee employee) {
        byte[] randomBytes = new byte[TOKEN_BYTE_LENGTH];
        SECURE_RANDOM.nextBytes(randomBytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);

        Instant now = Instant.now();
        RefreshToken entity = RefreshToken.builder()
                .tokenHash(hashToken(rawToken))
                .employee(employee)
                .expiryDate(now.plusMillis(refreshExpirationMs))
                .revoked(false)
                .createdAt(now)
                .build();

        refreshTokenRepository.save(entity);
        return rawToken;
    }

    @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
    public RotatedToken rotateToken(String rawToken) {
        RefreshToken existing = refreshTokenRepository.findByTokenHash(hashToken(rawToken))
                .orElseThrow(() -> new InvalidRefreshTokenException("Invalid refresh token"));

        if (existing.isRevoked()) {
            throw new InvalidRefreshTokenException("Refresh token has been revoked");
        }
        if (!existing.getExpiryDate().isAfter(Instant.now())) {
            throw new InvalidRefreshTokenException("Refresh token has expired");
        }

        Employee employee = existing.getEmployee();
        if (!employee.isEnabled()) {
            throw new InvalidRefreshTokenException("User account is disabled");
        }

        existing.setRevoked(true);
        refreshTokenRepository.save(existing);

        String newRawToken = createToken(employee);
        return new RotatedToken(employee, newRawToken);
    }

    @Transactional
    public void revokeToken(String rawToken) {
        RefreshToken existing = refreshTokenRepository.findByTokenHash(hashToken(rawToken))
                .orElseThrow(() -> new InvalidRefreshTokenException("Invalid refresh token"));

        if (!existing.isRevoked()) {
            existing.setRevoked(true);
            refreshTokenRepository.save(existing);
        }
    }

    @Transactional
    public int purgeUnwantedTokens() {
        return refreshTokenRepository.deleteUnwantedTokens(Instant.now());
    }

    public String hashToken(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashedBytes = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashedBytes);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm not available", ex);
        }
    }
}
