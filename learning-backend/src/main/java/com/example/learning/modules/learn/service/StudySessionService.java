package com.example.learning.modules.learn.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.achievement.service.AchievementService;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.entity.Resource;
import com.example.learning.modules.course.entity.Section;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.course.mapper.ResourceMapper;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.learn.entity.Enroll;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.learn.entity.StudySession;
import com.example.learning.modules.learn.entity.StudySessionStatus;
import com.example.learning.modules.learn.mapper.StudySessionMapper;
import com.example.learning.modules.profile.event.UserProfileRefreshEvent;
import com.example.learning.modules.stats.model.DailyDuration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Objects;

/**
 * 学习会话服务：封装创建、心跳、结束等基础能力。
 */
@Slf4j
@Service
public class StudySessionService {

    private static final int MAX_DURATION_SECONDS = 4 * 3600;
    // Default browser heartbeat is 60 seconds; allow one missed interval.
    static final int MAX_HEARTBEAT_GAP_SECONDS = 120;

    private final StudySessionMapper studySessionMapper;

    private final ApplicationEventPublisher eventPublisher;

    private final ObjectProvider<AchievementService> achievementServiceProvider;

    private final ObjectProvider<KnowledgeMasteryService> knowledgeMasteryServiceProvider;
    private final CourseMapper courseMapper;
    private final SectionMapper sectionMapper;
    private final ResourceMapper resourceMapper;
    private final EnrollMapper enrollMapper;
    private final Clock clock;

    @Autowired
    public StudySessionService(StudySessionMapper studySessionMapper,
                               ApplicationEventPublisher eventPublisher,
                               ObjectProvider<AchievementService> achievementServiceProvider,
                               ObjectProvider<KnowledgeMasteryService> knowledgeMasteryServiceProvider,
                               CourseMapper courseMapper, SectionMapper sectionMapper,
                               ResourceMapper resourceMapper, EnrollMapper enrollMapper) {
        this(studySessionMapper, eventPublisher, achievementServiceProvider, knowledgeMasteryServiceProvider,
            courseMapper, sectionMapper, resourceMapper, enrollMapper, Clock.systemDefaultZone());
    }

    StudySessionService(StudySessionMapper studySessionMapper, ApplicationEventPublisher eventPublisher,
                        ObjectProvider<AchievementService> achievementServiceProvider,
                        ObjectProvider<KnowledgeMasteryService> knowledgeMasteryServiceProvider,
                        CourseMapper courseMapper, SectionMapper sectionMapper,
                        ResourceMapper resourceMapper, EnrollMapper enrollMapper, Clock clock) {
        this.studySessionMapper = studySessionMapper;
        this.eventPublisher = eventPublisher;
        this.achievementServiceProvider = achievementServiceProvider;
        this.knowledgeMasteryServiceProvider = knowledgeMasteryServiceProvider;
        this.courseMapper = courseMapper;
        this.sectionMapper = sectionMapper;
        this.resourceMapper = resourceMapper;
        this.enrollMapper = enrollMapper;
        this.clock = clock;
    }

    /**
     * 创建新的学习会话。
     */
    @Transactional
    public StudySession startSession(Long userId,
                                     Long courseId,
                                     Long sectionId,
                                     Long resourceId,
                                     String source,
                                     LocalDateTime startAt) {
        lockUser(userId);
        Context context = validateContext(userId, courseId, sectionId, resourceId);
        if (source != null && source.length() > 50) throw new BizException(400, "会话来源不能超过50个字符");
        // Legacy time fields remain accepted but never control accounting.
        LocalDateTime actualStart = LocalDateTime.now(clock);
        closeActiveSessions(userId, actualStart);
        StudySession session = new StudySession();
        session.setUserId(required(userId, "用户ID不能为空"));
        session.setCourseId(context.courseId());
        session.setSectionId(context.sectionId());
        session.setResourceId(resourceId);
        session.setSource(source);
        session.setStatus(StudySessionStatus.ACTIVE);
        session.setStartAt(actualStart);
        session.setEndAt(actualStart);
        session.setDurationSeconds(0);
        studySessionMapper.insert(session);
        return session;
    }

    /**
     * 会话心跳：刷新最新活动时间，保持会话激活状态。
     */
    @Transactional
    public StudySession heartbeat(Long userId, Long sessionId, LocalDateTime heartbeatAt) {
        StudySession session = getSessionForUser(sessionId, userId);
        if (session.getStatus() != StudySessionStatus.ACTIVE) {
            return session;
        }
        validateContext(userId, session.getCourseId(), session.getSectionId(), session.getResourceId());
        if (!advanceActiveTime(session, LocalDateTime.now(clock))) {
            return finalizeSession(session, session.getEndAt(), StudySessionStatus.TIMEOUT);
        }
        studySessionMapper.updateById(session);
        return session;
    }

    /**
     * 暂停当前会话，保留会话 ID 以便后续恢复。
     */
    @Transactional
    public StudySession pauseSession(Long userId, Long sessionId, LocalDateTime pauseAt) {
        StudySession session = getSessionForUser(sessionId, userId);
        if (session.getStatus() != StudySessionStatus.ACTIVE) {
            return session;
        }
        validateContext(userId, session.getCourseId(), session.getSectionId(), session.getResourceId());
        if (!advanceActiveTime(session, LocalDateTime.now(clock))) {
            return finalizeSession(session, session.getEndAt(), StudySessionStatus.TIMEOUT);
        }
        session.setStatus(StudySessionStatus.PAUSED);
        studySessionMapper.updateById(session);
        publishUserRefresh(session.getUserId());
        return session;
    }

    /**
     * 恢复已暂停会话，保持同一个会话 ID。
     */
    @Transactional
    public StudySession resumeSession(Long userId, Long sessionId, LocalDateTime resumeAt) {
        StudySession session = getSessionForUser(sessionId, userId);
        if (session.getStatus() != StudySessionStatus.PAUSED) {
            return session;
        }
        validateContext(userId, session.getCourseId(), session.getSectionId(), session.getResourceId());
        if (recordedSeconds(session) >= MAX_DURATION_SECONDS) {
            return finalizeSession(session, session.getEndAt(), StudySessionStatus.TIMEOUT);
        }
        LocalDateTime actualResume = LocalDateTime.now(clock);
        // Never move the original start date or count the paused interval.
        session.setEndAt(later(session.getEndAt(), actualResume));
        session.setStatus(StudySessionStatus.ACTIVE);
        studySessionMapper.updateById(session);
        return session;
    }

    /**
     * 将会话标记为结束，计算真实时长。
     */
    @Transactional
    public StudySession finishSession(Long userId, Long sessionId, LocalDateTime endAt, StudySessionStatus status) {
        StudySession session = getSessionForUser(sessionId, userId);
        StudySessionStatus finalStatus = status != null ? status : StudySessionStatus.COMPLETED;
        if (!isTerminal(finalStatus)) throw new BizException(400, "结束状态必须为COMPLETED、TIMEOUT或CANCELLED");
        if (isTerminal(session.getStatus())) return session;
        // Cancellation must remain available after enrollment is revoked.
        if (finalStatus != StudySessionStatus.CANCELLED) {
            validateContext(userId, session.getCourseId(), session.getSectionId(), session.getResourceId());
        }
        return finalizeSession(session, LocalDateTime.now(clock), finalStatus);
    }

    /**
     * 将超时未结束的会话批量标记为 TIMEOUT。
     */
    @Transactional
    public int timeoutSessions(LocalDateTime expireBefore) {
        if (expireBefore == null) {
            return 0;
        }
        List<StudySession> sessions = studySessionMapper.selectList(new LambdaQueryWrapper<StudySession>()
            .eq(StudySession::getStatus, StudySessionStatus.ACTIVE)
            .and(query -> query.lt(StudySession::getEndAt, expireBefore)
                .or().isNull(StudySession::getEndAt))
            .orderByAsc(StudySession::getUserId, StudySession::getId)
            .last("LIMIT 100"));
        int count = 0;
        for (StudySession candidate : sessions) {
            StudySession session = getSessionForUser(candidate.getId(), candidate.getUserId());
            if (session.getStatus() != StudySessionStatus.ACTIVE
                || (session.getEndAt() != null && !session.getEndAt().isBefore(expireBefore))) continue;
            finalizeSession(session, LocalDateTime.now(clock), StudySessionStatus.TIMEOUT);
            count++;
        }
        return count;
    }

    /**
     * 查询指定用户/课程下最近的激活会话。
     */
    public Optional<StudySession> findActiveSession(Long userId, Long courseId, Long resourceId) {
        return Optional.ofNullable(studySessionMapper.selectOne(new LambdaQueryWrapper<StudySession>()
            .eq(StudySession::getUserId, userId)
            .eq(courseId != null, StudySession::getCourseId, courseId)
            .eq(resourceId != null, StudySession::getResourceId, resourceId)
            .eq(StudySession::getStatus, StudySessionStatus.ACTIVE)
            .orderByDesc(StudySession::getStartAt)
            .last("LIMIT 1")));
    }

    /**
     * 汇总近 N 日学习时长（秒）。
     */
    public List<DailyDuration> summarizeDailyDuration(Long userId, LocalDateTime start) {
        return studySessionMapper.sumDailyDurationForUser(userId, start);
    }

    public long totalDurationSeconds(Long userId) {
        Long sum = studySessionMapper.sumTotalDurationForUser(userId);
        return sum == null ? 0L : Math.max(sum, 0L);
    }

    private StudySession getSessionForUser(Long sessionId, Long userId) {
        lockUser(userId);
        StudySession session = studySessionMapper.lockSession(required(sessionId, "会话ID不能为空"), userId);
        if (session == null) {
            throw new BizException(404, "学习会话不存在或无权访问");
        }
        if (!userId.equals(session.getUserId())) {
            throw new BizException(403, "无权操作该学习会话");
        }
        return session;
    }

    private void lockUser(Long userId) {
        required(userId, "用户ID不能为空");
        if (studySessionMapper.lockStudyUser(userId) == null) throw new BizException(404, "用户不存在");
    }

    private record Context(Long courseId, Long sectionId) {}

    private Context validateContext(Long userId, Long courseId, Long sectionId, Long resourceId) {
        if (resourceId != null) {
            Resource resource = resourceMapper.selectById(resourceId);
            if (resource == null) throw new BizException(404, "资源不存在");
            if (resource.getCourseId() == null) throw new BizException(400, "资源未关联课程");
            if (courseId != null && !Objects.equals(courseId, resource.getCourseId())) {
                throw new BizException(400, "资源不属于该课程");
            }
            if (sectionId != null && !Objects.equals(sectionId, resource.getSectionId())) {
                throw new BizException(400, "资源不属于该章节");
            }
            courseId = resource.getCourseId();
            sectionId = resource.getSectionId();
        }
        if (sectionId != null) {
            Section section = sectionMapper.selectById(sectionId);
            if (section == null) throw new BizException(404, "章节不存在");
            if (courseId != null && !Objects.equals(courseId, section.getCourseId())) {
                throw new BizException(400, "章节不属于该课程");
            }
            courseId = section.getCourseId();
        }
        required(courseId, "学习会话必须关联课程、章节或资源");
        Course course = courseMapper.selectById(courseId);
        if (course == null || !Integer.valueOf(1).equals(course.getStatus())) {
            throw new BizException(404, "课程不存在或未发布");
        }
        Long count = enrollMapper.selectCount(new LambdaQueryWrapper<Enroll>()
            .eq(Enroll::getUserId, userId).eq(Enroll::getCourseId, courseId));
        if (count == null || count == 0) throw new BizException(403, "请先加入课程后再学习");
        return new Context(courseId, sectionId);
    }

    private boolean isTerminal(StudySessionStatus status) {
        return status == StudySessionStatus.COMPLETED || status == StudySessionStatus.TIMEOUT
            || status == StudySessionStatus.CANCELLED;
    }

    private int recordedSeconds(StudySession session) {
        return Math.max(0, Math.min(MAX_DURATION_SECONDS,
            session.getDurationSeconds() == null ? 0 : session.getDurationSeconds()));
    }

    private LocalDateTime later(LocalDateTime previous, LocalDateTime current) {
        return previous != null && previous.isAfter(current) ? previous : current;
    }

    private boolean advanceActiveTime(StudySession session, LocalDateTime now) {
        LocalDateTime previous = session.getEndAt() != null ? session.getEndAt() : session.getStartAt();
        if (previous == null || now == null) throw new BizException(400, "学习会话时间缺失");
        int seconds = computeDurationSeconds(previous, now);
        // A disconnected client cannot claim the gap on its next request.
        if (seconds > MAX_HEARTBEAT_GAP_SECONDS) {
            session.setEndAt(previous);
            return false;
        }
        int increment = Math.min(seconds, MAX_DURATION_SECONDS - recordedSeconds(session));
        recordDailySeconds(session.getId(), previous, increment);
        session.setDurationSeconds(recordedSeconds(session) + increment);
        // Preserve sub-second remainder and never move backwards on clock correction.
        session.setEndAt(previous.plusSeconds(increment));
        return recordedSeconds(session) < MAX_DURATION_SECONDS;
    }

    private void recordDailySeconds(Long sessionId, LocalDateTime start, int seconds) {
        LocalDateTime cursor = start;
        int remaining = seconds;
        while (remaining > 0) {
            LocalDateTime midnight = cursor.toLocalDate().plusDays(1).atStartOfDay();
            // Each credited whole second belongs to the date on which it starts.
            // Round this boundary up so a fractional second cannot stall the loop.
            long untilMidnight = ChronoUnit.SECONDS.between(cursor, midnight)
                + (cursor.getNano() > 0 ? 1 : 0);
            int dailySeconds = (int) Math.min(remaining, untilMidnight);
            if (studySessionMapper.incrementDailySeconds(sessionId, cursor.toLocalDate(), dailySeconds) == 0) {
                studySessionMapper.insertDailySeconds(sessionId, cursor.toLocalDate(), dailySeconds);
            }
            remaining -= dailySeconds;
            cursor = cursor.plusSeconds(dailySeconds);
        }
    }

    private void closeActiveSessions(Long userId, LocalDateTime endedAt) {
        if (userId == null) {
            return;
        }
        List<StudySession> activeSessions = studySessionMapper.selectList(new LambdaQueryWrapper<StudySession>()
            .eq(StudySession::getUserId, userId)
            .in(StudySession::getStatus, StudySessionStatus.ACTIVE, StudySessionStatus.PAUSED));
        for (StudySession active : activeSessions) {
            finalizeSession(active, endedAt, StudySessionStatus.TIMEOUT);
        }
    }

    /**
     * 统一收尾：只累计可信活动间隔，终态不再重复更新或触发画像、掌握度事件。
     */
    private StudySession finalizeSession(StudySession session, LocalDateTime endAt, StudySessionStatus status) {
        if (isTerminal(session.getStatus())) return session;
        if (session.getStatus() == StudySessionStatus.ACTIVE
            && !advanceActiveTime(session, endAt) && status != StudySessionStatus.CANCELLED) {
            status = StudySessionStatus.TIMEOUT;
        }
        session.setDurationSeconds(recordedSeconds(session));
        session.setStatus(status);
        studySessionMapper.updateById(session);
        if (status != StudySessionStatus.CANCELLED) recordKnowledgeMastery(session);
        publishUserRefresh(session.getUserId());
        triggerAchievements(session.getUserId());
        return session;
    }

    private void recordKnowledgeMastery(StudySession session) {
        KnowledgeMasteryService svc = knowledgeMasteryServiceProvider.getIfAvailable();
        if (svc == null || session == null) {
            return;
        }
        try {
            svc.recordStudySession(session);
        } catch (Exception ex) {
            log.warn("[StudySession] record knowledge mastery failed user={} session={} err={}",
                session.getUserId(), session.getId(), ex.getMessage());
        }
    }

    private void triggerAchievements(Long userId) {
        AchievementService svc = achievementServiceProvider.getIfAvailable();
        if (svc == null || userId == null) return;
        try {
            long totalSeconds = totalDurationSeconds(userId);
            int totalMinutes = (int) (totalSeconds / 60);
            svc.triggerStudyMinutes(userId, totalMinutes);

            LocalDateTime cutoff = java.time.LocalDate.now(clock).minusDays(60).atStartOfDay();
            List<DailyDuration> recent = studySessionMapper.sumDailyDurationForUser(userId, cutoff);
            int streakDays = computeStreakDays(recent);
            svc.triggerStreakDays(userId, streakDays);
        } catch (Exception ex) {
            log.warn("[StudySession] trigger achievements failed user={} err={}", userId, ex.getMessage());
        }
    }

    private int computeStreakDays(List<DailyDuration> sessions) {
        if (sessions == null || sessions.isEmpty()) return 0;
        java.util.TreeSet<java.time.LocalDate> dates = new java.util.TreeSet<>();
        for (DailyDuration day : sessions) {
            if (day.getStatDate() != null && day.getTotalSeconds() != null && day.getTotalSeconds() > 0) {
                dates.add(day.getStatDate());
            }
        }
        if (dates.isEmpty()) return 0;
        java.time.LocalDate today = java.time.LocalDate.now(clock);
        int streak = 0;
        java.time.LocalDate cursor = today;
        while (dates.contains(cursor)) {
            streak++;
            cursor = cursor.minusDays(1);
        }
        if (streak == 0 && dates.contains(today.minusDays(1))) {
            // 昨天学过算在内
            cursor = today.minusDays(1);
            while (dates.contains(cursor)) {
                streak++;
                cursor = cursor.minusDays(1);
            }
        }
        return streak;
    }

    /**
     * 计算会话秒数，并对异常时间（空值、负值、超过 Integer 上限）做保护，保证聚合口径一致。
     */
    private int computeDurationSeconds(LocalDateTime start, LocalDateTime end) {
        if (start == null || end == null) {
            return 0;
        }
        long seconds = ChronoUnit.SECONDS.between(start, end);
        return (int) Math.max(0, Math.min(seconds, Integer.MAX_VALUE));
    }

    private static <T> T required(T value, String message) {
        if (value == null) {
            throw new BizException(400, message);
        }
        return value;
    }

    private void publishUserRefresh(Long userId) {
        if (eventPublisher != null && userId != null) {
            eventPublisher.publishEvent(new UserProfileRefreshEvent(userId));
        }
    }
}
