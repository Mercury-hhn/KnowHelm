package com.example.learning.ai;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.course.mapper.ResourceMapper;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.learn.service.LearnService;
import com.example.learning.modules.search.mapper.SearchMapper;
import com.example.learning.modules.search.model.SearchResult;
import com.example.learning.modules.search.service.SearchService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AssistantRecycleBinAndSearchTest {

    @Test
    void softDeleteRestoreAndPermanentDeleteSessionLifecycle() {
        AssistantSessionMapper sessionMapper = mock(AssistantSessionMapper.class);
        AssistantSessionMessageMapper messageMapper = mock(AssistantSessionMessageMapper.class);
        AssistantSessionService service = new AssistantSessionService(
            sessionMapper,
            messageMapper,
            mock(LearnService.class),
            mock(AiModelInvoker.class),
            mock(CourseMapper.class),
            mock(SectionMapper.class),
            mock(ResourceMapper.class),
            mock(JdbcTemplate.class),
            new AssistantEvidenceSupport(new ObjectMapper())
        );

        AssistantSession active = new AssistantSession();
        active.setId(42L);
        active.setUserId(7L);
        active.setCourseId(101L);
        active.setTitle("二叉树复习");
        active.setCreatedAt(LocalDateTime.now().minusHours(2));
        active.setUpdatedAt(LocalDateTime.now().minusHours(1));
        when(sessionMapper.lockOwned(42L, 7L)).thenReturn(active);
        when(sessionMapper.lockOwnedAny(42L, 7L)).thenReturn(active);
        when(messageMapper.selectCount(any())).thenReturn(3L);

        service.softDeleteSession(7L, 42L);
        assertThat(active.getDeletedAt()).isNotNull();
        verify(sessionMapper).updateById(active);

        var restored = service.restoreSession(7L, 42L);
        assertThat(active.getDeletedAt()).isNull();
        assertThat(restored.id()).isEqualTo(42L);

        service.permanentlyDeleteSession(7L, 42L);
        verify(messageMapper).delete(any());
        verify(sessionMapper).deleteById(42L);
    }

    @Test
    void savedAssetSoftDeleteRestoreAndForeignUserIsolation() {
        AssistantSavedAssetMapper assetMapper = mock(AssistantSavedAssetMapper.class);
        AssistantSavedAssetService service = new AssistantSavedAssetService(
            assetMapper,
            mock(AssistantSessionMapper.class),
            mock(AssistantTurnMapper.class),
            mock(AssistantActivityService.class),
            mock(LearnService.class),
            mock(CourseMapper.class),
            new ObjectMapper(),
            mock(PlatformTransactionManager.class)
        );

        AssistantSavedAsset asset = new AssistantSavedAsset();
        asset.setId(88L);
        asset.setUserId(7L);
        asset.setCourseId(101L);
        asset.setTitle("动态规划状态转移");
        asset.setKind("NOTEBOOK");
        asset.setStatus("SAVED");
        asset.setSourcePayload("{}");
        asset.setCitations("[]");
        asset.setPayload("{}");
        when(assetMapper.selectById(88L)).thenReturn(asset);

        assertThatThrownBy(() -> service.softDelete(99L, 88L))
            .isInstanceOf(BizException.class)
            .extracting(ex -> ((BizException) ex).getCode())
            .isEqualTo(404);

        service.softDelete(7L, 88L);
        assertThat(asset.getDeletedAt()).isNotNull();

        var view = service.restore(7L, 88L);
        assertThat(asset.getDeletedAt()).isNull();
        assertThat(view.id()).isEqualTo(88L);

        service.permanentlyDelete(7L, 88L);
        verify(assetMapper).deleteById(88L);
    }

    @Test
    void globalSearchIncludesCurrentUsersAssistantSessionsAndSavedAssets() {
        SearchMapper searchMapper = mock(SearchMapper.class);
        when(searchMapper.courses(eq(7L), anyBoolean(), anyBoolean(), anyString(), anyInt())).thenReturn(List.of());
        when(searchMapper.assignments(eq(7L), anyBoolean(), anyBoolean(), anyBoolean(), anyString(), anyInt())).thenReturn(List.of());
        when(searchMapper.discussions(eq(7L), anyBoolean(), anyBoolean(), anyString(), anyInt())).thenReturn(List.of());
        when(searchMapper.assistantSessions(eq(7L), anyString(), anyInt()))
            .thenReturn(List.of(new SearchResult(42L, "assistant_session", "红黑树答疑", "左旋与右旋", 101L)));
        when(searchMapper.savedAssets(eq(7L), anyString(), anyInt()))
            .thenReturn(List.of(new SearchResult(88L, "saved_asset", "红黑树笔记", "保持黑高平衡", 101L)));

        SearchService searchService = new SearchService(searchMapper);
        List<SearchResult> results = searchService.search(7L, "STUDENT", "红黑树", 10);

        assertThat(results).extracting(SearchResult::type)
            .containsExactly("assistant_session", "saved_asset");
        verify(searchMapper).assistantSessions(eq(7L), eq("%红黑树%"), eq(10));
        verify(searchMapper).savedAssets(eq(7L), eq("%红黑树%"), eq(10));
    }
}
