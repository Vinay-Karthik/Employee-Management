package org.example.employeemanagement.service;

import lombok.AllArgsConstructor;
import org.example.employeemanagement.dto.*;
import org.example.employeemanagement.entity.*;
import org.example.employeemanagement.event.EmployeeCreatedEvent;
import org.example.employeemanagement.exception.DuplicateResourceException;
import org.example.employeemanagement.exception.ResourceNotFoundException;
import org.example.employeemanagement.mapper.EmployeeMapper;
import org.example.employeemanagement.repository.*;
import org.example.employeemanagement.security.EmployeeUserDetails;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Optional;

@Service
@Transactional
@AllArgsConstructor
public class EmployeeService {

    private final EmployeeRepository employeeRepository;
    private final AdminRepository adminRepository;
    private final DepartmentRepository departmentRepository;
    private final AttendanceRepository attendanceRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final LeaveBalanceRepository leaveBalanceRepository;
    private final SalaryStructureRepository salaryStructureRepository;
    private final PayslipRepository payslipRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher eventPublisher;
    private final EmployeeMapper employeeMapper;

    @Transactional(readOnly = true)
    public Page<EmployeeDto> getAll(Pageable pageable, EmployeeUserDetails currentUser) {
        return getAll(null, null, null, pageable, currentUser);
    }

    @Transactional(readOnly = true)
    public Page<EmployeeDto> getAll(
            Long departmentId,
            EmploymentStatus status,
            String keyword,
            Pageable pageable,
            EmployeeUserDetails currentUser) {
        if (currentUser.getRole() == Role.ROLE_ADMIN) {
            if (departmentId == null && status == null && (keyword == null || keyword.isBlank())) {
                return employeeRepository.findAllWithDetails(pageable).map(employeeMapper::toDto);
            }
            return employeeRepository.findAll(
                            EmployeeSpecifications.withFilters(departmentId, status, keyword),
                            pageable)
                    .map(employeeMapper::toDto);
        }
        return employeeRepository.findByIdWithDetails(currentUser.getId(), pageable).map(employeeMapper::toDto);
    }

    @Transactional(readOnly = true)
    public EmployeeDto getById(Long id, EmployeeUserDetails currentUser) {
        Employee employee = employeeRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "id", id));
        if (currentUser.getRole() != Role.ROLE_ADMIN && !employee.getId().equals(currentUser.getId())) {
            throw new AccessDeniedException("You do not have permission to access another user's details");
        }
        return employeeMapper.toDto(employee);
    }

    @CacheEvict(cacheNames = "departments", allEntries = true)
    @Transactional
    public EmployeeDto create(CreateEmployeeRequest request) {
        String username = request.getUsername().trim();
        String email = request.getEmail().trim().toLowerCase(Locale.ROOT);
        String employeeCode = normalizeCode(request.getEmployeeCode());

        if (employeeRepository.existsByUsername(username) || adminRepository.existsByUsername(username)) {
            throw new DuplicateResourceException("Username is already taken");
        }
        if (employeeRepository.existsByEmailIgnoreCase(email) || adminRepository.existsByEmailIgnoreCase(email)) {
            throw new DuplicateResourceException("Employee email already exists: " + email);
        }
        if (employeeCode != null && employeeRepository.existsByEmployeeCodeIgnoreCase(employeeCode)) {
            throw new DuplicateResourceException("Employee code already exists: " + employeeCode);
        }

        Department dept = Optional.ofNullable(request.getDepartmentId())
                .map(deptId -> departmentRepository.findById(deptId)
                        .orElseThrow(() -> new ResourceNotFoundException("Department", "id", deptId)))
                .orElse(null);

        Employee manager = Optional.ofNullable(request.getManagerId())
                .map(managerId -> employeeRepository.findById(managerId)
                        .orElseThrow(() -> new ResourceNotFoundException("Manager", "id", managerId)))
                .orElse(null);

        Employee e = Employee.builder()
                .employeeCode(employeeCode)
                .username(username)
                .name(request.getName().trim())
                .email(email)
                .phone(trimToNull(request.getPhone()))
                .jobTitle(trimToNull(request.getJobTitle()))
                .password(passwordEncoder.encode(request.getPassword()))
                .role(Role.ROLE_EMPLOYEE)
                .employmentType(request.getEmploymentType() != null ? request.getEmploymentType() : EmploymentType.FULL_TIME)
                .employmentStatus(EmploymentStatus.ACTIVE)
                .enabled(true)
                .createdAt(Instant.now())
                .hireDate(request.getHireDate())
                .department(dept)
                .manager(manager)
                .build();

        Employee savedEmployee = employeeRepository.save(e);
        if (savedEmployee.getEmployeeCode() == null) {
            savedEmployee.setEmployeeCode(String.format("EMP-%05d", savedEmployee.getId()));
            savedEmployee = employeeRepository.save(savedEmployee);
        }

        eventPublisher.publishEvent(
                new EmployeeCreatedEvent(
                        savedEmployee.getId(),
                        savedEmployee.getUsername(),
                        savedEmployee.getName(),
                        savedEmployee.getEmail()));

        return employeeMapper.toDto(savedEmployee);
    }

    @Caching(evict = {
            @CacheEvict(cacheNames = "users", key = "#result.username"),
            @CacheEvict(cacheNames = "departments", allEntries = true)
    })
    @Transactional
    public EmployeeDto assignDepartment(AssignDepartmentRequest request) {
        Employee employee = employeeRepository.findByIdWithDetails(request.getEmployeeId())
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "id", request.getEmployeeId()));

        Department department = departmentRepository.findById(request.getDepartmentId())
                .orElseThrow(() -> new ResourceNotFoundException("Department", "id", request.getDepartmentId()));

        employee.setDepartment(department);
        return employeeMapper.toDto(employeeRepository.save(employee));
    }

    @Caching(evict = {
            @CacheEvict(cacheNames = "users", key = "#result.username"),
            @CacheEvict(cacheNames = "departments", allEntries = true)
    })
    @Transactional
    public EmployeeDto update(Long id, UpdateEmployeeRequest request) {
        Employee e = employeeRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "id", id));

        String email = request.getEmail().trim().toLowerCase(Locale.ROOT);
        if (employeeRepository.existsByEmailIgnoreCaseAndIdNot(email, id)
                || adminRepository.existsByEmailIgnoreCase(email)) {
            throw new DuplicateResourceException("Employee email already exists: " + email);
        }

        String employeeCode = normalizeCode(request.getEmployeeCode());
        if (employeeCode != null && employeeRepository.existsByEmployeeCodeIgnoreCaseAndIdNot(employeeCode, id)) {
            throw new DuplicateResourceException("Employee code already exists: " + employeeCode);
        }

        Department dept = Optional.ofNullable(request.getDepartmentId())
                .map(deptId -> departmentRepository.findById(deptId)
                        .orElseThrow(() -> new ResourceNotFoundException("Department", "id", deptId)))
                .orElse(null);

        Employee manager = null;
        if (request.getManagerId() != null) {
            if (request.getManagerId().equals(id)) {
                throw new IllegalArgumentException("Employee cannot be their own manager");
            }
            manager = employeeRepository.findById(request.getManagerId())
                    .orElseThrow(() -> new ResourceNotFoundException("Manager", "id", request.getManagerId()));
        }

        if (employeeCode != null) {
            e.setEmployeeCode(employeeCode);
        }
        e.setDepartment(dept);
        e.setManager(manager);
        e.setName(request.getName().trim());
        e.setEmail(email);
        e.setPhone(trimToNull(request.getPhone()));
        e.setJobTitle(trimToNull(request.getJobTitle()));
        e.setHireDate(request.getHireDate());
        if (request.getEmploymentType() != null) {
            e.setEmploymentType(request.getEmploymentType());
        }

        return employeeMapper.toDto(employeeRepository.save(e));
    }

    @Caching(evict = {
            @CacheEvict(cacheNames = "users", key = "#result.username"),
            @CacheEvict(cacheNames = "departments", allEntries = true)
    })
    @Transactional
    public EmployeeDto updateStatus(Long id, UpdateEmployeeStatusRequest request) {
        Employee e = employeeRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "id", id));

        EmploymentStatus newStatus = request.getEmploymentStatus();
        e.setEmploymentStatus(newStatus);

        if (newStatus == EmploymentStatus.TERMINATED) {
            e.setEnabled(false);
            e.setTerminationDate(request.getTerminationDate() != null ? request.getTerminationDate() : LocalDate.now());
        } else {
            e.setEnabled(request.getEnabled() != null ? request.getEnabled() : true);
            if (newStatus == EmploymentStatus.ACTIVE) {
                e.setTerminationDate(null);
            }
        }

        Employee saved = employeeRepository.save(e);
        if (!saved.isEnabled()) {
            refreshTokenRepository.deleteByEmployeeId(id);
        }
        return employeeMapper.toDto(saved);
    }

    @CacheEvict(cacheNames = "users", key = "#result.username")
    @Transactional
    public EmployeeDto updateMyProfile(UpdateProfileRequest request, EmployeeUserDetails currentUser) {
        if (currentUser.isAdmin()) {
            throw new AccessDeniedException("Admins must manage their own profile via /admins/me");
        }
        Employee e = employeeRepository.findByIdWithDetails(currentUser.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "id", currentUser.getId()));

        String email = request.getEmail().trim().toLowerCase(Locale.ROOT);
        if (employeeRepository.existsByEmailIgnoreCaseAndIdNot(email, e.getId())
                || adminRepository.existsByEmailIgnoreCase(email)) {
            throw new DuplicateResourceException("Employee email already exists: " + email);
        }

        e.setName(request.getName().trim());
        e.setEmail(email);
        e.setPhone(trimToNull(request.getPhone()));
        return employeeMapper.toDto(employeeRepository.save(e));
    }

    @CacheEvict(cacheNames = "users", key = "#currentUser.username")
    @Transactional
    public void changeMyPassword(ChangePasswordRequest request, EmployeeUserDetails currentUser) {
        if (currentUser.isAdmin()) {
            throw new AccessDeniedException("Admins should change their password via /auth/change-password");
        }
        Employee e = employeeRepository.findByIdWithDetails(currentUser.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "id", currentUser.getId()));

        if (!passwordEncoder.matches(request.getCurrentPassword(), e.getPassword())) {
            throw new IllegalArgumentException("Current password is incorrect");
        }

        e.setPassword(passwordEncoder.encode(request.getNewPassword()));
        employeeRepository.save(e);
        refreshTokenRepository.deleteByEmployeeId(e.getId());
    }

    @Caching(evict = {
            @CacheEvict(cacheNames = "users", allEntries = true),
            @CacheEvict(cacheNames = "departments", allEntries = true)
    })
    @Transactional
    public void delete(Long id) {
        if (!employeeRepository.existsById(id)) {
            throw new ResourceNotFoundException("Employee", "id", id);
        }
        if (attendanceRepository.existsByEmployeeId(id)) {
            throw new IllegalStateException("Cannot delete employee with attendance records");
        }
        if (leaveRequestRepository.existsByEmployeeId(id) || leaveRequestRepository.existsByApproverId(id)) {
            throw new IllegalStateException("Cannot delete employee with leave requests");
        }
        if (payslipRepository.existsByEmployeeId(id)) {
            throw new IllegalStateException("Cannot delete employee with payroll payslips");
        }
        if (departmentRepository.existsByManagerId(id)) {
            throw new IllegalStateException("Cannot delete employee assigned as department manager");
        }
        if (employeeRepository.existsByManagerId(id)) {
            throw new IllegalStateException("Cannot delete employee assigned as manager of other employees");
        }
        salaryStructureRepository.deleteByEmployeeId(id);
        leaveBalanceRepository.deleteByEmployeeId(id);
        refreshTokenRepository.deleteByEmployeeId(id);
        employeeRepository.deleteById(id);
    }

    private String normalizeCode(String code) {
        String trimmed = trimToNull(code);
        return trimmed == null ? null : trimmed.toUpperCase(Locale.ROOT);
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
