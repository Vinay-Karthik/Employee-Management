package org.example.employeemanagement.service.leave.state;

import org.example.employeemanagement.entity.Admin;
import org.example.employeemanagement.entity.LeaveRequest;

import java.time.LocalDate;
import java.util.List;

/**
 * Collaborator interface isolating persistence, balance updates, attendance sync, and event publication
 * from {@link LeaveRequestState} transition rules.
 */
public interface LeaveTransitionSupport {

    void movePendingToUsed(LeaveRequest leaveRequest);

    void releasePending(LeaveRequest leaveRequest);

    void releaseUsed(LeaveRequest leaveRequest);

    Admin requireAdmin(Long adminId);

    LeaveRequest save(LeaveRequest leaveRequest);

    void syncApprovedAttendance(LeaveRequest leaveRequest, List<LocalDate> workingDates);

    void removeSyncedAttendance(LeaveRequest leaveRequest);

    void publishDecisionEvent(LeaveRequest leaveRequest, String approverName);
}
