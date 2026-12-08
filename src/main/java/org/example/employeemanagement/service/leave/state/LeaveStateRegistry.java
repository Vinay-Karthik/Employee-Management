package org.example.employeemanagement.service.leave.state;

import org.example.employeemanagement.entity.LeaveStatus;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Registry/Factory resolving the {@link LeaveRequestState} handler for a {@link LeaveStatus}.
 */
@Component
public class LeaveStateRegistry {

    private final Map<LeaveStatus, LeaveRequestState> states = new EnumMap<>(LeaveStatus.class);

    public LeaveStateRegistry(List<LeaveRequestState> stateHandlers) {
        for (LeaveRequestState state : stateHandlers) {
            states.put(state.getStatus(), state);
        }
        for (LeaveStatus status : LeaveStatus.values()) {
            if (!states.containsKey(status)) {
                throw new IllegalStateException("Missing LeaveRequestState handler for status: " + status);
            }
        }
    }

    public LeaveRequestState getState(LeaveStatus status) {
        LeaveRequestState state = states.get(status);
        if (state == null) {
            throw new IllegalStateException("Unsupported leave status: " + status);
        }
        return state;
    }
}
