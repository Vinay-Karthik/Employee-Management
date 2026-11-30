package org.example.employeemanagement.service;

import org.example.employeemanagement.dto.EmployeeDto;
import org.example.employeemanagement.entity.Department;
import org.example.employeemanagement.entity.Employee;
import org.example.employeemanagement.exception.DuplicateResourceException;
import org.example.employeemanagement.exception.ResourceNotFoundException;
import org.example.employeemanagement.repository.AttendanceRepository;
import org.example.employeemanagement.repository.DepartmentRepository;
import org.example.employeemanagement.repository.EmployeeRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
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

    public Page<EmployeeDto> getAll(Pageable pageable) {
        return employeeRepository.findAllWithDetails(pageable).map(this::toDto);
    }

    public EmployeeDto getById(Long id) {
        return employeeRepository.findByIdWithDetails(id)
                .map(this::toDto)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "id", id));
    }

    @Transactional
    public EmployeeDto create(EmployeeDto dto) {
        Department dept = departmentRepository.findById(dto.getDepartmentId())
                .orElseThrow(() -> new ResourceNotFoundException("Department", "id", dto.getDepartmentId()));

        String normalizedEmail = normalizeEmail(dto.getEmail());
        Employee existing = findExistingEmployee(dto, normalizedEmail);

        if (existing != null) {
            return assignAndUpdateExistingEmployee(existing, dto, normalizedEmail, dept);
        }

        if (isBlank(dto.getName())) {
            throw new IllegalArgumentException("Employee name is required when creating a new employee");
        }
        if (normalizedEmail == null) {
            throw new IllegalArgumentException("Email is required when creating a new employee");
        }
        if (dto.getHireDate() == null) {
            throw new IllegalArgumentException("Hire date is required when creating a new employee");
        }

        Employee e = Employee.builder()
                .name(dto.getName().trim())
                .email(normalizedEmail)
                .hireDate(dto.getHireDate())
                .department(dept)
                .build();

        return toDto(employeeRepository.save(e));
    }

    @Transactional
    public EmployeeDto update(Long id, EmployeeDto dto) {
        Employee e = employeeRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "id", id));

        String email = normalizeEmail(dto.getEmail());
        if (isBlank(dto.getName())) {
            throw new IllegalArgumentException("Employee name is required");
        }
        if (email == null) {
            throw new IllegalArgumentException("Email is required");
        }
        if (dto.getHireDate() == null) {
            throw new IllegalArgumentException("Hire date is required");
        }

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

    private Employee findExistingEmployee(EmployeeDto dto, String normalizedEmail) {
        if (dto.getId() != null) {
            return employeeRepository.findByIdWithDetails(dto.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Employee", "id", dto.getId()));
        }
        if (normalizedEmail != null) {
            return employeeRepository.findByEmailIgnoreCase(normalizedEmail)
                    .flatMap(emp -> employeeRepository.findByIdWithDetails(emp.getId()))
                    .orElse(null);
        }
        return null;
    }

    private EmployeeDto assignAndUpdateExistingEmployee(Employee existing,
                                                        EmployeeDto dto,
                                                        String normalizedEmail,
                                                        Department dept) {
        existing.setDepartment(dept);

        if (!isBlank(dto.getName())) {
            existing.setName(dto.getName().trim());
        }
        if (normalizedEmail != null && !normalizedEmail.equalsIgnoreCase(existing.getEmail())) {
            if (employeeRepository.existsByEmailIgnoreCaseAndIdNot(normalizedEmail, existing.getId())) {
                throw new DuplicateResourceException("Employee email already exists: " + normalizedEmail);
            }
            existing.setEmail(normalizedEmail);
        }
        if (dto.getHireDate() != null) {
            existing.setHireDate(dto.getHireDate());
        }

        return toDto(employeeRepository.save(existing));
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private String normalizeEmail(String email) {
        if (isBlank(email)) {
            return null;
        }
        return email.trim().toLowerCase(Locale.ROOT);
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
