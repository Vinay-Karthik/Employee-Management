package org.example.employeemanagement.service.payroll;

import org.example.employeemanagement.entity.SalaryStructure;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;

@Component
@Order(3)
public class UnpaidDeductionStep implements PayrollCalculationStep {

    @Override
    public void calculate(PayrollCalculationContext context) {
        SalaryStructure salary = context.getSalary();
        BigDecimal fullFixedComp = salary.getBaseSalary()
                .add(salary.getHra())
                .add(salary.getAllowances());
        BigDecimal dailyRate = fullFixedComp
                .divide(BigDecimal.valueOf(context.getWorkingDaysInMonth()), 6, RoundingMode.HALF_UP);
        BigDecimal totalUnpaidDays = context.getAbsentDays().add(context.getUnpaidLeaveDays());

        BigDecimal unpaidDeduction = dailyRate.multiply(totalUnpaidDays)
                .setScale(2, RoundingMode.HALF_UP)
                .min(context.getProratedFixedComponents());

        context.setUnpaidDeduction(unpaidDeduction);
    }
}
