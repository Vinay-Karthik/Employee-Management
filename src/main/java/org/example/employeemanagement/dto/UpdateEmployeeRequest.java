package org.example.employeemanagement.dto;

import jakarta.validation.constraints.*;
import lombok.*;

import java.time.LocalDate;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UpdateEmployeeRequest {

   @NotBlank(message = "Employee name is required")
   @Size(max = 100, message = "Employee name must be at most 100 characters")
   private String name;

   @NotBlank(message = "Email is required")
   @Email(message = "Email should be valid")
   @Size(max = 150, message = "Email must be at most 150 characters")
   private String email;

   @NotNull(message = "Hire date is required")
   private LocalDate hireDate;

   @NotNull(message = "Department ID is required")
   @Positive(message = "Department ID must be positive")
   private Long departmentId;
}
