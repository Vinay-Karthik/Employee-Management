package org.example.employeemanagement.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.employeemanagement.config.NotificationProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
@Slf4j
@RequiredArgsConstructor
public class EmailNotificationService {

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final NotificationProperties notificationProperties;

    public void sendEmail(String to, String subject, String body) {
        if (to == null || to.isBlank()) {
            log.debug("Skipping email notification with empty recipient for subject: {}", subject);
            return;
        }

        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (!notificationProperties.isEnabled() || mailSender == null) {
            log.info("Email notification (dry-run) to={}, subject={}", to, subject);
            log.debug("Email body:\n{}", body);
            return;
        }

        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(notificationProperties.getFrom());
            message.setTo(to);
            message.setSubject(subject);
            message.setText(body);
            mailSender.send(message);
            log.info("Sent email notification to={}, subject={}", to, subject);
        } catch (Exception ex) {
            log.error("Failed to send email notification to={}, subject={}: {}", to, subject, ex.getMessage(), ex);
        }
    }
}
