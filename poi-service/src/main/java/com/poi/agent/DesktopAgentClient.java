package com.poi.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class DesktopAgentClient {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${desktop-agent.base-url:http://127.0.0.1:18081}")
    private String baseUrl;

    @Value("${desktop-agent.connect-timeout-ms:5000}")
    private int connectTimeoutMs;

    @Value("${desktop-agent.read-timeout-ms:15000}")
    private int readTimeoutMs;

    public Map<String, Object> dispatch(AgentCommandDispatchRequest request) {
        try {
            Map<String, Object> body = new LinkedHashMap<String, Object>();
            if (notBlank(request.getCommandId())) {
                body.put("commandId", request.getCommandId());
            }
            body.put("businessType", request.getBusinessType());
            if (notBlank(request.getInstruction())) {
                body.put("instruction", request.getInstruction());
            }
            if (request.getParams() != null && !request.getParams().isEmpty()) {
                body.put("params", request.getParams());
            }
            body.put("source", notBlank(request.getSource()) ? request.getSource() : "feishu_miaoda");
            if (notBlank(request.getExternalRef())) {
                body.put("externalRef", request.getExternalRef());
            }
            return postJson("/commands", body);
        } catch (IOException e) {
            throw new IllegalStateException("调用 desktop-agent 失败: " + e.getMessage(), e);
        }
    }

    public Map<String, Object> cancel(String commandId) {
        try {
            return postJson("/commands/" + commandId + "/cancel", new LinkedHashMap<String, Object>());
        } catch (IOException e) {
            throw new IllegalStateException("取消 desktop-agent 指令失败: " + e.getMessage(), e);
        }
    }

    private Map<String, Object> postJson(String path, Map<String, Object> body) throws IOException {
        String url = trimSlash(baseUrl) + path;
        byte[] payload = objectMapper.writeValueAsBytes(body);
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(connectTimeoutMs);
        conn.setReadTimeout(readTimeoutMs);
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        conn.setRequestProperty("Accept", "application/json");
        OutputStream os = conn.getOutputStream();
        try {
            os.write(payload);
        } finally {
            os.close();
        }
        int status = conn.getResponseCode();
        InputStream stream = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
        String text = readUtf8(stream);
        if (status >= 400) {
            throw new IllegalStateException("desktop-agent HTTP " + status + ": " + text);
        }
        if (text == null || text.trim().isEmpty()) {
            return new LinkedHashMap<String, Object>();
        }
        JsonNode node = objectMapper.readTree(text);
        @SuppressWarnings("unchecked")
        Map<String, Object> result = objectMapper.convertValue(node, Map.class);
        return result;
    }

    private static String readUtf8(InputStream stream) throws IOException {
        if (stream == null) {
            return "";
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = stream.read(buf)) >= 0) {
            out.write(buf, 0, n);
        }
        stream.close();
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private static String trimSlash(String value) {
        if (value == null) {
            return "";
        }
        if (value.endsWith("/")) {
            return value.substring(0, value.length() - 1);
        }
        return value;
    }

    private static boolean notBlank(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
