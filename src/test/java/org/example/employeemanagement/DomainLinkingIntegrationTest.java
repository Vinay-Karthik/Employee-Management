package org.example.employeemanagement;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.ServletException;
import jakarta.validation.ConstraintViolationException;
import org.example.employeemanagement.entity.Role;
import org.example.employeemanagement.entity.User;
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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DomainLinkingIntegrationTest {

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

    private String adminToken;

    @BeforeEach
    void setUp() throws Exception {
        attendanceRepository.deleteAll();
        employeeRepository.deleteAll();
        departmentRepository.deleteAll();
        userRepository.deleteAll();

        userRepository.save(User.builder()
                .username("admin")
                .email("admin@example.com")
                .password(passwordEncoder.encode("adminpass123"))
                .role(Role.ROLE_ADMIN)
                .enabled(true)
                .createdAt(Instant.now())
                .build());

        adminToken = loginAndGetToken("admin", "adminpass123");
    }

    @Test
    void registeringUserDoesNotCreateEmployeeAndEmployeesStayIndependent() throws Exception {
        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "alice",
                                "email", "alice@example.com",
                                "password", "password123"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value("alice"))
                .andExpect(jsonPath("$.employeeId").doesNotExist())
                .andExpect(jsonPath("$.accessToken").doesNotExist());

        assertEquals(0, employeeRepository.count());

        long deptId = createDepartment("Engineering", "eng");
        long empId = createEmployee("Alice", "alice@example.com", "2025-01-15", deptId);

        mockMvc.perform(get("/employees/" + empId).header(AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Alice"))
                .andExpect(jsonPath("$.departmentCode").value("ENG"))
                .andExpect(jsonPath("$.userId").doesNotExist())
                .andExpect(jsonPath("$.username").doesNotExist());
    }

    @Test
    void employeeCreateValidatesRequiredFieldsAndUpdateReassignsDepartment() throws Exception {
        long finDeptId = createDepartment("Finance", "FIN");
        long empId = createEmployee("John Doe", "john.doe@example.com", "2025-01-15", finDeptId);
        assertEquals(1, employeeRepository.count());

        // Missing required fields on POST /employees fail Bean Validation with 400 Bad Request.
        mockMvc.perform(post("/employees")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "departmentId", finDeptId))))
                .andExpect(status().isBadRequest());

        // Duplicate email on POST /employees returns 409 Conflict.
        mockMvc.perform(post("/employees")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "John Clone",
                                "email", "JOHN.DOE@example.com",
                                "hireDate", "2025-01-15",
                                "departmentId", finDeptId))))
                .andExpect(status().isConflict());

        assertEquals(1, employeeRepository.count());

        long engDeptId = createDepartment("Engineering", "ENG");

        // Updating via PUT /employees/{id} reassigns the employee's department cleanly.
        mockMvc.perform(put("/employees/" + empId)
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "John Doe",
                                "email", "john.doe@example.com",
                                "hireDate", "2025-01-15",
                                "departmentId", engDeptId))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(empId))
                .andExpect(jsonPath("$.departmentId").value(engDeptId))
                .andExpect(jsonPath("$.departmentCode").value("ENG"));

        assertEquals(1, employeeRepository.count());
    }

    @Test
    void attendanceRequiresEmployeeIdAndEnforcesTimeAndDeleteConstraints() throws Exception {
        long deptId = createDepartment("Payroll", "PAY");
        long carolId = createEmployee("Carol", "carol.hr@example.com", "2025-02-01", deptId);
        long bobId = createEmployee("Bob", "bob@example.com", "2025-02-01", deptId);

        // Omitting employeeId fails validation with 400 Bad Request.
        mockMvc.perform(post("/attendance/check-in")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "date", "2026-11-30",
                                "checkIn", "08:55:00"))))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/attendance/check-out")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "date", "2026-11-30",
                                "checkOut", "17:30:00"))))
                .andExpect(status().isBadRequest());

        // Register a normal employee user without any Employee linkage.
        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "viewer",
                                "email", "viewer@example.com",
                                "password", "password123"))))
                .andExpect(status().isCreated());
        String viewerToken = loginAndGetToken("viewer", "password123");

        // Check in both employees.
        MvcResult carolAtt = mockMvc.perform(post("/attendance/check-in")
                        .header(AUTHORIZATION, "Bearer " + viewerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "employeeId", carolId,
                                "date", "2026-11-30",
                                "checkIn", "08:45:00"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PRESENT"))
                .andReturn();
        long carolAttId = body(carolAtt).get("id").asLong();

        mockMvc.perform(post("/attendance/check-in")
                        .header(AUTHORIZATION, "Bearer " + viewerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "employeeId", bobId,
                                "date", "2026-11-30",
                                "checkIn", "09:15:00"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.employeeId").value(bobId))
                .andExpect(jsonPath("$.departmentCode").value("PAY"))
                .andExpect(jsonPath("$.status").value("LATE"));

        // Duplicate check-in on same date returns 409 Conflict.
        mockMvc.perform(post("/attendance/check-in")
                        .header(AUTHORIZATION, "Bearer " + viewerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "employeeId", bobId,
                                "date", "2026-11-30",
                                "checkIn", "09:20:00"))))
                .andExpect(status().isConflict());

        // Check-out before or equal to check-in triggers IllegalArgumentException.
        ServletException checkOutBeforeEx = assertThrows(ServletException.class, () ->
                mockMvc.perform(post("/attendance/check-out")
                        .header(AUTHORIZATION, "Bearer " + viewerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "employeeId", bobId,
                                "date", "2026-11-30",
                                "checkOut", "08:00:00")))));
        assertInstanceOf(IllegalArgumentException.class, checkOutBeforeEx.getCause());
        assertEquals("Check-out time must be after check-in time", checkOutBeforeEx.getCause().getMessage());

        ServletException checkOutEqualEx = assertThrows(ServletException.class, () ->
                mockMvc.perform(post("/attendance/check-out")
                        .header(AUTHORIZATION, "Bearer " + viewerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "employeeId", bobId,
                                "date", "2026-11-30",
                                "checkOut", "09:15:00")))));
        assertInstanceOf(IllegalArgumentException.class, checkOutEqualEx.getCause());
        assertEquals("Check-out time must be after check-in time", checkOutEqualEx.getCause().getMessage());

        // Valid check-out succeeds.
        mockMvc.perform(post("/attendance/check-out")
                        .header(AUTHORIZATION, "Bearer " + viewerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "employeeId", bobId,
                                "date", "2026-11-30",
                                "checkOut", "17:30:00"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checkOut").value("17:30:00"))
                .andExpect(jsonPath("$.status").value("LATE"));

        // GET /attendance returns all records without user ownership filtering.
        mockMvc.perform(get("/attendance").header(AUTHORIZATION, "Bearer " + viewerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2));

        mockMvc.perform(get("/attendance/employee/" + carolId).header(AUTHORIZATION, "Bearer " + viewerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1));

        mockMvc.perform(get("/attendance/" + carolAttId).header(AUTHORIZATION, "Bearer " + viewerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.employeeId").value(carolId));

        // Cannot delete department with employees or employee with attendance.
        ServletException deleteDeptEx = assertThrows(ServletException.class, () ->
                mockMvc.perform(delete("/departments/" + deptId).header(AUTHORIZATION, "Bearer " + adminToken)));
        assertInstanceOf(IllegalStateException.class, deleteDeptEx.getCause());

        ServletException deleteEmpEx = assertThrows(ServletException.class, () ->
                mockMvc.perform(delete("/employees/" + bobId).header(AUTHORIZATION, "Bearer " + adminToken)));
        assertInstanceOf(IllegalStateException.class, deleteEmpEx.getCause());
    }

    @Test
    void validationAndHttpErrorsReturnConsistentStatuses() throws Exception {
        mockMvc.perform(post("/departments")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"code\":\"\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/employees/1")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"departmentId\":1}"))
                .andExpect(status().isBadRequest());

        ServletException constraintEx = assertThrows(ServletException.class, () ->
                mockMvc.perform(get("/employees/0").header(AUTHORIZATION, "Bearer " + adminToken)));
        assertInstanceOf(ConstraintViolationException.class, constraintEx.getCause());

        mockMvc.perform(delete("/employees/99999").header(AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    private String loginAndGetToken(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", username, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return body(result).get("accessToken").asText();
    }

    private long createDepartment(String name, String code) throws Exception {
        MvcResult result = mockMvc.perform(post("/departments")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", name, "code", code))))
                .andExpect(status().isCreated())
                .andReturn();
        return body(result).get("id").asLong();
    }

    private long createEmployee(String name, String email, String hireDate, long deptId) throws Exception {
        MvcResult result = mockMvc.perform(post("/employees")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", name,
                                "email", email,
                                "hireDate", hireDate,
                                "departmentId", deptId))))
                .andExpect(status().isCreated())
                .andReturn();
        return body(result).get("id").asLong();
    }

    private JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }
}
