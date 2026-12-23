package com.example.learning.storage;
import lombok.Data;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

import java.util.Arrays;
import java.util.Optional;

/**
 * Coordinates database references with deferred physical file cleanup.
 * PostgreSQL transaction advisory locks are instance-safe and need no schema objects.
 */
@Service
public class FileReferenceLockService {
    private final JdbcTemplate jdbc;
    private final FileStorageService storage;

    public FileReferenceLockService(JdbcTemplate jdbc) {
        this(jdbc, null);
    }

    @Autowired
    public FileReferenceLockService(@Qualifier("pgJdbcTemplate") JdbcTemplate jdbc,
                                    FileStorageService storage) {
        this.jdbc = jdbc;
        this.storage = storage;
    }

    public void lockReferences(String... paths) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("File reference locks require an active transaction");
        }
        Arrays.stream(paths == null ? new String[0] : paths)
            .filter(StringUtils::hasText)
            .map(String::trim)
            .map(this::normalize)
            .map(this::imageFamilyPath)
            .filter(StringUtils::hasText)
            .distinct()
            .sorted()
            .forEach(path -> jdbc.query(
                "SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                rs -> null,
                path
            ));
    }

    // A cover reference protects its generated variants, so cleanup must lock
    // the same family even when it is inspecting a variant's physical path.
    private String imageFamilyPath(String path) {
        return path.replaceFirst("_(16x9|4x3|1x1)(\\.(?i:png|jpg|jpeg))$", "$2");
    }

    private String normalize(String path) {
        String candidate = path.replace('\\', '/');
        if (storage != null) {
            try {
                Optional<String> owned = storage.resolveOwnedRelativePathFromUrl(candidate);
                if (owned.isPresent()) {
                    return owned.get();
                }
                java.net.URI uri = java.net.URI.create(candidate.trim());
                if (uri.isAbsolute() || uri.getRawAuthority() != null || candidate.trim().startsWith("//")) {
                    return "";
                }
                return storage.resolveRelativePathFromUrl(candidate);
            } catch (RuntimeException ignored) {
                // Non-local references (for example podcast:123) are not file paths.
                return "";
            }
        }
        return candidate;
    }
}
