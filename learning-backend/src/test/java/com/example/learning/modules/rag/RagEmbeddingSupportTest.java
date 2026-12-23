package com.example.learning.modules.rag;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.admin.service.AdminSettingsService;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.util.unit.DataSize;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RagEmbeddingSupportTest {

    @Test
    void providerAuthFailureReturnsActionableMessage() {
        EmbeddingModel embeddingModel = mock(EmbeddingModel.class);
        when(embeddingModel.embed(List.of("监督学习")))
            .thenThrow(new RuntimeException("401 Unauthorized"));

        RagEmbeddingSupport support = new RagEmbeddingSupport(
            providerOf(EmbeddingModel.class, embeddingModel),
            false,
            1536,
            DataSize.ofMegabytes(1),
            mock(AdminSettingsService.class)
        );

        assertThatThrownBy(() -> support.generateEmbeddings(List.of("监督学习")))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("RAG 向量提供方鉴权失败");
    }

    @Test
    void disabledAiRejectsEmbeddingBeforeCallingModel() {
        EmbeddingModel embeddingModel = mock(EmbeddingModel.class);
        AdminSettingsService settings = mock(AdminSettingsService.class);
        BizException disabled = new BizException(503, "AI 功能已被管理员关闭");
        doThrow(disabled).when(settings).requireAiEnabled();
        RagEmbeddingSupport support = new RagEmbeddingSupport(
            providerOf(EmbeddingModel.class, embeddingModel), false, 2,
            DataSize.ofMegabytes(1), settings);

        assertThatThrownBy(() -> support.generateEmbeddings(List.of("监督学习")))
            .isSameAs(disabled);
        verifyNoInteractions(embeddingModel);
    }

    @Test
    void disablingAiBetweenBatchesStopsRemainingModelCalls() {
        EmbeddingModel embeddingModel = mock(EmbeddingModel.class);
        AdminSettingsService settings = mock(AdminSettingsService.class);
        BizException disabled = new BizException(503, "AI 功能已被管理员关闭");
        List<String> texts = IntStream.range(0, 11).mapToObj(index -> "文本" + index).toList();
        when(embeddingModel.embed(texts.subList(0, 10))).thenAnswer(invocation -> {
            doThrow(disabled).when(settings).requireAiEnabled();
            return IntStream.range(0, 10).mapToObj(index -> new float[] {0.1f, 0.2f}).toList();
        });
        RagEmbeddingSupport support = new RagEmbeddingSupport(
            providerOf(EmbeddingModel.class, embeddingModel), false, 2,
            DataSize.ofMegabytes(1), settings);

        assertThatThrownBy(() -> support.generateEmbeddings(texts)).isSameAs(disabled);
        verify(embeddingModel, times(1)).embed(anyList());
        verify(settings, times(3)).requireAiEnabled();
    }

    private <T> ObjectProvider<T> providerOf(Class<T> type, T instance) {
        return new StaticListableBeanFactory(Map.of("bean", instance)).getBeanProvider(type);
    }
}
