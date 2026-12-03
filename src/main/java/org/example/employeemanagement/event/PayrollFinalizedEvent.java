package org.example.employeemanagement.event;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
@AllArgsConstructor
public class PayrollFinalizedEvent {

    private Long payrollRunId;
    private int year;
    private int month;
    private List<PayslipNotificationItem> items;

    @Data
    @Builder
    @AllArgsConstructor
    public static class PayslipNotificationItem {
        private Long payslipId;
        private Long employeeId;
        private String employeeName;
        private String employeeEmail;
        private BigDecimal grossPay;
        private BigDecimal totalDeductions;
        private BigDecimal netPay;
    }
}
