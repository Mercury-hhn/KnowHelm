package com.example.learning.modules.learn.service;
import lombok.Data;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/** Completes disconnected sessions through the transactional service, in bounded batches. */
@Component
@Data
@ConditionalOnProperty(name = "study.session.cleanup.enabled", havingValue = "true", matchIfMissing = true)
public class StudySessionTimeoutJob {
    private final StudySessionService service;

    public StudySessionTimeoutJob(StudySessionService service) {
        this.service = service;
    }

    @Scheduled(initialDelayString = "${study.session.cleanup.interval-ms:60000}",
        fixedDelayString = "${study.session.cleanup.interval-ms:60000}")
    public void expireDisconnectedSessions() {
        service.timeoutSessions(LocalDateTime.now().minusSeconds(StudySessionService.MAX_HEARTBEAT_GAP_SECONDS));
    }
}
