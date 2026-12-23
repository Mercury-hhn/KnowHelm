package com.example.learning.ai;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AssistantActivityServiceTest {

    @Test
    void allocatesTheNextSequenceWhileHoldingTheTurnRowLock() {
        AssistantTurnMapper turnMapper = mock(AssistantTurnMapper.class);
        AssistantActivityMapper activityMapper = mock(AssistantActivityMapper.class);
        AssistantActivityService service = new AssistantActivityService(turnMapper, activityMapper);

        when(turnMapper.lockById(91L)).thenReturn(91L);
        when(turnMapper.selectById(91L)).thenReturn(turn("RUNNING"));
        when(activityMapper.nextSequence(91L)).thenReturn(3);
        when(activityMapper.insert(any(AssistantActivity.class))).thenAnswer(invocation -> {
            AssistantActivity value = invocation.getArgument(0);
            value.setId(501L);
            return 1;
        });

        AssistantActivityService.ActivityView activity = service.start(
            91L, "MODEL", "Calling the configured model");

        assertThat(activity.id()).isEqualTo(501L);
        assertThat(activity.sequence()).isEqualTo(3);
        assertThat(activity.status()).isEqualTo("RUNNING");
        verify(turnMapper).lockById(91L);
    }

    @Test
    void doesNotStartRunningActivityAfterTheTurnHasAlreadyStopped() {
        AssistantTurnMapper turnMapper = mock(AssistantTurnMapper.class);
        AssistantActivityMapper activityMapper = mock(AssistantActivityMapper.class);
        AssistantActivityService service = new AssistantActivityService(turnMapper, activityMapper);

        when(turnMapper.lockById(91L)).thenReturn(91L);
        when(turnMapper.selectById(91L)).thenReturn(turn("STOPPED"));

        AssistantActivityService.ActivityView activity = service.start(
            91L, "MODEL", "Calling the configured model");

        assertThat(activity).isNull();
        verify(activityMapper, never()).insert(any(AssistantActivity.class));
    }

    @Test
    void finishStoresMeasuredDurationWhenCallerPassesZero() {
        AssistantTurnMapper turnMapper = mock(AssistantTurnMapper.class);
        AssistantActivityMapper activityMapper = mock(AssistantActivityMapper.class);
        AssistantActivityService service = new AssistantActivityService(turnMapper, activityMapper);
        LocalDateTime startedAt = LocalDateTime.now().minusSeconds(2);
        AssistantActivityService.ActivityView activity = new AssistantActivityService.ActivityView(
            501L, 91L, 2, 1, "MODEL", "RUNNING", "Calling model",
            null, null, null, startedAt, startedAt);

        AssistantActivityService.ActivityView finished = service.finish(
            activity, "COMPLETED", 0L, 2, null);

        assertThat(finished.durationMs()).isGreaterThan(0L);
        verify(activityMapper).finishIfRunning(
            eq(501L), eq("COMPLETED"), eq(finished.durationMs()), eq(2), eq(null), any(LocalDateTime.class));
    }

    @Test
    void stopMarksRunningActivitiesBeforeAppendingTheStopEvent() {
        AssistantTurnMapper turnMapper = mock(AssistantTurnMapper.class);
        AssistantActivityMapper activityMapper = mock(AssistantActivityMapper.class);
        AssistantActivityService service = new AssistantActivityService(turnMapper, activityMapper);

        when(activityMapper.stopRunning(any(Long.class), any(LocalDateTime.class))).thenReturn(1);
        when(turnMapper.lockById(91L)).thenReturn(91L);
        when(activityMapper.nextSequence(91L)).thenReturn(4);
        when(activityMapper.insert(any(AssistantActivity.class))).thenAnswer(invocation -> {
            AssistantActivity value = invocation.getArgument(0);
            value.setId(502L);
            return 1;
        });

        AssistantActivityService.ActivityView stopped = service.stopRunningAndRecord(
            91L, "Stopped by learner");

        assertThat(stopped.type()).isEqualTo("STOP");
        assertThat(stopped.status()).isEqualTo("COMPLETED");
        verify(activityMapper).stopRunning(any(Long.class), any(LocalDateTime.class));
    }

    private static AssistantTurn turn(String status) {
        AssistantTurn turn = new AssistantTurn();
        turn.setId(91L);
        turn.setStatus(status);
        return turn;
    }
}
