package com.example.learning.modules.learn.service;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.learn.entity.LearningPath;
import com.example.learning.modules.learn.entity.LearningPathProgress;
import com.example.learning.modules.learn.mapper.LearningPathMapper;
import com.example.learning.modules.learn.mapper.LearningPathProgressMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.TransactionDefinition;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.RejectedExecutionException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class LearningPathRerankTest {
    @Configuration
    @EnableTransactionManagement
    static class EventConfiguration { }

    @Test
    void dispatchOccursOnlyAfterCommitAndNeverOnRollback() {
        var queued = new ArrayList<Runnable>();
        var service = mock(LearningPathService.class);
        try (var context = new AnnotationConfigApplicationContext()) {
            context.register(EventConfiguration.class);
            context.registerBean("learningPathRerankExecutor", Executor.class, () -> queued::add);
            context.registerBean(LearningPathService.class, () -> service);
            context.registerBean(LearningPathRerankDispatcher.class);
            context.refresh();
            var transaction = new TransactionTemplate(new LocalTransactionManager());
            var event = new LearningPathRerankRequested(1L, 2L, 3L);
            transaction.executeWithoutResult(status -> {
                context.publishEvent(event);
                assertThat(queued).isEmpty();
                status.setRollbackOnly();
            });
            assertThat(queued).isEmpty();
            transaction.executeWithoutResult(status -> {
                context.publishEvent(event);
                assertThat(queued).isEmpty();
            });
            assertThat(queued).hasSize(1);
            verifyNoInteractions(service);
            queued.get(0).run();
            verify(service).aiRerank(event);
        }
    }

    @Test
    void productionExecutorConfigurationBoundsWorkAndClosesItsThreads() throws Exception {
        var context = new AnnotationConfigApplicationContext();
        var release = new CountDownLatch(1);
        var started = new CountDownLatch(2);
        ThreadPoolTaskExecutor executor = null;
        try {
            context.register(LearningPathRerankConfiguration.class);
            context.registerBean(LearningPathService.class, () -> mock(LearningPathService.class));
            context.registerBean(LearningPathRerankDispatcher.class);
            context.refresh();
            executor = context.getBean("learningPathRerankExecutor", ThreadPoolTaskExecutor.class);
            Runnable blocking = () -> {
                started.countDown();
                try {
                    release.await();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            };
            for (int i = 0; i < 66; i++) {
                executor.execute(blocking);
            }
            assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
            ThreadPoolTaskExecutor saturated = executor;
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> saturated.execute(blocking))
                .isInstanceOf(RejectedExecutionException.class);
            assertThat(context.getBean(LearningPathRerankDispatcher.class)).isNotNull();
        } finally {
            release.countDown();
            context.close();
        }
        assertThat(executor.getThreadPoolExecutor().isShutdown()).isTrue();
        assertThat(executor.getThreadPoolExecutor().awaitTermination(5, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void executorRejectionDoesNotFailCommittedBaseline() {
        var service = mock(LearningPathService.class);
        var dispatcher = new LearningPathRerankDispatcher(task -> {
            throw new RejectedExecutionException("queue full");
        }, service);
        assertThatCode(() -> dispatcher.afterCommit(new LearningPathRerankRequested(1L, 2L, 3L)))
            .doesNotThrowAnyException();
        verifyNoInteractions(service);
    }

    @Test
    void progressVersionConflictFailsBeforeUpdatingPathStatistics() {
        var paths = mock(LearningPathMapper.class);
        var progress = mock(LearningPathProgressMapper.class);
        when(paths.findByIdForUpdate(1L)).thenReturn(path("ACTIVE", "AI_RECOMMENDED", "[]"));
        var node = new LearningPathProgress();
        node.setId(4L);
        node.setPathId(1L);
        node.setSectionId(5L);
        node.setVersion(0);
        when(progress.selectOne(any(com.baomidou.mybatisplus.core.conditions.Wrapper.class))).thenReturn(node);
        when(progress.updateProgressIfVersionMatches(node)).thenReturn(0);
        var service = new LearningPathService(paths, progress, null, null, null, null, null,
            new ObjectMapper(), null, null, null);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.updateProgress(1L, 5L, "COMPLETED", 93))
            .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(409));
        verify(progress, never()).countCompletedByPath(anyLong());
        verify(progress, never()).updateById(any(LearningPathProgress.class));
        verify(paths, never()).updateProgressStats(any());
    }

    @Test
    void latestProgressIsMergedAndOnlyEnrichmentColumnsAreWritten() throws Exception {
        var paths = mock(LearningPathMapper.class);
        var progress = mock(LearningPathProgressMapper.class);
        var json = new ObjectMapper();
        var baseline = path("ACTIVE", "AI_RECOMMENDED", "[]");
        var current = path("ACTIVE", "AI_RECOMMENDED", "[]");
        current.setCompletedPoints(1);
        when(paths.findByIdForUpdate(1L)).thenReturn(current);
        var completed = new LearningPathProgress();
        completed.setSectionId(5L);
        completed.setStatus("COMPLETED");
        when(progress.findByPath(1L)).thenReturn(List.of(completed));
        when(paths.updateAiRerank(eq(1L), eq("[]"), anyString(), eq("reason"), eq(0.75))).thenReturn(1);
        var node = new LearningPathService.PathNode();
        node.sectionId = 5L;
        assertThat(new LearningPathRerankWriter(paths, progress, json)
            .persist(baseline, List.of(node), "reason", 0.75)).isTrue();
        assertThat(node.completed).isTrue();
        verify(paths).updateAiRerank(eq(1L), eq("[]"), contains("\"completed\":true"), eq("reason"), eq(0.75));
        verify(paths, never()).updateById(any(LearningPath.class));
        assertThat(current.getCompletedPoints()).isEqualTo(1);
    }

    @Test
    void abandonedCompletedCustomAndChangedPathsDiscardStaleResult() throws Exception {
        for (LearningPath current : List.of(path("ABANDONED", "AI_RECOMMENDED", "[]"),
            path("COMPLETED", "AI_RECOMMENDED", "[]"), path("ACTIVE", "CUSTOM", "[]"),
            path("ACTIVE", "AI_RECOMMENDED", "[{\"sectionId\":99}]"))) {
            var paths = mock(LearningPathMapper.class);
            var progress = mock(LearningPathProgressMapper.class);
            when(paths.findByIdForUpdate(1L)).thenReturn(current);
            assertThat(new LearningPathRerankWriter(paths, progress, new ObjectMapper())
                .persist(path("ACTIVE", "AI_RECOMMENDED", "[]"), List.of(), "reason", 0.75)).isFalse();
            verify(paths, never()).updateAiRerank(anyLong(), anyString(), anyString(), anyString(), anyDouble());
            verifyNoInteractions(progress);
        }
    }

    private static LearningPath path(String status, String type, String data) {
        var path = new LearningPath();
        path.setId(1L);
        path.setUserId(2L);
        path.setCourseId(3L);
        path.setStatus(status);
        path.setPathType(type);
        path.setPathData(data);
        return path;
    }

    private static class LocalTransactionManager extends AbstractPlatformTransactionManager {
        @Override protected Object doGetTransaction() { return new Object(); }
        @Override protected void doBegin(Object transaction, TransactionDefinition definition) { }
        @Override protected void doCommit(DefaultTransactionStatus status) { }
        @Override protected void doRollback(DefaultTransactionStatus status) { }
    }
}
