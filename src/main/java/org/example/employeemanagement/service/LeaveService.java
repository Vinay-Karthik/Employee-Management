package org.example.employeemanagement.service;

import lombok.RequiredArgsConstructor;
import org.example.employeemanagement.dto.*;
import org.example.employeemanagement.entity.*;
import org.example.employeemanagement.event.LeaveDecisionEvent;
import org.example.employeemanagement.exception.ResourceNotFoundException;
import org.example.employeemanagement.mapper.LeaveMapper;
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
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Transactional
@RequiredArgsConstructor
public class LeaveService {

    private static final String LEAVE_ATTENDANCE_MARKER = "LEAVE_SYSTEM";

    private final LeavePolicyRepository leavePolicyRepository;
    private final LeaveBalanceRepository leaveBalanceRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final EmployeeRepository employeeRepository;
    private final AdminRepository adminRepository;
    private final HolidayRepository holidayRepository;
    private final AttendanceRepository attendanceRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final LeaveMapper leaveMapper;

    @Transactional(readOnly = true)
    public List<LeavePolicyDto> getAllPolicies() {
        return leavePolicyRepository.findAll().stream()
                .map(leaveMapper::toPolicyDto)
                .toList();
    }

    public LeavePolicyDto updatePolicy(LeaveType leaveType, UpdateLeavePolicyRequest request) {
        LeavePolicy policy = leavePolicyRepository.findByLeaveType(leaveType)
                .orElseThrow(() -> new ResourceNotFoundException("LeavePolicy", "leaveType", leaveType));

        policy.setAnnualAllowance(request.getAnnualAllowance().setScale(2, RoundingMode.HALF_UP));
        policy.setPaid(request.getPaid());
        policy.setCarryForwardMax(request.getCarryForwardMax().setScale(2, RoundingMode.HALF_UP));
        policy.setRequiresApproval(request.getRequiresApproval());

        return leaveMapper.toPolicyDto(leavePolicyRepository.save(policy));
    }

    public LeaveBalanceSummaryDto getBalancesByEmployee(
            Long employeeId,
            Integer year,
            EmployeeUserDetails currentUser) {
        if (currentUser.getRole() != Role.ROLE_ADMIN && !employeeId.equals(currentUser.getId())) {
            throw new AccessDeniedException("You do not have permission to view another employee's leave balances");
        }

        int targetYear = year != null ? year : LocalDate.now().getYear();
        Employee employee = employeeRepository.findById(employeeId)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "id", employeeId));

        List<LeavePolicy> policies = leavePolicyRepository.findAll();
        for (LeavePolicy policy : policies) {
            getOrCreateBalance(employee, policy.getLeaveType(), targetYear, policy);
        }

        List<LeaveBalanceDto> balances = leaveBalanceRepository
                .findByEmployeeIdAndLeaveYearOrderByLeaveTypeAsc(employee.getId(), targetYear)
                .stream()
                .map(leaveMapper::toBalanceDto)
                .toList();

        return LeaveBalanceSummaryDto.builder()
                .employeeId(employee.getId())
                .employeeCode(employee.getEmployeeCode())
                .employeeName(employee.getName())
                .leaveYear(targetYear)
                .balances(balances)
                .build();
    }

    public int initializeBalancesForYear(Integer year) {
        int targetYear = year != null ? year : LocalDate.now().getYear();
        List<LeavePolicy> policies = leavePolicyRepository.findAll();
        List<Employee> employees = employeeRepository.findAll();
        int created = 0;

        for (Employee employee : employees) {
            if (!employee.isEnabled() || employee.getEmploymentStatus() == EmploymentStatus.TERMINATED) {
                continue;
            }
            for (LeavePolicy policy : policies) {
                if (leaveBalanceRepository.findByEmployeeIdAndLeaveTypeAndLeaveYear(
                        employee.getId(), policy.getLeaveType(), targetYear).isEmpty()) {
                    createBalanceWithCarryForward(employee, policy, targetYear);
                    created++;
                }
            }
        }
        return created;
    }

    public LeaveRequestDto apply(ApplyLeaveRequest request, EmployeeUserDetails currentUser) {
        Long requestedEmployeeId = request.getEmployeeId();
        final Long targetEmployeeId;
        if (requestedEmployeeId == null) {
            if (currentUser.isAdmin()) {
                throw new IllegalArgumentException("employeeId is required when applying for leave as an admin");
            }
            targetEmployeeId = currentUser.getId();
        } else {
            if (!currentUser.isAdmin() && !requestedEmployeeId.equals(currentUser.getId())) {
                throw new AccessDeniedException("You do not have permission to apply leave for another employee");
            }
            targetEmployeeId = requestedEmployeeId;
        }

        Employee employee = employeeRepository.findByIdWithDetails(targetEmployeeId)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "id", targetEmployeeId));

        if (!employee.isEnabled() || employee.getEmploymentStatus() == EmploymentStatus.TERMINATED) {
            throw new IllegalStateException("Terminated or disabled employees cannot apply for leave");
        }

        LocalDate startDate = request.getStartDate();
        LocalDate endDate = request.getEndDate();
        if (endDate.isBefore(startDate)) {
            throw new IllegalArgumentException("End date must not be before start date");
        }
        if (request.isHalfDay() && !startDate.equals(endDate)) {
            throw new IllegalArgumentException("Half-day leave must start and end on the same date");
        }
        if (startDate.getYear() != endDate.getYear()) {
            throw new IllegalArgumentException("Leave requests cannot span across calendar years");
        }

        List<LocalDate> workingDates = getWorkingDates(startDate, endDate);
        if (workingDates.isEmpty()) {
            throw new IllegalArgumentException("Leave request contains no working days (only weekends or holidays)");
        }

        BigDecimal totalDays = request.isHalfDay()
                ? BigDecimal.valueOf(0.50).setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.valueOf(workingDates.size()).setScale(2, RoundingMode.HALF_UP);

        if (leaveRequestRepository.existsOverlappingRequest(
                employee.getId(), startDate, endDate, List.of(LeaveStatus.PENDING, LeaveStatus.APPROVED))) {
            throw new IllegalStateException("Leave request overlaps with an existing pending or approved leave");
        }

        LeavePolicy policy = leavePolicyRepository.findByLeaveType(request.getLeaveType())
                .orElseThrow(() -> new ResourceNotFoundException("LeavePolicy", "leaveType", request.getLeaveType()));

        int leaveYear = startDate.getYear();
        LeaveBalance balance = getOrCreateBalance(employee, request.getLeaveType(), leaveYear, policy);

        if (request.getLeaveType() != LeaveType.UNPAID && balance.getRemainingDays().compareTo(totalDays) < 0) {
            throw new IllegalStateException("Insufficient " + request.getLeaveType()
                    + " leave balance: available=" + balance.getRemainingDays() + ", requested=" + totalDays);
        }

        LeaveStatus initialStatus = policy.isRequiresApproval() ? LeaveStatus.PENDING : LeaveStatus.APPROVED;
        if (initialStatus == LeaveStatus.PENDING) {
            balance.setPendingDays(balance.getPendingDays().add(totalDays));
        } else {
            balance.setUsedDays(balance.getUsedDays().add(totalDays));
        }
        leaveBalanceRepository.save(balance);

        LeaveRequest leaveRequest = LeaveRequest.builder()
                .employee(employee)
                .leaveType(request.getLeaveType())
                .startDate(startDate)
                .endDate(endDate)
                .halfDay(request.isHalfDay())
                .totalDays(totalDays)
                .reason(trimToNull(request.getReason()))
                .status(initialStatus)
                .decidedAt(initialStatus == LeaveStatus.APPROVED ? Instant.now() : null)
                .createdAt(Instant.now())
                .build();

        LeaveRequest saved = leaveRequestRepository.save(leaveRequest);
        if (initialStatus == LeaveStatus.APPROVED) {
            syncApprovedLeaveToAttendance(saved, workingDates);
            publishDecisionEvent(saved, "System");
        }
        return leaveMapper.toRequestDto(saved);
    }

    public LeaveRequestDto approve(Long id, LeaveDecisionRequest request, EmployeeUserDetails currentUser) {
        LeaveRequest leaveRequest = leaveRequestRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new ResourceNotFoundException("LeaveRequest", "id", id));

        checkCanApproveOrReject(leaveRequest, currentUser);

        if (leaveRequest.getStatus() != LeaveStatus.PENDING) {
            throw new IllegalStateException("Only pending leave requests can be approved");
        }

        LeaveBalance balance = leaveBalanceRepository.findByEmployeeIdAndLeaveTypeAndLeaveYear(
                        leaveRequest.getEmployee().getId(),
                        leaveRequest.getLeaveType(),
                        leaveRequest.getStartDate().getYear())
                .orElseThrow(() -> new ResourceNotFoundException("LeaveBalance", "employeeId", leaveRequest.getEmployee().getId()));

        BigDecimal newPending = balance.getPendingDays().subtract(leaveRequest.getTotalDays()).max(BigDecimal.ZERO);
        balance.setPendingDays(newPending);
        balance.setUsedDays(balance.getUsedDays().add(leaveRequest.getTotalDays()));
        leaveBalanceRepository.save(balance);

        String approverName;
        if (currentUser.isAdmin()) {
            Admin approverAdmin = adminRepository.findById(currentUser.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Admin", "id", currentUser.getId()));
            leaveRequest.setApprover(null);
            leaveRequest.setApproverAdmin(approverAdmin);
            approverName = approverAdmin.getName();
        } else {
            Employee approver = employeeRepository.findById(currentUser.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Employee", "id", currentUser.getId()));
            leaveRequest.setApproverAdmin(null);
            leaveRequest.setApprover(approver);
            approverName = approver.getName();
        }

        leaveRequest.setStatus(LeaveStatus.APPROVED);
        leaveRequest.setDecisionNotes(request != null ? trimToNull(request.getDecisionNotes()) : null);
        leaveRequest.setDecidedAt(Instant.now());

        LeaveRequest saved = leaveRequestRepository.save(leaveRequest);
        syncApprovedLeaveToAttendance(saved, getWorkingDates(saved.getStartDate(), saved.getEndDate()));
        publishDecisionEvent(saved, approverName);
        return leaveMapper.toRequestDto(saved);
    }

    public LeaveRequestDto reject(Long id, LeaveDecisionRequest request, EmployeeUserDetails currentUser) {
        LeaveRequest leaveRequest = leaveRequestRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new ResourceNotFoundException("LeaveRequest", "id", id));

        checkCanApproveOrReject(leaveRequest, currentUser);

        if (leaveRequest.getStatus() != LeaveStatus.PENDING) {
            throw new IllegalStateException("Only pending leave requests can be rejected");
        }

        LeaveBalance balance = leaveBalanceRepository.findByEmployeeIdAndLeaveTypeAndLeaveYear(
                        leaveRequest.getEmployee().getId(),
                        leaveRequest.getLeaveType(),
                        leaveRequest.getStartDate().getYear())
                .orElseThrow(() -> new ResourceNotFoundException("LeaveBalance", "employeeId", leaveRequest.getEmployee().getId()));

        BigDecimal newPending = balance.getPendingDays().subtract(leaveRequest.getTotalDays()).max(BigDecimal.ZERO);
        balance.setPendingDays(newPending);
        leaveBalanceRepository.save(balance);

        String approverName;
        if (currentUser.isAdmin()) {
            Admin approverAdmin = adminRepository.findById(currentUser.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Admin", "id", currentUser.getId()));
            leaveRequest.setApprover(null);
            leaveRequest.setApproverAdmin(approverAdmin);
            approverName = approverAdmin.getName();
        } else {
            Employee approver = employeeRepository.findById(currentUser.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Employee", "id", currentUser.getId()));
            leaveRequest.setApproverAdmin(null);
            leaveRequest.setApprover(approver);
            approverName = approver.getName();
        }

        leaveRequest.setStatus(LeaveStatus.REJECTED);
        leaveRequest.setDecisionNotes(request != null ? trimToNull(request.getDecisionNotes()) : null);
        leaveRequest.setDecidedAt(Instant.now());

        LeaveRequest saved = leaveRequestRepository.save(leaveRequest);
        publishDecisionEvent(saved, approverName);
        return leaveMapper.toRequestDto(saved);
    }

    public LeaveRequestDto cancel(Long id, EmployeeUserDetails currentUser) {
        LeaveRequest leaveRequest = leaveRequestRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new ResourceNotFoundException("LeaveRequest", "id", id));

        boolean isOwner = !currentUser.isAdmin() && leaveRequest.getEmployee().getId().equals(currentUser.getId());
        if (!isOwner && !currentUser.isAdmin()) {
            throw new AccessDeniedException("You do not have permission to cancel this leave request");
        }

        LeaveStatus currentStatus = leaveRequest.getStatus();
        if (currentStatus != LeaveStatus.PENDING && currentStatus != LeaveStatus.APPROVED) {
            throw new IllegalStateException("Only pending or approved leave requests can be cancelled");
        }
        if (currentStatus == LeaveStatus.APPROVED && leaveRequest.getStartDate().isBefore(LocalDate.now())) {
            throw new IllegalStateException("Cannot cancel an approved leave that has already started");
        }

        LeaveBalance balance = leaveBalanceRepository.findByEmployeeIdAndLeaveTypeAndLeaveYear(
                        leaveRequest.getEmployee().getId(),
                        leaveRequest.getLeaveType(),
                        leaveRequest.getStartDate().getYear())
                .orElseThrow(() -> new ResourceNotFoundException("LeaveBalance", "employeeId", leaveRequest.getEmployee().getId()));

        if (currentStatus == LeaveStatus.PENDING) {
            balance.setPendingDays(balance.getPendingDays().subtract(leaveRequest.getTotalDays()).max(BigDecimal.ZERO));
        } else {
            balance.setUsedDays(balance.getUsedDays().subtract(leaveRequest.getTotalDays()).max(BigDecimal.ZERO));
            removeSyncedLeaveAttendance(leaveRequest);
        }
        leaveBalanceRepository.save(balance);

        leaveRequest.setStatus(LeaveStatus.CANCELLED);
        return leaveMapper.toRequestDto(leaveRequestRepository.save(leaveRequest));
    }

    @Transactional(readOnly = true)
    public Page<LeaveRequestDto> getMyRequests(Pageable pageable, EmployeeUserDetails currentUser) {
        return leaveRequestRepository.findByEmployeeIdWithDetails(currentUser.getId(), pageable)
                .map(leaveMapper::toRequestDto);
    }

    @Transactional(readOnly = true)
    public Page<LeaveRequestDto> getAll(
            Long employeeId,
            Long departmentId,
            LeaveStatus status,
            LeaveType leaveType,
            LocalDate from,
            LocalDate to,
            Pageable pageable,
            EmployeeUserDetails currentUser) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("'from' date must not be after 'to' date");
        }

        Long viewerScopeEmployeeId = currentUser.getRole() == Role.ROLE_ADMIN ? null : currentUser.getId();
        return leaveRequestRepository.findAll(
                        LeaveRequestSpecifications.withFilters(
                                employeeId, departmentId, status, leaveType, from, to, viewerScopeEmployeeId),
                        pageable)
                .map(leaveMapper::toRequestDto);
    }

    private void publishDecisionEvent(LeaveRequest leaveRequest, String approverName) {
        Employee emp = leaveRequest.getEmployee();
        eventPublisher.publishEvent(LeaveDecisionEvent.builder()
                .leaveRequestId(leaveRequest.getId())
                .employeeId(emp.getId())
                .employeeName(emp.getName())
                .employeeEmail(emp.getEmail())
                .leaveType(leaveRequest.getLeaveType())
                .startDate(leaveRequest.getStartDate())
                .endDate(leaveRequest.getEndDate())
                .totalDays(leaveRequest.getTotalDays())
                .status(leaveRequest.getStatus())
                .approverName(approverName)
                .decisionNotes(leaveRequest.getDecisionNotes())
                .build());
    }

    private LeaveBalance getOrCreateBalance(Employee employee, LeaveType leaveType, int year, LeavePolicy policy) {
        return leaveBalanceRepository.findByEmployeeIdAndLeaveTypeAndLeaveYear(employee.getId(), leaveType, year)
                .orElseGet(() -> createBalanceWithCarryForward(employee, policy, year));
    }

    private LeaveBalance createBalanceWithCarryForward(Employee employee, LeavePolicy policy, int year) {
        BigDecimal carryForward = BigDecimal.ZERO;
        if (policy.getCarryForwardMax().compareTo(BigDecimal.ZERO) > 0) {
            Optional<LeaveBalance> previous = leaveBalanceRepository.findByEmployeeIdAndLeaveTypeAndLeaveYear(
                    employee.getId(), policy.getLeaveType(), year - 1);
            if (previous.isPresent()) {
                BigDecimal unused = previous.get().getRemainingDays().max(BigDecimal.ZERO);
                carryForward = unused.min(policy.getCarryForwardMax());
            }
        }

        LeaveBalance created = LeaveBalance.builder()
                .employee(employee)
                .leaveType(policy.getLeaveType())
                .leaveYear(year)
                .allocatedDays(policy.getAnnualAllowance().add(carryForward).setScale(2, RoundingMode.HALF_UP))
                .usedDays(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP))
                .pendingDays(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP))
                .build();
        return leaveBalanceRepository.save(created);
    }

    private List<LocalDate> getWorkingDates(LocalDate startDate, LocalDate endDate) {
        Set<LocalDate> holidays = holidayRepository.findByHolidayDateBetween(startDate, endDate).stream()
                .map(Holiday::getHolidayDate)
                .collect(Collectors.toSet());

        List<LocalDate> workingDates = new ArrayList<>();
        for (LocalDate d = startDate; !d.isAfter(endDate); d = d.plusDays(1)) {
            DayOfWeek dow = d.getDayOfWeek();
            if (dow != DayOfWeek.SATURDAY && dow != DayOfWeek.SUNDAY && !holidays.contains(d)) {
                workingDates.add(d);
            }
        }
        return workingDates;
    }

    private void syncApprovedLeaveToAttendance(LeaveRequest leaveRequest, List<LocalDate> workingDates) {
        String note = "Approved " + leaveRequest.getLeaveType()
                + (leaveRequest.isHalfDay() ? " (Half Day)" : "");

        for (LocalDate date : workingDates) {
            Optional<Attendance> existingOpt = attendanceRepository.findByEmployeeIdAndDate(
                    leaveRequest.getEmployee().getId(), date);
            if (existingOpt.isEmpty()) {
                attendanceRepository.save(Attendance.builder()
                        .employee(leaveRequest.getEmployee())
                        .date(date)
                        .status(AttendanceStatus.ON_LEAVE)
                        .notes(note)
                        .markedBy(LEAVE_ATTENDANCE_MARKER)
                        .build());
            } else {
                Attendance existing = existingOpt.get();
                if (existing.getStatus() == AttendanceStatus.ABSENT || !leaveRequest.isHalfDay()) {
                    existing.setStatus(AttendanceStatus.ON_LEAVE);
                    existing.setNotes(note);
                    existing.setMarkedBy(LEAVE_ATTENDANCE_MARKER);
                    attendanceRepository.save(existing);
                }
            }
        }
    }

    private void removeSyncedLeaveAttendance(LeaveRequest leaveRequest) {
        List<Attendance> leaveAttendances = attendanceRepository.findByEmployeeIdAndDateBetweenAndStatus(
                leaveRequest.getEmployee().getId(),
                leaveRequest.getStartDate(),
                leaveRequest.getEndDate(),
                AttendanceStatus.ON_LEAVE);

        List<Attendance> toDelete = leaveAttendances.stream()
                .filter(a -> LEAVE_ATTENDANCE_MARKER.equals(a.getMarkedBy()))
                .toList();

        if (!toDelete.isEmpty()) {
            attendanceRepository.deleteAll(toDelete);
        }
    }

    private void checkCanApproveOrReject(LeaveRequest leaveRequest, EmployeeUserDetails currentUser) {
        if (currentUser.isAdmin()) {
            return;
        }

        Employee applicant = leaveRequest.getEmployee();
        if (applicant.getId().equals(currentUser.getId())) {
            throw new AccessDeniedException("You cannot approve or reject your own leave request");
        }

        boolean isReportingManager = applicant.getManager() != null
                && applicant.getManager().getId().equals(currentUser.getId());
        boolean isDepartmentManager = applicant.getDepartment() != null
                && applicant.getDepartment().getManager() != null
                && applicant.getDepartment().getManager().getId().equals(currentUser.getId());

        if (!isReportingManager && !isDepartmentManager) {
            throw new AccessDeniedException("You are not authorized to approve or reject this leave request");
        }
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
