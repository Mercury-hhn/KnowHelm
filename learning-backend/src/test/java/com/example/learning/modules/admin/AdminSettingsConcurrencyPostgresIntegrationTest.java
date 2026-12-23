package com.example.learning.modules.admin;

import com.example.learning.AbstractIntegrationTest;
import com.example.learning.modules.admin.entity.AdminSettings;
import com.example.learning.modules.admin.mapper.AdminSettingsMapper;
import com.example.learning.modules.admin.model.AdminSettingsUpdateRequest;
import com.example.learning.modules.admin.service.AdminSettingsService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.ConnectionHolder;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * PostgreSQL-only concurrency checks for the single-row admin settings record.
 *
 * <p>The test uses a private schema and {@code search_path}, so no shared
 * {@code public.admin_settings} data is changed.</p>
 */
class AdminSettingsConcurrencyPostgresIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private AdminSettingsService settingsService;

    @Autowired
    private AdminSettingsMapper settingsMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private DataSource dataSource;

    private TransactionTemplate transaction;
    private String schema;

    @BeforeEach
    void createPrivateSettingsTable() {
        transaction = new TransactionTemplate(transactionManager);
        schema = "admin_settings_probe_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE SCHEMA \"" + schema + "\"");
        jdbc.execute("""
            CREATE TABLE "%s".admin_settings (
                id BIGINT PRIMARY KEY,
                platform_name VARCHAR(255) NOT NULL,
                description TEXT,
                contact_email VARCHAR(255),
                allow_registration BOOLEAN NOT NULL DEFAULT TRUE,
                enable_ai BOOLEAN NOT NULL DEFAULT TRUE,
                maintenance_mode BOOLEAN NOT NULL DEFAULT FALSE,
                teacher_invite_code VARCHAR(64),
                updated_at TIMESTAMP,
                updated_by BIGINT
            )
            """.formatted(schema));
    }

    @AfterEach
    void dropPrivateSettingsSchema() {
        if (schema != null) {
            jdbc.execute("DROP SCHEMA \"" + schema + "\" CASCADE");
        }
    }

    @Test
    void concurrentPartialUpdatesPreserveBothAdministratorsChanges() throws Exception {
        withSchema(() -> jdbc.update("""
            INSERT INTO admin_settings (
                id, platform_name, description, contact_email,
                allow_registration, enable_ai, maintenance_mode, updated_at
            ) VALUES (1, 'Platform', 'Description', 'ops@example.test', TRUE, TRUE, FALSE, now())
            """));

        var executor = Executors.newFixedThreadPool(2);
        var firstUpdated = new CountDownLatch(1);
        var releaseFirstCommit = new CountDownLatch(1);
        var secondStarted = new CountDownLatch(1);
        var secondPid = new AtomicInteger();
        try {
            var first = executor.submit(() -> transaction.execute(status -> {
                setSearchPath();
                AdminSettingsUpdateRequest request = request();
                request.setAllowRegistration(false);
                settingsService.updateSettings(request, 101L);
                firstUpdated.countDown();
                await(releaseFirstCommit);
                return true;
            }));
            assertThat(firstUpdated.await(10, TimeUnit.SECONDS)).isTrue();

            var second = executor.submit(() -> transaction.execute(status -> {
                setSearchPath();
                secondPid.set(jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
                secondStarted.countDown();
                AdminSettingsUpdateRequest request = request();
                request.setEnableAI(false);
                settingsService.updateSettings(request, 202L);
                return true;
            }));
            assertThat(secondStarted.await(10, TimeUnit.SECONDS)).isTrue();
            assertThat(awaitLock(secondPid)).isTrue();

            releaseFirstCommit.countDown();
            assertThat(first.get(10, TimeUnit.SECONDS)).isTrue();
            assertThat(second.get(10, TimeUnit.SECONDS)).isTrue();
        } finally {
            releaseFirstCommit.countDown();
            executor.shutdownNow();
            assertThat(executor.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }

        withSchema(() -> {
            AdminSettings saved = settingsMapper.selectCurrentById(1L);
            assertThat(saved.getAllowRegistration()).isFalse();
            assertThat(saved.getEnableAi()).isFalse();
            assertThat(saved.getPlatformName()).isEqualTo("Platform");
            assertThat(saved.getDescription()).isEqualTo("Description");
            assertThat(saved.getContactEmail()).isEqualTo("ops@example.test");
            assertThat(saved.getUpdatedBy()).isEqualTo(202L);
        });
    }

    @Test
    void concurrentFirstReadsCreateOneSettingsRowAfterInsertConflict() throws Exception {
        var executor = Executors.newFixedThreadPool(2);
        var firstCreated = new CountDownLatch(1);
        var releaseFirstCommit = new CountDownLatch(1);
        var secondStarted = new CountDownLatch(1);
        var secondPid = new AtomicInteger();
        try {
            var first = executor.submit(() -> transaction.execute(status -> {
                setSearchPath();
                var settings = settingsService.getSettings();
                assertThat(settings.platformName()).isEqualTo("个性化学习平台");
                firstCreated.countDown();
                await(releaseFirstCommit);
                return settings;
            }));
            assertThat(firstCreated.await(10, TimeUnit.SECONDS)).isTrue();

            var second = executor.submit(() -> transaction.execute(status -> {
                setSearchPath();
                secondPid.set(jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
                secondStarted.countDown();
                return settingsService.getSettings();
            }));
            assertThat(secondStarted.await(10, TimeUnit.SECONDS)).isTrue();
            assertThat(awaitLock(secondPid)).isTrue();

            releaseFirstCommit.countDown();
            assertThat(second.get(10, TimeUnit.SECONDS).platformName()).isEqualTo("个性化学习平台");
            assertThat(first.get(10, TimeUnit.SECONDS).platformName()).isEqualTo("个性化学习平台");
        } finally {
            releaseFirstCommit.countDown();
            executor.shutdownNow();
            assertThat(executor.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }

        withSchema(() -> assertThat(settingsMapper.selectCurrentById(1L)).isNotNull());
        withSchema(() -> assertThat(jdbc.queryForObject(
            "SELECT count(*) FROM admin_settings WHERE id = 1", Long.class)).isEqualTo(1L));
    }

    @Test
    void serviceTransactionRollsBackInitializationWhenPatchFails() {
        assertThatThrownBy(() -> withBoundSchemaConnection(() -> {
            AdminSettingsUpdateRequest request = new AdminSettingsUpdateRequest();
            request.setPlatformName("x".repeat(256));
            settingsService.updateSettings(request, 303L);
            return null;
        })).isInstanceOf(RuntimeException.class);

        withSchema(() -> assertThat(jdbc.queryForObject(
            "SELECT count(*) FROM admin_settings WHERE id = 1", Long.class)).isZero());
    }

    private AdminSettingsUpdateRequest request() {
        AdminSettingsUpdateRequest request = new AdminSettingsUpdateRequest();
        request.setPlatformName(null);
        request.setDescription(null);
        request.setContactEmail(null);
        return request;
    }

    private boolean awaitLock(AtomicInteger pid) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            Boolean waiting = jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM pg_stat_activity
                     WHERE pid = ? AND wait_event_type = 'Lock'
                )
                """, Boolean.class, pid.get());
            if (Boolean.TRUE.equals(waiting)) {
                return true;
            }
            Thread.sleep(25);
        }
        return false;
    }

    private void setSearchPath() {
        jdbc.execute("SET LOCAL search_path TO \"" + schema + "\", public");
    }

    private void withSchema(Runnable action) {
        transaction.executeWithoutResult(status -> {
            setSearchPath();
            action.run();
        });
    }

    private <T> T withBoundSchemaConnection(CheckedSupplier<T> action) {
        Connection connection = DataSourceUtils.getConnection(dataSource);
        ConnectionHolder holder = new ConnectionHolder(connection);
        TransactionSynchronizationManager.bindResource(dataSource, holder);
        String originalSearchPath = null;
        try {
            originalSearchPath = jdbc.queryForObject("SHOW search_path", String.class);
            jdbc.execute("SET search_path TO \"" + schema + "\", public");
            return action.get();
        } finally {
            try {
                if (originalSearchPath != null) {
                    jdbc.queryForObject("SELECT set_config('search_path', ?, false)",
                        String.class, originalSearchPath);
                }
            } finally {
                TransactionSynchronizationManager.unbindResource(dataSource);
                DataSourceUtils.releaseConnection(connection, dataSource);
            }
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(20, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting for transaction release");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while coordinating transactions", interrupted);
        }
    }

    @FunctionalInterface
    private interface CheckedSupplier<T> {
        T get();
    }
}
