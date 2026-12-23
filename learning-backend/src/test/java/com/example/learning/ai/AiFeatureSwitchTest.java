package com.example.learning.ai;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.admin.entity.AdminSettings;
import com.example.learning.modules.admin.mapper.AdminSettingsMapper;
import com.example.learning.modules.admin.service.AdminSettingsService;
import org.junit.jupiter.api.Test;
import org.apache.ibatis.builder.annotation.MapperAnnotationBuilder;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import org.springframework.ai.chat.model.ChatModel;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class AiFeatureSwitchTest {
    private final AdminSettingsMapper settingsMapper = mock(AdminSettingsMapper.class);
    private final AdminSettings settings = new AdminSettings();
    private final AdminSettingsService settingsService = new AdminSettingsService(settingsMapper);
    private final AiModelInvoker invoker = mock(AiModelInvoker.class);
    private final AiChatSubService chat = mock(AiChatSubService.class);
    private final AiGradingSubService grading = mock(AiGradingSubService.class);
    private final AiQuizSubService quiz = mock(AiQuizSubService.class);
    private final AiRerankSubService rerank = mock(AiRerankSubService.class);
    private final AiService service = new AiService(invoker, chat, grading, quiz, rerank, settingsService);

    AiFeatureSwitchTest() {
        settings.setEnableAi(false);
        when(settingsMapper.selectCurrentById(1L)).thenReturn(settings);
    }

    @Test
    void disabledRejectsAllFacadeGenerationPathsBeforeDelegation() {
        List<Runnable> operations = List.of(
            () -> service.grade("answer", "rubric", 100),
            () -> service.assistantChat(1L, "question", List.of()),
            () -> service.assistantChat(2L, 1L, "question", List.of()),
            () -> service.assistantChatWithSources(1L, "question", List.of()),
            () -> service.assistantChatWithSources(2L, 1L, "question", List.of()),
            () -> service.assistantChatWithSources(2L, 1L, "question", List.of(), 3L, "turn"),
            () -> service.assistantChatWithSourcesWithoutSuggestions(2L, 1L, "question", List.of(), 3L, "turn"),
            () -> service.groundedAssistantChatWithEvidence(2L, 1L, "question", List.of(), List.of()),
            () -> service.rerank(2L, "home", List.of()),
            () -> service.generateQuiz(1L, List.of("choice"), 1),
            () -> service.generateQuizEnhanced(1L, List.of("choice"), 1, "easy", false),
            () -> service.validateQuizQuestion(null),
            () -> service.mimicExamQuestions(null, 1, 1L)
        );
        for (Runnable operation : operations) {
            assertThatThrownBy(operation::run).isInstanceOfSatisfying(BizException.class,
                error -> assertThat(error.getCode()).isEqualTo(503));
        }
        verifyNoInteractions(invoker, chat, grading, quiz, rerank);
    }

    @Test
    void settingChangesTakeEffectWithoutRestartAndEnabledPreservesResult() {
        var result = new AiService.GradeResult(73, "feedback");
        when(grading.grade("answer", "rubric", 100)).thenReturn(result);
        settings.setEnableAi(true);
        assertThat(service.grade("answer", "rubric", 100)).isSameAs(result);
        settings.setEnableAi(false);
        assertThatThrownBy(() -> service.grade("answer", "rubric", 100)).isInstanceOf(BizException.class);
        verify(grading, times(1)).grade("answer", "rubric", 100);
    }

    @Test
    void disabledStartupProbeNeverCallsProvider() {
        ChatModel model = mock(ChatModel.class);
        when(invoker.getChatModel()).thenReturn(model);
        service.checkConnectivity();
        verify(invoker, never()).callWithTimeout(any());
        verifyNoInteractions(model);
    }

    @Test
    void ruleBasedMemorySuggestionsRemainAvailableWhileDisabled() {
        service.createMemorySuggestions(2L, 1L, "preference", 3L, "turn");
        verify(chat).createMemorySuggestions(2L, 1L, "preference", 3L, "turn");
        verifyNoInteractions(settingsMapper, invoker);
    }

    @Test
    void settingsGuardQueryBypassesSessionAndSecondLevelCaches() {
        MybatisConfiguration config = new MybatisConfiguration();
        new MapperAnnotationBuilder(config, AdminSettingsMapper.class).parse();
        var statement = config.getMappedStatement(AdminSettingsMapper.class.getName() + ".selectCurrentById");
        assertThat(statement.isUseCache()).isFalse();
        assertThat(statement.isFlushCacheRequired()).isTrue();
        assertThat(statement.getBoundSql(java.util.Map.of("id", 1L)).getSql())
            .isEqualTo("SELECT * FROM admin_settings WHERE id = ?");
    }
}
