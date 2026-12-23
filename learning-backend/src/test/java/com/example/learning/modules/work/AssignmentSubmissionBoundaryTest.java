package com.example.learning.modules.work;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.achievement.service.AchievementService;
import com.example.learning.modules.classroom.mapper.ClassMemberMapper;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.work.mapper.AssignmentMapper;
import com.example.learning.modules.work.mapper.SubmissionMapper;
import com.example.learning.modules.work.entity.Assignment;
import com.example.learning.modules.work.entity.Submission;
import com.example.learning.modules.work.service.AssignmentEventSubService;
import com.example.learning.modules.work.service.AssignmentSubmissionSubService;
import com.example.learning.modules.work.service.PlagiarismService;
import com.example.learning.storage.DocumentFileCleanupService;
import com.example.learning.storage.FileStorageService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class AssignmentSubmissionBoundaryTest {
    private final AssignmentMapper assignments = mock(AssignmentMapper.class);
    private final SubmissionMapper submissions = mock(SubmissionMapper.class);
    private final ClassMemberMapper classMembers = mock(ClassMemberMapper.class);
    private final EnrollMapper enrollments = mock(EnrollMapper.class);
    private final AssignmentEventSubService events = mock(AssignmentEventSubService.class);
    @SuppressWarnings("unchecked")
    private final ObjectProvider<AchievementService> achievements = mock(ObjectProvider.class);
    @SuppressWarnings("unchecked")
    private final ObjectProvider<PlagiarismService> plagiarism = mock(ObjectProvider.class);
    private final DocumentFileCleanupService fileCleanup = mock(DocumentFileCleanupService.class);
    private final FileStorageService storage = mock(FileStorageService.class);
    private final AssignmentSubmissionSubService service = new AssignmentSubmissionSubService(
        assignments, submissions, classMembers, enrollments, events, achievements, plagiarism, fileCleanup, storage);

    @Test
    void rejectsBlankSubmissionBeforeLoadingAssignmentOrWritingSideEffects() {
        assertThatThrownBy(() -> service.submit(9L, 7L, "  \n\t", " "))
            .isInstanceOf(BizException.class)
            .hasMessage("提交内容不能为空");
        verifyNoInteractions(assignments, submissions, classMembers, enrollments, events,
            achievements, plagiarism, fileCleanup, storage);
    }

    @Test
    void queuesReplacedAttachmentAfterResubmission() {
        Assignment assignment = new Assignment();
        assignment.setId(9L);
        Submission existing = new Submission();
        existing.setId(18L);
        existing.setAssignmentId(9L);
        existing.setUserId(7L);
        existing.setAttachment("/files/old.pdf");
        when(assignments.lockById(9L)).thenReturn(assignment);
        when(submissions.lockOwned(9L, 7L)).thenReturn(existing);
        when(submissions.updateSubmission(existing)).thenReturn(1);
        when(storage.resolveOwnedRelativePathFromUrl("/files/old.pdf")).thenReturn(java.util.Optional.of("old.pdf"));

        service.submit(9L, 7L, "updated", "/files/new.pdf");

        verify(submissions).updateSubmission(existing);
        verify(fileCleanup).enqueueAfterCommit("old.pdf");
    }
}
