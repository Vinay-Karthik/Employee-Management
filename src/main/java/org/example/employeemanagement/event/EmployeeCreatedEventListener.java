package org.example.employeemanagement.event;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.employeemanagement.service.EmailNotificationService;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@Slf4j
@RequiredArgsConstructor
public class EmployeeCreatedEventListener {

    private final EmailNotificationService emailNotificationService;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleEmployeeCreated(EmployeeCreatedEvent event) {
        log.info("Employee created successfully. ID: {}, Username: {}",
                event.getEmployeeId(),
                event.getUsername());

        String recipientName = event.getName() != null ? event.getName() : event.getUsername();
        String subject = "Welcome to Employee Management";
        String body = """
                Hello %s,

                Your employee account (username: %s) has been created.

                Best regards,
                HR & Payroll Team
                """.formatted(recipientName, event.getUsername());

        emailNotificationService.sendEmail(event.getEmail(), subject, body);
    }
}
