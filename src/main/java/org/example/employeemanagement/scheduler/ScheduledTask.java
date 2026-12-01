package org.example.employeemanagement.scheduler;

import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Component
@Slf4j
public class ScheduledTask {


   @Scheduled(fixedRate = 60000)
   public void runTask() {
      log.info("Scheduled task executed at {}", LocalDateTime.now());
   }
}