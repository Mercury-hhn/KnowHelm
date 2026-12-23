package com.example.learning.storage;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.unit.DataSize;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Real PostgreSQL transactions and real filesystem failures in a unique schema
 * and TempDir. No public business rows or shared cleanup queue are changed.
 */
class DocumentCleanupPostgresRecoveryTest {
    private static final ObjectMapper JSON = new ObjectMapper();

    @TempDir
    Path storageRoot;

    private JdbcTemplate adminJdbc;
    private JdbcTemplate jdbc;
    private DataSourceTransactionManager manager;
    private FileStorageService storage;
    private String schema;
    private final List<Process> ownedChildren = new ArrayList<>();
    private final List<Map<String, Object>> childResults = new ArrayList<>();
    private Path evidenceDirectory;

    @BeforeEach
    void setUp() {
        String configuredUrl = System.getenv().getOrDefault("TEST_DB_URL", "");
        assumeTrue(!configuredUrl.isBlank(), "An explicitly isolated PostgreSQL URL is required");
        URI address = URI.create(configuredUrl.substring("jdbc:".length()));
        if (!"postgresql".equals(address.getScheme())
            || !("127.0.0.1".equals(address.getHost()) || "localhost".equals(address.getHost()))
            || address.getPort() <= 0 || address.getPort() == 5432
            || !address.getPath().matches("/learning_(core|test|smoke)_[a-zA-Z0-9_]+")) {
            throw new IllegalStateException("Cleanup verification requires an owned local isolated database");
        }
        String baseUrl = configuredUrl.split("\\?", 2)[0];
        String username = System.getenv().getOrDefault("TEST_DB_USERNAME", "postgres");
        String password = System.getenv().getOrDefault("TEST_DB_PASSWORD", "");
        adminJdbc = new JdbcTemplate(new DriverManagerDataSource(baseUrl, username, password));
        schema = "be04_cleanup_" + UUID.randomUUID().toString().replace("-", "");
        adminJdbc.execute("CREATE SCHEMA " + schema);
        var source = new DriverManagerDataSource(baseUrl + "?currentSchema=" + schema, username, password);
        jdbc = new JdbcTemplate(source);
        manager = new DataSourceTransactionManager(source);
        // Copy only reference projections, with real current database types.
        jdbc.execute("CREATE TABLE document AS SELECT file_path, file_url FROM public.document WITH NO DATA");
        jdbc.execute("CREATE TABLE knowledge_asset AS SELECT source_url, file_path FROM public.knowledge_asset WITH NO DATA");
        jdbc.execute("CREATE TABLE resource AS SELECT url FROM public.resource WITH NO DATA");
        jdbc.execute("CREATE TABLE course AS SELECT cover FROM public.course WITH NO DATA");
        jdbc.execute("CREATE TABLE submission AS SELECT attachment FROM public.submission WITH NO DATA");
        jdbc.execute("CREATE TABLE podcast AS SELECT audio_url FROM public.podcast WITH NO DATA");
        jdbc.execute("CREATE TABLE users AS SELECT avatar FROM public.users WITH NO DATA");
        new ResourceDatabasePopulator(new ClassPathResource("db/migration/V26__document_file_cleanup.sql"))
            .execute(source);
        storage = new FileStorageService(storageRoot.toString(), "/files/", DataSize.ofMegabytes(1));
        assertThat(jdbc.queryForObject("SELECT current_schema()", String.class)).isEqualTo(schema);
    }

    @AfterEach
    void dropOwnedSchema() throws Exception {
        // Only terminate children created by this test, never a shared JVM.
        for (Process child : ownedChildren) {
            if (child.isAlive()) {
                child.destroy();
                if (!child.waitFor(5, TimeUnit.SECONDS)) {
                    child.destroyForcibly();
                    assertThat(child.waitFor(5, TimeUnit.SECONDS)).isTrue();
                }
            }
        }
        if (adminJdbc != null && schema != null && schema.matches("be04_cleanup_[a-f0-9]{32}")) {
            adminJdbc.execute("DROP SCHEMA " + schema + " CASCADE");
            assertThat(adminJdbc.queryForObject(
                "SELECT COUNT(*) FROM pg_namespace WHERE nspname = ?", Integer.class, schema)).isZero();
            if (evidenceDirectory != null) {
                JSON.writerWithDefaultPrettyPrinter().writeValue(
                    evidenceDirectory.resolve("teardown.json").toFile(), Map.of(
                        "schema", schema, "schemaRemoved", true, "root", storageRoot.toString(),
                        "allChildrenExited", ownedChildren.stream().noneMatch(Process::isAlive),
                        "childResults", childResults));
            }
        }
    }

    @Test
    void realDeleteFailurePersistsBackoffAndFreshWorkerRetriesOnlyWhenDue() throws Exception {
        var file = upload("locked.txt");
        Path path = storageRoot.resolve(file.relativePath());
        byte[] bytes = Files.readAllBytes(path);
        // A non-empty directory at the exact owned path causes a real unlink
        // failure on both Windows and Linux, without altering shared permissions.
        Files.delete(path);
        Files.createDirectory(path);
        Path blocker = Files.write(path.resolve("synthetic-lock"), bytes);

        var cleanup = worker();
        new TransactionTemplate(manager).executeWithoutResult(
            status -> cleanup.enqueueAfterCommit(file.relativePath()));
        String id = jdbc.queryForObject("SELECT id FROM document_file_cleanup", String.class);
        assertThat(jdbc.queryForObject(
            "SELECT attempts FROM document_file_cleanup WHERE id = ?", Integer.class, id)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
            "SELECT last_error FROM document_file_cleanup WHERE id = ?", String.class, id))
            .contains("BizException");
        assertThat(jdbc.queryForObject(
            "SELECT next_attempt_at FROM document_file_cleanup WHERE id = ?", LocalDateTime.class, id))
            .isAfter(LocalDateTime.now());
        assertThat(blocker).exists();

        Files.delete(blocker);
        Files.delete(path);
        Files.write(path, bytes);
        var replacementWorker = worker();
        replacementWorker.retryPending();
        assertThat(path).exists();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM document_file_cleanup", Integer.class)).isEqualTo(1);

        makeDue(id);
        replacementWorker.retryPending();
        assertThat(path).doesNotExist();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM document_file_cleanup", Integer.class)).isZero();
        replacementWorker.retryPending();
        assertThat(path).doesNotExist();
    }

    @Test
    void rolledBackIntentKeepsFileAndNeverReachesCleanupQueue() {
        var file = upload("rollback.txt");
        var cleanup = worker();
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            cleanup.enqueueAfterCommit(file.relativePath());
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM document_file_cleanup", Integer.class)).isEqualTo(1);
            status.setRollbackOnly();
        });
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM document_file_cleanup", Integer.class)).isZero();
        cleanup.retryPending();
        assertThat(storageRoot.resolve(file.relativePath())).exists();
    }

    @Test
    void persistedIntentWithoutCallbackAndMissingFileReplayAreIdempotent() {
        var file = upload("committed.txt");
        String id = persistIntent(file.relativePath());
        assertThat(storageRoot.resolve(file.relativePath())).exists();
        worker().retryPending();
        assertThat(storageRoot.resolve(file.relativePath())).doesNotExist();
        assertThat(jdbc.queryForObject(
            "SELECT COUNT(*) FROM document_file_cleanup WHERE id = ?", Integer.class, id)).isZero();
        persistIntent(file.relativePath());
        worker().retryPending();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM document_file_cleanup", Integer.class)).isZero();
    }

    @Test
    void independentJvmExitAfterCommitRecoversQueueWithReferencesFailureAndIdempotence() throws Exception {
        var reclaim = upload("process-reclaim.txt");
        var shared = upload("process-shared.txt");
        var blocked = upload("process-blocked.txt");
        var missing = upload("process-missing.txt");
        Path reclaimPath = storageRoot.resolve(reclaim.relativePath());
        Path sharedPath = storageRoot.resolve(shared.relativePath());
        Path blockedPath = storageRoot.resolve(blocked.relativePath());
        byte[] blockedBytes = Files.readAllBytes(blockedPath);
        Files.delete(blockedPath);
        Files.createDirectory(blockedPath);
        Path blocker = Files.write(blockedPath.resolve("synthetic-lock"), blockedBytes);
        Files.delete(storageRoot.resolve(missing.relativePath()));
        jdbc.update("INSERT INTO submission(attachment) VALUES (?)", shared.url());

        String nonce = UUID.randomUUID().toString();
        Map<String, String> paths = new LinkedHashMap<>();
        paths.put("reclaim", reclaim.relativePath());
        paths.put("shared", shared.relativePath());
        paths.put("blocked", blocked.relativePath());
        paths.put("missing", missing.relativePath());
        Map<String, Object> owner = Map.of(
            "schema", schema, "root", storageRoot.toRealPath().toString(),
            "nonce", nonce, "parentPid", ProcessHandle.current().pid(), "paths", paths);
        JSON.writerWithDefaultPrettyPrinter().writeValue(storageRoot.resolve("process-owner.json").toFile(), owner);
        String evidenceRoot = System.getenv().getOrDefault("BE04_PROCESS_EVIDENCE_DIR", "");
        if (!evidenceRoot.isBlank()) {
            evidenceDirectory = Files.createDirectory(Path.of(evidenceRoot).resolve(schema));
            Files.copy(storageRoot.resolve("process-owner.json"), evidenceDirectory.resolve("process-owner.json"));
        }

        JsonNode committed = runChild(nonce, "enqueue-exit", "A-commit-exit");
        assertThat(committed.path("phase").asText()).isEqualTo("committed-before-afterCompletion");
        assertThat(committed.path("queue").size()).isEqualTo(4);
        // This fresh parent connection observes durable rows after the child exited.
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM document_file_cleanup", Integer.class)).isEqualTo(4);
        assertThat(jdbc.queryForList("SELECT attempts FROM document_file_cleanup", Integer.class))
            .containsOnly(0);
        assertThat(reclaimPath).exists();
        assertThat(sharedPath).exists();
        assertThat(blocker).exists();
        assertThat(storageRoot.resolve("after-completion-sentinel")).doesNotExist();

        JsonNode retry = runChild(nonce, "retry", "B-recover");
        assertThat(retry.path("queue").size()).isEqualTo(2);
        assertThat(reclaimPath).doesNotExist();
        assertThat(sharedPath).exists();
        assertThat(blocker).exists();
        String sharedId = jdbc.queryForObject(
            "SELECT id FROM document_file_cleanup WHERE file_path = ?", String.class, shared.relativePath());
        String blockedId = jdbc.queryForObject(
            "SELECT id FROM document_file_cleanup WHERE file_path = ?", String.class, blocked.relativePath());
        assertThat(jdbc.queryForObject(
            "SELECT last_error FROM document_file_cleanup WHERE id = ?", String.class, sharedId))
            .isEqualTo("File is still referenced");
        assertThat(jdbc.queryForObject(
            "SELECT attempts FROM document_file_cleanup WHERE id = ?", Integer.class, sharedId)).isZero();
        assertThat(jdbc.queryForObject(
            "SELECT attempts FROM document_file_cleanup WHERE id = ?", Integer.class, blockedId)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
            "SELECT last_error FROM document_file_cleanup WHERE id = ?", String.class, blockedId))
            .contains("BizException");
        assertThat(jdbc.queryForObject("""
            SELECT COUNT(*) FROM document_file_cleanup WHERE next_attempt_at > CURRENT_TIMESTAMP
            """, Integer.class)).isEqualTo(2);
        JsonNode early = runChild(nonce, "retry", "C-before-due");
        assertThat(early.path("queue")).isEqualTo(retry.path("queue"));
        assertThat(early.path("files")).isEqualTo(retry.path("files"));

        jdbc.update("DELETE FROM submission WHERE attachment = ?", shared.url());
        Files.delete(blocker);
        Files.delete(blockedPath);
        Files.write(blockedPath, blockedBytes);
        // Advance only these owned rows. This tests explicit manual replay, not
        // real elapsed scheduler delay or a minute/hour of wall-clock waiting.
        makeDue(sharedId);
        makeDue(blockedId);
        JsonNode recovered = runChild(nonce, "retry", "D-after-repair");
        assertThat(recovered.path("queue").size()).isZero();
        assertThat(sharedPath).doesNotExist();
        assertThat(blockedPath).doesNotExist();
        JsonNode repeated = runChild(nonce, "retry", "E-repeat");
        assertThat(repeated.path("queue")).isEqualTo(recovered.path("queue"));
        assertThat(repeated.path("files")).isEqualTo(recovered.path("files"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM document_file_cleanup", Integer.class)).isZero();
        assertThat(ownedChildren.stream().map(Process::pid).distinct().count()).isEqualTo(5);
        assertThat(ownedChildren).allMatch(child -> !child.isAlive() && child.exitValue() == 0);
        System.out.println("BE04 independent JVM recovery: parent=" + ProcessHandle.current().pid()
            + ", children=" + ownedChildren.stream().map(Process::pid).toList()
            + ", normal commit-hook exit, manual replay, schema=" + schema);
    }

    @Test
    void databaseReferenceFailurePreservesFileAndQueueUntilSchemaRecovers() {
        var file = upload("lookup.txt");
        String id = persistIntent(file.relativePath());
        // Only this test schema is affected. There is no public search-path fallback.
        jdbc.execute("ALTER TABLE knowledge_asset RENAME TO knowledge_asset_unavailable");
        worker().retryPending();
        assertThat(storageRoot.resolve(file.relativePath())).exists();
        assertThat(jdbc.queryForObject(
            "SELECT attempts FROM document_file_cleanup WHERE id = ?", Integer.class, id)).isEqualTo(1);
        jdbc.execute("ALTER TABLE knowledge_asset_unavailable RENAME TO knowledge_asset");
        makeDue(id);
        worker().retryPending();
        assertThat(storageRoot.resolve(file.relativePath())).doesNotExist();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM document_file_cleanup", Integer.class)).isZero();
    }

    @Test
    void submissionAndAvatarReferencesSurviveCleanupUntilLastReferenceIsGone() {
        var file = upload("shared.txt");
        jdbc.update("INSERT INTO submission(attachment) VALUES (?)", file.url());
        jdbc.update("INSERT INTO users(avatar) VALUES (?)", file.url());
        String id = persistIntent(file.relativePath());
        worker().retryPending();
        assertThat(storageRoot.resolve(file.relativePath())).exists();
        assertThat(jdbc.queryForObject(
            "SELECT last_error FROM document_file_cleanup WHERE id = ?", String.class, id))
            .isEqualTo("File is still referenced");
        jdbc.update("DELETE FROM submission WHERE attachment = ?", file.url());
        makeDue(id);
        worker().retryPending();
        assertThat(storageRoot.resolve(file.relativePath())).exists();
        jdbc.update("DELETE FROM users WHERE avatar = ?", file.url());
        makeDue(id);
        worker().retryPending();
        assertThat(storageRoot.resolve(file.relativePath())).doesNotExist();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM document_file_cleanup", Integer.class)).isZero();
    }

    @Test
    void newlyUnreferencedAttachmentWaitsForGracePeriodAndOldOrphanIsRemoved() throws Exception {
        var old = upload("old-submission.txt");
        var recent = upload("recent-upload.txt");
        Path oldPath = storageRoot.resolve(old.relativePath());
        Path recentPath = storageRoot.resolve(recent.relativePath());
        jdbc.update("INSERT INTO submission(attachment) VALUES (?)", old.url());
        Files.setLastModifiedTime(oldPath, FileTime.from(Instant.now().minus(Duration.ofHours(25))));
        assertThat(worker().reconcileOrphans(Duration.ofHours(24), 10)).isZero();
        assertThat(oldPath).exists();

        jdbc.update("DELETE FROM submission WHERE attachment = ?", old.url());
        // The same old file becomes eligible only after its last reference goes.
        assertThat(worker().reconcileOrphans(Duration.ofHours(24), 10)).isEqualTo(1);
        assertThat(oldPath).doesNotExist();
        assertThat(recentPath).exists();
        assertThat(worker().reconcileOrphans(Duration.ofHours(24), 10)).isZero();
        Files.setLastModifiedTime(recentPath, FileTime.from(Instant.now().minus(Duration.ofHours(25))));
        assertThat(worker().reconcileOrphans(Duration.ofHours(24), 10)).isEqualTo(1);
        assertThat(recentPath).doesNotExist();
    }

    private FileStorageService.StoredFile upload(String name) {
        return storage.store(new MockMultipartFile(
            "file", name, "text/plain", ("synthetic-" + UUID.randomUUID()).getBytes(StandardCharsets.UTF_8)));
    }

    private JsonNode runChild(String nonce, String mode, String label) throws Exception {
        String java = Path.of(System.getProperty("java.home"), "bin",
            System.getProperty("os.name").startsWith("Windows") ? "java.exe" : "java").toString();
        String classpath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        Path log = storageRoot.resolve(label + ".log");
        Process child = new ProcessBuilder(java, "-cp", classpath,
            DocumentCleanupRecoveryProcess.class.getName(), storageRoot.toRealPath().toString(), nonce, mode, label)
            .redirectErrorStream(true).redirectOutput(log.toFile()).start();
        ownedChildren.add(child);
        boolean exited = child.waitFor(40, TimeUnit.SECONDS);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("label", label);
        result.put("pid", child.pid());
        result.put("exitedWithinTimeout", exited);
        if (exited) result.put("exitCode", child.exitValue());
        childResults.add(result);
        if (evidenceDirectory != null) {
            Files.copy(log, evidenceDirectory.resolve(label + ".log"));
        }
        assertThat(exited).as("owned child " + label + " must exit").isTrue();
        assertThat(child.exitValue()).as("owned child " + label + " exit code; see " + log).isZero();
        Path receiptPath = storageRoot.resolve(label + ".json");
        JsonNode receipt = JSON.readTree(receiptPath.toFile());
        assertThat(receipt.path("pid").asLong()).isEqualTo(child.pid()).isNotEqualTo(ProcessHandle.current().pid());
        assertThat(receipt.path("parentPid").asLong()).isEqualTo(ProcessHandle.current().pid());
        assertThat(receipt.path("schema").asText()).isEqualTo(schema);
        if (evidenceDirectory != null) {
            Files.copy(receiptPath, evidenceDirectory.resolve(label + ".json"));
        }
        return receipt;
    }

    private DocumentFileCleanupService worker() {
        return new DocumentFileCleanupService(
            jdbc, storage, manager, new FileReferenceLockService(jdbc, storage));
    }

    private String persistIntent(String path) {
        String id = UUID.randomUUID().toString();
        new TransactionTemplate(manager).executeWithoutResult(status -> jdbc.update(
            "INSERT INTO document_file_cleanup(id, file_path) VALUES (?, ?)", id, path));
        return id;
    }

    private void makeDue(String id) {
        jdbc.update("UPDATE document_file_cleanup SET next_attempt_at = CURRENT_TIMESTAMP WHERE id = ?", id);
    }
}
