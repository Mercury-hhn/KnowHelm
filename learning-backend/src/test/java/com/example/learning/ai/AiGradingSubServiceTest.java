package com.example.learning.ai;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AiGradingSubServiceTest {

    @Test
    void mockModeReturnsStableScore() {
        AiModelInvoker invoker = mock(AiModelInvoker.class);
        when(invoker.isMock()).thenReturn(true);

        AiGradingSubService service = new AiGradingSubService(invoker);
        AiService.GradeResult result = service.grade("答案", "结构清晰", 100);

        assertThat(result.score()).isEqualTo(80);
        assertThat(result.comment()).contains("Mock");
    }

    @Test
    void realModeClampsScoreAndNormalizesComment() {
        AiModelInvoker invoker = mock(AiModelInvoker.class);
        when(invoker.isMock()).thenReturn(false);
        doNothing().when(invoker).ensureCapability("AI 自动评分");
        when(invoker.callWithTimeout(eq("ai-grade"), any()))
            .thenReturn("""
                {"score":"120","comment":"  结构清晰，但论证还可以更完整。  "}
                """);

        AiGradingSubService service = new AiGradingSubService(invoker);
        AiService.GradeResult result = service.grade("答案", "结构清晰", 100);

        assertThat(result.score()).isEqualTo(100);
        assertThat(result.comment()).isEqualTo("结构清晰，但论证还可以更完整。");
    }

    @Test
    void realModeFallsBackWhenCommentMissing() {
        AiModelInvoker invoker = mock(AiModelInvoker.class);
        when(invoker.isMock()).thenReturn(false);
        doNothing().when(invoker).ensureCapability("AI 自动评分");
        when(invoker.callWithTimeout(eq("ai-grade"), any()))
            .thenReturn("""
                {"score":88}
                """);

        AiGradingSubService service = new AiGradingSubService(invoker);
        AiService.GradeResult result = service.grade("答案", "结构清晰", 100);

        assertThat(result.score()).isEqualTo(88);
        assertThat(result.comment()).isEqualTo("AI 暂无建议");
    }

    @Test
    void gradeReturnsZeroWhenSubmissionBlank() {
        AiModelInvoker invoker = mock(AiModelInvoker.class);
        AiGradingSubService service = new AiGradingSubService(invoker);

        AiService.GradeResult result = service.grade("   ", "结构清晰", 100);

        assertThat(result.score()).isZero();
        assertThat(result.comment()).contains("未提交有效内容");
    }

    @Test
    void realModeAcceptsAlternateFeedbackField() {
        AiModelInvoker invoker = mock(AiModelInvoker.class);
        when(invoker.isMock()).thenReturn(false);
        doNothing().when(invoker).ensureCapability("AI 自动评分");
        when(invoker.callWithTimeout(eq("ai-grade"), any()))
            .thenReturn("""
                {"score":76,"feedback":"观点较完整，但关键论证还不够充分。"}
                """);

        AiGradingSubService service = new AiGradingSubService(invoker);
        AiService.GradeResult result = service.grade("答案", "结构清晰", 100);

        assertThat(result.score()).isEqualTo(76);
        assertThat(result.comment()).isEqualTo("观点较完整，但关键论证还不够充分。");
    }
}
