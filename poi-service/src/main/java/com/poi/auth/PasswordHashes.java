package com.poi.auth;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.util.StringUtils;

import java.util.Objects;

/** 文件库密码哈希与校验。 */
public final class PasswordHashes {

    private static final BCryptPasswordEncoder ENCODER = new BCryptPasswordEncoder();

    private PasswordHashes() {
    }

    public static boolean isBcrypt(String stored) {
        if (!StringUtils.hasText(stored)) {
            return false;
        }
        String s = stored.trim();
        return s.startsWith("$2a$") || s.startsWith("$2b$") || s.startsWith("$2y$");
    }

    public static String hash(String raw) {
        return ENCODER.encode(String.valueOf(raw));
    }

    public static boolean matches(String raw, String stored) {
        if (!StringUtils.hasText(stored)) {
            return false;
        }
        if (isBcrypt(stored)) {
            return ENCODER.matches(String.valueOf(raw), stored.trim());
        }
        return Objects.equals(raw, stored);
    }
}
