package com.poi.auth;

import org.springframework.util.StringUtils;

/** 登录密码复杂度校验。 */
public final class PasswordPolicy {

    private PasswordPolicy() {
    }

    public static void validateOrThrow(String raw) {
        String msg = validateMessage(raw);
        if (msg != null) {
            throw new IllegalArgumentException(msg);
        }
    }

    /** @return 不合法时返回中文原因；合法返回 null */
    public static String validateMessage(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "请填写密码";
        }
        String p = raw;
        if (p.length() < 8) {
            return "密码至少 8 位";
        }
        boolean upper = false;
        boolean lower = false;
        boolean digit = false;
        for (int i = 0; i < p.length(); i++) {
            char c = p.charAt(i);
            if (c >= 'A' && c <= 'Z') {
                upper = true;
            } else if (c >= 'a' && c <= 'z') {
                lower = true;
            } else if (c >= '0' && c <= '9') {
                digit = true;
            }
        }
        if (!upper || !lower || !digit) {
            return "密码须同时包含大写字母、小写字母和数字";
        }
        return null;
    }
}
