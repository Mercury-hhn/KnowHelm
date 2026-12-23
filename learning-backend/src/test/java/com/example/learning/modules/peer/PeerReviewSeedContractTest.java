package com.example.learning.modules.peer;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class PeerReviewSeedContractTest {

    @Test
    void testSeedProvidesAuditableStudentDemoSubmitChain() throws IOException {
        String seedSql = Files.readString(Path.of("db", "test-data.sql"));

        assertThat(seedSql.indexOf("peer_review_result,")).isLessThan(seedSql.indexOf("peer_review_assignment,"));
        assertThat(seedSql.indexOf("peer_review_assignment,")).isLessThan(seedSql.indexOf("peer_review_task,"));
        assertThat(seedSql.indexOf("peer_review_task,")).isLessThan(seedSql.indexOf("submission,"));
        assertThat(seedSql).contains(
            "INSERT INTO peer_review_task (id, assignment_id, peer_count, rubric, max_score, status, created_by, created_at) VALUES"
        );
        assertThat(seedSql).contains("(1, 1, 2, '从概念准确性、案例说明和表达结构三个维度给出评分与建议。', 100, 'OPEN', 2,");
        assertThat(seedSql).contains(
            "INSERT INTO peer_review_assignment (id, task_id, reviewer_id, submission_id) VALUES"
        );
        assertThat(seedSql).contains("(1, 1, 3, 6)");
        assertThat(seedSql).contains("(2, 1, 6, 1)");
        assertThat(seedSql).contains("SELECT setval(pg_get_serial_sequence('peer_review_task', 'id')");
        assertThat(seedSql).contains("SELECT setval(pg_get_serial_sequence('peer_review_assignment', 'id')");
        assertThat(seedSql).contains("SELECT setval(pg_get_serial_sequence('peer_review_result', 'id')");
    }
}
