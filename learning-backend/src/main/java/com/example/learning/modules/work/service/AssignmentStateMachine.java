package com.example.learning.modules.work.service;

import com.example.learning.common.statemachine.StateMachine;

/**
 * 作业状态机
 * HIGH-003 FIX: 作业状态转换规则
 */
public class AssignmentStateMachine {

    public static final String DRAFT = "DRAFT";           // 草稿
    public static final String PUBLISHED = "PUBLISHED";   // 已发布
    public static final String CLOSED = "CLOSED";         // 已关闭
    public static final String DELETED = "DELETED";       // 已删除

    private static final StateMachine<String> STATE_MACHINE = StateMachine.<String>builder("作业")
        // 草稿 -> 已发布、已删除
        .allow(DRAFT, PUBLISHED, DELETED)
        // 已发布 -> 已关闭、已删除
        .allow(PUBLISHED, CLOSED, DELETED)
        // 已关闭 -> 已发布（重新开放）
        .allow(CLOSED, PUBLISHED)
        // 已删除状态不能转换
        .build();

    /**
     * 验证状态转换
     */
    public static void validateTransition(String from, String to) {
        STATE_MACHINE.validateTransition(from, to);
    }

    /**
     * 检查是否可以转换
     */
    public static boolean canTransition(String from, String to) {
        return STATE_MACHINE.canTransition(from, to);
    }
}
