package com.example.learning.modules.teachingwrite;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.UUID;

/** Stores completed results only; the enclosing business transaction owns the lock. */
@Repository
public class TeachingWriteReceiptRepository {
    private final JdbcTemplate jdbc;

    public TeachingWriteReceiptRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void lock(long actorId, UUID key) {
        jdbc.queryForList("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
            "teaching-write:" + actorId + ":" + key);
    }

    public Receipt find(long actorId, UUID key) {
        return jdbc.query("""
            SELECT operation, request_hash, result_kind, result_id
            FROM teaching_write_receipt WHERE actor_id = ? AND request_key = ?
            """, (rs, row) -> new Receipt(rs.getString(1), rs.getString(2), rs.getString(3), rs.getLong(4)),
            actorId, key).stream().findFirst().orElse(null);
    }

    public void insert(long actorId, UUID key, String operation, String hash, String kind, long resultId) {
        jdbc.update("""
            INSERT INTO teaching_write_receipt(actor_id, request_key, operation, request_hash, result_kind, result_id)
            VALUES (?, ?, ?, ?, ?, ?)
            """, actorId, key, operation, hash, kind, resultId);
    }

    public record Receipt(String operation, String requestHash, String resultKind, long resultId) { }
}
