package com.example.learning.ai;

import com.example.learning.common.exception.BizException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AssistantTurnServiceTest {

    @Test
    void startsANewTurnAndReplaysTheSameRequestWithoutReinserting() {
        Fixture fixture = new Fixture();
        AssistantSession session = fixture.session(11L, 7L, 100L);
        AssistantTurn inserted = fixture.turn(91L, 11L, "request-1", "RUNNING", "Explain stacks");

        when(fixture.sessionMapper.selectById(11L)).thenReturn(session);
        when(fixture.turnMapper.findBySessionRequest(11L, "request-1"))
            .thenReturn(null, inserted, inserted);
        when(fixture.turnMapper.insertIfAbsent(any(AssistantTurn.class))).thenAnswer(invocation -> {
            AssistantTurn value = invocation.getArgument(0);
            value.setId(91L);
            return 1;
        });

        AssistantTurnService.StartResult started = fixture.service.startTurn(
            7L, 11L, 100L, "request-1", "Explain stacks");
        AssistantTurnService.StartResult replay = fixture.service.startTurn(
            7L, 11L, 100L, "request-1", "Explain stacks");

        assertThat(started.created()).isTrue();
        assertThat(started.turn().status()).isEqualTo("RUNNING");
        assertThat(replay.created()).isFalse();
        verify(fixture.turnMapper).insertIfAbsent(any(AssistantTurn.class));
    }

    @Test
    void rejectsAReusedRequestIdWhenTheQuestionChanges() {
        Fixture fixture = new Fixture();
        when(fixture.sessionMapper.selectById(11L)).thenReturn(fixture.session(11L, 7L, 100L));
        when(fixture.turnMapper.findBySessionRequest(11L, "request-1"))
            .thenReturn(fixture.turn(91L, 11L, "request-1", "RUNNING", "Original"));

        assertThatThrownBy(() -> fixture.service.startTurn(
            7L, 11L, 100L, "request-1", "Changed"))
            .isInstanceOf(BizException.class)
            .hasMessage("ASSISTANT_TURN_REQUEST_CONFLICT");
    }

    @Test
    void appendsExactlyOneUserAndAssistantMessageWhenCompletionWins() {
        Fixture fixture = new Fixture();
        AssistantTurn running = fixture.turn(91L, 11L, "request-1", "RUNNING", "Explain stacks");
        when(fixture.turnMapper.selectById(91L)).thenReturn(running);
        when(fixture.sessionMapper.selectById(11L)).thenReturn(fixture.session(11L, 7L, 100L));
        when(fixture.turnMapper.completeIfRunning(any(AssistantTurn.class))).thenReturn(1);
        when(fixture.messageMapper.insertTurnMessage(any(AssistantSessionMessage.class))).thenReturn(1);

        AiController.AssistantChatResponse response = new AiController.AssistantChatResponse(
            "A stack is LIFO.", List.of(), List.of());
        AssistantTurnService.CompletionResult completed = fixture.service.completeTurn(
            7L, 91L, response);

        assertThat(completed.persisted()).isTrue();
        assertThat(completed.turn().status()).isEqualTo("PERSISTED");
        verify(fixture.messageMapper, org.mockito.Mockito.times(2))
            .insertTurnMessage(any(AssistantSessionMessage.class));
    }

    @Test
    void stoppedTurnRejectsALateCompletionWithoutAppendingMessages() {
        Fixture fixture = new Fixture();
        AssistantTurn stopped = fixture.turn(91L, 11L, "request-1", "STOPPED", "Explain stacks");
        when(fixture.turnMapper.selectById(91L)).thenReturn(stopped);
        when(fixture.sessionMapper.selectById(11L)).thenReturn(fixture.session(11L, 7L, 100L));
        when(fixture.turnMapper.completeIfRunning(any(AssistantTurn.class))).thenReturn(0);

        AssistantTurnService.CompletionResult completed = fixture.service.completeTurn(
            7L,
            91L,
            new AiController.AssistantChatResponse("Late answer", List.of(), List.of())
        );

        assertThat(completed.persisted()).isFalse();
        assertThat(completed.turn().status()).isEqualTo("STOPPED");
        verify(fixture.messageMapper, never()).insertTurnMessage(any());
    }

    @Test
    void stopDoesNotAppendAFalseActivityWhenTheCasLoses() {
        Fixture fixture = new Fixture();
        AssistantTurn running = fixture.turn(91L, 11L, "request-1", "RUNNING", "Explain stacks");
        AssistantTurn persisted = fixture.turn(91L, 11L, "request-1", "PERSISTED", "Explain stacks");
        when(fixture.sessionMapper.selectById(11L)).thenReturn(fixture.session(11L, 7L, 100L));
        when(fixture.turnMapper.findBySessionRequest(11L, "request-1")).thenReturn(running);
        when(fixture.turnMapper.stopIfRunning(any(), any(), any())).thenReturn(0);
        when(fixture.turnMapper.selectById(91L)).thenReturn(persisted);

        AssistantTurnService.TurnView result = fixture.service.stopTurn(
            7L, 11L, "request-1");

        assertThat(result.status()).isEqualTo("PERSISTED");
        verify(fixture.activityService, never()).stopRunningAndRecord(any(), any());
    }

    @Test
    void failureDoesNotAppendAFalseActivityWhenTheCasLoses() {
        Fixture fixture = new Fixture();
        AssistantTurn running = fixture.turn(91L, 11L, "request-1", "RUNNING", "Explain stacks");
        AssistantTurn stopped = fixture.turn(91L, 11L, "request-1", "STOPPED", "Explain stacks");
        when(fixture.turnMapper.selectById(91L)).thenReturn(running, stopped);
        when(fixture.sessionMapper.selectById(11L)).thenReturn(fixture.session(11L, 7L, 100L));
        when(fixture.turnMapper.failIfRunning(any(), any(), any())).thenReturn(0);

        AssistantTurnService.TurnView result = fixture.service.failTurn(
            7L, 91L, "AI_CHAT_FAILED");

        assertThat(result.status()).isEqualTo("STOPPED");
        verify(fixture.activityService, never()).record(
            any(), any(), any(), any(), any(), any());
    }

    private static final class Fixture {
        private final AssistantSessionMapper sessionMapper = mock(AssistantSessionMapper.class);
        private final AssistantTurnMapper turnMapper = mock(AssistantTurnMapper.class);
        private final AssistantSessionMessageMapper messageMapper = mock(AssistantSessionMessageMapper.class);
        private final AssistantActivityService activityService = mock(AssistantActivityService.class);
        private final AssistantEvidenceSupport evidenceSupport = mock(AssistantEvidenceSupport.class);
        private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
        private final AssistantTurnService service = new AssistantTurnService(
            sessionMapper,
            turnMapper,
            messageMapper,
            activityService,
            evidenceSupport,
            objectMapper
        );

        private AssistantSession session(Long id, Long userId, Long courseId) {
            AssistantSession session = new AssistantSession();
            session.setId(id);
            session.setUserId(userId);
            session.setCourseId(courseId);
            session.setTitle("Session");
            session.setCreatedAt(LocalDateTime.now());
            session.setUpdatedAt(LocalDateTime.now());
            return session;
        }

        private AssistantTurn turn(Long id, Long sessionId, String requestId,
                                   String status, String question) {
            AssistantTurn turn = new AssistantTurn();
            turn.setId(id);
            turn.setSessionId(sessionId);
            turn.setRequestId(requestId);
            turn.setStatus(status);
            turn.setQuestion(question);
            turn.setResultPayload("{}");
            turn.setCreatedAt(LocalDateTime.now());
            turn.setUpdatedAt(LocalDateTime.now());
            return turn;
        }
    }
}
