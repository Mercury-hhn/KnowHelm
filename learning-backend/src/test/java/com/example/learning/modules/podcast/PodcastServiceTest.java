package com.example.learning.modules.podcast;

import com.example.learning.ai.EvidenceChainService;
import com.example.learning.ai.EvidenceItem;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.admin.entity.AdminSettings;
import com.example.learning.modules.admin.mapper.AdminSettingsMapper;
import com.example.learning.modules.admin.service.AdminSettingsService;
import com.example.learning.modules.rag.service.KnowledgeAssetService;
import com.example.learning.storage.FileStorageService;
import com.example.learning.storage.DocumentFileCleanupService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PodcastServiceTest {

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Mock
    private FileStorageService storageService;

    @Mock
    private Connection connection;

    @Mock
    private PreparedStatement preparedStatement;

    @Mock
    private ResultSet resultSet;

    private final AdminSettingsMapper settingsMapper = mock(AdminSettingsMapper.class);
    private final AdminSettingsService settingsService = new AdminSettingsService(settingsMapper);

    private void setAiEnabled(boolean enabled) {
        AdminSettings settings = new AdminSettings();
        settings.setEnableAi(enabled);
        when(settingsMapper.selectCurrentById(1L)).thenReturn(settings);
    }

    private PodcastService createService() {
        @SuppressWarnings("unchecked")
        ObjectProvider<com.example.learning.ai.AiModelInvoker> provider = mock(ObjectProvider.class);
        doReturn(null).when(provider).getIfAvailable();
        @SuppressWarnings("unchecked")
        ObjectProvider<EvidenceChainService> evidenceProvider = mock(ObjectProvider.class);
        doReturn(null).when(evidenceProvider).getIfAvailable();
        @SuppressWarnings("unchecked")
        ObjectProvider<KnowledgeAssetService> knowledgeAssetProvider = mock(ObjectProvider.class);
        doReturn(null).when(knowledgeAssetProvider).getIfAvailable();
        return new PodcastService(jdbcTemplate, storageService, provider, evidenceProvider, knowledgeAssetProvider, settingsService);
    }

    private PodcastService createService(EvidenceChainService evidenceChainService) {
        @SuppressWarnings("unchecked")
        ObjectProvider<com.example.learning.ai.AiModelInvoker> provider = mock(ObjectProvider.class);
        doReturn(null).when(provider).getIfAvailable();
        @SuppressWarnings("unchecked")
        ObjectProvider<EvidenceChainService> evidenceProvider = mock(ObjectProvider.class);
        doReturn(evidenceChainService).when(evidenceProvider).getIfAvailable();
        @SuppressWarnings("unchecked")
        ObjectProvider<KnowledgeAssetService> knowledgeAssetProvider = mock(ObjectProvider.class);
        doReturn(null).when(knowledgeAssetProvider).getIfAvailable();
        return new PodcastService(jdbcTemplate, storageService, provider, evidenceProvider, knowledgeAssetProvider, settingsService);
    }

    @Test
    void generatePodcastPersistsScriptOnlyWhenTtsDisabled() throws Exception {
        setAiEnabled(true);
        PodcastService service = createService();
        ReflectionTestUtils.setField(service, "ttsEnabled", false);
        when(jdbcTemplate.queryForObject(anyString(), org.mockito.ArgumentMatchers.eq(Boolean.class),
            org.mockito.ArgumentMatchers.eq(7L), org.mockito.ArgumentMatchers.eq(11L))).thenReturn(true);
        when(jdbcTemplate.queryForObject(anyString(), org.mockito.ArgumentMatchers.eq(Boolean.class),
            org.mockito.ArgumentMatchers.eq(13L), org.mockito.ArgumentMatchers.eq(11L))).thenReturn(true);

        when(connection.prepareStatement(anyString(), any(String[].class))).thenReturn(preparedStatement);
        doAnswer(invocation -> {
            PreparedStatementCreator creator = invocation.getArgument(0);
            KeyHolder keyHolder = invocation.getArgument(1);
            creator.createPreparedStatement(connection);
            keyHolder.getKeyList().add(new HashMap<>(Map.of("id", 42L)));
            return 1;
        }).when(jdbcTemplate).update(any(PreparedStatementCreator.class), any(KeyHolder.class));

        PodcastService.PodcastResult result = service.generatePodcast(7L, 11L, 13L, "课程导读", "课程内容");

        assertThat(result.status()).isEqualTo("script_only");
        verify(preparedStatement).setString(6, "script_only");
        verifyNoInteractions(storageService);
    }

    @Test
    void listPodcastsReturnsScriptPreview() throws Exception {
        PodcastService service = createService();

        when(resultSet.getLong("id")).thenReturn(9L);
        when(resultSet.getLong("user_id")).thenReturn(7L);
        when(resultSet.getObject("course_id")).thenReturn(11L);
        when(resultSet.getObject("section_id")).thenReturn(13L);
        when(resultSet.getString("title")).thenReturn("音频导读");
        when(resultSet.getString("status")).thenReturn("script_only");
        when(resultSet.getString("audio_url")).thenReturn(null);
        when(resultSet.getObject("duration_seconds")).thenReturn(null);
        when(resultSet.getString("script_preview")).thenReturn("这是脚本摘要");
        when(resultSet.getTimestamp("created_at")).thenReturn(Timestamp.from(Instant.parse("2026-03-12T08:00:00Z")));

        doAnswer(invocation -> {
            RowMapper<Map<String, Object>> rowMapper = invocation.getArgument(2);
            return List.of(rowMapper.mapRow(resultSet, 0));
        }).when(jdbcTemplate).query(anyString(), any(Object[].class), any(RowMapper.class));

        List<Map<String, Object>> items = service.listPodcasts(7L, null);

        assertThat(items)
            .singleElement()
            .satisfies(item -> {
                assertThat(item.get("status")).isEqualTo("script_only");
                assertThat(item.get("scriptPreview")).isEqualTo("这是脚本摘要");
            });
    }

    @Test
    void draftResultIncludesEvidenceWhenAvailable() {
        setAiEnabled(true);
        EvidenceChainService evidenceChainService = mock(EvidenceChainService.class);
        when(evidenceChainService.collectCourseEvidence(11L, 7L, "课程导读 课程内容"))
            .thenReturn(List.of(new EvidenceItem("rag_chunk", 1L, "资料A", "片段A", "doc:1", 11L, null, null, 9L)));

        PodcastService service = createService(evidenceChainService);
        when(jdbcTemplate.queryForObject(anyString(), org.mockito.ArgumentMatchers.eq(Boolean.class),
            org.mockito.ArgumentMatchers.eq(7L), org.mockito.ArgumentMatchers.eq(11L))).thenReturn(true);
        when(jdbcTemplate.queryForObject(anyString(), org.mockito.ArgumentMatchers.eq(Boolean.class),
            org.mockito.ArgumentMatchers.eq(13L), org.mockito.ArgumentMatchers.eq(11L))).thenReturn(true);

        PodcastService.PodcastDraftResult result = service.generateScriptDraftWithEvidence(7L, 11L, 13L, "课程导读", "课程内容");

        assertThat(result.script()).isNotBlank();
        assertThat(result.evidence()).hasSize(1);
        assertThat(result.evidence().get(0).title()).isEqualTo("资料A");
    }

    @Test
    void disabledGenerationNeverFallsBackOrPersistsArtifacts() {
        setAiEnabled(false);
        EvidenceChainService evidence = mock(EvidenceChainService.class);
        PodcastService service = createService(evidence);
        try {
            for (Runnable operation : List.<Runnable>of(
                () -> service.generateScriptDraft(7L, 11L, 13L, "title", "content"),
                () -> service.generateScriptDraftWithEvidence(7L, 11L, 13L, "title", "content"),
                () -> service.generatePodcast(7L, 11L, 13L, "title", "content"))) {
                assertThatThrownBy(operation::run).isInstanceOfSatisfying(BizException.class,
                    error -> assertThat(error.getCode()).isEqualTo(503));
            }
            verifyNoInteractions(jdbcTemplate, storageService, evidence);
        } finally {
            service.shutdown();
        }
    }

    @Test
    void queuedAudioStopsWhenSwitchIsDisabledAndKeepsScript() {
        setAiEnabled(false);
        PodcastService service = createService();
        try {
            ReflectionTestUtils.setField(service, "ttsEnabled", true);
            service.asyncGenerateAudio(42L, "saved script");
            verify(jdbcTemplate).update("UPDATE podcast SET status = 'script_only' WHERE id = ? AND status = 'pending'", 42L);
            verifyNoInteractions(storageService);
        } finally {
            service.shutdown();
        }
    }

    @Test
    void absentPodcastDetailReturnsGeneric404WithoutCollectingEvidence() {
        assertPodcastDetailUnavailable(999L, 7L);
    }

    @Test
    void foreignPodcastDetailReturnsTheSameGeneric404WithoutCollectingEvidence() {
        assertPodcastDetailUnavailable(42L, 8L);
    }

    private void assertPodcastDetailUnavailable(Long podcastId, Long requestingUserId) {
        EvidenceChainService evidence = mock(EvidenceChainService.class);
        PodcastService service = createService(evidence);
        String sql = "SELECT * FROM podcast WHERE id = ? AND user_id = ?";
        when(jdbcTemplate.queryForMap(sql, podcastId, requestingUserId))
            .thenThrow(new EmptyResultDataAccessException(1));
        try {
            assertThatThrownBy(() -> service.getPodcast(podcastId, requestingUserId))
                .isInstanceOfSatisfying(BizException.class, error -> {
                    assertThat(error.getCode()).isEqualTo(404);
                    assertThat(error.getMessage()).isEqualTo("播客不存在或无权限访问");
                });
            verify(jdbcTemplate).queryForMap(sql, podcastId, requestingUserId);
            verifyNoInteractions(evidence, storageService, settingsMapper);
        } finally {
            service.shutdown();
        }
    }

    @Test
    void disabledDetailKeepsSavedContentWithoutAiEvidence() {
        setAiEnabled(false);
        EvidenceChainService evidence = mock(EvidenceChainService.class);
        PodcastService service = createService(evidence);
        when(jdbcTemplate.queryForMap("SELECT * FROM podcast WHERE id = ? AND user_id = ?", 42L, 7L))
            .thenReturn(Map.of("course_id", 11L, "title", "saved", "script", "saved script", "audio_url", "/files/audio.mp3"));
        try {
            Map<String, Object> result = service.getPodcast(42L, 7L);
            assertThat(result.get("script")).isEqualTo("saved script");
            assertThat(result.get("audio_url")).isEqualTo("/files/audio.mp3");
            assertThat(result.get("evidence")).isEqualTo(List.of());
            verifyNoInteractions(evidence, storageService);
        } finally {
            service.shutdown();
        }
    }

    @Test
    void disablingImmediatelyBeforeSynthesisAlsoKeepsScript() {
        AdminSettings enabled = new AdminSettings();
        enabled.setEnableAi(true);
        AdminSettings disabled = new AdminSettings();
        disabled.setEnableAi(false);
        when(settingsMapper.selectCurrentById(1L)).thenReturn(enabled, disabled);
        PodcastService service = createService();
        try {
            ReflectionTestUtils.setField(service, "ttsEnabled", true);
            when(jdbcTemplate.update("UPDATE podcast SET status = 'processing' WHERE id = ? AND status = 'pending'", 42L))
                .thenReturn(1);
            service.asyncGenerateAudio(42L, "saved script");
            verify(jdbcTemplate).update("UPDATE podcast SET status = 'processing' WHERE id = ? AND status = 'pending'", 42L);
            verify(jdbcTemplate).update("UPDATE podcast SET status = ? WHERE id = ? AND status = 'processing'", "script_only", 42L);
            org.mockito.Mockito.verifyNoMoreInteractions(jdbcTemplate);
            verifyNoInteractions(storageService);
        } finally {
            service.shutdown();
        }
    }

    @Test
    void deleteQueuesOwnedAudioForDurableCleanupAfterDatabaseDelete() {
        PodcastService service = createService();
        DocumentFileCleanupService cleanup = mock(DocumentFileCleanupService.class);
        ReflectionTestUtils.setField(service, "fileCleanup", cleanup);
        when(jdbcTemplate.queryForMap("SELECT audio_url FROM podcast WHERE id = ? AND user_id = ? FOR UPDATE", 42L, 7L))
            .thenReturn(Map.of("audio_url", "/files/audio.mp3"));
        when(storageService.resolveOwnedRelativePathFromUrl("/files/audio.mp3"))
            .thenReturn(java.util.Optional.of("audio.mp3"));

        service.deletePodcast(42L, 7L);

        verify(jdbcTemplate).update("DELETE FROM podcast WHERE id = ? AND user_id = ?", 42L, 7L);
        verify(cleanup).enqueueAfterCommit("audio.mp3");
        verify(storageService, never()).deleteByUrl("/files/audio.mp3");
    }
}
