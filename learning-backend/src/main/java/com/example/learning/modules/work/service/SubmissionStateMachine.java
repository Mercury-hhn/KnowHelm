package com.example.learning.modules.work.service;

import com.example.learning.common.statemachine.StateMachine;

/**
 * 作业提交状态机
 * HIGH-003 FIX: 提交状态转换规则
 */
public class SubmissionStateMachine {

    public static final String DRAFT = "DRAFT";           // 草稿
    public static final String SUBMITTED = "SUBMITTED";   // 已提交
    public static final String GRADING = "GRADING";       // 批改中
    public static final String GRADED = "GRADED";         // 已批改
    public static final String RETURNED = "RETURNED";     // 已退回

    private static final StateMachine<String> STATE_MACHINE = StateMachine.<String>builder("作业提交")
        // 草稿 -> 已提交
        .allow(DRAFT, SUBMITTED)
        // 已提交 -> 批改中、已退回
        .allow(SUBMITTED, GRADING, RETURNED)
        // 批改中 -> 已批改
        .allow(GRADING, GRADED)
        // 已退回 -> 已提交（重新提交）
        .allow(RETURNED, SUBMITTED)
        // 已批改状态是终态，不能再转换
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
