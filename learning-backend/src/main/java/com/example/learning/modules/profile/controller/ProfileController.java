package com.example.learning.modules.profile.controller;

import com.example.learning.common.model.ApiResponse;
import com.example.learning.modules.profile.entity.TeacherProfile;
import com.example.learning.modules.profile.entity.UserProfile;
import com.example.learning.modules.profile.model.TeacherAlertSettings;
import com.example.learning.modules.profile.service.ProfileService;
import com.example.learning.common.util.SecurityUtils;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户与教师画像接口。
 */
@RestController
@RequestMapping("/api/profile")
public class ProfileController {

    private final ProfileService profileService;

    public ProfileController(ProfileService profileService) {
        this.profileService = profileService;
    }

    @GetMapping("/me")
    public ApiResponse<UserProfile> currentUserProfile(Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        return ApiResponse.ok(profileService.getOrCreateUserProfile(userId));
    }

    @GetMapping("/teacher")
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    public ApiResponse<TeacherProfile> currentTeacherProfile(Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        return ApiResponse.ok(profileService.getOrCreateTeacherProfile(userId));
    }

    @GetMapping("/teacher/{userId}")
    @PreAuthorize("hasAuthority('ADMIN')")
    public ApiResponse<TeacherProfileSummary> teacherProfile(@PathVariable Long userId) {
        TeacherProfile profile = profileService.findTeacherProfile(userId);
        return ApiResponse.ok(profile == null ? null : new TeacherProfileSummary(
            profile.getUserId(), profile.getTotalClasses(), profile.getTotalLearners(),
            profile.getActiveClassrooms30d(), profile.getAiReviewSessions(),
            profile.getTeachingStyle(), profile.getFocusTags(), profile.getHighlights()));
    }

    @GetMapping("/teacher/alerts")
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    public ApiResponse<TeacherAlertSettings> currentTeacherAlerts(Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        return ApiResponse.ok(profileService.getTeacherAlertSettings(userId));
    }

    @PostMapping("/teacher/alerts")
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    public ApiResponse<TeacherAlertSettings> updateTeacherAlerts(@Valid @RequestBody TeacherAlertSettings settings,
                                                                 Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        return ApiResponse.ok(profileService.updateTeacherAlertSettings(userId, settings));
    }

    @PostMapping("/me/refresh")
    public ApiResponse<Void> refreshCurrentUser(Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        profileService.refreshUserProfileSnapshot(userId);
        return ApiResponse.ok(null);
    }

    @PostMapping("/teacher/refresh")
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    public ApiResponse<Void> refreshCurrentTeacher(Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        profileService.refreshTeacherProfileSnapshot(userId);
        return ApiResponse.ok(null);
    }

    /** Admin lookup exposes only the fields used by the profile management page. */
    public record TeacherProfileSummary(Long userId, Integer totalClasses, Integer totalLearners,
                                        Integer activeClassrooms30d, Integer aiReviewSessions,
                                        String teachingStyle, String focusTags, String highlights) {
    }
}
