package org.example.employeemanagement.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.employeemanagement.config.NotificationProperties;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;

@Service
@Slf4j
@RequiredArgsConstructor
public class EmailNotificationService {

    private final NotificationProperties notificationProperties;
    private final Object fileLock = new Object();

    public void sendEmail(String to, String subject, String body) {
        if (to == null || to.isBlank()) {
            log.debug("Skipping email notification with empty recipient for subject: {}", subject);
            return;
        }

        if (!notificationProperties.isEnabled()) {
            log.debug("Email notifications disabled; skipping subject={} for to={}", subject, to);
            return;
        }

        String entry = """
                ============================================================
                Timestamp: %s
                From: %s
                To: %s
                Subject: %s
                ------------------------------------------------------------
                %s
                ============================================================
                """.formatted(
                Instant.now(),
                notificationProperties.getFrom(),
                to,
                subject,
                body != null ? body.stripTrailing() : "");

        try {
            Path logPath = Path.of(notificationProperties.getLogFile());
            synchronized (fileLock) {
                if (logPath.getParent() != null) {
                    Files.createDirectories(logPath.getParent());
                }
                Files.writeString(
                        logPath,
                        entry,
                        StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE,
                        StandardOpenOption.APPEND);
            }
            log.info("Stored email notification in {} (to={}, subject={})", logPath, to, subject);
        } catch (Exception ex) {
            log.error("Failed to write email notification to log file for to={}, subject={}: {}",
                    to, subject, ex.getMessage(), ex);
        }
    }
}
