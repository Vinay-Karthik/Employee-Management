package org.example.employeemanagement.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmployeeDto {

    private Long employee_Id;
    private String username;
    private String name;
    private String email;
    private LocalDate hireDate;
    private String role;
    private Long departmentId;
    private String departmentName;
    private String departmentCode;
}
