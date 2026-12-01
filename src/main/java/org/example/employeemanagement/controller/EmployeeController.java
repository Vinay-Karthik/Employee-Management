package org.example.employeemanagement.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import org.example.employeemanagement.dto.AssignDepartmentRequest;
import org.example.employeemanagement.dto.CreateEmployeeRequest;
import org.example.employeemanagement.dto.EmployeeDto;
import org.example.employeemanagement.dto.UpdateEmployeeRequest;
import org.example.employeemanagement.entity.Employee;
import org.example.employeemanagement.service.EmployeeService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/employees")
@AllArgsConstructor
public class EmployeeController {

    private final EmployeeService employeeService;

    @PostMapping
    public ResponseEntity<EmployeeDto> create(@Valid @RequestBody CreateEmployeeRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(employeeService.create(request));
    }

    @GetMapping
    public ResponseEntity<Page<EmployeeDto>> getAll(
            @PageableDefault(page = 0, size = 10, sort = "name") Pageable pageable,
            @AuthenticationPrincipal Employee currentUser) {
        return ResponseEntity.ok(employeeService.getAll(pageable, currentUser));
    }

    @GetMapping("/{id}")
    public ResponseEntity<EmployeeDto> getById(
            @PathVariable @Positive Long id,
            @AuthenticationPrincipal Employee currentUser) {
        return ResponseEntity.ok(employeeService.getById(id, currentUser));
    }

    @PutMapping("/assign-department")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<EmployeeDto> assignDepartment(
            @Valid @RequestBody AssignDepartmentRequest request) {
        return ResponseEntity.ok(employeeService.assignDepartment(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<EmployeeDto> update(
            @PathVariable @Positive Long id,
            @Valid @RequestBody UpdateEmployeeRequest request) {
        return ResponseEntity.ok(employeeService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> delete(@PathVariable @Positive Long id) {
        employeeService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
