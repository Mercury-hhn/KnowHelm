package com.example.learning.modules.work;

import com.example.learning.AbstractIntegrationTest;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.work.entity.Submission;
import com.example.learning.modules.peer.PeerReviewService;
import com.example.learning.modules.work.mapper.SubmissionMapper;
import com.example.learning.modules.work.service.AssignmentGradingSubService;
import com.example.learning.modules.work.service.AssignmentGradingSubService.GradeSnapshot;
import com.example.learning.modules.work.service.AssignmentSubmissionSubService;
import com.example.learning.storage.FileStorageService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AssignmentPostgresLifecycleIntegrationTest extends AbstractIntegrationTest {
    private static final Path STORAGE_ROOT = createStorageRoot();

    @Autowired private AssignmentSubmissionSubService submissionService;
    @Autowired private AssignmentGradingSubService gradingService;
    @Autowired private PeerReviewService peerReviews;
    @Autowired private SubmissionMapper submissions;
    @Autowired private FileStorageService storage;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private DataSource dataSource;

    private final List<String> attachmentPaths = new ArrayList<>();
    private final List<Long> additionalStudentIds = new ArrayList<>();
    private TransactionTemplate transaction;
    private Fixture fixture;

    @DynamicPropertySource
    static void isolatedStorage(DynamicPropertyRegistry registry) {
        registry.add("storage.local-path", STORAGE_ROOT::toString);
        registry.add("storage.public-prefix", () -> "/files/");
    }

    @BeforeEach
    void createFixture() throws Exception {
        try (var connection = dataSource.getConnection()) {
            assertThat(connection.getMetaData().getDatabaseProductName()).isEqualTo("PostgreSQL");
        }
        transaction = new TransactionTemplate(transactionManager);
        fixture = transaction.execute(status -> {
            String key = "assignment_pg_" + UUID.randomUUID();
            long teacher = insertUser(key + "_teacher", "TEACHER");
            long student = insertUser(key + "_student", "STUDENT");
            long course = jdbc.queryForObject("""
                INSERT INTO course (title, teacher_id, status, created_at)
                VALUES ('Assignment lifecycle integration', ?, 1, now()) RETURNING id
                """, Long.class, teacher);
            jdbc.update("INSERT INTO enroll (user_id, course_id, created_at) VALUES (?, ?, now())", student, course);
            long assignment = jdbc.queryForObject("""
                INSERT INTO assignment (course_id, title, created_at)
                VALUES (?, 'Isolated assignment lifecycle', now()) RETURNING id
                """, Long.class, course);
            return new Fixture(teacher, student, course, assignment);
        });
    }

    @AfterEach
    void removeOnlyFixtureDataAndAttachments() {
        if (fixture != null) {
            transaction.executeWithoutResult(status -> {
                jdbc.update("DELETE FROM assignment WHERE id = ?", fixture.assignmentId());
                jdbc.update("DELETE FROM class_activity_log WHERE course_id = ?", fixture.courseId());
                jdbc.update("DELETE FROM course WHERE id = ?", fixture.courseId());
                jdbc.update("DELETE FROM users WHERE id IN (?, ?)", fixture.teacherId(), fixture.studentId());
                additionalStudentIds.forEach(id -> jdbc.update("DELETE FROM users WHERE id = ?", id));
            });
        }
        for (String path : attachmentPaths) {
            jdbc.update("DELETE FROM document_file_cleanup WHERE file_path = ?", path);
            storage.deleteStoredFile(path);
        }
    }

    @AfterAll
    static void removeDedicatedStorageRoot() throws IOException {
        try (var paths = Files.walk(STORAGE_ROOT)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }

    @Test
    void replacementDeletesOldAttachmentOnlyAfterCommitAndClearsPersistedGrade() {
        String oldAttachment = attachment("old answer");
        String newAttachment = attachment("new answer");
        Submission initial = submissionService.submit(fixture.assignmentId(), fixture.studentId(), "original", oldAttachment);

        transaction.executeWithoutResult(status -> {
            Submission updated = submissionService.submit(fixture.assignmentId(), fixture.studentId(), "revised", newAttachment);
            assertThat(updated.getId()).isEqualTo(initial.getId());
            assertClearedGrade(submissions.selectById(initial.getId()));
            assertThat(storage.readStoredBytesByUrl(oldAttachment)).isEqualTo("old answer".getBytes(StandardCharsets.UTF_8));
            assertThat(cleanupCount(oldAttachment)).isEqualTo(1L);
        });

        Submission persisted = submissions.selectById(initial.getId());
        assertThat(persisted.getContent()).isEqualTo("revised");
        assertThat(persisted.getAttachment()).isEqualTo(newAttachment);
        assertClearedGrade(persisted);
        assertThat(Files.exists(filePath(oldAttachment))).isFalse();
        assertThat(Files.exists(filePath(newAttachment))).isTrue();
        assertThat(cleanupCount(oldAttachment)).isZero();
        assertThat(auditActions()).containsExactly("SUBMIT", "RESUBMIT");

        // P0-05: once graded, student resubmission is locked with 409
        gradingService.grade(fixture.teacherId(), false, initial.getId(), 84, "Original feedback", false);
        assertThatThrownBy(() -> submissionService.submit(fixture.assignmentId(), fixture.studentId(), "after grade", null))
            .isInstanceOfSatisfying(BizException.class, error -> assertThat(error.getCode()).isEqualTo(409));
    }

    @Test
    void rolledBackReplacementKeepsOldFileGradeAndAuditWithoutCleanupIntent() {
        String oldAttachment = attachment("retained answer");
        String newAttachment = attachment("rolled back answer");
        Submission initial = submissionService.submit(fixture.assignmentId(), fixture.studentId(), "original", oldAttachment);
        GradeSnapshot original = GradeSnapshot.from(submissions.selectById(initial.getId()));

        transaction.executeWithoutResult(status -> {
            submissionService.submit(fixture.assignmentId(), fixture.studentId(), "revised", newAttachment);
            assertThat(cleanupCount(oldAttachment)).isEqualTo(1L);
            assertThat(Files.exists(filePath(oldAttachment))).isTrue();
            status.setRollbackOnly();
        });

        assertThat(GradeSnapshot.from(submissions.selectById(initial.getId()))).isEqualTo(original);
        assertThat(storage.readStoredBytesByUrl(oldAttachment)).isEqualTo("retained answer".getBytes(StandardCharsets.UTF_8));
        assertThat(cleanupCount(oldAttachment)).isZero();
        assertThat(auditActions()).containsExactly("SUBMIT");
    }

    @Test
    void staleAiSnapshotsCannotOverwriteResubmissionsOrManualGradesAndCurrentSnapshotSucceeds() {
        Submission initial = submissionService.submit(fixture.assignmentId(), fixture.studentId(), "original", null);
        GradeSnapshot beforeResubmit = GradeSnapshot.from(submissions.selectById(initial.getId()));
        submissionService.submit(fixture.assignmentId(), fixture.studentId(), "revised", null);
        assertConflict(beforeResubmit);
        Submission revised = submissions.selectById(initial.getId());
        assertThat(revised.getContent()).isEqualTo("revised");
        assertClearedGrade(revised);

        GradeSnapshot beforeManualGrade = GradeSnapshot.from(revised);
        gradingService.grade(fixture.teacherId(), false, initial.getId(), 81, "Manual feedback", false);
        assertConflict(beforeManualGrade);
        Submission manuallyGraded = submissions.selectById(initial.getId());
        assertThat(manuallyGraded.getScore()).isEqualTo(81);
        assertThat(manuallyGraded.getAiComment()).isEqualTo("Manual feedback");

        gradingService.gradeAi(fixture.teacherId(), false, GradeSnapshot.from(manuallyGraded), 92, "Current AI feedback");
        Submission aiGraded = submissions.selectById(initial.getId());
        assertThat(aiGraded.getContent()).isEqualTo("revised");
        assertThat(aiGraded.getScore()).isEqualTo(92);
        assertThat(aiGraded.getAiComment()).isEqualTo("Current AI feedback");
        assertThat(aiGraded.getGradedAt()).isNotNull();
        assertThat(auditActions()).containsExactly("SUBMIT", "RESUBMIT", "GRADE_MANUAL", "GRADE_AI");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notification WHERE user_id = ?", Long.class, fixture.studentId()))
            .isEqualTo(2L);
    }

    @Test
    void overlappingFirstSubmissionsWaitForParentLockAndReuseOneRecord() throws Exception {
        var executor = Executors.newFixedThreadPool(2);
        var firstSubmitted = new CountDownLatch(1);
        var releaseFirstCommit = new CountDownLatch(1);
        var secondStarted = new CountDownLatch(1);
        var secondPid = new AtomicInteger();
        try {
            var first = executor.submit(() -> transaction.execute(status -> {
                Submission submitted = submissionService.submit(fixture.assignmentId(), fixture.studentId(), "first", null);
                firstSubmitted.countDown();
                await(releaseFirstCommit);
                return submitted.getId();
            }));
            assertThat(firstSubmitted.await(10, TimeUnit.SECONDS)).isTrue();
            var second = executor.submit(() -> transaction.execute(status -> {
                secondPid.set(jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
                secondStarted.countDown();
                return submissionService.submit(fixture.assignmentId(), fixture.studentId(), "second", null).getId();
            }));
            assertThat(secondStarted.await(10, TimeUnit.SECONDS)).isTrue();

            // Observe the real database wait before allowing the first transaction to commit.
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            boolean waiting = false;
            while (!waiting && System.nanoTime() < deadline) {
                waiting = Boolean.TRUE.equals(jdbc.queryForObject("""
                    SELECT EXISTS (SELECT 1 FROM pg_stat_activity WHERE pid = ? AND wait_event_type = 'Lock')
                    """, Boolean.class, secondPid.get()));
                if (!waiting) Thread.sleep(25);
            }
            assertThat(waiting).as("second submission waits on the uncommitted assignment lock").isTrue();
            assertThat(second.isDone()).isFalse();
            releaseFirstCommit.countDown();
            Long firstId = first.get(10, TimeUnit.SECONDS);
            assertThat(second.get(10, TimeUnit.SECONDS)).isEqualTo(firstId);
            assertThat(submissions.selectById(firstId).getContent()).isEqualTo("second");
            assertThat(jdbc.queryForObject("SELECT count(*) FROM submission WHERE assignment_id = ?", Long.class, fixture.assignmentId()))
                .isEqualTo(1L);
            assertThat(auditActions()).containsExactly("SUBMIT", "RESUBMIT");
        } finally {
            releaseFirstCommit.countDown();
            executor.shutdownNow();
            assertThat(executor.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void databaseRejectsDuplicateSubmissionWithoutChangingTheOriginal() {
        Submission initial = submissionService.submit(fixture.assignmentId(), fixture.studentId(), "original", null);
        assertThatThrownBy(() -> jdbc.update("""
            INSERT INTO submission(assignment_id, user_id, content) VALUES (?, ?, 'duplicate')
            """, fixture.assignmentId(), fixture.studentId()))
            .isInstanceOf(DuplicateKeyException.class);
        assertThat(submissions.selectById(initial.getId()).getContent()).isEqualTo("original");
        assertThat(auditActions()).containsExactly("SUBMIT");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM submission WHERE assignment_id = ?", Long.class,
            fixture.assignmentId())).isEqualTo(1L);
    }

    @Test
    void peerReviewReferencesProtectContentsWhileUnallocatedStudentsCanStillSubmit() {
        long reviewer = insertUser("peer_reviewer_" + UUID.randomUUID(), "STUDENT");
        additionalStudentIds.add(reviewer);
        long lateStudent = insertUser("late_student_" + UUID.randomUUID(), "STUDENT");
        additionalStudentIds.add(lateStudent);
        jdbc.update("INSERT INTO enroll(user_id, course_id) VALUES (?, ?), (?, ?)",
            reviewer, fixture.courseId(), lateStudent, fixture.courseId());
        Submission first = submissionService.submit(fixture.assignmentId(), fixture.studentId(), "original", null);
        Submission second = submissionService.submit(fixture.assignmentId(), reviewer, "peer original", null);
        assertThat(submissions.hasPeerReviewReferences(first.getId())).isFalse();

        var task = peerReviews.setup(fixture.teacherId(), false, fixture.assignmentId(), 1, "Review carefully", 100);
        // BaseMapper must work against the actual migrated schema, which has no status column.
        assertThat(submissions.selectById(first.getId()).getContent()).isEqualTo("original");
        assertThat(submissions.hasPeerReviewReferences(first.getId())).isTrue();
        assertThatThrownBy(() -> submissionService.submit(fixture.assignmentId(), fixture.studentId(), "changed", null))
            .isInstanceOfSatisfying(BizException.class, error -> assertThat(error.getCode()).isEqualTo(409));

        // P2-04: once peer review task exists, late students are also blocked with 409 so pool remains consistent
        assertThatThrownBy(() -> submissionService.submit(fixture.assignmentId(), lateStudent, "late first submission", null))
            .isInstanceOfSatisfying(BizException.class, error -> assertThat(error.getCode()).isEqualTo(409));

        peerReviews.submitReview(reviewer, task.getId(), first.getId(), 80, "Detailed feedback for original answer");
        peerReviews.submitReview(fixture.studentId(), task.getId(), second.getId(), 90, "Detailed feedback for peer answer");
        jdbc.update("UPDATE peer_review_task SET status = 'CLOSED' WHERE id = ?", task.getId());
        assertThatThrownBy(() -> submissionService.submit(fixture.assignmentId(), fixture.studentId(), "invalidate review", null))
            .isInstanceOfSatisfying(BizException.class, error -> assertThat(error.getCode()).isEqualTo(409));
        assertThat(submissions.selectById(first.getId()).getContent()).isEqualTo("original");
        assertThat(peerReviews.getReport(fixture.teacherId(), false, fixture.assignmentId())).hasSize(2);
    }

    @Test
    void migrationRejectsHistoricalDuplicatesWithoutDeletingThem() throws Exception {
        String migration = new ClassPathResource("db/migration/V28__submission_single_student.sql")
            .getContentAsString(StandardCharsets.UTF_8);
        try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
            // pg_temp shadows public only on this connection, leaving application data untouched.
            statement.execute("CREATE TEMP TABLE submission(assignment_id BIGINT NOT NULL, user_id BIGINT NOT NULL)");
            try {
                statement.execute("INSERT INTO pg_temp.submission VALUES (1, 1), (1, 1)");
                connection.setAutoCommit(false);
                assertThatThrownBy(() -> statement.execute(migration))
                    .isInstanceOfSatisfying(SQLException.class, failure -> assertThat(failure.getSQLState()).isEqualTo("23505"));
                connection.rollback();
                try (var rows = statement.executeQuery("SELECT count(*) FROM pg_temp.submission")) {
                    assertThat(rows.next()).isTrue();
                    assertThat(rows.getInt(1)).isEqualTo(2);
                }
            } finally {
                connection.rollback();
                connection.setAutoCommit(true);
                statement.execute("DROP TABLE pg_temp.submission");
            }
        }
    }

    private void assertConflict(GradeSnapshot snapshot) {
        assertThatThrownBy(() -> gradingService.gradeAi(fixture.teacherId(), false, snapshot, 99, "Outdated AI feedback"))
            .isInstanceOfSatisfying(BizException.class, error -> assertThat(error.getCode()).isEqualTo(409));
    }

    private void assertClearedGrade(Submission submission) {
        assertThat(submission.getScore()).isNull();
        assertThat(submission.getAiComment()).isNull();
        assertThat(submission.getGradedAt()).isNull();
    }

    private List<String> auditActions() {
        return jdbc.queryForList("SELECT action FROM assignment_audit WHERE assignment_id = ? ORDER BY id", String.class, fixture.assignmentId());
    }

    private long insertUser(String username, String role) {
        return jdbc.queryForObject("""
            INSERT INTO users (username, password_hash, role, created_at)
            VALUES (?, 'noop', ?, now()) RETURNING id
            """, Long.class, username, role);
    }

    private String attachment(String content) {
        String url = storage.saveBytes(content.getBytes(StandardCharsets.UTF_8), "answer.txt", "text/plain");
        attachmentPaths.add(storage.resolveRelativePathFromUrl(url));
        return url;
    }

    private Path filePath(String url) {
        return STORAGE_ROOT.resolve(storage.resolveRelativePathFromUrl(url));
    }

    private long cleanupCount(String url) {
        return jdbc.queryForObject("SELECT count(*) FROM document_file_cleanup WHERE file_path = ?", Long.class,
            storage.resolveRelativePathFromUrl(url));
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(20, TimeUnit.SECONDS)) throw new IllegalStateException("Timed out waiting for transaction release");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while coordinating transactions", interrupted);
        }
    }

    private static Path createStorageRoot() {
        try {
            return Files.createTempDirectory("assignment-pg-lifecycle-");
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private record Fixture(long teacherId, long studentId, long courseId, long assignmentId) { }
}
