package org.example.employeemanagement.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;
import org.example.employeemanagement.entity.AdjustmentType;

import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AddPayrollAdjustmentRequest {

    @NotNull(message = "Adjustment type is required")
    private AdjustmentType type;

    @NotNull(message = "Adjustment amount is required")
    @DecimalMin(value = "0.01", message = "Adjustment amount must be positive")
    private BigDecimal amount;

    @NotBlank(message = "Reason is required")
    @Size(max = 255, message = "Reason must not exceed 255 characters")
    private String reason;
}
