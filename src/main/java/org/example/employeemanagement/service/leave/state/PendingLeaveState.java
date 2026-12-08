package org.example.employeemanagement.service.leave.state;

import org.example.employeemanagement.entity.Admin;
import org.example.employeemanagement.entity.LeaveRequest;
import org.example.employeemanagement.entity.LeaveStatus;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
public class PendingLeaveState implements LeaveRequestState {

    @Override
    public LeaveStatus getStatus() {
        return LeaveStatus.PENDING;
    }

    @Override
    public LeaveRequest approve(
            LeaveRequest leaveRequest,
            Long approverAdminId,
            String decisionNotes,
            LeaveTransitionSupport support) {
        support.movePendingToUsed(leaveRequest);
        Admin approverAdmin = support.requireAdmin(approverAdminId);

        leaveRequest.setApprover(null);
        leaveRequest.setApproverAdmin(approverAdmin);
        leaveRequest.setStatus(LeaveStatus.APPROVED);
        leaveRequest.setDecisionNotes(decisionNotes);
        leaveRequest.setDecidedAt(Instant.now());

        LeaveRequest saved = support.save(leaveRequest);
        support.syncApprovedAttendance(saved, null);
        support.publishDecisionEvent(saved, approverAdmin.getName());
        return saved;
    }

    @Override
    public LeaveRequest reject(
            LeaveRequest leaveRequest,
            Long approverAdminId,
            String decisionNotes,
            LeaveTransitionSupport support) {
        support.releasePending(leaveRequest);
        Admin approverAdmin = support.requireAdmin(approverAdminId);

        leaveRequest.setApprover(null);
        leaveRequest.setApproverAdmin(approverAdmin);
        leaveRequest.setStatus(LeaveStatus.REJECTED);
        leaveRequest.setDecisionNotes(decisionNotes);
        leaveRequest.setDecidedAt(Instant.now());

        LeaveRequest saved = support.save(leaveRequest);
        support.publishDecisionEvent(saved, approverAdmin.getName());
        return saved;
    }

    @Override
    public LeaveRequest cancel(LeaveRequest leaveRequest, LeaveTransitionSupport support) {
        support.releasePending(leaveRequest);
        leaveRequest.setStatus(LeaveStatus.CANCELLED);
        return support.save(leaveRequest);
    }
}
