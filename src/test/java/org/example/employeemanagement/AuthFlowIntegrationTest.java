package org.example.employeemanagement;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.employeemanagement.entity.Employee;
import org.example.employeemanagement.entity.RefreshToken;
import org.example.employeemanagement.entity.Role;
import org.example.employeemanagement.exception.InvalidJwtException;
import org.example.employeemanagement.repository.AttendanceRepository;
import org.example.employeemanagement.repository.DepartmentRepository;
import org.example.employeemanagement.repository.EmployeeRepository;
import org.example.employeemanagement.repository.RefreshTokenRepository;
import org.example.employeemanagement.service.RefreshTokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthFlowIntegrationTest {

    private static final String AUTHORIZATION = "Authorization";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private EmployeeRepository employeeRepository;

    @Autowired
    private DepartmentRepository departmentRepository;

    @Autowired
    private AttendanceRepository attendanceRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private RefreshTokenService refreshTokenService;

    @Autowired
    private CacheManager cacheManager;

    @BeforeEach
    void cleanDatabase() {
        cacheManager.getCacheNames().forEach(name -> Objects.requireNonNull(cacheManager.getCache(name)).clear());
        refreshTokenRepository.deleteAll();
        attendanceRepository.deleteAll();
        employeeRepository.deleteAll();
        departmentRepository.deleteAll();
    }

    @Test
    void createEmployeeReturnsIdAndLoginGrantsAccessToProtectedEndpoints() throws Exception {
        mockMvc.perform(post("/employees")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createEmployeeBody("alice", "Alice", "alice@example.com", "password123", "2025-01-15")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.employee_Id").isNumber())
                .andExpect(jsonPath("$.username").value("alice"))
                .andExpect(jsonPath("$.name").value("Alice"))
                .andExpect(jsonPath("$.email").value("alice@example.com"))
                .andExpect(jsonPath("$.role").value("ROLE_EMPLOYEE"))
                .andExpect(jsonPath("$.departmentId").doesNotExist())
                .andExpect(jsonPath("$.password").doesNotExist());

        MvcResult loggedIn = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody("alice", "password123")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.role").value("ROLE_EMPLOYEE"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andReturn();

        JsonNode loginJson = body(loggedIn);
        String accessToken = loginJson.get("accessToken").asText();
        String refreshToken = loginJson.get("refreshToken").asText();

        // Only the SHA-256 hash is persisted in the DB, never the raw token.
        assertTrue(refreshTokenRepository.findByTokenHash(refreshToken).isEmpty());
        assertTrue(refreshTokenRepository.findByTokenHash(refreshTokenService.hashToken(refreshToken)).isPresent());

        mockMvc.perform(get("/employees"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/employees").header(AUTHORIZATION, "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1));
    }

    @Test
    void refreshRotatesTokenAndRejectsReusedExpiredOrMissingTokens() throws Exception {
        mockMvc.perform(post("/employees")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createEmployeeBody("frank", "Frank", "frank@example.com", "password123", "2025-01-15")))
                .andExpect(status().isCreated());

        MvcResult loginResult = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody("frank", "password123")))
                .andExpect(status().isOk())
                .andReturn();

        String firstRefreshToken = body(loginResult).get("refreshToken").asText();

        // Rotate refresh token.
        MvcResult refreshResult = mockMvc.perform(post("/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(refreshBody(firstRefreshToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andExpect(jsonPath("$.username").value("frank"))
                .andReturn();

        String rotatedRefreshToken = body(refreshResult).get("refreshToken").asText();
        String newAccessToken = body(refreshResult).get("accessToken").asText();
        assertNotEquals(firstRefreshToken, rotatedRefreshToken);

        // Old refresh token is revoked and cannot be reused.
        RefreshToken oldEntity = refreshTokenRepository
                .findByTokenHash(refreshTokenService.hashToken(firstRefreshToken))
                .orElseThrow();
        assertTrue(oldEntity.isRevoked());

        mockMvc.perform(post("/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(refreshBody(firstRefreshToken)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Refresh token has been revoked"));

        // New access token works on protected endpoints.
        mockMvc.perform(get("/employees").header(AUTHORIZATION, "Bearer " + newAccessToken))
                .andExpect(status().isOk());

        // Unknown refresh token is rejected.
        mockMvc.perform(post("/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(refreshBody("non-existent-refresh-token")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid refresh token"));

        // Expired refresh token is rejected.
        RefreshToken currentEntity = refreshTokenRepository
                .findByTokenHash(refreshTokenService.hashToken(rotatedRefreshToken))
                .orElseThrow();
        currentEntity.setExpiryDate(Instant.now().minusSeconds(60));
        refreshTokenRepository.save(currentEntity);

        mockMvc.perform(post("/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(refreshBody(rotatedRefreshToken)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Refresh token has expired"));
    }

    @Test
    void logoutRevokesRefreshTokenAndBlocksFurtherRefresh() throws Exception {
        mockMvc.perform(post("/employees")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createEmployeeBody("grace", "Grace", "grace@example.com", "password123", "2025-01-15")))
                .andExpect(status().isCreated());

        MvcResult loginResult = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody("grace", "password123")))
                .andExpect(status().isOk())
                .andReturn();

        String refreshToken = body(loginResult).get("refreshToken").asText();

        mockMvc.perform(post("/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(refreshBody(refreshToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Logged out successfully"));

        RefreshToken entity = refreshTokenRepository
                .findByTokenHash(refreshTokenService.hashToken(refreshToken))
                .orElseThrow();
        assertTrue(entity.isRevoked());

        mockMvc.perform(post("/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(refreshBody(refreshToken)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Refresh token has been revoked"));
    }

    @Test
    void loginReturnsTokenAndRejectsBadCredentialsAndDuplicates() throws Exception {
        mockMvc.perform(post("/employees")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createEmployeeBody("bob", "Bob", "bob@example.com", "password123", "2025-01-15")))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody("bob", "password123")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty());

        // Wrong password is rejected with 401 Unauthorized JSON ErrorResponse.
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody("bob", "wrong-password")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Invalid username or password"));

        // Duplicate employee username is rejected.
        mockMvc.perform(post("/employees")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createEmployeeBody("bob", "Bob Clone", "other@example.com", "password123", "2025-01-15")))
                .andExpect(status().isConflict());
    }

    @Test
    void tamperedTokenIsRejected() throws Exception {
        mockMvc.perform(post("/employees")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createEmployeeBody("dave", "Dave", "dave@example.com", "password123", "2025-01-15")))
                .andExpect(status().isCreated());

        MvcResult loggedIn = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody("dave", "password123")))
                .andExpect(status().isOk())
                .andReturn();

        String token = body(loggedIn).get("accessToken").asText();
        int index = token.length() / 2;
        char replacement = token.charAt(index) == 'a' ? 'b' : 'a';
        String tampered = token.substring(0, index) + replacement + token.substring(index + 1);

        InvalidJwtException ex = assertThrows(InvalidJwtException.class, () ->
                mockMvc.perform(get("/employees").header(AUTHORIZATION, "Bearer " + tampered)));
        assertEquals("Invalid access token", ex.getMessage());
    }

    @Test
    void employeesCannotWriteDepartmentsButAdminsCan() throws Exception {
        mockMvc.perform(post("/employees")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createEmployeeBody("carol", "Carol", "carol@example.com", "password123", "2025-01-15")))
                .andExpect(status().isCreated());

        MvcResult employeeLogin = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody("carol", "password123")))
                .andExpect(status().isOk())
                .andReturn();

        String employeeAccessToken = body(employeeLogin).get("accessToken").asText();

        mockMvc.perform(post("/departments")
                        .header(AUTHORIZATION, "Bearer " + employeeAccessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Engineering\",\"code\":\"ENG\"}"))
                .andExpect(status().isForbidden());

        // Seed an administrator directly.
        employeeRepository.save(Employee.builder()
                .username("admin")
                .name("Admin")
                .email("admin@example.com")
                .password(passwordEncoder.encode("adminpass123"))
                .role(Role.ROLE_ADMIN)
                .enabled(true)
                .createdAt(Instant.now())
                .hireDate(LocalDate.of(2025, 1, 1))
                .build());

        MvcResult adminLogin = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody("admin", "adminpass123")))
                .andExpect(status().isOk())
                .andReturn();

        String adminAccessToken = body(adminLogin).get("accessToken").asText();

        mockMvc.perform(post("/departments")
                        .header(AUTHORIZATION, "Bearer " + adminAccessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Engineering\",\"code\":\"ENG\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Engineering"));
    }

    @Test
    void adminBootstrapAndAdminOnlyAdminCreation() throws Exception {
        // First admin can be created via API when no admin exists yet.
        mockMvc.perform(post("/auth/register-admin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody("superadmin", "superadmin@example.com", "adminpass123")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.employee_Id").isNumber())
                .andExpect(jsonPath("$.role").value("ROLE_ADMIN"));

        // Once an admin exists, unauthenticated calls to /auth/register-admin are rejected (401).
        mockMvc.perform(post("/auth/register-admin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody("rogue", "rogue@example.com", "password123")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        // Create a normal employee directly and get their token.
        mockMvc.perform(post("/employees")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createEmployeeBody("eve", "Eve", "eve@example.com", "password123", "2025-01-15")))
                .andExpect(status().isCreated());

        String eveToken = body(mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody("eve", "password123")))
                .andExpect(status().isOk())
                .andReturn()).get("accessToken").asText();

        // Non-admin cannot create another admin (403).
        mockMvc.perform(post("/auth/register-admin")
                        .header(AUTHORIZATION, "Bearer " + eveToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody("rogue2", "rogue2@example.com", "password123")))
                .andExpect(status().isForbidden());

        // Login as first admin.
        String adminToken = body(mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody("superadmin", "adminpass123")))
                .andExpect(status().isOk())
                .andReturn()).get("accessToken").asText();

        // Existing admin can create another admin via /auth/register-admin (201).
        mockMvc.perform(post("/auth/register-admin")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody("admin2", "admin2@example.com", "adminpass123")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("ROLE_ADMIN"));
    }

    private String createEmployeeBody(String username, String name, String email, String password, String hireDate) throws Exception {
        return objectMapper.writeValueAsString(Map.of(
                "username", username,
                "name", name,
                "email", email,
                "password", password,
                "hireDate", hireDate));
    }

    private String registerBody(String username, String email, String password) throws Exception {
        return objectMapper.writeValueAsString(
                Map.of("username", username, "email", email, "password", password));
    }

    private String loginBody(String username, String password) throws Exception {
        return objectMapper.writeValueAsString(
                Map.of("username", username, "password", password));
    }

    private String refreshBody(String refreshToken) throws Exception {
        return objectMapper.writeValueAsString(Map.of("refreshToken", refreshToken));
    }

    private JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }
}
