package org.example.employeemanagement.service;

import com.google.common.hash.Hashing;
import lombok.RequiredArgsConstructor;
import org.example.employeemanagement.entity.Admin;
import org.example.employeemanagement.entity.Employee;
import org.example.employeemanagement.entity.RefreshToken;
import org.example.employeemanagement.entity.RotatedToken;
import org.example.employeemanagement.exception.InvalidRefreshTokenException;
import org.example.employeemanagement.repository.RefreshTokenRepository;
import org.example.employeemanagement.security.EmployeeUserDetails;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;

@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    private static final int TOKEN_BYTE_LENGTH = 32;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final RefreshTokenRepository refreshTokenRepository;

    @Value("${security.jwt.refresh-expiration-ms}")
    private long refreshExpirationMs;

    @Transactional
    public String createToken(Employee employee) {
        return createToken(new EmployeeUserDetails(employee));
    }

    @Transactional
    public String createToken(Admin admin) {
        return createToken(new EmployeeUserDetails(admin));
    }

    @Transactional
    public String createToken(EmployeeUserDetails user) {
        byte[] randomBytes = new byte[TOKEN_BYTE_LENGTH];
        SECURE_RANDOM.nextBytes(randomBytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);

        Instant now = Instant.now();
        RefreshToken entity = RefreshToken.builder()
                .tokenHash(hashToken(rawToken))
                .employee(user.getEmployee())
                .admin(user.getAdmin())
                .expiryDate(now.plusMillis(refreshExpirationMs))
                .revoked(false)
                .createdAt(now)
                .build();

        refreshTokenRepository.save(entity);
        return rawToken;
    }

    @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
    public RotatedToken rotateToken(String rawToken) {
        RefreshToken existing = refreshTokenRepository.findByTokenHashWithPrincipal(hashToken(rawToken))
                .orElseThrow(() -> new InvalidRefreshTokenException("Invalid refresh token"));

        if (existing.isRevoked()) {
            throw new InvalidRefreshTokenException("Refresh token has been revoked");
        }
        if (!existing.getExpiryDate().isAfter(Instant.now())) {
            throw new InvalidRefreshTokenException("Refresh token has expired");
        }

        EmployeeUserDetails user;
        if (existing.getAdmin() != null) {
            user = new EmployeeUserDetails(existing.getAdmin());
        } else if (existing.getEmployee() != null) {
            user = new EmployeeUserDetails(existing.getEmployee());
        } else {
            throw new InvalidRefreshTokenException("Invalid refresh token");
        }

        if (!user.isEnabled()) {
            throw new InvalidRefreshTokenException("User account is disabled");
        }

        existing.setRevoked(true);
        refreshTokenRepository.save(existing);

        String newRawToken = createToken(user);
        return new RotatedToken(user, newRawToken);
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
    public int deleteUnwantedTokens() {
        return refreshTokenRepository.deleteUnwantedTokens(Instant.now());
    }

    public String hashToken(String rawToken) {
        return Hashing.sha256()
                .hashString(rawToken, StandardCharsets.UTF_8)
                .toString();
    }
}
