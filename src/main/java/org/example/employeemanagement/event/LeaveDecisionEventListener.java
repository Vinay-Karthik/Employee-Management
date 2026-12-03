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
public class LeaveDecisionEventListener {

    private final EmailNotificationService emailNotificationService;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleLeaveDecision(LeaveDecisionEvent event) {
        log.info("Leave request {} {} for employee {}",
                event.getLeaveRequestId(), event.getStatus(), event.getEmployeeId());

        String notesLine = (event.getDecisionNotes() != null && !event.getDecisionNotes().isBlank())
                ? "Notes: " + event.getDecisionNotes()
                : "Notes: None";
        String reviewer = event.getApproverName() != null ? event.getApproverName() : "System";

        String subject = String.format("Leave Request %s (%s)", event.getStatus(), event.getLeaveType());
        String body = """
                Hello %s,

                Your %s leave request from %s to %s (%s day(s)) has been %s by %s.
                %s

                Best regards,
                HR & Payroll Team
                """.formatted(
                event.getEmployeeName(),
                event.getLeaveType(),
                event.getStartDate(),
                event.getEndDate(),
                event.getTotalDays(),
                event.getStatus(),
                reviewer,
                notesLine);

        emailNotificationService.sendEmail(event.getEmployeeEmail(), subject, body);
    }
}
