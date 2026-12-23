package com.example.learning.storage;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.Optional;
import java.util.Set;

/** Durable cleanup for document deletions; never enlist filesystem deletion in a business transaction. */
@Slf4j
@Service
public class DocumentFileCleanupService {
    private static final Set<String> IMAGE_VARIANT_SUFFIXES = Set.of("_16x9", "_4x3", "_1x1");
    private final JdbcTemplate jdbc;
    private final FileStorageService storage;
    private final TransactionTemplate transaction;
    private final FileReferenceLockService referenceLocks;

    public DocumentFileCleanupService(JdbcTemplate jdbc, FileStorageService storage,
                                      PlatformTransactionManager manager) {
        this(jdbc, storage, manager, null);
    }

    @Autowired
    public DocumentFileCleanupService(JdbcTemplate jdbc, FileStorageService storage,
                                      PlatformTransactionManager manager,
                                      FileReferenceLockService referenceLocks) {
        this.jdbc = jdbc;
        this.storage = storage;
        this.transaction = new TransactionTemplate(manager);
        this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.referenceLocks = referenceLocks;
    }

    public void enqueueAfterCommit(String path) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Document cleanup must join the document transaction");
        }
        String id = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO document_file_cleanup(id, file_path) VALUES (?, ?)", id, path);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_COMMITTED) process(id);
            }
        });
    }

    public void enqueueRolledBackUpload(String path) {
        // The upload transaction is already rolled back. Commit cleanup intent independently.
        enqueueForReferenceCheck(path);
    }

    /** Unknown commit outcomes must retain referenced files and retry cleanup independently. */
    public void enqueueForReferenceCheck(String path) {
        transaction.executeWithoutResult(status -> enqueueAfterCommit(path));
    }

    public void retryPending() {
        // A bounded batch prevents a backlog from monopolizing the scheduler.
        var ids = jdbc.queryForList("""
            SELECT id FROM document_file_cleanup WHERE next_attempt_at <= CURRENT_TIMESTAMP
            ORDER BY next_attempt_at, id LIMIT 20
            """, String.class);
        ids.forEach(this::process);
    }

    /**
     * Reconciles files left behind when a process exits after filesystem persistence but
     * before a business row or cleanup intent can be committed. A grace period protects
     * in-flight uploads and the same reference lock closes the writer/cleanup race.
     */
    public int reconcileOrphans(Duration minimumAge, int limit) {
        if (minimumAge == null || minimumAge.isNegative() || minimumAge.isZero() || limit <= 0) {
            return 0;
        }
        final Instant cutoff = Instant.now().minus(minimumAge);
        final int[] deleted = {0};
        try {
            for (String path : storage.listStoredFilesOlderThan(cutoff, limit)) {
                try {
                    transaction.executeWithoutResult(status -> {
                        if (referenceLocks != null) {
                            referenceLocks.lockReferences(path);
                        }
                        if (!isReferenced(path)) {
                            storage.deleteStoredFile(path);
                            deleted[0]++;
                        }
                    });
                } catch (Exception failure) {
                    log.warn("[RAG][DOC][FILE-RECONCILE] path={} error={}", path, failure.getMessage());
                }
            }
        } catch (Exception failure) {
            log.warn("[RAG][DOC][FILE-RECONCILE] listing failed after {} deletions: {}", deleted[0], failure.getMessage());
        }
        return deleted[0];
    }

    private void process(String id) {
        try {
            transaction.executeWithoutResult(status -> {
                var paths = jdbc.queryForList("""
                    SELECT file_path FROM document_file_cleanup
                    WHERE id = ? AND next_attempt_at <= CURRENT_TIMESTAMP FOR UPDATE SKIP LOCKED
                    """, String.class, id);
                if (paths.isEmpty()) return;
                String path = paths.get(0);
                if (referenceLocks != null) {
                    referenceLocks.lockReferences(path);
                }
                if (isReferenced(path)) {
                    jdbc.update("""
                        UPDATE document_file_cleanup SET next_attempt_at = ?, last_error = ? WHERE id = ?
                        """, LocalDateTime.now().plusHours(1), "File is still referenced", id);
                    return;
                }
                storage.deleteStoredFile(path);
                // Missing files are success too: a crash after unlink can safely replay this job.
                jdbc.update("DELETE FROM document_file_cleanup WHERE id = ?", id);
            });
        } catch (Exception failure) {
            log.warn("[RAG][DOC][FILE-CLEANUP] job={} error={}", id, failure.getMessage());
            // SQL failures can abort a PostgreSQL transaction, so persist retry state separately.
            try {
                transaction.executeWithoutResult(status -> jdbc.update("""
                    UPDATE document_file_cleanup SET attempts = LEAST(attempts + 1, 1000000),
                        next_attempt_at = ?, last_error = ? WHERE id = ?
                    """, LocalDateTime.now().plusMinutes(1), errorSummary(failure), id));
            } catch (Exception retryFailure) {
                // The committed queue entry remains available when the database recovers.
                log.warn("[RAG][DOC][FILE-CLEANUP] unable to defer job={}", id, retryFailure);
            }
        }
    }

    private boolean isReferenced(String path) {
        String normalized = storage.resolveRelativePathFromUrl(path);
        return Boolean.TRUE.equals(jdbc.query("""
            SELECT file_path AS stored_reference FROM document WHERE file_path IS NOT NULL
            UNION ALL SELECT file_url FROM document WHERE file_url IS NOT NULL
            UNION ALL SELECT source_url FROM knowledge_asset WHERE source_url IS NOT NULL
            UNION ALL SELECT file_path FROM knowledge_asset WHERE file_path IS NOT NULL
            UNION ALL SELECT url FROM resource WHERE url IS NOT NULL
            UNION ALL SELECT cover FROM course WHERE cover IS NOT NULL
            UNION ALL SELECT attachment FROM submission WHERE attachment IS NOT NULL
            UNION ALL SELECT audio_url FROM podcast WHERE audio_url IS NOT NULL
            UNION ALL SELECT avatar FROM users WHERE avatar IS NOT NULL
            """, (ResultSetExtractor<Boolean>) rows -> {
                while (rows.next()) {
                    String reference = rows.getString(1);
                    if (reference.isBlank() || isWebsiteRoot(reference)) continue;
                    String referencedPath = resolveReferencedPath(reference);
                    if (referencedPath == null) continue;
                    if (normalized.equals(referencedPath) || isVariantOf(normalized, referencedPath)) return true;
                }
                return false;
            }));
    }

    /**
     * Only the configured storage prefix or a relative stored path can protect a
     * local file. Arbitrary absolute URLs may happen to contain the same path,
     * but they are owned by another origin and must not block local cleanup.
     */
    private String resolveReferencedPath(String reference) {
        Optional<String> owned = storage.resolveOwnedRelativePathFromUrl(reference);
        if (owned.isPresent()) {
            return owned.get();
        }
        try {
            URI uri = URI.create(reference.trim());
            if (uri.isAbsolute() || uri.getRawAuthority() != null || reference.trim().startsWith("//")) {
                return null;
            }
        } catch (IllegalArgumentException invalid) {
            return null;
        }
        try {
            return storage.resolveRelativePathFromUrl(reference);
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    private boolean isVariantOf(String candidate, String referenced) {
        int slash = referenced.lastIndexOf('/');
        if (slash < 0) return false;
        String directory = referenced.substring(0, slash + 1);
        String filename = referenced.substring(slash + 1);
        int dot = filename.lastIndexOf('.');
        if (dot <= 0) return false;
        String base = filename.substring(0, dot);
        String extension = filename.substring(dot);
        return IMAGE_VARIANT_SUFFIXES.stream()
            .anyMatch(suffix -> candidate.equals(directory + base + suffix + extension));
    }

    private boolean isWebsiteRoot(String reference) {
        try {
            URI url = URI.create(reference.trim());
            return ("http".equalsIgnoreCase(url.getScheme()) || "https".equalsIgnoreCase(url.getScheme()))
                && url.getHost() != null && (url.getPath().isEmpty() || "/".equals(url.getPath()));
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    private String errorSummary(Exception error) {
        String message = error.getClass().getSimpleName() + ": " + error.getMessage();
        return message.substring(0, Math.min(message.length(), 1000));
    }
}
