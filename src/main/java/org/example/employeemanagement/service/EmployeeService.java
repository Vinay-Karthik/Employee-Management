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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Locale;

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
    private final ApplicationEventPublisher eventPublisher;
    private final EmployeeMapper employeeMapper;
    private final KeycloakUserProvisioningService keycloakUserProvisioningService;

    @Transactional(readOnly = true)
    public Page<EmployeeDto> getAll(Pageable pageable, EmployeeUserDetails currentUser) {
        if (currentUser.getRole() == Role.ROLE_ADMIN) {
            return employeeRepository.findAllWithDetails(pageable).map(employeeMapper::toDto);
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
        String keycloakId = trimToNull(request.getKeycloakId());
        String username = request.getUsername().trim();
        String email = request.getEmail().trim().toLowerCase(Locale.ROOT);
        String employeeCode = normalizeCode(request.getEmployeeCode());

        if (keycloakId != null && (employeeRepository.existsByKeycloakId(keycloakId) || adminRepository.existsByKeycloakId(keycloakId))) {
            throw new DuplicateResourceException("Keycloak ID is already linked to another user");
        }
        if (employeeRepository.existsByUsername(username) || adminRepository.existsByUsername(username)) {
            throw new DuplicateResourceException("Username is already taken");
        }
        if (employeeRepository.existsByEmailIgnoreCase(email) || adminRepository.existsByEmailIgnoreCase(email)) {
            throw new DuplicateResourceException("Employee email already exists: " + email);
        }
        if (employeeCode != null && employeeRepository.existsByEmployeeCodeIgnoreCase(employeeCode)) {
            throw new DuplicateResourceException("Employee code already exists: " + employeeCode);
        }

        Department dept = null;
        if (request.getDepartmentId() != null) {
            dept = departmentRepository.findById(request.getDepartmentId())
                    .orElseThrow(() -> new ResourceNotFoundException("Department", "id", request.getDepartmentId()));
        }

        EmploymentType employmentType = EmploymentType.FULL_TIME;
        if (request.getEmploymentType() != null) {
            employmentType = request.getEmploymentType();
        }

        boolean createdInKeycloak = false;
        if (keycloakId == null && keycloakUserProvisioningService.isEnabled()) {
            keycloakId = keycloakUserProvisioningService.createEmployeeUser(
                    username,
                    request.getName().trim(),
                    email,
                    trimToNull(request.getPassword())
            );
            createdInKeycloak = true;
        }

        try {
            Employee e = Employee.builder()
                    .keycloakId(keycloakId)
                    .employeeCode(employeeCode)
                    .username(username)
                    .name(request.getName().trim())
                    .email(email)
                    .phone(trimToNull(request.getPhone()))
                    .jobTitle(trimToNull(request.getJobTitle()))
                    .role(Role.ROLE_EMPLOYEE)
                    .employmentType(employmentType)
                    .employmentStatus(EmploymentStatus.ACTIVE)
                    .enabled(true)
                    .hireDate(request.getHireDate())
                    .department(dept)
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
        } catch (RuntimeException ex) {
            if (createdInKeycloak && keycloakId != null) {
                keycloakUserProvisioningService.deleteUserQuietly(keycloakId);
            }
            throw ex;
        }
    }

    @Caching(evict = {
            @CacheEvict(cacheNames = "users", key = "#result.username"),
            @CacheEvict(cacheNames = "users", key = "'kc:' + #result.keycloakId", condition = "#result.keycloakId != null"),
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
            @CacheEvict(cacheNames = "users", key = "'kc:' + #result.keycloakId", condition = "#result.keycloakId != null"),
            @CacheEvict(cacheNames = "departments", allEntries = true)
    })
    @Transactional
    public EmployeeDto update(Long id, UpdateEmployeeRequest request) {
        Employee e = employeeRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "id", id));

        String keycloakId = trimToNull(request.getKeycloakId());
        if (keycloakId != null && (employeeRepository.existsByKeycloakIdAndIdNot(keycloakId, id)
                || adminRepository.existsByKeycloakId(keycloakId))) {
            throw new DuplicateResourceException("Keycloak ID is already linked to another user");
        }

        String email = request.getEmail().trim().toLowerCase(Locale.ROOT);
        if (employeeRepository.existsByEmailIgnoreCaseAndIdNot(email, id)
                || adminRepository.existsByEmailIgnoreCase(email)) {
            throw new DuplicateResourceException("Employee email already exists: " + email);
        }

        String employeeCode = normalizeCode(request.getEmployeeCode());
        if (employeeCode != null && employeeRepository.existsByEmployeeCodeIgnoreCaseAndIdNot(employeeCode, id)) {
            throw new DuplicateResourceException("Employee code already exists: " + employeeCode);
        }

        Department dept = null;
        if (request.getDepartmentId() != null) {
            dept = departmentRepository.findById(request.getDepartmentId())
                    .orElseThrow(() -> new ResourceNotFoundException("Department", "id", request.getDepartmentId()));
        }

        if (keycloakId != null) {
            e.setKeycloakId(keycloakId);
        }
        if (employeeCode != null) {
            e.setEmployeeCode(employeeCode);
        }
        e.setDepartment(dept);
        e.setName(request.getName().trim());
        e.setEmail(email);
        e.setPhone(trimToNull(request.getPhone()));
        e.setJobTitle(trimToNull(request.getJobTitle()));
        e.setHireDate(request.getHireDate());
        if (request.getEmploymentType() != null) {
            e.setEmploymentType(request.getEmploymentType());
        }

        Employee saved = employeeRepository.save(e);
        if (saved.getKeycloakId() != null) {
            keycloakUserProvisioningService.updateEmployeeUser(saved.getKeycloakId(), saved.getName(), saved.getEmail());
        }
        return employeeMapper.toDto(saved);
    }

    @Caching(evict = {
            @CacheEvict(cacheNames = "users", key = "#result.username"),
            @CacheEvict(cacheNames = "users", key = "'kc:' + #result.keycloakId", condition = "#result.keycloakId != null"),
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
            LocalDate terminationDate = LocalDate.now();
            if (request.getTerminationDate() != null) {
                terminationDate = request.getTerminationDate();
            }
            e.setTerminationDate(terminationDate);
        } else {
            boolean enabled = true;
            if (request.getEnabled() != null) {
                enabled = request.getEnabled();
            }
            e.setEnabled(enabled);
            if (newStatus == EmploymentStatus.ACTIVE) {
                e.setTerminationDate(null);
            }
        }

        Employee saved = employeeRepository.save(e);
        if (saved.getKeycloakId() != null) {
            keycloakUserProvisioningService.updateUserEnabled(saved.getKeycloakId(), saved.isEnabled());
        }
        return employeeMapper.toDto(saved);
    }

    @Caching(evict = {
            @CacheEvict(cacheNames = "users", key = "#result.username"),
            @CacheEvict(cacheNames = "users", key = "'kc:' + #result.keycloakId", condition = "#result.keycloakId != null")
    })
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
        Employee saved = employeeRepository.save(e);
        if (saved.getKeycloakId() != null) {
            keycloakUserProvisioningService.updateEmployeeUser(saved.getKeycloakId(), saved.getName(), saved.getEmail());
        }
        return employeeMapper.toDto(saved);
    }

    @Caching(evict = {
            @CacheEvict(cacheNames = "users", allEntries = true),
            @CacheEvict(cacheNames = "departments", allEntries = true)
    })
    @Transactional
    public void delete(Long id) {
        Employee employee = employeeRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "id", id));
        if (attendanceRepository.existsByEmployeeId(id)) {
            throw new IllegalStateException("Cannot delete employee with attendance records");
        }
        if (leaveRequestRepository.existsByEmployeeId(id) || leaveRequestRepository.existsByApproverId(id)) {
            throw new IllegalStateException("Cannot delete employee with leave requests");
        }
        if (payslipRepository.existsByEmployeeId(id)) {
            throw new IllegalStateException("Cannot delete employee with payroll payslips");
        }
        String keycloakId = employee.getKeycloakId();
        salaryStructureRepository.deleteByEmployeeId(id);
        leaveBalanceRepository.deleteByEmployeeId(id);
        employeeRepository.deleteById(id);
        if (keycloakId != null) {
            keycloakUserProvisioningService.deleteUserQuietly(keycloakId);
        }
    }

    private String normalizeCode(String code) {
        String trimmed = trimToNull(code);
        if (trimmed == null) {
            return null;
        }
        return trimmed.toUpperCase(Locale.ROOT);
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed;
    }
}
