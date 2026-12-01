package org.example.employeemanagement.service;

import lombok.AllArgsConstructor;
import org.example.employeemanagement.dto.EmployeeDto;
import org.example.employeemanagement.dto.auth.AuthResponse;
import org.example.employeemanagement.dto.auth.LoginRequest;
import org.example.employeemanagement.dto.auth.RefreshTokenRequest;
import org.example.employeemanagement.dto.auth.RegisterRequest;
import org.example.employeemanagement.entity.Employee;
import org.example.employeemanagement.entity.Role;
import org.example.employeemanagement.exception.DuplicateResourceException;
import org.example.employeemanagement.repository.EmployeeRepository;
import org.example.employeemanagement.security.JwtService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;

@Service
@AllArgsConstructor
public class AuthService {

    private static final String TOKEN_TYPE = "Bearer";

    private final EmployeeRepository employeeRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final AuditLogService auditLogService;

    @Transactional
    public EmployeeDto registerAdmin(RegisterRequest request, Employee currentUser) {
        if (employeeRepository.existsByRole(Role.ROLE_ADMIN)) {
            if (currentUser == null) {
                throw new InsufficientAuthenticationException(
                        "Admin authentication is required to create additional admins");
            }
            if (currentUser.getRole() != Role.ROLE_ADMIN) {
                throw new AccessDeniedException("Only admins can create another admin account");
            }
        }

        String username = request.getUsername().trim();
        String email = request.getEmail().trim().toLowerCase(Locale.ROOT);

        if (employeeRepository.existsByUsername(username)) {
            throw new DuplicateResourceException("Username is already taken");
        }
        if (employeeRepository.existsByEmailIgnoreCase(email)) {
            throw new DuplicateResourceException("Email is already registered");
        }

        Employee admin = Employee.builder()
                .username(username)
                .name(username)
                .email(email)
                .password(passwordEncoder.encode(request.getPassword()))
                .role(Role.ROLE_ADMIN)
                .enabled(true)
                .createdAt(Instant.now())
                .hireDate(LocalDate.now())
                .build();

        admin = employeeRepository.save(admin);
        auditLogService.record(
                currentUser != null ? currentUser.getUsername() : admin.getUsername(),
                "REGISTER_ADMIN",
                "Registered admin username=" + admin.getUsername());

        return EmployeeDto.builder()
                .employee_Id(admin.getId())
                .username(admin.getUsername())
                .name(admin.getName())
                .email(admin.getEmail())
                .hireDate(admin.getHireDate())
                .role(admin.getRole().name())
                .build();
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        String username = request.getUsername().trim();
        Employee employee = employeeRepository.findByUsername(username)
                .orElseThrow(() -> new BadCredentialsException("Invalid username or password"));

        if (!passwordEncoder.matches(request.getPassword(), employee.getPassword())) {
            throw new BadCredentialsException("Invalid username or password");
        }

        if (!employee.isEnabled()) {
            throw new BadCredentialsException("User account is disabled");
        }

        String refreshToken = refreshTokenService.createToken(employee);
        auditLogService.record(employee.getUsername(), "LOGIN", "User logged in");
        return buildAuthResponse(employee, refreshToken);
    }

    @Transactional
    public AuthResponse refresh(RefreshTokenRequest request) {
        RefreshTokenService.RotatedToken rotated = refreshTokenService.rotateToken(request.getRefreshToken().trim());
        auditLogService.record(rotated.employee().getUsername(), "REFRESH_TOKEN", "Rotated refresh token");
        return buildAuthResponse(rotated.employee(), rotated.refreshToken());
    }

    @Transactional
    public void logout(RefreshTokenRequest request) {
        String username = refreshTokenService.revokeToken(request.getRefreshToken().trim());
        auditLogService.record(username, "LOGOUT", "Revoked refresh token");
    }

    private AuthResponse buildAuthResponse(Employee employee, String refreshToken) {
        return AuthResponse.builder()
                .accessToken(jwtService.generateAccessToken(employee))
                .refreshToken(refreshToken)
                .tokenType(TOKEN_TYPE)
                .expiresIn(jwtService.getAccessExpirationSeconds())
                .username(employee.getUsername())
                .role(employee.getRole().name())
                .build();
    }
}
