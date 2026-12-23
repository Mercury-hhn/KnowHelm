package com.example.learning.ai;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.course.entity.Resource;
import com.example.learning.modules.course.mapper.ResourceMapper;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.learn.entity.WrongQuestion;
import com.example.learning.modules.learn.mapper.WrongQuestionMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AssistantReferenceResolverServiceTest {

    private ResourceMapper resourceMapper;
    private SectionMapper sectionMapper;
    private WrongQuestionMapper wrongQuestionMapper;
    private AssistantSavedAssetMapper savedAssetMapper;
    private AssistantReferenceResolverService resolver;

    @BeforeEach
    void setUp() {
        resourceMapper = mock(ResourceMapper.class);
        sectionMapper = mock(SectionMapper.class);
        wrongQuestionMapper = mock(WrongQuestionMapper.class);
        savedAssetMapper = mock(AssistantSavedAssetMapper.class);
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        resolver = new AssistantReferenceResolverService(
            resourceMapper, sectionMapper, wrongQuestionMapper, savedAssetMapper, jdbcTemplate, new ObjectMapper());
    }

    @Test
    void rejectsCrossCourseResourceReference() {
        Resource foreign = new Resource();
        foreign.setId(99L);
        foreign.setCourseId(202L);
        foreign.setUrl("/uploads/foreign.pdf");
        when(resourceMapper.selectById(99L)).thenReturn(foreign);

        assertThatThrownBy(() -> resolver.resolve(
            10L, 101L,
            new AssistantReferenceResolverService.ReadingContext(99L, "pdf", 3, null, "梯度下降"),
            List.of(), List.of()))
            .isInstanceOf(BizException.class)
            .extracting(ex -> ((BizException) ex).getCode())
            .isEqualTo(403);
    }

    @Test
    void rejectsCrossUserWrongQuestionReference() {
        WrongQuestion other = new WrongQuestion();
        other.setId(55L);
        other.setUserId(999L);
        other.setCourseId(101L);
        other.setQuestionContent("二叉树中序遍历");
        when(wrongQuestionMapper.selectById(55L)).thenReturn(other);

        var ref = new AssistantReferenceResolverService.ReferenceItem("WRONG_QUESTION", 55L, false, "错题");
        assertThatThrownBy(() -> resolver.resolve(10L, 101L, null, List.of(), List.of(ref)))
            .isInstanceOf(BizException.class)
            .extracting(ex -> ((BizException) ex).getCode())
            .isEqualTo(403);
    }

    @Test
    void rejectsCrossUserSavedAssetReference() {
        AssistantSavedAsset other = new AssistantSavedAsset();
        other.setId(77L);
        other.setUserId(888L);
        other.setCourseId(101L);
        other.setTitle("他人的笔记");
        when(savedAssetMapper.selectById(77L)).thenReturn(other);

        var ref = new AssistantReferenceResolverService.ReferenceItem("SAVED_ASSET", 77L, true, "笔记");
        assertThatThrownBy(() -> resolver.resolve(10L, 101L, null, List.of(ref), List.of()))
            .isInstanceOf(BizException.class)
            .extracting(ex -> ((BizException) ex).getCode())
            .isEqualTo(403);
    }

    @Test
    void resolvesReadingContextAndDeduplicatesPinnedAndTurnRefs() {
        Resource pdf = new Resource();
        pdf.setId(12L);
        pdf.setCourseId(101L);
        pdf.setSectionId(301L);
        pdf.setType("pdf");
        pdf.setUrl("/files/lecture03.pdf");
        when(resourceMapper.selectById(12L)).thenReturn(pdf);

        WrongQuestion wq = new WrongQuestion();
        wq.setId(55L);
        wq.setUserId(10L);
        wq.setCourseId(101L);
        wq.setQuestionContent("快速排序最坏时间复杂度是多少？");
        wq.setCorrectAnswer("O(n^2)");
        when(wrongQuestionMapper.selectById(55L)).thenReturn(wq);

        var reading = new AssistantReferenceResolverService.ReadingContext(12L, "pdf", 7, null, "分治法核心思想");
        var pinned = List.of(new AssistantReferenceResolverService.ReferenceItem("WRONG_QUESTION", 55L, true, "快排错题"));
        var turn = List.of(
            new AssistantReferenceResolverService.ReferenceItem("WRONG_QUESTION", 55L, false, "快排错题"),
            new AssistantReferenceResolverService.ReferenceItem("RESOURCE", 12L, false, "lecture03.pdf")
        );

        var resolved = resolver.resolve(10L, 101L, reading, pinned, turn);
        assertThat(resolved.hasContent()).isTrue();
        assertThat(resolved.promptBlock()).contains("第 7 页").contains("分治法核心思想").contains("快速排序最坏时间复杂度");
        assertThat(resolved.normalizedRefs()).hasSize(2);
        assertThat(resolved.evidence()).anySatisfy(e -> {
            assertThat(e.resourceId()).isEqualTo(12L);
            assertThat(e.pageNumber()).isEqualTo(7);
        });
    }
}
