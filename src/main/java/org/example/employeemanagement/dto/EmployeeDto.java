package org.example.employeemanagement.dto;

import lombok.*;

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
