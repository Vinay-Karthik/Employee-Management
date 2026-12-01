package org.example.employeemanagement.dto;

import jakarta.validation.constraints.*;
import lombok.*;

import java.time.LocalDate;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreateEmployeeRequest {

   @NotBlank(message = "Username is required")
   @Size(min = 3, max = 50, message = "Username must be between 3 and 50 characters")
   private String username;

   @NotBlank(message = "Password is required")
   @Size(min = 8, max = 72, message = "Password must be between 8 and 72 characters")
   private String password;

   @NotBlank(message = "Employee name is required")
   @Size(max = 100, message = "Employee name must be at most 100 characters")
   private String name;

   @NotBlank(message = "Email is required")
   @Email(message = "Email should be valid")
   @Size(max = 150, message = "Email must be at most 150 characters")
   private String email;

   @NotNull(message = "Hire date is required")
   private LocalDate hireDate;

   @Positive(message = "Department ID must be positive")
   private Long departmentId;
}
