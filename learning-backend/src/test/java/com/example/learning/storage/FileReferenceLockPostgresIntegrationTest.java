package com.example.learning.storage;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.unit.DataSize;

import javax.sql.DataSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** Real PostgreSQL proof that reference writes and cleanup share a path lock. */
class FileReferenceLockPostgresIntegrationTest {
    @TempDir
    Path storageRoot;

    private JdbcTemplate jdbc;
    private String referenceUrl;
    private long courseId;
    private ExecutorService executor;

    @AfterEach
    void cleanup() {
        if (jdbc != null && referenceUrl != null) {
            jdbc.update("DELETE FROM resource WHERE url = ?", referenceUrl);
        }
        if (jdbc != null && courseId != 0) {
            jdbc.update("DELETE FROM course WHERE id = ?", courseId);
        }
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    @Test
    void cleanupWaitsForWriterAndKeepsReferencedFileThenDeletesAfterLastReference() throws Exception {
        DataSourceTransactionManager managerA = manager();
        DataSourceTransactionManager managerB = manager();
        JdbcTemplate jdbcA = new JdbcTemplate(managerA.getDataSource());
        JdbcTemplate jdbcB = new JdbcTemplate(managerB.getDataSource());
        FileStorageService storage = new FileStorageService(storageRoot.toString(), "/files/", DataSize.ofMegabytes(20));
        FileStorageService.StoredFile stored = storage.store(
            new MockMultipartFile("file", "shared.txt", "text/plain", "shared".getBytes()));
        referenceUrl = stored.url();

        courseId = jdbcA.queryForObject(
            "INSERT INTO course(title, status) VALUES (?, 1) RETURNING id",
            Long.class,
            "file-lock-probe-" + UUID.randomUUID());
        String cleanupId = UUID.randomUUID().toString();
        jdbcA.update("INSERT INTO document_file_cleanup(id, file_path) VALUES (?, ?)", cleanupId, stored.relativePath());

        FileReferenceLockService writerLock = new FileReferenceLockService(jdbcA, storage);
        DocumentFileCleanupService cleanup = new DocumentFileCleanupService(
            jdbcB,
            storage,
            managerB,
            new FileReferenceLockService(jdbcB, storage));
        CountDownLatch writerReady = new CountDownLatch(1);
        CountDownLatch allowWriterCommit = new CountDownLatch(1);
        executor = Executors.newFixedThreadPool(2);

        Future<?> writer = executor.submit(() -> new TransactionTemplate(managerA).executeWithoutResult(status -> {
            writerLock.lockReferences(stored.url());
            jdbcA.update("INSERT INTO resource(course_id, type, url) VALUES (?, 'file', ?)", courseId, stored.url());
            writerReady.countDown();
            await(allowWriterCommit);
        }));
        assertThat(writerReady.await(5, TimeUnit.SECONDS)).isTrue();

        Future<?> cleanupAttempt = executor.submit(cleanup::retryPending);
        Thread.sleep(300);
        assertThat(cleanupAttempt).isNotDone();

        allowWriterCommit.countDown();
        writer.get(5, TimeUnit.SECONDS);
        cleanupAttempt.get(5, TimeUnit.SECONDS);
        assertThat(storageRoot.resolve(stored.relativePath())).exists();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM document_file_cleanup WHERE id = ?", Integer.class, cleanupId))
            .isEqualTo(1);

        jdbc.update("DELETE FROM resource WHERE url = ?", stored.url());
        jdbc.update("UPDATE document_file_cleanup SET next_attempt_at = CURRENT_TIMESTAMP WHERE id = ?", cleanupId);
        cleanup.retryPending();
        assertThat(storageRoot.resolve(stored.relativePath())).doesNotExist();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM document_file_cleanup WHERE id = ?", Integer.class, cleanupId))
            .isZero();
    }

    @Test
    void orphanReconcilerUsesRealPostgresReferencesAndProtectsCoverVariants() throws Exception {
        DataSourceTransactionManager manager = manager();
        JdbcTemplate localJdbc = new JdbcTemplate(manager.getDataSource());
        FileStorageService storage = new FileStorageService(storageRoot.toString(), "/files/", DataSize.ofMegabytes(20));
        FileStorageService.StoredFile original = storage.store(
            new MockMultipartFile("file", "cover.png", "image/png", new byte[]{1, 2, 3}));
        Path originalPath = storageRoot.resolve(original.relativePath());
        Path variantPath = originalPath.resolveSibling(originalPath.getFileName().toString()
            .replace(".png", "_16x9.png"));
        Files.write(variantPath, new byte[]{4, 5, 6});
        FileTime oldTime = FileTime.from(Instant.now().minus(Duration.ofDays(2)));
        Files.setLastModifiedTime(originalPath, oldTime);
        Files.setLastModifiedTime(variantPath, oldTime);

        courseId = localJdbc.queryForObject(
            "INSERT INTO course(title, cover, status) VALUES (?, ?, 1) RETURNING id",
            Long.class, "orphan-cover-probe-" + UUID.randomUUID(), original.url());
        DocumentFileCleanupService cleanup = new DocumentFileCleanupService(
            localJdbc, storage, manager, new FileReferenceLockService(localJdbc, storage));

        assertThat(cleanup.reconcileOrphans(Duration.ofHours(1), 10)).isZero();
        assertThat(originalPath).exists();
        assertThat(variantPath).exists();

        localJdbc.update("DELETE FROM course WHERE id = ?", courseId);
        assertThat(cleanup.reconcileOrphans(Duration.ofHours(1), 10)).isEqualTo(2);
        assertThat(originalPath).doesNotExist();
        assertThat(variantPath).doesNotExist();
    }

    @ParameterizedTest
    @ValueSource(strings = {"16x9", "4x3", "1x1"})
    void variantCleanupWaitsForOriginalCoverReference(String suffix) throws Exception {
        DataSourceTransactionManager writerManager = manager();
        DataSourceTransactionManager cleanupManager = manager();
        JdbcTemplate writerJdbc = new JdbcTemplate(writerManager.getDataSource());
        JdbcTemplate cleanupJdbc = new JdbcTemplate(cleanupManager.getDataSource());
        FileStorageService storage = new FileStorageService(storageRoot.toString(), "/files/", DataSize.ofMegabytes(20));
        String base = "covers/" + UUID.randomUUID().toString().replace("-", "");
        referenceUrl = "/files/" + base + ".png";
        Path variant = storageRoot.resolve(base + "_" + suffix + ".png");
        Files.createDirectories(variant.getParent());
        Files.write(variant, new byte[]{1, 2, 3});
        Files.setLastModifiedTime(variant, FileTime.from(Instant.now().minus(Duration.ofDays(2))));
        FileReferenceLockService writerLocks = new FileReferenceLockService(writerJdbc, storage);
        DocumentFileCleanupService cleanup = new DocumentFileCleanupService(cleanupJdbc, storage, cleanupManager,
            new FileReferenceLockService(cleanupJdbc, storage));
        CountDownLatch referenceInserted = new CountDownLatch(1);
        CountDownLatch commitAllowed = new CountDownLatch(1);
        executor = Executors.newFixedThreadPool(2);

        Future<?> writer = executor.submit(() -> new TransactionTemplate(writerManager).executeWithoutResult(status -> {
            writerLocks.lockReferences(referenceUrl);
            courseId = writerJdbc.queryForObject(
                "INSERT INTO course(title, cover, status) VALUES (?, ?, 1) RETURNING id",
                Long.class, "variant-lock-probe-" + UUID.randomUUID(), referenceUrl);
            referenceInserted.countDown();
            await(commitAllowed);
        }));
        try {
            assertThat(referenceInserted.await(5, TimeUnit.SECONDS)).isTrue();
            Future<Integer> scan = executor.submit(() -> cleanup.reconcileOrphans(Duration.ofHours(1), 10));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (System.nanoTime() < deadline && !scan.isDone()
                && jdbc.queryForObject("SELECT COUNT(*) FROM pg_stat_activity WHERE wait_event = 'advisory'",
                    Integer.class) == 0) {
                Thread.sleep(20);
            }
            assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM pg_stat_activity WHERE wait_event = 'advisory'", Integer.class)).isPositive();
            assertThat(scan).isNotDone();
            commitAllowed.countDown();
            writer.get(5, TimeUnit.SECONDS);
            assertThat(scan.get(5, TimeUnit.SECONDS)).isZero();
            assertThat(variant).exists();
        } finally {
            commitAllowed.countDown();
            writer.get(5, TimeUnit.SECONDS);
        }
        jdbc.update("DELETE FROM course WHERE id = ?", courseId);
        assertThat(cleanup.reconcileOrphans(Duration.ofHours(1), 10)).isEqualTo(1);
        assertThat(variant).doesNotExist();
    }

    private DataSourceTransactionManager manager() {
        String url = System.getenv().getOrDefault("TEST_DB_URL", "");
        Assumptions.assumeTrue(url.startsWith("jdbc:postgresql:"), "isolated PostgreSQL is required");
        DriverManagerDataSource source = new DriverManagerDataSource(
            url,
            System.getenv().getOrDefault("TEST_DB_USERNAME", "postgres"),
            System.getenv().getOrDefault("TEST_DB_PASSWORD", "root"));
        if (jdbc == null) {
            jdbc = new JdbcTemplate(source);
        }
        return new DataSourceTransactionManager(source);
    }

    private void await(CountDownLatch latch) {
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) {
                throw new AssertionError("writer commit gate timed out");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError(interrupted);
        }
    }
}
