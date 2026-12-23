package com.example.learning.storage;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.unit.DataSize;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Test-only independent JVM. It never starts the application or a scheduler, and
 * may operate only on the parent's explicitly owned schema and TempDir files.
 */
public final class DocumentCleanupRecoveryProcess {
    private static final ObjectMapper JSON = new ObjectMapper();

    private DocumentCleanupRecoveryProcess() {
    }

    public static void main(String[] arguments) {
        try {
            run(arguments);
        } catch (Throwable failure) {
            // Do not print datasource configuration or credential-bearing errors.
            System.err.println("Cleanup recovery child failed: " + failure.getClass().getSimpleName());
            System.exit(2);
        }
    }

    private static void run(String[] arguments) throws Exception {
        require(arguments.length == 4, "Expected root, nonce, mode and receipt label");
        Path root = Path.of(arguments[0]).toAbsolutePath().normalize();
        require(!Files.isSymbolicLink(root) && root.toRealPath().equals(root), "Invalid owned root");
        String mode = arguments[2];
        String label = arguments[3];
        require(mode.equals("enqueue-exit") || mode.equals("retry"), "Invalid child mode");
        require(label.matches("[A-E]-[a-z-]+"), "Invalid receipt label");
        JsonNode owner = JSON.readTree(root.resolve("process-owner.json").toFile());
        require(owner.path("nonce").asText().equals(arguments[1]), "Ownership nonce mismatch");
        require(owner.path("root").asText().equals(root.toString()), "Ownership path mismatch");
        require(ProcessHandle.current().parent().orElseThrow().pid() == owner.path("parentPid").asLong(),
            "Ownership parent mismatch");
        String schema = owner.path("schema").asText();
        require(schema.matches("be04_cleanup_[a-f0-9]{32}"), "Invalid owned schema");
        List<String> paths = new ArrayList<>();
        owner.path("paths").elements().forEachRemaining(value -> paths.add(value.asText()));
        require(paths.size() == 4 && paths.stream().distinct().count() == 4, "Invalid owned files");
        for (String path : paths) {
            require(path.matches("\\d{4}-\\d{2}-\\d{2}/[a-f0-9]{32}\\.txt"), "Invalid synthetic file path");
            Path resolved = root.resolve(path).normalize();
            require(resolved.startsWith(root) && !Files.isSymbolicLink(resolved)
                && resolved.getParent().toRealPath().equals(resolved.getParent()), "Unowned file path");
        }

        String configuredUrl = System.getenv().getOrDefault("TEST_DB_URL", "");
        require(configuredUrl.startsWith("jdbc:postgresql:"), "Explicit isolated database required");
        URI address = URI.create(configuredUrl.substring("jdbc:".length()));
        require(("127.0.0.1".equals(address.getHost()) || "localhost".equals(address.getHost()))
            && address.getPort() > 0 && address.getPort() != 5432
            && address.getPath().matches("/learning_(core|test|smoke)_[a-zA-Z0-9_]+"),
            "Unowned database address");
        var source = new DriverManagerDataSource(
            configuredUrl.split("\\?", 2)[0] + "?currentSchema=" + schema,
            System.getenv().getOrDefault("TEST_DB_USERNAME", "postgres"),
            System.getenv().getOrDefault("TEST_DB_PASSWORD", ""));
        JdbcTemplate jdbc = new JdbcTemplate(source);
        require(schema.equals(jdbc.queryForObject("SELECT current_schema()", String.class)),
            "Schema mismatch");
        require(("{" + schema + "}").equals(
            jdbc.queryForObject("SELECT current_schemas(false)::text", String.class)), "Search path mismatch");
        require(Integer.valueOf(8).equals(jdbc.queryForObject(
            "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = ?", Integer.class, schema)),
            "Owned schema table count mismatch");
        var manager = new DataSourceTransactionManager(source);
        var storage = new FileStorageService(root.toString(), "/files/", DataSize.ofMegabytes(1));
        var cleanup = new DocumentFileCleanupService(
            jdbc, storage, manager, new FileReferenceLockService(jdbc, storage));

        if (mode.equals("enqueue-exit")) {
            new TransactionTemplate(manager).executeWithoutResult(status -> {
                paths.forEach(cleanup::enqueueAfterCommit);
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        try {
                            writeReceipt(root, label, mode, schema, paths, jdbc, "committed-before-afterCompletion");
                        } catch (Exception failure) {
                            throw new IllegalStateException("Unable to record committed state", failure);
                        }
                        // Normal process exit after the real commit, before the production
                        // afterCompletion cleanup callbacks. This is not a simulated kill.
                        System.exit(0);
                    }

                    @Override
                    public void afterCompletion(int completionStatus) {
                        try {
                            Files.writeString(root.resolve("after-completion-sentinel"), "unexpected",
                                StandardOpenOption.CREATE_NEW);
                        } catch (Exception failure) {
                            throw new IllegalStateException("Unable to record unexpected callback", failure);
                        }
                    }
                });
            });
            throw new IllegalStateException("Enqueue process unexpectedly returned past commit");
        }
        cleanup.retryPending();
        writeReceipt(root, label, mode, schema, paths, jdbc, "manual-retry-complete");
    }

    private static void writeReceipt(Path root, String label, String mode, String schema,
                                     List<String> paths, JdbcTemplate jdbc, String phase) throws Exception {
        Map<String, Object> receipt = new LinkedHashMap<>();
        receipt.put("pid", ProcessHandle.current().pid());
        receipt.put("parentPid", ProcessHandle.current().parent().orElseThrow().pid());
        receipt.put("processStartedAt", ProcessHandle.current().info().startInstant().orElseThrow().toString());
        receipt.put("recordedAt", Instant.now().toString());
        receipt.put("mode", mode);
        receipt.put("phase", phase);
        receipt.put("schema", schema);
        receipt.put("root", root.toString());
        receipt.put("queue", jdbc.queryForList("""
            SELECT id, file_path, attempts, next_attempt_at::text AS next_attempt_at, last_error
            FROM document_file_cleanup ORDER BY file_path
            """));
        List<Map<String, Object>> files = new ArrayList<>();
        for (String relative : paths) {
            Path path = root.resolve(relative);
            Map<String, Object> file = new LinkedHashMap<>();
            file.put("path", relative);
            file.put("exists", Files.exists(path, LinkOption.NOFOLLOW_LINKS));
            file.put("directory", Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS));
            if (Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                file.put("sha256", HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path))));
            }
            files.add(file);
        }
        receipt.put("files", files);
        Files.write(root.resolve(label + ".json"), JSON.writerWithDefaultPrettyPrinter().writeValueAsBytes(receipt),
            StandardOpenOption.CREATE_NEW);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
