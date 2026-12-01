package org.example.employeemanagement.event;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class EmployeeCreatedEvent{
   private Long employeeId;
   private String username;
}