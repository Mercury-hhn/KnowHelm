package com.example.learning.ai;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.admin.service.AdminSettingsService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class AssistantStreamingAndRecoveryTest {

    @Test
    void flushPartialOnlyPersistsWhileTurnIsRunning() {
        AssistantSessionMapper sessionMapper = mock(AssistantSessionMapper.class);
        AssistantTurnMapper turnMapper = mock(AssistantTurnMapper.class);
        AssistantSessionMessageMapper messageMapper = mock(AssistantSessionMessageMapper.class);
        AssistantActivityService activityService = mock(AssistantActivityService.class);
        AssistantEvidenceSupport evidenceSupport = mock(AssistantEvidenceSupport.class);

        AssistantSession session = new AssistantSession();
        session.setId(11L);
        session.setUserId(7L);
        when(sessionMapper.selectById(11L)).thenReturn(session);

        AssistantTurn running = new AssistantTurn();
        running.setId(51L);
        running.setSessionId(11L);
        running.setStatus("RUNNING");
        when(turnMapper.selectById(51L)).thenReturn(running);
        when(turnMapper.flushPartialIfRunning(eq(51L), eq("分段正文..."), any(LocalDateTime.class))).thenReturn(1);

        AssistantTurnService service = new AssistantTurnService(
            sessionMapper, turnMapper, messageMapper, activityService, evidenceSupport, new ObjectMapper());

        assertThat(service.flushPartial(7L, 51L, "分段正文...")).isTrue();

        running.setStatus("PERSISTED");
        assertThat(service.flushPartial(7L, 51L, "后续追加")).isFalse();
        verify(turnMapper, times(1)).flushPartialIfRunning(eq(51L), any(), any());
    }

    @Test
    void resumeStreamRejectsOtherUserAndReplaysPersistedTurn() {
        AssistantTurnService turnService = mock(AssistantTurnService.class);
        AssistantActivityService activityService = mock(AssistantActivityService.class);
        AiService aiService = mock(AiService.class);
        AssistantChatTurnOrchestrator orchestrator = new AssistantChatTurnOrchestrator(
            turnService, activityService, aiService);

        when(turnService.findTurn(99L, 11L, "req-1")).thenThrow(new BizException(404, "对话不存在"));
        assertThatThrownBy(() -> orchestrator.resumeStream(99L, 11L, "req-1"))
            .isInstanceOf(BizException.class);

        AssistantTurnService.TurnView persisted = new AssistantTurnService.TurnView(
            91L, 11L, "req-1", "PERSISTED", "问题", "完整回答", null, "{}",
            LocalDateTime.now(), LocalDateTime.now(), LocalDateTime.now(),
            null, "length", null, null);
        when(turnService.findTurn(7L, 11L, "req-1")).thenReturn(persisted);
        when(turnService.replayResponse(persisted)).thenReturn(
            new AiController.AssistantChatResponse("完整回答", List.of(), List.of(), List.of(), "length", true));

        SseEmitter emitter = orchestrator.resumeStream(7L, 11L, "req-1");
        assertThat(emitter).isNotNull();
    }

    @Test
    void continueTurnLinksContinuationOfTurnIdAndMarksTruncationFlag() {
        AssistantTurnService turnService = mock(AssistantTurnService.class);
        AssistantActivityService activityService = mock(AssistantActivityService.class);
        AiService aiService = mock(AiService.class);
        AssistantSessionService sessionService = mock(AssistantSessionService.class);

        AssistantChatTurnOrchestrator orchestrator = new AssistantChatTurnOrchestrator(
            turnService, activityService, aiService);
        orchestrator.setSessionService(sessionService);

        AssistantTurnService.TurnView original = new AssistantTurnService.TurnView(
            91L, 11L, "req-orig", "PERSISTED", "详细推导快速排序时间复杂度",
            "第一部分：平均情况下每层划分代价为 O(n)...", null, "{}",
            LocalDateTime.now(), LocalDateTime.now(), LocalDateTime.now(),
            null, "length", null, null);
        when(turnService.findTurn(7L, 11L, "req-orig")).thenReturn(original);
        when(sessionService.getSession(7L, 11L)).thenReturn(
            new AiController.AssistantSessionDetail(11L, 100L, "测试", LocalDateTime.now(), LocalDateTime.now(), List.of(), List.of()));
        when(sessionService.getPinnedRefs(7L, 11L)).thenReturn(List.of());

        AssistantTurnService.TurnView runningContinuation = new AssistantTurnService.TurnView(
            92L, 11L, "req-cont", "RUNNING", "cont", null, null, "{}",
            LocalDateTime.now(), LocalDateTime.now(), null,
            null, null, 91L, null);
        AssistantTurnService.TurnView persistedContinuation = new AssistantTurnService.TurnView(
            92L, 11L, "req-cont", "PERSISTED", "cont", "第二部分：递归树深度为 log n。", null, "{}",
            LocalDateTime.now(), LocalDateTime.now(), LocalDateTime.now(),
            null, "stop", 91L, null);

        when(turnService.startTurn(eq(7L), eq(11L), eq(100L), eq("req-cont"), any(), any(), any(), eq(91L)))
            .thenReturn(new AssistantTurnService.StartResult(runningContinuation, true));
        when(activityService.start(eq(92L), eq("MODEL"), any()))
            .thenReturn(new AssistantActivityService.ActivityView(1L, 92L, 1, 1, "MODEL", "RUNNING", "continue", null, null, null, LocalDateTime.now(), LocalDateTime.now()));
        AiController.AssistantChatResponse contResponse = new AiController.AssistantChatResponse(
            "第二部分：递归树深度为 log n。", List.of(), List.of(), List.of(), "stop", false);
        when(aiService.assistantChatWithSourcesWithoutSuggestions(eq(7L), eq(100L), any(), any(), eq(11L), eq("req-cont")))
            .thenReturn(contResponse);
        when(turnService.completeTurn(eq(7L), eq(92L), eq(contResponse), eq("stop")))
            .thenReturn(new AssistantTurnService.CompletionResult(persistedContinuation, true));

        var result = orchestrator.continueTurn(7L, 11L, "req-orig", "req-cont", List.of());

        assertThat(result.continuationOfTurnId()).isEqualTo(91L);
        assertThat(result.response().answer()).contains("递归树深度为 log n");
        assertThat(result.response().truncated()).isFalse();
    }

    @Test
    void registryAnswerNowAndStopSignalsWorkThreadSafely() throws InterruptedException {
        AssistantStreamSessionRegistry registry = new AssistantStreamSessionRegistry();
        var ctx = registry.register(11L, "req-stream");
        assertThat(registry.requestAnswerNow(11L, "req-stream")).isTrue();
        assertThat(ctx.isAnswerNowRequested()).isTrue();
        assertThat(ctx.isStopRequested()).isFalse();

        ctx.appendChunk("部分生成内容");
        assertThat(ctx.currentPartial()).isEqualTo("部分生成内容");

        assertThat(registry.requestStop(11L, "req-stream")).isTrue();
        assertThat(ctx.isStopRequested()).isTrue();
        registry.remove(11L, "req-stream", ctx);
        assertThat(registry.get(11L, "req-stream")).isNull();
    }
}
