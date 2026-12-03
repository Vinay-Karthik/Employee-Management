package org.example.employeemanagement.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.time.LocalTime;

@Configuration
@ConfigurationProperties(prefix = "attendance")
@Getter
@Setter
public class AttendanceProperties {

    private LocalTime lateThreshold = LocalTime.of(9, 0);
    private int standardWorkMinutes = 480;
    private int halfDayThresholdMinutes = 240;
    private String absentMarkCron = "0 5 23 * * MON-FRI";
}
