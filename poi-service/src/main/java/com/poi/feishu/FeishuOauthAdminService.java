package com.poi.feishu;

import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.poi.entity.FeishuOauthUser;
import com.poi.entity.FileVaultUser;
import com.poi.mapper.FeishuOauthUserMapper;
import com.poi.mapper.FileVaultUserMapper;
import com.poi.service.FileVaultAuthService;
import com.poi.service.PortalAccessService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 飞书登录管理：连接自检 + 授权用户档案列表。
 */
@Slf4j
@Service
public class FeishuOauthAdminService {

    private static final String TOKEN_URL = "https://open.feishu.cn/open-apis/auth/v3/tenant_access_token/internal";
    private static final String APP_INFO_URL = "https://open.feishu.cn/open-apis/application/v6/applications/";

    @Autowired
    private FeishuProperties feishuProperties;
    @Autowired
    private FeishuOauthLoginService oauthLoginService;
    @Autowired
    private FeishuOauthUserMapper feishuOauthUserMapper;
    @Autowired
    private FileVaultUserMapper fileVaultUserMapper;
    @Autowired
    private FileVaultAuthService fileVaultAuthService;
    @Autowired
    private PortalAccessService portalAccessService;

    public void requireManager(String username) {
        if (!portalAccessService.userHasPageKey(username, "feishuManage")) {
            throw new IllegalArgumentException("无权访问飞书管理，请先在权限矩阵授权");
        }
    }

    public Map<String, Object> overview() {
        Map<String, Object> st = oauthLoginService.status();
        Map<String, Object> out = new LinkedHashMap<>(st);
        out.put("userCount", countUsers());
        out.put("checklist", buildChecklist(st));
        return out;
    }

    public Map<String, Object> diagnose() {
        Map<String, Object> st = oauthLoginService.status();
        List<Map<String, Object>> checks = new ArrayList<>();

        boolean enabled = Boolean.TRUE.equals(st.get("enabled"));
        checks.add(check("开关", enabled, enabled ? "飞书登录已开启" : "feishu.oauth.enabled=false"));

        String appId = resolveAppId();
        String secret = resolveAppSecret();
        boolean hasCred = StringUtils.hasText(appId) && StringUtils.hasText(secret);
        checks.add(check("凭证", hasCred,
                hasCred ? ("App ID 已配置：" + maskAppId(appId)) : "未配置 FEISHU_OAUTH_APP_ID/SECRET（或 FEISHU_DM_*）"));

        String redirect = st.get("redirectUri") == null ? "" : String.valueOf(st.get("redirectUri"));
        boolean hasRedirect = StringUtils.hasText(redirect);
        checks.add(check("回调地址", hasRedirect,
                hasRedirect ? redirect : "未配置 feishu.oauth.redirect-uri（须与开发者后台完全一致）"));

        String token = null;
        String tokenErr = null;
        if (hasCred) {
            try {
                token = fetchTenantToken(appId, secret);
            } catch (Exception e) {
                tokenErr = e.getMessage();
            }
        }
        boolean tokenOk = StringUtils.hasText(token);
        checks.add(check("tenant_access_token", tokenOk,
                tokenOk ? "凭证有效，可换取应用身份 token" : ("换 token 失败：" + (tokenErr == null ? "未知" : tokenErr))));

        Map<String, Object> appInfo = null;
        if (tokenOk) {
            try {
                appInfo = fetchAppBrief(appId, token);
                checks.add(check("应用信息", true, String.valueOf(appInfo.getOrDefault("summary", "已读取应用信息"))));
            } catch (Exception e) {
                checks.add(check("应用信息", false, "读取应用信息失败（可能缺 application 权限）：" + e.getMessage()));
            }
        } else {
            checks.add(check("应用信息", false, "跳过：无有效 token"));
        }

        long users = countUsers();
        checks.add(check("授权用户档案", true, "已落库 " + users + " 人（登录成功后写入 feishu_oauth_user）"));

        int pass = 0;
        for (Map<String, Object> c : checks) {
            if (Boolean.TRUE.equals(c.get("ok"))) {
                pass++;
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", pass == checks.size());
        out.put("passed", pass);
        out.put("total", checks.size());
        out.put("checks", checks);
        out.put("status", st);
        if (appInfo != null) {
            out.put("app", appInfo);
        }
        out.put("hint", "若授权页报 20029：把回调地址原样加到开发者后台「安全设置 → 重定向 URL」。"
                + "若报 20010：把用户加入应用可用范围。若报 20027：补申请用户信息相关权限并发布。");
        return out;
    }

    public Map<String, Object> pageUsers(String keyword, int page, int size) {
        int p = Math.max(page, 1);
        int s = Math.min(Math.max(size, 1), 100);
        LambdaQueryWrapper<FeishuOauthUser> q = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            q.and(w -> w.like(FeishuOauthUser::getName, kw)
                    .or().like(FeishuOauthUser::getOpenId, kw)
                    .or().like(FeishuOauthUser::getUnionId, kw)
                    .or().like(FeishuOauthUser::getEmail, kw)
                    .or().like(FeishuOauthUser::getMobile, kw)
                    .or().like(FeishuOauthUser::getEmployeeNo, kw));
        }
        q.orderByDesc(FeishuOauthUser::getLastLoginAt).orderByDesc(FeishuOauthUser::getId);
        Page<FeishuOauthUser> result = feishuOauthUserMapper.selectPage(new Page<>(p, s), q);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (FeishuOauthUser u : result.getRecords()) {
            rows.add(toUserRow(u));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("page", p);
        out.put("size", s);
        out.put("total", result.getTotal());
        out.put("rows", rows);
        return out;
    }

    private List<Map<String, Object>> buildChecklist(Map<String, Object> st) {
        List<Map<String, Object>> list = new ArrayList<>();
        list.add(item("启用飞书登录", Boolean.TRUE.equals(st.get("enabled"))));
        list.add(item("已配置 App 凭证", Boolean.TRUE.equals(st.get("configured"))));
        list.add(item("已配置回调地址", StringUtils.hasText(String.valueOf(st.get("redirectUri")))));
        list.add(item("开发者后台登记同一回调", false)); // 人工项
        list.add(item("应用可用范围覆盖目标用户", false));
        return list;
    }

    /**
     * 按飞书姓名自动绑定同名系统用户（仅未绑定、且系统账号未占用其他 open_id）。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> autoBindByName() {
        List<FeishuOauthUser> all = feishuOauthUserMapper.selectList(null);
        int bound = 0;
        int skipped = 0;
        int conflict = 0;
        List<String> details = new ArrayList<>();
        if (all != null) {
            for (FeishuOauthUser p : all) {
                if (p == null || p.getVaultUserId() != null) {
                    skipped++;
                    continue;
                }
                if (!StringUtils.hasText(p.getName())) {
                    skipped++;
                    continue;
                }
                try {
                    bindVaultUser(p.getId(), p.getName().trim());
                    bound++;
                    details.add((p.getName() == null ? "?" : p.getName()) + "→已绑定");
                } catch (IllegalArgumentException | IllegalStateException e) {
                    conflict++;
                    details.add((p.getName() == null ? "?" : p.getName()) + "→" + e.getMessage());
                }
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("bound", bound);
        out.put("skipped", skipped);
        out.put("conflict", conflict);
        out.put("details", details.size() > 40 ? details.subList(0, 40) : details);
        return out;
    }

    /** 把已绑定档案的 open_id 写回系统用户 userid（供推送/@人） */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> syncOpenIdsToVaultUsers() {
        List<FeishuOauthUser> all = feishuOauthUserMapper.selectList(
                new LambdaQueryWrapper<FeishuOauthUser>().isNotNull(FeishuOauthUser::getVaultUserId));
        int updated = 0;
        int skipped = 0;
        if (all != null) {
            for (FeishuOauthUser p : all) {
                if (p == null || p.getVaultUserId() == null || !StringUtils.hasText(p.getOpenId())) {
                    skipped++;
                    continue;
                }
                FileVaultUser v = fileVaultUserMapper.selectById(p.getVaultUserId());
                if (v == null) {
                    skipped++;
                    continue;
                }
                if (p.getOpenId().equals(v.getUserid())) {
                    skipped++;
                    continue;
                }
                v.setUserid(p.getOpenId().trim());
                v.setUpdatedAt(LocalDateTime.now());
                fileVaultUserMapper.updateById(v);
                updated++;
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("updated", updated);
        out.put("skipped", skipped);
        return out;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> unbindVaultUser(long oauthUserId) {
        FeishuOauthUser profile = feishuOauthUserMapper.selectById(oauthUserId);
        if (profile == null) {
            throw new IllegalArgumentException("飞书档案不存在");
        }
        Long old = profile.getVaultUserId();
        profile.setVaultUserId(null);
        profile.setUpdatedAt(LocalDateTime.now());
        feishuOauthUserMapper.updateById(profile);
        // 不自动清空 vault.userid，避免误伤推送；需要时可手工改
        Map<String, Object> out = toUserRow(profile);
        out.put("unboundFromVaultUserId", old);
        return out;
    }

    /**
     * 将飞书档案绑定到系统用户（按姓名）。绑定后飞书登录签发该用户的 token / 角色。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> bindVaultUser(long oauthUserId, String vaultUsername) {
        if (!StringUtils.hasText(vaultUsername)) {
            throw new IllegalArgumentException("请填写要绑定的系统用户姓名");
        }
        FeishuOauthUser profile = feishuOauthUserMapper.selectById(oauthUserId);
        if (profile == null) {
            throw new IllegalArgumentException("飞书档案不存在");
        }
        String name = vaultUsername.trim();
        FileVaultUser vault = FeishuVaultNameMatch.findVaultUserByFeishuName(fileVaultUserMapper, name);
        if (vault == null) {
            throw new IllegalArgumentException(
                    "系统中不存在与「" + name + "」同名的用户（姓名一致才算同一人），请先在用户管理中创建");
        }
        if (Boolean.FALSE.equals(vault.getEnabled())) {
            throw new IllegalArgumentException("系统用户「" + vault.getUsername() + "」已禁用");
        }
        LocalDateTime now = LocalDateTime.now();
        profile.setVaultUserId(vault.getId());
        profile.setUpdatedAt(now);
        feishuOauthUserMapper.updateById(profile);
        if (StringUtils.hasText(profile.getOpenId()) && !profile.getOpenId().equals(vault.getUserid())) {
            vault.setUserid(profile.getOpenId());
            vault.setUpdatedAt(now);
            fileVaultUserMapper.updateById(vault);
        }
        Map<String, Object> out = toUserRow(profile);
        out.put("vaultUsername", vault.getUsername());
        out.put("bound", true);
        return out;
    }

    private Map<String, Object> toUserRow(FeishuOauthUser u) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", u.getId());
        m.put("name", u.getName());
        m.put("enName", u.getEnName());
        m.put("avatarUrl", u.getAvatarUrl());
        m.put("openId", u.getOpenId());
        m.put("unionId", u.getUnionId());
        m.put("userId", u.getUserId());
        m.put("email", firstNonBlank(u.getEnterpriseEmail(), u.getEmail()));
        m.put("mobile", u.getMobile());
        m.put("employeeNo", u.getEmployeeNo());
        m.put("vaultUserId", u.getVaultUserId());
        String vaultUsername = null;
        String roleLabel = "未绑定";
        if (u.getVaultUserId() != null) {
            try {
                FileVaultUser v = fileVaultUserMapper.selectById(u.getVaultUserId());
                if (v != null) {
                    vaultUsername = v.getUsername();
                    try {
                        Map<String, Object> access = portalAccessService.sessionAccessSummary(vaultUsername);
                        Object label = access == null ? null : access.get("roleLabel");
                        if (label != null && StringUtils.hasText(String.valueOf(label))) {
                            roleLabel = String.valueOf(label);
                        } else {
                            roleLabel = fileVaultAuthService.isManager(vaultUsername) ? "超级管理员" : "普通用户";
                        }
                    } catch (Exception e) {
                        roleLabel = fileVaultAuthService.isManager(vaultUsername) ? "超级管理员" : "普通用户";
                    }
                }
            } catch (Exception ignored) {
                /* ignore */
            }
        }
        m.put("vaultUsername", vaultUsername);
        m.put("roleLabel", roleLabel);
        m.put("lastLoginAt", u.getLastLoginAt() == null ? null : u.getLastLoginAt().toString().replace('T', ' '));
        m.put("createdAt", u.getCreatedAt() == null ? null : u.getCreatedAt().toString().replace('T', ' '));
        return m;
    }

    private long countUsers() {
        try {
            Long n = feishuOauthUserMapper.selectCount(null);
            return n == null ? 0L : n;
        } catch (Exception e) {
            log.warn("统计 feishu_oauth_user 失败: {}", e.toString());
            return 0L;
        }
    }

    private String fetchTenantToken(String appId, String appSecret) {
        JSONObject body = new JSONObject();
        body.put("app_id", appId);
        body.put("app_secret", appSecret);
        HttpResponse resp = HttpRequest.post(TOKEN_URL)
                .header("Content-Type", "application/json; charset=utf-8")
                .body(body.toJSONString())
                .timeout(15_000)
                .execute();
        JSONObject json = JSON.parseObject(resp.body());
        if (json == null || json.getIntValue("code") != 0) {
            String msg = json == null ? resp.body() : json.getString("msg");
            throw new IllegalStateException(msg == null ? "code!=0" : msg);
        }
        String token = json.getString("tenant_access_token");
        if (!StringUtils.hasText(token)) {
            throw new IllegalStateException("未返回 tenant_access_token");
        }
        return token;
    }

    private Map<String, Object> fetchAppBrief(String appId, String token) {
        String url = APP_INFO_URL + appId + "?lang=zh_cn";
        HttpResponse resp = HttpRequest.get(url)
                .header("Authorization", "Bearer " + token)
                .timeout(15_000)
                .execute();
        JSONObject json = JSON.parseObject(resp.body());
        if (json == null || json.getIntValue("code") != 0) {
            String msg = json == null ? resp.body() : json.getString("msg");
            throw new IllegalStateException(msg == null ? "读取失败" : msg);
        }
        JSONObject data = json.getJSONObject("data");
        JSONObject app = data == null ? null : data.getJSONObject("app");
        Map<String, Object> out = new LinkedHashMap<>();
        if (app == null) {
            out.put("summary", "无 app 节点");
            return out;
        }
        String name = firstNonBlank(app.getString("app_name"), app.getString("name"));
        String status = app.getString("status");
        out.put("appId", appId);
        out.put("name", name);
        out.put("status", status);
        out.put("summary", (name == null ? appId : name) + (StringUtils.hasText(status) ? (" · status=" + status) : ""));
        JSONArray scopes = app.getJSONArray("scopes");
        if (scopes != null) {
            out.put("scopeCount", scopes.size());
        }
        return out;
    }

    private String resolveAppId() {
        FeishuProperties.Oauth oauth = feishuProperties.getOauth();
        if (oauth != null && StringUtils.hasText(oauth.getAppId())) {
            return oauth.getAppId().trim();
        }
        FeishuProperties.Dm dm = feishuProperties.getDm();
        return dm != null && StringUtils.hasText(dm.getId()) ? dm.getId().trim() : "";
    }

    private String resolveAppSecret() {
        FeishuProperties.Oauth oauth = feishuProperties.getOauth();
        if (oauth != null && StringUtils.hasText(oauth.getAppSecret())) {
            return oauth.getAppSecret().trim();
        }
        FeishuProperties.Dm dm = feishuProperties.getDm();
        return dm != null && StringUtils.hasText(dm.getSecret()) ? dm.getSecret().trim() : "";
    }

    private static Map<String, Object> check(String name, boolean ok, String detail) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("ok", ok);
        m.put("detail", detail);
        return m;
    }

    private static Map<String, Object> item(String name, boolean ok) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("ok", ok);
        m.put("manual", !ok && (name.contains("开发者后台") || name.contains("可用范围")));
        return m;
    }

    private static String maskAppId(String appId) {
        if (!StringUtils.hasText(appId) || appId.length() < 10) {
            return appId;
        }
        return appId.substring(0, 8) + "…" + appId.substring(appId.length() - 4);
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
}
