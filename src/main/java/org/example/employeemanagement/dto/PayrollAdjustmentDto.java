package org.example.employeemanagement.dto;

import lombok.*;
import org.example.employeemanagement.entity.AdjustmentType;

import java.math.BigDecimal;
import java.time.Instant;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PayrollAdjustmentDto {

    private Long id;
    private AdjustmentType type;
    private BigDecimal amount;
    private String reason;
    private Instant createdAt;
}
