package com.example.learning.modules.profile.service;
import lombok.Data;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.mapper.UserMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.function.Consumer;

/**
 * 画像批量刷新任务：每日定时扫描用户与教师账号，触发画像刷新。
 */
@Slf4j
@Data
@Component
public class ProfileRefreshJob {

    private final UserMapper userMapper;
    private final ProfileRefreshManager refreshManager;
    private final int batchSize;

    public ProfileRefreshJob(UserMapper userMapper,
                             ProfileRefreshManager refreshManager,
                             @Value("${profile.refresh.batch-size:200}") int batchSize) {
        this.userMapper = userMapper;
        this.refreshManager = refreshManager;
        this.batchSize = Math.max(50, batchSize);
    }

    /**
     * 默认每日凌晨 3 点执行一次全量刷新任务。
     */
    @Scheduled(cron = "${profile.refresh.full-cron:0 0 3 * * ?}")
    public void refreshAllProfiles() {
        log.info("[ProfileRefreshJob] start daily refresh");
        long userCount = scanByRole("STUDENT", refreshManager::scheduleUserRefresh);
        long teacherCount = scanByRole("TEACHER", refreshManager::scheduleTeacherRefresh)
            + scanByRole("ADMIN", refreshManager::scheduleTeacherRefresh);
        log.info("[ProfileRefreshJob] scheduled refresh | students={} | teachers={}", userCount, teacherCount);
    }

    private long scanByRole(String role, Consumer<Long> scheduler) {
        long total = 0;
        long pageNum = 1;
        while (true) {
            Page<User> page = userMapper.selectPage(
                Page.of(pageNum, batchSize, false),
                new LambdaQueryWrapper<User>()
                    .select(User::getId)
                    .eq(User::getRole, role)
            );
            if (page.getRecords().isEmpty()) {
                break;
            }
            page.getRecords().forEach(user -> {
                if (user.getId() != null) {
                    scheduler.accept(user.getId());
                }
            });
            total += page.getRecords().size();
            if (page.getRecords().size() < batchSize) {
                break;
            }
            pageNum++;
        }
        return total;
    }
}
