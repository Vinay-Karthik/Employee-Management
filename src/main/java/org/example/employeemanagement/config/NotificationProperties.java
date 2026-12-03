package org.example.employeemanagement.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConfigurationProperties(prefix = "app.notifications")
@Getter
@Setter
public class NotificationProperties {

    private boolean enabled = true;
    private String from = "no-reply@employeemanagement.local";
    private String logFile = "logs/email-notifications.log";
}
