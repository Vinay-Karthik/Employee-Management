package org.example.employeemanagement.mapper;

import org.example.employeemanagement.dto.AttendanceDto;
import org.example.employeemanagement.dto.CheckInRequest;
import org.example.employeemanagement.dto.CreateEmployeeRequest;
import org.example.employeemanagement.dto.DepartmentDto;
import org.example.employeemanagement.dto.EmployeeDto;
import org.example.employeemanagement.dto.UpdateEmployeeRequest;
import org.example.employeemanagement.dto.auth.AuthResponse;
import org.example.employeemanagement.dto.auth.RegisterRequest;
import org.example.employeemanagement.entity.Attendance;
import org.example.employeemanagement.entity.AttendanceStatus;
import org.example.employeemanagement.entity.Department;
import org.example.employeemanagement.entity.Employee;
import org.example.employeemanagement.entity.Role;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.*;

class DtoMappersTest {

    private final DepartmentMapper departmentMapper = Mappers.getMapper(DepartmentMapper.class);
    private final EmployeeMapper employeeMapper = Mappers.getMapper(EmployeeMapper.class);
    private final AttendanceMapper attendanceMapper = Mappers.getMapper(AttendanceMapper.class);
    private final AuthMapper authMapper = Mappers.getMapper(AuthMapper.class);

    @Test
    void departmentMapperMapsEntityAndNormalizesDto() {
        DepartmentDto input = DepartmentDto.builder()
                .name("  Engineering  ")
                .code(" eng ")
                .build();

        Department entity = departmentMapper.toEntity(input);
        assertNull(entity.getId());
        assertEquals("Engineering", entity.getName());
        assertEquals("ENG", entity.getCode());

        entity.setId(10L);
        DepartmentDto dto = departmentMapper.toDto(entity);
        assertEquals(10L, dto.getDepartment_id());
        assertEquals("Engineering", dto.getName());
        assertEquals("ENG", dto.getCode());

        DepartmentDto updateInput = DepartmentDto.builder()
                .name("  Platform Engineering  ")
                .code(" plat ")
                .build();
        departmentMapper.updateEntity(updateInput, entity);
        assertEquals(10L, entity.getId());
        assertEquals("Platform Engineering", entity.getName());
        assertEquals("PLAT", entity.getCode());
    }

    @Test
    void employeeMapperMapsNestedDepartmentHandlesNullAndUpdatesTarget() {
        Department eng = Department.builder().id(5L).name("Engineering").code("ENG").build();

        CreateEmployeeRequest createReq = CreateEmployeeRequest.builder()
                .username("  alice  ")
                .password("secret123")
                .name("  Alice Smith  ")
                .email("  Alice@Example.COM ")
                .hireDate(LocalDate.of(2025, 1, 15))
                .departmentId(5L)
                .build();

        Employee created = employeeMapper.toEntity(createReq, "encoded-hash", eng);
        assertEquals("alice", created.getUsername());
        assertEquals("Alice Smith", created.getName());
        assertEquals("alice@example.com", created.getEmail());
        assertEquals("encoded-hash", created.getPassword());
        assertEquals(Role.ROLE_EMPLOYEE, created.getRole());
        assertTrue(created.isEnabled());
        assertNotNull(created.getCreatedAt());
        assertEquals(eng, created.getDepartment());

        created.setId(42L);
        EmployeeDto dto = employeeMapper.toDto(created);
        assertEquals(42L, dto.getEmployee_Id());
        assertEquals("alice", dto.getUsername());
        assertEquals("ROLE_EMPLOYEE", dto.getRole());
        assertEquals(5L, dto.getDepartmentId());
        assertEquals("Engineering", dto.getDepartmentName());
        assertEquals("ENG", dto.getDepartmentCode());

        Department hr = Department.builder().id(8L).name("Human Resources").code("HR").build();
        UpdateEmployeeRequest updateReq = UpdateEmployeeRequest.builder()
                .name("  Alice Johnson ")
                .email(" Alice.J@Example.com ")
                .hireDate(LocalDate.of(2025, 2, 1))
                .departmentId(8L)
                .build();
        employeeMapper.updateEntity(updateReq, hr, created);
        assertEquals(42L, created.getId());
        assertEquals("alice", created.getUsername());
        assertEquals("Alice Johnson", created.getName());
        assertEquals("alice.j@example.com", created.getEmail());
        assertEquals(hr, created.getDepartment());

        created.setDepartment(null);
        EmployeeDto withoutDept = employeeMapper.toDto(created);
        assertNull(withoutDept.getDepartmentId());
        assertNull(withoutDept.getDepartmentName());
        assertNull(withoutDept.getDepartmentCode());
    }

    @Test
    void attendanceMapperFlattensEmployeeAndDepartmentAndBuildsCheckInEntity() {
        Department dept = Department.builder().id(2L).name("Finance").code("FIN").build();
        Employee emp = Employee.builder()
                .id(7L)
                .username("bob")
                .name("Bob")
                .email("bob@example.com")
                .role(Role.ROLE_EMPLOYEE)
                .department(dept)
                .build();

        CheckInRequest req = CheckInRequest.builder()
                .employeeId(7L)
                .date(LocalDate.of(2026, 3, 1))
                .checkIn(LocalTime.of(9, 15))
                .build();

        Attendance attendance = attendanceMapper.toEntity(req, emp, AttendanceStatus.LATE);
        assertNull(attendance.getId());
        assertEquals(emp, attendance.getEmployee());
        assertEquals(LocalDate.of(2026, 3, 1), attendance.getDate());
        assertEquals(LocalTime.of(9, 15), attendance.getCheckIn());
        assertNull(attendance.getCheckOut());
        assertEquals(AttendanceStatus.LATE, attendance.getStatus());

        attendance.setId(99L);
        attendance.setCheckOut(LocalTime.of(17, 30));
        AttendanceDto dto = attendanceMapper.toDto(attendance);
        assertEquals(99L, dto.getAttendance_id());
        assertEquals(7L, dto.getEmployeeId());
        assertEquals("Bob", dto.getEmployeeName());
        assertEquals("bob@example.com", dto.getEmployeeEmail());
        assertEquals(2L, dto.getDepartmentId());
        assertEquals("Finance", dto.getDepartmentName());
        assertEquals("FIN", dto.getDepartmentCode());
        assertEquals(LocalTime.of(17, 30), dto.getCheckOut());
        assertEquals(AttendanceStatus.LATE, dto.getStatus());
    }

    @Test
    void authMapperMapsAdminAndAuthResponse() {
        RegisterRequest reg = RegisterRequest.builder()
                .username("  admin2  ")
                .email("  Admin2@Example.com ")
                .password("adminpass123")
                .build();

        Employee admin = authMapper.toAdminEntity(reg, "hashed-pw");
        assertEquals("admin2", admin.getUsername());
        assertEquals("admin2", admin.getName());
        assertEquals("admin2@example.com", admin.getEmail());
        assertEquals("hashed-pw", admin.getPassword());
        assertEquals(Role.ROLE_ADMIN, admin.getRole());
        assertTrue(admin.isEnabled());
        assertNotNull(admin.getCreatedAt());
        assertNotNull(admin.getHireDate());

        admin.setCreatedAt(Instant.now());
        AuthResponse response = authMapper.toAuthResponse(admin, "jwt-access", "raw-refresh", "Bearer", 900L);
        assertEquals("jwt-access", response.getAccessToken());
        assertEquals("raw-refresh", response.getRefreshToken());
        assertEquals("Bearer", response.getTokenType());
        assertEquals(900L, response.getExpiresIn());
        assertEquals("admin2", response.getUsername());
        assertEquals("ROLE_ADMIN", response.getRole());
    }
}
