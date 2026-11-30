package org.example.employeemanagement;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.employeemanagement.entity.Role;
import org.example.employeemanagement.entity.User;
import org.example.employeemanagement.exception.InvalidJwtException;
import org.example.employeemanagement.repository.AttendanceRepository;
import org.example.employeemanagement.repository.DepartmentRepository;
import org.example.employeemanagement.repository.EmployeeRepository;
import org.example.employeemanagement.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
    private UserRepository userRepository;

    @Autowired
    private EmployeeRepository employeeRepository;

    @Autowired
    private DepartmentRepository departmentRepository;

    @Autowired
    private AttendanceRepository attendanceRepository;

    @BeforeEach
    void cleanDatabase() {
        attendanceRepository.deleteAll();
        employeeRepository.deleteAll();
        departmentRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void registerCreatesUserAndLoginGrantsAccessToProtectedEndpoints() throws Exception {
        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody("alice", "alice@example.com", "password123")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.username").value("alice"))
                .andExpect(jsonPath("$.email").value("alice@example.com"))
                .andExpect(jsonPath("$.role").value("ROLE_EMPLOYEE"))
                .andExpect(jsonPath("$.employeeId").doesNotExist())
                .andExpect(jsonPath("$.accessToken").doesNotExist());

        MvcResult loggedIn = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody("alice", "password123")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.role").value("ROLE_EMPLOYEE"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.employeeId").doesNotExist())
                .andReturn();

        String accessToken = body(loggedIn).get("accessToken").asText();

        mockMvc.perform(get("/employees"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/employees").header(AUTHORIZATION, "Bearer " + accessToken))
                .andExpect(status().isOk());
    }

    @Test
    void loginReturnsTokenAndRejectsBadCredentialsAndDuplicates() throws Exception {
        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody("bob", "bob@example.com", "password123")))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody("bob", "password123")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());

        // Wrong password is rejected.
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody("bob", "wrong-password")))
                .andExpect(status().isForbidden());

        // Duplicate registration is rejected.
        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody("bob", "other@example.com", "password123")))
                .andExpect(status().isConflict());
    }

    @Test
    void tamperedTokenIsRejected() throws Exception {
        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody("dave", "dave@example.com", "password123")))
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
    void employeesCannotWriteButAdminsCan() throws Exception {
        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody("carol", "carol@example.com", "password123")))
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
        userRepository.save(User.builder()
                .username("admin")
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
    void adminBootstrapAndAdminOnlyAdminCreation() throws Exception {
        // First admin can be created via API when no admin exists yet.
        mockMvc.perform(post("/auth/register-admin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody("superadmin", "superadmin@example.com", "adminpass123")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("ROLE_ADMIN"))
                .andExpect(jsonPath("$.employeeId").doesNotExist());

        // Once an admin exists, unauthenticated calls to /auth/register-admin are rejected (403).
        mockMvc.perform(post("/auth/register-admin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody("rogue", "rogue@example.com", "password123")))
                .andExpect(status().isForbidden());

        // Register a normal employee and get their token.
        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody("eve", "eve@example.com", "password123")))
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

    private String registerBody(String username, String email, String password) throws Exception {
        return objectMapper.writeValueAsString(
                Map.of("username", username, "email", email, "password", password));
    }

    private String loginBody(String username, String password) throws Exception {
        return objectMapper.writeValueAsString(
                Map.of("username", username, "password", password));
    }

    private JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }
}
