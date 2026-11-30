package org.example.employeemanagement.service;

import org.example.employeemanagement.dto.auth.AuthResponse;
import org.example.employeemanagement.dto.auth.LoginRequest;
import org.example.employeemanagement.dto.auth.RegisterRequest;
import org.example.employeemanagement.dto.auth.UserResponse;
import org.example.employeemanagement.entity.Role;
import org.example.employeemanagement.entity.User;
import org.example.employeemanagement.exception.DuplicateResourceException;
import org.example.employeemanagement.repository.UserRepository;
import org.example.employeemanagement.security.JwtService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;

@Service
@Transactional(readOnly = true)
public class AuthService {

    private static final String TOKEN_TYPE = "Bearer";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;

    public AuthService(UserRepository userRepository,
                       PasswordEncoder passwordEncoder,
                       AuthenticationManager authenticationManager,
                       JwtService jwtService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String username = request.getUsername().trim();
        String email = request.getEmail().trim().toLowerCase(Locale.ROOT);

        if (userRepository.existsByUsername(username)) {
            throw new DuplicateResourceException("Username is already taken");
        }
        if (userRepository.existsByEmail(email)) {
            throw new DuplicateResourceException("Email is already registered");
        }

        User user = User.builder()
                .username(username)
                .email(email)
                .password(passwordEncoder.encode(request.getPassword()))
                .role(Role.ROLE_EMPLOYEE)
                .enabled(true)
                .createdAt(Instant.now())
                .build();

        try {
            userRepository.save(user);
        } catch (DataIntegrityViolationException ex) {
            // Handles the race where another request registered the same account first.
            throw new DuplicateResourceException("Username or email is already registered");
        }

        return issueAccessToken(user);
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.getUsername().trim(), request.getPassword()));
        User user = (User) authentication.getPrincipal();
        return issueAccessToken(user);
    }

    public UserResponse me(User user) {
        return new UserResponse(user.getId(), user.getUsername(), user.getEmail(), user.getRole().name());
    }

    private AuthResponse issueAccessToken(User user) {
        return new AuthResponse(
                jwtService.generateAccessToken(user),
                TOKEN_TYPE,
                jwtService.getAccessExpirationSeconds(),
                user.getUsername(),
                user.getRole().name());
    }
}
