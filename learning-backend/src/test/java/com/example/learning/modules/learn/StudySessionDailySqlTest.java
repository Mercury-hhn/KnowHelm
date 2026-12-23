package com.example.learning.modules.learn;

import com.example.learning.modules.learn.mapper.StudySessionMapper;
import com.example.learning.modules.stats.model.DailyDuration;
import com.example.learning.modules.stats.model.UserMetricValue;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StudySessionDailySqlTest {
    private JdbcTemplate jdbc;
    private SqlSessionFactory factory;
    private final LocalDate day = LocalDate.of(2026, 9, 27);

    @BeforeEach
    void database() {
        var source = new DriverManagerDataSource("jdbc:h2:mem:daily_" + UUID.randomUUID()
            + ";MODE=PostgreSQL;NON_KEYWORDS=VALUE;DB_CLOSE_DELAY=-1", "sa", "");
        jdbc = new JdbcTemplate(source);
        jdbc.execute("""
            CREATE TABLE study_session(id BIGINT PRIMARY KEY, user_id BIGINT NOT NULL,
                course_id BIGINT, status VARCHAR(24), start_at TIMESTAMP, duration_seconds INT)
            """);
        new ResourceDatabasePopulator(new ClassPathResource(
            "db/migration/V25__study_session_daily_accounting.sql")).execute(source);
        var configuration = new Configuration(new Environment("daily-test", new JdbcTransactionFactory(), source));
        configuration.addMapper(StudySessionMapper.class);
        factory = new SqlSessionFactoryBuilder().build(configuration);
    }

    @Test
    void allDateQueriesUseCreditedDaysPreserveLegacyRemainderAndFilterScope() {
        session(1, 1, 10, "COMPLETED", day.minusDays(1), 120);
        session(2, 1, 20, "CANCELLED", day, 600);
        session(3, 1, 20, "COMPLETED", day.minusDays(3), 90);
        session(4, 2, 10, "COMPLETED", day, 60);
        session(5, 3, 10, "ACTIVE", day, 0);
        try (var sql = factory.openSession(true)) {
            var mapper = sql.getMapper(StudySessionMapper.class);
            mapper.insertDailySeconds(1L, day.minusDays(1), 30);
            mapper.insertDailySeconds(1L, day, 90);
            mapper.insertDailySeconds(2L, day, 600);
            mapper.insertDailySeconds(3L, day, 30);
            mapper.insertDailySeconds(4L, day, 60);
            // The derived snapshot already contains this DDL before Flyway applies V25.
            new ResourceDatabasePopulator(new ClassPathResource(
                "db/migration/V25__study_session_daily_accounting.sql"))
                .execute(factory.getConfiguration().getEnvironment().getDataSource());
            var start = day.minusDays(4).atStartOfDay();
            var today = day.atStartOfDay();
            var end = day.plusDays(1).atStartOfDay();
            var daily = mapper.sumDailyDurationForUser(1L, start);
            assertThat(days(daily)).containsExactlyInAnyOrderEntriesOf(
                Map.of(day.minusDays(3), 60L, day.minusDays(1), 30L, day, 120L));
            assertThat(daily.stream().mapToLong(DailyDuration::getTotalSeconds).sum())
                .isEqualTo(mapper.sumTotalDurationForUser(1L));
            assertThat(days(mapper.sumDailyDurationForUser(1L, today))).containsExactlyEntriesOf(Map.of(day, 120L));
            assertThat(days(mapper.sumDailyDurationForUserByCourses(1L, today, List.of(10L))))
                .containsExactlyEntriesOf(Map.of(day, 90L));
            assertThat(metrics(mapper.sumDurationMinutesByUser(today, end)))
                .containsExactlyInAnyOrderEntriesOf(Map.of(1L, 2.0, 2L, 1.0));
            assertThat(metrics(mapper.sumDurationMinutesByCourseUsers(10L, today, end)))
                .containsExactlyInAnyOrderEntriesOf(Map.of(1L, 1.5, 2L, 1.0));
            assertThat(metrics(mapper.sumDurationMinutesByUserIds(List.of(1L), today, end)))
                .containsExactlyEntriesOf(Map.of(1L, 2.0));
            assertThat(mapper.sumDurationMinutesByUser(end, null)).isEmpty();
            assertThat(mapper.countActiveDaysForUserBetween(1L, start, end)).isEqualTo(3);
            assertThat(mapper.countActiveDaysForUserBetween(1L, today, end)).isEqualTo(1);
            assertThat(mapper.countActiveDaysForUserBetween(3L, today, end)).isZero();
            assertThat(mapper.averageActiveDaysForUsersBetween(List.of(1L, 2L), start, end)).isEqualTo(2.0);
            assertThat(days(mapper.sumDailyDurationByCourses(List.of(10L), today, end)))
                .containsExactlyEntriesOf(Map.of(day, 150L));
            assertThat(mapper.findActiveCourseIds(List.of(10L, 20L), today, end))
                .containsExactlyInAnyOrder(10L, 20L);
            assertThat(mapper.findActiveCourseIds(List.of(10L), end, end.plusDays(1))).isEmpty();
        }
    }

    @Test
    void mapperUpdatesAndSessionTotalRollbackTogether() throws Exception {
        session(1, 1, 10, "ACTIVE", day, 0);
        try (var sql = factory.openSession(false)) {
            var mapper = sql.getMapper(StudySessionMapper.class);
            assertThat(mapper.incrementDailySeconds(1L, day, 30)).isZero();
            assertThat(mapper.insertDailySeconds(1L, day, 30)).isEqualTo(1);
            assertThat(mapper.incrementDailySeconds(1L, day, 30)).isEqualTo(1);
            try (var statement = sql.getConnection().createStatement()) {
                statement.executeUpdate("UPDATE study_session SET duration_seconds=60 WHERE id=1");
            }
            assertThat(days(mapper.sumDailyDurationForUser(1L, day.atStartOfDay())))
                .containsExactlyEntriesOf(Map.of(day, 60L));
            sql.rollback();
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM study_session_daily", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT duration_seconds FROM study_session WHERE id=1", Integer.class)).isZero();
    }

    @Test
    void dailyRowsRejectInvalidSecondsAndFollowParentDeletion() {
        session(1, 1, 10, "COMPLETED", day, 60);
        try (var sql = factory.openSession(true)) {
            var mapper = sql.getMapper(StudySessionMapper.class);
            assertThatThrownBy(() -> mapper.insertDailySeconds(1L, day, 0)).isInstanceOf(RuntimeException.class);
            assertThatThrownBy(() -> mapper.insertDailySeconds(1L, day, 14401)).isInstanceOf(RuntimeException.class);
            mapper.insertDailySeconds(1L, day, 60);
            assertThatThrownBy(() -> mapper.insertDailySeconds(1L, day, 60)).isInstanceOf(RuntimeException.class);
        }
        jdbc.update("DELETE FROM study_session WHERE id=1");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM study_session_daily", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM study_session_daily_stat", Long.class)).isZero();
    }

    private void session(long id, long user, long course, String status, LocalDate date, int seconds) {
        jdbc.update("INSERT INTO study_session VALUES(?,?,?,?,?,?)", id, user, course, status, date.atStartOfDay(), seconds);
    }

    private static Map<LocalDate, Long> days(List<DailyDuration> rows) {
        return rows.stream().collect(Collectors.toMap(DailyDuration::getStatDate, DailyDuration::getTotalSeconds));
    }

    private static Map<Long, Double> metrics(List<UserMetricValue> rows) {
        return rows.stream().collect(Collectors.toMap(UserMetricValue::getUserId, UserMetricValue::getValue));
    }
}
