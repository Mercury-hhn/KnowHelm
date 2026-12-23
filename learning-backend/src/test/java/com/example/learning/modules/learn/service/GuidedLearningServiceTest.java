package com.example.learning.modules.learn.service;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.admin.entity.AdminSettings;
import com.example.learning.modules.admin.mapper.AdminSettingsMapper;
import com.example.learning.modules.admin.service.AdminSettingsService;
import com.example.learning.modules.course.mapper.SectionMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class GuidedLearningServiceTest {

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void rejectsEveryGenerationBeforeMockOrModelWhenAiDisabled(boolean mockMode) {
        AdminSettingsMapper settingsMapper = mock(AdminSettingsMapper.class);
        AdminSettings settings = new AdminSettings();
        settings.setEnableAi(false);
        when(settingsMapper.selectCurrentById(1L)).thenReturn(settings);
        ChatModel chatModel = mock(ChatModel.class);
        SectionMapper sectionMapper = mock(SectionMapper.class);
        StaticListableBeanFactory beanFactory = new StaticListableBeanFactory();
        beanFactory.addBean("chatModel", chatModel);
        beanFactory.addBean("sectionMapper", sectionMapper);
        GuidedLearningService service = new GuidedLearningService(
            beanFactory.getBeanProvider(ChatModel.class),
            beanFactory.getBeanProvider(SectionMapper.class),
            new AdminSettingsService(settingsMapper),
            mockMode,
            1000
        );

        try {
            assertThatThrownBy(() -> service.locateKnowledgePoints(1L, 3))
                .isInstanceOf(BizException.class)
                .hasMessage("AI 功能已被管理员关闭");
            assertThatThrownBy(() -> service.generateExplanation("极限", 1L))
                .isInstanceOf(BizException.class)
                .hasMessage("AI 功能已被管理员关闭");
            assertThatThrownBy(() -> service.generateSummary(1L, List.of("极限"), 20))
                .isInstanceOf(BizException.class)
                .hasMessage("AI 功能已被管理员关闭");
            verifyNoInteractions(chatModel, sectionMapper);
            verify(settingsMapper, times(3)).selectCurrentById(1L);
            verifyNoMoreInteractions(settingsMapper);
        } finally {
            service.shutdown();
        }
    }

    @Test
    void checksAiAgainInsideWorkerAndPreservesDisabledError() {
        AdminSettingsService settings = mock(AdminSettingsService.class);
        doNothing().doThrow(new BizException(503, "AI 功能已被管理员关闭"))
            .when(settings).requireAiEnabled();
        ChatModel chatModel = mock(ChatModel.class);
        SectionMapper sectionMapper = mock(SectionMapper.class);
        StaticListableBeanFactory beanFactory = new StaticListableBeanFactory();
        beanFactory.addBean("chatModel", chatModel);
        beanFactory.addBean("sectionMapper", sectionMapper);
        GuidedLearningService service = new GuidedLearningService(
            beanFactory.getBeanProvider(ChatModel.class),
            beanFactory.getBeanProvider(SectionMapper.class),
            settings,
            false,
            5000
        );

        try {
            assertThatThrownBy(() -> service.generateExplanation("极限", 1L))
                .isInstanceOf(BizException.class)
                .hasMessage("AI 功能已被管理员关闭")
                .extracting("code").isEqualTo(503);
            verify(settings, times(2)).requireAiEnabled();
            verifyNoInteractions(chatModel, sectionMapper);
        } finally {
            service.shutdown();
        }
    }

    @Test
    void returnsMockKnowledgePointsWhenMockEnabled() {
        GuidedLearningService service = newService(true);

        GuidedLearningService.KnowledgePointsResult result = service.locateKnowledgePoints(1L, 3);

        assertThat(result.mock()).isTrue();
        assertThat(result.knowledgePoints()).hasSize(3);
    }

    @Test
    void rejectsKnowledgePointLocationWhenRealModeHasNoChatModel() {
        GuidedLearningService service = newService(false);

        assertThatThrownBy(() -> service.locateKnowledgePoints(1L, 3))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("智能导学知识点分析 当前未接入真实模型服务");
    }

    @Test
    void rejectsExplanationWhenRealModeHasNoChatModel() {
        GuidedLearningService service = newService(false);

        assertThatThrownBy(() -> service.generateExplanation("极限", 1L))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("智能导学讲解生成 当前未接入真实模型服务");
    }

    @Test
    void rejectsSummaryWhenRealModeHasNoChatModel() {
        GuidedLearningService service = newService(false);

        assertThatThrownBy(() -> service.generateSummary(1L, List.of("极限"), 20))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("智能导学学习总结 当前未接入真实模型服务");
    }

    private GuidedLearningService newService(boolean mock) {
        StaticListableBeanFactory beanFactory = new StaticListableBeanFactory();
        return new GuidedLearningService(
            beanFactory.getBeanProvider(org.springframework.ai.chat.model.ChatModel.class),
            beanFactory.getBeanProvider(com.example.learning.modules.course.mapper.SectionMapper.class),
            org.mockito.Mockito.mock(AdminSettingsService.class),
            mock,
            1000
        );
    }
}
