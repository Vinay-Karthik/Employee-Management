package org.example.employeemanagement.event;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class EmployeeCreatedEventListener {

   @EventListener
   public void handleEmployeeCreated(EmployeeCreatedEvent event) {
      log.info("Employee created successfully. ID: {}, Username: {}",
              event.employeeId(),
              event.username());
   }
}