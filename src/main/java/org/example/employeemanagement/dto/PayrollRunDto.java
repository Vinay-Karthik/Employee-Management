package org.example.employeemanagement.dto;

import lombok.*;
import org.example.employeemanagement.entity.PayrollRunStatus;

import java.math.BigDecimal;
import java.time.Instant;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PayrollRunDto {

    private Long id;
    private int year;
    private int month;
    private PayrollRunStatus status;
    private BigDecimal totalGross;
    private BigDecimal totalDeductions;
    private BigDecimal totalNet;
    private int employeeCount;
    private String generatedBy;
    private Instant generatedAt;
    private Instant finalizedAt;
    private Instant paidAt;
}
