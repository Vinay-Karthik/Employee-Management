package org.example.employeemanagement.service;

import org.example.employeemanagement.entity.Employee;
import org.example.employeemanagement.entity.Payslip;
import org.example.employeemanagement.entity.SalaryStructure;
import org.example.employeemanagement.service.calendar.StandardMonFriWorkingDayPolicy;
import org.example.employeemanagement.service.calendar.WorkingDayPolicy;
import org.example.employeemanagement.service.payroll.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

@Component
public class PayrollCalculator {

    private static final BigDecimal HALF = new BigDecimal("0.50");

    private final List<PayrollCalculationStep> calculationSteps;
    private final WorkingDayPolicy workingDayPolicy;

    public PayrollCalculator() {
        this(
                List.of(
                        new FixedComponentProrationStep(),
                        new OvertimePayStep(),
                        new UnpaidDeductionStep(),
                        new FlatTaxCalculationStep(),
                        new NetPayAggregationStep()
                ),
                StandardMonFriWorkingDayPolicy.INSTANCE
        );
    }

    @Autowired
    public PayrollCalculator(
            List<PayrollCalculationStep> calculationSteps,
            WorkingDayPolicy workingDayPolicy) {
        this.calculationSteps = List.copyOf(calculationSteps);
        this.workingDayPolicy = workingDayPolicy;
    }

    public List<LocalDate> getWorkingDates(LocalDate startDate, LocalDate endDate, Set<LocalDate> holidays) {
        return workingDayPolicy.getWorkingDates(startDate, endDate, holidays);
    }

    public Payslip calculatePayslip(
            Employee employee,
            SalaryStructure salary,
            int year,
            int month,
            int workingDaysInMonth,
            int activeWorkingDays,
            BigDecimal presentDays,
            BigDecimal absentDays,
            BigDecimal unpaidLeaveDays,
            long overtimeMinutes,
            String generatedBy) {

        Payslip payslip = Payslip.builder()
                .employee(employee)
                .payYear(year)
                .payMonth(month)
                .build();

        populatePayslip(
                payslip,
                salary,
                workingDaysInMonth,
                activeWorkingDays,
                presentDays,
                absentDays,
                unpaidLeaveDays,
                overtimeMinutes,
                generatedBy);

        return payslip;
    }

    public void populatePayslip(
            Payslip payslip,
            SalaryStructure salary,
            int workingDaysInMonth,
            int activeWorkingDays,
            BigDecimal presentDays,
            BigDecimal absentDays,
            BigDecimal unpaidLeaveDays,
            long overtimeMinutes,
            String generatedBy) {

        PayrollCalculationContext context = new PayrollCalculationContext(
                salary,
                workingDaysInMonth,
                activeWorkingDays,
                presentDays,
                absentDays,
                unpaidLeaveDays,
                overtimeMinutes,
                generatedBy
        );

        for (PayrollCalculationStep step : calculationSteps) {
            step.calculate(context);
        }

        context.applyTo(payslip);
    }

    public static BigDecimal halfDayValue() {
        return HALF;
    }
}
