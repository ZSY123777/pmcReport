package com.poi.feishu;

import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import com.alibaba.fastjson.JSONObject;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 飞书开放平台 API（上传图片拿 image_key，供 Webhook 发图）
 */
@Slf4j
@Service
public class FeishuOpenApiClient {

    private static final String TOKEN_URL =
            "https://open.feishu.cn/open-apis/auth/v3/tenant_access_token/internal";
    private static final String IMAGE_URL =
            "https://open.feishu.cn/open-apis/im/v1/images";
    private static final String FILE_URL =
            "https://open.feishu.cn/open-apis/im/v1/files";
    private static final String CHATS_URL =
            "https://open.feishu.cn/open-apis/im/v1/chats";
    private static final String MESSAGES_URL =
            "https://open.feishu.cn/open-apis/im/v1/messages";

    private final AtomicReference<String> cachedToken = new AtomicReference<>("");
    private volatile long tokenExpireAtEpochSec = 0L;

    @Autowired
    private FeishuProperties feishuProperties;

    public boolean isConfigured() {
        FeishuProperties.App app = feishuProperties.getApp();
        return StringUtils.hasText(app.getId()) && StringUtils.hasText(app.getSecret());
    }

    /**
     * 上传 PNG/JPEG 到飞书，返回 image_key；未配置 app 或上传失败返回 null
     */
    public String uploadImage(byte[] imageBytes, String filename) {
        if (imageBytes == null || imageBytes.length == 0) {
            return null;
        }
        FeishuProperties.App app = feishuProperties.getApp();
        if (!StringUtils.hasText(app.getId()) || !StringUtils.hasText(app.getSecret())) {
            log.warn("飞书 app.id / app.secret 未配置，无法上传图片到飞书");
            return null;
        }

        String token = getTenantAccessToken(app.getId(), app.getSecret());
        if (!StringUtils.hasText(token)) {
            return null;
        }

        String safeName = StringUtils.hasText(filename) ? filename : "screenshot.png";
        try (HttpResponse response = HttpRequest.post(IMAGE_URL)
                .header("Authorization", "Bearer " + token)
                .form("image_type", "message")
                .form("image", imageBytes, safeName)
                .timeout(60000)
                .execute()) {
            String body = response.body();
            JSONObject json = JSONObject.parseObject(body);
            if (json == null) {
                log.error("飞书上传图片响应为空");
                return null;
            }
            if (json.getIntValue("code") != 0) {
                log.error("飞书上传图片失败: {}", body);
                return null;
            }
            JSONObject data = json.getJSONObject("data");
            String imageKey = data != null ? data.getString("image_key") : null;
            if (!StringUtils.hasText(imageKey)) {
                log.error("飞书上传图片未返回 image_key: {}", body);
                return null;
            }
            log.info("飞书图片上传成功，image_key={}", imageKey);
            return imageKey;
        } catch (Exception e) {
            log.error("飞书上传图片异常", e);
            return null;
        }
    }

    /**
     * 上传文件（xlsx 用 file_type=stream），返回 file_key
     */
    public String uploadFile(byte[] fileBytes, String filename) {
        if (fileBytes == null || fileBytes.length == 0) {
            return null;
        }
        FeishuProperties.App app = feishuProperties.getApp();
        if (!StringUtils.hasText(app.getId()) || !StringUtils.hasText(app.getSecret())) {
            log.warn("飞书 app.id / app.secret 未配置，无法上传文件到飞书");
            return null;
        }
        String token = getTenantAccessToken(app.getId(), app.getSecret());
        if (!StringUtils.hasText(token)) {
            return null;
        }
        String safeName = StringUtils.hasText(filename) ? filename : "export.xlsx";
        try (HttpResponse response = HttpRequest.post(FILE_URL)
                .header("Authorization", "Bearer " + token)
                .form("file_type", "stream")
                .form("file_name", safeName)
                .form("file", fileBytes, safeName)
                .timeout(120000)
                .execute()) {
            String body = response.body();
            JSONObject json = JSONObject.parseObject(body);
            if (json == null || json.getIntValue("code") != 0) {
                log.error("飞书上传文件失败: {}", body);
                return null;
            }
            JSONObject data = json.getJSONObject("data");
            String fileKey = data != null ? data.getString("file_key") : null;
            if (!StringUtils.hasText(fileKey)) {
                log.error("飞书上传文件未返回 file_key: {}", body);
                return null;
            }
            log.info("飞书文件上传成功，file_key={}", fileKey);
            return fileKey;
        } catch (Exception e) {
            log.error("飞书上传文件异常", e);
            return null;
        }
    }

    public List<String> listChatIds() {
        List<String> ids = new ArrayList<>();
        FeishuProperties.App app = feishuProperties.getApp();
        if (StringUtils.hasText(app.getChatId())) {
            String[] parts = app.getChatId().split("[,，;；\\s]+");
            for (String part : parts) {
                String chatId = part == null ? "" : part.trim();
                if (StringUtils.hasText(chatId) && !ids.contains(chatId)) {
                    ids.add(chatId);
                }
            }
            return ids;
        }
        if (!StringUtils.hasText(app.getId()) || !StringUtils.hasText(app.getSecret())) {
            return ids;
        }
        String token = getTenantAccessToken(app.getId(), app.getSecret());
        if (!StringUtils.hasText(token)) {
            return ids;
        }
        String pageToken = "";
        for (int page = 0; page < 10; page++) {
            String url = CHATS_URL + "?page_size=50";
            if (StringUtils.hasText(pageToken)) {
                url += "&page_token=" + pageToken;
            }
            try {
                String body = HttpRequest.get(url)
                        .header("Authorization", "Bearer " + token)
                        .timeout(30000)
                        .execute()
                        .body();
                JSONObject json = JSONObject.parseObject(body);
                if (json == null || json.getIntValue("code") != 0) {
                    log.error("飞书获取群列表失败: {}", body);
                    break;
                }
                JSONObject data = json.getJSONObject("data");
                if (data == null) {
                    break;
                }
                com.alibaba.fastjson.JSONArray items = data.getJSONArray("items");
                if (items != null) {
                    for (int i = 0; i < items.size(); i++) {
                        JSONObject item = items.getJSONObject(i);
                        String chatId = item != null ? item.getString("chat_id") : null;
                        if (StringUtils.hasText(chatId)) {
                            ids.add(chatId);
                        }
                    }
                }
                if (!data.getBooleanValue("has_more")) {
                    break;
                }
                pageToken = data.getString("page_token");
                if (!StringUtils.hasText(pageToken)) {
                    break;
                }
            } catch (Exception e) {
                log.error("飞书获取群列表异常", e);
                break;
            }
        }
        log.info("飞书应用已加入群数={}", ids.size());
        return ids;
    }

    public boolean sendFileToChat(String chatId, String fileKey) {
        if (!StringUtils.hasText(chatId) || !StringUtils.hasText(fileKey)) {
            return false;
        }
        FeishuProperties.App app = feishuProperties.getApp();
        String token = getTenantAccessToken(app.getId(), app.getSecret());
        if (!StringUtils.hasText(token)) {
            return false;
        }
        JSONObject content = new JSONObject();
        content.put("file_key", fileKey);
        JSONObject req = new JSONObject();
        req.put("receive_id", chatId);
        req.put("msg_type", "file");
        req.put("content", content.toJSONString());
        try {
            String body = HttpRequest.post(MESSAGES_URL + "?receive_id_type=chat_id")
                    .header("Authorization", "Bearer " + token)
                    .body(req.toJSONString())
                    .timeout(30000)
                    .execute()
                    .body();
            JSONObject json = JSONObject.parseObject(body);
            if (json == null || json.getIntValue("code") != 0) {
                log.error("飞书发送文件消息失败 chatId={}: {}", chatId, body);
                return false;
            }
            log.info("飞书文件消息已发送 chatId={}", chatId);
            return true;
        } catch (Exception e) {
            log.error("飞书发送文件消息异常 chatId={}", chatId, e);
            return false;
        }
    }

    private String getTenantAccessToken(String appId, String appSecret) {
        long now = Instant.now().getEpochSecond();
        if (now < tokenExpireAtEpochSec - 60) {
            String cached = cachedToken.get();
            if (StringUtils.hasText(cached)) {
                return cached;
            }
        }

        JSONObject req = new JSONObject();
        req.put("app_id", appId);
        req.put("app_secret", appSecret);
        try {
            String body = HttpRequest.post(TOKEN_URL)
                    .body(req.toJSONString())
                    .timeout(30000)
                    .execute()
                    .body();
            JSONObject json = JSONObject.parseObject(body);
            if (json == null || json.getIntValue("code") != 0) {
                log.error("获取飞书 tenant_access_token 失败: {}", body);
                return null;
            }
            String token = json.getString("tenant_access_token");
            int expire = json.getIntValue("expire");
            if (!StringUtils.hasText(token)) {
                log.error("飞书 tenant_access_token 为空: {}", body);
                return null;
            }
            cachedToken.set(token);
            tokenExpireAtEpochSec = now + Math.max(expire, 300);
            return token;
        } catch (Exception e) {
            log.error("获取飞书 tenant_access_token 异常", e);
            return null;
        }
    }
}
