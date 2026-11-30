package org.example.employeemanagement.service;

import org.example.employeemanagement.dto.auth.AuthResponse;
import org.example.employeemanagement.dto.auth.LoginRequest;
import org.example.employeemanagement.dto.auth.RegisterRequest;
import org.example.employeemanagement.dto.auth.UserResponse;
import org.example.employeemanagement.entity.Department;
import org.example.employeemanagement.entity.Employee;
import org.example.employeemanagement.entity.Role;
import org.example.employeemanagement.entity.User;
import org.example.employeemanagement.exception.DuplicateResourceException;
import org.example.employeemanagement.repository.DepartmentRepository;
import org.example.employeemanagement.repository.EmployeeRepository;
import org.example.employeemanagement.repository.UserRepository;
import org.example.employeemanagement.security.JwtService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;

@Service
@Transactional(readOnly = true)
public class AuthService {

    private static final String TOKEN_TYPE = "Bearer";
    private static final String DEFAULT_DEPARTMENT_NAME = "General";
    private static final String DEFAULT_DEPARTMENT_CODE = "GEN";

    private final UserRepository userRepository;
    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final TransactionTemplate transactionTemplate;
    private final Object adminBootstrapLock = new Object();

    public AuthService(UserRepository userRepository,
                       EmployeeRepository employeeRepository,
                       DepartmentRepository departmentRepository,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService,
                       PlatformTransactionManager transactionManager) {
        this.userRepository = userRepository;
        this.employeeRepository = employeeRepository;
        this.departmentRepository = departmentRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Transactional
    public UserResponse register(RegisterRequest request) {
        return createUserWithEmployee(request, Role.ROLE_EMPLOYEE);
    }

    public UserResponse registerAdmin(RegisterRequest request, User currentUser) {
        synchronized (adminBootstrapLock) {
            return transactionTemplate.execute(status -> {
                if (userRepository.existsByRole(Role.ROLE_ADMIN)) {
                    if (currentUser == null) {
                        throw new InsufficientAuthenticationException(
                                "Admin authentication is required to create additional admins");
                    }
                    if (currentUser.getRole() != Role.ROLE_ADMIN) {
                        throw new AccessDeniedException("Only admins can create another admin account");
                    }
                }
                return createUserWithEmployee(request, Role.ROLE_ADMIN);
            });
        }
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        String username = request.getUsername().trim();
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new BadCredentialsException("Invalid username or password"));

        if (!passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            throw new BadCredentialsException("Invalid username or password");
        }

        if (!user.isEnabled()) {
            throw new BadCredentialsException("User account is disabled");
        }

        return issueAccessToken(user);
    }

    private UserResponse createUserWithEmployee(RegisterRequest request, Role role) {
        String username = request.getUsername().trim();
        String email = request.getEmail().trim().toLowerCase(Locale.ROOT);
        String employeeName = (request.getName() != null && !request.getName().isBlank())
                ? request.getName().trim()
                : username;

        if (userRepository.existsByUsername(username)) {
            throw new DuplicateResourceException("Username is already taken");
        }
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new DuplicateResourceException("Email is already registered");
        }

        User user = User.builder()
                .username(username)
                .email(email)
                .password(passwordEncoder.encode(request.getPassword()))
                .role(role)
                .enabled(true)
                .createdAt(Instant.now())
                .build();

        try {
            user = userRepository.save(user);
        } catch (DataIntegrityViolationException ex) {
            throw new DuplicateResourceException("Username or email is already registered");
        }

        Employee employee = linkOrCreateEmployee(user, employeeName, email);
        return toUserResponse(user, employee.getId());
    }

    private Employee linkOrCreateEmployee(User user, String employeeName, String email) {
        Employee existing = employeeRepository.findByEmailIgnoreCase(email).orElse(null);
        if (existing != null) {
            if (existing.getUser() != null) {
                throw new DuplicateResourceException("An employee with this email is already linked to another user");
            }
            existing.linkUser(user);
            return employeeRepository.save(existing);
        }

        Department defaultDepartment = getOrCreateDefaultDepartment();
        Employee newEmployee = Employee.builder()
                .name(employeeName)
                .email(email)
                .hireDate(LocalDate.now())
                .department(defaultDepartment)
                .build();
        newEmployee.linkUser(user);
        return employeeRepository.save(newEmployee);
    }

    private Department getOrCreateDefaultDepartment() {
        return departmentRepository.findByCodeIgnoreCase(DEFAULT_DEPARTMENT_CODE)
                .orElseGet(() -> {
                    try {
                        return departmentRepository.saveAndFlush(Department.builder()
                                .name(DEFAULT_DEPARTMENT_NAME)
                                .code(DEFAULT_DEPARTMENT_CODE)
                                .build());
                    } catch (DataIntegrityViolationException ex) {
                        return departmentRepository.findByCodeIgnoreCase(DEFAULT_DEPARTMENT_CODE)
                                .orElseThrow(() -> ex);
                    }
                });
    }

    private UserResponse toUserResponse(User user, Long employeeId) {
        return UserResponse.builder()
                .id(user.getId())
                .username(user.getUsername())
                .email(user.getEmail())
                .role(user.getRole().name())
                .employeeId(employeeId)
                .build();
    }

    private AuthResponse issueAccessToken(User user) {
        return AuthResponse.builder()
                .accessToken(jwtService.generateAccessToken(user))
                .tokenType(TOKEN_TYPE)
                .expiresIn(jwtService.getAccessExpirationSeconds())
                .username(user.getUsername())
                .role(user.getRole().name())
                .employeeId(resolveEmployeeId(user))
                .build();
    }

    private Long resolveEmployeeId(User user) {
        Employee employee = user.getEmployee();
        if (employee != null) {
            return employee.getId();
        }
        return employeeRepository.findByUserId(user.getId())
                .map(Employee::getId)
                .orElse(null);
    }
}
