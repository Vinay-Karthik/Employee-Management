package org.example.employeemanagement.service;

import lombok.RequiredArgsConstructor;
import org.example.employeemanagement.dto.*;
import org.example.employeemanagement.entity.*;
import org.example.employeemanagement.event.PayrollFinalizedEvent;
import org.example.employeemanagement.exception.ResourceNotFoundException;
import org.example.employeemanagement.mapper.PayrollMapper;
import org.example.employeemanagement.repository.*;
import org.example.employeemanagement.security.EmployeeUserDetails;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Transactional
@RequiredArgsConstructor
public class PayrollService {

    private final SalaryStructureRepository salaryStructureRepository;
    private final PayrollRunRepository payrollRunRepository;
    private final PayslipRepository payslipRepository;
    private final EmployeeRepository employeeRepository;
    private final HolidayRepository holidayRepository;
    private final AttendanceRepository attendanceRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final LeavePolicyRepository leavePolicyRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final PayrollCalculator payrollCalculator;
    private final PayrollMapper payrollMapper;

    public SalaryStructureDto upsertSalaryStructure(Long employeeId, UpsertSalaryStructureRequest request) {
        Employee employee = employeeRepository.findById(employeeId)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "id", employeeId));

        SalaryStructure structure = salaryStructureRepository.findByEmployeeId(employeeId)
                .orElseGet(() -> SalaryStructure.builder().employee(employee).build());

        structure.setBaseSalary(money(request.getBaseSalary()));
        structure.setHra(moneyOrZero(request.getHra()));
        structure.setAllowances(moneyOrZero(request.getAllowances()));
        structure.setStandardDeductions(moneyOrZero(request.getStandardDeductions()));
        structure.setTaxRatePercent(moneyOrZero(request.getTaxRatePercent()));
        structure.setOvertimeHourlyRate(moneyOrZero(request.getOvertimeHourlyRate()));
        structure.setEffectiveFrom(request.getEffectiveFrom());

        return payrollMapper.toSalaryStructureDto(salaryStructureRepository.save(structure));
    }

    @Transactional(readOnly = true)
    public SalaryStructureDto getSalaryStructure(Long employeeId, EmployeeUserDetails currentUser) {
        if (currentUser.getRole() != Role.ROLE_ADMIN && !employeeId.equals(currentUser.getId())) {
            throw new AccessDeniedException("You do not have permission to view another employee's salary structure");
        }
        SalaryStructure structure = salaryStructureRepository.findByEmployeeIdWithDetails(employeeId)
                .orElseThrow(() -> new ResourceNotFoundException("SalaryStructure", "employeeId", employeeId));
        return payrollMapper.toSalaryStructureDto(structure);
    }

    public PayrollRunDto generateOrRegenerateRun(GeneratePayrollRunRequest request, EmployeeUserDetails currentUser) {
        int year = request.getYear();
        int month = request.getMonth();
        YearMonth ym = YearMonth.of(year, month);
        LocalDate monthStart = ym.atDay(1);
        LocalDate monthEnd = ym.atEndOfMonth();

        Set<LocalDate> holidays = holidayRepository.findByHolidayDateBetween(monthStart, monthEnd).stream()
                .map(Holiday::getHolidayDate)
                .collect(Collectors.toSet());

        List<LocalDate> workingDatesInMonth = payrollCalculator.getWorkingDates(monthStart, monthEnd, holidays);
        if (workingDatesInMonth.isEmpty()) {
            throw new IllegalStateException("No working days found for " + year + "-" + month);
        }

        Optional<PayrollRun> existingOpt = payrollRunRepository.findByPayYearAndPayMonth(year, month);
        PayrollRun run;
        if (existingOpt.isPresent()) {
            run = existingOpt.get();
            if (run.getStatus() != PayrollRunStatus.DRAFT) {
                throw new IllegalStateException("Payroll run for " + year + "-" + month
                        + " is already " + run.getStatus() + " and cannot be regenerated");
            }
            run.getPayslips().clear();
            payrollRunRepository.saveAndFlush(run);
        } else {
            run = PayrollRun.builder()
                    .payYear(year)
                    .payMonth(month)
                    .status(PayrollRunStatus.DRAFT)
                    .build();
        }

        List<SalaryStructure> salaryStructures = salaryStructureRepository.findAllWithDetails();
        Map<Long, List<Attendance>> attendancesByEmployee = attendanceRepository.findByDateBetween(monthStart, monthEnd)
                .stream()
                .collect(Collectors.groupingBy(a -> a.getEmployee().getId()));

        Set<LeaveType> unpaidLeaveTypes = leavePolicyRepository.findAll().stream()
                .filter(p -> !p.isPaid())
                .map(LeavePolicy::getLeaveType)
                .collect(Collectors.toSet());

        Map<Long, List<LeaveRequest>> approvedUnpaidLeavesByEmployee = leaveRequestRepository
                .findByStatusOverlappingRange(LeaveStatus.APPROVED, monthStart, monthEnd)
                .stream()
                .filter(lr -> unpaidLeaveTypes.contains(lr.getLeaveType()))
                .collect(Collectors.groupingBy(lr -> lr.getEmployee().getId()));

        List<Payslip> generatedPayslips = new ArrayList<>();
        for (SalaryStructure salary : salaryStructures) {
            Employee emp = salary.getEmployee();
            if (salary.getEffectiveFrom().isAfter(monthEnd)) {
                continue;
            }
            if (emp.getHireDate().isAfter(monthEnd)) {
                continue;
            }
            if (emp.getTerminationDate() != null && emp.getTerminationDate().isBefore(monthStart)) {
                continue;
            }

            LocalDate activeStart = emp.getHireDate().isAfter(monthStart) ? emp.getHireDate() : monthStart;
            LocalDate activeEnd = (emp.getTerminationDate() != null && emp.getTerminationDate().isBefore(monthEnd))
                    ? emp.getTerminationDate()
                    : monthEnd;

            if (activeEnd.isBefore(activeStart)) {
                continue;
            }

            List<LocalDate> activeWorkingDates = workingDatesInMonth.stream()
                    .filter(d -> !d.isBefore(activeStart) && !d.isAfter(activeEnd))
                    .toList();
            if (activeWorkingDates.isEmpty()) {
                continue;
            }

            List<Attendance> empAttendances = attendancesByEmployee
                    .getOrDefault(emp.getId(), List.of())
                    .stream()
                    .filter(a -> !a.getDate().isBefore(activeStart) && !a.getDate().isAfter(activeEnd))
                    .toList();

            BigDecimal presentDays = BigDecimal.ZERO;
            BigDecimal absentDays = BigDecimal.ZERO;
            long overtimeMinutes = 0;

            for (Attendance a : empAttendances) {
                switch (a.getStatus()) {
                    case PRESENT, LATE -> presentDays = presentDays.add(BigDecimal.ONE);
                    case HALF_DAY -> presentDays = presentDays.add(PayrollCalculator.halfDayValue());
                    case ABSENT -> absentDays = absentDays.add(BigDecimal.ONE);
                    case ON_LEAVE, HOLIDAY, WEEKEND -> {
                    }
                }
                if (a.getOvertimeMinutes() != null) {
                    overtimeMinutes += a.getOvertimeMinutes();
                }
            }

            BigDecimal unpaidLeaveDays = calculateUnpaidLeaveDays(
                    approvedUnpaidLeavesByEmployee.getOrDefault(emp.getId(), List.of()),
                    activeWorkingDates,
                    activeStart,
                    activeEnd);

            Payslip payslip = payrollCalculator.calculatePayslip(
                    run,
                    emp,
                    salary,
                    workingDatesInMonth.size(),
                    activeWorkingDates.size(),
                    presentDays,
                    absentDays,
                    unpaidLeaveDays,
                    overtimeMinutes);
            generatedPayslips.add(payslip);
        }

        if (generatedPayslips.isEmpty()) {
            throw new IllegalStateException("No eligible employees with salary structures found for " + year + "-" + month);
        }

        run.getPayslips().addAll(generatedPayslips);
        run.setGeneratedBy(currentUser.getUsername());
        run.setGeneratedAt(Instant.now());
        recalculateRunTotals(run);

        return payrollMapper.toPayrollRunDto(payrollRunRepository.save(run));
    }

    public PayslipDto addAdjustment(Long runId, Long payslipId, AddPayrollAdjustmentRequest request) {
        PayrollRun run = payrollRunRepository.findById(runId)
                .orElseThrow(() -> new ResourceNotFoundException("PayrollRun", "id", runId));

        if (run.getStatus() != PayrollRunStatus.DRAFT) {
            throw new IllegalStateException("Adjustments can only be added to DRAFT payroll runs");
        }

        Payslip payslip = payslipRepository.findByIdWithDetails(payslipId)
                .orElseThrow(() -> new ResourceNotFoundException("Payslip", "id", payslipId));

        if (!payslip.getPayrollRun().getId().equals(runId)) {
            throw new ResourceNotFoundException("Payslip", "id", payslipId);
        }

        SalaryStructure salary = salaryStructureRepository.findByEmployeeId(payslip.getEmployee().getId())
                .orElseThrow(() -> new ResourceNotFoundException("SalaryStructure", "employeeId", payslip.getEmployee().getId()));

        PayrollAdjustment adjustment = PayrollAdjustment.builder()
                .payslip(payslip)
                .type(request.getType())
                .amount(money(request.getAmount()))
                .reason(request.getReason().trim())
                .createdAt(Instant.now())
                .build();
        payslip.getAdjustments().add(adjustment);

        payrollCalculator.recomputeTotals(payslip, salary.getTaxRatePercent());
        payslipRepository.save(payslip);

        recalculateRunTotals(run);
        payrollRunRepository.save(run);

        return payrollMapper.toPayslipDto(payslip);
    }

    public PayrollRunDto finalizeRun(Long runId) {
        PayrollRun run = payrollRunRepository.findById(runId)
                .orElseThrow(() -> new ResourceNotFoundException("PayrollRun", "id", runId));

        if (run.getStatus() != PayrollRunStatus.DRAFT) {
            throw new IllegalStateException("Only DRAFT payroll runs can be finalized");
        }

        run.setStatus(PayrollRunStatus.FINALIZED);
        run.setFinalizedAt(Instant.now());
        PayrollRun saved = payrollRunRepository.save(run);

        List<PayrollFinalizedEvent.PayslipNotificationItem> items = payslipRepository
                .findByPayrollRunIdWithDetails(runId, Pageable.unpaged())
                .getContent()
                .stream()
                .map(p -> PayrollFinalizedEvent.PayslipNotificationItem.builder()
                        .payslipId(p.getId())
                        .employeeId(p.getEmployee().getId())
                        .employeeName(p.getEmployee().getName())
                        .employeeEmail(p.getEmployee().getEmail())
                        .grossPay(p.getGrossPay())
                        .totalDeductions(p.getTotalDeductions())
                        .netPay(p.getNetPay())
                        .build())
                .toList();

        eventPublisher.publishEvent(PayrollFinalizedEvent.builder()
                .payrollRunId(saved.getId())
                .year(saved.getPayYear())
                .month(saved.getPayMonth())
                .items(items)
                .build());

        return payrollMapper.toPayrollRunDto(saved);
    }

    public PayrollRunDto markPaid(Long runId) {
        PayrollRun run = payrollRunRepository.findById(runId)
                .orElseThrow(() -> new ResourceNotFoundException("PayrollRun", "id", runId));

        if (run.getStatus() != PayrollRunStatus.FINALIZED) {
            throw new IllegalStateException("Only FINALIZED payroll runs can be marked as PAID");
        }

        run.setStatus(PayrollRunStatus.PAID);
        run.setPaidAt(Instant.now());
        return payrollMapper.toPayrollRunDto(payrollRunRepository.save(run));
    }

    @Transactional(readOnly = true)
    public Page<PayrollRunDto> getAllRuns(Pageable pageable) {
        return payrollRunRepository.findAll(pageable).map(payrollMapper::toPayrollRunDto);
    }

    @Transactional(readOnly = true)
    public PayrollRunDto getRunById(Long runId) {
        PayrollRun run = payrollRunRepository.findById(runId)
                .orElseThrow(() -> new ResourceNotFoundException("PayrollRun", "id", runId));
        return payrollMapper.toPayrollRunDto(run);
    }

    @Transactional(readOnly = true)
    public Page<PayslipDto> getRunPayslips(Long runId, Pageable pageable) {
        if (!payrollRunRepository.existsById(runId)) {
            throw new ResourceNotFoundException("PayrollRun", "id", runId);
        }
        return payslipRepository.findByPayrollRunIdWithDetails(runId, pageable)
                .map(payrollMapper::toPayslipDto);
    }

    @Transactional(readOnly = true)
    public Page<PayslipDto> getMyPayslips(Pageable pageable, EmployeeUserDetails currentUser) {
        return payslipRepository.findByEmployeeIdAndRunStatusInWithDetails(
                        currentUser.getId(),
                        List.of(PayrollRunStatus.FINALIZED, PayrollRunStatus.PAID),
                        pageable)
                .map(payrollMapper::toPayslipDto);
    }

    @Transactional(readOnly = true)
    public PayslipDto getPayslipById(Long id, EmployeeUserDetails currentUser) {
        Payslip payslip = payslipRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new ResourceNotFoundException("Payslip", "id", id));

        if (currentUser.getRole() != Role.ROLE_ADMIN) {
            if (!payslip.getEmployee().getId().equals(currentUser.getId())) {
                throw new AccessDeniedException("You do not have permission to view another employee's payslip");
            }
            if (payslip.getPayrollRun().getStatus() == PayrollRunStatus.DRAFT) {
                throw new AccessDeniedException("Draft payslips are not visible until payroll is finalized");
            }
        }
        return payrollMapper.toPayslipDto(payslip);
    }

    private BigDecimal calculateUnpaidLeaveDays(
            List<LeaveRequest> unpaidLeaves,
            List<LocalDate> activeWorkingDates,
            LocalDate activeStart,
            LocalDate activeEnd) {
        BigDecimal total = BigDecimal.ZERO;
        Set<LocalDate> activeWorkingSet = new HashSet<>(activeWorkingDates);

        for (LeaveRequest leave : unpaidLeaves) {
            if (leave.isHalfDay()) {
                if (!leave.getStartDate().isBefore(activeStart)
                        && !leave.getStartDate().isAfter(activeEnd)
                        && activeWorkingSet.contains(leave.getStartDate())) {
                    total = total.add(PayrollCalculator.halfDayValue());
                }
            } else {
                LocalDate overlapStart = leave.getStartDate().isAfter(activeStart) ? leave.getStartDate() : activeStart;
                LocalDate overlapEnd = leave.getEndDate().isBefore(activeEnd) ? leave.getEndDate() : activeEnd;
                for (LocalDate d : activeWorkingDates) {
                    if (!d.isBefore(overlapStart) && !d.isAfter(overlapEnd)) {
                        total = total.add(BigDecimal.ONE);
                    }
                }
            }
        }
        return total;
    }

    private void recalculateRunTotals(PayrollRun run) {
        BigDecimal totalGross = BigDecimal.ZERO;
        BigDecimal totalDeductions = BigDecimal.ZERO;
        BigDecimal totalNet = BigDecimal.ZERO;

        for (Payslip p : run.getPayslips()) {
            totalGross = totalGross.add(p.getGrossPay());
            totalDeductions = totalDeductions.add(p.getTotalDeductions());
            totalNet = totalNet.add(p.getNetPay());
        }

        run.setTotalGross(totalGross.setScale(2, RoundingMode.HALF_UP));
        run.setTotalDeductions(totalDeductions.setScale(2, RoundingMode.HALF_UP));
        run.setTotalNet(totalNet.setScale(2, RoundingMode.HALF_UP));
        run.setEmployeeCount(run.getPayslips().size());
    }

    private BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal moneyOrZero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP) : money(value);
    }
}
