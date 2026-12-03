package org.example.employeemanagement.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.employeemanagement.service.RefreshTokenService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Slf4j
@RequiredArgsConstructor
public class RefreshTokenCleanupScheduler {

    private final RefreshTokenService refreshTokenService;

    @Scheduled(cron = "${security.jwt.refresh-cleanup-cron:0 0 6 * * *}")
    public void cleanUpUnwantedTokens() {
        int deletedCount = refreshTokenService.deleteUnwantedTokens();
        if (deletedCount > 0) {
            log.info("Cleaned up {} expired or revoked refresh token(s)", deletedCount);
        } else {
            log.debug("Refresh token cleanup completed: no unwanted tokens found");
        }
    }
}
