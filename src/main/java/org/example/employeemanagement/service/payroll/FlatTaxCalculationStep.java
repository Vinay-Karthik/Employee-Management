package org.example.employeemanagement.service.payroll;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;

@Component
@Order(4)
public class FlatTaxCalculationStep implements PayrollCalculationStep {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    @Override
    public void calculate(PayrollCalculationContext context) {
        BigDecimal grossPay = context.getProratedFixedComponents()
                .add(context.getOvertimePay())
                .setScale(2, RoundingMode.HALF_UP);
        context.setGrossPay(grossPay);

        BigDecimal taxablePay = grossPay.subtract(context.getUnpaidDeduction()).max(BigDecimal.ZERO);
        BigDecimal taxAmount = taxablePay.multiply(context.getSalary().getTaxRatePercent())
                .divide(HUNDRED, 2, RoundingMode.HALF_UP);
        context.setTaxAmount(taxAmount);
    }
}
