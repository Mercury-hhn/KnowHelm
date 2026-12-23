package com.example.learning.modules.learn.service;

import com.example.learning.AbstractIntegrationTest;
import com.example.learning.modules.learn.entity.LearningPath;
import com.example.learning.modules.learn.mapper.LearningPathMapper;
import com.example.learning.modules.learn.mapper.LearningPathProgressMapper;
import com.example.learning.modules.profile.entity.UserProfile;
import com.example.learning.modules.profile.service.ProfileService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.core.io.ClassPathResource;

import java.nio.charset.StandardCharsets;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;

/** Real PostgreSQL assertions; migration upgrade fixtures use only transaction-local temporary tables. */
class LearningPathRerankPostgresIntegrationTest extends AbstractIntegrationTest {
    @Autowired private LearningPathService service;
    @Autowired @Qualifier("learningPathRerankExecutor") private ThreadPoolTaskExecutor rerankExecutor;
    @Autowired private LearningPathMapper paths;
    @Autowired private LearningPathProgressMapper progress;
    @Autowired private LearningPathRerankWriter writer;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager transactionManager;
    @MockBean private ProfileService profiles;

    private Long userId;
    private Long courseId;
    private Long easySection;
    private Long hardSection;
    private TransactionTemplate transaction;
    private CountDownLatch workerStarted;
    private CountDownLatch releaseWorker;

    @BeforeEach
    void fixture() throws Exception {
        try (var connection = jdbc.getDataSource().getConnection()) {
            assertThat(connection.getMetaData().getDatabaseProductName()).isEqualTo("PostgreSQL");
        }
        assertThat(rerankExecutor.getThreadPoolExecutor().isShutdown()).isFalse();
        assertThat(rerankExecutor.getThreadNamePrefix()).isEqualTo("learning-path-rerank-");
        transaction = new TransactionTemplate(transactionManager);
        String key = "path_pg_" + UUID.randomUUID();
        userId = jdbc.queryForObject("""
            INSERT INTO users(username, email, role, created_at)
            VALUES (?, ?, 'STUDENT', now()) RETURNING id
            """, Long.class, key, key + "@example.com");
        courseId = jdbc.queryForObject("INSERT INTO course(title, created_at) VALUES (?, now()) RETURNING id",
            Long.class, key);
        hardSection = section("Hard", 1, 5);
        easySection = section("Easy", 2, 1);
        workerStarted = new CountDownLatch(1);
        releaseWorker = new CountDownLatch(1);
        var calls = new AtomicInteger();
        var profile = new UserProfile();
        profile.setPreferredDifficulty("easy");
        doAnswer(invocation -> {
            if (calls.incrementAndGet() > 1) {
                workerStarted.countDown();
                if (!releaseWorker.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Test worker release timed out");
                }
            }
            return profile;
        }).when(profiles).getOrCreateUserProfile(anyLong());
    }

    @AfterEach
    void cleanupOnlyOwnedFixture() throws Exception {
        if (releaseWorker != null) {
            releaseWorker.countDown();
        }
        // A worker may still be finishing; deletion and the writer use the same path row lock.
        if (courseId != null) {
            jdbc.update("DELETE FROM learning_path WHERE course_id = ?", courseId);
            jdbc.update("DELETE FROM knowledge_point WHERE course_id = ?", courseId);
            jdbc.update("DELETE FROM section WHERE course_id = ?", courseId);
            jdbc.update("DELETE FROM course WHERE id = ?", courseId);
        }
        if (userId != null) {
            jdbc.update("DELETE FROM users WHERE id = ?", userId);
        }
    }

    @Test
    void rolledBackCreationNeverStartsWorkerOrPersistsPath() {
        transaction.executeWithoutResult(status -> {
            service.generatePath(userId, courseId);
            assertThat(workerStarted.getCount()).isEqualTo(1);
            status.setRollbackOnly();
        });
        assertThat(workerStarted.getCount()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM learning_path WHERE course_id = ?",
            Long.class, courseId)).isZero();
    }

    @Test
    void forwardMigrationBackfillsExistingRowsAndEnforcesVersionDefault() throws Exception {
        assertThat(jdbc.queryForObject("""
            SELECT atttypid = 'integer'::regtype AND attnotnull
              FROM pg_attribute
             WHERE attrelid = 'learning_path_progress'::regclass AND attname = 'version'
            """, Boolean.class)).isTrue();
        String migration;
        try (var input = new ClassPathResource("db/migration/V32__learning_path_progress_version.sql").getInputStream()) {
            migration = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        transaction.executeWithoutResult(status -> {
            // Session-local fixture shadows the production table only within this transaction.
            // It verifies upgrade of pre-existing data without altering application schema/history.
            jdbc.execute("CREATE TEMP TABLE learning_path_progress (id INTEGER PRIMARY KEY) ON COMMIT DROP");
            jdbc.update("INSERT INTO learning_path_progress(id) VALUES (1)");
            jdbc.execute(migration);
            assertThat(jdbc.queryForObject("SELECT version FROM learning_path_progress WHERE id = 1", Integer.class))
                .isZero();
            jdbc.update("INSERT INTO learning_path_progress(id) VALUES (2)");
            assertThat(jdbc.queryForObject("SELECT version FROM learning_path_progress WHERE id = 2", Integer.class))
                .isZero();
            assertThat(jdbc.queryForObject("""
                SELECT atttypid = 'integer'::regtype AND attnotnull
                  FROM pg_attribute
                 WHERE attrelid = 'pg_temp.learning_path_progress'::regclass AND attname = 'version'
                """, Boolean.class)).isTrue();
        });
    }

    @Test
    void committedWorkerPersistsJsonbAndMergesProgressMadeDuringComputation() throws Exception {
        LearningPath baseline = transaction.execute(status -> {
            LearningPath path = service.generatePath(userId, courseId);
            assertThat(workerStarted.getCount()).isEqualTo(1);
            return path;
        });
        assertThat(workerStarted.await(5, TimeUnit.SECONDS)).isTrue();
        service.updateProgress(baseline.getId(), hardSection, "IN_PROGRESS", 70);
        service.updateProgress(baseline.getId(), hardSection, "COMPLETED", 93);
        assertThat(jdbc.queryForObject("SELECT version FROM learning_path_progress WHERE path_id = ? AND section_id = ?",
            Integer.class, baseline.getId(), hardSection)).isEqualTo(2);
        releaseWorker.countDown();
        LearningPath persisted = awaitReason(baseline.getId());
        assertThat(persisted.getAiConfidence()).isEqualTo(0.75);
        assertThat(persisted.getCompletedPoints()).isEqualTo(1);
        assertThat(persisted.getStatus()).isEqualTo("ACTIVE");
        var nodes = objectMapper.readTree(persisted.getPathData());
        assertThat(nodes.get(0).get("sectionId").asLong()).isEqualTo(easySection);
        assertThat(nodes.get(1).get("sectionId").asLong()).isEqualTo(hardSection);
        assertThat(nodes.get(1).get("completed").asBoolean()).isTrue();
        assertThat(jdbc.queryForObject("SELECT jsonb_typeof(path_data) FROM learning_path WHERE id = ?",
            String.class, baseline.getId())).isEqualTo("array");
        assertThat(jdbc.queryForObject("SELECT score FROM learning_path_progress WHERE path_id = ? AND section_id = ?",
            Integer.class, baseline.getId(), hardSection)).isEqualTo(93);
    }

    @Test
    void concurrentProgressUpdatesSerializeAndStaleVersionCannotOverwriteWinner() throws Exception {
        LearningPath baseline = service.generatePath(userId, courseId);
        assertThat(workerStarted.await(5, TimeUnit.SECONDS)).isTrue();
        var stale = progress.findByPath(baseline.getId()).stream()
            .filter(node -> node.getSectionId().equals(hardSection)).findFirst().orElseThrow();
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> {
                start.await();
                service.updateProgress(baseline.getId(), hardSection, "COMPLETED", 81);
                return null;
            });
            var second = pool.submit(() -> {
                start.await();
                service.updateProgress(baseline.getId(), hardSection, "COMPLETED", 92);
                return null;
            });
            start.countDown();
            first.get(5, TimeUnit.SECONDS);
            second.get(5, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
            assertThat(pool.awaitTermination(5, TimeUnit.SECONDS)).isTrue();
        }
        var winner = progress.findByPath(baseline.getId()).stream()
            .filter(node -> node.getSectionId().equals(hardSection)).findFirst().orElseThrow();
        assertThat(winner.getVersion()).isEqualTo(2);
        assertThat(winner.getScore()).isIn(81, 92);
        stale.setStatus("PENDING");
        stale.setScore(0);
        assertThat(progress.updateProgressIfVersionMatches(stale)).isZero();
        var retained = progress.selectById(winner.getId());
        assertThat(retained.getVersion()).isEqualTo(2);
        assertThat(retained.getScore()).isEqualTo(winner.getScore());
        assertThat(retained.getStatus()).isEqualTo("COMPLETED");
        releaseWorker.countDown();
        LearningPath persisted = awaitReason(baseline.getId());
        assertThat(persisted.getCompletedPoints()).isEqualTo(1);
        assertThat(objectMapper.readTree(persisted.getPathData()).get(1).get("completed").asBoolean()).isTrue();
    }

    @Test
    void abandonedAndUserReplacedPathsRejectStaleComputedResultInDatabase() throws Exception {
        // Direct writer calls make the exact stale-result race deterministic with real row locks/JSONB.
        releaseWorker.countDown();
        LearningPath baseline = transaction.execute(status -> {
            LearningPath path = service.generatePath(userId, courseId);
            status.setRollbackOnly();
            return path;
        });
        baseline.setId(null);
        paths.insertPath(baseline);
        String original = paths.selectById(baseline.getId()).getPathData();
        jdbc.update("UPDATE learning_path SET status = 'ABANDONED' WHERE id = ?", baseline.getId());
        assertThat(writer.persist(baseline, java.util.List.of(), "stale", 0.9)).isFalse();
        assertThat(paths.selectById(baseline.getId()).getPathData()).isEqualTo(original);
        jdbc.update("UPDATE learning_path SET status = 'ACTIVE', path_type = 'CUSTOM' WHERE id = ?", baseline.getId());
        assertThat(writer.persist(baseline, java.util.List.of(), "stale", 0.9)).isFalse();
        assertThat(paths.selectById(baseline.getId()).getAiReason()).isNull();
    }

    private Long section(String title, int sort, int difficulty) {
        Long id = jdbc.queryForObject("""
            INSERT INTO section(course_id, title, sort, created_at) VALUES (?, ?, ?, now()) RETURNING id
            """, Long.class, courseId, title, sort);
        jdbc.update("""
            INSERT INTO knowledge_point(course_id, section_id, name, difficulty, estimated_minutes)
            VALUES (?, ?, ?, ?, 10)
            """, courseId, id, title, difficulty);
        return id;
    }

    private LearningPath awaitReason(Long id) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        LearningPath path;
        do {
            path = paths.selectById(id);
            if (path.getAiReason() != null) {
                return path;
            }
            Thread.sleep(20);
        } while (System.nanoTime() < deadline);
        throw new AssertionError("Committed AI result was not persisted before timeout");
    }
}
