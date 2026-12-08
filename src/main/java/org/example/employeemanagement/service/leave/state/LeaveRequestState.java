package org.example.employeemanagement.service.leave.state;

import org.example.employeemanagement.entity.LeaveRequest;
import org.example.employeemanagement.entity.LeaveStatus;

/**
 * State pattern contract governing allowed lifecycle transitions for a {@link LeaveRequest}.
 */
public interface LeaveRequestState {

    LeaveStatus getStatus();

    LeaveRequest approve(LeaveRequest leaveRequest, Long approverAdminId, String decisionNotes, LeaveTransitionSupport support);

    LeaveRequest reject(LeaveRequest leaveRequest, Long approverAdminId, String decisionNotes, LeaveTransitionSupport support);

    LeaveRequest cancel(LeaveRequest leaveRequest, LeaveTransitionSupport support);
}
