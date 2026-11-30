package org.example.employeemanagement.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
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

    public interface Update {
    }

    @Positive(message = "Employee ID must be positive")
    private Long id;

    @NotBlank(groups = Update.class, message = "Employee name is required")
    @Size(max = 100, message = "Employee name must be at most 100 characters")
    private String name;

    @NotBlank(groups = Update.class, message = "Email is required")
    @Email(message = "Email should be valid")
    @Size(max = 150, message = "Email must be at most 150 characters")
    private String email;

    @NotNull(groups = Update.class, message = "Hire date is required")
    private LocalDate hireDate;

    @NotNull(message = "Department ID is required")
    @Positive(message = "Department ID must be positive")
    private Long departmentId;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private String departmentName;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private String departmentCode;

    @Positive(message = "User ID must be positive")
    private Long userId;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private String username;
}
