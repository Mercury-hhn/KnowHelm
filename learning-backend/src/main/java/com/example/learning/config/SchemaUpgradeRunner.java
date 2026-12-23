package com.example.learning.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;

/**
 * 轻量级数据库自修复：在未接入 Flyway/Liquibase 前，补齐关键表结构漂移。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "app.schema-runtime-upgrade", name = "enabled", havingValue = "true")
public class SchemaUpgradeRunner implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;
    private final DataSource dataSource;

    public SchemaUpgradeRunner(JdbcTemplate jdbcTemplate, DataSource dataSource) {
        this.jdbcTemplate = jdbcTemplate;
        this.dataSource = dataSource;
    }

    @Override
    public void run(ApplicationArguments args) {
        String product = detectDatabaseProduct();
        if (product == null) {
            return;
        }
        if (product.contains("PostgreSQL")) {
            applyPostgresFixes();
            return;
        }
        if (product.contains("H2")) {
            applyH2Fixes();
        }
    }

    private String detectDatabaseProduct() {
        try (Connection connection = dataSource.getConnection()) {
            return connection.getMetaData().getDatabaseProductName();
        } catch (Exception ex) {
            log.warn("[DB][UPGRADE] detect database product failed: {}", ex.getMessage());
            return null;
        }
    }

    private void applyPostgresFixes() {
        execute("""
            ALTER TABLE assignment_audit
              ALTER COLUMN action TYPE VARCHAR(64),
              ALTER COLUMN source TYPE VARCHAR(64),
              ALTER COLUMN before_state TYPE TEXT,
              ALTER COLUMN after_state TYPE TEXT,
              ALTER COLUMN message TYPE TEXT
            """);
        execute("""
            CREATE TABLE IF NOT EXISTS comment_like (
              id BIGSERIAL PRIMARY KEY,
              comment_id BIGINT NOT NULL REFERENCES comment(id) ON DELETE CASCADE,
              user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
              created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
              UNIQUE(comment_id, user_id)
            )
            """);
        execute("CREATE INDEX IF NOT EXISTS idx_comment_like_comment ON comment_like(comment_id)");
        execute("CREATE INDEX IF NOT EXISTS idx_comment_like_user ON comment_like(user_id)");
    }

    private void applyH2Fixes() {
        execute("ALTER TABLE assignment_audit ALTER COLUMN action VARCHAR(64)");
        execute("ALTER TABLE assignment_audit ALTER COLUMN source VARCHAR(64)");
        execute("ALTER TABLE assignment_audit ALTER COLUMN before_state CLOB");
        execute("ALTER TABLE assignment_audit ALTER COLUMN after_state CLOB");
        execute("ALTER TABLE assignment_audit ALTER COLUMN message CLOB");
        execute("""
            CREATE TABLE IF NOT EXISTS comment_like (
              id BIGINT AUTO_INCREMENT PRIMARY KEY,
              comment_id BIGINT NOT NULL,
              user_id BIGINT NOT NULL,
              created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
              UNIQUE(comment_id, user_id)
            )
            """);
        execute("CREATE INDEX IF NOT EXISTS idx_comment_like_comment ON comment_like(comment_id)");
        execute("CREATE INDEX IF NOT EXISTS idx_comment_like_user ON comment_like(user_id)");
    }

    private void execute(String sql) {
        try {
            jdbcTemplate.execute(sql);
        } catch (Exception ex) {
            log.warn("[DB][UPGRADE] skipped sql due to error: {}", ex.getMessage());
        }
    }
}
