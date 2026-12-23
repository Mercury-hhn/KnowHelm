package com.example.learning.ai;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.learn.entity.WrongQuestion;
import com.example.learning.modules.learn.mapper.WrongQuestionMapper;
import com.example.learning.modules.learn.service.LearnService;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AssistantLayeredMemoryTest {

    private static AssistantMemoryService createService(AssistantMemoryMapper memoryMapper,
                                                      AssistantMemoryUsageMapper usageMapper,
                                                      AssistantSessionMapper sessionMapper,
                                                      AssistantTurnMapper turnMapper,
                                                      WrongQuestionMapper wrongQuestionMapper) {
        LearnService learnService = mock(LearnService.class);
        when(learnService.enrolled(7L, 100L)).thenReturn(true);
        CourseMapper courseMapper = mock(CourseMapper.class);
        Course course = new Course();
        course.setId(100L);
        course.setTitle("数据结构");
        when(courseMapper.selectById(100L)).thenReturn(course);
        AiModelInvoker invoker = mock(AiModelInvoker.class);
        when(invoker.isMock()).thenReturn(true);

        AssistantMemoryService service = new AssistantMemoryService(
            memoryMapper,
            usageMapper,
            sessionMapper,
            mock(AssistantSessionMessageMapper.class),
            learnService,
            invoker,
            courseMapper,
            new AssistantFeatureRegistry()
        );
        service.setTurnMapper(turnMapper);
        service.setWrongQuestionMapper(wrongQuestionMapper);
        return service;
    }

    @Test
    void l3SynthesisGeneratesSuggestionWithL2EvidenceAndNeverEntersPromptUnconfirmed() {
        AssistantMemoryMapper memoryMapper = mock(AssistantMemoryMapper.class);
        AssistantMemoryUsageMapper usageMapper = mock(AssistantMemoryUsageMapper.class);
        AssistantSessionMapper sessionMapper = mock(AssistantSessionMapper.class);

        AssistantMemory activeL2 = new AssistantMemory();
        activeL2.setId(10L);
        activeL2.setUserId(7L);
        activeL2.setCourseId(100L);
        activeL2.setScopeType("course");
        activeL2.setStatus("active");
        activeL2.setMemoryLayer("L2");
        activeL2.setContent("递归问题优先从边界条件与递推方程切入讲解");
        activeL2.setSourceSessionId(21L);
        activeL2.setSourceTurnId("turn-21");

        when(memoryMapper.selectList(any())).thenReturn(List.of(activeL2));

        AssistantMemoryService service = createService(
            memoryMapper, usageMapper, sessionMapper, mock(AssistantTurnMapper.class), mock(WrongQuestionMapper.class));

        AiController.AssistantMemoryView synthesized = service.synthesizeCourseProfile(7L, 100L);

        assertThat(synthesized.memoryLayer()).isEqualTo("L3");
        assertThat(synthesized.status()).isEqualTo("suggestion");
        assertThat(synthesized.sourceType()).isEqualTo("SYNTHESIS");
        assertThat(synthesized.evidenceIds()).hasSize(1);
        assertThat(((Number) synthesized.evidenceIds().get(0).get("memoryId")).longValue()).isEqualTo(10L);
        verify(memoryMapper).insert(any(AssistantMemory.class));

        // Verify unconfirmed suggestion (even L3) cannot enter active prompt context
        AssistantMemory unconfirmedL3 = new AssistantMemory();
        unconfirmedL3.setId(99L);
        unconfirmedL3.setUserId(7L);
        unconfirmedL3.setCourseId(100L);
        unconfirmedL3.setScopeType("course");
        unconfirmedL3.setStatus("suggestion");
        unconfirmedL3.setMemoryLayer("L3");
        unconfirmedL3.setContent("未确认画像绝不应注入");
        when(memoryMapper.selectList(any())).thenReturn(List.of(unconfirmedL3));

        String prompt = service.buildPromptContext(7L, 100L, null, null);
        assertThat(prompt).isEmpty();
    }

    @Test
    void l3SynthesisRequiresAtLeastOneConfirmedL2Fact() {
        AssistantMemoryMapper memoryMapper = mock(AssistantMemoryMapper.class);
        when(memoryMapper.selectList(any())).thenReturn(List.of());

        AssistantMemoryService service = createService(
            memoryMapper, mock(AssistantMemoryUsageMapper.class), mock(AssistantSessionMapper.class),
            mock(AssistantTurnMapper.class), mock(WrongQuestionMapper.class));

        assertThatThrownBy(() -> service.synthesizeCourseProfile(7L, 100L))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("L2");
    }

    @Test
    void l1TracesAggregatesRecentTurnsAndWrongQuestions() {
        AssistantTurnMapper turnMapper = mock(AssistantTurnMapper.class);
        WrongQuestionMapper wrongQuestionMapper = mock(WrongQuestionMapper.class);

        AssistantTurn recentTurn = new AssistantTurn();
        recentTurn.setId(301L);
        recentTurn.setSessionId(15L);
        recentTurn.setRequestId("req-301");
        recentTurn.setQuestion("什么是平衡二叉树的 LL 旋转？");
        recentTurn.setAnswer("LL 型失衡需要右单旋恢复平衡。");
        recentTurn.setCreatedAt(LocalDateTime.now().minusDays(1));
        when(turnMapper.findRecentByUserCourseSince(eq(7L), eq(100L), any())).thenReturn(List.of(recentTurn));

        WrongQuestion wq = new WrongQuestion();
        wq.setId(401L);
        wq.setUserId(7L);
        wq.setCourseId(100L);
        wq.setQuestionContent("快速排序最坏时间复杂度是？");
        wq.setCorrectAnswer("O(n^2)");
        wq.setCreatedAt(LocalDateTime.now().minusHours(6));
        when(wrongQuestionMapper.findByUserAndCourse(7L, 100L)).thenReturn(List.of(wq));

        AssistantMemoryService service = createService(
            mock(AssistantMemoryMapper.class), mock(AssistantMemoryUsageMapper.class),
            mock(AssistantSessionMapper.class), turnMapper, wrongQuestionMapper);

        List<AssistantMemoryService.L1TraceView> traces = service.listL1Traces(7L, 100L);

        assertThat(traces).hasSize(2);
        assertThat(traces.stream().map(AssistantMemoryService.L1TraceView::traceType))
            .containsExactlyInAnyOrder("WRONG_QUESTION", "SESSION_TURN");
    }
}
