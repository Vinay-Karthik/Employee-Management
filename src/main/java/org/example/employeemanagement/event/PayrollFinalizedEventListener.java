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
public class PayrollFinalizedEventListener {

    private final EmailNotificationService emailNotificationService;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handlePayrollFinalized(PayrollFinalizedEvent event) {
        log.info("Payroll run {} ({}-{}) finalized; notifying {} employee(s)",
                event.getPayrollRunId(), event.getYear(), event.getMonth(), event.getItems().size());

        String period = String.format("%d-%02d", event.getYear(), event.getMonth());
        for (PayrollFinalizedEvent.PayslipNotificationItem item : event.getItems()) {
            String subject = "Payslip Available for " + period;
            String body = """
                    Hello %s,

                    Your payslip for %s has been finalized and is now available.

                    Gross Pay: %s
                    Total Deductions: %s
                    Net Pay: %s

                    Best regards,
                    HR & Payroll Team
                    """.formatted(
                    item.getEmployeeName(),
                    period,
                    item.getGrossPay(),
                    item.getTotalDeductions(),
                    item.getNetPay());

            emailNotificationService.sendEmail(item.getEmployeeEmail(), subject, body);
        }
    }
}
