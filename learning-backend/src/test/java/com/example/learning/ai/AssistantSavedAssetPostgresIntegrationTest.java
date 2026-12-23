package com.example.learning.ai;

import com.example.learning.AbstractIntegrationTest;
import com.example.learning.common.exception.BizException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AssistantSavedAssetPostgresIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private AssistantSavedAssetService savedAssets;

    @Autowired
    @Qualifier("pgJdbcTemplate")
    private JdbcTemplate jdbcTemplate;

    @Test
    @Transactional
    void notebookSaveRequiresPersistedOwnedTurnSelectionAndRecordsActivities() {
        Fixture fixture = createFixture("notebook");
        long turnId = insertTurn(fixture.sessionId(), "request-note", "PERSISTED",
            "The server answer contains exact trusted text.", "{}");

        AssistantSavedAssetService.SavedAssetView saved = savedAssets.save(
            fixture.userId(),
            fixture.sessionId(),
            "asset-key-note",
            new AssistantSavedAssetService.SaveCommand(
                turnId, "NOTEBOOK", "Notebook", "exact trusted text"));

        assertThat(saved.courseId()).isEqualTo(fixture.courseId());
        assertThat(saved.sourceSessionId()).isEqualTo(fixture.sessionId());
        assertThat(saved.sourceTurnId()).isEqualTo(turnId);
        assertThat(saved.sourceRequestId()).isEqualTo("request-note");
        assertThat(saved.sourceCapability()).isEqualTo("CHAT");
        assertThat(saved.selectedText()).isEqualTo("exact trusted text");
        assertThat(saved.payload()).containsEntry("content", "exact trusted text");
        assertThat(activityTypes(turnId))
            .containsExactly("REQUEST:COMPLETED", "PERSIST_STARTED:COMPLETED", "PERSIST_COMPLETED:COMPLETED");

        assertThatThrownBy(() -> savedAssets.save(
            fixture.userId(),
            fixture.sessionId(),
            "asset-key-forged-selection",
            new AssistantSavedAssetService.SaveCommand(
                turnId, "NOTEBOOK", "Forged", "client-only text")))
            .isInstanceOf(BizException.class)
            .hasMessage("ASSISTANT_NOTEBOOK_SELECTION_NOT_SOURCE_SUBSTRING");
        assertThat(activityTypes(turnId)).contains("PERSIST_FAILED:COMPLETED");
    }

    @Test
    @Transactional
    void nonPersistedSourceTurnIsRejectedWithFailureActivity() {
        Fixture fixture = createFixture("running");
        long turnId = insertTurn(fixture.sessionId(), "request-running", "RUNNING",
            "Not durable yet", "{}");

        assertThatThrownBy(() -> savedAssets.save(
            fixture.userId(),
            fixture.sessionId(),
            "asset-key-running",
            new AssistantSavedAssetService.SaveCommand(
                turnId, "NOTEBOOK", "Too early", "Not durable")))
            .isInstanceOf(BizException.class)
            .hasMessage("ASSISTANT_SAVED_ASSET_SOURCE_NOT_PERSISTED");

        assertThat(activityTypes(turnId))
            .contains("PERSIST_STARTED:COMPLETED", "PERSIST_FAILED:COMPLETED");
        assertThat(assetCount(fixture.userId())).isZero();
    }

    @Test
    @Transactional
    void questionBankDraftIgnoresClientPayloadAndDerivesFromServerTurnPayload() throws Exception {
        Fixture fixture = createFixture("question-bank");
        String payload = objectMapper.writeValueAsString(Map.of(
            "kind", "QUIZ_DRAFT",
            "courseId", fixture.courseId(),
            "evidence", List.of(Map.of(
                "evidenceId", "ev-1",
                "sourceTitle", "Trusted Source",
                "snippet", "Trusted snippet")),
            "questions", List.of(Map.of(
                "type", "choice",
                "stem", "Trusted generated stem",
                "options", List.of("A", "B"),
                "answer", "A",
                "explanation", "Trusted explanation",
                "citationIds", List.of("ev-1")))));
        long turnId = insertTurn(fixture.sessionId(), "request-quiz", "PERSISTED",
            "Quiz draft ready", payload);

        AssistantSavedAssetService.SavedAssetView saved = savedAssets.save(
            fixture.userId(),
            fixture.sessionId(),
            "asset-key-quiz",
            new AssistantSavedAssetService.SaveCommand(
                turnId, "QUESTION_BANK_DRAFT", "Question draft", "client forged draft"));

        assertThat(saved.sourceCapability()).isEqualTo("QUIZ");
        assertThat(saved.payload()).containsEntry("sourceKind", "QUIZ_DRAFT");
        assertThat(saved.payload().toString()).contains("Trusted generated stem");
        assertThat(saved.payload().toString()).doesNotContain("client forged draft");
    }

    @Test
    @Transactional
    void idempotencyMismatchAndDuplicateGuardPreventDoubleAssets() {
        Fixture fixture = createFixture("idempotency");
        long turnId = insertTurn(fixture.sessionId(), "request-idem", "PERSISTED",
            "Reusable trusted sentence for saving.", "{}");
        var command = new AssistantSavedAssetService.SaveCommand(
            turnId, "NOTEBOOK", "Reusable", "trusted sentence");

        var first = savedAssets.save(fixture.userId(), fixture.sessionId(), "asset-key-idem", command);
        var replay = savedAssets.save(fixture.userId(), fixture.sessionId(), "asset-key-idem", command);
        var duplicate = savedAssets.save(fixture.userId(), fixture.sessionId(), "asset-key-dup", command);

        assertThat(replay.id()).isEqualTo(first.id());
        assertThat(duplicate.id()).isEqualTo(first.id());
        assertThat(assetCount(fixture.userId())).isEqualTo(1L);

        assertThatThrownBy(() -> savedAssets.save(
            fixture.userId(),
            fixture.sessionId(),
            "asset-key-idem",
            new AssistantSavedAssetService.SaveCommand(
                turnId, "NOTEBOOK", "Changed title", "trusted sentence")))
            .isInstanceOf(BizException.class)
            .hasMessage("ASSISTANT_IDEMPOTENCY_PAYLOAD_MISMATCH");
    }

    @Test
    @Transactional
    void crossUserCrossSessionAndCrossCourseListAreRejected() {
        Fixture owner = createFixture("owner");
        Fixture other = createFixture("other");
        long turnId = insertTurn(owner.sessionId(), "request-owner", "PERSISTED",
            "Owned answer text.", "{}");

        assertThatThrownBy(() -> savedAssets.save(
            other.userId(),
            owner.sessionId(),
            "asset-key-cross-user",
            new AssistantSavedAssetService.SaveCommand(
                turnId, "NOTEBOOK", "Cross user", "answer text")))
            .isInstanceOf(BizException.class)
            .hasMessage("对话不存在");

        assertThatThrownBy(() -> savedAssets.list(owner.userId(), other.courseId(), null))
            .isInstanceOf(BizException.class)
            .hasMessage("未报名该课程");
    }

    @Test
    @Transactional
    void deletingSourceSessionRetainsAssetSnapshotAndMarksSourceDeleted() {
        Fixture fixture = createFixture("delete");
        long turnId = insertTurn(fixture.sessionId(), "request-delete", "PERSISTED",
            "Answer snapshot survives source deletion.", "{}");
        long assetId = savedAssets.save(
            fixture.userId(),
            fixture.sessionId(),
            "asset-key-delete",
            new AssistantSavedAssetService.SaveCommand(
                turnId, "NOTEBOOK", "Retained", "survives source deletion")).id();

        jdbcTemplate.update("DELETE FROM ai_assistant_session WHERE id = ?", fixture.sessionId());

        AssistantSavedAssetService.SavedAssetView saved = savedAssets
            .list(fixture.userId(), fixture.courseId(), "NOTEBOOK")
            .stream()
            .filter(item -> item.id().equals(assetId))
            .findFirst()
            .orElseThrow();
        assertThat(savedAssets.list(fixture.userId(), fixture.courseId(), null))
            .extracting(AssistantSavedAssetService.SavedAssetView::id)
            .contains(assetId);
        assertThat(saved.sourceDeleted()).isTrue();
        assertThat(saved.sourceDeletedAt()).isNotNull();
        assertThat(saved.sourceStatus()).isEqualTo("DELETED");
        assertThat(saved.sourcePayload().toString()).contains("Answer snapshot survives source deletion");
    }

    private Fixture createFixture(String label) {
        String key = "saved_asset_" + label + "_" + Long.toUnsignedString(System.nanoTime());
        long userId = jdbcTemplate.queryForObject("""
            INSERT INTO users (username, email, password_hash, role, nickname, created_at)
            VALUES (?, ?, 'noop', 'STUDENT', 'Saved Asset Student', now())
            RETURNING id
            """, Long.class, key, key + "@example.test");
        long courseId = jdbcTemplate.queryForObject("""
            INSERT INTO course (title, description, teacher_id, status, created_at)
            VALUES (?, 'Saved asset integration', ?, 1, now())
            RETURNING id
            """, Long.class, "Saved Asset " + label, userId);
        jdbcTemplate.update("""
            INSERT INTO enroll (user_id, course_id, created_at)
            VALUES (?, ?, now())
            """, userId, courseId);
        long sessionId = jdbcTemplate.queryForObject("""
            INSERT INTO ai_assistant_session (user_id, course_id, title, created_at, updated_at)
            VALUES (?, ?, 'Saved Asset Session', now(), now())
            RETURNING id
            """, Long.class, userId, courseId);
        return new Fixture(userId, courseId, sessionId);
    }

    private long insertTurn(long sessionId, String requestId, String status, String answer, String resultPayload) {
        long turnId = jdbcTemplate.queryForObject("""
            INSERT INTO ai_assistant_turn (
                session_id, request_id, status, question, answer, result_payload,
                created_at, updated_at, completed_at
            ) VALUES (?, ?, ?, 'Question', ?, CAST(? AS jsonb), now(), now(),
                CASE WHEN ? = 'RUNNING' THEN NULL ELSE now() END)
            RETURNING id
            """, Long.class, sessionId, requestId, status, answer, resultPayload, status);
        jdbcTemplate.update("""
            INSERT INTO ai_assistant_activity (
                turn_id, sequence, attempt, type, status, summary, created_at, updated_at
            ) VALUES (?, 1, 1, 'REQUEST', 'COMPLETED', 'Assistant turn accepted', now(), now())
            """, turnId);
        return turnId;
    }

    private List<String> activityTypes(long turnId) {
        return jdbcTemplate.query("""
            SELECT type || ':' || status
              FROM ai_assistant_activity
             WHERE turn_id = ?
             ORDER BY sequence ASC, id ASC
            """, (rs, row) -> rs.getString(1), turnId);
    }

    private long assetCount(long userId) {
        return jdbcTemplate.queryForObject("""
            SELECT count(*) FROM ai_assistant_saved_asset WHERE user_id = ?
            """, Long.class, userId);
    }

    private record Fixture(long userId, long courseId, long sessionId) {
    }
}
