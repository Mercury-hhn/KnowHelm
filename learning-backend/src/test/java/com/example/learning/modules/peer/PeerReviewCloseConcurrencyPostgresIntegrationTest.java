package com.example.learning.modules.peer;

import com.example.learning.AbstractIntegrationTest;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.peer.mapper.PeerReviewTaskMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import static org.assertj.core.api.Assertions.*;

class PeerReviewCloseConcurrencyPostgresIntegrationTest extends AbstractIntegrationTest {
    @Autowired PeerReviewService service;
    @Autowired PeerReviewTaskMapper tasks;
    @Autowired com.example.learning.modules.course.service.CourseService courses;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager manager;
    TransactionTemplate transaction;
    long teacher, reviewer, submitter, course, assignment, submission, task;

    @BeforeEach void fixture() {
        transaction = new TransactionTemplate(manager);
        transaction.executeWithoutResult(status -> {
            teacher = user("TEACHER"); reviewer = user("STUDENT"); submitter = user("STUDENT");
            course = jdbc.queryForObject("INSERT INTO course(title,teacher_id,status,created_at) VALUES ('Peer close concurrency',?,1,now()) RETURNING id", Long.class, teacher);
            assignment = jdbc.queryForObject("INSERT INTO assignment(course_id,title,created_at) VALUES (?,'Peer close',now()) RETURNING id", Long.class, course);
            submission = jdbc.queryForObject("INSERT INTO submission(assignment_id,user_id,content,score,created_at) VALUES (?,?,'Synthetic answer',91,now()) RETURNING id", Long.class, assignment, submitter);
            task = jdbc.queryForObject("INSERT INTO peer_review_task(assignment_id,peer_count,max_score,status,created_by) VALUES (?,1,100,'OPEN',?) RETURNING id", Long.class, assignment, teacher);
            jdbc.update("INSERT INTO peer_review_assignment(task_id,reviewer_id,submission_id) VALUES (?,?,?)", task, reviewer, submission);
        });
    }
    long user(String role) {
        return jdbc.queryForObject("INSERT INTO users(username,password_hash,role,created_at) VALUES (?,'noop',?,now()) RETURNING id", Long.class, "peer_close_" + UUID.randomUUID(), role);
    }
    @AfterEach void cleanup() {
        transaction.executeWithoutResult(status -> {
            jdbc.update("DELETE FROM peer_review_task WHERE id=?", task);
            jdbc.update("DELETE FROM assignment WHERE id=?", assignment);
            jdbc.update("DELETE FROM course WHERE id=?", course);
            jdbc.update("DELETE FROM users WHERE id IN (?,?,?)", teacher, reviewer, submitter);
        });
    }
    @Test void closeCommitsFirstThenWaitingSubmitRejectsWithoutResult() throws Exception {
        assertThatThrownBy(() -> afterCommit(() -> service.close(teacher, false, assignment),
            () -> service.submitReview(reviewer, task, submission, 80, "Detailed synthetic feedback")))
            .isInstanceOf(ExecutionException.class)
            .cause().isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(409));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM peer_review_result WHERE task_id=?", Long.class, task)).isZero();
        assertThat(tasks.selectById(task).getStatus()).isEqualTo("CLOSED");
    }
    @Test void submitCommitsFirstThenWaitingClosePreservesReviewAndReport() throws Exception {
        var closed = afterCommit(() -> service.submitReview(reviewer, task, submission, 80, "Detailed synthetic feedback"),
            () -> service.close(teacher, false, assignment));
        assertThat(closed.getId()).isEqualTo(task);
        assertThat(closed.getStatus()).isEqualTo("CLOSED");
        assertThat(service.close(teacher, false, assignment).getId()).isEqualTo(task);
        assertThat(service.close(teacher, true, assignment).getId()).isEqualTo(task);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM peer_review_assignment WHERE task_id=?", Long.class, task)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM peer_review_result WHERE task_id=?", Long.class, task)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT score FROM submission WHERE id=?", Integer.class, submission)).isEqualTo(91);
        assertThat(service.getReport(teacher, false, assignment)).singleElement().satisfies(row ->
            assertThat(row).containsEntry("avgScore", 80L).containsEntry("reviewCount", 1));
        assertThatThrownBy(() -> service.submitReview(reviewer, task, submission, 70, "Later synthetic feedback"))
            .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(409));
    }
    @Test void closeCommitsBeforeActualCourseDeleteWithoutDeadlock() throws Exception {
        afterCommit(() -> service.close(teacher, false, assignment), () -> {
            courses.deleteCourse(course, teacher, false); return true;
        });
        assertThat(jdbc.queryForObject("SELECT count(*) FROM course WHERE id=?", Long.class, course)).isZero();
        assertThat(tasks.selectById(task)).isNull();
    }
    @Test void actualCourseDeleteCommitsBeforeCloseThenCloseReturns404() throws Exception {
        assertThatThrownBy(() -> afterCommit(() -> courses.deleteCourse(course, teacher, false),
            () -> service.close(teacher, false, assignment)))
            .isInstanceOf(ExecutionException.class)
            .cause().isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(404));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM course WHERE id=?", Long.class, course)).isZero();
        assertThat(tasks.selectById(task)).isNull();
    }
    @Test void closeBeforeLegacyEmptySetupNeverAllocatesClosedTask() throws Exception {
        jdbc.update("DELETE FROM peer_review_assignment WHERE task_id=?", task);
        jdbc.update("INSERT INTO submission(assignment_id,user_id,content,created_at) VALUES (?,?,'Second synthetic answer',now())", assignment, reviewer);
        assertThatThrownBy(() -> afterCommit(() -> service.close(teacher, false, assignment),
            () -> service.setup(teacher, false, assignment, 1, "Original rubric", 100)))
            .isInstanceOf(ExecutionException.class)
            .cause().isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(409));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM peer_review_assignment WHERE task_id=?", Long.class, task)).isZero();
        assertThat(tasks.selectById(task).getStatus()).isEqualTo("CLOSED");
    }
    @Test void legacyEmptySetupBeforeClosePreservesCommittedAllocations() throws Exception {
        jdbc.update("DELETE FROM peer_review_assignment WHERE task_id=?", task);
        jdbc.update("INSERT INTO submission(assignment_id,user_id,content,created_at) VALUES (?,?,'Second synthetic answer',now())", assignment, reviewer);
        var closed = afterCommit(() -> service.setup(teacher, false, assignment, 1, "Original rubric", 100),
            () -> service.close(teacher, false, assignment));
        assertThat(closed.getStatus()).isEqualTo("CLOSED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM peer_review_assignment WHERE task_id=?", Long.class, task)).isEqualTo(2);
    }
    @Test void actualDeleteWaitsOnAssignmentBeforeTakingTaskLock() throws Exception {
        afterCommit(() -> tasks.lockAssignmentRow(assignment), () -> {
            courses.deleteCourse(course, teacher, false); return true;
        }, () -> transaction.executeWithoutResult(status -> {
            // If delete took task first, NOWAIT fails here instead of silently permitting reverse order.
            assertThat(jdbc.queryForObject("SELECT id FROM peer_review_task WHERE id=? FOR UPDATE NOWAIT", Long.class, task))
                .isEqualTo(task);
        }));
        assertThat(tasks.selectById(task)).isNull();
    }
    private <T> T afterCommit(Runnable firstOperation, Supplier<T> secondOperation) throws Exception {
        return afterCommit(firstOperation, secondOperation, () -> {});
    }
    private <T> T afterCommit(Runnable firstOperation, Supplier<T> secondOperation, Runnable whileWaiting) throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        var written = new CountDownLatch(1); var release = new CountDownLatch(1);
        var started = new CountDownLatch(1); var pid = new AtomicInteger();
        try {
            var first = pool.submit(() -> transaction.executeWithoutResult(status -> {
                firstOperation.run(); written.countDown(); await(release);
            }));
            assertThat(written.await(10, TimeUnit.SECONDS)).isTrue();
            var second = pool.submit(() -> transaction.execute(status -> {
                pid.set(jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class)); started.countDown();
                return secondOperation.get();
            }));
            assertThat(started.await(10, TimeUnit.SECONDS)).isTrue();
            boolean waiting = false; long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (!waiting && System.nanoTime() < end) {
                waiting = Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM pg_stat_activity WHERE pid=? AND wait_event_type='Lock')", Boolean.class, pid.get()));
                if (!waiting) Thread.sleep(25);
            }
            assertThat(waiting).as("second lifecycle operation really waits for PostgreSQL row lock").isTrue();
            assertThat(second.isDone()).isFalse(); whileWaiting.run(); release.countDown(); first.get(10, TimeUnit.SECONDS);
            return second.get(10, TimeUnit.SECONDS);
        } finally {
            release.countDown(); pool.shutdownNow(); assertThat(pool.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }
    static void await(CountDownLatch latch) {
        try { if (!latch.await(20, TimeUnit.SECONDS)) throw new IllegalStateException("Commit coordination timeout"); }
        catch (InterruptedException error) { Thread.currentThread().interrupt(); throw new IllegalStateException(error); }
    }
}
