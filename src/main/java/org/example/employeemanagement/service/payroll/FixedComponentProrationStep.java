package org.example.employeemanagement.service.payroll;

import org.example.employeemanagement.entity.SalaryStructure;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;

@Component
@Order(1)
public class FixedComponentProrationStep implements PayrollCalculationStep {

    @Override
    public void calculate(PayrollCalculationContext context) {
        SalaryStructure salary = context.getSalary();
        BigDecimal ratio = BigDecimal.valueOf(context.getActiveWorkingDays())
                .divide(BigDecimal.valueOf(context.getWorkingDaysInMonth()), 6, RoundingMode.HALF_UP);

        context.setProrationRatio(ratio);
        context.setProratedBaseSalary(salary.getBaseSalary().multiply(ratio).setScale(2, RoundingMode.HALF_UP));
        context.setProratedHra(salary.getHra().multiply(ratio).setScale(2, RoundingMode.HALF_UP));
        context.setProratedAllowances(salary.getAllowances().multiply(ratio).setScale(2, RoundingMode.HALF_UP));
        context.setProratedStandardDeductions(
                salary.getStandardDeductions().multiply(ratio).setScale(2, RoundingMode.HALF_UP));
    }
}
