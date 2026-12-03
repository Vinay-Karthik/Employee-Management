package org.example.employeemanagement;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.employeemanagement.entity.Employee;
import org.example.employeemanagement.entity.EmploymentStatus;
import org.example.employeemanagement.entity.EmploymentType;
import org.example.employeemanagement.entity.Role;
import org.example.employeemanagement.repository.AttendanceRepository;
import org.example.employeemanagement.repository.DepartmentRepository;
import org.example.employeemanagement.repository.EmployeeRepository;
import org.example.employeemanagement.repository.RefreshTokenRepository;
import org.junit.jupiter.api.AfterEach;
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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Phase1EmployeeDepartmentIntegrationTest {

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
    private CacheManager cacheManager;

    private String adminToken;

    @BeforeEach
    void setUp() throws Exception {
        cleanAllData();

        employeeRepository.save(Employee.builder()
                .employeeCode("EMP-ADMIN")
                .username("admin")
                .name("Admin")
                .email("admin@example.com")
                .password(passwordEncoder.encode("adminpass123"))
                .role(Role.ROLE_ADMIN)
                .employmentType(EmploymentType.FULL_TIME)
                .employmentStatus(EmploymentStatus.ACTIVE)
                .enabled(true)
                .createdAt(Instant.now())
                .hireDate(LocalDate.of(2025, 1, 1))
                .build());

        adminToken = login("admin", "adminpass123").get("accessToken").asText();
    }

    @AfterEach
    void tearDown() {
        cleanAllData();
    }

    private void cleanAllData() {
        cacheManager.getCacheNames().forEach(name -> Objects.requireNonNull(cacheManager.getCache(name)).clear());
        refreshTokenRepository.deleteAll();
        attendanceRepository.deleteAll();
        departmentRepository.findAll().forEach(d -> {
            d.setManager(null);
            departmentRepository.save(d);
        });
        employeeRepository.findAll().forEach(e -> {
            e.setManager(null);
            e.setDepartment(null);
            employeeRepository.save(e);
        });
        employeeRepository.deleteAll();
        departmentRepository.deleteAll();
    }

    @Test
    void employeeSearchFilteringCodeGenerationAndManagerAssignmentWork() throws Exception {
        long engId = createDepartment("Engineering", "ENG", "Core product engineering", "CC-100");
        long hrId = createDepartment("Human Resources", "HR", "People operations", "CC-200");

        // Create lead with auto-generated employeeCode and custom jobTitle.
        MvcResult leadRes = mockMvc.perform(post("/employees")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "lead1",
                                "name", "Sarah Connor",
                                "email", "sarah@example.com",
                                "password", "password123",
                                "hireDate", "2025-01-10",
                                "jobTitle", "Engineering Lead",
                                "phone", "+1-555-0100",
                                "employmentType", "FULL_TIME",
                                "departmentId", engId))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.employeeCode").value(org.hamcrest.Matchers.startsWith("EMP-")))
                .andExpect(jsonPath("$.jobTitle").value("Engineering Lead"))
                .andExpect(jsonPath("$.employmentType").value("FULL_TIME"))
                .andExpect(jsonPath("$.employmentStatus").value("ACTIVE"))
                .andReturn();
        long leadId = body(leadRes).get("employee_Id").asLong();

        // Create junior reporting to Sarah with explicit employeeCode.
        MvcResult devRes = mockMvc.perform(post("/employees")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "employeeCode", "dev-007",
                                "username", "dev1",
                                "name", "John Matrix",
                                "email", "john@example.com",
                                "password", "password123",
                                "hireDate", "2025-02-01",
                                "jobTitle", "Backend Engineer",
                                "employmentType", "CONTRACT",
                                "departmentId", engId,
                                "managerId", leadId))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.employeeCode").value("DEV-007"))
                .andExpect(jsonPath("$.managerId").value(leadId))
                .andExpect(jsonPath("$.managerName").value("Sarah Connor"))
                .andReturn();
        long devId = body(devRes).get("employee_Id").asLong();

        // Duplicate employeeCode fails with 409 Conflict.
        mockMvc.perform(post("/employees")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "employeeCode", "DEV-007",
                                "username", "dev2",
                                "name", "Dup Code",
                                "email", "dup@example.com",
                                "password", "password123",
                                "hireDate", "2025-02-01",
                                "departmentId", hrId))))
                .andExpect(status().isConflict());

        // Filter by departmentId.
        mockMvc.perform(get("/employees").param("departmentId", String.valueOf(engId))
                        .header(AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2));

        // Filter by keyword matching jobTitle or employeeCode.
        mockMvc.perform(get("/employees").param("keyword", "backend")
                        .header(AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].username").value("dev1"));

        mockMvc.perform(get("/employees").param("keyword", "dev-007")
                        .header(AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].employee_Id").value(devId));

        // Update employee without departmentId (nullable) and verify self-manager is rejected.
        mockMvc.perform(put("/employees/" + devId)
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "John Matrix",
                                "email", "john@example.com",
                                "hireDate", "2025-02-01",
                                "managerId", devId))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Employee cannot be their own manager"));

        mockMvc.perform(put("/employees/" + devId)
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "John Matrix Updated",
                                "email", "john@example.com",
                                "hireDate", "2025-02-01",
                                "jobTitle", "Senior Engineer"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.departmentId").doesNotExist())
                .andExpect(jsonPath("$.jobTitle").value("Senior Engineer"));
    }

    @Test
    void employeeStatusTerminationRevokesTokensAndSelfServiceProfileAndPasswordWork() throws Exception {
        MvcResult empRes = mockMvc.perform(post("/employees")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "alice",
                                "name", "Alice",
                                "email", "alice@example.com",
                                "password", "password123",
                                "hireDate", "2025-01-15"))))
                .andExpect(status().isCreated())
                .andReturn();
        long aliceId = body(empRes).get("employee_Id").asLong();

        JsonNode aliceAuth = login("alice", "password123");
        String aliceToken = aliceAuth.get("accessToken").asText();
        String aliceRefresh = aliceAuth.get("refreshToken").asText();

        // Self-service profile update.
        mockMvc.perform(put("/employees/me")
                        .header(AUTHORIZATION, "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Alice Cooper",
                                "email", "alice.cooper@example.com",
                                "phone", "+1-555-0199"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Alice Cooper"))
                .andExpect(jsonPath("$.email").value("alice.cooper@example.com"))
                .andExpect(jsonPath("$.phone").value("+1-555-0199"));

        // Change password rejects wrong current password.
        mockMvc.perform(post("/employees/me/change-password")
                        .header(AUTHORIZATION, "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "currentPassword", "wrongpass",
                                "newPassword", "newpassword123"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Current password is incorrect"));

        // Change password succeeds, revokes old refresh token, and allows login with new password.
        mockMvc.perform(post("/employees/me/change-password")
                        .header(AUTHORIZATION, "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "currentPassword", "password123",
                                "newPassword", "newpassword123"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Password updated successfully"));

        mockMvc.perform(post("/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("refreshToken", aliceRefresh))))
                .andExpect(status().isUnauthorized());

        JsonNode newAuth = login("alice", "newpassword123");
        String newRefresh = newAuth.get("refreshToken").asText();

        // Terminate Alice -> disables account, sets terminationDate, revokes refresh tokens, filters by status.
        mockMvc.perform(patch("/employees/" + aliceId + "/status")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "employmentStatus", "TERMINATED",
                                "terminationDate", "2026-12-01"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.employmentStatus").value("TERMINATED"))
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.terminationDate").value("2026-12-01"));

        mockMvc.perform(post("/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("refreshToken", newRefresh))))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/employees").param("status", "TERMINATED")
                        .header(AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].username").value("alice"));
    }

    @Test
    void departmentManagerAssignmentEmployeeListAndCountsWork() throws Exception {
        long deptId = createDepartment("Finance", "FIN", "Corporate finance", "CC-300");

        MvcResult empRes = mockMvc.perform(post("/employees")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "mgr1",
                                "name", "Jane CFO",
                                "email", "jane@example.com",
                                "password", "password123",
                                "hireDate", "2025-01-05",
                                "departmentId", deptId))))
                .andExpect(status().isCreated())
                .andReturn();
        long mgrId = body(empRes).get("employee_Id").asLong();

        // Assign department manager.
        mockMvc.perform(put("/departments/" + deptId + "/manager")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("managerId", mgrId))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.managerId").value(mgrId))
                .andExpect(jsonPath("$.managerName").value("Jane CFO"))
                .andExpect(jsonPath("$.employeeCount").value(1))
                .andExpect(jsonPath("$.description").value("Corporate finance"))
                .andExpect(jsonPath("$.costCenter").value("CC-300"))
                .andExpect(jsonPath("$.active").value(true));

        // GET /departments/{id} reflects updated manager and count.
        mockMvc.perform(get("/departments/" + deptId).header(AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.managerName").value("Jane CFO"))
                .andExpect(jsonPath("$.employeeCount").value(1));

        // GET /departments/{id}/employees returns department employees for admin, 403 for employee.
        mockMvc.perform(get("/departments/" + deptId + "/employees")
                        .header(AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].username").value("mgr1"));

        String mgrToken = login("mgr1", "password123").get("accessToken").asText();
        mockMvc.perform(get("/departments/" + deptId + "/employees")
                        .header(AUTHORIZATION, "Bearer " + mgrToken))
                .andExpect(status().isForbidden());

        // Cannot delete an employee who is a department manager.
        mockMvc.perform(delete("/employees/" + mgrId)
                        .header(AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Cannot delete employee assigned as department manager"));
    }

    private long createDepartment(String name, String code, String description, String costCenter) throws Exception {
        MvcResult result = mockMvc.perform(post("/departments")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", name,
                                "code", code,
                                "description", description,
                                "costCenter", costCenter))))
                .andExpect(status().isCreated())
                .andReturn();
        return body(result).get("department_id").asLong();
    }

    private JsonNode login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return body(result);
    }

    private JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }
}
