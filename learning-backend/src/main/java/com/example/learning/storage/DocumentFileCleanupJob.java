package com.example.learning.storage;
import lombok.Data;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
@Data
@ConditionalOnProperty(name = "storage.document-cleanup.enabled", havingValue = "true", matchIfMissing = true)
public class DocumentFileCleanupJob {
    private final DocumentFileCleanupService cleanup;
    private final boolean orphanScanEnabled;
    private final Duration orphanMinimumAge;
    private final int orphanScanLimit;

    public DocumentFileCleanupJob(DocumentFileCleanupService cleanup) {
        this(cleanup, false, Duration.ofHours(24), 100);
    }

    @Autowired
    public DocumentFileCleanupJob(DocumentFileCleanupService cleanup,
                                  @Value("${storage.document-cleanup.orphan-scan-enabled:true}") boolean orphanScanEnabled,
                                  @Value("${storage.document-cleanup.orphan-min-age:24h}") Duration orphanMinimumAge,
                                  @Value("${storage.document-cleanup.orphan-scan-limit:100}") int orphanScanLimit) {
        this.cleanup = cleanup;
        this.orphanScanEnabled = orphanScanEnabled;
        this.orphanMinimumAge = orphanMinimumAge;
        this.orphanScanLimit = orphanScanLimit;
    }

    @Scheduled(initialDelayString = "${storage.document-cleanup.interval-ms:60000}",
        fixedDelayString = "${storage.document-cleanup.interval-ms:60000}")
    public void retryPending() {
        cleanup.retryPending();
        if (orphanScanEnabled) {
            cleanup.reconcileOrphans(orphanMinimumAge, orphanScanLimit);
        }
    }
}
