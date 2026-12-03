package org.example.employeemanagement.service;

import lombok.AllArgsConstructor;
import org.example.employeemanagement.dto.AdminDto;
import org.example.employeemanagement.dto.ChangePasswordRequest;
import org.example.employeemanagement.dto.auth.AuthResponse;
import org.example.employeemanagement.dto.auth.LoginRequest;
import org.example.employeemanagement.dto.auth.RefreshTokenRequest;
import org.example.employeemanagement.dto.auth.RegisterRequest;
import org.example.employeemanagement.entity.Admin;
import org.example.employeemanagement.entity.Employee;
import org.example.employeemanagement.entity.Role;
import org.example.employeemanagement.entity.RotatedToken;
import org.example.employeemanagement.exception.DuplicateResourceException;
import org.example.employeemanagement.exception.ResourceNotFoundException;
import org.example.employeemanagement.mapper.AdminMapper;
import org.example.employeemanagement.repository.AdminRepository;
import org.example.employeemanagement.repository.EmployeeRepository;
import org.example.employeemanagement.repository.RefreshTokenRepository;
import org.example.employeemanagement.security.EmployeeUserDetails;
import org.example.employeemanagement.security.JwtService;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;

@Service
@AllArgsConstructor
public class AuthService {

    private static final String TOKEN_TYPE = "Bearer";

    private final AdminRepository adminRepository;
    private final EmployeeRepository employeeRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final AdminMapper adminMapper;

    @Transactional
    public AdminDto registerAdmin(RegisterRequest request, EmployeeUserDetails currentUser) {
        if (adminRepository.count() > 0) {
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

        if (adminRepository.existsByUsername(username) || employeeRepository.existsByUsername(username)) {
            throw new DuplicateResourceException("Username is already taken");
        }
        if (adminRepository.existsByEmailIgnoreCase(email) || employeeRepository.existsByEmailIgnoreCase(email)) {
            throw new DuplicateResourceException("Email is already registered");
        }

        Admin admin = Admin.builder()
                .username(username)
                .name(username)
                .email(email)
                .password(passwordEncoder.encode(request.getPassword()))
                .role(Role.ROLE_ADMIN)
                .enabled(true)
                .createdAt(Instant.now())
                .build();

        admin = adminRepository.save(admin);
        return adminMapper.toDto(admin);
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        String username = request.getUsername().trim();
        EmployeeUserDetails userDetails = adminRepository.findByUsername(username)
                .map(EmployeeUserDetails::new)
                .or(() -> employeeRepository.findByUsername(username).map(EmployeeUserDetails::new))
                .orElseThrow(() -> new BadCredentialsException("Invalid username or password"));

        if (!passwordEncoder.matches(request.getPassword(), userDetails.getPassword())) {
            throw new BadCredentialsException("Invalid username or password");
        }

        if (!userDetails.isEnabled()) {
            throw new BadCredentialsException("User account is disabled");
        }

        String refreshToken = refreshTokenService.createToken(userDetails);
        return buildAuthResponse(userDetails, refreshToken);
    }

    @Transactional
    public AuthResponse refresh(RefreshTokenRequest request) {
        RotatedToken rotated = refreshTokenService.rotateToken(request.getRefreshToken().trim());
        return buildAuthResponse(rotated.user(), rotated.refreshToken());
    }

    @Transactional
    public void logout(RefreshTokenRequest request) {
        refreshTokenService.revokeToken(request.getRefreshToken().trim());
    }

    @Caching(evict = {
            @CacheEvict(cacheNames = "admins", key = "#currentUser.username"),
            @CacheEvict(cacheNames = "users", key = "#currentUser.username")
    })
    @Transactional
    public void changePassword(ChangePasswordRequest request, EmployeeUserDetails currentUser) {
        if (currentUser.isAdmin()) {
            Admin admin = adminRepository.findById(currentUser.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Admin", "id", currentUser.getId()));

            if (!passwordEncoder.matches(request.getCurrentPassword(), admin.getPassword())) {
                throw new IllegalArgumentException("Current password is incorrect");
            }

            admin.setPassword(passwordEncoder.encode(request.getNewPassword()));
            adminRepository.save(admin);
            refreshTokenRepository.deleteByAdminId(admin.getId());
            return;
        }

        Employee employee = employeeRepository.findById(currentUser.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "id", currentUser.getId()));

        if (!passwordEncoder.matches(request.getCurrentPassword(), employee.getPassword())) {
            throw new IllegalArgumentException("Current password is incorrect");
        }

        employee.setPassword(passwordEncoder.encode(request.getNewPassword()));
        employeeRepository.save(employee);
        refreshTokenRepository.deleteByEmployeeId(employee.getId());
    }

    private AuthResponse buildAuthResponse(EmployeeUserDetails userDetails, String refreshToken) {
        return AuthResponse.builder()
                .accessToken(jwtService.generateAccessToken(userDetails))
                .refreshToken(refreshToken)
                .tokenType(TOKEN_TYPE)
                .expiresIn(jwtService.getAccessExpirationSeconds())
                .username(userDetails.getUsername())
                .role(userDetails.getRole().name())
                .build();
    }
}
