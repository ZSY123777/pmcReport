package com.poi.feishu;

import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.poi.entity.FeishuOauthUser;
import com.poi.mapper.FeishuOauthUserMapper;
import com.poi.service.FileVaultAuthService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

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
    private FileVaultAuthService fileVaultAuthService;

    public void requireManager(String username) {
        if (!fileVaultAuthService.isManager(username)) {
            throw new IllegalArgumentException("仅超级管理员可进入飞书管理");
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
