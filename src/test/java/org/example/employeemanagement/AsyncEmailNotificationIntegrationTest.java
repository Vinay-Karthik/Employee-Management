package org.example.employeemanagement;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.employeemanagement.entity.Employee;
import org.example.employeemanagement.entity.EmploymentStatus;
import org.example.employeemanagement.entity.EmploymentType;
import org.example.employeemanagement.entity.Role;
import org.example.employeemanagement.repository.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "app.notifications.enabled=true")
class AsyncEmailNotificationIntegrationTest {

    private static final String AUTHORIZATION = "Authorization";

    @MockitoBean
    private JavaMailSender mailSender;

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

        adminToken = login("admin", "adminpass123");
    }

    @AfterEach
    void tearDown() {
        cleanAllData();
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
        departmentRepository.deleteAll();
    }

    @Test
    void asyncEmailNotificationsAreSentOnEmployeeCreateLeaveDecisionsAndPayrollFinalization() throws Exception {
        // 1. Create employee -> sends Welcome email asynchronously after commit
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

        // 2. Apply & Approve leave 1 + Apply & Reject leave 2 -> sends 2 leave decision emails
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

        // 3. Configure salary, generate DRAFT payroll run (no email yet), then finalize (sends Payslip email)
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

        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, timeout(3000).times(4)).send(captor.capture());

        List<SimpleMailMessage> sent = captor.getAllValues();
        assertEquals(4, sent.size());
        sent.forEach(msg -> assertEquals("nora@example.com", Objects.requireNonNull(msg.getTo())[0]));

        assertTrue(sent.stream().anyMatch(m -> "Welcome to Employee Management".equals(m.getSubject())));
        assertTrue(sent.stream().anyMatch(m -> "Leave Request APPROVED (ANNUAL)".equals(m.getSubject())
                && Objects.requireNonNull(m.getText()).contains("Approved!")));
        assertTrue(sent.stream().anyMatch(m -> "Leave Request REJECTED (CASUAL)".equals(m.getSubject())
                && Objects.requireNonNull(m.getText()).contains("Busy sprint")));
        assertTrue(sent.stream().anyMatch(m -> "Payslip Available for 2026-11".equals(m.getSubject())
                && Objects.requireNonNull(m.getText()).contains("Net Pay: 3600.00")));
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
