package org.example.employeemanagement;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.employeemanagement.entity.*;
import org.example.employeemanagement.repository.*;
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
class Phase4PayrollIntegrationTest {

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
    void endToEndPayrollGenerationProrationAdjustmentsLifecycleAndAccessControl() throws Exception {
        long deptId = createDepartment("Engineering", "ENG");
        long fullEmpId = createEmployee("alice", "Alice Full", "alice@example.com", "2025-01-01", deptId);
        // Mid-month hire on 2026-11-16 (Monday) -> 10 of 20 working days active when Nov 26 is holiday
        long midHireId = createEmployee("bob", "Bob MidHire", "bob@example.com", "2026-11-16", deptId);

        String aliceToken = login("alice", "password123");
        String bobToken = login("bob", "password123");

        // Configure salary structures (non-admin blocked on PUT & viewing other's salary structure)
        mockMvc.perform(put("/employees/" + fullEmpId + "/salary-structure")
                        .header(AUTHORIZATION, "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "baseSalary", 5000.00,
                                "effectiveFrom", "2025-01-01"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/employees/" + fullEmpId + "/salary-structure")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "baseSalary", 5000.00,
                                "hra", 1000.00,
                                "allowances", 500.00,
                                "standardDeductions", 200.00,
                                "taxRatePercent", 10.00,
                                "overtimeHourlyRate", 50.00,
                                "effectiveFrom", "2025-01-01"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.baseSalary").value(5000.0))
                .andExpect(jsonPath("$.taxRatePercent").value(10.0));

        mockMvc.perform(put("/employees/" + midHireId + "/salary-structure")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "baseSalary", 4000.00,
                                "hra", 1000.00,
                                "allowances", 1000.00,
                                "standardDeductions", 200.00,
                                "taxRatePercent", 10.00,
                                "overtimeHourlyRate", 0.00,
                                "effectiveFrom", "2026-11-16"))))
                .andExpect(status().isOk());

        // Own salary structure visible, another employee's forbidden
        mockMvc.perform(get("/employees/" + fullEmpId + "/salary-structure")
                        .header(AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.baseSalary").value(5000.0));

        mockMvc.perform(get("/employees/" + midHireId + "/salary-structure")
                        .header(AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isForbidden());

        // Holiday on 2026-11-26 -> 20 working days in Nov 2026 (Alice: 20 active, Bob: 10 active)
        mockMvc.perform(post("/holidays")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "holidayDate", "2026-11-26",
                                "name", "Thanksgiving",
                                "paid", true))))
                .andExpect(status().isCreated());

        // Alice checks in/out on 2026-11-02 (10h 00m = 600 mins -> 120 OT mins = 2.00 OT hrs -> $100 OT pay)
        mockMvc.perform(post("/attendance/check-in")
                        .header(AUTHORIZATION, "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "employeeId", fullEmpId, "date", "2026-11-02", "checkIn", "08:30:00"))))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/attendance/check-out")
                        .header(AUTHORIZATION, "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "employeeId", fullEmpId, "date", "2026-11-02", "checkOut", "18:30:00"))))
                .andExpect(status().isOk());

        // Alice has 1 ABSENT on 2026-11-03 ($325 deduction)
        mockMvc.perform(post("/attendance/manual")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "employeeId", fullEmpId, "date", "2026-11-03", "status", "ABSENT"))))
                .andExpect(status().isCreated());

        // Alice takes 1 approved UNPAID leave on 2026-11-04 ($325 deduction) + 1 approved ANNUAL paid leave on 2026-11-05 ($0 deduction)
        MvcResult unpaidRes = mockMvc.perform(post("/leaves")
                        .header(AUTHORIZATION, "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "leaveType", "UNPAID", "startDate", "2026-11-04", "endDate", "2026-11-04"))))
                .andExpect(status().isCreated())
                .andReturn();
        mockMvc.perform(patch("/leaves/" + body(unpaidRes).get("id").asLong() + "/approve")
                        .header(AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk());

        MvcResult paidRes = mockMvc.perform(post("/leaves")
                        .header(AUTHORIZATION, "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "leaveType", "ANNUAL", "startDate", "2026-11-05", "endDate", "2026-11-05"))))
                .andExpect(status().isCreated())
                .andReturn();
        mockMvc.perform(patch("/leaves/" + body(paidRes).get("id").asLong() + "/approve")
                        .header(AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk());

        // Non-admin cannot generate payroll run
        mockMvc.perform(post("/payroll/runs")
                        .header(AUTHORIZATION, "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("year", 2026, "month", 11))))
                .andExpect(status().isForbidden());

        // Admin generates DRAFT payroll run for 2026-11
        MvcResult runRes = mockMvc.perform(post("/payroll/runs")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("year", 2026, "month", 11))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.employeeCount").value(2))
                // Alice Net = 5155.00, Bob Net = 2600.00 -> Total Net = 7755.00
                .andExpect(jsonPath("$.totalGross").value(9600.0))
                .andExpect(jsonPath("$.totalNet").value(7755.0))
                .andReturn();
        long runId = body(runRes).get("id").asLong();

        // Fetch run payslips and verify Alice + Bob figures
        MvcResult payslipsRes = mockMvc.perform(get("/payroll/runs/" + runId + "/payslips")
                        .header(AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].employeeId").value(fullEmpId))
                .andExpect(jsonPath("$.content[0].overtimePay").value(100.0))
                .andExpect(jsonPath("$.content[0].unpaidDeduction").value(650.0))
                .andExpect(jsonPath("$.content[0].taxAmount").value(595.0))
                .andExpect(jsonPath("$.content[0].netPay").value(5155.0))
                .andExpect(jsonPath("$.content[1].employeeId").value(midHireId))
                .andExpect(jsonPath("$.content[1].activeWorkingDays").value(10))
                .andExpect(jsonPath("$.content[1].proratedBaseSalary").value(2000.0))
                .andExpect(jsonPath("$.content[1].netPay").value(2600.0))
                .andReturn();
        long alicePayslipId = body(payslipsRes).get("content").get(0).get("id").asLong();

        // DRAFT payslips are hidden from non-admin my-payslips and GET /payroll/payslips/{id}
        mockMvc.perform(get("/payroll/my-payslips").header(AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0));

        mockMvc.perform(get("/payroll/payslips/" + alicePayslipId).header(AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isForbidden());

        // Add BONUS (+500) and DEDUCTION (+100) to Alice's DRAFT payslip
        mockMvc.perform(post("/payroll/runs/" + runId + "/payslips/" + alicePayslipId + "/adjustments")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "type", "BONUS", "amount", 500.00, "reason", "Spot award"))))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/payroll/runs/" + runId + "/payslips/" + alicePayslipId + "/adjustments")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "type", "DEDUCTION", "amount", 100.00, "reason", "Locker key"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.grossPay").value(7100.0))
                .andExpect(jsonPath("$.taxAmount").value(645.0))
                .andExpect(jsonPath("$.netPay").value(5505.0))
                .andExpect(jsonPath("$.adjustments.length()").value(2));

        // Regenerating DRAFT run replaces payslips cleanly and recalculates without previous ad-hoc adjustments
        mockMvc.perform(post("/payroll/runs")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("year", 2026, "month", 11))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalNet").value(7755.0));

        long regeneratedAlicePayslipId = body(mockMvc.perform(get("/payroll/runs/" + runId + "/payslips")
                        .header(AUTHORIZATION, "Bearer " + adminToken)).andReturn())
                .get("content").get(0).get("id").asLong();

        // Cannot mark-paid before finalizing (409)
        mockMvc.perform(patch("/payroll/runs/" + runId + "/mark-paid")
                        .header(AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isConflict());

        // Finalize run -> locks adjustments & regeneration
        mockMvc.perform(patch("/payroll/runs/" + runId + "/finalize")
                        .header(AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FINALIZED"));

        mockMvc.perform(post("/payroll/runs/" + runId + "/payslips/" + regeneratedAlicePayslipId + "/adjustments")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "type", "BONUS", "amount", 100.00, "reason", "Too late"))))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/payroll/runs")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("year", 2026, "month", 11))))
                .andExpect(status().isConflict());

        // Now Alice can view her finalized payslip, Bob cannot view Alice's payslip (403)
        mockMvc.perform(get("/payroll/my-payslips").header(AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].netPay").value(5155.0));

        mockMvc.perform(get("/payroll/payslips/" + regeneratedAlicePayslipId).header(AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.netPay").value(5155.0));

        mockMvc.perform(get("/payroll/payslips/" + regeneratedAlicePayslipId).header(AUTHORIZATION, "Bearer " + bobToken))
                .andExpect(status().isForbidden());

        // Mark run as PAID
        mockMvc.perform(patch("/payroll/runs/" + runId + "/mark-paid")
                        .header(AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"));

        // Mid-hire Bob (who has payslips but no attendance/leave records) cannot be deleted (409 Conflict)
        mockMvc.perform(delete("/employees/" + midHireId).header(AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Cannot delete employee with payroll payslips"));
    }

    private long createDepartment(String name, String code) throws Exception {
        MvcResult result = mockMvc.perform(post("/departments")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", name, "code", code))))
                .andExpect(status().isCreated())
                .andReturn();
        return body(result).get("department_id").asLong();
    }

    private long createEmployee(String username, String name, String email, String hireDate, Long departmentId) throws Exception {
        MvcResult result = mockMvc.perform(post("/employees")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username,
                                "name", name,
                                "email", email,
                                "password", "password123",
                                "hireDate", hireDate,
                                "departmentId", departmentId))))
                .andExpect(status().isCreated())
                .andReturn();
        return body(result).get("employee_Id").asLong();
    }

    private String login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return body(result).get("accessToken").asText();
    }

    private JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }
}
