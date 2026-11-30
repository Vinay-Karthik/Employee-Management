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
    void registeringUserAutoLinksToExistingEmployeeWithMatchingEmail() throws Exception {
        long deptId = createDepartment("Engineering", "eng");
        long empId = createEmployee("Alice", "alice@example.com", "2025-01-15", deptId, null);

        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "alice",
                                "email", "Alice@Example.com",
                                "password", "password123"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value("alice"))
                .andExpect(jsonPath("$.employeeId").value(empId))
                .andExpect(jsonPath("$.accessToken").doesNotExist());

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "alice",
                                "password", "password123"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.employeeId").value(empId));

        mockMvc.perform(get("/employees/" + empId).header(AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("alice"))
                .andExpect(jsonPath("$.departmentCode").value("ENG"));
    }

    @Test
    void postEmployeesAssignsExistingRegisteredEmployeeToDepartmentWithoutCreatingDuplicate() throws Exception {
        long deptId = createDepartment("Finance", "FIN");

        MvcResult registered = mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "john_doe",
                                "email", "john.doe@example.com",
                                "password", "password123"))))
                .andExpect(status().isCreated())
                .andReturn();

        long empId = body(registered).get("employeeId").asLong();
        assertEquals(1, employeeRepository.count());

        // Assigning by id + departmentId updates existing employee instead of inserting a duplicate.
        mockMvc.perform(post("/employees")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "id", empId,
                                "departmentId", deptId))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(empId))
                .andExpect(jsonPath("$.departmentId").value(deptId))
                .andExpect(jsonPath("$.departmentCode").value("FIN"))
                .andExpect(jsonPath("$.username").value("john_doe"));

        assertEquals(1, employeeRepository.count());

        // Assigning by matching email also updates the existing employee without creating a duplicate.
        long engDeptId = createDepartment("Engineering", "ENG");
        mockMvc.perform(post("/employees")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "john.doe@example.com",
                                "departmentId", engDeptId))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(empId))
                .andExpect(jsonPath("$.departmentId").value(engDeptId))
                .andExpect(jsonPath("$.departmentCode").value("ENG"));

        assertEquals(1, employeeRepository.count());
    }

    @Test
    void adminWithLinkedEmployeeCanCheckInWithoutEmployeeIdAndUnlinkedAdminRequiresIt() throws Exception {
        // Unlinked seeded admin omitting employeeId triggers IllegalArgumentException.
        ServletException missingEmpEx = assertThrows(ServletException.class, () ->
                mockMvc.perform(post("/attendance/check-in")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "date", "2026-11-30",
                                "checkIn", "08:55:00")))));
        assertInstanceOf(IllegalArgumentException.class, missingEmpEx.getCause());
        assertEquals("Employee ID is required", missingEmpEx.getCause().getMessage());

        // Admin registered via /auth/register-admin gets a linked Employee and can self check-in without employeeId.
        MvcResult linkedAdmin = mockMvc.perform(post("/auth/register-admin")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "linked_admin",
                                "email", "linked.admin@example.com",
                                "password", "adminpass123"))))
                .andExpect(status().isCreated())
                .andReturn();

        long linkedAdminEmpId = body(linkedAdmin).get("employeeId").asLong();
        String linkedAdminToken = loginAndGetToken("linked_admin", "adminpass123");

        mockMvc.perform(post("/attendance/check-in")
                        .header(AUTHORIZATION, "Bearer " + linkedAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "date", "2026-11-30",
                                "checkIn", "08:55:00"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.employeeId").value(linkedAdminEmpId))
                .andExpect(jsonPath("$.status").value("PRESENT"));
    }

    @Test
    void registeringUserGeneratesEmployeeIdAndEnforcesAttendanceOwnership() throws Exception {
        long deptId = createDepartment("Payroll", "PAY");
        long otherEmpId = createEmployee("Carol", "carol.hr@example.com", "2025-02-01", deptId, null);

        // Admin checks in Carol.
        MvcResult otherAtt = mockMvc.perform(post("/attendance/check-in")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "employeeId", otherEmpId,
                                "date", "2026-11-30",
                                "checkIn", "08:45:00"))))
                .andExpect(status().isCreated())
                .andReturn();
        long otherAttId = body(otherAtt).get("id").asLong();

        MvcResult registered = mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "bob",
                                "email", "bob.login@example.com",
                                "password", "password123"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.employeeId").isNumber())
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andReturn();

        JsonNode registeredBody = body(registered);
        long bobEmpId = registeredBody.get("employeeId").asLong();
        String bobToken = loginAndGetToken("bob", "password123");

        // Linked employee cannot check in for another employee.
        mockMvc.perform(post("/attendance/check-in")
                        .header(AUTHORIZATION, "Bearer " + bobToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "employeeId", otherEmpId,
                                "date", "2026-11-30",
                                "checkIn", "08:55:00"))))
                .andExpect(status().isForbidden());

        // Linked employee can check in without passing employeeId.
        mockMvc.perform(post("/attendance/check-in")
                        .header(AUTHORIZATION, "Bearer " + bobToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "date", "2026-11-30",
                                "checkIn", "09:15:00"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.employeeId").value(bobEmpId))
                .andExpect(jsonPath("$.departmentCode").value("GEN"))
                .andExpect(jsonPath("$.status").value("LATE"));

        // Duplicate check-in on same date returns 409 Conflict.
        mockMvc.perform(post("/attendance/check-in")
                        .header(AUTHORIZATION, "Bearer " + bobToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "date", "2026-11-30",
                                "checkIn", "09:20:00"))))
                .andExpect(status().isConflict());

        // Check-out before or equal to check-in triggers IllegalArgumentException.
        ServletException checkOutBeforeEx = assertThrows(ServletException.class, () ->
                mockMvc.perform(post("/attendance/check-out")
                        .header(AUTHORIZATION, "Bearer " + bobToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "date", "2026-11-30",
                                "checkOut", "08:00:00")))));
        assertInstanceOf(IllegalArgumentException.class, checkOutBeforeEx.getCause());
        assertEquals("Check-out time must be after check-in time", checkOutBeforeEx.getCause().getMessage());

        ServletException checkOutEqualEx = assertThrows(ServletException.class, () ->
                mockMvc.perform(post("/attendance/check-out")
                        .header(AUTHORIZATION, "Bearer " + bobToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "date", "2026-11-30",
                                "checkOut", "09:15:00")))));
        assertInstanceOf(IllegalArgumentException.class, checkOutEqualEx.getCause());
        assertEquals("Check-out time must be after check-in time", checkOutEqualEx.getCause().getMessage());

        // Valid check-out succeeds.
        mockMvc.perform(post("/attendance/check-out")
                        .header(AUTHORIZATION, "Bearer " + bobToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "date", "2026-11-30",
                                "checkOut", "17:30:00"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checkOut").value("17:30:00"))
                .andExpect(jsonPath("$.status").value("LATE"));

        // Employees can only see their own attendance records; admins see all.
        mockMvc.perform(get("/employees").header(AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2));

        mockMvc.perform(get("/attendance").header(AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2));

        mockMvc.perform(get("/attendance").header(AUTHORIZATION, "Bearer " + bobToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].employeeId").value(bobEmpId));

        mockMvc.perform(get("/attendance/employee/" + bobEmpId).header(AUTHORIZATION, "Bearer " + bobToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1));

        mockMvc.perform(get("/attendance/employee/" + otherEmpId).header(AUTHORIZATION, "Bearer " + bobToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/attendance/" + otherAttId).header(AUTHORIZATION, "Bearer " + bobToken))
                .andExpect(status().isForbidden());

        // Cannot delete department with employees or employee with attendance.
        ServletException deleteDeptEx = assertThrows(ServletException.class, () ->
                mockMvc.perform(delete("/departments/" + deptId).header(AUTHORIZATION, "Bearer " + adminToken)));
        assertInstanceOf(IllegalStateException.class, deleteDeptEx.getCause());

        ServletException deleteEmpEx = assertThrows(ServletException.class, () ->
                mockMvc.perform(delete("/employees/" + bobEmpId).header(AUTHORIZATION, "Bearer " + adminToken)));
        assertInstanceOf(IllegalStateException.class, deleteEmpEx.getCause());

        // Unlinked employee user cannot check in.
        userRepository.save(User.builder()
                .username("unlinked_emp")
                .email("unlinked.emp@example.com")
                .password(passwordEncoder.encode("password123"))
                .role(Role.ROLE_EMPLOYEE)
                .enabled(true)
                .createdAt(Instant.now())
                .build());
        String unlinkedToken = loginAndGetToken("unlinked_emp", "password123");

        mockMvc.perform(post("/attendance/check-in")
                        .header(AUTHORIZATION, "Bearer " + unlinkedToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "date", "2026-12-01",
                                "checkIn", "08:55:00"))))
                .andExpect(status().isForbidden());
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

    private long createEmployee(String name, String email, String hireDate, long deptId, Long userId) throws Exception {
        Map<String, Object> payload = userId == null
                ? Map.of("name", name, "email", email, "hireDate", hireDate, "departmentId", deptId)
                : Map.of("name", name, "email", email, "hireDate", hireDate, "departmentId", deptId, "userId", userId);
        MvcResult result = mockMvc.perform(post("/employees")
                        .header(AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isCreated())
                .andReturn();
        return body(result).get("id").asLong();
    }

    private JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }
}
