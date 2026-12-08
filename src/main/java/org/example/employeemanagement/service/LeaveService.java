package org.example.employeemanagement.service;

import lombok.RequiredArgsConstructor;
import org.example.employeemanagement.dto.*;
import org.example.employeemanagement.entity.*;
import org.example.employeemanagement.exception.ResourceNotFoundException;
import org.example.employeemanagement.mapper.LeaveMapper;
import org.example.employeemanagement.repository.EmployeeRepository;
import org.example.employeemanagement.repository.LeaveBalanceRepository;
import org.example.employeemanagement.repository.LeavePolicyRepository;
import org.example.employeemanagement.repository.LeaveRequestRepository;
import org.example.employeemanagement.security.AccessPolicy;
import org.example.employeemanagement.security.EmployeeUserDetails;
import org.example.employeemanagement.service.calendar.WorkCalendarService;
import org.example.employeemanagement.service.leave.state.LeaveLifecycleCoordinator;
import org.example.employeemanagement.service.leave.state.LeaveRequestState;
import org.example.employeemanagement.service.leave.state.LeaveStateRegistry;
import org.example.employeemanagement.util.StringNormalizer;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Service
@Transactional
@RequiredArgsConstructor
public class LeaveService {

    private final LeavePolicyRepository leavePolicyRepository;
    private final LeaveBalanceRepository leaveBalanceRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final EmployeeRepository employeeRepository;
    private final WorkCalendarService workCalendarService;
    private final LeaveStateRegistry leaveStateRegistry;
    private final LeaveLifecycleCoordinator lifecycleCoordinator;
    private final AccessPolicy accessPolicy;
    private final LeaveMapper leaveMapper;

    @Transactional(readOnly = true)
    @Cacheable("leavePolicies")
    public List<LeavePolicyDto> getAllPolicies() {
        return leavePolicyRepository.findAll().stream()
                .map(leaveMapper::toPolicyDto)
                .toList();
    }

    @CacheEvict(cacheNames = "leavePolicies", allEntries = true)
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
        accessPolicy.requireAdminOrSelf(
                employeeId,
                currentUser,
                "You do not have permission to view another employee's leave balances");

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
        Long targetEmployeeId = resolveApplicantEmployeeId(request, currentUser);

        Employee employee = employeeRepository.findByIdWithDetails(targetEmployeeId)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "id", targetEmployeeId));

        if (!employee.isEnabled() || employee.getEmploymentStatus() == EmploymentStatus.TERMINATED) {
            throw new IllegalStateException("Terminated or disabled employees cannot apply for leave");
        }

        LocalDate startDate = request.getStartDate();
        LocalDate endDate = request.getEndDate();
        validateLeaveDateRange(startDate, endDate, request.isHalfDay());

        List<LocalDate> workingDates = workCalendarService.getWorkingDates(startDate, endDate);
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

        LeaveBalance balance = getOrCreateBalance(employee, request.getLeaveType(), startDate.getYear(), policy);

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
                .reason(StringNormalizer.trimToNull(request.getReason()))
                .status(initialStatus)
                .decidedAt(initialStatus == LeaveStatus.APPROVED ? Instant.now() : null)
                .build();

        LeaveRequest saved = leaveRequestRepository.save(leaveRequest);
        if (initialStatus == LeaveStatus.APPROVED) {
            lifecycleCoordinator.syncApprovedAttendance(saved, workingDates);
            lifecycleCoordinator.publishDecisionEvent(saved, "System");
        }
        return leaveMapper.toRequestDto(saved);
    }

    public LeaveRequestDto approve(Long id, LeaveDecisionRequest request, EmployeeUserDetails currentUser) {
        accessPolicy.requireAdmin(currentUser, "Only admins can approve or reject leave requests");
        LeaveRequest leaveRequest = leaveRequestRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new ResourceNotFoundException("LeaveRequest", "id", id));

        LeaveRequestState state = leaveStateRegistry.getState(leaveRequest.getStatus());
        String decisionNotes = request != null ? StringNormalizer.trimToNull(request.getDecisionNotes()) : null;
        LeaveRequest saved = state.approve(leaveRequest, currentUser.getId(), decisionNotes, lifecycleCoordinator);
        return leaveMapper.toRequestDto(saved);
    }

    public LeaveRequestDto reject(Long id, LeaveDecisionRequest request, EmployeeUserDetails currentUser) {
        accessPolicy.requireAdmin(currentUser, "Only admins can approve or reject leave requests");
        LeaveRequest leaveRequest = leaveRequestRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new ResourceNotFoundException("LeaveRequest", "id", id));

        LeaveRequestState state = leaveStateRegistry.getState(leaveRequest.getStatus());
        String decisionNotes = request != null ? StringNormalizer.trimToNull(request.getDecisionNotes()) : null;
        LeaveRequest saved = state.reject(leaveRequest, currentUser.getId(), decisionNotes, lifecycleCoordinator);
        return leaveMapper.toRequestDto(saved);
    }

    public LeaveRequestDto cancel(Long id, EmployeeUserDetails currentUser) {
        LeaveRequest leaveRequest = leaveRequestRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new ResourceNotFoundException("LeaveRequest", "id", id));

        accessPolicy.requireAdminOrSelf(
                leaveRequest.getEmployee().getId(),
                currentUser,
                "You do not have permission to cancel this leave request");

        LeaveRequestState state = leaveStateRegistry.getState(leaveRequest.getStatus());
        LeaveRequest saved = state.cancel(leaveRequest, lifecycleCoordinator);
        return leaveMapper.toRequestDto(saved);
    }

    @Transactional(readOnly = true)
    public Page<LeaveRequestDto> getMyRequests(Pageable pageable, EmployeeUserDetails currentUser) {
        return leaveRequestRepository.findByEmployeeIdWithDetails(currentUser.getId(), pageable)
                .map(leaveMapper::toRequestDto);
    }

    @Transactional(readOnly = true)
    public Page<LeaveRequestDto> getAll(Pageable pageable, EmployeeUserDetails currentUser) {
        if (currentUser.getRole() == Role.ROLE_ADMIN) {
            return leaveRequestRepository.findAllWithDetails(pageable)
                    .map(leaveMapper::toRequestDto);
        }
        return leaveRequestRepository.findByEmployeeIdWithDetails(currentUser.getId(), pageable)
                .map(leaveMapper::toRequestDto);
    }

    private Long resolveApplicantEmployeeId(ApplyLeaveRequest request, EmployeeUserDetails currentUser) {
        Long requestedEmployeeId = request.getEmployeeId();
        if (requestedEmployeeId == null) {
            if (currentUser.isAdmin()) {
                throw new IllegalArgumentException("employeeId is required when applying for leave as an admin");
            }
            return currentUser.getId();
        }
        accessPolicy.requireAdminOrSelf(
                requestedEmployeeId,
                currentUser,
                "You do not have permission to apply leave for another employee");
        return requestedEmployeeId;
    }

    private void validateLeaveDateRange(LocalDate startDate, LocalDate endDate, boolean halfDay) {
        if (endDate.isBefore(startDate)) {
            throw new IllegalArgumentException("End date must not be before start date");
        }
        if (halfDay && !startDate.equals(endDate)) {
            throw new IllegalArgumentException("Half-day leave must start and end on the same date");
        }
        if (startDate.getYear() != endDate.getYear()) {
            throw new IllegalArgumentException("Leave requests cannot span across calendar years");
        }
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
}
