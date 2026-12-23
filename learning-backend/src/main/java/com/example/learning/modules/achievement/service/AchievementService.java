package com.example.learning.modules.achievement.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.modules.achievement.entity.Achievement;
import com.example.learning.modules.achievement.entity.UserAchievement;
import com.example.learning.modules.achievement.mapper.AchievementMapper;
import com.example.learning.modules.achievement.mapper.UserAchievementMapper;
import com.example.learning.modules.achievement.model.AchievementProgressView;
import com.example.learning.modules.achievement.model.UserAchievementsView;
import com.example.learning.modules.notification.NotificationMessage;
import com.example.learning.modules.notification.NotificationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 成就服务
 */
@Slf4j
@Service
public class AchievementService {

    private final AchievementMapper achievementMapper;
    private final UserAchievementMapper userAchievementMapper;
    private final ObjectProvider<NotificationService> notificationServiceProvider;

    @Autowired(required = false)
    private JdbcTemplate jdbcTemplate;

    public AchievementService(AchievementMapper achievementMapper,
                               UserAchievementMapper userAchievementMapper,
                               ObjectProvider<NotificationService> notificationServiceProvider) {
        this.achievementMapper = achievementMapper;
        this.userAchievementMapper = userAchievementMapper;
        this.notificationServiceProvider = notificationServiceProvider;
    }

    /**
     * 获取所有成就定义
     */
    public List<Achievement> getAllAchievements() {
        return achievementMapper.selectList(null);
    }

    /**
     * 获取用户成就列表（带进度）
     */
    public UserAchievementsView getUserAchievements(Long userId) {
        List<Achievement> allAchievements = achievementMapper.selectList(null);
        if (allAchievements == null || allAchievements.isEmpty()) {
            return new UserAchievementsView(List.of(), 0, 0, 0);
        }

        List<UserAchievement> userAchievements = userAchievementMapper.selectList(
            new LambdaQueryWrapper<UserAchievement>().eq(UserAchievement::getUserId, userId)
        );

        Map<Long, UserAchievement> userMap = new HashMap<>();
        for (UserAchievement ua : userAchievements) {
            userMap.put(ua.getAchievementId(), ua);
        }

        List<AchievementProgressView> achievements = new ArrayList<>(allAchievements.size());
        int totalPoints = 0;
        int unlockedCount = 0;

        for (Achievement a : allAchievements) {
            UserAchievement ua = userMap.get(a.getId());
            int progress = ua != null && ua.getProgress() != null ? ua.getProgress() : 0;
            boolean unlocked = ua != null && Boolean.TRUE.equals(ua.getUnlocked());
            LocalDateTime unlockedAt = ua != null ? ua.getUnlockedAt() : null;

            int points = a.getPoints() != null ? a.getPoints() : 0;
            int threshold = a.getThreshold() != null ? a.getThreshold() : 0;
            if (unlocked) {
                totalPoints += points;
                unlockedCount++;
            }

            achievements.add(new AchievementProgressView(
                a.getId(),
                a.getCode(),
                a.getName(),
                a.getDescription(),
                a.getIcon(),
                a.getCategory(),
                a.getRarity(),
                points,
                threshold,
                progress,
                unlocked,
                unlockedAt
            ));
        }

        return new UserAchievementsView(achievements, totalPoints, unlockedCount, allAchievements.size());
    }

    /**
     * 更新成就进度
     */
    @Transactional
    public UserAchievement updateProgress(Long userId, String achievementCode, int progressDelta) {
        Achievement achievement = achievementMapper.selectOne(
            new LambdaQueryWrapper<Achievement>().eq(Achievement::getCode, achievementCode)
        );
        if (achievement == null) return null;

        UserAchievement ua = userAchievementMapper.selectOne(
            new LambdaQueryWrapper<UserAchievement>()
                .eq(UserAchievement::getUserId, userId)
                .eq(UserAchievement::getAchievementId, achievement.getId())
        );

        boolean newlyUnlocked = false;
        if (ua == null) {
            ua = new UserAchievement();
            ua.setUserId(userId);
            ua.setAchievementId(achievement.getId());
            ua.setProgress(progressDelta);
            ua.setUnlocked(progressDelta >= achievement.getThreshold());
            if (ua.getUnlocked()) {
                ua.setUnlockedAt(LocalDateTime.now());
                newlyUnlocked = true;
            }
            userAchievementMapper.insert(ua);
        } else if (!Boolean.TRUE.equals(ua.getUnlocked())) {
            ua.setProgress(ua.getProgress() + progressDelta);
            if (ua.getProgress() >= achievement.getThreshold()) {
                ua.setUnlocked(true);
                ua.setUnlockedAt(LocalDateTime.now());
                newlyUnlocked = true;
            }
            userAchievementMapper.updateById(ua);
        }

        if (newlyUnlocked) {
            pushUnlockNotification(userId, achievement);
        }
        return ua;
    }

    /**
     * P0-06: 基于服务端真实业务表聚合计算用户指标并检查解锁，绝不信任客户端传值。
     */
    @Transactional
    public List<Achievement> checkAndUnlockFromServerFacts(Long userId, String category) {
        if (category == null || category.isBlank()) {
            List<Achievement> unlockedAll = new ArrayList<>();
            for (String cat : List.of("learning", "streak", "course", "social")) {
                unlockedAll.addAll(checkAndUnlock(userId, cat, resolveAuthoritativeValue(userId, cat)));
            }
            return unlockedAll;
        }
        String normalized = category.trim().toLowerCase(Locale.ROOT);
        int actualValue = resolveAuthoritativeValue(userId, normalized);
        return checkAndUnlock(userId, normalized, actualValue);
    }

    private int resolveAuthoritativeValue(Long userId, String category) {
        if (jdbcTemplate == null || userId == null || category == null) {
            return 0;
        }
        try {
            return switch (category) {
                case "learning" -> {
                    Long seconds = jdbcTemplate.queryForObject(
                        "SELECT COALESCE(SUM(duration_seconds), 0) FROM study_session WHERE user_id = ?",
                        Long.class, userId);
                    yield seconds == null || seconds <= 0 ? 0 : (int) Math.min(Integer.MAX_VALUE, seconds / 60);
                }
                case "streak" -> computeStreakDays(userId);
                case "course" -> {
                    Long completedCourses = queryCountSafe(
                        "SELECT COUNT(DISTINCT course_id) FROM progress WHERE user_id = ? AND progress >= 100", userId);
                    Long submissions = queryCountSafe(
                        "SELECT COUNT(*) FROM submission WHERE user_id = ?", userId);
                    yield (int) Math.min(Integer.MAX_VALUE, Math.max(completedCourses, submissions));
                }
                case "social" -> {
                    Long comments = queryCountSafe(
                        "SELECT COUNT(*) FROM course_comment WHERE user_id = ?", userId);
                    yield (int) Math.min(Integer.MAX_VALUE, comments);
                }
                default -> 0;
            };
        } catch (DataAccessException ex) {
            log.warn("[ACHIEVEMENT] Failed to aggregate authoritative value user={} category={} err={}",
                userId, category, ex.getMessage());
            return 0;
        }
    }

    private long queryCountSafe(String sql, Long userId) {
        try {
            Long count = jdbcTemplate.queryForObject(sql, Long.class, userId);
            return count == null ? 0L : Math.max(0L, count);
        } catch (DataAccessException ex) {
            return 0L;
        }
    }

    private int computeStreakDays(Long userId) {
        try {
            List<LocalDate> studyDays = jdbcTemplate.query(
                "SELECT DISTINCT CAST(started_at AS DATE) AS d FROM study_session WHERE user_id = ? AND duration_seconds > 0 ORDER BY d DESC",
                (rs, rowNum) -> rs.getObject("d", LocalDate.class),
                userId
            );
            if (studyDays.isEmpty()) {
                return 0;
            }
            LocalDate expected = LocalDate.now();
            if (!studyDays.get(0).equals(expected)) {
                if (!studyDays.get(0).equals(expected.minusDays(1))) {
                    return 0;
                }
                expected = expected.minusDays(1);
            }
            int streak = 0;
            for (LocalDate day : studyDays) {
                if (day.equals(expected)) {
                    streak++;
                    expected = expected.minusDays(1);
                } else {
                    break;
                }
            }
            return streak;
        } catch (DataAccessException ex) {
            return 0;
        }
    }

    /**
     * 检查并解锁成就（按类别+当前累计值）
     */
    @Transactional
    public List<Achievement> checkAndUnlock(Long userId, String category, int value) {
        List<Achievement> unlocked = new ArrayList<>();

        List<Achievement> categoryAchievements = achievementMapper.selectList(
            new LambdaQueryWrapper<Achievement>().eq(Achievement::getCategory, category)
        );

        List<Long> achievementIds = categoryAchievements.stream()
            .map(Achievement::getId)
            .toList();
        Map<Long, UserAchievement> userAchievementMap = achievementIds.isEmpty()
            ? Map.of()
            : userAchievementMapper.selectList(
                new LambdaQueryWrapper<UserAchievement>()
                    .eq(UserAchievement::getUserId, userId)
                    .in(UserAchievement::getAchievementId, achievementIds)
              ).stream().collect(Collectors.toMap(UserAchievement::getAchievementId, ua -> ua));

        for (Achievement achievement : categoryAchievements) {
            if (value >= achievement.getThreshold()) {
                UserAchievement ua = userAchievementMap.get(achievement.getId());

                if (ua == null) {
                    ua = new UserAchievement();
                    ua.setUserId(userId);
                    ua.setAchievementId(achievement.getId());
                    ua.setProgress(value);
                    ua.setUnlocked(true);
                    ua.setUnlockedAt(LocalDateTime.now());
                    userAchievementMapper.insert(ua);
                    unlocked.add(achievement);
                } else if (!Boolean.TRUE.equals(ua.getUnlocked())) {
                    ua.setProgress(value);
                    ua.setUnlocked(true);
                    ua.setUnlockedAt(LocalDateTime.now());
                    userAchievementMapper.updateById(ua);
                    unlocked.add(achievement);
                }
            }
        }

        for (Achievement a : unlocked) {
            pushUnlockNotification(userId, a);
        }
        return unlocked;
    }

    /**
     * 异步触发钩子：学习时长（分钟）
     */
    @Async
    public void triggerStudyMinutes(Long userId, int totalMinutes) {
        try {
            checkAndUnlock(userId, "learning", totalMinutes);
        } catch (Exception ex) {
            log.warn("[ACHIEVEMENT] triggerStudyMinutes failed user={} err={}", userId, ex.getMessage());
        }
    }

    /**
     * 异步触发钩子：连续学习天数
     */
    @Async
    public void triggerStreakDays(Long userId, int streakDays) {
        try {
            checkAndUnlock(userId, "streak", streakDays);
        } catch (Exception ex) {
            log.warn("[ACHIEVEMENT] triggerStreakDays failed user={} err={}", userId, ex.getMessage());
        }
    }

    /**
     * 异步触发钩子：已完成课程数
     */
    @Async
    public void triggerCoursesCompleted(Long userId, int completedCount) {
        try {
            checkAndUnlock(userId, "course", completedCount);
        } catch (Exception ex) {
            log.warn("[ACHIEVEMENT] triggerCoursesCompleted failed user={} err={}", userId, ex.getMessage());
        }
    }

    /**
     * 异步触发钩子：社交类（评论/点赞）
     */
    @Async
    public void triggerSocialCount(Long userId, int count) {
        try {
            checkAndUnlock(userId, "social", count);
        } catch (Exception ex) {
            log.warn("[ACHIEVEMENT] triggerSocialCount failed user={} err={}", userId, ex.getMessage());
        }
    }

    /**
     * 管理员：创建或更新成就
     */
    @Transactional
    public Achievement saveAchievement(Achievement achievement) {
        if (achievement.getId() != null) {
            achievementMapper.updateById(achievement);
            return achievementMapper.selectById(achievement.getId());
        }
        achievementMapper.insert(achievement);
        return achievement;
    }

    /**
     * 管理员：删除成就
     */
    @Transactional
    public void deleteAchievement(Long id) {
        // P2-05: 同步清理 user_achievement 关联记录，避免产生孤儿成就进度
        userAchievementMapper.delete(
            new LambdaQueryWrapper<UserAchievement>().eq(UserAchievement::getAchievementId, id)
        );
        achievementMapper.deleteById(id);
    }

    private void pushUnlockNotification(Long userId, Achievement achievement) {
        NotificationService svc = notificationServiceProvider.getIfAvailable();
        if (svc == null || achievement == null) return;
        try {
            NotificationMessage msg = new NotificationMessage();
            msg.setType("ACHIEVEMENT");
            msg.setTitle("🏆 解锁新成就");
            msg.setContent(String.format("恭喜获得「%s」- %s", achievement.getName(),
                achievement.getDescription() == null ? "" : achievement.getDescription()));
            msg.setLink("/achievements");
            msg.setImportance(1);
            svc.pushToUser(userId, msg);
        } catch (Exception ex) {
            log.warn("[ACHIEVEMENT] push notification failed user={} err={}", userId, ex.getMessage());
        }
    }
}
