package org.example.employeemanagement.service.leave.state;

import org.example.employeemanagement.entity.LeaveRequest;
import org.example.employeemanagement.entity.LeaveStatus;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

@Component
public class ApprovedLeaveState implements LeaveRequestState {

    @Override
    public LeaveStatus getStatus() {
        return LeaveStatus.APPROVED;
    }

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
        if (leaveRequest.getStartDate().isBefore(LocalDate.now())) {
            throw new IllegalStateException("Cannot cancel an approved leave that has already started");
        }
        support.releaseUsed(leaveRequest);
        support.removeSyncedAttendance(leaveRequest);
        leaveRequest.setStatus(LeaveStatus.CANCELLED);
        return support.save(leaveRequest);
    }
}
