package com.poi.auth;

import com.poi.entity.FileVaultToken;
import lombok.Data;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 文件库 token 运行时缓存（无 Redis，用于快速校验；与 DB 双写）
 */
@Component
public class FileVaultTokenRuntimeCache {

    private final ConcurrentHashMap<String, CachedToken> byToken = new ConcurrentHashMap<>();

    public void warmUp(Collection<FileVaultToken> tokens) {
        byToken.clear();
        if (tokens == null) {
            return;
        }
        for (FileVaultToken t : tokens) {
            if (t == null || t.getToken() == null) {
                continue;
            }
            if (!"active".equalsIgnoreCase(String.valueOf(t.getStatus()))) {
                continue;
            }
            putFromEntity(t);
        }
    }

    public void putFromEntity(FileVaultToken token) {
        CachedToken c = new CachedToken();
        c.setTokenId(token.getId());
        c.setToken(token.getToken());
        c.setUserId(token.getUserId());
        c.setUsername(token.getUsername());
        c.setLoginAt(token.getLoginAt() != null ? token.getLoginAt() : token.getCreatedAt());
        c.setLastUsedAt(token.getLastUsedAt() != null ? token.getLastUsedAt() : LocalDateTime.now());
        c.setUseCount(token.getUseCount() == null ? 0 : token.getUseCount());
        c.setAlignDigest(token.getAlignDigest());
        c.setAlignedAt(token.getAlignedAt());
        byToken.put(token.getToken(), c);
    }

    public CachedToken get(String token) {
        if (token == null) {
            return null;
        }
        return byToken.get(token.trim());
    }

    public CachedToken touch(String token) {
        CachedToken c = get(token);
        if (c == null) {
            return null;
        }
        c.setLastUsedAt(LocalDateTime.now());
        c.setUseCount(c.getUseCount() + 1);
        return c;
    }

    public void remove(String token) {
        if (token != null) {
            byToken.remove(token.trim());
        }
    }

    public int size() {
        return byToken.size();
    }

    @Data
    public static class CachedToken {
        private Long tokenId;
        private String token;
        private Long userId;
        private String username;
        private LocalDateTime loginAt;
        private LocalDateTime lastUsedAt;
        private int useCount;
        private String alignDigest;
        private LocalDateTime alignedAt;
    }
}
