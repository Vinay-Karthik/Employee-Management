package org.example.employeemanagement;

import org.example.employeemanagement.entity.Employee;
import org.example.employeemanagement.entity.RefreshToken;
import org.example.employeemanagement.entity.Role;
import org.example.employeemanagement.repository.AdminRepository;
import org.example.employeemanagement.repository.AttendanceRepository;
import org.example.employeemanagement.repository.DepartmentRepository;
import org.example.employeemanagement.repository.EmployeeRepository;
import org.example.employeemanagement.repository.RefreshTokenRepository;
import org.example.employeemanagement.scheduler.RefreshTokenCleanupScheduler;
import org.example.employeemanagement.service.RefreshTokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
class RefreshTokenCleanupSchedulerTest {

    @Autowired
    private RefreshTokenCleanupScheduler cleanupScheduler;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private RefreshTokenService refreshTokenService;

    @Autowired
    private AdminRepository adminRepository;

    @Autowired
    private EmployeeRepository employeeRepository;

    @Autowired
    private DepartmentRepository departmentRepository;

    @Autowired
    private AttendanceRepository attendanceRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private CacheManager cacheManager;

    private Employee employee;

    @BeforeEach
    void setUp() {
        cacheManager.getCacheNames().forEach(name -> Objects.requireNonNull(cacheManager.getCache(name)).clear());
        refreshTokenRepository.deleteAll();
        attendanceRepository.deleteAll();
        employeeRepository.deleteAll();
        adminRepository.deleteAll();
        departmentRepository.deleteAll();

        employee = employeeRepository.save(Employee.builder()
                .username("alice")
                .name("Alice")
                .email("alice@example.com")
                .password(passwordEncoder.encode("password123"))
                .role(Role.ROLE_EMPLOYEE)
                .enabled(true)
                .createdAt(Instant.now())
                .hireDate(LocalDate.of(2025, 1, 15))
                .build());
    }

    @Test
    void cleanUpUnwantedTokensDeletesExpiredAndRevokedTokensWhileKeepingActiveOnes() {
        Instant now = Instant.now();

        RefreshToken activeToken = refreshTokenRepository.save(RefreshToken.builder()
                .tokenHash(refreshTokenService.hashToken("active-token"))
                .employee(employee)
                .expiryDate(now.plusSeconds(3600))
                .revoked(false)
                .createdAt(now)
                .build());

        RefreshToken expiredToken = refreshTokenRepository.save(RefreshToken.builder()
                .tokenHash(refreshTokenService.hashToken("expired-token"))
                .employee(employee)
                .expiryDate(now.minusSeconds(60))
                .revoked(false)
                .createdAt(now.minusSeconds(3600))
                .build());

        RefreshToken revokedToken = refreshTokenRepository.save(RefreshToken.builder()
                .tokenHash(refreshTokenService.hashToken("revoked-token"))
                .employee(employee)
                .expiryDate(now.plusSeconds(3600))
                .revoked(true)
                .createdAt(now)
                .build());

        RefreshToken expiredAndRevokedToken = refreshTokenRepository.save(RefreshToken.builder()
                .tokenHash(refreshTokenService.hashToken("expired-revoked-token"))
                .employee(employee)
                .expiryDate(now.minusSeconds(120))
                .revoked(true)
                .createdAt(now.minusSeconds(3600))
                .build());

        cleanupScheduler.cleanUpUnwantedTokens();

        assertEquals(1, refreshTokenRepository.count());
        assertTrue(refreshTokenRepository.findById(activeToken.getId()).isPresent());
        assertFalse(refreshTokenRepository.findById(expiredToken.getId()).isPresent());
        assertFalse(refreshTokenRepository.findById(revokedToken.getId()).isPresent());
        assertFalse(refreshTokenRepository.findById(expiredAndRevokedToken.getId()).isPresent());
    }
}
