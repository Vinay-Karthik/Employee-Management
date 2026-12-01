package org.example.employeemanagement.event;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@Slf4j
public class EmployeeCreatedEventListener {

   //@EventListener
   @Async
   @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
   public void handleEmployeeCreated(EmployeeCreatedEvent event) {
      log.info("Employee created successfully. ID: {}, Username: {}",
              event.getEmployeeId(),
              event.getUsername());
   }
}


// indirectly we are using observer pattern here