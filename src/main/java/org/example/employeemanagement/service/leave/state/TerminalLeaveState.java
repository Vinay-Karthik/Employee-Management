package org.example.employeemanagement.service.leave.state;

import org.example.employeemanagement.entity.LeaveRequest;
import org.example.employeemanagement.entity.LeaveStatus;

/**
 * Base state for terminal leave statuses ({@link LeaveStatus#REJECTED} and {@link LeaveStatus#CANCELLED}).
 */
public abstract class TerminalLeaveState implements LeaveRequestState {

    @Override
    public LeaveRequest approve(
            LeaveRequest leaveRequest,
            Long approverAdminId,
            String decisionNotes,
            LeaveTransitionSupport support) {
        throw new IllegalStateException("Only pending leave requests can be approved");
    }

    @Override
    public LeaveRequest reject(
            LeaveRequest leaveRequest,
            Long approverAdminId,
            String decisionNotes,
            LeaveTransitionSupport support) {
        throw new IllegalStateException("Only pending leave requests can be rejected");
    }

    @Override
    public LeaveRequest cancel(LeaveRequest leaveRequest, LeaveTransitionSupport support) {
        throw new IllegalStateException("Only pending or approved leave requests can be cancelled");
    }
}
