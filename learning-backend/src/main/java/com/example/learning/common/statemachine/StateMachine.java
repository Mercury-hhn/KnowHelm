package com.example.learning.common.statemachine;

import com.example.learning.common.exception.BizException;
import java.util.*;

/**
 * 状态机工具类
 * HIGH-003 FIX: 提供状态转换验证
 *
 * @param <S> 状态类型
 */
public class StateMachine<S> {

    private final Map<S, Set<S>> transitions;
    private final String entityName;

    private StateMachine(String entityName, Map<S, Set<S>> transitions) {
        this.entityName = entityName;
        this.transitions = transitions;
    }

    /**
     * 验证状态转换是否合法
     */
    public void validateTransition(S from, S to) {
        if (from == null || to == null) {
            throw new BizException(400, entityName + "状态不能为空");
        }

        if (from.equals(to)) {
            return; // 允许相同状态
        }

        Set<S> allowedStates = transitions.get(from);
        if (allowedStates == null || !allowedStates.contains(to)) {
            throw new BizException(400,
                String.format("%s状态不允许从 %s 转换到 %s", entityName, from, to));
        }
    }

    /**
     * 检查状态转换是否合法（不抛异常）
     */
    public boolean canTransition(S from, S to) {
        if (from == null || to == null) {
            return false;
        }

        if (from.equals(to)) {
            return true;
        }

        Set<S> allowedStates = transitions.get(from);
        return allowedStates != null && allowedStates.contains(to);
    }

    /**
     * 获取当前状态的所有可转换状态
     */
    public Set<S> getAllowedTransitions(S from) {
        return transitions.getOrDefault(from, Collections.emptySet());
    }

    /**
     * 构建器
     */
    public static <S> Builder<S> builder(String entityName) {
        return new Builder<>(entityName);
    }

    public static class Builder<S> {
        private final String entityName;
        private final Map<S, Set<S>> transitions = new HashMap<>();

        private Builder(String entityName) {
            this.entityName = entityName;
        }

        /**
         * 添加状态转换规则
         * @param from 起始状态
         * @param to 目标状态（可变参数）
         */
        @SafeVarargs
        public final Builder<S> allow(S from, S... to) {
            transitions.computeIfAbsent(from, k -> new HashSet<>())
                      .addAll(Arrays.asList(to));
            return this;
        }

        public StateMachine<S> build() {
            return new StateMachine<>(entityName, transitions);
        }
    }
}
