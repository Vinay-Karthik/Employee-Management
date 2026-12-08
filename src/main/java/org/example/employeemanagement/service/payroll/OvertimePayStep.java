package org.example.employeemanagement.service.payroll;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;

@Component
@Order(2)
public class OvertimePayStep implements PayrollCalculationStep {

    private static final BigDecimal SIXTY = new BigDecimal("60");

    @Override
    public void calculate(PayrollCalculationContext context) {
        BigDecimal overtimeHours = BigDecimal.valueOf(context.getOvertimeMinutes())
                .divide(SIXTY, 2, RoundingMode.HALF_UP);
        BigDecimal overtimePay = overtimeHours
                .multiply(context.getSalary().getOvertimeHourlyRate())
                .setScale(2, RoundingMode.HALF_UP);

        context.setOvertimeHours(overtimeHours);
        context.setOvertimePay(overtimePay);
    }
}
