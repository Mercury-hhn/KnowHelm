package com.example.learning.auth;

import com.example.learning.common.exception.BizException;

/**
 * 密码强度校验工具：≥8 位、包含字母和数字。
 */
public final class PasswordPolicy {

    private PasswordPolicy() {}

    public static void validate(String password) {
        if (password == null || password.length() < 8) {
            throw new BizException(400, "密码至少需要 8 位");
        }
        if (password.length() > 64) {
            throw new BizException(400, "密码不能超过 64 位");
        }
        boolean hasLetter = false;
        boolean hasDigit = false;
        for (int i = 0; i < password.length(); i++) {
            char c = password.charAt(i);
            if (Character.isLetter(c)) hasLetter = true;
            else if (Character.isDigit(c)) hasDigit = true;
            if (Character.isWhitespace(c)) {
                throw new BizException(400, "密码不能包含空白字符");
            }
        }
        if (!hasLetter || !hasDigit) {
            throw new BizException(400, "密码必须同时包含字母和数字");
        }
    }
}
