package com.example.learning.modules.quiz;

import com.example.learning.modules.user.entity.User;
import com.example.learning.security.TokenService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Real socket/JWT/PostgreSQL: status recovery never starts or resubmits an attempt. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"server.address=127.0.0.1", "spring.main.allow-bean-definition-overriding=false"})
@ActiveProfiles("test")
class QuizAttemptRecoveryHttpPostgresIntegrationTest {
    @MockBean ChatModel chatModel;
    @Autowired JdbcTemplate jdbc;
    @Autowired TokenService tokens;
    @Autowired ObjectMapper json;
    @LocalServerPort int port;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private long student, peer, outsider, teacher, course, quiz, question;

    @BeforeEach
    void fixture() {
        String prefix = "quiz_recovery_" + UUID.randomUUID();
        student = user(prefix + "_student", "STUDENT");
        peer = user(prefix + "_peer", "STUDENT");
        outsider = user(prefix + "_outsider", "STUDENT");
        teacher = user(prefix + "_teacher", "TEACHER");
        course = jdbc.queryForObject("INSERT INTO course(title,teacher_id,status,created_at) VALUES (?, ?, 1, now()) RETURNING id",
            Long.class, prefix, teacher);
        jdbc.update("INSERT INTO enroll(user_id,course_id,created_at) VALUES (?, ?, now()), (?, ?, now())", student, course, peer, course);
        quiz = jdbc.queryForObject("""
            INSERT INTO quiz(course_id,title,duration_minutes,status,created_by,start_at,end_at,created_at)
            VALUES (?, 'Recovery fixture', 30, 'PUBLISHED', ?, now()-interval '1 hour', now()+interval '1 hour', now()) RETURNING id
            """, Long.class, course, teacher);
        question = jdbc.queryForObject("""
            INSERT INTO quiz_question(quiz_id,type,content,options,answer,score,sort)
            VALUES (?, 'SINGLE', 'Synthetic question', '["A","B"]'::jsonb, '"A"'::jsonb, 4, 0) RETURNING id
            """, Long.class, quiz);
    }

    @AfterEach
    void cleanup() {
        jdbc.update("DELETE FROM knowledge_mastery_event WHERE course_id = ?", course);
        jdbc.update("DELETE FROM knowledge_mastery WHERE course_id = ?", course);
        jdbc.update("DELETE FROM quiz WHERE id = ?", quiz);
        jdbc.update("DELETE FROM enroll WHERE course_id = ?", course);
        jdbc.update("DELETE FROM course WHERE id = ?", course);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?, ?, ?)", student, peer, outsider, teacher);
    }

    @Test
    void emptyReadIsNullAndNeverCreatesAnAttemptEvenAfterDeadline() throws Exception {
        expireQuiz();
        for (int i = 0; i < 2; i++) {
            var response = request(student, "STUDENT", "GET", "/attempt", null);
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(data(response).isNull()).isTrue();
            assertThat(response.headers().firstValue("Cache-Control").orElseThrow()).contains("no-store", "private");
        }
        assertThat(attemptCount()).isZero();
        assertBusinessRejection(request(student, "STUDENT", "POST", "/start", null), 400);
        assertThat(attemptCount()).isZero();
    }

    @Test
    void submittedAnswersAndFeedbackRemainReadableAfterDeadlineWithoutRepeatedScoring() throws Exception {
        assertThat(request(student, "STUDENT", "POST", "/start", null).statusCode()).isEqualTo(200);
        var submitted = request(student, "STUDENT", "PUT", "/submit", Map.of(String.valueOf(question), "A"));
        assertThat(submitted.statusCode()).isEqualTo(200);
        JsonNode expected = data(submitted);
        assertThat(expected.path("status").asText()).isEqualTo("SUBMITTED");
        assertThat(expected.path("score").asInt()).isEqualTo(4);
        jdbc.update("UPDATE quiz_attempt SET feedback = ? WHERE quiz_id = ? AND user_id = ?", "Synthetic existing feedback", quiz, student);
        expireQuiz();
        for (int i = 0; i < 2; i++) {
            var response = request(student, "STUDENT", "GET", "/attempt?userId=" + peer, null);
            assertThat(response.statusCode()).isEqualTo(200);
            JsonNode actual = data(response);
            assertThat(actual.path("id")).isEqualTo(expected.path("id"));
            assertThat(json.readTree(actual.path("answers").asText())).isEqualTo(json.readTree(expected.path("answers").asText()));
            assertThat(actual.path("feedback").asText()).isEqualTo("Synthetic existing feedback");
            assertThat(actual.path("score")).isEqualTo(expected.path("score"));
            assertSameDatabaseTime(actual.path("submittedAt"), expected.path("submittedAt"));
            assertThat(actual.path("remainingSeconds").asLong()).isZero();
        }
        assertThat(data(request(peer, "STUDENT", "GET", "/attempt?userId=" + student, null)).isNull()).isTrue();
        assertBusinessRejection(request(student, "STUDENT", "PUT", "/submit", Map.of()), 400);
        assertThat(attemptCount()).isEqualTo(1);
    }

    @Test
    void expiredInProgressAttemptCanBeReadButCannotBeSubmittedOrRestarted() throws Exception {
        var start = request(student, "STUDENT", "POST", "/start", null);
        assertThat(start.statusCode()).isEqualTo(200);
        JsonNode before = data(start);
        expireQuiz();
        var recovered = request(student, "STUDENT", "GET", "/attempt", null);
        assertThat(recovered.statusCode()).isEqualTo(200);
        JsonNode after = data(recovered);
        assertThat(after.path("status").asText()).isEqualTo("IN_PROGRESS");
        assertSameDatabaseTime(after.path("startedAt"), before.path("startedAt"));
        assertThat(after.path("remainingSeconds").asLong()).isZero();
        assertBusinessRejection(request(student, "STUDENT", "POST", "/start", null), 400);
        assertBusinessRejection(request(student, "STUDENT", "PUT", "/submit", Map.of()), 400);
        assertThat(attemptCount()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT status FROM quiz_attempt WHERE quiz_id = ?", String.class, quiz)).isEqualTo("IN_PROGRESS");
    }

    @Test
    void anonymousUnenrolledAndTeacherRequestsCannotReadStudentAttempt() throws Exception {
        request(student, "STUDENT", "POST", "/start", null);
        assertThat(request(0, null, "GET", "/attempt", null).statusCode()).isEqualTo(403);
        assertBusinessRejection(request(outsider, "STUDENT", "GET", "/attempt?userId=" + student, null), 403);
        assertThat(request(teacher, "TEACHER", "GET", "/attempt?userId=" + student, null).statusCode()).isEqualTo(403);
        jdbc.update("DELETE FROM enroll WHERE user_id = ? AND course_id = ?", student, course);
        assertBusinessRejection(request(student, "STUDENT", "GET", "/attempt", null), 403);
        assertThat(attemptCount()).isEqualTo(1);
    }

    private void assertBusinessRejection(HttpResponse<String> response, int code) throws Exception {
        // Existing global BizException contract uses HTTP 200 with a nonzero envelope code.
        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode body = json.readTree(response.body());
        assertThat(body.path("code").asInt()).isEqualTo(code);
        assertThat(body.path("data").isNull() || body.path("data").isMissingNode()).isTrue();
    }
    private void assertSameDatabaseTime(JsonNode stored, JsonNode original) {
        // PostgreSQL timestamps have microsecond precision; Java may carry nanoseconds.
        assertThat(Duration.between(LocalDateTime.parse(stored.asText()), LocalDateTime.parse(original.asText()))
            .abs().toNanos()).isLessThanOrEqualTo(1000L);
    }

    private HttpResponse<String> request(long id, String role, String method, String suffix, Object body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/quizzes/" + quiz + suffix))
            .timeout(Duration.ofSeconds(10)).header("Content-Type", "application/json");
        if (id != 0) {
            User user = new User(); user.setId(id); user.setRole(role);
            request.header("Authorization", "Bearer " + tokens.generateTokenPair(user).accessToken());
        }
        request.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
    private JsonNode data(HttpResponse<String> response) throws Exception {
        JsonNode body = json.readTree(response.body());
        assertThat(body.path("code").asInt()).isZero();
        return body.path("data");
    }
    private int attemptCount() { return jdbc.queryForObject("SELECT count(*) FROM quiz_attempt WHERE quiz_id = ?", Integer.class, quiz); }
    private void expireQuiz() { jdbc.update("UPDATE quiz SET end_at = now()-interval '1 minute' WHERE id = ?", quiz); }
    private long user(String name, String role) {
        return jdbc.queryForObject("INSERT INTO users(username,role,created_at) VALUES (?, ?, now()) RETURNING id", Long.class, name, role);
    }
}
