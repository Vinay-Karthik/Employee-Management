package org.example.employeemanagement;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.employeemanagement.entity.Role;
import org.example.employeemanagement.entity.User;
import org.example.employeemanagement.repository.AttendanceRepository;
import org.example.employeemanagement.repository.DepartmentRepository;
import org.example.employeemanagement.repository.EmployeeRepository;
import org.example.employeemanagement.repository.UserRepository;
import org.example.employeemanagement.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "rate-limit.enabled=true",
        "rate-limit.auth-requests-per-minute=3",
        "rate-limit.api-requests-per-minute=2"
})
class RateLimitIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EmployeeRepository employeeRepository;

    @Autowired
    private DepartmentRepository departmentRepository;

    @Autowired
    private AttendanceRepository attendanceRepository;

    private String aliceToken;
    private String bobToken;

    @BeforeEach
    void setUp() {
        attendanceRepository.deleteAll();
        employeeRepository.deleteAll();
        departmentRepository.deleteAll();
        userRepository.deleteAll();

        User alice = userRepository.save(User.builder()
                .username("alice")
                .email("alice@example.com")
                .password(passwordEncoder.encode("password123"))
                .role(Role.ROLE_EMPLOYEE)
                .enabled(true)
                .createdAt(Instant.now())
                .build());

        User bob = userRepository.save(User.builder()
                .username("bob")
                .email("bob@example.com")
                .password(passwordEncoder.encode("password123"))
                .role(Role.ROLE_EMPLOYEE)
                .enabled(true)
                .createdAt(Instant.now())
                .build());

        aliceToken = jwtService.generateAccessToken(alice);
        bobToken = jwtService.generateAccessToken(bob);
    }

    @Test
    void rateLimitsAuthAndPerUserApiRequestsSeparatelyAndSkipsActuator() throws Exception {
        String loginBody = objectMapper.writeValueAsString(Map.of("username", "alice", "password", "password123"));

        // Auth bucket allows 3 requests per minute per IP.
        mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON).content(loginBody))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Rate-Limit-Remaining", "2"));
        mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON).content(loginBody))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Rate-Limit-Remaining", "1"));
        mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON).content(loginBody))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Rate-Limit-Remaining", "0"));

        // 4th auth request is rejected with 429 Too Many Requests.
        mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON).content(loginBody))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(header().string("X-Rate-Limit-Remaining", "0"))
                .andExpect(jsonPath("$.status").value(429));

        // API bucket allows 2 requests per minute per authenticated user (alice).
        mockMvc.perform(get("/employees").header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Rate-Limit-Remaining", "1"));
        mockMvc.perform(get("/employees").header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Rate-Limit-Remaining", "0"));
        mockMvc.perform(get("/employees").header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.status").value(429));

        // Different authenticated user (bob) has an independent API bucket.
        mockMvc.perform(get("/employees").header("Authorization", "Bearer " + bobToken))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Rate-Limit-Remaining", "1"));

        // Actuator health is excluded from rate limiting.
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("X-Rate-Limit-Remaining"));
    }
}
