package org.example.employeemanagement.service;

import lombok.AllArgsConstructor;
import org.example.employeemanagement.dto.DepartmentDto;
import org.example.employeemanagement.entity.Department;
import org.example.employeemanagement.exception.DuplicateResourceException;
import org.example.employeemanagement.exception.ResourceNotFoundException;
import org.example.employeemanagement.repository.DepartmentRepository;
import org.example.employeemanagement.repository.EmployeeRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
@Transactional
@AllArgsConstructor
public class DepartmentService {

    private final DepartmentRepository departmentRepository;
    private final EmployeeRepository employeeRepository;
    private final AuditLogService auditLogService;


    public Page<DepartmentDto> getAll(Pageable pageable) {
        return departmentRepository.findAll(pageable).map(this::toDto);
    }

    public DepartmentDto getById(Long id) {
        return departmentRepository.findById(id)
                .map(this::toDto)
                .orElseThrow(() -> new ResourceNotFoundException("Department", "id", id));
    }

    @Transactional
    public DepartmentDto create(DepartmentDto dto) {
        String name = dto.getName().trim();
        String code = dto.getCode().trim().toUpperCase(Locale.ROOT);

        if (departmentRepository.existsByNameIgnoreCase(name)) {
            throw new DuplicateResourceException("Department name already exists: " + name);
        }
        if (departmentRepository.existsByCodeIgnoreCase(code)) {
            throw new DuplicateResourceException("Department code already exists: " + code);
        }

        Department d = Department.builder()
                .name(name)
                .code(code)
                .build();
        Department saved = departmentRepository.save(d);
        auditLogService.record("CREATE_DEPARTMENT", "Created department id=" + saved.getId() + ", code=" + code);
        return toDto(saved);
    }

    @Transactional
    public DepartmentDto update(Long id, DepartmentDto dto) {
        Department d = departmentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Department", "id", id));

        String name = dto.getName().trim();
        String code = dto.getCode().trim().toUpperCase(Locale.ROOT);

        if (departmentRepository.existsByNameIgnoreCaseAndIdNot(name, id)) {
            throw new DuplicateResourceException("Department name already exists: " + name);
        }
        if (departmentRepository.existsByCodeIgnoreCaseAndIdNot(code, id)) {
            throw new DuplicateResourceException("Department code already exists: " + code);
        }

        d.setName(name);
        d.setCode(code);
        Department saved = departmentRepository.save(d);
        auditLogService.record("UPDATE_DEPARTMENT", "Updated department id=" + saved.getId() + ", code=" + code);
        return toDto(saved);
    }

    @Transactional
    public void delete(Long id) {
        if (!departmentRepository.existsById(id)) {
            throw new ResourceNotFoundException("Department", "id", id);
        }
        if (employeeRepository.existsByDepartmentId(id)) {
            throw new IllegalStateException("Cannot delete department with assigned employees");
        }
        departmentRepository.deleteById(id);
        auditLogService.record("DELETE_DEPARTMENT", "Deleted department id=" + id);
    }

    private DepartmentDto toDto(Department d) {
        return DepartmentDto.builder()
                .department_id(d.getId())
                .name(d.getName())
                .code(d.getCode())
                .build();
    }
}
