package com.example.learning.modules.work;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.notification.NotificationService;
import com.example.learning.modules.work.mapper.AssignmentMapper;
import com.example.learning.modules.work.mapper.SubmissionMapper;
import com.example.learning.modules.work.service.AssignmentEventSubService;
import com.example.learning.modules.work.service.AssignmentGradingSubService;
import com.example.learning.modules.work.service.AssignmentGuardSubService;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class AssignmentGradingBoundaryTest {
    private final SubmissionMapper submissions = mock(SubmissionMapper.class);
    private final AssignmentMapper assignments = mock(AssignmentMapper.class);
    private final CourseMapper courses = mock(CourseMapper.class);
    private final AssignmentGuardSubService guard = mock(AssignmentGuardSubService.class);
    private final AssignmentEventSubService events = mock(AssignmentEventSubService.class);
    private final NotificationService notifications = mock(NotificationService.class);
    private final AssignmentGradingSubService service = new AssignmentGradingSubService(
        submissions, assignments, courses, guard, events, notifications);

    @Test
    void rejectsMissingScoreBeforeLoadingSubmission() {
        assertThatThrownBy(() -> service.grade(7L, false, 9L, null, null, false))
            .isInstanceOf(BizException.class).hasMessage("请提供分数");
        verifyNoInteractions(guard, submissions, assignments, events, notifications);
    }

    @Test
    void rejectsScoreOutsideAssignmentContractBeforeSideEffects() {
        for (int score : new int[] {-1, 101}) {
            assertThatThrownBy(() -> service.grade(7L, false, 9L, score, "反馈", false))
                .isInstanceOf(BizException.class).hasMessage("分数必须在0到100之间");
        }
        verifyNoInteractions(guard, submissions, assignments, events, notifications);
    }

    @Test
    void rejectsOverlongCommentBeforeLoadingSubmission() {
        assertThatThrownBy(() -> service.grade(7L, false, 9L, 80, "x".repeat(1001), true))
            .isInstanceOf(BizException.class).hasMessage("批改反馈不能超过1000字");
        verifyNoInteractions(guard, submissions, assignments, events, notifications);
    }
}
