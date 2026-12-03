package org.example.employeemanagement;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.employeemanagement.entity.Admin;
import org.example.employeemanagement.entity.RefreshToken;
import org.example.employeemanagement.entity.Role;
import org.example.employeemanagement.exception.InvalidJwtException;
import org.example.employeemanagement.repository.AdminRepository;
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
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
    private AdminRepository adminRepository;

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
        adminRepository.deleteAll();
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
        char replacement = 'a';
        if (token.charAt(index) == 'a') {
            replacement = 'b';
        }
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

        // Seed an administrator directly in admins table.
        adminRepository.save(Admin.builder()
                .username("admin")
                .name("Admin")
                .email("admin@example.com")
                .password(passwordEncoder.encode("adminpass123"))
                .role(Role.ROLE_ADMIN)
                .enabled(true)
                .createdAt(Instant.now())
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
    void adminBootstrapAndAdminOnlyEndpointsStaySeparateFromEmployees() throws Exception {
        // First admin can be created via API when no admin exists yet; stored in admins table, NOT employees.
        mockMvc.perform(post("/auth/register-admin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody("superadmin", "superadmin@example.com", "adminpass123")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.username").value("superadmin"))
                .andExpect(jsonPath("$.name").value("superadmin"))
                .andExpect(jsonPath("$.email").value("superadmin@example.com"))
                .andExpect(jsonPath("$.role").value("ROLE_ADMIN"))
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.employee_Id").doesNotExist())
                .andExpect(jsonPath("$.employeeCode").doesNotExist());

        assertEquals(0, employeeRepository.count());
        assertEquals(1, adminRepository.count());

        // Once an admin exists, unauthenticated calls to /auth/register-admin are rejected (401).
        mockMvc.perform(post("/auth/register-admin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody("rogue", "rogue@example.com", "password123")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        // Login as first admin -> GET /employees returns 0 employees; /admins & /admins/me work.
        JsonNode adminLogin = body(mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody("superadmin", "adminpass123")))
                .andExpect(status().isOk())
                .andReturn());
        String adminToken = adminLogin.get("accessToken").asText();
        String adminRefresh = adminLogin.get("refreshToken").asText();

        mockMvc.perform(get("/employees").header(AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0));

        mockMvc.perform(get("/admins").header(AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].username").value("superadmin"));

        mockMvc.perform(get("/admins/me").header(AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("superadmin"))
                .andExpect(jsonPath("$.role").value("ROLE_ADMIN"));

        mockMvc.perform(put("/admins/me")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Super Admin Updated",
                                "email", "superadmin.updated@example.com"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Super Admin Updated"))
                .andExpect(jsonPath("$.email").value("superadmin.updated@example.com"));

        // Admin cannot hit employee-only self-service endpoints even if IDs match (403).
        mockMvc.perform(put("/employees/me")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Should Fail",
                                "email", "fail@example.com"))))
                .andExpect(status().isForbidden());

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

        // Non-admin cannot access /admins endpoints or create another admin (403).
        mockMvc.perform(get("/admins").header(AUTHORIZATION, "Bearer " + eveToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/auth/register-admin")
                        .header(AUTHORIZATION, "Bearer " + eveToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody("rogue2", "rogue2@example.com", "password123")))
                .andExpect(status().isForbidden());

        // Existing admin can create another admin via /auth/register-admin (201).
        mockMvc.perform(post("/auth/register-admin")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody("admin2", "admin2@example.com", "adminpass123")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value("admin2"))
                .andExpect(jsonPath("$.role").value("ROLE_ADMIN"));

        // Admin changes password via shared POST /auth/change-password -> revokes old refresh token & allows login with new password.
        mockMvc.perform(post("/auth/change-password")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "currentPassword", "adminpass123",
                                "newPassword", "newadminpass123"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Password updated successfully"));

        mockMvc.perform(post("/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(refreshBody(adminRefresh)))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody("superadmin", "newadminpass123")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ROLE_ADMIN"))
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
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
