package org.example.employeemanagement.controller;

import jakarta.validation.Valid;
import org.example.employeemanagement.dto.AdminDto;
import org.example.employeemanagement.dto.ChangePasswordRequest;
import org.example.employeemanagement.dto.auth.AuthResponse;
import org.example.employeemanagement.dto.auth.LoginRequest;
import org.example.employeemanagement.dto.auth.RefreshTokenRequest;
import org.example.employeemanagement.dto.auth.RegisterRequest;
import org.example.employeemanagement.security.EmployeeUserDetails;
import org.example.employeemanagement.service.AuthService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register-admin")
    public ResponseEntity<AdminDto> registerAdmin(@Valid @RequestBody RegisterRequest request,
                                                  @AuthenticationPrincipal EmployeeUserDetails currentUser) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(authService.registerAdmin(request, currentUser));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.status(HttpStatus.OK)
                .body(authService.login(request));
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refresh(@Valid @RequestBody RefreshTokenRequest request) {
        return ResponseEntity.status(HttpStatus.OK)
                .body(authService.refresh(request));
    }

    @PostMapping("/logout")
    public ResponseEntity<Map<String, String>> logout(@Valid @RequestBody RefreshTokenRequest request) {
        authService.logout(request);
        return ResponseEntity.ok(Map.of("message", "Logged out successfully"));
    }

    @PostMapping("/change-password")
    public ResponseEntity<Map<String, String>> changePassword(
            @Valid @RequestBody ChangePasswordRequest request,
            @AuthenticationPrincipal EmployeeUserDetails currentUser) {
        authService.changePassword(request, currentUser);
        return ResponseEntity.ok(Map.of("message", "Password updated successfully"));
    }
}
