package org.example.employeemanagement.service;

import org.example.employeemanagement.dto.EmployeeDto;
import org.example.employeemanagement.entity.Department;
import org.example.employeemanagement.entity.Employee;
import org.example.employeemanagement.entity.Role;
import org.example.employeemanagement.entity.User;
import org.example.employeemanagement.exception.DuplicateResourceException;
import org.example.employeemanagement.exception.ResourceNotFoundException;
import org.example.employeemanagement.repository.AttendanceRepository;
import org.example.employeemanagement.repository.DepartmentRepository;
import org.example.employeemanagement.repository.EmployeeRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
@Transactional(readOnly = true)
public class EmployeeService {

    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final AttendanceRepository attendanceRepository;

    public EmployeeService(EmployeeRepository employeeRepository,
                           DepartmentRepository departmentRepository,
                           AttendanceRepository attendanceRepository) {
        this.employeeRepository = employeeRepository;
        this.departmentRepository = departmentRepository;
        this.attendanceRepository = attendanceRepository;
    }

    public Page<EmployeeDto> getAll(Pageable pageable, User currentUser) {
        if (currentUser.getRole() == Role.ROLE_ADMIN) {
            return employeeRepository.findAllWithDetails(pageable).map(this::toDto);
        }
        return employeeRepository.findByEmailIgnoreCaseWithDetails(currentUser.getEmail(), pageable)
                .map(this::toDto);
    }

    public EmployeeDto getById(Long id, User currentUser) {
        Employee employee = employeeRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "id", id));
        if (currentUser.getRole() != Role.ROLE_ADMIN
                && !employee.getEmail().equalsIgnoreCase(currentUser.getEmail())) {
            throw new AccessDeniedException("You do not have permission to access another user's details");
        }
        return toDto(employee);
    }

    @Transactional
    public EmployeeDto create(EmployeeDto dto) {
        String email = dto.getEmail().trim().toLowerCase(Locale.ROOT);
        if (employeeRepository.existsByEmailIgnoreCase(email)) {
            throw new DuplicateResourceException("Employee email already exists: " + email);
        }

        Department dept = departmentRepository.findById(dto.getDepartmentId())
                .orElseThrow(() -> new ResourceNotFoundException("Department", "id", dto.getDepartmentId()));

        Employee e = Employee.builder()
                .name(dto.getName().trim())
                .email(email)
                .hireDate(dto.getHireDate())
                .department(dept)
                .build();

        return toDto(employeeRepository.save(e));
    }

    @Transactional
    public EmployeeDto update(Long id, EmployeeDto dto) {
        Employee e = employeeRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "id", id));

        String email = dto.getEmail().trim().toLowerCase(Locale.ROOT);
        if (employeeRepository.existsByEmailIgnoreCaseAndIdNot(email, id)) {
            throw new DuplicateResourceException("Employee email already exists: " + email);
        }

        if (!e.getDepartment().getId().equals(dto.getDepartmentId())) {
            Department dept = departmentRepository.findById(dto.getDepartmentId())
                    .orElseThrow(() -> new ResourceNotFoundException("Department", "id", dto.getDepartmentId()));
            e.setDepartment(dept);
        }

        e.setName(dto.getName().trim());
        e.setEmail(email);
        e.setHireDate(dto.getHireDate());

        return toDto(employeeRepository.save(e));
    }

    @Transactional
    public void delete(Long id) {
        if (!employeeRepository.existsById(id)) {
            throw new ResourceNotFoundException("Employee", "id", id);
        }
        if (attendanceRepository.existsByEmployeeId(id)) {
            throw new IllegalStateException("Cannot delete employee with attendance records");
        }
        employeeRepository.deleteById(id);
    }

    private EmployeeDto toDto(Employee e) {
        Department dept = e.getDepartment();
        return EmployeeDto.builder()
                .id(e.getId())
                .name(e.getName())
                .email(e.getEmail())
                .hireDate(e.getHireDate())
                .departmentId(dept.getId())
                .departmentName(dept.getName())
                .departmentCode(dept.getCode())
                .build();
    }
}
