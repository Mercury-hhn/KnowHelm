package com.example.learning.modules.achievement.controller;

import com.example.learning.common.model.ApiResponse;
import com.example.learning.modules.achievement.entity.Achievement;
import com.example.learning.modules.achievement.model.AchievementCheckRequest;
import com.example.learning.modules.achievement.model.UserAchievementsView;
import com.example.learning.modules.achievement.service.AchievementService;
import com.example.learning.common.util.SecurityUtils;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 成就控制器
 */
@RestController
@RequestMapping("/api/achievements")
public class AchievementController {

    private final AchievementService achievementService;

    public AchievementController(AchievementService achievementService) {
        this.achievementService = achievementService;
    }


    /**
     * 获取所有成就定义
     */
    @GetMapping("/all")
    public ApiResponse<List<Achievement>> getAllAchievements() {
        return ApiResponse.ok(achievementService.getAllAchievements());
    }

    /**
     * 获取用户成就（带进度）
     */
    @GetMapping
    public ApiResponse<UserAchievementsView> getUserAchievements(Authentication authentication) {
        return ApiResponse.ok(achievementService.getUserAchievements(SecurityUtils.currentUserId(authentication)));
    }

    /**
     * 手动触发成就检查（P0-06: 仅依据服务端真实业务数据核算，完全忽略客户端自报数值）
     */
    @PostMapping("/check")
    public ApiResponse<List<Achievement>> checkAchievements(
            @RequestBody(required = false) AchievementCheckRequest request,
            Authentication authentication) {
        String category = request != null ? request.category() : null;
        List<Achievement> unlocked = achievementService.checkAndUnlockFromServerFacts(
            SecurityUtils.currentUserId(authentication), category
        );
        return ApiResponse.ok(unlocked);
    }

    /**
     * 管理员创建/更新成就
     */
    @PreAuthorize("hasAuthority('ADMIN')")
    @PostMapping("/admin")
    public ApiResponse<Achievement> createAchievement(@RequestBody Achievement achievement) {
        return ApiResponse.ok(achievementService.saveAchievement(achievement));
    }

    @PreAuthorize("hasAuthority('ADMIN')")
    @PutMapping("/admin/{id}")
    public ApiResponse<Achievement> updateAchievement(@PathVariable Long id, @RequestBody Achievement achievement) {
        achievement.setId(id);
        return ApiResponse.ok(achievementService.saveAchievement(achievement));
    }

    @PreAuthorize("hasAuthority('ADMIN')")
    @DeleteMapping("/admin/{id}")
    public ApiResponse<Void> deleteAchievement(@PathVariable Long id) {
        achievementService.deleteAchievement(id);
        return ApiResponse.ok(null);
    }
}

