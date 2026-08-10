package com.poi.auth;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.concurrent.ConcurrentHashMap;

/**
 * 登录接口按 IP 限速：同一 IP 两次登录尝试间隔不少于 5 秒。
 */
@Component
public class FileVaultLoginRateLimiter {

    private static final long MIN_INTERVAL_MS = 5000L;

    private final ConcurrentHashMap<String, Long> lastAttemptByIp = new ConcurrentHashMap<>();

    public void checkAndRecord(String ip) {
        if (!StringUtils.hasText(ip)) {
            return;
        }
        String key = ip.trim();
        long now = System.currentTimeMillis();
        Long last = lastAttemptByIp.get(key);
        if (last != null && now - last < MIN_INTERVAL_MS) {
            throw new IllegalArgumentException("登录过于频繁：同一 IP 5 秒内只能尝试一次，请稍后再试");
        }
        lastAttemptByIp.put(key, now);
    }
}
