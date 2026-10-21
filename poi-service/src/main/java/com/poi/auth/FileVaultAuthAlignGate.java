package com.poi.auth;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 权限或用户资料变更后，标记对应登录需要做一次会话对齐。
 * 进程内标记，重启后由库里的 align_digest 在下次对齐时兜底比较。
 */
@Component
public class FileVaultAuthAlignGate {

    private final AtomicLong globalEpoch = new AtomicLong(0);
    private final ConcurrentHashMap<String, Long> userEpoch = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> ackedGlobal = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> ackedUser = new ConcurrentHashMap<>();

    /** username 为空表示所有在线用户都要对齐一次 */
    public void markDirty(String username) {
        if (!StringUtils.hasText(username)) {
            globalEpoch.incrementAndGet();
            return;
        }
        userEpoch.merge(key(username), 1L, Long::sum);
    }

    public boolean isDirty(String username) {
        if (!StringUtils.hasText(username)) {
            return false;
        }
        String k = key(username);
        if (ackedGlobal.getOrDefault(k, 0L) < globalEpoch.get()) {
            return true;
        }
        return ackedUser.getOrDefault(k, 0L) < userEpoch.getOrDefault(k, 0L);
    }

    public void ack(String username) {
        if (!StringUtils.hasText(username)) {
            return;
        }
        String k = key(username);
        ackedGlobal.put(k, globalEpoch.get());
        ackedUser.put(k, userEpoch.getOrDefault(k, 0L));
    }

    private static String key(String username) {
        return username.trim().toLowerCase(Locale.ROOT);
    }
}
