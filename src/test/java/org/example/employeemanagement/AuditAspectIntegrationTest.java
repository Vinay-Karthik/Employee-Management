package org.example.employeemanagement;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.employeemanagement.entity.Admin;
import org.example.employeemanagement.entity.Role;
import org.example.employeemanagement.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.cache.CacheManager;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class AuditAspectIntegrationTest {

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
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private CacheManager cacheManager;

    @BeforeEach
    void setUp() {
        cacheManager.getCacheNames().forEach(name -> Objects.requireNonNull(cacheManager.getCache(name)).clear());
        refreshTokenRepository.deleteAll();
        attendanceRepository.deleteAll();
        holidayRepository.deleteAll();
        employeeRepository.deleteAll();
        departmentRepository.deleteAll();
        adminRepository.deleteAll();

        adminRepository.save(Admin.builder()
                .username("admin")
                .name("Admin")
                .email("admin@example.com")
                .password(passwordEncoder.encode("adminpass123"))
                .role(Role.ROLE_ADMIN)
                .enabled(true)
                .createdAt(Instant.now())
                .build());
    }

    @Test
    void logsSuccessAndFailureAuditEventsViaAop(CapturedOutput output) throws Exception {
        MvcResult loginRes = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "admin",
                                "password", "adminpass123"))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode loginBody = body(loginRes);
        String adminToken = loginBody.get("accessToken").asText();
        String refreshToken = loginBody.get("refreshToken").asText();

        mockMvc.perform(post("/departments")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Finance",
                                "code", "FIN"))))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/departments/99999").header(AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/holidays")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "holidayDate", "2026-12-25",
                                "name", "Christmas"))))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/leaves").header(AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/payroll/payslips").header(AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk());

        mockMvc.perform(post("/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "refreshToken", refreshToken))))
                .andExpect(status().isOk());

        String logs = output.getOut();
        assertTrue(logs.contains("AUDIT user=admin action=AuthService.login(..) status=SUCCESS"));
        assertTrue(logs.contains("AUDIT user=admin action=DepartmentService.create(..) status=SUCCESS"));
        assertTrue(logs.contains("AUDIT user=admin action=DepartmentService.getById(..) status=FAILED error=ResourceNotFoundException"));
        assertTrue(logs.contains("AUDIT user=admin action=HolidayService.create(..) status=SUCCESS"));
        assertTrue(logs.contains("AUDIT user=admin action=LeaveService.getAll(..) status=SUCCESS"));
        assertTrue(logs.contains("AUDIT user=admin action=PayrollService.getAllPayslips(..) status=SUCCESS"));
        assertTrue(logs.contains("action=RefreshTokenService.rotateToken(..) status=SUCCESS"));
    }

    private JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }
}
