package org.example.employeemanagement.service.payroll;

import lombok.Getter;
import lombok.Setter;
import org.example.employeemanagement.entity.Payslip;
import org.example.employeemanagement.entity.SalaryStructure;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

/**
 * Shared calculation state passed through the {@link PayrollCalculationStep} pipeline.
 */
@Getter
@Setter
public class PayrollCalculationContext {

    private final SalaryStructure salary;
    private final int workingDaysInMonth;
    private final int activeWorkingDays;
    private final BigDecimal presentDays;
    private final BigDecimal absentDays;
    private final BigDecimal unpaidLeaveDays;
    private final long overtimeMinutes;
    private final String generatedBy;

    private BigDecimal prorationRatio = BigDecimal.ONE;
    private BigDecimal proratedBaseSalary = BigDecimal.ZERO;
    private BigDecimal proratedHra = BigDecimal.ZERO;
    private BigDecimal proratedAllowances = BigDecimal.ZERO;
    private BigDecimal proratedStandardDeductions = BigDecimal.ZERO;
    private BigDecimal overtimeHours = BigDecimal.ZERO;
    private BigDecimal overtimePay = BigDecimal.ZERO;
    private BigDecimal unpaidDeduction = BigDecimal.ZERO;
    private BigDecimal grossPay = BigDecimal.ZERO;
    private BigDecimal taxAmount = BigDecimal.ZERO;
    private BigDecimal totalDeductions = BigDecimal.ZERO;
    private BigDecimal netPay = BigDecimal.ZERO;

    public PayrollCalculationContext(
            SalaryStructure salary,
            int workingDaysInMonth,
            int activeWorkingDays,
            BigDecimal presentDays,
            BigDecimal absentDays,
            BigDecimal unpaidLeaveDays,
            long overtimeMinutes,
            String generatedBy) {
        this.salary = salary;
        this.workingDaysInMonth = workingDaysInMonth;
        this.activeWorkingDays = activeWorkingDays;
        this.presentDays = presentDays;
        this.absentDays = absentDays;
        this.unpaidLeaveDays = unpaidLeaveDays;
        this.overtimeMinutes = overtimeMinutes;
        this.generatedBy = generatedBy;
    }

    public BigDecimal getProratedFixedComponents() {
        return proratedBaseSalary.add(proratedHra).add(proratedAllowances);
    }

    public void applyTo(Payslip payslip) {
        payslip.setWorkingDaysInMonth(workingDaysInMonth);
        payslip.setActiveWorkingDays(activeWorkingDays);
        payslip.setPresentDays(presentDays.setScale(2, RoundingMode.HALF_UP));
        payslip.setAbsentDays(absentDays.setScale(2, RoundingMode.HALF_UP));
        payslip.setUnpaidLeaveDays(unpaidLeaveDays.setScale(2, RoundingMode.HALF_UP));
        payslip.setOvertimeHours(overtimeHours);
        payslip.setBaseSalary(salary.getBaseSalary().setScale(2, RoundingMode.HALF_UP));
        payslip.setProratedBaseSalary(proratedBaseSalary);
        payslip.setHra(proratedHra);
        payslip.setAllowances(proratedAllowances);
        payslip.setOvertimePay(overtimePay);
        payslip.setGrossPay(grossPay);
        payslip.setUnpaidDeduction(unpaidDeduction);
        payslip.setStandardDeductions(proratedStandardDeductions);
        payslip.setTaxAmount(taxAmount);
        payslip.setTotalDeductions(totalDeductions);
        payslip.setNetPay(netPay);
        payslip.setGeneratedBy(generatedBy);
        payslip.setGeneratedAt(Instant.now());
    }
}
