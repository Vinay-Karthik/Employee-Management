package org.example.employeemanagement.event;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@Slf4j
public class EmployeeCreatedEventListener {

   //@EventListener
   @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
   public void handleEmployeeCreated(EmployeeCreatedEvent event) {
      log.info("Employee created successfully. ID: {}, Username: {}",
              event.employeeId(),
              event.username());
   }
}