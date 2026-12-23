package com.example.learning.ai;

import com.example.learning.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AssistantTurnPostgresIntegrationTest extends AbstractIntegrationTest {

    private static final long USER_ID = 98_801L;
    private static final long COURSE_ID = 98_802L;
    private static final long SESSION_ID = 98_803L;
    private static final long SECOND_SESSION_ID = 98_804L;

    @Autowired
    private AssistantTurnService turnService;

    @Autowired
    private AssistantActivityService activityService;

    @Autowired
    private AssistantSessionMessageMapper messageMapper;

    @Autowired
    @Qualifier("pgJdbcTemplate")
    private JdbcTemplate jdbcTemplate;

    @Test
    @Transactional
    void persistsReplaySafeTurnsAndRejectsLateCompletionAfterStop() {
        seedOwnedSessions();

        AssistantTurnService.StartResult started = turnService.startTurn(
            USER_ID, SESSION_ID, COURSE_ID, "request-persist", "Explain durable turns");
        AssistantTurnService.StartResult replay = turnService.startTurn(
            USER_ID, SESSION_ID, COURSE_ID, "request-persist", "Explain durable turns");

        assertThat(started.created()).isTrue();
        assertThat(replay.created()).isFalse();
        assertThat(replay.turn().id()).isEqualTo(started.turn().id());

        AssistantTurnService.CompletionResult completed = turnService.completeTurn(
            USER_ID,
            started.turn().id(),
            new AiController.AssistantChatResponse("A durable turn has one terminal result.",
                List.of(), List.of())
        );

        assertThat(completed.persisted()).isTrue();
        assertThat(completed.turn().status()).isEqualTo("PERSISTED");
        assertThat(messageCount(started.turn().id())).isEqualTo(2);
        assertThat(activityService.list(started.turn().id()))
            .extracting(AssistantActivityService.ActivityView::type)
            .containsExactly("REQUEST", "PERSIST");

        AssistantSessionMessage duplicate = new AssistantSessionMessage();
        duplicate.setSessionId(SESSION_ID);
        duplicate.setRole("assistant");
        duplicate.setContent("Duplicate late insert");
        duplicate.setEvidence("[]");
        duplicate.setTurnId(started.turn().id());
        duplicate.setTurnOrdinal(2);
        duplicate.setCreatedAt(LocalDateTime.now());
        assertThat(messageMapper.insertTurnMessage(duplicate)).isZero();
        assertThat(messageCount(started.turn().id())).isEqualTo(2);

        AssistantTurnService.StartResult stoppable = turnService.startTurn(
            USER_ID, SESSION_ID, COURSE_ID, "request-stop", "Generate slowly");
        AssistantActivityService.ActivityView modelActivity = activityService.start(
            stoppable.turn().id(), "MODEL", "Generating answer");

        AssistantTurnService.TurnView stopped = turnService.stopTurn(
            USER_ID, SESSION_ID, "request-stop");
        AssistantTurnService.CompletionResult late = turnService.completeTurn(
            USER_ID,
            stoppable.turn().id(),
            new AiController.AssistantChatResponse("Late answer", List.of(), List.of())
        );
        activityService.finish(modelActivity, "COMPLETED", 10L, 1, null);
        AssistantActivityService.ActivityView rejectedRestart = activityService.start(
            stoppable.turn().id(), "MODEL", "Must not restart after stop");

        assertThat(stopped.status()).isEqualTo("STOPPED");
        assertThat(late.persisted()).isFalse();
        assertThat(late.turn().status()).isEqualTo("STOPPED");
        assertThat(rejectedRestart).isNull();
        assertThat(messageCount(stoppable.turn().id())).isZero();
        assertThat(activityService.list(stoppable.turn().id()))
            .extracting(AssistantActivityService.ActivityView::status)
            .containsExactly("COMPLETED", "STOPPED", "COMPLETED");
    }

    @Test
    @Transactional
    void enforcesTheSessionTurnCompositeForeignKey() {
        seedOwnedSessions();
        AssistantTurnService.StartResult started = turnService.startTurn(
            USER_ID, SESSION_ID, COURSE_ID, "request-fk", "Keep turn ownership scoped");

        assertThatThrownBy(() -> jdbcTemplate.update("""
            INSERT INTO ai_assistant_message (
                session_id, role, content, evidence, turn_id, turn_ordinal, created_at
            ) VALUES (?, 'assistant', 'Cross-session insert', '[]'::jsonb, ?, 1, now())
            """, SECOND_SESSION_ID, started.turn().id()))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    private int messageCount(Long turnId) {
        Integer count = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM ai_assistant_message WHERE turn_id = ?",
            Integer.class,
            turnId
        );
        return count == null ? 0 : count;
    }

    private void seedOwnedSessions() {
        jdbcTemplate.update("""
            INSERT INTO users (id, username, password_hash, role, nickname, created_at)
            VALUES (?, 'assistant_turn_student', 'noop', 'STUDENT', 'Assistant turn student', now())
            ON CONFLICT (id) DO NOTHING
            """, USER_ID);
        jdbcTemplate.update("""
            INSERT INTO course (id, title, description, status, created_at)
            VALUES (?, 'Assistant turn integration', 'V21 PostgreSQL verification', 1, now())
            ON CONFLICT (id) DO NOTHING
            """, COURSE_ID);
        jdbcTemplate.update("""
            INSERT INTO enroll (user_id, course_id, created_at)
            VALUES (?, ?, now())
            ON CONFLICT (user_id, course_id) DO NOTHING
            """, USER_ID, COURSE_ID);
        jdbcTemplate.update("""
            INSERT INTO ai_assistant_session (id, user_id, course_id, title, created_at, updated_at)
            VALUES
                (?, ?, ?, 'Primary durable session', now(), now()),
                (?, ?, ?, 'Second durable session', now(), now())
            ON CONFLICT (id) DO NOTHING
            """, SESSION_ID, USER_ID, COURSE_ID, SECOND_SESSION_ID, USER_ID, COURSE_ID);
    }
}
