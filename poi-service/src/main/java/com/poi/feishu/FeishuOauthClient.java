package com.poi.feishu;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 飞书网页 OAuth 2.0 授权码模式客户端（accounts v3 token + authen user_info）。
 */
@Slf4j
@Component
public class FeishuOauthClient {

    private static final String AUTHORIZE_URL = "https://accounts.feishu.cn/open-apis/authen/v1/authorize";
    private static final String TOKEN_URL = "https://accounts.feishu.cn/oauth/v3/token";
    private static final String USER_INFO_URL = "https://open.feishu.cn/open-apis/authen/v1/user_info";

    public String buildAuthorizeUrl(String clientId, String redirectUri, String state) {
        return AUTHORIZE_URL
                + "?client_id=" + enc(clientId)
                + "&response_type=code"
                + "&redirect_uri=" + enc(redirectUri)
                + "&state=" + enc(state);
    }

    public JSONObject exchangeCode(String clientId, String clientSecret, String code, String redirectUri) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("grant_type", "authorization_code");
        body.put("client_id", clientId);
        body.put("client_secret", clientSecret);
        body.put("code", code);
        body.put("redirect_uri", redirectUri);
        HttpResponse resp = HttpRequest.post(TOKEN_URL)
                .header("Content-Type", "application/json; charset=utf-8")
                .body(JSON.toJSONString(body))
                .timeout(15_000)
                .execute();
        String raw = resp.body();
        if (resp.getStatus() < 200 || resp.getStatus() >= 300) {
            throw new IllegalStateException("换取飞书 token 失败 HTTP " + resp.getStatus() + ": " + abbreviate(raw));
        }
        JSONObject json = parseObject(raw);
        String access = firstText(json, "access_token", "accessToken");
        if (!StringUtils.hasText(access)) {
            String err = firstText(json, "error_description", "error", "msg", "message");
            throw new IllegalStateException("换取飞书 token 失败: " + (StringUtils.hasText(err) ? err : abbreviate(raw)));
        }
        return json;
    }

    public JSONObject fetchUserInfo(String userAccessToken) {
        HttpResponse resp = HttpRequest.get(USER_INFO_URL)
                .header("Authorization", "Bearer " + userAccessToken)
                .timeout(15_000)
                .execute();
        String raw = resp.body();
        if (resp.getStatus() < 200 || resp.getStatus() >= 300) {
            throw new IllegalStateException("获取飞书用户信息失败 HTTP " + resp.getStatus() + ": " + abbreviate(raw));
        }
        JSONObject json = parseObject(raw);
        int code = json.getIntValue("code");
        if (code != 0) {
            throw new IllegalStateException("获取飞书用户信息失败: code=" + code + " " + json.getString("msg"));
        }
        JSONObject data = json.getJSONObject("data");
        if (data == null || data.isEmpty()) {
            throw new IllegalStateException("飞书用户信息为空");
        }
        return data;
    }

    private static JSONObject parseObject(String raw) {
        if (!StringUtils.hasText(raw)) {
            return new JSONObject();
        }
        try {
            return JSON.parseObject(raw);
        } catch (Exception e) {
            throw new IllegalStateException("飞书接口返回非 JSON: " + abbreviate(raw));
        }
    }

    private static String firstText(JSONObject json, String... keys) {
        if (json == null) {
            return null;
        }
        for (String key : keys) {
            String v = json.getString(key);
            if (StringUtils.hasText(v)) {
                return v.trim();
            }
        }
        return null;
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s == null ? "" : s, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException("UTF-8 not supported", e);
        }
    }

    private static String abbreviate(String s) {
        if (s == null) {
            return "";
        }
        String t = s.replaceAll("\\s+", " ").trim();
        return t.length() > 240 ? t.substring(0, 240) + "…" : t;
    }
}
