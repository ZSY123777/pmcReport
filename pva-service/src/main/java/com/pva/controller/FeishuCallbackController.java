package com.pva.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pva.common.Result;
import com.pva.feishu.FeishuCrypto;
import com.pva.feishu.FeishuWorkOrderService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/feishu")
public class FeishuCallbackController {

    @Value("${feishu.verification-token:}")
    private String verificationToken;
    @Value("${feishu.encrypt-key:}")
    private String encryptKey;
    private final ObjectMapper objectMapper;
    private final FeishuWorkOrderService service;

    public FeishuCallbackController(ObjectMapper objectMapper, FeishuWorkOrderService service) {
        this.objectMapper = objectMapper;
        this.service = service;
    }

    @GetMapping("/callback")
    public Map<String, String> verify(@RequestParam(value = "challenge", required = false) String challenge) {
        Map<String, String> result = new HashMap<String, String>();
        if (StringUtils.hasText(challenge)) {
            result.put("challenge", challenge);
        }
        return result;
    }

    @PostMapping(value = "/callback", consumes = MediaType.ALL_VALUE)
    public ResponseEntity<Map<String, Object>> callback(@RequestBody(required = false) JsonNode raw) {
        if (raw == null || raw.isNull()) {
            return ResponseEntity.ok(Collections.<String, Object>emptyMap());
        }
        JsonNode payload = unwrap(raw);
        if (!checkToken(payload)) {
            Map<String, Object> error = new HashMap<String, Object>();
            error.put("error", "invalid verification token");
            return ResponseEntity.status(403).body(error);
        }
        if ("url_verification".equals(payload.path("type").asText(""))) {
            Map<String, Object> result = new HashMap<String, Object>();
            result.put("challenge", payload.path("challenge").asText(""));
            return ResponseEntity.ok(result);
        }
        String eventType = payload.path("header").path("event_type").asText("");
        if ("im.message.receive_v1".equals(eventType)
                || "message".equals(payload.path("type").asText(""))) {
            service.saveFromEvent(payload);
        }
        Map<String, Object> result = new HashMap<String, Object>();
        result.put("code", 0);
        return ResponseEntity.ok(result);
    }

    @PostMapping("/inbox")
    public Result<List<String>> inbox(@RequestBody Map<String, String> body) {
        return Result.success(service.saveFromText(body == null ? null : body.get("text")));
    }

    @GetMapping("/work-orders")
    public Result<List<String>> list() {
        return Result.success(service.listAll());
    }

    private JsonNode unwrap(JsonNode raw) {
        String encrypted = raw.path("encrypt").asText("");
        if (!StringUtils.hasText(encrypted)) {
            return raw;
        }
        String plain = FeishuCrypto.decrypt(encrypted, encryptKey);
        if (!StringUtils.hasText(plain)) {
            throw new IllegalArgumentException("请配置 feishu.encrypt-key");
        }
        try {
            return objectMapper.readTree(plain);
        } catch (Exception e) {
            throw new IllegalArgumentException("飞书解密结果不是 JSON", e);
        }
    }

    private boolean checkToken(JsonNode payload) {
        if (!StringUtils.hasText(verificationToken)) {
            return true;
        }
        String token = payload.path("token").asText("");
        if (!StringUtils.hasText(token)) {
            token = payload.path("header").path("token").asText("");
        }
        return verificationToken.equals(token);
    }
}
