package org.example.employeemanagement.service.leave.state;

import org.example.employeemanagement.entity.LeaveStatus;
import org.springframework.stereotype.Component;

@Component
public class CancelledLeaveState extends TerminalLeaveState {

    @Override
    public LeaveStatus getStatus() {
        return LeaveStatus.CANCELLED;
    }
}
