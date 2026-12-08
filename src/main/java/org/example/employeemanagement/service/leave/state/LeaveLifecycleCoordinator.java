package org.example.employeemanagement.service.leave.state;

import lombok.RequiredArgsConstructor;
import org.example.employeemanagement.entity.*;
import org.example.employeemanagement.event.LeaveDecisionEvent;
import org.example.employeemanagement.exception.ResourceNotFoundException;
import org.example.employeemanagement.repository.AdminRepository;
import org.example.employeemanagement.repository.AttendanceRepository;
import org.example.employeemanagement.repository.LeaveBalanceRepository;
import org.example.employeemanagement.repository.LeaveRequestRepository;
import org.example.employeemanagement.service.calendar.WorkCalendarService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class LeaveLifecycleCoordinator implements LeaveTransitionSupport {

    private static final String LEAVE_ATTENDANCE_MARKER = "LEAVE_SYSTEM";

    private final LeaveBalanceRepository leaveBalanceRepository;
    private final AdminRepository adminRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final AttendanceRepository attendanceRepository;
    private final WorkCalendarService workCalendarService;
    private final ApplicationEventPublisher eventPublisher;

    @Override
    public void movePendingToUsed(LeaveRequest leaveRequest) {
        LeaveBalance balance = requireBalance(leaveRequest);
        BigDecimal newPending = balance.getPendingDays().subtract(leaveRequest.getTotalDays()).max(BigDecimal.ZERO);
        balance.setPendingDays(newPending);
        balance.setUsedDays(balance.getUsedDays().add(leaveRequest.getTotalDays()));
        leaveBalanceRepository.save(balance);
    }

    @Override
    public void releasePending(LeaveRequest leaveRequest) {
        LeaveBalance balance = requireBalance(leaveRequest);
        BigDecimal newPending = balance.getPendingDays().subtract(leaveRequest.getTotalDays()).max(BigDecimal.ZERO);
        balance.setPendingDays(newPending);
        leaveBalanceRepository.save(balance);
    }

    @Override
    public void releaseUsed(LeaveRequest leaveRequest) {
        LeaveBalance balance = requireBalance(leaveRequest);
        BigDecimal newUsed = balance.getUsedDays().subtract(leaveRequest.getTotalDays()).max(BigDecimal.ZERO);
        balance.setUsedDays(newUsed);
        leaveBalanceRepository.save(balance);
    }

    @Override
    public Admin requireAdmin(Long adminId) {
        return adminRepository.findById(adminId)
                .orElseThrow(() -> new ResourceNotFoundException("Admin", "id", adminId));
    }

    @Override
    public LeaveRequest save(LeaveRequest leaveRequest) {
        return leaveRequestRepository.save(leaveRequest);
    }

    @Override
    public void syncApprovedAttendance(LeaveRequest leaveRequest, List<LocalDate> workingDates) {
        List<LocalDate> datesToSync = workingDates != null
                ? workingDates
                : workCalendarService.getWorkingDates(leaveRequest.getStartDate(), leaveRequest.getEndDate());

        String note = "Approved " + leaveRequest.getLeaveType();
        if (leaveRequest.isHalfDay()) {
            note = note + " (Half Day)";
        }

        for (LocalDate date : datesToSync) {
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

    @Override
    public void removeSyncedAttendance(LeaveRequest leaveRequest) {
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

    @Override
    public void publishDecisionEvent(LeaveRequest leaveRequest, String approverName) {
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

    private LeaveBalance requireBalance(LeaveRequest leaveRequest) {
        return leaveBalanceRepository.findByEmployeeIdAndLeaveTypeAndLeaveYear(
                        leaveRequest.getEmployee().getId(),
                        leaveRequest.getLeaveType(),
                        leaveRequest.getStartDate().getYear())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "LeaveBalance", "employeeId", leaveRequest.getEmployee().getId()));
    }
}
