package com.pva.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

/**
 * ONLYOFFICE 文档访问签名。
 *
 * <p>为什么需要它：ONLYOFFICE Document Server 是独立容器，由**服务端**去拉取 xlsx、
 * 并在编辑结束后**回调**我们的接口保存。这两个请求都带不上用户的浏览器 Cookie/session，
 * 所以不能用 {@code PvaAuthInterceptor} 的登录校验。</p>
 *
 * <p>做法：后端在生成编辑器配置时签一个短 token（含 id + 查看人 + 到期时间），
 * 拼进 downloadUrl / callbackUrl 的查询串；DS 带回来时校验签名与过期时间。
 * 签名用 HMAC-SHA256，密钥来自配置，重启后仍然有效。</p>
 */
@Slf4j
@Service
public class OnlyOfficeTokenService {

    /** 签名密钥；未配置时退化为进程内随机（重启后旧 token 失效，仅影响正在编辑的会话） */
    @Value("${pva.onlyoffice.secret:}")
    private String configuredSecret;

    /** token 有效期（秒），默认 12 小时：足够一次编辑会话，又不至于长期有效 */
    @Value("${pva.onlyoffice.token-ttl-seconds:43200}")
    private long ttlSeconds;

    private volatile String runtimeSecret;

    private String secret() {
        if (StringUtils.hasText(configuredSecret)) {
            return configuredSecret.trim();
        }
        if (runtimeSecret == null) {
            synchronized (this) {
                if (runtimeSecret == null) {
                    byte[] rnd = new byte[32];
                    new java.security.SecureRandom().nextBytes(rnd);
                    runtimeSecret = Base64.getUrlEncoder().withoutPadding().encodeToString(rnd);
                    log.warn("未配置 pva.onlyoffice.secret，已生成临时签名密钥（重启后失效）");
                }
            }
        }
        return runtimeSecret;
    }

    /** 参与签名的载荷：存档 id | 查看人 | 到期毫秒。 */
    public String sign(String archiveId, String viewer, long expireAtMillis) {
        String payload = payload(archiveId, viewer, expireAtMillis);
        return payload + "." + hmac(payload);
    }

    /**
     * 校验 token 并返回查看人（失败返回 null）。
     *
     * @param token       URL 里的 t 参数
     * @param archiveId   期望的存档 id（防止一个 token 用到别的文件）
     */
    public String verify(String token, String archiveId) {
        if (!StringUtils.hasText(token)) {
            return null;
        }
        int dot = token.lastIndexOf('.');
        if (dot <= 0 || dot >= token.length() - 1) {
            return null;
        }
        String payload = token.substring(0, dot);
        String sig = token.substring(dot + 1);
        String expect = hmac(payload);
        // 定长比较，避免时序侧信道
        if (!MessageDigest.isEqual(
                expect.getBytes(StandardCharsets.UTF_8),
                sig.getBytes(StandardCharsets.UTF_8))) {
            return null;
        }
        String[] parts = payload.split("\\|", -1);
        if (parts.length != 3) {
            return null;
        }
        if (!parts[0].equals(archiveId)) {
            return null;
        }
        long expireAt;
        try {
            expireAt = Long.parseLong(parts[2]);
        } catch (NumberFormatException e) {
            return null;
        }
        if (System.currentTimeMillis() > expireAt) {
            log.info("ONLYOFFICE token 已过期 id={}", archiveId);
            return null;
        }
        return decode(parts[1]);
    }

    /** 当前时间 + TTL 的到期毫秒。 */
    public long nextExpiry() {
        long ttl = ttlSeconds <= 0 ? 43200L : ttlSeconds;
        return System.currentTimeMillis() + ttl * 1000L;
    }

    private static String payload(String archiveId, String viewer, long expireAtMillis) {
        return nz(archiveId) + "|" + encode(nz(viewer)) + "|" + expireAtMillis;
    }

    private String hmac(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] raw = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        } catch (Exception e) {
            throw new IllegalStateException("签名失败：" + e.getMessage(), e);
        }
    }

    /** base64url 编码，避免中文用户名破坏 URL / 分隔符 */
    private static String encode(String s) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(s.getBytes(StandardCharsets.UTF_8));
    }

    private static String decode(String s) {
        try {
            return new String(Base64.getUrlDecoder().decode(s), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}