package com.example.learning.ai;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.learn.service.LearnService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.transaction.SpringManagedTransactionFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AssistantSavedAssetTransactionTest {
    private final AssistantSavedAssetMapper assets = mock(AssistantSavedAssetMapper.class);
    private final AssistantSessionMapper sessions = mock(AssistantSessionMapper.class);
    private final AssistantTurnMapper turns = mock(AssistantTurnMapper.class);
    private final AssistantActivityService activities = mock(AssistantActivityService.class);
    private final LearnService learn = mock(LearnService.class);
    private final CourseMapper courses = mock(CourseMapper.class);
    private final AtomicReference<AssistantSavedAsset> stored = new AtomicReference<>();
    private final AssistantSavedAssetService.SaveCommand command =
        new AssistantSavedAssetService.SaveCommand(20L, "NOTEBOOK", "Note", "trusted text");
    private JdbcTemplate jdbc;
    private AssistantSavedAssetService service;

    @BeforeEach
    void setup() {
        var source = new DriverManagerDataSource("jdbc:h2:mem:asset_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1", "sa", "");
        jdbc = new JdbcTemplate(source);
        jdbc.execute("CREATE TABLE ai_assistant_session(id BIGINT PRIMARY KEY, user_id BIGINT, course_id BIGINT, deleted_at TIMESTAMP DEFAULT NULL)");
        jdbc.execute("CREATE TABLE asset_probe(id BIGINT PRIMARY KEY)");
        jdbc.update("INSERT INTO ai_assistant_session(id, user_id, course_id) VALUES(10,7,100)");
        Configuration config = new Configuration(new Environment("isolated-test", new SpringManagedTransactionFactory(), source));
        config.setMapUnderscoreToCamelCase(true);
        config.addMapper(AssistantSessionMapper.class);
        var actualSessions = new SqlSessionTemplate(new SqlSessionFactoryBuilder().build(config))
            .getMapper(AssistantSessionMapper.class);
        AssistantSession session = new AssistantSession();
        session.setId(10L);
        session.setUserId(7L);
        session.setCourseId(100L);
        when(sessions.selectById(10L)).thenReturn(session);
        when(sessions.lockOwned(10L, 7L)).thenAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            return actualSessions.lockOwned(10L, 7L);
        });
        AssistantTurn turn = new AssistantTurn();
        turn.setId(20L);
        turn.setSessionId(10L);
        turn.setRequestId("request-1");
        turn.setStatus("PERSISTED");
        turn.setAnswer("server trusted text");
        turn.setResultPayload("{}");
        when(turns.selectById(20L)).thenReturn(turn);
        when(courses.selectById(100L)).thenReturn(new Course());
        when(learn.enrolled(7L, 100L)).thenReturn(true);
        when(assets.findByIdempotencyKey(7L, "key-1")).thenAnswer(call ->
            jdbc.queryForObject("SELECT COUNT(*) FROM asset_probe", Integer.class) == 0 ? null : stored.get());
        when(assets.insertJsonb(any())).thenAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            AssistantSavedAsset asset = call.getArgument(0);
            asset.setId(30L);
            stored.set(asset);
            return jdbc.update("INSERT INTO asset_probe VALUES(30)");
        });
        service = new AssistantSavedAssetService(assets, sessions, turns, activities, learn, courses,
            new ObjectMapper(), new DataSourceTransactionManager(source));
    }

    @Test
    void successfulSaveLocksOwnedSessionAndCommitsSnapshot() {
        assertThat(service.save(7L, 10L, "key-1", command).id()).isEqualTo(30L);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM asset_probe", Integer.class)).isEqualTo(1);
        var order = inOrder(sessions, assets);
        order.verify(sessions).lockOwned(10L, 7L);
        order.verify(assets).insertJsonb(any());
    }

    @Test
    void deletionBetweenPreflightAndLockPreventsOrphanedSnapshot() {
        doAnswer(call -> {
            jdbc.update("DELETE FROM ai_assistant_session WHERE id=10");
            return null;
        }).when(activities).record(eq(20L), eq("PERSIST_STARTED"), anyString(), eq(0L), isNull(), isNull());
        assertThatThrownBy(() -> service.save(7L, 10L, "key-1", command))
            .isInstanceOf(BizException.class).hasMessage("对话不存在");
        verify(assets, never()).insertJsonb(any());
    }

    @Test
    void completionActivityFailureRollsBackSnapshotBeforeRecordingFailure() {
        doThrow(new IllegalStateException("activity unavailable")).when(activities).record(
            eq(20L), eq("PERSIST_COMPLETED"), anyString(), eq(0L), eq(1), isNull());
        doAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM asset_probe", Integer.class)).isZero();
            return null;
        }).when(activities).record(eq(20L), eq("PERSIST_FAILED"), anyString(), eq(0L), isNull(), eq("PERSIST_FAILED"));
        assertThatThrownBy(() -> service.save(7L, 10L, "key-1", command))
            .isInstanceOf(IllegalStateException.class).hasMessage("activity unavailable");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM asset_probe", Integer.class)).isZero();
        verify(activities).record(eq(20L), eq("PERSIST_FAILED"), anyString(), eq(0L), isNull(), eq("PERSIST_FAILED"));
    }

    @Test
    void replayStillReturnsRetainedAssetAfterSourceDeletion() {
        var first = service.save(7L, 10L, "key-1", command);
        jdbc.update("DELETE FROM ai_assistant_session WHERE id=10");
        assertThat(service.save(7L, 10L, "key-1", command).id()).isEqualTo(first.id());
        verify(sessions, times(1)).lockOwned(10L, 7L);
        verify(assets, times(1)).insertJsonb(any());
    }
}
