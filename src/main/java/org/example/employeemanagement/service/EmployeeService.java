package org.example.employeemanagement.service;

import org.example.employeemanagement.dto.EmployeeDto;
import org.example.employeemanagement.entity.Employee;
import org.example.employeemanagement.entity.Department;
import org.example.employeemanagement.exception.ResourceNotFoundException;
import org.example.employeemanagement.repository.DepartmentRepository;
import org.example.employeemanagement.repository.EmployeeRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class EmployeeService {

    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;

    public EmployeeService(EmployeeRepository employeeRepository, DepartmentRepository departmentRepository) {
        this.employeeRepository = employeeRepository;
        this.departmentRepository = departmentRepository;
    }

    public Page<EmployeeDto> getAll(Pageable pageable) {
        return employeeRepository.findAllWithDepartment(pageable).map(this::toDto);
    }

    public EmployeeDto getById(Long id) {
        return employeeRepository.findByIdWithDepartment(id)
                .map(this::toDto)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "id", id));
    }

    @Transactional
    public EmployeeDto create(EmployeeDto dto) {
        Department dept = departmentRepository.findById(dto.getDepartmentId())
                .orElseThrow(() -> new ResourceNotFoundException("Department", "id", dto.getDepartmentId()));

        Employee e = new Employee();
        e.setName(dto.getName());
        e.setEmail(dto.getEmail());
        e.setHireDate(dto.getHireDate());
        e.setDepartment(dept);

        return toDto(employeeRepository.save(e));
    }

    @Transactional
    public EmployeeDto update(Long id, EmployeeDto dto) {
        Employee e = employeeRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "id", id));

        if (!e.getDepartment().getId().equals(dto.getDepartmentId())) {
            Department dept = departmentRepository.findById(dto.getDepartmentId())
                    .orElseThrow(() -> new ResourceNotFoundException("Department", "id", dto.getDepartmentId()));
            e.setDepartment(dept);
        }

        e.setName(dto.getName());
        e.setEmail(dto.getEmail());
        e.setHireDate(dto.getHireDate());

        return toDto(employeeRepository.save(e));
    }

    @Transactional
    public void delete(Long id) {
        employeeRepository.deleteById(id);
    }

    private EmployeeDto toDto(Employee e) {
        return new EmployeeDto(e.getId(), e.getName(), e.getEmail(), e.getHireDate(),
                e.getDepartment().getId(), e.getDepartment().getName(), e.getDepartment().getCode());
    }
}