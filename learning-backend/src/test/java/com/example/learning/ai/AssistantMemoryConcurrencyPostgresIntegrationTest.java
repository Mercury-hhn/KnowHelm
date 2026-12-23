package com.example.learning.ai;

import com.example.learning.AbstractIntegrationTest;
import com.example.learning.common.exception.BizException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AssistantMemoryConcurrencyPostgresIntegrationTest extends AbstractIntegrationTest {

    @Autowired private AssistantMemoryService service;
    @Autowired private AssistantSessionService sessions;
    @Autowired private AssistantMemoryMapper memories;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager transactionManager;

    private TransactionTemplate transaction;
    private long userId;
    private long courseId;
    private long sessionId;
    private long memoryId;

    @BeforeEach
    void createOwnedFixture() {
        transaction = new TransactionTemplate(transactionManager);
        transaction.executeWithoutResult(status -> {
            userId = jdbc.queryForObject("""
                INSERT INTO users(username,password_hash,role,created_at)
                VALUES (?,'noop','STUDENT',now()) RETURNING id
                """, Long.class, "memory_pg_" + UUID.randomUUID());
            courseId = jdbc.queryForObject("""
                INSERT INTO course(title,status,created_at)
                VALUES ('Memory concurrency',1,now()) RETURNING id
                """, Long.class);
            jdbc.update("INSERT INTO enroll(user_id,course_id,created_at) VALUES (?,?,now())", userId, courseId);
            sessionId = jdbc.queryForObject("""
                INSERT INTO ai_assistant_session(user_id,title,created_at,updated_at)
                VALUES (?,'Memory source',now(),now()) RETURNING id
                """, Long.class, userId);
            var suggestion = service.createSuggestion(userId, new AiController.AssistantMemoryCreateRequest(
                "account", null, "Prefer worked examples", sessionId, null, null, false));
            memoryId = suggestion.id();
            service.confirm(userId, memoryId);
        });
    }

    @AfterEach
    void removeOnlyOwnedFixture() {
        transaction.executeWithoutResult(status -> {
            jdbc.update("DELETE FROM ai_assistant_memory_usage WHERE user_id=?", userId);
            jdbc.update("DELETE FROM ai_assistant_memory WHERE user_id=?", userId);
            jdbc.update("DELETE FROM ai_assistant_session WHERE user_id=?", userId);
            jdbc.update("DELETE FROM enroll WHERE user_id=?", userId);
            jdbc.update("DELETE FROM course WHERE id=?", courseId);
            jdbc.update("DELETE FROM users WHERE id=?", userId);
        });
    }

    @Test
    void editWaitsForUsageAndPreservesCommittedCountAndTimestamp() throws Exception {
        var edited = afterConcurrentCommit(
            () -> assertThat(service.buildPromptContext(userId, null, sessionId, "usage-before-edit"))
                .contains("Prefer worked examples"),
            () -> service.update(userId, memoryId,
                new AiController.AssistantMemoryUpdateRequest(null, null, "Prefer concise examples", null)));

        var persisted = memories.selectById(memoryId);
        assertThat(edited.content()).isEqualTo("Prefer concise examples");
        assertThat(persisted.getUseCount()).isEqualTo(1);
        assertThat(persisted.getLastUsedAt()).isNotNull();
        assertThat(usageCount()).isEqualTo(1L);
    }

    @Test
    void deletionWaitsForUsageAndKeepsItsAudit() throws Exception {
        afterConcurrentCommit(
            () -> service.buildPromptContext(userId, null, sessionId, "usage-before-delete"),
            () -> { service.delete(userId, memoryId); return null; });

        var persisted = memories.selectById(memoryId);
        assertThat(persisted.getStatus()).isEqualTo("deleted");
        assertThat(persisted.getDeletedAt()).isNotNull();
        assertThat(persisted.getUseCount()).isEqualTo(1);
        assertThat(persisted.getLastUsedAt()).isNotNull();
        assertThat(usageCount()).isEqualTo(1L);
        assertThat(service.buildPromptContext(userId, null, null, null)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void stalePromptSnapshotIsRejectedAfterContentOrScopeEdit(boolean changeScope) throws Exception {
        String prompt = afterConcurrentCommit(
            () -> service.update(userId, memoryId, new AiController.AssistantMemoryUpdateRequest(
                changeScope ? "course" : "account", changeScope ? courseId : null,
                changeScope ? null : "Prefer concise examples", null)),
            () -> service.buildPromptContext(userId, null, null, null));

        assertThat(prompt).isEmpty();
        assertThat(memories.selectById(memoryId).getUseCount()).isZero();
        assertThat(usageCount()).isZero();
        String current = service.buildPromptContext(userId, changeScope ? courseId : null, null, null);
        assertThat(current).contains(changeScope ? "Prefer worked examples" : "Prefer concise examples");
        assertThat(memories.selectById(memoryId).getUseCount()).isEqualTo(1);
        assertThat(usageCount()).isEqualTo(1L);
    }

    @Test
    void scopedClearRechecksMovedMemoryAfterLockWait() throws Exception {
        int cleared = afterConcurrentCommit(
            () -> service.update(userId, memoryId,
                new AiController.AssistantMemoryUpdateRequest("course", courseId, null, null)),
            () -> service.clear(userId, null, "account"));

        assertThat(cleared).isZero();
        var persisted = memories.selectById(memoryId);
        assertThat(persisted.getScopeType()).isEqualTo("course");
        assertThat(persisted.getCourseId()).isEqualTo(courseId);
        assertThat(persisted.getDeletedAt()).isNull();
        assertThat(service.clear(userId, courseId, "course")).isEqualTo(1);
        assertThat(service.clear(userId, courseId, "course")).isZero();
    }

    @Test
    void statusEditDoesNotRestoreDeletedSourceSession() throws Exception {
        var updated = afterConcurrentCommit(
            () -> sessions.deleteSession(userId, sessionId),
            () -> service.updateStatus(userId, memoryId, "deactivated"));

        assertThat(updated.sourceSessionId()).isNull();
        var persisted = memories.selectById(memoryId);
        assertThat(persisted.getSourceSessionId()).isNull();
        assertThat(persisted.getContent()).isEqualTo("Prefer worked examples");
        assertThat(persisted.getStatus()).isEqualTo("deactivated");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void auditAndSessionDeletionSerializeOnTheParentWithoutDeadlock(boolean deleteFirst) throws Exception {
        if (deleteFirst) {
            assertThatThrownBy(() -> afterConcurrentCommit(
                () -> sessions.deleteSession(userId, sessionId),
                () -> service.buildPromptContext(userId, null, sessionId, "deleted-anchor")))
                .hasRootCauseInstanceOf(BizException.class)
                .hasRootCauseMessage("记忆审计会话不存在");
            assertThat(usageCount()).isZero();
            assertThat(memories.selectById(memoryId).getUseCount()).isZero();
        } else {
            afterConcurrentCommit(
                () -> service.buildPromptContext(userId, null, sessionId, "retained-audit"),
                () -> { sessions.deleteSession(userId, sessionId); return null; });
            assertThat(usageCount()).isEqualTo(1L);
            assertThat(memories.selectById(memoryId).getUseCount()).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT session_id FROM ai_assistant_memory_usage WHERE memory_id=?",
                Long.class, memoryId)).isNull();
        }
        assertThat(memories.selectById(memoryId).getSourceSessionId()).isNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM ai_assistant_session WHERE id=?",
            Long.class, sessionId)).isZero();
    }

    @Test
    void overlappingFirstTurnSuggestionsReuseOneMemory() throws Exception {
        var firstId = new AtomicLong();
        var suggestions = afterConcurrentCommit(
            () -> {
                var first = service.suggestFromChatTurn(userId, courseId,
                    "Please remember: I prefer worked examples", sessionId, "same-source-turn");
                assertThat(first).hasSize(1);
                firstId.set(first.get(0).id());
            },
            () -> service.suggestFromChatTurn(userId, courseId,
                "Please remember: I prefer worked examples", sessionId, "same-source-turn"));

        assertThat(suggestions).hasSize(1);
        assertThat(suggestions.get(0).id()).isEqualTo(firstId.get());
        assertThat(suggestions.get(0).status()).isEqualTo("suggestion");
        assertThat(jdbc.queryForObject("""
            SELECT count(*) FROM ai_assistant_memory
            WHERE user_id=? AND source_session_id=? AND source_turn_id='same-source-turn'
            """, Long.class, userId, sessionId)).isEqualTo(1L);
    }

    private long usageCount() {
        return jdbc.queryForObject("SELECT count(*) FROM ai_assistant_memory_usage WHERE memory_id=?",
            Long.class, memoryId);
    }

    private <T> T afterConcurrentCommit(Runnable firstOperation, Supplier<T> secondOperation) throws Exception {
        var executor = Executors.newFixedThreadPool(2);
        var firstWritten = new CountDownLatch(1);
        var releaseCommit = new CountDownLatch(1);
        var secondStarted = new CountDownLatch(1);
        var secondPid = new AtomicInteger();
        try {
            var first = executor.submit(() -> transaction.executeWithoutResult(status -> {
                firstOperation.run();
                firstWritten.countDown();
                await(releaseCommit);
            }));
            assertThat(firstWritten.await(10, TimeUnit.SECONDS)).isTrue();
            var second = executor.submit(() -> transaction.execute(status -> {
                secondPid.set(jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
                secondStarted.countDown();
                return secondOperation.get();
            }));
            assertThat(secondStarted.await(10, TimeUnit.SECONDS)).isTrue();
            boolean waiting = false;
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (!waiting && System.nanoTime() < deadline) {
                waiting = Boolean.TRUE.equals(jdbc.queryForObject("""
                    SELECT EXISTS (SELECT 1 FROM pg_stat_activity WHERE pid=? AND wait_event_type='Lock')
                    """, Boolean.class, secondPid.get()));
                if (!waiting) Thread.sleep(25);
            }
            assertThat(waiting).as("second operation waits on the uncommitted lifecycle write").isTrue();
            assertThat(second.isDone()).isFalse();
            releaseCommit.countDown();
            first.get(10, TimeUnit.SECONDS);
            return second.get(10, TimeUnit.SECONDS);
        } finally {
            releaseCommit.countDown();
            executor.shutdownNow();
            assertThat(executor.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(20, TimeUnit.SECONDS)) throw new IllegalStateException("Timed out waiting for commit");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while coordinating memory writes", interrupted);
        }
    }
}
