package com.example.learning.modules.peer;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.peer.entity.*;
import com.example.learning.modules.peer.mapper.*;
import com.example.learning.modules.work.entity.Submission;
import com.example.learning.modules.work.mapper.*;
import com.example.learning.modules.work.service.AssignmentGuardSubService;
import org.junit.jupiter.api.Test;
import java.time.OffsetDateTime;
import java.util.List;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.any;

class PeerReviewBoundaryTest {
    private final PeerReviewTaskMapper tasks = mock(PeerReviewTaskMapper.class);
    private final PeerReviewAssignmentMapper allocations = mock(PeerReviewAssignmentMapper.class);
    private final PeerReviewResultMapper results = mock(PeerReviewResultMapper.class);
    private final SubmissionMapper submissions = mock(SubmissionMapper.class);
    private final AssignmentGuardSubService guard = mock(AssignmentGuardSubService.class);
    private final PeerReviewService service = new PeerReviewService(tasks, allocations, results,
        submissions, mock(AssignmentMapper.class), guard);

    @Test void repeatedSetupDoesNotRedistributeOrCreateAnotherTask() {
        when(tasks.lockAssignmentRow(10L)).thenReturn(10L);
        when(tasks.selectOne(any())).thenReturn(task("OPEN"));
        when(allocations.selectCount(any())).thenReturn(1L);
        assertThatThrownBy(() -> service.setup(1L, false, 10L, 2, "rubric", 100))
            .isInstanceOfSatisfying(BizException.class, e -> assertThat(e.getCode()).isEqualTo(409));
        verify(tasks, never()).insert(any(PeerReviewTask.class));
        verify(allocations, never()).insert(any(PeerReviewAssignment.class));
        verifyNoInteractions(submissions, results);
    }
    @Test void legacyEmptyTaskCanBeAllocatedWithoutReplacingOriginalRulesOrIdentity() {
        when(tasks.lockAssignmentRow(10L)).thenReturn(10L);
        var existing = task("OPEN"); existing.setPeerCount(1); existing.setRubric("Original rubric");
        existing.setMaxScore(50);
        when(tasks.selectOne(any())).thenReturn(existing);
        var first = new Submission(); first.setId(9L); first.setUserId(7L);
        var second = new Submission(); second.setId(12L); second.setUserId(8L);
        when(submissions.selectList(any())).thenReturn(List.of(first, second));
        assertThat(service.setup(1L, false, 10L, 2, "Replacement", 100)).isSameAs(existing);
        assertThat(existing.getRubric()).isEqualTo("Original rubric");
        assertThat(existing.getMaxScore()).isEqualTo(50);
        verify(tasks, never()).insert(any(PeerReviewTask.class));
        verify(tasks, never()).updateById(any());
        var captor = org.mockito.ArgumentCaptor.forClass(PeerReviewAssignment.class);
        verify(allocations, times(2)).insert(captor.capture());
        assertThat(captor.getAllValues()).allSatisfy(row -> assertThat(row.getTaskId()).isEqualTo(5L));
    }
    @Test void legacyTaskWithResultsCannotBeReinitializedEvenWithoutAllocations() {
        when(tasks.lockAssignmentRow(10L)).thenReturn(10L);
        when(tasks.selectOne(any())).thenReturn(task("OPEN"));
        when(results.selectCount(any())).thenReturn(1L);
        assertThatThrownBy(() -> service.setup(1L, false, 10L, 2, "Replacement", 100))
            .isInstanceOfSatisfying(BizException.class, e -> assertThat(e.getCode()).isEqualTo(409));
        verifyNoInteractions(submissions);
        verify(allocations, never()).insert(any(PeerReviewAssignment.class));
    }
    @Test void deniedSetupDoesNotLockForeignAssignment() {
        doThrow(new BizException(403, "denied")).when(guard).assertAssignmentOwnedBy(1L, 10L, false);
        assertThatThrownBy(() -> service.setup(1L, false, 10L, 2, "rubric", 100)).isInstanceOf(BizException.class);
        verifyNoInteractions(tasks, allocations, submissions, results);
    }
    @Test void duplicateSubmittersNeverCreateSelfOrDuplicateReviewers() {
        when(tasks.lockAssignmentRow(10L)).thenReturn(10L);
        var first = new Submission(); first.setId(9L); first.setUserId(7L);
        var duplicate = new Submission(); duplicate.setId(11L); duplicate.setUserId(7L);
        var other = new Submission(); other.setId(12L); other.setUserId(8L);
        when(submissions.selectList(any())).thenReturn(List.of(first, duplicate, other));
        service.setup(1L, false, 10L, 2, "rubric", 100);
        var captor = org.mockito.ArgumentCaptor.forClass(PeerReviewAssignment.class);
        verify(allocations, times(3)).insert(captor.capture());
        assertThat(captor.getAllValues()).allSatisfy(row -> {
            assertThat(row.getReviewerId()).isEqualTo(row.getSubmissionId().equals(12L) ? 7L : 8L);
        });
    }
    @Test void insufficientDistinctSubmittersNeverLeaveAnEmptyTask() {
        when(tasks.lockAssignmentRow(10L)).thenReturn(10L);
        var first = new Submission(); first.setId(9L); first.setUserId(7L);
        var duplicate = new Submission(); duplicate.setId(11L); duplicate.setUserId(7L);
        when(submissions.selectList(any())).thenReturn(List.of(first, duplicate));
        assertThatThrownBy(() -> service.setup(1L, false, 10L, 2, "rubric", 100))
            .isInstanceOfSatisfying(BizException.class, e -> assertThat(e.getCode()).isEqualTo(409));
        verify(tasks, never()).insert(any(PeerReviewTask.class));
        verifyNoInteractions(allocations, results);
    }
    @Test void closedTaskNeverWritesReview() {
        when(tasks.lockTaskRow(5L)).thenReturn(task("CLOSED"));
        assertThatThrownBy(() -> service.submitReview(7L, 5L, 9L, 80, "Detailed review comment"))
            .isInstanceOfSatisfying(BizException.class, e -> assertThat(e.getCode()).isEqualTo(409));
        verifyNoInteractions(results, allocations, submissions);
    }
    @Test void serviceRejectsOverlongCommentBeforeLoadingTask() {
        assertThatThrownBy(() -> service.submitReview(7L, 5L, 9L, 80, "x".repeat(1001)))
            .isInstanceOfSatisfying(BizException.class, e -> {
                assertThat(e.getCode()).isEqualTo(400);
                assertThat(e.getMessage()).isEqualTo("互评评语不能超过1000字符");
            });
        verifyNoInteractions(tasks, results, allocations, submissions);
    }
    @Test void taskViewsExposeClosedLifecycleSeparatelyFromReviewerCompletion() {
        when(tasks.selectOne(any())).thenReturn(task("CLOSED"));
        var allocation = new PeerReviewAssignment(); allocation.setSubmissionId(9L);
        when(allocations.selectList(any())).thenReturn(List.of(allocation));
        var saved = review(80, true);
        when(results.selectOne(any())).thenReturn(saved);
        var completed = service.myTasks(7L, 10L).get(0);
        assertThat(completed.getTaskStatus()).isEqualTo("CLOSED");
        assertThat(completed.getStatus()).isEqualTo("COMPLETED");
        assertThat(completed.getSubmitted()).isTrue();
        when(results.selectOne(any())).thenReturn(null);
        var pending = service.myTasks(7L, 10L).get(0);
        assertThat(pending.getTaskStatus()).isEqualTo("CLOSED");
        assertThat(pending.getStatus()).isEqualTo("PENDING");
    }
    @Test void atomicConflictRejectsWithoutOverwritingOrReadingFailedTransaction() {
        readySubmission();
        when(results.insertSubmittedIfAbsent(any())).thenReturn(0);
        assertThatThrownBy(() -> service.submitReview(7L, 5L, 9L, 80, "Detailed review comment"))
            .isInstanceOfSatisfying(BizException.class, e -> assertThat(e.getCode()).isEqualTo(409));
        verify(results, never()).updateById(any());
        verify(results, never()).selectOne(any());
    }
    @Test void successfulReviewReturnsPersistedGeneratedIdentity() {
        readySubmission();
        when(results.insertSubmittedIfAbsent(any())).thenReturn(1);
        var saved = review(80, true); saved.setId(55L);
        when(results.selectOne(any())).thenReturn(saved);
        assertThat(service.submitReview(7L, 5L, 9L, 80, "Detailed review comment")).isSameAs(saved);
    }
    @Test void successfulWriteWithoutPersistedResultIsNotReportedAsSuccess() {
        readySubmission();
        when(results.insertSubmittedIfAbsent(any())).thenReturn(1);
        assertThatThrownBy(() -> service.submitReview(7L, 5L, 9L, 80, "Detailed review comment"))
            .isInstanceOfSatisfying(BizException.class, e -> assertThat(e.getCode()).isEqualTo(500));
    }
    @Test void reportExcludesDraftsNullAndInvalidScores() {
        when(tasks.selectOne(any())).thenReturn(task("OPEN"));
        var submission = new Submission(); submission.setId(9L); submission.setAssignmentId(10L);
        when(submissions.selectList(any())).thenReturn(List.of(submission));
        var allocation = new PeerReviewAssignment(); allocation.setSubmissionId(9L); allocation.setReviewerId(7L);
        when(allocations.selectList(any())).thenReturn(List.of(allocation));
        when(results.selectList(any())).thenReturn(List.of(review(80,true), review(100,true),
            review(20,false), review(null,true), review(101,true), review(-1,true)));
        var report = service.getReport(1L, false, 10L);
        assertThat(report).hasSize(1);
        assertThat(report.get(0)).containsEntry("avgScore",90L).containsEntry("reviewCount",2);
        assertThat((List<?>)report.get(0).get("comments")).hasSize(2);
    }
    @Test void reportExcludesMissingForeignAndUnassignedSubmissions() {
        when(tasks.selectOne(any())).thenReturn(task("OPEN"));
        var submission = new Submission(); submission.setId(9L); submission.setAssignmentId(10L);
        when(submissions.selectList(any())).thenReturn(List.of(submission));
        var allocation = new PeerReviewAssignment(); allocation.setSubmissionId(9L); allocation.setReviewerId(7L);
        when(allocations.selectList(any())).thenReturn(List.of(allocation));
        var unassigned = review(100, true); unassigned.setReviewerId(8L);
        var foreign = review(100, true); foreign.setSubmissionId(99L);
        when(results.selectList(any())).thenReturn(List.of(review(80, true), unassigned, foreign));
        assertThat(service.getReport(1L, false, 10L)).singleElement()
            .satisfies(row -> assertThat(row).containsEntry("avgScore", 80L).containsEntry("reviewCount", 1));
    }
    private void readySubmission() {
        when(tasks.lockTaskRow(5L)).thenReturn(task("OPEN"));
        when(allocations.selectOne(any())).thenReturn(new PeerReviewAssignment());
        var submission = new Submission(); submission.setAssignmentId(10L);
        when(submissions.selectById(9L)).thenReturn(submission);
    }
    private PeerReviewTask task(String status) {
        var task = new PeerReviewTask(); task.setId(5L); task.setAssignmentId(10L);
        task.setStatus(status); task.setMaxScore(100); return task;
    }
    private PeerReviewResult review(Integer score, boolean submitted) {
        var row = new PeerReviewResult(); row.setSubmissionId(9L); row.setReviewerId(7L); row.setScore(score); row.setComment("feedback");
        if (submitted) row.setSubmittedAt(OffsetDateTime.now()); return row;
    }
}
