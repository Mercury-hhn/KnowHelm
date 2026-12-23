package com.example.learning.modules.knowledge;

import com.example.learning.modules.knowledge.entity.KnowledgeEntity;
import com.example.learning.modules.knowledge.entity.KnowledgeRelation;
import com.example.learning.modules.knowledge.mapper.KnowledgeEntityMapper;
import com.example.learning.modules.knowledge.mapper.KnowledgeRelationMapper;
import com.example.learning.modules.knowledge.model.KnowledgeEntitySearchView;
import com.example.learning.modules.knowledge.service.KnowledgeGraphService;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.admin.service.AdminSettingsService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KnowledgeGraphServiceTest {

    @Mock
    private ChatModel chatModel;

    @Mock
    private EmbeddingModel embeddingModel;

    @Mock
    private KnowledgeEntityMapper entityMapper;

    @Mock
    private KnowledgeRelationMapper relationMapper;

    @Mock
    private AdminSettingsService adminSettingsService;

    private KnowledgeGraphService currentService;

    @AfterEach
    void tearDown() {
        if (currentService == null) {
            return;
        }
        Object executor = ReflectionTestUtils.getField(currentService, "executorService");
        if (executor instanceof ExecutorService executorService) {
            executorService.shutdownNow();
        }
    }

    @Test
    void disabledAiRejectsAllAiEntriesBeforeProvidersOrPersistence() {
        currentService = buildService(chatModel, embeddingModel, entityMapper, relationMapper, false);
        doThrow(new BizException(503, "AI 功能已被管理员关闭"))
            .when(adminSettingsService).requireAiEnabled();

        assertThatThrownBy(() -> currentService.extractEntities(1L, "监督学习"))
            .isInstanceOf(BizException.class).hasMessage("AI 功能已被管理员关闭");
        assertThatThrownBy(() -> currentService.saveEntities(1L,
            List.of(Map.of("name", "监督学习")), List.of(), false, "ticket", null, null))
            .isInstanceOf(BizException.class).hasMessage("AI 功能已被管理员关闭");
        assertThatThrownBy(() -> currentService.semanticSearch(1L, "监督学习", 5))
            .isInstanceOf(BizException.class).hasMessage("AI 功能已被管理员关闭");
        verifyNoInteractions(chatModel, embeddingModel, entityMapper, relationMapper);
    }

    @Test
    void disabledAiDoesNotReturnMockOrKeywordFallback() {
        currentService = buildService(chatModel, embeddingModel, entityMapper, relationMapper, true);
        doThrow(new BizException(503, "AI 功能已被管理员关闭"))
            .when(adminSettingsService).requireAiEnabled();

        assertThatThrownBy(() -> currentService.extractEntities(1L, "监督学习"))
            .isInstanceOf(BizException.class).hasMessage("AI 功能已被管理员关闭");
        assertThatThrownBy(() -> currentService.semanticSearch(1L, "监督学习", 5))
            .isInstanceOf(BizException.class).hasMessage("AI 功能已被管理员关闭");
        verifyNoInteractions(chatModel, embeddingModel, entityMapper, relationMapper);
    }

    @Test
    void disabledAiBeforeWorkerExecutionPreventsChatCall() {
        currentService = buildService(chatModel, embeddingModel, entityMapper, relationMapper, false);
        doNothing().doThrow(new BizException(503, "AI 功能已被管理员关闭"))
            .when(adminSettingsService).requireAiEnabled();

        assertThatThrownBy(() -> currentService.extractEntities(1L, "监督学习"))
            .isInstanceOf(BizException.class).hasMessage("AI 功能已被管理员关闭");
        verifyNoInteractions(chatModel, embeddingModel, entityMapper, relationMapper);
    }

    @Test
    void disabledAiBeforeEmbeddingDoesNotFallBackToKeywordSearch() {
        currentService = buildService(chatModel, embeddingModel, entityMapper, relationMapper, false);
        doNothing().doThrow(new BizException(503, "AI 功能已被管理员关闭"))
            .when(adminSettingsService).requireAiEnabled();

        assertThatThrownBy(() -> currentService.semanticSearch(1L, "监督学习", 5))
            .isInstanceOf(BizException.class).hasMessage("AI 功能已被管理员关闭");
        verifyNoInteractions(chatModel, embeddingModel, entityMapper, relationMapper);
    }

    @Test
    void disabledSavePreservesExtractionTicketForLaterRetry() {
        currentService = buildService(new CapturingChatModel("""
            {"entities":[{"name":"监督学习","type":"concept","description":"学习范式","importance":4}],
             "relations":[]}
            """), null, entityMapper, relationMapper, false);
        KnowledgeGraphService.EntityExtractionResult extraction = currentService.extractEntities(1L, "监督学习是一种学习范式");
        doNothing().doThrow(new BizException(503, "AI 功能已被管理员关闭"))
            .when(adminSettingsService).requireAiEnabled();

        assertThatThrownBy(() -> currentService.saveEntities(1L, extraction.entities(), extraction.relations(),
            false, extraction.extractionToken(), null, null))
            .isInstanceOf(BizException.class).hasMessage("AI 功能已被管理员关闭");
        verifyNoInteractions(entityMapper, relationMapper);

        doNothing().when(adminSettingsService).requireAiEnabled();
        doAnswer(invocation -> {
            ((KnowledgeEntity) invocation.getArgument(0)).setId(10L);
            return 1;
        }).when(entityMapper).upsertScopedEntity(any(KnowledgeEntity.class));
        KnowledgeGraphService.SaveResult saved = currentService.saveEntities(1L, extraction.entities(),
            extraction.relations(), false, extraction.extractionToken(), null, null);
        assertThat(saved.error()).isNull();
        assertThat(saved.entityCount()).isEqualTo(1);
        verify(entityMapper).upsertScopedEntity(any(KnowledgeEntity.class));
    }

    @Test
    void existingGraphReadsDoNotConsultAiSwitch() {
        currentService = buildService(chatModel, embeddingModel, entityMapper, relationMapper, false);
        when(entityMapper.findByCourseId(1L)).thenReturn(List.of());
        when(relationMapper.findByEntityId(10L)).thenReturn(List.of());

        assertThat(currentService.getGraphData(1L).nodes()).isEmpty();
        assertThat(currentService.getRelatedEntities(10L)).isEmpty();
        verifyNoInteractions(adminSettingsService, chatModel, embeddingModel);
    }

    @Test
    void extractEntitiesReturnsControlledEmptyResultWhenMockEnabled() {
        currentService = buildService(chatModel, null, null, null, true);

        KnowledgeGraphService.EntityExtractionResult result = currentService.extractEntities(1L, "机器学习导论");

        assertThat(result.mock()).isTrue();
        assertThat(result.entities()).isEmpty();
        assertThat(result.relations()).isEmpty();
        assertThat(result.message()).contains("未接入真实 AI");
        assertThat(result.extractionToken()).isNull();
        verifyNoInteractions(chatModel);
    }

    @Test
    void extractEntitiesThrowsWhenModelFails() {
        when(chatModel.call(any(Prompt.class))).thenThrow(new RuntimeException("service unavailable"));
        currentService = buildService(chatModel, null, null, null, false);

        assertThatThrownBy(() -> currentService.extractEntities(2L, "监督学习与回归"))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("暂不可用");
    }

    @Test
    void extractEntitiesThrowsWhenModelMissingAndMockDisabled() {
        currentService = buildService(null, null, null, null, false);

        assertThatThrownBy(() -> currentService.extractEntities(2L, "监督学习与回归"))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("暂不可用");
    }

    @Test
    void saveEntitiesRejectsMockPayload() {
        currentService = buildService(null, null, null, null, false);

        KnowledgeGraphService.SaveResult result = currentService.saveEntities(
            1L,
            List.of(Map.of("name", "机器学习")),
            List.of(),
            true,
            null,
            null,
            null
        );

        assertThat(result.entityCount()).isZero();
        assertThat(result.relationCount()).isZero();
        assertThat(result.error()).contains("禁止保存模拟抽取结果");
    }

    @Test
    void extractEntitiesReturnsTokenWhenModelSucceeds() {
        currentService = buildService(
            new CapturingChatModel("""
                {
                  "entities": [
                    {"name":"机器学习","type":"concept","description":"核心概念","importance":5}
                  ],
                  "relations": []
                }
                """),
            null,
            null,
            null,
            false
        );

        KnowledgeGraphService.EntityExtractionResult result = currentService.extractEntities(3L, "机器学习是人工智能的重要分支");

        assertThat(result.mock()).isFalse();
        assertThat(result.entities()).hasSize(1);
        assertThat(result.extractionToken()).isNotBlank();
    }

    @Test
    void extractEntitiesNormalizesModelPayload() {
        currentService = buildService(
            new CapturingChatModel("""
                {
                  "entities": [
                    {"name":"  机器学习  ","type":"topic","description":"  核心概念  ","importance":9},
                    {"name":"机器学习","type":"topic","description":"重复项","importance":1},
                    {"name":"线性回归","type":"equation","description":"算法公式","importance":0}
                  ],
                  "relations": [
                    {"source":"机器学习","target":"线性回归","type":"depends_on","strength":1.2},
                    {"source":"不存在","target":"线性回归","type":"related","strength":0.5}
                  ]
                }
                """),
            null,
            null,
            null,
            false
        );

        KnowledgeGraphService.EntityExtractionResult result = currentService.extractEntities(4L, "机器学习与线性回归");

        assertThat(result.entities()).hasSize(2);
        assertThat(result.entities().get(0)).containsEntry("type", "concept");
        assertThat(result.entities().get(0)).containsEntry("importance", 5);
        assertThat(result.entities().get(1)).containsEntry("type", "formula");
        assertThat(result.entities().get(1)).containsEntry("importance", 1);
        assertThat(result.relations()).hasSize(1);
        assertThat(result.relations().get(0)).containsEntry("type", "prerequisite");
        assertThat(result.relations().get(0)).containsEntry("strength", 1.0);
    }

    @Test
    void extractEntitiesSkipsGenericEntitiesAndTrimsDescription() {
        currentService = buildService(
            new CapturingChatModel("""
                {
                  "entities": [
                    {"name":"课程","type":"concept","description":"不应该保留","importance":3},
                    {"name":"线性回归","type":"concept","description":"这是一个非常长的描述这是一个非常长的描述这是一个非常长的描述这是一个非常长的描述这是一个非常长的描述","importance":4}
                  ],
                  "relations": []
                }
                """),
            null,
            null,
            null,
            false
        );

        KnowledgeGraphService.EntityExtractionResult result = currentService.extractEntities(4L, "课程中介绍线性回归");

        assertThat(result.entities()).hasSize(1);
        assertThat(result.entities().get(0)).containsEntry("name", "线性回归");
        assertThat(result.entities().get(0).get("description").toString().length()).isLessThanOrEqualTo(72);
    }

    @Test
    void saveEntitiesRejectsMissingExtractionToken() {
        currentService = buildService(null, null, entityMapper, relationMapper, false);

        KnowledgeGraphService.SaveResult result = currentService.saveEntities(
            1L,
            List.of(Map.of("name", "机器学习", "type", "concept")),
            List.of(),
            false,
            null,
            null,
            null
        );

        assertThat(result.entityCount()).isZero();
        assertThat(result.error()).contains("抽取结果已失效");
        verifyNoInteractions(entityMapper, relationMapper);
    }

    @Test
    void saveEntitiesRejectsInvalidEntityType() {
        currentService = buildService(
            new CapturingChatModel("""
                {
                  "entities": [
                    {"name":"机器学习","type":"concept","description":"核心概念","importance":5}
                  ],
                  "relations": []
                }
                """),
            null,
            entityMapper,
            relationMapper,
            false
        );

        KnowledgeGraphService.EntityExtractionResult extraction = currentService.extractEntities(6L, "机器学习");
        KnowledgeGraphService.SaveResult result = currentService.saveEntities(
            6L,
            List.of(Map.of("name", "机器学习", "type", "invalid_type", "description", "核心概念", "importance", 5)),
            List.of(),
            false,
            extraction.extractionToken(),
            null,
            null
        );

        assertThat(result.entityCount()).isZero();
        assertThat(result.error()).contains("实体类型仅支持");
        verifyNoInteractions(entityMapper, relationMapper);
    }

    @Test
    void saveEntitiesRejectsTamperedPayloadEvenWithValidToken() {
        currentService = buildService(
            new CapturingChatModel("""
                {
                  "entities": [
                    {"name":"机器学习","type":"concept","description":"核心概念","importance":5}
                  ],
                  "relations": []
                }
                """),
            null,
            entityMapper,
            relationMapper,
            false
        );

        KnowledgeGraphService.EntityExtractionResult extraction = currentService.extractEntities(5L, "机器学习");
        KnowledgeGraphService.SaveResult result = currentService.saveEntities(
            5L,
            List.of(Map.of("name", "深度学习", "type", "concept", "description", "核心概念", "importance", 5)),
            List.of(),
            false,
            extraction.extractionToken(),
            null,
            null
        );

        assertThat(result.entityCount()).isZero();
        assertThat(result.error()).contains("实体与抽取结果不一致");
        verifyNoInteractions(entityMapper, relationMapper);
    }

    @Test
    void saveEntitiesRejectsTokenIssuedToDifferentPrincipal() {
        currentService = buildService(
            new CapturingChatModel("""
                {
                  "entities": [
                    {"name":"机器学习","type":"concept","description":"核心概念","importance":5}
                  ],
                  "relations": []
                }
                """),
            null,
            entityMapper,
            relationMapper,
            false
        );

        KnowledgeGraphService.EntityExtractionResult extraction =
            currentService.extractEntities(5L, "机器学习", 100L, "TEACHER");
        KnowledgeGraphService.SaveResult result = currentService.saveEntities(
            5L,
            List.of(Map.of("name", "机器学习", "type", "concept", "description", "核心概念", "importance", 5)),
            List.of(),
            false,
            extraction.extractionToken(),
            null,
            null,
            200L,
            "TEACHER"
        );

        assertThat(result.entityCount()).isZero();
        assertThat(result.error()).contains("当前账号不匹配");
        verifyNoInteractions(entityMapper, relationMapper);
    }

    @Test
    void saveEntitiesPersistsSubsetOfExtractedPayloadWithValidToken() {
        AtomicLong entityIds = new AtomicLong(100L);
        doAnswer(invocation -> {
            KnowledgeEntity entity = invocation.getArgument(0);
            entity.setId(entityIds.getAndIncrement());
            return 1;
        }).when(entityMapper).upsertScopedEntity(any(KnowledgeEntity.class));
        when(entityMapper.updateEmbeddingText(any(Long.class), anyString())).thenReturn(1);
        when(relationMapper.insert(any(KnowledgeRelation.class))).thenReturn(1);

        currentService = buildService(
            new CapturingChatModel("""
                {
                  "entities": [
                    {"name":"机器学习","type":"concept","description":"核心概念","importance":5},
                    {"name":"监督学习","type":"concept","description":"学习范式","importance":4}
                  ],
                  "relations": [
                    {"source":"机器学习","target":"监督学习","type":"contains","strength":0.8}
                  ]
                }
                """),
            null,
            entityMapper,
            relationMapper,
            false
        );

        KnowledgeGraphService.EntityExtractionResult extraction = currentService.extractEntities(8L, "机器学习包含监督学习");
        KnowledgeGraphService.SaveResult result = currentService.saveEntities(
            8L,
            List.of(
                Map.of("name", "机器学习", "type", "concept", "description", "核心概念", "importance", 5),
                Map.of("name", "监督学习", "type", "concept", "description", "学习范式", "importance", 4)
            ),
            List.of(Map.of("source", "机器学习", "target", "监督学习", "type", "contains", "strength", 0.8)),
            false,
            extraction.extractionToken(),
            11L,
            22L
        );

        assertThat(result.error()).isNull();
        assertThat(result.entityCount()).isEqualTo(2);
        assertThat(result.relationCount()).isEqualTo(1);
        verify(entityMapper, times(2)).upsertScopedEntity(any(KnowledgeEntity.class));
        verify(entityMapper, times(2)).updateEmbeddingText(any(Long.class), anyString());
        verify(relationMapper).insert(any(KnowledgeRelation.class));
    }

    @Test
    void saveEntitiesRejectsReusedExtractionToken() {
        AtomicLong entityIds = new AtomicLong(700L);
        doAnswer(invocation -> {
            KnowledgeEntity entity = invocation.getArgument(0);
            entity.setId(entityIds.getAndIncrement());
            return 1;
        }).when(entityMapper).upsertScopedEntity(any(KnowledgeEntity.class));
        when(entityMapper.updateEmbeddingText(any(Long.class), anyString())).thenReturn(1);

        currentService = buildService(
            new CapturingChatModel("""
                {
                  "entities": [
                    {"name":"机器学习","type":"concept","description":"核心概念","importance":5}
                  ],
                  "relations": []
                }
                """),
            null,
            entityMapper,
            relationMapper,
            false
        );

        KnowledgeGraphService.EntityExtractionResult extraction =
            currentService.extractEntities(13L, "机器学习", 100L, "TEACHER");
        KnowledgeGraphService.SaveResult first = currentService.saveEntities(
            13L,
            List.of(Map.of("name", "机器学习", "type", "concept", "description", "核心概念", "importance", 5)),
            List.of(),
            false,
            extraction.extractionToken(),
            null,
            null,
            100L,
            "TEACHER"
        );
        KnowledgeGraphService.SaveResult second = currentService.saveEntities(
            13L,
            List.of(Map.of("name", "机器学习", "type", "concept", "description", "核心概念", "importance", 5)),
            List.of(),
            false,
            extraction.extractionToken(),
            null,
            null,
            100L,
            "TEACHER"
        );

        assertThat(first.error()).isNull();
        assertThat(second.entityCount()).isZero();
        assertThat(second.error()).contains("抽取结果已失效");
    }

    @Test
    void extractionTicketRedisPersistFailureFailsClosedWhenFallbackDisabled() {
        currentService = buildService(
            new CapturingChatModel("""
                {
                  "entities": [
                    {"name":"机器学习","type":"concept","description":"核心概念","importance":5}
                  ],
                  "relations": []
                }
                """),
            null,
            entityMapper,
            relationMapper,
            false
        );
        ReflectionTestUtils.setField(currentService, "localTicketFallbackEnabled", false);
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        currentService.setMeterRegistry(registry);
        currentService.setRedisTemplate(failingRedis("persist failed"));

        assertThatThrownBy(() -> currentService.extractEntities(14L, "机器学习", 100L, "TEACHER"))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("暂不可保存");
        assertThat(registry.counter("knowledge.graph.extraction.ticket", "outcome", "redis.failure").count()).isEqualTo(1.0);
        assertThat(registry.counter("knowledge.graph.extraction.ticket", "outcome", "fallback.disabled").count()).isEqualTo(1.0);
    }

    @Test
    void extractionTicketAbsentRedisFailsClosedWhenFallbackDisabled() {
        currentService = buildService(
            new CapturingChatModel("""
                {
                  "entities": [
                    {"name":"机器学习","type":"concept","description":"核心概念","importance":5}
                  ],
                  "relations": []
                }
                """),
            null,
            entityMapper,
            relationMapper,
            false
        );
        ReflectionTestUtils.setField(currentService, "localTicketFallbackEnabled", false);
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        currentService.setMeterRegistry(registry);

        assertThatThrownBy(() -> currentService.extractEntities(18L, "机器学习", 100L, "TEACHER"))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("暂不可保存");
        assertThat(registry.counter("knowledge.graph.extraction.ticket", "outcome", "fallback.disabled").count()).isEqualTo(1.0);
    }

    @Test
    void extractionTicketUncertainRedisPersistFailsClosedEvenWithLocalFallback() {
        currentService = buildService(
            new CapturingChatModel("""
                {
                  "entities": [
                    {"name":"机器学习","type":"concept","description":"核心概念","importance":5}
                  ],
                  "relations": []
                }
                """),
            null,
            entityMapper,
            relationMapper,
            false
        );
        ReflectionTestUtils.setField(currentService, "localTicketFallbackEnabled", true);
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        currentService.setMeterRegistry(registry);
        currentService.setRedisTemplate(failingRedis("persist failed"));

        assertThatThrownBy(() -> currentService.extractEntities(15L, "机器学习", 100L, "TEACHER"))
            .isInstanceOf(BizException.class).hasMessageContaining("暂不可保存");
        assertThat((Map<?, ?>) ReflectionTestUtils.getField(currentService, "extractionTickets")).isEmpty();
        assertThat(registry.counter("knowledge.graph.extraction.ticket", "outcome", "fallback.disabled").count()).isEqualTo(1.0);
    }

    @Test
    void extractionTicketRedisSuccessPersistsAndLoadsForSamePrincipal() {
        AtomicLong entityIds = new AtomicLong(800L);
        doAnswer(invocation -> {
            KnowledgeEntity entity = invocation.getArgument(0);
            entity.setId(entityIds.getAndIncrement());
            return 1;
        }).when(entityMapper).upsertScopedEntity(any(KnowledgeEntity.class));
        when(entityMapper.updateEmbeddingText(any(Long.class), anyString())).thenReturn(1);

        currentService = buildService(
            new CapturingChatModel("""
                {
                  "entities": [
                    {"name":"机器学习","type":"concept","description":"核心概念","importance":5}
                  ],
                  "relations": []
                }
                """),
            null,
            entityMapper,
            relationMapper,
            false
        );
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        currentService.setMeterRegistry(registry);
        currentService.setRedisTemplate(storingRedis());

        KnowledgeGraphService.EntityExtractionResult extraction =
            currentService.extractEntities(16L, "机器学习", 100L, "TEACHER");
        KnowledgeGraphService.SaveResult result = currentService.saveEntities(
            16L,
            List.of(Map.of("name", "机器学习", "type", "concept", "description", "核心概念", "importance", 5)),
            List.of(),
            false,
            extraction.extractionToken(),
            null,
            null,
            100L,
            "TEACHER"
        );

        assertThat(result.error()).isNull();
        assertThat(registry.counter("knowledge.graph.extraction.ticket", "outcome", "redis.success").count()).isEqualTo(2.0);
        assertThat(currentService.saveEntities(16L, extraction.entities(), extraction.relations(), false,
            extraction.extractionToken(), null, null, 100L, "TEACHER").entityCount()).isZero();
        verify(entityMapper, times(1)).upsertScopedEntity(any(KnowledgeEntity.class));
    }

    @Test
    void extractionTicketRedisLoadFailureFailsClosedWhenFallbackDisabled() {
        currentService = buildService(null, null, entityMapper, relationMapper, false);
        ReflectionTestUtils.setField(currentService, "localTicketFallbackEnabled", false);
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        currentService.setMeterRegistry(registry);
        currentService.setRedisTemplate(loadFailingRedis("load failed"));

        KnowledgeGraphService.SaveResult result = currentService.saveEntities(
            17L,
            List.of(Map.of("name", "机器学习", "type", "concept", "description", "核心概念", "importance", 5)),
            List.of(),
            false,
            "fake-token",
            null,
            null,
            100L,
            "TEACHER"
        );

        assertThat(result.entityCount()).isZero();
        assertThat(result.error()).contains("抽取结果已失效");
        assertThat(registry.counter("knowledge.graph.extraction.ticket", "outcome", "redis.failure").count()).isEqualTo(1.0);
        assertThat(registry.counter("knowledge.graph.extraction.ticket", "outcome", "fallback.disabled").count()).isEqualTo(1.0);
        verifyNoInteractions(entityMapper, relationMapper);
    }

    @Test
    void saveEntitiesReturnsRollbackErrorWhenEmbeddingPersistenceFails() {
        AtomicLong entityIds = new AtomicLong(200L);
        doAnswer(invocation -> {
            KnowledgeEntity entity = invocation.getArgument(0);
            entity.setId(entityIds.getAndIncrement());
            return 1;
        }).when(entityMapper).upsertScopedEntity(any(KnowledgeEntity.class));
        when(entityMapper.updateEmbeddingText(any(Long.class), anyString()))
            .thenThrow(new RuntimeException("embedding persistence failed"));

        currentService = buildService(
            new CapturingChatModel("""
                {
                  "entities": [
                    {"name":"机器学习","type":"concept","description":"核心概念","importance":5}
                  ],
                  "relations": []
                }
                """),
            null,
            entityMapper,
            relationMapper,
            false
        );

        KnowledgeGraphService.EntityExtractionResult extraction = currentService.extractEntities(9L, "机器学习");
        KnowledgeGraphService.SaveResult result = currentService.saveEntities(
            9L,
            List.of(Map.of("name", "机器学习", "type", "concept", "description", "核心概念", "importance", 5)),
            List.of(),
            false,
            extraction.extractionToken(),
            11L,
            22L
        );

        assertThat(result.entityCount()).isZero();
        assertThat(result.relationCount()).isZero();
        assertThat(result.error()).contains("embedding persistence failed");
        verify(entityMapper).upsertScopedEntity(any(KnowledgeEntity.class));
        verify(entityMapper).updateEmbeddingText(any(Long.class), anyString());
        verifyNoInteractions(relationMapper);
    }

    @Test
    void saveEntitiesOnlyReportsMissingScopeColumnsForUndefinedColumnSqlState() {
        var extraction = extractWithRedis(null);
        when(entityMapper.upsertScopedEntity(any(KnowledgeEntity.class)))
            .thenThrow(new RuntimeException("synthetic SQL failure",
                new SQLException("column section_id does not exist", "42703")));

        var result = saveExtraction(extraction);

        assertThat(result.entityCount()).isZero();
        assertThat(result.relationCount()).isZero();
        assertThat(result.error()).contains("缺少字段 section_id/resource_id");
        verifyNoInteractions(relationMapper);
    }

    @Test
    void saveEntitiesDoesNotMisreportUniqueConstraintScopeDetailsAsMissingColumns() {
        var extraction = extractWithRedis(null);
        when(entityMapper.upsertScopedEntity(any(KnowledgeEntity.class)))
            .thenThrow(new RuntimeException("synthetic SQL failure", new SQLException(
                "duplicate key uq_knowledge_entity_scope_name: (course_id, COALESCE(section_id, -1), COALESCE(resource_id, -1), lower(name))",
                "23505")));

        var result = saveExtraction(extraction);

        assertThat(result.entityCount()).isZero();
        assertThat(result.relationCount()).isZero();
        assertThat(result.error()).contains("已存在").doesNotContain("缺少字段");
        verifyNoInteractions(relationMapper);
    }

    @Test
    void saveEntitiesUpsertsExistingEntitiesAndRelations() {
        KnowledgeEntity existingEntity = new KnowledgeEntity();
        existingEntity.setId(301L);
        existingEntity.setCourseId(10L);
        existingEntity.setSectionId(11L);
        existingEntity.setResourceId(22L);
        existingEntity.setName("机器学习");

        KnowledgeRelation existingRelation = new KnowledgeRelation();
        existingRelation.setId(401L);

        when(entityMapper.findByScopeAndName(10L, 11L, 22L, "机器学习")).thenReturn(existingEntity);
        when(entityMapper.updateCoreFields(301L, "concept", "核心概念", 5)).thenReturn(1);
        when(entityMapper.updateEmbeddingText(301L, "机器学习；类型：概念；说明：核心概念")).thenReturn(1);
        when(relationMapper.findByPair(301L, 301L, "related")).thenReturn(existingRelation);
        when(relationMapper.updateStrength(401L, 0.8)).thenReturn(1);

        currentService = buildService(
            new CapturingChatModel("""
                {
                  "entities": [
                    {"name":"机器学习","type":"concept","description":"核心概念","importance":5}
                  ],
                  "relations": [
                    {"source":"机器学习","target":"机器学习","type":"related","strength":0.8}
                  ]
                }
                """),
            null,
            entityMapper,
            relationMapper,
            false
        );

        KnowledgeGraphService.EntityExtractionResult extraction = currentService.extractEntities(10L, "机器学习");
        KnowledgeGraphService.SaveResult result = currentService.saveEntities(
            10L,
            List.of(Map.of("name", "机器学习", "type", "concept", "description", "核心概念", "importance", 5)),
            List.of(Map.of("source", "机器学习", "target", "机器学习", "type", "related", "strength", 0.8)),
            false,
            extraction.extractionToken(),
            11L,
            22L
        );

        assertThat(result.error()).isNull();
        assertThat(result.entityCount()).isEqualTo(1);
        assertThat(result.relationCount()).isEqualTo(1);
        verify(entityMapper).findByScopeAndName(10L, 11L, 22L, "机器学习");
        verify(entityMapper).updateCoreFields(301L, "concept", "核心概念", 5);
        verify(entityMapper).updateEmbeddingText(301L, "机器学习；类型：概念；说明：核心概念");
        verify(entityMapper, times(0)).upsertScopedEntity(any(KnowledgeEntity.class));
        verify(relationMapper).findByPair(301L, 301L, "related");
        verify(relationMapper).updateStrength(401L, 0.8);
        verify(relationMapper, times(0)).insert(any(KnowledgeRelation.class));
    }

    @Test
    void semanticSearchFallsBackToKeywordWhenEmbeddingUnavailable() {
        KnowledgeEntity entity = new KnowledgeEntity();
        entity.setId(501L);
        entity.setCourseId(12L);
        entity.setName("监督学习");
        entity.setDescription("通过标注数据训练模型");
        entity.setType("concept");
        entity.setImportance(4);

        when(embeddingModel.embed(List.of("监督学习"))).thenThrow(new RuntimeException("provider unavailable"));
        when(entityMapper.searchByKeyword(12L, "监督学习")).thenReturn(List.of(entity));

        currentService = buildService(
            null,
            embeddingModel,
            entityMapper,
            relationMapper,
            false
        );

        List<KnowledgeEntitySearchView> results = currentService.semanticSearch(12L, "监督学习", 3);

        assertThat(results).hasSize(1);
        assertThat(results.get(0).name()).isEqualTo("监督学习");
        verify(entityMapper).searchByKeyword(12L, "监督学习");
    }

    @Test
    void semanticSearchThrowsWhenKeywordFallbackDisabled() {
        when(embeddingModel.embed(List.of("监督学习"))).thenThrow(new RuntimeException("provider unavailable"));

        currentService = buildService(
            null,
            embeddingModel,
            entityMapper,
            relationMapper,
            false,
            false
        );

        assertThatThrownBy(() -> currentService.semanticSearch(12L, "监督学习", 3))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("未接入可用向量能力");
        verify(entityMapper, times(0)).searchByKeyword(12L, "监督学习");
    }

    @Test
    @SuppressWarnings("unchecked")
    void consumedRedisTicketCannotWriteEvenAfterSuccessfulLoad() {
        StringRedisTemplate redis = storingRedis(false);
        var extraction = extractWithRedis(redis);
        when(redis.execute(any(RedisScript.class), any(List.class), anyString())).thenReturn(0L);
        var result = saveExtraction(extraction);
        assertThat(result.error()).contains("已被使用");
        verifyNoInteractions(entityMapper, relationMapper, embeddingModel);
    }

    @Test
    void concurrentLocalSavesOnlyConsumeTicketOnce() throws Exception {
        var extraction = extractWithRedis(null);
        doAnswer(invocation -> {
            ((KnowledgeEntity) invocation.getArgument(0)).setId(900L);
            return 1;
        }).when(entityMapper).upsertScopedEntity(any(KnowledgeEntity.class));
        when(entityMapper.updateEmbeddingText(any(Long.class), anyString())).thenReturn(1);
        var readyToConsume = new java.util.concurrent.CyclicBarrier(2);
        ThreadLocal<Integer> checks = ThreadLocal.withInitial(() -> 0);
        doAnswer(invocation -> {
            int count = checks.get() + 1;
            checks.set(count);
            if (count == 2) readyToConsume.await(3, java.util.concurrent.TimeUnit.SECONDS);
            return null;
        }).when(adminSettingsService).requireAiEnabled();
        var callers = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var first = callers.submit(() -> saveExtraction(extraction));
            var second = callers.submit(() -> saveExtraction(extraction));
            var a = first.get(5, java.util.concurrent.TimeUnit.SECONDS);
            var b = second.get(5, java.util.concurrent.TimeUnit.SECONDS);
            assertThat(a.entityCount() + b.entityCount()).isEqualTo(1);
            assertThat(List.of(a, b).stream().filter(result -> result.error() == null).count()).isEqualTo(1);
            verify(entityMapper, times(1)).upsertScopedEntity(any(KnowledgeEntity.class));
        } finally {
            callers.shutdownNow();
        }
    }

    @Test
    void rolledBackSaveRestoresLocalExtractionTicketForRetry() {
        currentService = buildService(
            new CapturingChatModel("""
                {"entities":[{"name":"机器学习","type":"concept","description":"核心概念","importance":5}],"relations":[]}
                """),
            null,
            entityMapper,
            relationMapper,
            false
        );
        KnowledgeGraphService.EntityExtractionResult extraction =
            currentService.extractEntities(16L, "机器学习", 100L, "TEACHER");
        when(entityMapper.upsertScopedEntity(any(KnowledgeEntity.class)))
            .thenThrow(new RuntimeException("database unavailable"));

        TransactionSynchronizationManager.initSynchronization();
        try {
            KnowledgeGraphService.SaveResult failed = saveExtraction(extraction);
            assertThat(failed.error()).contains("database unavailable");
            TransactionSynchronizationManager.getSynchronizations().get(0)
                .afterCompletion(org.springframework.transaction.support.TransactionSynchronization.STATUS_ROLLED_BACK);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }

        doAnswer(invocation -> {
            ((KnowledgeEntity) invocation.getArgument(0)).setId(901L);
            return 1;
        }).when(entityMapper).upsertScopedEntity(any(KnowledgeEntity.class));
        when(entityMapper.updateEmbeddingText(any(Long.class), anyString())).thenReturn(1);

        KnowledgeGraphService.SaveResult retried = saveExtraction(extraction);
        assertThat(retried.error()).isNull();
        assertThat(retried.entityCount()).isEqualTo(1);
    }

    @Test
    void rolledBackRedisSaveRestoresExtractionTicketForRetry() {
        StringRedisTemplate redis = storingRedis(true);
        KnowledgeGraphService.EntityExtractionResult extraction = extractWithRedis(redis);
        when(entityMapper.upsertScopedEntity(any(KnowledgeEntity.class)))
            .thenThrow(new RuntimeException("database unavailable"));

        TransactionSynchronizationManager.initSynchronization();
        try {
            KnowledgeGraphService.SaveResult failed = saveExtraction(extraction);
            assertThat(failed.error()).contains("database unavailable");
            TransactionSynchronizationManager.getSynchronizations().get(0)
                .afterCompletion(org.springframework.transaction.support.TransactionSynchronization.STATUS_ROLLED_BACK);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }

        doAnswer(invocation -> {
            ((KnowledgeEntity) invocation.getArgument(0)).setId(902L);
            return 1;
        }).when(entityMapper).upsertScopedEntity(any(KnowledgeEntity.class));
        when(entityMapper.updateEmbeddingText(any(Long.class), anyString())).thenReturn(1);

        KnowledgeGraphService.SaveResult retried = saveExtraction(extraction);
        assertThat(retried.error()).isNull();
        assertThat(retried.entityCount()).isEqualTo(1);
    }

    @Test
    @SuppressWarnings("unchecked")
    void uncertainRedisConsumptionDoesNotWriteOrCreateFallbackTicket() {
        StringRedisTemplate redis = storingRedis(false);
        var extraction = extractWithRedis(redis);
        when(redis.execute(any(RedisScript.class), any(List.class), anyString()))
            .thenThrow(new RuntimeException("response lost after possible DEL"));
        assertThatThrownBy(() -> saveExtraction(extraction)).isInstanceOf(BizException.class)
            .hasMessageContaining("消费未确认");
        assertThat((Map<?, ?>) ReflectionTestUtils.getField(currentService, "extractionTickets")).isEmpty();
        verifyNoInteractions(entityMapper, relationMapper, embeddingModel);
    }

    @Test
    void redisTicketAbsoluteExpiryIsCheckedEvenWhenRedisStillReturnsPayload() throws Exception {
        StringRedisTemplate redis = storingRedis(false);
        var extraction = extractWithRedis(redis);
        String key = "knowledge-graph:extraction:" + extraction.extractionToken();
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        var payload = (com.fasterxml.jackson.databind.node.ObjectNode) mapper.readTree(redis.opsForValue().get(key));
        payload.put("expiresAt", 1L);
        redis.opsForValue().set(key, mapper.writeValueAsString(payload), Duration.ofMinutes(5));
        assertThat(saveExtraction(extraction).error()).contains("已失效");
        verifyNoInteractions(entityMapper, relationMapper, embeddingModel);
    }

    private KnowledgeGraphService.EntityExtractionResult extractWithRedis(StringRedisTemplate redis) {
        currentService = buildService(new CapturingChatModel("""
            {"entities":[{"name":"机器学习","type":"concept","description":"核心概念","importance":5}],"relations":[]}
            """), null, entityMapper, relationMapper, false);
        currentService.setRedisTemplate(redis);
        return currentService.extractEntities(16L, "机器学习", 100L, "TEACHER");
    }

    private KnowledgeGraphService.SaveResult saveExtraction(KnowledgeGraphService.EntityExtractionResult extraction) {
        return currentService.saveEntities(16L, extraction.entities(), extraction.relations(), false,
            extraction.extractionToken(), null, null, 100L, "TEACHER");
    }

    private KnowledgeGraphService buildService(ChatModel model,
                                               EmbeddingModel currentEmbeddingModel,
                                               KnowledgeEntityMapper knowledgeEntityMapper,
                                               KnowledgeRelationMapper knowledgeRelationMapper,
                                               boolean mockEnabled) {
        return buildService(
            model,
            currentEmbeddingModel,
            knowledgeEntityMapper,
            knowledgeRelationMapper,
            mockEnabled,
            true
        );
    }

    private KnowledgeGraphService buildService(ChatModel model,
                                               EmbeddingModel currentEmbeddingModel,
                                               KnowledgeEntityMapper knowledgeEntityMapper,
                                               KnowledgeRelationMapper knowledgeRelationMapper,
                                               boolean mockEnabled,
                                               boolean keywordFallbackEnabled) {
        if (knowledgeEntityMapper != null) {
            // SQL ordering itself is covered by the real-PG regression. These
            // unit cases isolate existing provider/ticket/persistence behavior.
            lenient().when(knowledgeEntityMapper.orderSaveIndices(any(List.class))).thenAnswer(invocation ->
                java.util.stream.IntStream.range(0, ((List<?>) invocation.getArgument(0)).size()).boxed().toList());
        }
        currentService = new KnowledgeGraphService(
            model == null ? emptyProvider(ChatModel.class) : providerOf(ChatModel.class, model),
            currentEmbeddingModel == null ? emptyProvider(EmbeddingModel.class) : providerOf(EmbeddingModel.class, currentEmbeddingModel),
            knowledgeEntityMapper == null ? emptyProvider(KnowledgeEntityMapper.class) : providerOf(KnowledgeEntityMapper.class, knowledgeEntityMapper),
            knowledgeRelationMapper == null ? emptyProvider(KnowledgeRelationMapper.class) : providerOf(KnowledgeRelationMapper.class, knowledgeRelationMapper),
            mockEnabled,
            1000,
            300_000,
            keywordFallbackEnabled,
            1536,
            adminSettingsService
        );
        ReflectionTestUtils.setField(currentService, "localTicketFallbackEnabled", true);
        return currentService;
    }

    @SuppressWarnings("unchecked")
    private StringRedisTemplate failingRedis(String message) {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        ValueOperations<String, String> operations = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(operations);
        doThrow(new RuntimeException(message))
            .when(operations)
            .set(anyString(), anyString(), any(Duration.class));
        return redisTemplate;
    }

    @SuppressWarnings("unchecked")
    private StringRedisTemplate loadFailingRedis(String message) {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        ValueOperations<String, String> operations = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(operations);
        when(operations.get(anyString())).thenThrow(new RuntimeException(message));
        return redisTemplate;
    }

    private StringRedisTemplate storingRedis() {
        return storingRedis(true);
    }

    @SuppressWarnings("unchecked")
    private StringRedisTemplate storingRedis(boolean consume) {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        ValueOperations<String, String> operations = mock(ValueOperations.class);
        Map<String, String> store = new HashMap<>();
        when(redisTemplate.opsForValue()).thenReturn(operations);
        doAnswer(invocation -> {
            store.put(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(operations).set(anyString(), anyString(), any(Duration.class));
        lenient().when(operations.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenAnswer(invocation ->
            store.putIfAbsent(invocation.getArgument(0), invocation.getArgument(1)) == null
        );
        when(operations.get(anyString())).thenAnswer(invocation -> store.get(invocation.getArgument(0)));
        if (consume) doAnswer(invocation -> {
            List<String> keys = invocation.getArgument(1);
            String expected = invocation.getArgument(2);
            return store.remove(keys.get(0), expected) ? 1L : 0L;
        }).when(redisTemplate).execute(any(RedisScript.class), any(List.class), anyString());
        return redisTemplate;
    }

    private <T> ObjectProvider<T> emptyProvider(Class<T> type) {
        return new StaticListableBeanFactory().getBeanProvider(type);
    }

    private <T> ObjectProvider<T> providerOf(Class<T> type, T instance) {
        return new StaticListableBeanFactory(Map.of("bean", instance)).getBeanProvider(type);
    }

    private static class CapturingChatModel implements ChatModel {

        private final String response;

        private CapturingChatModel(String response) {
            this.response = response;
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            return new ChatResponse(List.of(new Generation(new AssistantMessage(response))));
        }

        @Override
        public ChatOptions getDefaultOptions() {
            return null;
        }

        @Override
        public Flux<ChatResponse> stream(Prompt prompt) {
            return Flux.empty();
        }
    }
}
