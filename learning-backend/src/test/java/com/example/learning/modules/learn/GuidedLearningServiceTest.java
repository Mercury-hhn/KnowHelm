package com.example.learning.modules.learn;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.admin.service.AdminSettingsService;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.learn.service.GuidedLearningService;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class GuidedLearningServiceTest {

    @Test
    void returnsMockKnowledgePointsOnlyWhenMockModeEnabled() {
        GuidedLearningService service = new GuidedLearningService(
            provider(null, ChatModel.class),
            provider(null, SectionMapper.class),
            mock(AdminSettingsService.class),
            true,
            1000
        );

        GuidedLearningService.KnowledgePointsResult result = service.locateKnowledgePoints(1L, 3);

        assertThat(result.mock()).isTrue();
        assertThat(result.knowledgePoints()).isNotEmpty();
    }

    @Test
    void throwsWhenKnowledgePointAnalysisRunsWithoutRealModel() {
        GuidedLearningService service = new GuidedLearningService(
            provider(null, ChatModel.class),
            provider(null, SectionMapper.class),
            mock(AdminSettingsService.class),
            false,
            1000
        );

        assertThatThrownBy(() -> service.locateKnowledgePoints(1L, 3))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("智能导学知识点分析")
            .extracting("code")
            .isEqualTo(503);
    }

    @Test
    void throwsWhenExplanationRunsWithoutRealModel() {
        GuidedLearningService service = new GuidedLearningService(
            provider(null, ChatModel.class),
            provider(null, SectionMapper.class),
            mock(AdminSettingsService.class),
            false,
            1000
        );

        assertThatThrownBy(() -> service.generateExplanation("极限与连续", 1L))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("智能导学讲解生成")
            .extracting("code")
            .isEqualTo(503);
    }

    @Test
    void throwsWhenSummaryRunsWithoutRealModel() {
        GuidedLearningService service = new GuidedLearningService(
            provider(null, ChatModel.class),
            provider(null, SectionMapper.class),
            mock(AdminSettingsService.class),
            false,
            1000
        );

        assertThatThrownBy(() -> service.generateSummary(1L, List.of("函数"), 20))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("智能导学学习总结")
            .extracting("code")
            .isEqualTo(503);
    }

    @Test
    void allowsRealModeConstructionWhenChatModelIsPresent() {
        GuidedLearningService service = new GuidedLearningService(
            provider(mock(ChatModel.class), ChatModel.class),
            provider(null, SectionMapper.class),
            mock(AdminSettingsService.class),
            false,
            1000
        );

        assertThat(service).isNotNull();
    }

    private <T> ObjectProvider<T> provider(T bean, Class<T> type) {
        DefaultListableBeanFactory factory = new DefaultListableBeanFactory();
        if (bean != null) {
            factory.registerSingleton(type.getSimpleName(), bean);
        }
        return factory.getBeanProvider(type);
    }
}
