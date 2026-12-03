package org.example.employeemanagement;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.employeemanagement.entity.Admin;
import org.example.employeemanagement.entity.Role;
import org.example.employeemanagement.repository.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "app.notifications.enabled=true",
        "app.notifications.log-file=target/test-email-notifications.log"
})
class AsyncEmailNotificationIntegrationTest {

    private static final String AUTHORIZATION = "Authorization";

    @Value("${app.notifications.log-file}")
    private String notificationLogFile;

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
    private SalaryStructureRepository salaryStructureRepository;

    @Autowired
    private PayslipRepository payslipRepository;

    @Autowired
    private PayrollRunRepository payrollRunRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private CacheManager cacheManager;

    private String adminToken;

    @BeforeEach
    void setUp() throws Exception {
        cleanAllData();
        Files.deleteIfExists(Path.of(notificationLogFile));

        adminRepository.save(Admin.builder()
                .username("admin")
                .name("Admin")
                .email("admin@example.com")
                .password(passwordEncoder.encode("adminpass123"))
                .role(Role.ROLE_ADMIN)
                .enabled(true)
                .createdAt(Instant.now())
                .build());

        adminToken = login("admin", "adminpass123");
    }

    @AfterEach
    void tearDown() throws IOException {
        cleanAllData();
        Files.deleteIfExists(Path.of(notificationLogFile));
    }

    private void cleanAllData() {
        cacheManager.getCacheNames().forEach(name -> Objects.requireNonNull(cacheManager.getCache(name)).clear());
        payslipRepository.deleteAll();
        payrollRunRepository.deleteAll();
        salaryStructureRepository.deleteAll();
        refreshTokenRepository.deleteAll();
        leaveRequestRepository.deleteAll();
        leaveBalanceRepository.deleteAll();
        attendanceRepository.deleteAll();
        holidayRepository.deleteAll();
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
        adminRepository.deleteAll();
        departmentRepository.deleteAll();
    }

    @Test
    void asyncEmailNotificationsAreStoredInLogFileOnEmployeeCreateLeaveDecisionsAndPayrollFinalization() throws Exception {
        // 1. Create employee -> writes Welcome email to log file asynchronously after commit
        MvcResult empRes = mockMvc.perform(post("/employees")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "nora",
                                "name", "Nora Foster",
                                "email", "nora@example.com",
                                "password", "password123",
                                "hireDate", "2025-01-01"))))
                .andExpect(status().isCreated())
                .andReturn();
        long empId = body(empRes).get("employee_Id").asLong();
        String noraToken = login("nora", "password123");

        // 2. Apply & Approve leave 1 + Apply & Reject leave 2 -> writes 2 leave decision emails to log file
        MvcResult leave1 = mockMvc.perform(post("/leaves")
                        .header(AUTHORIZATION, "Bearer " + noraToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "leaveType", "ANNUAL",
                                "startDate", "2026-11-02",
                                "endDate", "2026-11-02"))))
                .andExpect(status().isCreated())
                .andReturn();
        mockMvc.perform(patch("/leaves/" + body(leave1).get("id").asLong() + "/approve")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("decisionNotes", "Approved!"))))
                .andExpect(status().isOk());

        MvcResult leave2 = mockMvc.perform(post("/leaves")
                        .header(AUTHORIZATION, "Bearer " + noraToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "leaveType", "CASUAL",
                                "startDate", "2026-11-04",
                                "endDate", "2026-11-04"))))
                .andExpect(status().isCreated())
                .andReturn();
        mockMvc.perform(patch("/leaves/" + body(leave2).get("id").asLong() + "/reject")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("decisionNotes", "Busy sprint"))))
                .andExpect(status().isOk());

        // 3. Configure salary, generate DRAFT payroll run (no email yet), then finalize (logs Payslip email)
        mockMvc.perform(put("/employees/" + empId + "/salary-structure")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "baseSalary", 4000.00,
                                "taxRatePercent", 10.00,
                                "effectiveFrom", "2025-01-01"))))
                .andExpect(status().isOk());

        MvcResult runRes = mockMvc.perform(post("/payroll/runs")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("year", 2026, "month", 11))))
                .andExpect(status().isCreated())
                .andReturn();
        long runId = body(runRes).get("id").asLong();

        mockMvc.perform(patch("/payroll/runs/" + runId + "/finalize")
                        .header(AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk());

        String logContent = waitForLogEntries(Path.of(notificationLogFile), 4);
        assertEquals(4, countOccurrences(logContent, "To: nora@example.com"));
        assertTrue(logContent.contains("From: no-reply@employeemanagement.test"));
        assertTrue(logContent.contains("Subject: Welcome to Employee Management"));
        assertTrue(logContent.contains("Subject: Leave Request APPROVED (ANNUAL)"));
        assertTrue(logContent.contains("Approved!"));
        assertTrue(logContent.contains("Subject: Leave Request REJECTED (CASUAL)"));
        assertTrue(logContent.contains("Busy sprint"));
        assertTrue(logContent.contains("Subject: Payslip Available for 2026-11"));
        assertTrue(logContent.contains("Net Pay: 3600.00"));
    }

    private String waitForLogEntries(Path path, int expectedEntries) throws Exception {
        long deadline = System.currentTimeMillis() + 3000;
        String content = "";
        while (System.currentTimeMillis() < deadline) {
            if (Files.exists(path)) {
                content = Files.readString(path);
                if (countOccurrences(content, "Subject:") >= expectedEntries) {
                    return content;
                }
            }
            Thread.sleep(50);
        }
        return content;
    }

    private int countOccurrences(String text, String token) {
        int count = 0;
        int idx = 0;
        while ((idx = text.indexOf(token, idx)) != -1) {
            count++;
            idx += token.length();
        }
        return count;
    }

    private String login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }
}
