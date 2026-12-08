package org.example.employeemanagement.service.payroll;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;

@Component
@Order(5)
public class NetPayAggregationStep implements PayrollCalculationStep {

    @Override
    public void calculate(PayrollCalculationContext context) {
        BigDecimal totalDeductions = context.getUnpaidDeduction()
                .add(context.getProratedStandardDeductions())
                .add(context.getTaxAmount())
                .setScale(2, RoundingMode.HALF_UP);

        BigDecimal netPay = context.getGrossPay().subtract(totalDeductions)
                .max(BigDecimal.ZERO)
                .setScale(2, RoundingMode.HALF_UP);

        context.setTotalDeductions(totalDeductions);
        context.setNetPay(netPay);
    }
}
