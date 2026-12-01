package org.example.employeemanagement.service;

import lombok.AllArgsConstructor;
import org.example.employeemanagement.dto.AssignDepartmentRequest;
import org.example.employeemanagement.dto.CreateEmployeeRequest;
import org.example.employeemanagement.dto.EmployeeDto;
import org.example.employeemanagement.dto.UpdateEmployeeRequest;
import org.example.employeemanagement.entity.Department;
import org.example.employeemanagement.entity.Employee;
import org.example.employeemanagement.entity.Role;
import org.example.employeemanagement.event.EmployeeCreatedEvent;
import org.example.employeemanagement.exception.DuplicateResourceException;
import org.example.employeemanagement.exception.ResourceNotFoundException;
import org.example.employeemanagement.repository.AttendanceRepository;
import org.example.employeemanagement.repository.DepartmentRepository;
import org.example.employeemanagement.repository.EmployeeRepository;
import org.example.employeemanagement.repository.RefreshTokenRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;
import java.util.Optional;

@Service
@Transactional
@AllArgsConstructor
public class EmployeeService {

    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final AttendanceRepository attendanceRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditLogService auditLogService;


    public Page<EmployeeDto> getAll(Pageable pageable, Employee currentUser) {
        if (currentUser.getRole() == Role.ROLE_ADMIN) {
            return employeeRepository.findAllWithDetails(pageable).map(this::toDto);
        }
        return employeeRepository.findByIdWithDetails(currentUser.getId(), pageable).map(this::toDto);
    }

    public EmployeeDto getById(Long id, Employee currentUser) {
        Employee employee = employeeRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "id", id));
        if (currentUser.getRole() != Role.ROLE_ADMIN && !employee.getId().equals(currentUser.getId())) {
            throw new AccessDeniedException("You do not have permission to access another user's details");
        }
        return toDto(employee);
    }

    @Transactional
    public EmployeeDto create(CreateEmployeeRequest request) {
        String username = request.getUsername().trim();
        String email = request.getEmail().trim().toLowerCase(Locale.ROOT);

        if (employeeRepository.existsByUsername(username)) {
            throw new DuplicateResourceException("Username is already taken");
        }
        if (employeeRepository.existsByEmailIgnoreCase(email)) {
            throw new DuplicateResourceException("Employee email already exists: " + email);
        }

        Department dept = Optional.ofNullable(request.getDepartmentId())
                .map(deptId -> departmentRepository.findById(deptId)
                        .orElseThrow(() -> new ResourceNotFoundException("Department", "id", deptId)))
                .orElse(null);

        Employee e = Employee.builder()
                .username(username)
                .name(request.getName().trim())
                .email(email)
                .password(passwordEncoder.encode(request.getPassword()))
                .role(Role.ROLE_EMPLOYEE)
                .enabled(true)
                .createdAt(Instant.now())
                .hireDate(request.getHireDate())
                .department(dept)
                .build();

        Employee savedEmployee = employeeRepository.save(e);

        eventPublisher.publishEvent(
                new EmployeeCreatedEvent(
                        savedEmployee.getId(),
                        savedEmployee.getUsername()));

        auditLogService.record(
                "CREATE_EMPLOYEE",
                "Created employee id=" + savedEmployee.getId() + ", username=" + savedEmployee.getUsername());

        return toDto(savedEmployee);
    }

    @Transactional
    public EmployeeDto assignDepartment(AssignDepartmentRequest request) {
        Employee employee = employeeRepository.findByIdWithDetails(request.getEmployeeId())
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "id", request.getEmployeeId()));

        Department department = departmentRepository.findById(request.getDepartmentId())
                .orElseThrow(() -> new ResourceNotFoundException("Department", "id", request.getDepartmentId()));

        employee.setDepartment(department);
        Employee saved = employeeRepository.save(employee);
        auditLogService.record(
                "ASSIGN_DEPARTMENT",
                "Assigned employeeId=" + saved.getId() + " to departmentId=" + department.getId());
        return toDto(saved);
    }

    @Transactional
    public EmployeeDto update(Long id, UpdateEmployeeRequest request) {
        Employee e = employeeRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "id", id));

        String email = request.getEmail().trim().toLowerCase(Locale.ROOT);
        if (employeeRepository.existsByEmailIgnoreCaseAndIdNot(email, id)) {
            throw new DuplicateResourceException("Employee email already exists: " + email);
        }

        Department dept = departmentRepository.findById(request.getDepartmentId())
                .orElseThrow(() -> new ResourceNotFoundException("Department", "id", request.getDepartmentId()));

        e.setDepartment(dept);
        e.setName(request.getName().trim());
        e.setEmail(email);
        e.setHireDate(request.getHireDate());

        Employee saved = employeeRepository.save(e);
        auditLogService.record("UPDATE_EMPLOYEE", "Updated employee id=" + saved.getId());
        return toDto(saved);
    }

    @Transactional
    public void delete(Long id) {
        if (!employeeRepository.existsById(id)) {
            throw new ResourceNotFoundException("Employee", "id", id);
        }
        if (attendanceRepository.existsByEmployeeId(id)) {
            throw new IllegalStateException("Cannot delete employee with attendance records");
        }
        refreshTokenRepository.deleteByEmployeeId(id);
        employeeRepository.deleteById(id);
        auditLogService.record("DELETE_EMPLOYEE", "Deleted employee id=" + id);
    }

    private EmployeeDto toDto(Employee e) {
        Department dept = e.getDepartment();
        return EmployeeDto.builder()
                .employee_Id(e.getId())
                .username(e.getUsername())
                .name(e.getName())
                .email(e.getEmail())
                .hireDate(e.getHireDate())
                .role(e.getRole().name())
                .departmentId(dept != null ? dept.getId() : null)
                .departmentName(dept != null ? dept.getName() : null)
                .departmentCode(dept != null ? dept.getCode() : null)
                .build();
    }
}
