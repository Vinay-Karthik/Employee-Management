package org.example.employeemanagement.service;

import org.example.employeemanagement.dto.DepartmentDto;
import org.example.employeemanagement.entity.Department;
import org.example.employeemanagement.exception.ResourceNotFoundException;
import org.example.employeemanagement.repository.DepartmentRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class DepartmentService {

    private final DepartmentRepository departmentRepository;

    public DepartmentService(DepartmentRepository departmentRepository) {
        this.departmentRepository = departmentRepository;
    }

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
        Department d = new Department();
        d.setName(dto.getName());
        d.setCode(dto.getCode());
        return toDto(departmentRepository.save(d));
    }

    @Transactional
    public DepartmentDto update(Long id, DepartmentDto dto) {
        Department d = departmentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Department", "id", id));
        d.setName(dto.getName());
        d.setCode(dto.getCode());
        return toDto(departmentRepository.save(d));
    }

    @Transactional
    public void delete(Long id) {
        departmentRepository.deleteById(id);
    }

    private DepartmentDto toDto(Department d) {
        return new DepartmentDto(d.getId(), d.getName(), d.getCode());
    }
}