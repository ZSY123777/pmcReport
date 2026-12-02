package com.pva.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pva.config.OnlyOfficeProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 调用 ONLYOFFICE Document Server 的 Command Service 下发 forcesave。
 *
 * <p>顶栏「保存」不能只调前端 {@code serviceCommand} —— 实测常常不走回调，
 * 汇总表不更新；必须对当前会话的 document.key 调 DS {@code forcesave}。</p>
 */
@Slf4j
@Service
public class OnlyOfficeDocumentCommandService {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    private OnlyOfficeProperties props;

    @Autowired
    private OnlyOfficeJwtService jwtService;

  /**
     * @param documentKey 与编辑器 config.document.key 一致
     * @return true=DS 返回 error 0
     */
    public boolean forceSave(String documentKey) {
        if (!StringUtils.hasText(documentKey)) {
            return false;
        }
        if (!props.isEnabled() || !StringUtils.hasText(props.getServerUrl())) {
            log.warn("ONLYOFFICE forcesave 跳过：未启用或未配置 server-url");
            return false;
        }
        String base = props.getServerUrl().trim().replaceAll("/+$", "");
        String[] paths = {"/coauthoring/CommandService.ashx", "/command"};
        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        payload.put("c", "forcesave");
        payload.put("key", documentKey.trim());
        // DS 开了 JWT 时命令体也要签名，否则 CommandService 直接 error=6/401。
        String jwt = jwtService.signCommand(payload);
        if (jwt != null) {
            payload.put("token", jwt);
        }
        byte[] body;
        try {
            body = JSON.writeValueAsBytes(payload);
        } catch (Exception e) {
            log.warn("ONLYOFFICE forcesave 序列化失败: {}", e.getMessage());
            return false;
        }
        for (String path : paths) {
            String url = base + path;
            try {
                int code = postJson(url, body);
                if (code < 0) {
                    continue;
                }
                log.info("ONLYOFFICE forcesave 已下发 key={} url={} http={}",
                        documentKey, path, code);
                return true;
            } catch (Exception e) {
                log.debug("ONLYOFFICE forcesave 尝试 {} 失败: {}", path, e.getMessage());
            }
        }
        log.warn("ONLYOFFICE forcesave 全部失败 key={}", documentKey);
        return false;
    }

    private int postJson(String url, byte[] body) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(20000);
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        try (OutputStream os = conn.getOutputStream()) {
            os.write(body);
        }
        int http = conn.getResponseCode();
        InputStream in = http >= 400 ? conn.getErrorStream() : conn.getInputStream();
        if (in == null) {
            return http;
        }
        java.io.ByteArrayOutputStream bout = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) {
            bout.write(buf, 0, n);
        }
        byte[] resp = bout.toByteArray();
        if (resp.length > 0) {
            try {
                JsonNode j = JSON.readTree(resp);
                int err = j.path("error").asInt(-1);
                // 4 = 下发 forcesave 时文档尚无改动（也算命令成功）
                if (err != 0 && err != 4) {
                    log.warn("ONLYOFFICE command 返回 error={} url={} body={}",
                            err, url, new String(resp, StandardCharsets.UTF_8));
                    return -1;
                }
            } catch (Exception parse) {
                log.debug("ONLYOFFICE command 响应非 JSON: {}", new String(resp, StandardCharsets.UTF_8));
            }
        }
        conn.disconnect();
        return http;
    }
}