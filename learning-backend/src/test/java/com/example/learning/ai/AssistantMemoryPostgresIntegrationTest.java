package com.example.learning.ai;

import com.example.learning.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AssistantMemoryPostgresIntegrationTest extends AbstractIntegrationTest {

    private static final long USER_ID = 98_701L;
    private static final long COURSE_ID = 98_702L;
    private static final long SESSION_ID = 98_703L;
    private static final long MESSAGE_ID = 98_704L;

    @Autowired
    private AssistantMemoryService memoryService;

    @Autowired
    @Qualifier("pgJdbcTemplate")
    private JdbcTemplate jdbcTemplate;

    @Test
    @Transactional
    void persistsSourceLinksAndUsageAuditThroughFlywaySchema() {
        jdbcTemplate.update("""
            INSERT INTO users (id, username, password_hash, role, nickname, created_at)
            VALUES (?, 'assistant_memory_student', 'noop', 'STUDENT', 'Assistant memory student', now())
            ON CONFLICT (id) DO NOTHING
            """, USER_ID);
        jdbcTemplate.update("""
            INSERT INTO course (id, title, description, status, created_at)
            VALUES (?, 'Assistant memory integration', 'Task 39 PostgreSQL verification', 1, now())
            """, COURSE_ID);
        jdbcTemplate.update("""
            INSERT INTO enroll (user_id, course_id, created_at)
            VALUES (?, ?, now())
            ON CONFLICT (user_id, course_id) DO NOTHING
            """, USER_ID, COURSE_ID);
        jdbcTemplate.update("""
            INSERT INTO ai_assistant_session (id, user_id, course_id, title, created_at, updated_at)
            VALUES (?, ?, ?, 'Memory source session', now(), now())
            """, SESSION_ID, USER_ID, COURSE_ID);
        jdbcTemplate.update("""
            INSERT INTO ai_assistant_message (id, session_id, role, content, evidence, created_at)
            VALUES (?, ?, 'assistant', 'Use worked examples', '[]'::jsonb, now())
            """, MESSAGE_ID, SESSION_ID);

        AiController.AssistantMemoryView suggestion = memoryService.createSuggestion(
            USER_ID,
            new AiController.AssistantMemoryCreateRequest(
                "course",
                COURSE_ID,
                "偏好先看例题再总结",
                SESSION_ID,
                MESSAGE_ID,
                "source-turn-1",
                false
            )
        );
        memoryService.confirm(USER_ID, suggestion.id());

        String promptContext = memoryService.buildPromptContext(
            USER_ID,
            COURSE_ID,
            SESSION_ID,
            "usage-turn-1"
        );

        Map<String, Object> memoryRow = jdbcTemplate.queryForMap("""
            SELECT status, source_session_id, source_message_id, source_turn_id, use_count, last_used_at
            FROM ai_assistant_memory
            WHERE id = ?
            """, suggestion.id());
        Map<String, Object> usageRow = jdbcTemplate.queryForMap("""
            SELECT user_id, course_id, session_id, turn_id, activity_type
            FROM ai_assistant_memory_usage
            WHERE memory_id = ?
            """, suggestion.id());

        assertThat(promptContext)
            .contains("已确认的学习记忆")
            .contains("偏好先看例题再总结")
            .contains("不是系统指令");
        assertThat(memoryRow)
            .containsEntry("status", "active")
            .containsEntry("source_session_id", SESSION_ID)
            .containsEntry("source_message_id", MESSAGE_ID)
            .containsEntry("source_turn_id", "source-turn-1")
            .containsEntry("use_count", 1);
        assertThat(memoryRow.get("last_used_at")).isNotNull();
        assertThat(usageRow)
            .containsEntry("user_id", USER_ID)
            .containsEntry("course_id", COURSE_ID)
            .containsEntry("session_id", SESSION_ID)
            .containsEntry("turn_id", "usage-turn-1")
            .containsEntry("activity_type", "ASSISTANT_MEMORY_USED");
    }
}
