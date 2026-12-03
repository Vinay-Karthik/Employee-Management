package org.example.employeemanagement.service;

import org.example.employeemanagement.entity.*;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Component
public class PayrollCalculator {

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal SIXTY = new BigDecimal("60");
    private static final BigDecimal HALF = new BigDecimal("0.50");

    public List<LocalDate> getWorkingDates(LocalDate startDate, LocalDate endDate, Set<LocalDate> holidays) {
        List<LocalDate> workingDates = new ArrayList<>();
        for (LocalDate d = startDate; !d.isAfter(endDate); d = d.plusDays(1)) {
            DayOfWeek dow = d.getDayOfWeek();
            if (dow != DayOfWeek.SATURDAY && dow != DayOfWeek.SUNDAY && !holidays.contains(d)) {
                workingDates.add(d);
            }
        }
        return workingDates;
    }

    public Payslip calculatePayslip(
            PayrollRun run,
            Employee employee,
            SalaryStructure salary,
            int workingDaysInMonth,
            int activeWorkingDays,
            BigDecimal presentDays,
            BigDecimal absentDays,
            BigDecimal unpaidLeaveDays,
            long overtimeMinutes) {

        BigDecimal ratio = BigDecimal.valueOf(activeWorkingDays)
                .divide(BigDecimal.valueOf(workingDaysInMonth), 6, RoundingMode.HALF_UP);

        BigDecimal proratedBase = salary.getBaseSalary().multiply(ratio).setScale(2, RoundingMode.HALF_UP);
        BigDecimal proratedHra = salary.getHra().multiply(ratio).setScale(2, RoundingMode.HALF_UP);
        BigDecimal proratedAllowances = salary.getAllowances().multiply(ratio).setScale(2, RoundingMode.HALF_UP);
        BigDecimal proratedStdDeductions = salary.getStandardDeductions().multiply(ratio).setScale(2, RoundingMode.HALF_UP);

        BigDecimal overtimeHours = BigDecimal.valueOf(overtimeMinutes)
                .divide(SIXTY, 2, RoundingMode.HALF_UP);
        BigDecimal overtimePay = overtimeHours.multiply(salary.getOvertimeHourlyRate())
                .setScale(2, RoundingMode.HALF_UP);

        BigDecimal fullFixedComp = salary.getBaseSalary().add(salary.getHra()).add(salary.getAllowances());
        BigDecimal proratedFixedComp = proratedBase.add(proratedHra).add(proratedAllowances);
        BigDecimal dailyRate = fullFixedComp.divide(BigDecimal.valueOf(workingDaysInMonth), 6, RoundingMode.HALF_UP);
        BigDecimal totalUnpaidDays = absentDays.add(unpaidLeaveDays);
        BigDecimal unpaidDeduction = dailyRate.multiply(totalUnpaidDays)
                .setScale(2, RoundingMode.HALF_UP)
                .min(proratedFixedComp);

        Payslip payslip = Payslip.builder()
                .payrollRun(run)
                .employee(employee)
                .workingDaysInMonth(workingDaysInMonth)
                .activeWorkingDays(activeWorkingDays)
                .presentDays(presentDays.setScale(2, RoundingMode.HALF_UP))
                .absentDays(absentDays.setScale(2, RoundingMode.HALF_UP))
                .unpaidLeaveDays(unpaidLeaveDays.setScale(2, RoundingMode.HALF_UP))
                .overtimeHours(overtimeHours)
                .baseSalary(salary.getBaseSalary().setScale(2, RoundingMode.HALF_UP))
                .proratedBaseSalary(proratedBase)
                .hra(proratedHra)
                .allowances(proratedAllowances)
                .overtimePay(overtimePay)
                .bonusTotal(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP))
                .unpaidDeduction(unpaidDeduction)
                .standardDeductions(proratedStdDeductions)
                .otherDeductions(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP))
                .build();

        recomputeTotals(payslip, salary.getTaxRatePercent());
        return payslip;
    }

    public void recomputeTotals(Payslip payslip, BigDecimal taxRatePercent) {
        BigDecimal bonusTotal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal otherDeductions = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        for (PayrollAdjustment adjustment : payslip.getAdjustments()) {
            if (adjustment.getType() == AdjustmentType.BONUS) {
                bonusTotal = bonusTotal.add(adjustment.getAmount());
            } else {
                otherDeductions = otherDeductions.add(adjustment.getAmount());
            }
        }

        payslip.setBonusTotal(bonusTotal.setScale(2, RoundingMode.HALF_UP));
        payslip.setOtherDeductions(otherDeductions.setScale(2, RoundingMode.HALF_UP));

        BigDecimal grossPay = payslip.getProratedBaseSalary()
                .add(payslip.getHra())
                .add(payslip.getAllowances())
                .add(payslip.getOvertimePay())
                .add(payslip.getBonusTotal())
                .setScale(2, RoundingMode.HALF_UP);

        BigDecimal taxablePay = grossPay.subtract(payslip.getUnpaidDeduction()).max(BigDecimal.ZERO);
        BigDecimal taxAmount = taxablePay.multiply(taxRatePercent)
                .divide(HUNDRED, 2, RoundingMode.HALF_UP);

        BigDecimal totalDeductions = payslip.getUnpaidDeduction()
                .add(payslip.getStandardDeductions())
                .add(taxAmount)
                .add(payslip.getOtherDeductions())
                .setScale(2, RoundingMode.HALF_UP);

        BigDecimal netPay = grossPay.subtract(totalDeductions)
                .max(BigDecimal.ZERO)
                .setScale(2, RoundingMode.HALF_UP);

        payslip.setGrossPay(grossPay);
        payslip.setTaxAmount(taxAmount);
        payslip.setTotalDeductions(totalDeductions);
        payslip.setNetPay(netPay);
    }

    public static BigDecimal halfDayValue() {
        return HALF;
    }
}
