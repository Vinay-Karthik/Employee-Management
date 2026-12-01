package org.example.employeemanagement.event;

public record EmployeeCreatedEvent(
        Long employeeId,
        String username
) {
}
