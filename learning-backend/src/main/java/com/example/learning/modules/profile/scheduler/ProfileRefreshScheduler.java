package com.example.learning.modules.profile.scheduler;
import lombok.Data;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.modules.learn.entity.StudySession;
import com.example.learning.modules.learn.entity.StudySessionStatus;
import com.example.learning.modules.learn.mapper.StudySessionMapper;
import com.example.learning.modules.profile.service.ProfileService;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 画像定时刷新调度器
 * 每日凌晨自动刷新活跃用户的学习画像
 */
@Slf4j
@Component
@Data
@RequiredArgsConstructor
public class ProfileRefreshScheduler {

    private final ProfileService profileService;
    private final UserMapper userMapper;
    private final StudySessionMapper studySessionMapper;

    /**
     * 每日凌晨2点刷新活跃用户画像
     * 只刷新最近7天有学习活动的用户
     */
    @Scheduled(cron = "0 0 2 * * ?")
    public void refreshActiveUserProfiles() {
        log.info("[ProfileScheduler] Starting daily profile refresh...");
        
        try {
            LocalDateTime sevenDaysAgo = LocalDateTime.now().minusDays(7);
            
            // 获取最近7天有学习记录的用户
            List<StudySession> recentSessions = studySessionMapper.selectList(
                new LambdaQueryWrapper<StudySession>()
                    .ge(StudySession::getEndAt, sevenDaysAgo)
                    .ne(StudySession::getStatus, StudySessionStatus.CANCELLED)
                    .gt(StudySession::getDurationSeconds, 0)
                    .select(StudySession::getUserId)
            );
            
            Set<Long> activeUserIds = recentSessions.stream()
                .map(StudySession::getUserId)
                .filter(id -> id != null)
                .collect(Collectors.toSet());
            
            log.info("[ProfileScheduler] Found {} active users to refresh", activeUserIds.size());
            
            int successCount = 0;
            int failCount = 0;
            
            for (Long userId : activeUserIds) {
                try {
                    // 获取用户信息判断角色
                    User user = userMapper.selectById(userId);
                    if (user == null) continue;
                    
                    // 刷新学生画像
                    if ("STUDENT".equals(user.getRole())) {
                        profileService.refreshUserProfileSnapshot(userId);
                    }
                    // 刷新教师画像
                    else if ("TEACHER".equals(user.getRole())) {
                        profileService.refreshTeacherProfileSnapshot(userId);
                    }
                    
                    successCount++;
                } catch (Exception e) {
                    log.warn("[ProfileScheduler] Failed to refresh profile for user {}: {}", 
                            userId, e.getMessage());
                    failCount++;
                }
            }
            
            log.info("[ProfileScheduler] Daily profile refresh completed. Success: {}, Failed: {}", 
                    successCount, failCount);
            
        } catch (Exception e) {
            log.error("[ProfileScheduler] Profile refresh job failed: {}", e.getMessage(), e);
        }
    }

    /**
     * 每小时刷新在线用户画像（增量更新）
     */
    @Scheduled(cron = "0 30 * * * ?")
    public void refreshOnlineUserProfiles() {
        log.info("[ProfileScheduler] Starting hourly online user profile refresh...");
        
        try {
            LocalDateTime oneHourAgo = LocalDateTime.now().minusHours(1);
            
            // 获取最近1小时有学习记录的用户
            List<StudySession> recentSessions = studySessionMapper.selectList(
                new LambdaQueryWrapper<StudySession>()
                    .ge(StudySession::getEndAt, oneHourAgo)
                    .ne(StudySession::getStatus, StudySessionStatus.CANCELLED)
                    .gt(StudySession::getDurationSeconds, 0)
                    .select(StudySession::getUserId)
            );
            
            Set<Long> onlineUserIds = recentSessions.stream()
                .map(StudySession::getUserId)
                .filter(id -> id != null)
                .collect(Collectors.toSet());
            
            if (onlineUserIds.isEmpty()) {
                log.info("[ProfileScheduler] No online users to refresh");
                return;
            }
            
            log.info("[ProfileScheduler] Refreshing {} online user profiles", onlineUserIds.size());
            
            for (Long userId : onlineUserIds) {
                try {
                    profileService.refreshUserProfileSnapshot(userId);
                } catch (Exception e) {
                    log.warn("[ProfileScheduler] Failed to refresh online user {}: {}", 
                            userId, e.getMessage());
                }
            }
            
            log.info("[ProfileScheduler] Hourly refresh completed for {} users", onlineUserIds.size());
            
        } catch (Exception e) {
            log.error("[ProfileScheduler] Hourly refresh failed: {}", e.getMessage(), e);
        }
    }
}
