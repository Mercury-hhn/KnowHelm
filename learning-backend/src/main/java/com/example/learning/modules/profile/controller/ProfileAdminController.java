package com.example.learning.modules.profile.controller;

import com.example.learning.common.model.ApiResponse;
import com.example.learning.modules.profile.service.ProfileRefreshManager;
import com.example.learning.modules.profile.service.ProfileRefreshJob;
import jakarta.validation.constraints.NotNull;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 画像管理接口：提供手动触发刷新能力，便于运维调试。
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/profile")
@PreAuthorize("hasAuthority('ADMIN')")
public class ProfileAdminController {

    private final ProfileRefreshManager refreshManager;
    private final ProfileRefreshJob refreshJob;

    public ProfileAdminController(ProfileRefreshManager refreshManager,
                                  ProfileRefreshJob refreshJob) {
        this.refreshManager = refreshManager;
        this.refreshJob = refreshJob;
    }

    /**
     * 手动将指定用户/教师加入刷新队列。
     */
    @PostMapping("/refresh/schedule")
    public ApiResponse<Map<String, Object>> schedule(@RequestBody ProfileRefreshCommand command) {
        List<Long> userIds = command.getUserIds() != null ? command.getUserIds() : Collections.emptyList();
        List<Long> teacherIds = command.getTeacherIds() != null ? command.getTeacherIds() : Collections.emptyList();
        userIds.stream().filter(id -> id != null && id > 0).forEach(refreshManager::scheduleUserRefresh);
        teacherIds.stream().filter(id -> id != null && id > 0).forEach(refreshManager::scheduleTeacherRefresh);
        if (Boolean.TRUE.equals(command.getRefreshAll())) {
            refreshJob.refreshAllProfiles();
        }
        return ApiResponse.ok(Map.of(
            "scheduledUsers", userIds.size(),
            "scheduledTeachers", teacherIds.size(),
            "refreshAllTriggered", Boolean.TRUE.equals(command.getRefreshAll())
        ));
    }

    /**
     * 立即执行刷新队列中的任务。
     */
    @PostMapping("/refresh/flush")
    public ApiResponse<Void> flush() {
        refreshManager.flushPending();
        return ApiResponse.ok(null);
    }

    public static class ProfileRefreshCommand {
        private List<Long> userIds;
        private List<Long> teacherIds;
        private Boolean refreshAll;

        public List<Long> getUserIds() {
            return userIds;
        }

        public void setUserIds(List<Long> userIds) {
            this.userIds = userIds;
        }

        public List<Long> getTeacherIds() {
            return teacherIds;
        }

        public void setTeacherIds(List<Long> teacherIds) {
            this.teacherIds = teacherIds;
        }

        public Boolean getRefreshAll() {
            return refreshAll;
        }

        public void setRefreshAll(Boolean refreshAll) {
            this.refreshAll = refreshAll;
        }
    }
}
