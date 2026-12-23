package com.example.learning.ai;

import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class AssistantMemoryLifecycleSqlTest {
    @Test
    void changingToAccountScopeActuallyClearsCourseId() {
        var dataSource = new DriverManagerDataSource(
            "jdbc:h2:mem:memory_scope_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1", "sa", "");
        var jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("""
            CREATE TABLE ai_assistant_memory (id BIGINT PRIMARY KEY, user_id BIGINT,
                scope_type VARCHAR(20), course_id BIGINT, status VARCHAR(24), content VARCHAR(500),
                updated_at TIMESTAMP, deleted_at TIMESTAMP,
                CHECK ((scope_type='course' AND course_id IS NOT NULL) OR
                       (scope_type='account' AND course_id IS NULL)))
            """);
        jdbc.update("INSERT INTO ai_assistant_memory(id,user_id,scope_type,course_id) VALUES(1,7,'course',100)");
        var configuration = new com.baomidou.mybatisplus.core.MybatisConfiguration();
        configuration.setEnvironment(new Environment("isolated-test", new JdbcTransactionFactory(), dataSource));
        configuration.addMapper(AssistantMemoryMapper.class);
        var factory = new com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder().build(configuration);
        try (var sql = factory.openSession(true)) {
            var memory = new AssistantMemory();
            memory.setId(1L);
            memory.setUserId(7L);
            memory.setScopeType("account");
            memory.setCourseId(null);
            assertThat(sql.getMapper(AssistantMemoryMapper.class).updateEditable(memory)).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT course_id FROM ai_assistant_memory WHERE id=1", Long.class)).isNull();
        }
    }

    @Test
    void usageUpdateRequiresActiveUndeletedMemory() {
        var dataSource = new DriverManagerDataSource(
            "jdbc:h2:mem:memory_lifecycle_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1", "sa", "");
        var jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("""
            CREATE TABLE ai_assistant_memory (id BIGINT PRIMARY KEY, user_id BIGINT,
                scope_type VARCHAR(20), course_id BIGINT, content VARCHAR(500), status VARCHAR(24),
                deleted_at TIMESTAMP, use_count INT NOT NULL DEFAULT 0,
                last_used_at TIMESTAMP, updated_at TIMESTAMP)
            """);
        jdbc.update("INSERT INTO ai_assistant_memory(id,user_id,scope_type,content,status) VALUES(1,7,'account','current','suggestion')");
        var configuration = new Configuration(new Environment("isolated-test",
            new JdbcTransactionFactory(), dataSource));
        configuration.addMapper(AssistantMemoryMapper.class);
        var factory = new SqlSessionFactoryBuilder().build(configuration);
        try (var sql = factory.openSession(true)) {
            var mapper = sql.getMapper(AssistantMemoryMapper.class);
            var snapshot = new AssistantMemory();
            snapshot.setId(1L);
            snapshot.setUserId(7L);
            snapshot.setScopeType("account");
            snapshot.setContent("current");
            assertThat(mapper.incrementUsage(snapshot)).isZero();
            jdbc.update("UPDATE ai_assistant_memory SET status='active' WHERE id=1");
            assertThat(mapper.incrementUsage(snapshot)).isEqualTo(1);
            snapshot.setContent("stale");
            assertThat(mapper.incrementUsage(snapshot)).isZero();
            snapshot.setContent("current");
            jdbc.update("UPDATE ai_assistant_memory SET scope_type='course', course_id=100 WHERE id=1");
            assertThat(mapper.incrementUsage(snapshot)).isZero();
            snapshot.setScopeType("course");
            snapshot.setCourseId(100L);
            jdbc.update("UPDATE ai_assistant_memory SET status='deactivated' WHERE id=1");
            assertThat(mapper.incrementUsage(snapshot)).isZero();
            jdbc.update("UPDATE ai_assistant_memory SET status='active', deleted_at=CURRENT_TIMESTAMP WHERE id=1");
            assertThat(mapper.incrementUsage(snapshot)).isZero();
            assertThat(jdbc.queryForObject("SELECT use_count FROM ai_assistant_memory WHERE id=1", Integer.class))
                .isEqualTo(1);
        }
    }
}
