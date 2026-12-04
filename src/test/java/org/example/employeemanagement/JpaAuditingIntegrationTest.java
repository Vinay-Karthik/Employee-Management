package org.example.employeemanagement;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.employeemanagement.config.AuditorAwareImpl;
import org.example.employeemanagement.entity.Admin;
import org.example.employeemanagement.entity.Department;
import org.example.employeemanagement.entity.Employee;
import org.example.employeemanagement.entity.Role;
import org.example.employeemanagement.repository.*;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class JpaAuditingIntegrationTest {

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
    private HolidayRepository holidayRepository;

    @Autowired
    private LeaveRequestRepository leaveRequestRepository;

    @Autowired
    private LeaveBalanceRepository leaveBalanceRepository;

    @Autowired
    private PayslipRepository payslipRepository;

    @Autowired
    private SalaryStructureRepository salaryStructureRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private CacheManager cacheManager;

    private Admin admin1;
    private Admin admin2;

    @BeforeEach
    void setUp() {
        cacheManager.getCacheNames().forEach(name -> Objects.requireNonNull(cacheManager.getCache(name)).clear());
        refreshTokenRepository.deleteAll();
        payslipRepository.deleteAll();
        salaryStructureRepository.deleteAll();
        leaveRequestRepository.deleteAll();
        leaveBalanceRepository.deleteAll();
        attendanceRepository.deleteAll();
        holidayRepository.deleteAll();
        employeeRepository.deleteAll();
        departmentRepository.deleteAll();
        adminRepository.deleteAll();

        admin1 = adminRepository.save(Admin.builder()
                .username("admin1")
                .name("Admin One")
                .email("admin1@example.com")
                .password(passwordEncoder.encode("adminpass123"))
                .role(Role.ROLE_ADMIN)
                .enabled(true)
                .build());

        admin2 = adminRepository.save(Admin.builder()
                .username("admin2")
                .name("Admin Two")
                .email("admin2@example.com")
                .password(passwordEncoder.encode("adminpass123"))
                .role(Role.ROLE_ADMIN)
                .enabled(true)
                .build());
    }

    @Test
    void setsSystemAuditorWhenSavedOutsideAuthenticatedRequest() {
        assertNotNull(admin1.getCreatedAt());
        assertNotNull(admin1.getUpdatedAt());
        assertEquals(AuditorAwareImpl.SYSTEM_AUDITOR, admin1.getCreatedBy());
        assertEquals(AuditorAwareImpl.SYSTEM_AUDITOR, admin1.getUpdatedBy());
    }

    @Test
    void setsAndPreservesCreatedAndUpdatedAuditFieldsAcrossUsers() throws Exception {
        String admin1Token = login("admin1", "adminpass123");
        String admin2Token = login("admin2", "adminpass123");

        MvcResult createDeptRes = mockMvc.perform(post("/departments")
                        .header(AUTHORIZATION, "Bearer " + admin1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Engineering",
                                "code", "ENG"))))
                .andExpect(status().isCreated())
                .andReturn();

        Long deptId = objectMapper.readTree(createDeptRes.getResponse().getContentAsString())
                .get("department_id").asLong();

        Department createdDept = departmentRepository.findById(deptId).orElseThrow();
        Instant originalCreatedAt = createdDept.getCreatedAt();
        assertNotNull(originalCreatedAt);
        assertNotNull(createdDept.getUpdatedAt());
        assertEquals("admin1", createdDept.getCreatedBy());
        assertEquals("admin1", createdDept.getUpdatedBy());

        mockMvc.perform(put("/departments/" + deptId)
                        .header(AUTHORIZATION, "Bearer " + admin2Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Platform Engineering",
                                "code", "ENG"))))
                .andExpect(status().isOk());

        Department updatedDept = departmentRepository.findById(deptId).orElseThrow();
        assertEquals(originalCreatedAt, updatedDept.getCreatedAt());
        assertEquals("admin1", updatedDept.getCreatedBy());
        assertEquals("admin2", updatedDept.getUpdatedBy());
        assertFalse(updatedDept.getUpdatedAt().isBefore(originalCreatedAt));
    }

    @Test
    void tracksEmployeeSelfUpdateAuditor() throws Exception {
        String admin1Token = login("admin1", "adminpass123");

        MvcResult createEmpRes = mockMvc.perform(post("/employees")
                        .header(AUTHORIZATION, "Bearer " + admin1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "alice",
                                "name", "Alice Smith",
                                "email", "alice@example.com",
                                "password", "alicepass123",
                                "hireDate", "2025-01-15"))))
                .andExpect(status().isCreated())
                .andReturn();

        Long empId = objectMapper.readTree(createEmpRes.getResponse().getContentAsString())
                .get("employee_Id").asLong();

        Employee createdEmp = employeeRepository.findById(empId).orElseThrow();
        assertEquals("admin1", createdEmp.getCreatedBy());
        assertEquals("admin1", createdEmp.getUpdatedBy());
        assertNotNull(createdEmp.getCreatedAt());
        assertNotNull(createdEmp.getUpdatedAt());

        String aliceToken = login("alice", "alicepass123");

        mockMvc.perform(put("/employees/me")
                        .header(AUTHORIZATION, "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Alice Johnson",
                                "email", "alice.johnson@example.com",
                                "phone", "555-0100"))))
                .andExpect(status().isOk());

        Employee updatedEmp = employeeRepository.findById(empId).orElseThrow();
        assertEquals("admin1", updatedEmp.getCreatedBy());
        assertEquals("alice", updatedEmp.getUpdatedBy());
        assertEquals(createdEmp.getCreatedAt(), updatedEmp.getCreatedAt());
        assertFalse(updatedEmp.getUpdatedAt().isBefore(createdEmp.getCreatedAt()));
    }

    private String login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return json.get("accessToken").asText();
    }
}
