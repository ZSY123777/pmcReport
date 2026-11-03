package com.poi.feishu;

import com.alibaba.fastjson.JSONObject;
import com.poi.entity.FeishuOauthUser;
import com.poi.entity.FileVaultUser;
import com.poi.mapper.FeishuOauthUserMapper;
import com.poi.mapper.FileVaultUserMapper;
import com.poi.service.FileVaultAuthService;
import com.poi.auth.PasswordHashes;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import javax.servlet.http.HttpServletRequest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 飞书授权码登录：换 token → 落档案 → 签发本系统会话（暂不与现有密码账号对齐）。
 */
@Slf4j
@Service
public class FeishuOauthLoginService {

    private static final long STATE_TTL_MS = 10 * 60 * 1000L;
    private static final long TICKET_TTL_MS = 2 * 60 * 1000L;
    private static final SecureRandom RANDOM = new SecureRandom();

    @Autowired
    private FeishuProperties feishuProperties;
    @Autowired
    private FeishuOauthClient oauthClient;
    @Autowired
    private FeishuOauthUserMapper feishuOauthUserMapper;
    @Autowired
    private FileVaultUserMapper fileVaultUserMapper;
    @Autowired
    private FileVaultAuthService fileVaultAuthService;

    private final ConcurrentHashMap<String, Long> pendingStates = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, TicketPayload> pendingTickets = new ConcurrentHashMap<>();

    public boolean isEnabled() {
        FeishuProperties.Oauth cfg = oauthConfig();
        return cfg.isEnabled() && StringUtils.hasText(resolveAppId()) && StringUtils.hasText(resolveAppSecret());
    }

    public Map<String, Object> status() {
        Map<String, Object> out = new LinkedHashMap<>();
        FeishuProperties.Oauth cfg = oauthConfig();
        out.put("enabled", cfg.isEnabled());
        out.put("configured", StringUtils.hasText(resolveAppId()) && StringUtils.hasText(resolveAppSecret()));
        out.put("redirectUri", resolveRedirectUri());
        out.put("frontendSuccessUrl", resolveFrontendSuccessUrl());
        out.put("appName", resolveAppName());
        return out;
    }

    public String beginAuthorize() {
        if (!isEnabled()) {
            throw new IllegalStateException("飞书登录未启用或未配置 App ID/Secret（feishu.oauth 或 feishu.dm）");
        }
        purgeExpired();
        String state = randomHex(16);
        pendingStates.put(state, System.currentTimeMillis() + STATE_TTL_MS);
        return oauthClient.buildAuthorizeUrl(resolveAppId(), resolveRedirectUri(), state);
    }

    @Transactional(rollbackFor = Exception.class)
    public String completeLogin(String code, String state, HttpServletRequest request) {
        if (!isEnabled()) {
            throw new IllegalStateException("飞书登录未启用或未配置");
        }
        if (!StringUtils.hasText(code)) {
            throw new IllegalArgumentException("缺少授权码 code");
        }
        if (!StringUtils.hasText(state) || !consumeState(state)) {
            throw new IllegalArgumentException("登录状态已失效，请重新点击飞书登录");
        }
        JSONObject tokenJson = oauthClient.exchangeCode(
                resolveAppId(), resolveAppSecret(), code.trim(), resolveRedirectUri());
        String accessToken = tokenJson.getString("access_token");
        if (!StringUtils.hasText(accessToken)) {
            accessToken = tokenJson.getString("accessToken");
        }
        JSONObject info = oauthClient.fetchUserInfo(accessToken);
        FeishuOauthUser profile = upsertProfile(info);
        FileVaultUser vaultUser = ensureVaultUser(profile);
        Map<String, Object> auth = fileVaultAuthService.issueSessionForUser(vaultUser, request, "飞书授权登录成功");
        String ticket = randomHex(24);
        pendingTickets.put(ticket, new TicketPayload(
                System.currentTimeMillis() + TICKET_TTL_MS,
                auth
        ));
        return buildSuccessRedirect(ticket);
    }

    public Map<String, Object> consumeTicket(String ticket) {
        if (!StringUtils.hasText(ticket)) {
            throw new IllegalArgumentException("缺少登录票据");
        }
        TicketPayload payload = pendingTickets.remove(ticket.trim());
        if (payload == null || payload.expireAtMs < System.currentTimeMillis()) {
            throw new IllegalArgumentException("登录票据无效或已过期，请重新飞书登录");
        }
        return payload.auth;
    }

    private FeishuOauthUser upsertProfile(JSONObject info) {
        String openId = text(info, "open_id", "openId");
        String unionId = text(info, "union_id", "unionId");
        if (!StringUtils.hasText(openId)) {
            throw new IllegalStateException("飞书未返回 open_id，请检查应用权限与可用范围");
        }
        LocalDateTime now = LocalDateTime.now();
        FeishuOauthUser row = null;
        if (StringUtils.hasText(unionId)) {
            row = feishuOauthUserMapper.selectByUnionId(unionId);
        }
        if (row == null) {
            row = feishuOauthUserMapper.selectByOpenId(openId);
        }
        boolean inserting = row == null;
        if (inserting) {
            row = new FeishuOauthUser();
            row.setCreatedAt(now);
        }
        row.setOpenId(openId);
        if (StringUtils.hasText(unionId)) {
            row.setUnionId(unionId);
        }
        row.setUserId(text(info, "user_id", "userId"));
        row.setName(text(info, "name"));
        row.setEnName(text(info, "en_name", "enName"));
        row.setAvatarUrl(firstNonBlank(
                text(info, "avatar_url", "avatarUrl"),
                text(info, "avatar_big"),
                text(info, "avatar_middle"),
                text(info, "avatar_thumb")));
        row.setEmail(text(info, "email"));
        row.setEnterpriseEmail(text(info, "enterprise_email", "enterpriseEmail"));
        row.setMobile(text(info, "mobile"));
        row.setEmployeeNo(firstNonBlank(
                text(info, "employee_no", "employeeNo"),
                text(info, "job_number", "jobNumber")));
        row.setRawJson(info.toJSONString());
        row.setLastLoginAt(now);
        row.setUpdatedAt(now);
        if (inserting) {
            feishuOauthUserMapper.insert(row);
        } else {
            feishuOauthUserMapper.updateById(row);
        }
        return row;
    }

    private FileVaultUser ensureVaultUser(FeishuOauthUser profile) {
        if (profile.getVaultUserId() != null) {
            FileVaultUser existing = fileVaultUserMapper.selectById(profile.getVaultUserId());
            if (existing != null) {
                if (Boolean.FALSE.equals(existing.getEnabled())) {
                    throw new IllegalStateException("该飞书账号对应的系统用户已禁用，请联系管理员");
                }
                // 同步 open_id，便于后续私信；姓名保持 vault 侧不变，避免撞名改动登录名
                if (StringUtils.hasText(profile.getOpenId())
                        && !profile.getOpenId().equals(existing.getUserid())) {
                    existing.setUserid(profile.getOpenId());
                    existing.setUpdatedAt(LocalDateTime.now());
                    fileVaultUserMapper.updateById(existing);
                }
                return existing;
            }
        }

        String displayName = StringUtils.hasText(profile.getName())
                ? profile.getName().trim()
                : ("飞书用户");
        String username = allocateUsername(displayName, profile.getOpenId());
        LocalDateTime now = LocalDateTime.now();
        FileVaultUser user = new FileVaultUser();
        user.setUsername(username);
        // 飞书专用账号：随机密码，禁止用空密码撞库；不要求改密
        user.setPassword(PasswordHashes.hash(UUID.randomUUID().toString().replace("-", "") + randomHex(8)));
        user.setEnabled(true);
        user.setRemark("feishu_oauth");
        user.setUserid(profile.getOpenId());
        user.setMustChangePassword(false);
        user.setLoginCount(0);
        user.setCreatedAt(now);
        user.setUpdatedAt(now);
        fileVaultUserMapper.insert(user);

        profile.setVaultUserId(user.getId());
        profile.setUpdatedAt(now);
        feishuOauthUserMapper.updateById(profile);
        return user;
    }

    private String allocateUsername(String baseName, String openId) {
        String base = baseName.replaceAll("\\s+", "");
        if (!StringUtils.hasText(base)) {
            base = "飞书用户";
        }
        if (base.length() > 60) {
            base = base.substring(0, 60);
        }
        FileVaultUser hit = fileVaultUserMapper.selectByUsername(base);
        if (hit == null) {
            return base;
        }
        String suffix = StringUtils.hasText(openId) && openId.length() >= 6
                ? openId.substring(openId.length() - 6)
                : randomHex(3);
        String candidate = base + "#" + suffix;
        if (candidate.length() > 80) {
            candidate = candidate.substring(0, 80);
        }
        int i = 2;
        while (fileVaultUserMapper.selectByUsername(candidate) != null) {
            candidate = base + "#" + suffix + i;
            if (candidate.length() > 80) {
                candidate = (base + "#" + i);
            }
            i++;
            if (i > 50) {
                return "飞书用户#" + randomHex(4);
            }
        }
        return candidate;
    }

    private boolean consumeState(String state) {
        purgeExpired();
        Long exp = pendingStates.remove(state.trim());
        return exp != null && exp >= System.currentTimeMillis();
    }

    private void purgeExpired() {
        long now = System.currentTimeMillis();
        pendingStates.entrySet().removeIf(e -> e.getValue() < now);
        pendingTickets.entrySet().removeIf(e -> e.getValue().expireAtMs < now);
    }

    private String buildSuccessRedirect(String ticket) {
        String base = resolveFrontendSuccessUrl();
        String sep = base.contains("?") ? "&" : "?";
        return base + sep + "feishu_ticket=" + ticket;
    }

    private FeishuProperties.Oauth oauthConfig() {
        FeishuProperties.Oauth oauth = feishuProperties.getOauth();
        return oauth == null ? new FeishuProperties.Oauth() : oauth;
    }

    private String resolveAppId() {
        FeishuProperties.Oauth oauth = oauthConfig();
        if (StringUtils.hasText(oauth.getAppId())) {
            return oauth.getAppId().trim();
        }
        FeishuProperties.Dm dm = feishuProperties.getDm();
        return dm != null && StringUtils.hasText(dm.getId()) ? dm.getId().trim() : "";
    }

    private String resolveAppSecret() {
        FeishuProperties.Oauth oauth = oauthConfig();
        if (StringUtils.hasText(oauth.getAppSecret())) {
            return oauth.getAppSecret().trim();
        }
        FeishuProperties.Dm dm = feishuProperties.getDm();
        return dm != null && StringUtils.hasText(dm.getSecret()) ? dm.getSecret().trim() : "";
    }

    private String resolveAppName() {
        FeishuProperties.Oauth oauth = oauthConfig();
        if (StringUtils.hasText(oauth.getAppName())) {
            return oauth.getAppName().trim();
        }
        FeishuProperties.Dm dm = feishuProperties.getDm();
        return dm != null && StringUtils.hasText(dm.getName()) ? dm.getName().trim() : "飞书";
    }

    private String resolveRedirectUri() {
        FeishuProperties.Oauth oauth = oauthConfig();
        if (StringUtils.hasText(oauth.getRedirectUri())) {
            return oauth.getRedirectUri().trim();
        }
        throw new IllegalStateException("请配置 feishu.oauth.redirect-uri（须与飞书开发者后台完全一致）");
    }

    private String resolveFrontendSuccessUrl() {
        FeishuProperties.Oauth oauth = oauthConfig();
        if (StringUtils.hasText(oauth.getFrontendSuccessUrl())) {
            return oauth.getFrontendSuccessUrl().trim();
        }
        return "/main/";
    }

    private static String text(JSONObject obj, String... keys) {
        if (obj == null) {
            return null;
        }
        for (String key : keys) {
            String v = obj.getString(key);
            if (StringUtils.hasText(v)) {
                return v.trim();
            }
        }
        return null;
    }

    private static String firstNonBlank(String... values) {
        if (values == null) {
            return null;
        }
        for (String v : values) {
            if (StringUtils.hasText(v)) {
                return v.trim();
            }
        }
        return null;
    }

    private static String randomHex(int bytes) {
        byte[] buf = new byte[bytes];
        RANDOM.nextBytes(buf);
        StringBuilder sb = new StringBuilder(bytes * 2);
        for (byte b : buf) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    private static final class TicketPayload {
        final long expireAtMs;
        final Map<String, Object> auth;

        TicketPayload(long expireAtMs, Map<String, Object> auth) {
            this.expireAtMs = expireAtMs;
            this.auth = auth;
        }
    }
}
