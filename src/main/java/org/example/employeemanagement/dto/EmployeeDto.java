package org.example.employeemanagement.dto;

import java.time.LocalDate;

public class EmployeeDto {

    private Long id;
    private String name;
    private String email;
    private LocalDate hireDate;
    private Long departmentId;
    private String departmentName;
    private String departmentCode;

    public EmployeeDto() {}

    public EmployeeDto(Long id, String name, String email, LocalDate hireDate,
                       Long departmentId, String departmentName, String departmentCode) {
        this.id = id;
        this.name = name;
        this.email = email;
        this.hireDate = hireDate;
        this.departmentId = departmentId;
        this.departmentName = departmentName;
        this.departmentCode = departmentCode;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public LocalDate getHireDate() { return hireDate; }
    public void setHireDate(LocalDate hireDate) { this.hireDate = hireDate; }

    public Long getDepartmentId() { return departmentId; }
    public void setDepartmentId(Long departmentId) { this.departmentId = departmentId; }

    public String getDepartmentName() { return departmentName; }
    public void setDepartmentName(String departmentName) { this.departmentName = departmentName; }

    public String getDepartmentCode() { return departmentCode; }
    public void setDepartmentCode(String departmentCode) { this.departmentCode = departmentCode; }
}