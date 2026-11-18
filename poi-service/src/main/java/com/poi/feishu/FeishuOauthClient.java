package com.poi.feishu;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.UnsupportedEncodingException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 飞书网页 OAuth 2.0 授权码模式（accounts 域换 token + user_info，避免企业网 open.feishu.cn 超时）。
 */
@Slf4j
@Component
public class FeishuOauthClient {

    private static final String AUTHORIZE_URL = "https://accounts.feishu.cn/open-apis/authen/v1/authorize";
    private static final String TOKEN_URL = "https://accounts.feishu.cn/oauth/v3/token";
    private static final String USER_INFO_URL = "https://accounts.feishu.cn/open-apis/authen/v1/user_info";

    private static final int TOKEN_TIMEOUT_SEC = 15;
    private static final int USER_INFO_TIMEOUT_SEC = 12;
    private static final int USER_INFO_ATTEMPTS = 2;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .version(HttpClient.Version.HTTP_1_1)
            .build();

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
        long t0 = System.currentTimeMillis();
        HttpResponse<String> resp = postJson(TOKEN_URL, JSON.toJSONString(body), TOKEN_TIMEOUT_SEC);
        return parseTokenResponse(resp, t0);
    }

    public JSONObject fetchUserInfo(String userAccessToken) {
        RuntimeException last = null;
        for (int attempt = 1; attempt <= USER_INFO_ATTEMPTS; attempt++) {
            long t0 = System.currentTimeMillis();
            try {
                HttpResponse<String> resp = getWithBearer(USER_INFO_URL, userAccessToken, USER_INFO_TIMEOUT_SEC);
                JSONObject data = parseUserInfoResponse(resp);
                log.info("飞书 user_info 成功 attempt={} {}ms", attempt, System.currentTimeMillis() - t0);
                return data;
            } catch (RuntimeException e) {
                last = e;
                log.warn("飞书 user_info 失败 attempt={}/{} ({}ms): {}", attempt, USER_INFO_ATTEMPTS,
                        System.currentTimeMillis() - t0, e.getMessage());
            }
        }
        throw last == null ? new IllegalStateException("获取飞书用户信息失败") : last;
    }

    private JSONObject parseTokenResponse(HttpResponse<String> resp, long startedAt) {
        String raw = resp.body();
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IllegalStateException("换取飞书 token 失败 HTTP " + resp.statusCode() + ": " + abbreviate(raw));
        }
        JSONObject json = parseObject(raw);
        String access = firstText(json, "access_token", "accessToken");
        if (!StringUtils.hasText(access)) {
            String err = firstText(json, "error_description", "error", "msg", "message");
            throw new IllegalStateException("换取飞书 token 失败: " + (StringUtils.hasText(err) ? err : abbreviate(raw)));
        }
        log.info("飞书换 token 成功 {}ms", System.currentTimeMillis() - startedAt);
        return json;
    }

    private JSONObject parseUserInfoResponse(HttpResponse<String> resp) {
        String raw = resp.body();
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IllegalStateException("获取飞书用户信息失败 HTTP " + resp.statusCode() + ": " + abbreviate(raw));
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

    private HttpResponse<String> postJson(String url, String json, int timeoutSec) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(timeoutSec))
                    .header("Content-Type", "application/json; charset=utf-8")
                    .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                    .build();
            return httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (java.net.http.HttpTimeoutException e) {
            throw new IllegalStateException("连接飞书超时: " + url, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("飞书请求被中断: " + url, e);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("连接飞书失败: " + url + " — " + e.getMessage(), e);
        }
    }

    private HttpResponse<String> getWithBearer(String url, String bearer, int timeoutSec) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(timeoutSec))
                    .header("Authorization", "Bearer " + bearer)
                    .GET()
                    .build();
            return httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (java.net.http.HttpTimeoutException e) {
            throw new IllegalStateException("连接飞书超时: " + url, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("飞书请求被中断: " + url, e);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("连接飞书失败: " + url + " — " + e.getMessage(), e);
        }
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
