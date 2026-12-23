package com.example.learning.modules.learn;

import com.example.learning.AbstractIntegrationTest;
import com.example.learning.ai.AiService;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.learn.entity.WrongQuestion;
import com.example.learning.modules.learn.mapper.WrongQuestionMapper;
import com.example.learning.modules.learn.model.WrongQuestionStatsView;
import com.example.learning.modules.learn.service.WrongQuestionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Transactional
class WrongQuestionServiceTest extends AbstractIntegrationTest {
    private static final long STUDENT_ID = 9301L;
    private static final long OTHER_STUDENT_ID = 9302L;
    private static final long COURSE_ID = 9401L;
    private static final String PRIMARY_QUESTION = "请解释监督学习与非监督学习的差异。";

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private WrongQuestionService wrongQuestionService;

    @Autowired
    private WrongQuestionMapper wrongQuestionMapper;

    @MockBean
    private AiService aiService;

    private Long primaryQuestionId;
    private Long secondaryQuestionId;
    private Long otherUserQuestionId;

    @BeforeEach
    void prepareFixtureGraph() {
        upsertUser(STUDENT_ID, "wrong-question-student");
        upsertUser(OTHER_STUDENT_ID, "wrong-question-other-student");
        jdbcTemplate.update("""
            INSERT INTO course (id, title, description, status, view_count, enroll_count, created_at)
            VALUES (?, 'Wrong Question Course', 'Integration test course', 1, 0, 0, CURRENT_TIMESTAMP)
            ON CONFLICT (id) DO UPDATE SET title = EXCLUDED.title, status = EXCLUDED.status
            """, COURSE_ID);
        jdbcTemplate.update("""
            INSERT INTO enroll (user_id, course_id, created_at)
            VALUES (?, ?, CURRENT_TIMESTAMP)
            ON CONFLICT (user_id, course_id) DO NOTHING
            """, STUDENT_ID, COURSE_ID);
        jdbcTemplate.update("DELETE FROM wrong_question WHERE user_id IN (?, ?)", STUDENT_ID, OTHER_STUDENT_ID);
        primaryQuestionId = insertWrongQuestion(STUDENT_ID, PRIMARY_QUESTION, false, 3);
        secondaryQuestionId = insertWrongQuestion(STUDENT_ID, "说明训练集和测试集的区别。", false, 0);
        otherUserQuestionId = insertWrongQuestion(OTHER_STUDENT_ID, "另一个用户的错题。", false, 0);
    }

    private void upsertUser(long userId, String username) {
        jdbcTemplate.update("""
            INSERT INTO users (id, username, role, nickname, created_at)
            VALUES (?, ?, 'STUDENT', ?, CURRENT_TIMESTAMP)
            ON CONFLICT (id) DO UPDATE SET role = EXCLUDED.role, username = EXCLUDED.username, nickname = EXCLUDED.nickname
            """, userId, username, username);
    }

    private Long insertWrongQuestion(long userId, String questionContent, boolean mastered, int reviewCount) {
        return jdbcTemplate.queryForObject("""
            INSERT INTO wrong_question
                (user_id, course_id, question_content, correct_answer, user_answer, explanation, mastered, review_count, created_at)
            VALUES (?, ?, ?, '参考答案', '错误答案', '解析', ?, ?, CURRENT_TIMESTAMP)
            RETURNING id
            """, Long.class, userId, COURSE_ID, questionContent, mastered, reviewCount);
    }

    @Test
    void updateMasteredMarksQuestionReviewedAndUpdatesStats() {
        WrongQuestion before = wrongQuestionMapper.selectById(primaryQuestionId);
        assertThat(before).isNotNull();
        assertThat(before.getMastered()).isFalse();
        int beforeReviewCount = before.getReviewCount();

        wrongQuestionService.updateMastered(STUDENT_ID, primaryQuestionId, true);

        WrongQuestion updated = wrongQuestionMapper.selectById(primaryQuestionId);
        assertThat(updated.getMastered()).isTrue();
        assertThat(updated.getReviewCount()).isEqualTo(beforeReviewCount + 1);
        assertThat(updated.getLastReviewedAt()).isNotNull();

        WrongQuestionStatsView stats = wrongQuestionService.getStats(STUDENT_ID);
        assertThat(stats.total()).isEqualTo(2L);
        assertThat(stats.mastered()).isEqualTo(1L);
        assertThat(stats.unmastered()).isEqualTo(1L);
        assertThat(stats.masteryRate()).isEqualTo(50L);
    }

    @Test
    void addWrongQuestionReopensExistingQuestionAfterItWasMastered() {
        wrongQuestionService.updateMastered(STUDENT_ID, primaryQuestionId, true);

        WrongQuestion reopened = wrongQuestionService.addWrongQuestion(
            STUDENT_ID,
            COURSE_ID,
            1L,
            PRIMARY_QUESTION,
            "监督学习依赖带标签数据，非监督学习处理无标签数据并寻找结构。",
            "新的错误答案"
        );

        assertThat(reopened.getId()).isEqualTo(primaryQuestionId);

        WrongQuestion stored = wrongQuestionMapper.selectById(primaryQuestionId);
        assertThat(stored.getMastered()).isFalse();
        assertThat(stored.getReviewCount()).isEqualTo(5);
        assertThat(stored.getUserAnswer()).isEqualTo("新的错误答案");

        WrongQuestionStatsView stats = wrongQuestionService.getStats(STUDENT_ID);
        assertThat(stats.mastered()).isEqualTo(0L);
        assertThat(stats.unmastered()).isEqualTo(2L);
        assertThat(stats.masteryRate()).isEqualTo(0L);
    }

    @Test
    void updateMasteredRejectsQuestionOwnedByAnotherUser() {
        assertThat(secondaryQuestionId).isNotNull();
        assertThatThrownBy(() -> wrongQuestionService.updateMastered(STUDENT_ID, otherUserQuestionId, true))
            .isInstanceOf(BizException.class)
            .hasMessage("错题不存在")
            .extracting("code")
            .isEqualTo(404);
    }

    @Test
    void generateSimilarQuestionPassesUserIdToAssistantChat() {
        when(aiService.assistantChat(eq(STUDENT_ID), eq(COURSE_ID), anyString(), isNull()))
            .thenReturn("""
                {"question":"相似题","answer":"答案","explanation":"解析"}
                """);

        var result = wrongQuestionService.generateSimilarQuestion(STUDENT_ID, primaryQuestionId);

        assertThat(result).containsEntry("question", "相似题");
        verify(aiService).assistantChat(eq(STUDENT_ID), eq(COURSE_ID), anyString(), isNull());
    }

    @Test
    void generateSimilarQuestionFailsClosedOnMalformedProviderJson() {
        when(aiService.assistantChat(eq(STUDENT_ID), eq(COURSE_ID), anyString(), isNull()))
            .thenReturn("not-json");

        assertThatThrownBy(() -> wrongQuestionService.generateSimilarQuestion(STUDENT_ID, primaryQuestionId))
            .isInstanceOf(BizException.class)
            .hasMessageContaining("AI 返回格式错误")
            .extracting("code")
            .isEqualTo(500);
    }
}
