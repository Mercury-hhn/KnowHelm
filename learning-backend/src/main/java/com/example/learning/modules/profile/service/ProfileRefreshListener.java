package com.example.learning.modules.profile.service;

/**
 * 画像刷新监听器：在画像刷新完成后执行额外逻辑（如告警、缓存失效等）。
 */
public interface ProfileRefreshListener {

    /**
     * 学生画像刷新完成后回调。
     *
     * @param userId 学生 ID
     */
    default void onUserProfileRefreshed(Long userId) {
        // 默认空实现，子类按需覆盖
    }

    /**
     * 教师画像刷新完成后回调。
     *
     * @param teacherId 教师 ID
     */
    default void onTeacherProfileRefreshed(Long teacherId) {
        // 默认空实现，子类按需覆盖
    }
}
