package com.example.learning.modules.profile.service;
import lombok.Data;

import com.example.learning.modules.profile.event.TeacherProfileRefreshEvent;
import com.example.learning.modules.profile.event.UserProfileRefreshEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;

/**
 * 画像刷新调度器：负责统一处理学生/教师画像的异步刷新，支持事件触发与定时批量处理。
 */
@Slf4j
@Data
@Component
public class ProfileRefreshManager {

    private final ProfileService profileService;
    private final List<ProfileRefreshListener> listeners;
    private final Queue<Long> userQueue = new ConcurrentLinkedQueue<>();
    private final Queue<Long> teacherQueue = new ConcurrentLinkedQueue<>();
    private final Set<Long> userSet = ConcurrentHashMap.newKeySet();
    private final Set<Long> teacherSet = ConcurrentHashMap.newKeySet();

    public ProfileRefreshManager(ProfileService profileService,
                                 ObjectProvider<List<ProfileRefreshListener>> listenerProvider) {
        this.profileService = profileService;
        List<ProfileRefreshListener> resolved = listenerProvider.getIfAvailable();
        this.listeners = resolved == null ? List.of() : List.copyOf(resolved);
    }

    /**
     * 主动请求刷新某位学生的画像。
     */
    public void scheduleUserRefresh(Long userId) {
        if (userId == null) {
            return;
        }
        if (userSet.add(userId)) {
            userQueue.offer(userId);
        }
    }

    /**
     * 主动请求刷新某位教师的画像。
     */
    public void scheduleTeacherRefresh(Long teacherId) {
        if (teacherId == null) {
            return;
        }
        if (teacherSet.add(teacherId)) {
            teacherQueue.offer(teacherId);
        }
    }

    @EventListener
    public void handleUserRefreshEvent(UserProfileRefreshEvent event) {
        if (event != null) {
            scheduleUserRefresh(event.userId());
        }
    }

    @EventListener
    public void handleTeacherRefreshEvent(TeacherProfileRefreshEvent event) {
        if (event != null) {
            scheduleTeacherRefresh(event.teacherId());
        }
    }

    /**
     * 定时器：默认每 60 秒处理一次批量刷新请求。
     */
    @Scheduled(initialDelayString = "${profile.refresh.initial-delay-ms:10000}",
        fixedDelayString = "${profile.refresh.interval-ms:60000}")
    public void processScheduled() {
        flushPending();
    }

    /**
     * 立即处理当前队列中的刷新任务，提供给测试或运维脚本调用。
     */
    public void flushPending() {
        drain(userQueue, userSet, userId -> {
            try {
                profileService.refreshUserProfileSnapshot(userId);
                listeners.forEach(listener -> safeInvoke(() -> listener.onUserProfileRefreshed(userId)));
            } catch (Exception ex) {
                log.warn("[ProfileRefresh] failed to refresh user profile | user={}", userId, ex);
            }
        });
        drain(teacherQueue, teacherSet, teacherId -> {
            try {
                profileService.refreshTeacherProfileSnapshot(teacherId);
                listeners.forEach(listener -> safeInvoke(() -> listener.onTeacherProfileRefreshed(teacherId)));
            } catch (Exception ex) {
                log.warn("[ProfileRefresh] failed to refresh teacher profile | teacher={}", teacherId, ex);
            }
        });
    }

    private void drain(Queue<Long> queue, Set<Long> guard, Consumer<Long> consumer) {
        List<Long> drained = new ArrayList<>();
        Long id;
        while ((id = queue.poll()) != null) {
            if (guard.remove(id)) {
                drained.add(id);
            }
        }
        drained.stream()
            .filter(Objects::nonNull)
            .forEach(consumer);
    }

    private void safeInvoke(Runnable runnable) {
        try {
            runnable.run();
        } catch (Exception ex) {
            log.warn("[ProfileRefreshListener] listener execution failed", ex);
        }
    }
}
