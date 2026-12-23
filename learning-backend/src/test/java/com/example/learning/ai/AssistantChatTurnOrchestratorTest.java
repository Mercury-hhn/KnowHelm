package com.example.learning.ai;

import com.example.learning.common.exception.BizException;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AssistantChatTurnOrchestratorTest {

    @Test
    void replaysAPersistedTurnWithoutCallingTheModelAgain() {
        AssistantTurnService turns = mock(AssistantTurnService.class);
        AssistantActivityService activities = mock(AssistantActivityService.class);
        AiService aiService = mock(AiService.class);
        AssistantChatTurnOrchestrator orchestrator = new AssistantChatTurnOrchestrator(
            turns, activities, aiService);
        AssistantTurnService.TurnView persisted = turn("PERSISTED");
        AiController.AssistantChatResponse replay = new AiController.AssistantChatResponse(
            "Stored answer", List.of(), List.of());

        when(turns.startTurn(7L, 11L, 100L, "request-1", "Explain stacks"))
            .thenReturn(new AssistantTurnService.StartResult(persisted, false));
        when(turns.replayResponse(persisted)).thenReturn(replay);

        AiController.AssistantChatResponse response = orchestrator.chat(
            7L, 100L, "Explain stacks", List.of(), 11L, "request-1");

        assertThat(response.answer()).isEqualTo("Stored answer");
        verify(aiService, never()).assistantChatWithSourcesWithoutSuggestions(
            any(), any(), any(), any(), any(), any());
    }

    @Test
    void createsMemorySuggestionsOnlyAfterTheTurnCompletionCasWins() {
        AssistantTurnService turns = mock(AssistantTurnService.class);
        AssistantActivityService activities = mock(AssistantActivityService.class);
        AiService aiService = mock(AiService.class);
        AssistantChatTurnOrchestrator orchestrator = new AssistantChatTurnOrchestrator(
            turns, activities, aiService);
        AssistantTurnService.TurnView running = turn("RUNNING");
        AssistantTurnService.TurnView persisted = turn("PERSISTED");
        AssistantActivityService.ActivityView modelActivity = activity("RUNNING");
        AiController.AssistantChatResponse base = new AiController.AssistantChatResponse(
            "Fresh answer", List.of(), List.of());
        AiController.AssistantMemoryView suggestion = new AiController.AssistantMemoryView(
            1L, 100L, "course", "suggestion", "Use examples", 11L, null,
            "request-1", 0, null, null, null, null);

        when(turns.startTurn(7L, 11L, 100L, "request-1", "Explain stacks"))
            .thenReturn(new AssistantTurnService.StartResult(running, true));
        when(activities.start(91L, "MODEL", "Generating grounded assistant answer"))
            .thenReturn(modelActivity);
        when(aiService.assistantChatWithSourcesWithoutSuggestions(
            7L, 100L, "Explain stacks", List.of(), 11L, "request-1"))
            .thenReturn(base);
        when(turns.completeTurn(7L, 91L, base))
            .thenReturn(new AssistantTurnService.CompletionResult(persisted, true));
        when(aiService.createMemorySuggestions(7L, 100L, "Explain stacks", 11L, "request-1"))
            .thenReturn(List.of(suggestion));

        AiController.AssistantChatResponse response = orchestrator.chat(
            7L, 100L, "Explain stacks", List.of(), 11L, "request-1");

        assertThat(response.memorySuggestions()).containsExactly(suggestion);
        var ordered = inOrder(turns, activities);
        ordered.verify(turns).completeTurn(7L, 91L, base);
        ordered.verify(activities).finish(
            eq(modelActivity), eq("COMPLETED"), any(), eq(0), isNull());
        verify(turns).updateReplayPayload(7L, 91L, response);
    }

    @Test
    void lateResultAfterStopDoesNotCreateMemoryOrReturnTheAnswer() {
        AssistantTurnService turns = mock(AssistantTurnService.class);
        AssistantActivityService activities = mock(AssistantActivityService.class);
        AiService aiService = mock(AiService.class);
        AssistantChatTurnOrchestrator orchestrator = new AssistantChatTurnOrchestrator(
            turns, activities, aiService);
        AssistantTurnService.TurnView running = turn("RUNNING");
        AssistantTurnService.TurnView stopped = turn("STOPPED");
        AssistantActivityService.ActivityView modelActivity = activity("RUNNING");
        AiController.AssistantChatResponse base = new AiController.AssistantChatResponse(
            "Late answer", List.of(), List.of());

        when(turns.startTurn(7L, 11L, 100L, "request-1", "Explain stacks"))
            .thenReturn(new AssistantTurnService.StartResult(running, true));
        when(activities.start(91L, "MODEL", "Generating grounded assistant answer"))
            .thenReturn(modelActivity);
        when(aiService.assistantChatWithSourcesWithoutSuggestions(
            7L, 100L, "Explain stacks", List.of(), 11L, "request-1"))
            .thenReturn(base);
        when(turns.completeTurn(7L, 91L, base))
            .thenReturn(new AssistantTurnService.CompletionResult(stopped, false));

        assertThatThrownBy(() -> orchestrator.chat(
            7L, 100L, "Explain stacks", List.of(), 11L, "request-1"))
            .isInstanceOf(BizException.class)
            .hasMessage("ASSISTANT_TURN_STOPPED");

        verify(activities).finish(
            eq(modelActivity), eq("STOPPED"), any(), isNull(), eq("ASSISTANT_TURN_STOPPED"));
        verify(aiService, never()).createMemorySuggestions(any(), any(), any(), any(), any());
    }

    @Test
    void stopWinningBeforeActivityStartPreventsModelInvocation() {
        AssistantTurnService turns = mock(AssistantTurnService.class);
        AssistantActivityService activities = mock(AssistantActivityService.class);
        AiService aiService = mock(AiService.class);
        AssistantChatTurnOrchestrator orchestrator = new AssistantChatTurnOrchestrator(
            turns, activities, aiService);
        AssistantTurnService.TurnView running = turn("RUNNING");

        when(turns.startTurn(7L, 11L, 100L, "request-1", "Explain stacks"))
            .thenReturn(new AssistantTurnService.StartResult(running, true));
        when(activities.start(91L, "MODEL", "Generating grounded assistant answer"))
            .thenReturn(null);

        assertThatThrownBy(() -> orchestrator.chat(
            7L, 100L, "Explain stacks", List.of(), 11L, "request-1"))
            .isInstanceOf(BizException.class)
            .hasMessage("ASSISTANT_TURN_STOPPED");

        verify(aiService, never()).assistantChatWithSourcesWithoutSuggestions(
            any(), any(), any(), any(), any(), any());
        verify(turns, never()).completeTurn(any(), any(), any());
    }

    private static AssistantTurnService.TurnView turn(String status) {
        return new AssistantTurnService.TurnView(
            91L, 11L, "request-1", status, "Explain stacks",
            status.equals("PERSISTED") ? "Stored answer" : null,
            null, "{}", LocalDateTime.now(), LocalDateTime.now(),
            status.equals("RUNNING") ? null : LocalDateTime.now());
    }

    private static AssistantActivityService.ActivityView activity(String status) {
        return new AssistantActivityService.ActivityView(
            501L, 91L, 2, 1, "MODEL", status,
            "Generating grounded assistant answer", null, null, null,
            LocalDateTime.now(), LocalDateTime.now());
    }
}
