package com.example.learning.modules.podcast;

import cn.xfyun.api.TtsClient;
import cn.xfyun.service.tts.AbstractTtsWebSocketListener;
import com.example.learning.modules.admin.service.AdminSettingsService;
import com.example.learning.storage.DocumentFileCleanupService;
import com.example.learning.storage.FileReferenceLockService;
import com.example.learning.storage.FileStorageService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.unit.DataSize;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/** Owned private PG schema, real transactions/files, local SDK callbacks; never a remote TTS request. */
class PodcastAudioLifecyclePostgresTest {
    @TempDir Path files;
    JdbcTemplate admin;
    FaultJdbc jdbc;
    DataSourceTransactionManager manager;
    FileStorageService storage;
    DocumentFileCleanupService cleanup;
    PodcastService service;
    AnnotationConfigApplicationContext context;
    String schema;
    Thread worker;
    TtsClient tts;
    final AtomicInteger clientsCreated = new AtomicInteger();
    final AtomicReference<Throwable> workerFailure = new AtomicReference<>();

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    static class Transactions { }

    static class FaultJdbc extends JdbcTemplate {
        boolean loseCompletionResponse;
        boolean failCommittedReadback;
        final ThreadLocal<Boolean> completionIssued = ThreadLocal.withInitial(() -> false);
        CountDownLatch terminalWriteEntered;
        CountDownLatch releaseTerminalWrite;
        FaultJdbc(DriverManagerDataSource source) { super(source); }
        @Override public int update(String sql, Object... args) {
            if (terminalWriteEntered != null && sql.contains("SET status = ?")
                && args.length > 0 && "failed".equals(args[0])) {
                terminalWriteEntered.countDown();
                try {
                    if (!releaseTerminalWrite.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("synthetic terminal write release timed out");
                    }
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("synthetic terminal write interrupted", error);
                }
            }
            int updated = super.update(sql, args);
            if (sql.contains("SET status = 'completed'")) completionIssued.set(true);
            return updated;
        }
        @Override public <T> T queryForObject(String sql, Class<T> type, Object... args) {
            if (failCommittedReadback && sql.contains("status = 'completed' AND audio_url")) {
                throw new DataAccessResourceFailureException("synthetic readback unavailable");
            }
            return super.queryForObject(sql, type, args);
        }
    }

    @BeforeEach
    void fixture() {
        String url = System.getenv().getOrDefault("TEST_DB_URL", "");
        URI address = URI.create(url.substring("jdbc:".length()));
        assertThat(address.getHost()).isEqualTo("127.0.0.1");
        assertThat(address.getPort()).isEqualTo(55438);
        assertThat(address.getPath()).isEqualTo("/learning_core_20261030");
        String base = url.split("\\?", 2)[0];
        String user = System.getenv().getOrDefault("TEST_DB_USERNAME", "postgres");
        String password = System.getenv().getOrDefault("TEST_DB_PASSWORD", "");
        admin = new JdbcTemplate(new DriverManagerDataSource(base, user, password));
        assertThat(admin.queryForObject("SHOW data_directory", String.class))
            .isEqualTo("/home/mhr5933/xuexitong-core-20261030/pg");
        schema = "podcast_audio_" + UUID.randomUUID().toString().replace("-", "");
        admin.execute("CREATE SCHEMA " + schema);
        var source = new DriverManagerDataSource(base + "?currentSchema=" + schema, user, password);
        jdbc = new FaultJdbc(source);
        manager = new DataSourceTransactionManager(source) {
            @Override protected void doCommit(DefaultTransactionStatus tx) {
                boolean completion = jdbc.completionIssued.get();
                jdbc.completionIssued.remove();
                super.doCommit(tx);
                if (completion && jdbc.loseCompletionResponse) {
                    jdbc.loseCompletionResponse = false;
                    throw new TransactionSystemException("synthetic acknowledgement lost after actual commit");
                }
            }
            @Override protected void doRollback(DefaultTransactionStatus tx) {
                jdbc.completionIssued.remove();
                super.doRollback(tx);
            }
        };
        for (String table : List.of("podcast", "knowledge_asset", "qa_chunk")) {
            jdbc.execute("CREATE TABLE " + table + " AS SELECT * FROM public." + table + " WITH NO DATA");
        }
        jdbc.execute("ALTER TABLE podcast ADD PRIMARY KEY(id)");
        for (String projection : List.of("document:file_path,file_url", "resource:url", "course:cover", "submission:attachment", "users:avatar")) {
            String[] parts = projection.split(":");
            jdbc.execute("CREATE TABLE " + parts[0] + " AS SELECT " + parts[1] + " FROM public." + parts[0] + " WITH NO DATA");
        }
        jdbc.execute("CREATE TABLE document_file_cleanup (LIKE public.document_file_cleanup INCLUDING ALL)");
        storage = spy(new FileStorageService(files.toString(), "/files/", DataSize.ofMegabytes(1)));
        cleanup = new DocumentFileCleanupService(jdbc, storage, manager, new FileReferenceLockService(jdbc, storage));
        var settings = mock(AdminSettingsService.class);
        when(settings.isAiEnabled()).thenReturn(true);
        tts = mock(TtsClient.class);
        context = new AnnotationConfigApplicationContext();
        context.register(Transactions.class);
        context.registerBean("transactionManager", DataSourceTransactionManager.class, () -> manager);
        context.registerBean(PodcastAudioCompletionService.class, () -> new PodcastAudioCompletionService(
            jdbc, new FileReferenceLockService(jdbc, storage)));
        context.registerBean(PodcastService.class, () -> new PodcastService(jdbc, storage,
            emptyProvider(), emptyProvider(), emptyProvider(), settings) {
                @Override TtsClient buildTtsClient() {
                    clientsCreated.incrementAndGet();
                    return tts;
                }
            });
        context.refresh();
        service = context.getBean(PodcastService.class);
        ReflectionTestUtils.setField(service, "fileCleanup", cleanup);
        ReflectionTestUtils.setField(service, "ttsEnabled", true);
        ReflectionTestUtils.setField(service, "appId", "synthetic-no-network");
        ReflectionTestUtils.setField(service, "timeoutSeconds", 0);
    }

    @SuppressWarnings("unchecked")
    private static <T> ObjectProvider<T> emptyProvider() { return mock(ObjectProvider.class); }

    @AfterEach
    void removeFixture() throws Exception {
        if (worker != null && worker.isAlive()) {
            worker.interrupt(); worker.join(3000);
            assertThat(worker.isAlive()).isFalse();
        }
        if (context != null) context.close();
        if (schema != null) {
            assertThat(schema).matches("podcast_audio_[a-f0-9]{32}");
            admin.execute("DROP SCHEMA " + schema + " CASCADE");
            assertThat(admin.queryForObject("SELECT count(*) FROM pg_namespace WHERE nspname = ?", Long.class, schema)).isZero();
        }
    }

    void pending(long id) {
        jdbc.update("INSERT INTO podcast(id,user_id,title,script,status) VALUES (?,7,'synthetic','saved script','pending')", id);
    }
    long fileCount() throws Exception {
        try (var paths = Files.walk(files)) { return paths.filter(Files::isRegularFile).count(); }
    }
    String status(long id) { return jdbc.queryForObject("SELECT status FROM podcast WHERE id=?", String.class, id); }

    @Test
    void deletedOrTerminalJobsNeverContactTtsOrOverwriteTheirState() throws Exception {
        doAnswer(call -> { call.<AbstractTtsWebSocketListener>getArgument(1).onSuccess(new byte[32000]); return null; })
            .when(tts).send(anyString(), any());
        for (String state : List.of("completed", "failed", "script_only", "processing")) {
            pending(41); jdbc.update("UPDATE podcast SET status=? WHERE id=41", state);
            service.asyncGenerateAudio(41L, "saved script");
            assertThat(clientsCreated.get()).isZero();
            assertThat(status(41)).isEqualTo(state);
            jdbc.update("DELETE FROM podcast WHERE id=41");
        }
        service.asyncGenerateAudio(41L, "saved script");
        assertThat(clientsCreated.get()).isZero();
        assertThat(fileCount()).isZero();
    }

    @Test
    void successHasUnknownDurationAndRepeatedDeliveryDoesNotRegenerate() throws Exception {
        pending(41);
        doAnswer(call -> { call.<AbstractTtsWebSocketListener>getArgument(1).onSuccess(new byte[32000]); return null; })
            .when(tts).send(anyString(), any());
        service.asyncGenerateAudio(41L, "saved script");
        assertThat(status(41)).isEqualTo("completed");
        assertThat(jdbc.queryForObject("SELECT duration_seconds FROM podcast WHERE id=41", Integer.class)).isNull();
        String url = jdbc.queryForObject("SELECT audio_url FROM podcast WHERE id=41", String.class);
        service.asyncGenerateAudio(41L, "saved script");
        assertThat(clientsCreated.get()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT audio_url FROM podcast WHERE id=41", String.class)).isEqualTo(url);
        assertThat(fileCount()).isEqualTo(1);
        verify(tts).closeWebsocket();
    }

    @Test
    void lostDatabaseCompletionResponseDoesNotDeleteCommittedAudioOrMarkItFailed() throws Exception {
        pending(41); jdbc.loseCompletionResponse = true;
        doAnswer(call -> { call.<AbstractTtsWebSocketListener>getArgument(1).onSuccess(new byte[32000]); return null; })
            .when(tts).send(anyString(), any());
        service.asyncGenerateAudio(41L, "saved script");
        assertThat(status(41)).isEqualTo("completed");
        String url = jdbc.queryForObject("SELECT audio_url FROM podcast WHERE id=41", String.class);
        assertThat(storage.readStoredBytesByUrl(url)).hasSize(32000);
    }

    @Test
    void deletingDuringSynthesisClosesTheLocalClientAndRemovesDerivatives() throws Exception {
        pending(41);
        jdbc.update("INSERT INTO knowledge_asset(id,owner_id,podcast_id,asset_kind,title,text_content) VALUES (51,7,41,'PODCAST_SCRIPT','synthetic','private saved text')");
        jdbc.update("INSERT INTO qa_chunk(id,source,owner_id,content,meta) VALUES (61,'asset:51',7,'private saved text','{}')");
        jdbc.update("INSERT INTO qa_chunk(id,source,owner_id,content,meta) VALUES (62,'podcast:41',7,'legacy script','{}'), (63,'legacy-meta',7,'legacy metadata','{\"podcastId\":41}'), (64,'podcast:42',7,'another podcast','{}')");
        CountDownLatch entered = new CountDownLatch(1);
        AtomicBoolean closed = new AtomicBoolean();
        doAnswer(call -> { entered.countDown(); return null; }).when(tts).send(anyString(), any());
        doAnswer(call -> { closed.set(true); return null; }).when(tts).closeWebsocket();
        worker = new Thread(() -> {
            try { service.asyncGenerateAudio(41L, "saved script"); }
            catch (Throwable error) { workerFailure.set(error); }
        });
        worker.start();
        assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
        service.asyncGenerateAudio(41L, "duplicate delivery");
        assertThat(clientsCreated.get()).isEqualTo(1);
        service.deletePodcast(41L, 7L);
        worker.join(2000);
        assertThat(worker.isAlive()).as("deletion ends local synthesis without waiting for Provider timeout").isFalse();
        assertThat(workerFailure.get()).isNull();
        assertThat(closed.get()).isTrue();
        assertThat(fileCount()).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM podcast", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM knowledge_asset", Long.class)).isZero();
        assertThat(jdbc.queryForList("SELECT source FROM qa_chunk", String.class)).containsExactly("podcast:42");
    }

    @Test
    void unknownCompletionAndUnavailableReadbackRetainReferencedAudioViaDurableCleanup() throws Exception {
        pending(41); jdbc.loseCompletionResponse = true; jdbc.failCommittedReadback = true;
        doAnswer(call -> { call.<AbstractTtsWebSocketListener>getArgument(1).onSuccess(new byte[32000]); return null; })
            .when(tts).send(anyString(), any());
        service.asyncGenerateAudio(41L, "saved script");
        assertThat(status(41)).isEqualTo("completed");
        assertThat(fileCount()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM document_file_cleanup", Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT last_error FROM document_file_cleanup", String.class)).isEqualTo("File is still referenced");
        service.deletePodcast(41L, 7L);
        assertThat(fileCount()).isZero();
    }

    @Test
    void deletionRollbackDoesNotCancelTheRunningAttempt() throws Exception {
        pending(41);
        CountDownLatch entered = new CountDownLatch(1);
        AtomicReference<AbstractTtsWebSocketListener> callback = new AtomicReference<>();
        doAnswer(call -> { callback.set(call.getArgument(1)); entered.countDown(); return null; })
            .when(tts).send(anyString(), any());
        worker = new Thread(() -> {
            try { service.asyncGenerateAudio(41L, "saved script"); }
            catch (Throwable error) { workerFailure.set(error); }
        });
        worker.start(); assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
        new TransactionTemplate(manager).executeWithoutResult(tx -> {
            service.deletePodcast(41L, 7L);
            tx.setRollbackOnly();
        });
        verify(tts, never()).closeWebsocket();
        assertThat(status(41)).isEqualTo("processing");
        callback.get().onSuccess(new byte[32000]);
        worker.join(2000);
        assertThat(worker.isAlive()).isFalse();
        assertThat(workerFailure.get()).isNull();
        assertThat(status(41)).isEqualTo("completed");
        assertThat(fileCount()).isEqualTo(1);
    }

    @Test
    void deletedAfterAudioSaveQueuesCleanupAndCannotRecreatePodcast() throws Exception {
        pending(41);
        doAnswer(call -> { call.<AbstractTtsWebSocketListener>getArgument(1).onSuccess(new byte[32000]); return null; })
            .when(tts).send(anyString(), any());
        doAnswer(call -> {
            Object url = call.callRealMethod();
            service.deletePodcast(41L, 7L);
            return url;
        }).when(storage).saveBytes(any(), anyString(), anyString());
        service.asyncGenerateAudio(41L, "saved script");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM podcast", Long.class)).isZero();
        assertThat(fileCount()).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM document_file_cleanup", Long.class)).isZero();
    }

    @Test
    void providerAndFilesystemFailuresNeverReportCompletedAudio() throws Exception {
        pending(41);
        doAnswer(call -> { call.<AbstractTtsWebSocketListener>getArgument(1).onFail(null, new Exception("synthetic"), null); return null; })
            .when(tts).send(anyString(), any());
        service.asyncGenerateAudio(41L, "saved script");
        assertThat(status(41)).isEqualTo("failed");
        assertThat(fileCount()).isZero();
        pending(42);
        doAnswer(call -> { call.<AbstractTtsWebSocketListener>getArgument(1).onSuccess(new byte[32000]); return null; })
            .when(tts).send(anyString(), any());
        doThrow(new IllegalStateException("synthetic disk failure")).when(storage).saveBytes(any(), anyString(), anyString());
        service.asyncGenerateAudio(42L, "saved script");
        assertThat(status(42)).isEqualTo("failed");
        assertThat(fileCount()).isZero();
        verify(tts, times(2)).closeWebsocket();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void cleanupWaitsForUncommittedAudioReferenceBeforeDeciding(boolean commit) throws Exception {
        pending(41);
        jdbc.update("UPDATE podcast SET status='processing' WHERE id=41");
        String url = storage.saveBytes(new byte[32], "synthetic.mp3", "audio/mpeg");
        String path = storage.resolveOwnedRelativePathFromUrl(url).orElseThrow();
        var pool = Executors.newFixedThreadPool(2);
        var writerPid = new CompletableFuture<Integer>();
        CountDownLatch release = new CountDownLatch(1);
        try {
            var write = pool.submit(() -> new TransactionTemplate(manager).executeWithoutResult(tx -> {
                assertThat(context.getBean(PodcastAudioCompletionService.class).complete(41L, url)).isTrue();
                writerPid.complete(jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
                try { assertThat(release.await(10, TimeUnit.SECONDS)).isTrue(); }
                catch (InterruptedException error) { throw new RuntimeException(error); }
                if (!commit) tx.setRollbackOnly();
            }));
            int pid = writerPid.get(5, TimeUnit.SECONDS);
            var clean = pool.submit(() -> cleanup.enqueueForReferenceCheck(path));
            boolean blocked = false;
            long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (System.nanoTime() < until) {
                blocked = Boolean.TRUE.equals(jdbc.queryForObject("""
                    SELECT EXISTS (SELECT 1 FROM pg_stat_activity
                        WHERE ? = ANY(pg_blocking_pids(pid))
                          AND query LIKE 'SELECT pg_advisory_xact_lock%')
                    """, Boolean.class, pid));
                if (blocked) break;
                Thread.sleep(20);
            }
            assertThat(blocked).as("cleanup uses the same real transaction advisory lock").isTrue();
            assertThat(fileCount()).isEqualTo(1);
            release.countDown();
            write.get(5, TimeUnit.SECONDS);
            clean.get(5, TimeUnit.SECONDS);
            assertThat(fileCount()).isEqualTo(commit ? 1 : 0);
            assertThat(status(41)).isEqualTo(commit ? "completed" : "processing");
        } finally {
            release.countDown();
            pool.shutdown();
            assertThat(pool.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void gracefulShutdownSettlesQueuedJobsAndRejectsNewSynthesisWithoutLosingScripts() throws Exception {
        for (long id : List.of(41L, 42L, 43L, 44L)) pending(id);
        CountDownLatch entered = new CountDownLatch(2);
        doAnswer(call -> { entered.countDown(); return null; }).when(tts).send(anyString(), any());
        assertThat(service.submitAudio(41L, "one")).isTrue();
        assertThat(service.submitAudio(42L, "two")).isTrue();
        assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(service.submitAudio(43L, "queued")).isTrue();
        service.shutdown();
        assertThat(status(43)).isEqualTo("script_only");
        assertThat(service.submitAudio(44L, "rejected")).isFalse();
        assertThat(status(44)).isEqualTo("script_only");
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (System.nanoTime() < until && jdbc.queryForObject(
            "SELECT count(*) FROM podcast WHERE status IN ('pending','processing')", Long.class) > 0) Thread.sleep(20);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM podcast WHERE status IN ('pending','processing')", Long.class)).isZero();
        assertThat(jdbc.queryForList("SELECT script FROM podcast", String.class)).containsOnly("saved script");
        assertThat(fileCount()).isZero();
    }

    @Test
    void contextCloseWaitsForRunningJobToPersistItsTerminalState() throws Exception {
        pending(41);
        CountDownLatch entered = new CountDownLatch(1);
        jdbc.terminalWriteEntered = new CountDownLatch(1);
        jdbc.releaseTerminalWrite = new CountDownLatch(1);
        doAnswer(call -> { entered.countDown(); return null; }).when(tts).send(anyString(), any());
        var closer = Executors.newSingleThreadExecutor();
        try {
            assertThat(service.submitAudio(41L, "saved script")).isTrue();
            assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
            var closing = closer.submit(context::close);
            assertThat(jdbc.terminalWriteEntered.await(5, TimeUnit.SECONDS)).isTrue();
            assertThatThrownBy(() -> closing.get(150, TimeUnit.MILLISECONDS))
                .as("Spring destruction must wait for worker persistence before releasing dependencies")
                .isInstanceOf(TimeoutException.class);
            assertThat(status(41)).isEqualTo("processing");
            jdbc.releaseTerminalWrite.countDown();
            closing.get(5, TimeUnit.SECONDS);
            assertThat(status(41)).isEqualTo("failed");
            assertThat(fileCount()).isZero();
        } finally {
            jdbc.releaseTerminalWrite.countDown();
            closer.shutdown();
            assertThat(closer.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
            // Also settle the intentionally failing red run before dropping its private schema.
            var executor = (java.util.concurrent.ExecutorService)
                ReflectionTestUtils.getField(service, "executorService");
            assertThat(executor.awaitTermination(5, TimeUnit.SECONDS)).isTrue();
        }
    }
}
