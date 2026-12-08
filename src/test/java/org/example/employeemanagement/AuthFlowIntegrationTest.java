package org.example.employeemanagement;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.employeemanagement.entity.Admin;
import org.example.employeemanagement.entity.Role;
import org.example.employeemanagement.repository.AdminRepository;
import org.example.employeemanagement.repository.AttendanceRepository;
import org.example.employeemanagement.repository.DepartmentRepository;
import org.example.employeemanagement.repository.EmployeeRepository;
import org.example.employeemanagement.security.TestKeycloakJwtSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthFlowIntegrationTest {

    private static final String AUTHORIZATION = "Authorization";
    private static final String ADMIN_KC_ID = "kc-admin-1";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AdminRepository adminRepository;

    @Autowired
    private EmployeeRepository employeeRepository;

    @Autowired
    private DepartmentRepository departmentRepository;

    @Autowired
    private AttendanceRepository attendanceRepository;

    @Autowired
    private CacheManager cacheManager;

    private String adminToken;

    @BeforeEach
    void setUp() {
        cacheManager.getCacheNames().forEach(name -> Objects.requireNonNull(cacheManager.getCache(name)).clear());
        attendanceRepository.deleteAll();
        employeeRepository.deleteAll();
        adminRepository.deleteAll();
        departmentRepository.deleteAll();

        adminRepository.save(Admin.builder()
                .keycloakId(ADMIN_KC_ID)
                .username("admin")
                .name("Admin")
                .email("admin@example.com")
                .role(Role.ROLE_ADMIN)
                .enabled(true)
                .createdAt(Instant.now())
                .build());

        adminToken = TestKeycloakJwtSupport.token(ADMIN_KC_ID, "ADMIN");
    }

    @Test
    void createEmployeeWithKeycloakIdGrantsAccessAndBlocksUnauthenticated() throws Exception {
        mockMvc.perform(post("/employees")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createEmployeeBody("kc-anon", "anon", "Anon", "anon@example.com", "2025-01-15")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        mockMvc.perform(post("/employees")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createEmployeeBody("kc-alice", "alice", "Alice", "alice@example.com", "2025-01-15")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.employee_Id").isNumber())
                .andExpect(jsonPath("$.keycloakId").value("kc-alice"))
                .andExpect(jsonPath("$.username").value("alice"))
                .andExpect(jsonPath("$.name").value("Alice"))
                .andExpect(jsonPath("$.email").value("alice@example.com"))
                .andExpect(jsonPath("$.role").value("ROLE_EMPLOYEE"))
                .andExpect(jsonPath("$.departmentId").doesNotExist());

        String aliceToken = TestKeycloakJwtSupport.token("kc-alice", "EMPLOYEE");

        mockMvc.perform(get("/employees"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/employees").header(AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].keycloakId").value("kc-alice"));
    }

    @Test
    void rejectsDuplicateUsernameOrKeycloakIdAndUnregisteredSubject() throws Exception {
        mockMvc.perform(post("/employees")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createEmployeeBody("kc-bob", "bob", "Bob", "bob@example.com", "2025-01-15")))
                .andExpect(status().isCreated());

        // Duplicate username is rejected.
        mockMvc.perform(post("/employees")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createEmployeeBody("kc-bob-2", "bob", "Bob Clone", "other@example.com", "2025-01-15")))
                .andExpect(status().isConflict());

        // Duplicate keycloakId is rejected.
        mockMvc.perform(post("/employees")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createEmployeeBody("kc-bob", "bob2", "Bob Two", "bob2@example.com", "2025-01-15")))
                .andExpect(status().isConflict());

        // Validly signed token for unregistered Keycloak ID is rejected with 401.
        String unknownToken = TestKeycloakJwtSupport.token("kc-unknown-user", "EMPLOYEE");
        mockMvc.perform(get("/employees").header(AUTHORIZATION, "Bearer " + unknownToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void tamperedAndExpiredTokensAreRejectedWith401() throws Exception {
        String token = adminToken;
        int index = token.length() - 5;
        char replacement = token.charAt(index) == 'a' ? 'b' : 'a';
        String tampered = token.substring(0, index) + replacement + token.substring(index + 1);

        mockMvc.perform(get("/employees").header(AUTHORIZATION, "Bearer " + tampered))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        String expired = TestKeycloakJwtSupport.expiredToken(ADMIN_KC_ID, "ADMIN");
        mockMvc.perform(get("/employees").header(AUTHORIZATION, "Bearer " + expired))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void employeesCannotWriteDepartmentsOrCreateEmployeesButAdminsCan() throws Exception {
        mockMvc.perform(post("/employees")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createEmployeeBody("kc-carol", "carol", "Carol", "carol@example.com", "2025-01-15")))
                .andExpect(status().isCreated());

        String employeeAccessToken = TestKeycloakJwtSupport.token("kc-carol", "EMPLOYEE");

        mockMvc.perform(post("/departments")
                        .header(AUTHORIZATION, "Bearer " + employeeAccessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Engineering\",\"code\":\"ENG\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/employees")
                        .header(AUTHORIZATION, "Bearer " + employeeAccessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createEmployeeBody("kc-carol2", "carol2", "Carol Two", "carol2@example.com", "2025-01-15")))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/departments")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Engineering\",\"code\":\"ENG\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Engineering"));
    }

    @Test
    void adminEndpointsStaySeparateFromEmployeesAndDisablingEmployeeBlocksAccess() throws Exception {
        assertEquals(0, employeeRepository.count());
        assertEquals(1, adminRepository.count());

        mockMvc.perform(get("/employees").header(AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0));

        mockMvc.perform(get("/admins").header(AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].username").value("admin"))
                .andExpect(jsonPath("$.content[0].keycloakId").value(ADMIN_KC_ID));

        mockMvc.perform(get("/admins/me").header(AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("admin"))
                .andExpect(jsonPath("$.role").value("ROLE_ADMIN"));

        mockMvc.perform(put("/admins/me")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Admin Updated",
                                "email", "admin.updated@example.com"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Admin Updated"))
                .andExpect(jsonPath("$.email").value("admin.updated@example.com"));

        // Admin cannot hit employee-only self-service endpoints (403).
        mockMvc.perform(put("/employees/me")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Should Fail",
                                "email", "fail@example.com"))))
                .andExpect(status().isForbidden());

        MvcResult eveRes = mockMvc.perform(post("/employees")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createEmployeeBody("kc-eve", "eve", "Eve", "eve@example.com", "2025-01-15")))
                .andExpect(status().isCreated())
                .andReturn();
        long eveId = body(eveRes).get("employee_Id").asLong();

        String eveToken = TestKeycloakJwtSupport.token("kc-eve", "EMPLOYEE");

        // Non-admin cannot access /admins endpoints (403).
        mockMvc.perform(get("/admins").header(AUTHORIZATION, "Bearer " + eveToken))
                .andExpect(status().isForbidden());

        // Disabling employee immediately blocks subsequent requests and evicts cache.
        mockMvc.perform(patch("/employees/" + eveId + "/status")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "employmentStatus", "TERMINATED",
                                "terminationDate", "2026-12-01"))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/employees").header(AUTHORIZATION, "Bearer " + eveToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("User account is disabled"));
    }

    private String createEmployeeBody(String keycloakId, String username, String name, String email, String hireDate) throws Exception {
        return objectMapper.writeValueAsString(Map.of(
                "keycloakId", keycloakId,
                "username", username,
                "name", name,
                "email", email,
                "hireDate", hireDate));
    }

    private JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }
}
