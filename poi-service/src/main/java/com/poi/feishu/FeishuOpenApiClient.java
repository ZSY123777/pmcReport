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
import java.util.concurrent.ConcurrentHashMap;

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

    private final ConcurrentHashMap<String, CachedToken> tokenByAppId = new ConcurrentHashMap<>();

    private static final class CachedToken {
        final String token;
        final long expireAtEpochSec;

        CachedToken(String token, long expireAtEpochSec) {
            this.token = token;
            this.expireAtEpochSec = expireAtEpochSec;
        }
    }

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
        FeishuProperties.App app = feishuProperties.getApp();
        return uploadImage(app.getId(), app.getSecret(), imageBytes, filename);
    }

    /** 指定应用凭证上传图片 */
    public String uploadImage(String appId, String appSecret, byte[] imageBytes, String filename) {
        if (imageBytes == null || imageBytes.length == 0) {
            return null;
        }
        if (!StringUtils.hasText(appId) || !StringUtils.hasText(appSecret)) {
            log.warn("飞书 app.id / app.secret 未配置，无法上传图片到飞书");
            return null;
        }

        String token = getTenantAccessToken(appId, appSecret);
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

    /** 指定应用凭证向群发图片 */
    public boolean sendImageToChat(String appId, String appSecret, String chatId, String imageKey) {
        return sendImage(appId, appSecret, chatId, "chat_id", imageKey);
    }

    /** 指定应用凭证向个人发图片（receive_id_type=open_id；image_key 须同应用上传） */
    public boolean sendImageToOpenId(String appId, String appSecret, String openId, String imageKey) {
        return sendImageToOpenIdDetailed(appId, appSecret, openId, imageKey).isOk();
    }

    public SendResult sendImageToOpenIdDetailed(String appId, String appSecret, String openId, String imageKey) {
        return sendImageResult(appId, appSecret, openId, "open_id", imageKey);
    }

    private boolean sendImage(String appId, String appSecret, String receiveId,
                              String receiveIdType, String imageKey) {
        return sendImageResult(appId, appSecret, receiveId, receiveIdType, imageKey).isOk();
    }

    private SendResult sendImageResult(String appId, String appSecret, String receiveId,
                                       String receiveIdType, String imageKey) {
        if (!StringUtils.hasText(receiveId) || !StringUtils.hasText(imageKey)) {
            return SendResult.fail("receive_id 或 image_key 为空");
        }
        if (!StringUtils.hasText(appId) || !StringUtils.hasText(appSecret)) {
            log.warn("飞书 app 未配置，无法发图片 type={}", receiveIdType);
            return SendResult.fail("机器人 App 未配置");
        }
        String token = getTenantAccessToken(appId, appSecret);
        if (!StringUtils.hasText(token)) {
            return SendResult.fail("获取 tenant_access_token 失败");
        }
        JSONObject content = new JSONObject();
        content.put("image_key", imageKey);
        JSONObject req = new JSONObject();
        req.put("receive_id", receiveId);
        req.put("msg_type", "image");
        req.put("content", content.toJSONString());
        try {
            String body = HttpRequest.post(MESSAGES_URL + "?receive_id_type=" + receiveIdType)
                    .header("Authorization", "Bearer " + token)
                    .body(req.toJSONString())
                    .timeout(30000)
                    .execute()
                    .body();
            JSONObject json = JSONObject.parseObject(body);
            if (json == null || json.getIntValue("code") != 0) {
                String msg = json == null ? body : json.getString("msg");
                int code = json == null ? -1 : json.getIntValue("code");
                log.error("飞书发送图片失败 type={} id={}: {}", receiveIdType, receiveId, body);
                return SendResult.fail("飞书错误 " + code + ": " + (StringUtils.hasText(msg) ? msg : body));
            }
            log.info("飞书图片已发送 type={} id={}", receiveIdType, receiveId);
            return SendResult.ok();
        } catch (Exception e) {
            log.error("飞书发送图片异常 type={} id={}", receiveIdType, receiveId, e);
            return SendResult.fail("请求异常: " + e.getMessage());
        }
    }

    /**
     * 上传文件（xlsx 用 file_type=stream），返回 file_key（默认 feishu.app）
     */
    public String uploadFile(byte[] fileBytes, String filename) {
        FeishuProperties.App app = feishuProperties.getApp();
        return uploadFile(app.getId(), app.getSecret(), fileBytes, filename);
    }

    /** 指定应用凭证上传文件 */
    public String uploadFile(String appId, String appSecret, byte[] fileBytes, String filename) {
        if (fileBytes == null || fileBytes.length == 0) {
            return null;
        }
        if (!StringUtils.hasText(appId) || !StringUtils.hasText(appSecret)) {
            log.warn("飞书 app.id / app.secret 未配置，无法上传文件到飞书");
            return null;
        }
        String token = getTenantAccessToken(appId, appSecret);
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
        FeishuProperties.App app = feishuProperties.getApp();
        return sendFileToChat(app.getId(), app.getSecret(), chatId, fileKey);
    }

    /** 指定应用凭证向群发文件 */
    public boolean sendFileToChat(String appId, String appSecret, String chatId, String fileKey) {
        if (!StringUtils.hasText(chatId) || !StringUtils.hasText(fileKey)) {
            return false;
        }
        if (!StringUtils.hasText(appId) || !StringUtils.hasText(appSecret)) {
            return false;
        }
        String token = getTenantAccessToken(appId, appSecret);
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

    /**
     * 向指定群发送纯文本（使用默认 feishu.app）
     */
    public boolean sendTextToChat(String chatId, String text) {
        FeishuProperties.App app = feishuProperties.getApp();
        return sendTextToChat(app.getId(), app.getSecret(), chatId, text);
    }

    /** 指定应用凭证向个人发纯文本（receive_id_type=open_id） */
    public boolean sendTextToOpenId(String appId, String appSecret, String openId, String text) {
        return sendText(appId, appSecret, openId, "open_id", text).isOk();
    }

    /** 同 {@link #sendTextToOpenId}，额外返回飞书错误信息便于排查 */
    public SendResult sendTextToOpenIdDetailed(String appId, String appSecret, String openId, String text) {
        return sendText(appId, appSecret, openId, "open_id", text);
    }

    private boolean sendTextToChatInternal(String appId, String appSecret, String chatId, String text) {
        return sendText(appId, appSecret, chatId, "chat_id", text).isOk();
    }

    /** 指定应用凭证向群发纯文本 */
    public boolean sendTextToChat(String appId, String appSecret, String chatId, String text) {
        return sendTextToChatInternal(appId, appSecret, chatId, text);
    }

    private SendResult sendText(String appId, String appSecret, String receiveId,
                                String receiveIdType, String text) {
        if (!StringUtils.hasText(receiveId) || !StringUtils.hasText(text)) {
            return SendResult.fail("receive_id 或文案为空");
        }
        if (!StringUtils.hasText(appId) || !StringUtils.hasText(appSecret)) {
            log.warn("飞书 app 未配置，无法发文本 receiveIdType={}", receiveIdType);
            return SendResult.fail("机器人 App 未配置");
        }
        String token = getTenantAccessToken(appId, appSecret);
        if (!StringUtils.hasText(token)) {
            return SendResult.fail("获取 tenant_access_token 失败");
        }
        JSONObject content = new JSONObject();
        content.put("text", text);
        JSONObject req = new JSONObject();
        req.put("receive_id", receiveId);
        req.put("msg_type", "text");
        req.put("content", content.toJSONString());
        try {
            String body = HttpRequest.post(MESSAGES_URL + "?receive_id_type=" + receiveIdType)
                    .header("Authorization", "Bearer " + token)
                    .body(req.toJSONString())
                    .timeout(30000)
                    .execute()
                    .body();
            JSONObject json = JSONObject.parseObject(body);
            if (json == null || json.getIntValue("code") != 0) {
                String msg = json == null ? body : json.getString("msg");
                int code = json == null ? -1 : json.getIntValue("code");
                log.error("飞书发送文本失败 type={} id={}: {}", receiveIdType, receiveId, body);
                return SendResult.fail("飞书错误 " + code + ": " + (StringUtils.hasText(msg) ? msg : body));
            }
            log.info("飞书文本已发送 type={} id={}", receiveIdType, receiveId);
            return SendResult.ok();
        } catch (Exception e) {
            log.error("飞书发送文本异常 type={} id={}", receiveIdType, receiveId, e);
            return SendResult.fail("请求异常: " + e.getMessage());
        }
    }

    /** 指定应用凭证向个人发互动卡片（msg_type=interactive；cardJson 为卡片 JSON 字符串） */
    public boolean sendCardToOpenId(String appId, String appSecret, String openId, String cardJson) {
        return sendCardToOpenIdDetailed(appId, appSecret, openId, cardJson).isOk();
    }

    public SendResult sendCardToOpenIdDetailed(String appId, String appSecret, String openId, String cardJson) {
        if (!StringUtils.hasText(openId) || !StringUtils.hasText(cardJson)) {
            return SendResult.fail("open_id 或卡片内容为空");
        }
        if (!StringUtils.hasText(appId) || !StringUtils.hasText(appSecret)) {
            log.warn("飞书 app 未配置，无法发卡片 openId={}", openId);
            return SendResult.fail("机器人 App 未配置");
        }
        String token = getTenantAccessToken(appId, appSecret);
        if (!StringUtils.hasText(token)) {
            return SendResult.fail("获取 tenant_access_token 失败");
        }
        JSONObject req = new JSONObject();
        req.put("receive_id", openId);
        req.put("msg_type", "interactive");
        req.put("content", cardJson);
        try {
            String body = HttpRequest.post(MESSAGES_URL + "?receive_id_type=open_id")
                    .header("Authorization", "Bearer " + token)
                    .body(req.toJSONString())
                    .timeout(30000)
                    .execute()
                    .body();
            JSONObject json = JSONObject.parseObject(body);
            if (json == null || json.getIntValue("code") != 0) {
                String msg = json == null ? body : json.getString("msg");
                int code = json == null ? -1 : json.getIntValue("code");
                String err = StringUtils.hasText(msg) ? msg : body;
                log.error("飞书发送卡片失败 openId={} code={}: {}", openId, code, err);
                return SendResult.fail("飞书错误 " + code + ": " + err);
            }
            log.info("飞书卡片已发送 openId={}", openId);
            return SendResult.ok();
        } catch (Exception e) {
            log.error("飞书发送卡片异常 openId={}", openId, e);
            return SendResult.fail("请求异常: " + e.getMessage());
        }
    }

    /** 该 open_id 不能被当前应用使用（跨应用），应剔除此人而不是让整批失败。 */
    public static boolean unusableOpenIdError(String error) {
        if (!StringUtils.hasText(error)) return false;
        String e = error.toLowerCase();
        return e.contains("cross app") || e.contains("99992361");
    }

    @lombok.Data
    public static class SendResult {
        private boolean ok;
        private String error;

        public static SendResult ok() {
            SendResult r = new SendResult();
            r.ok = true;
            return r;
        }

        public static SendResult fail(String error) {
            SendResult r = new SendResult();
            r.ok = false;
            r.error = error;
            return r;
        }
    }

    /** 向配置的全部目标群发送同一段文本，返回成功群数（默认 feishu.app） */
    public int sendTextToConfiguredChats(String text) {
        if (!StringUtils.hasText(text) || !isConfigured()) {
            return 0;
        }
        List<String> chatIds = listChatIds();
        if (chatIds.isEmpty()) {
            log.warn("飞书无可用群 chat_id，跳过文本发送");
            return 0;
        }
        FeishuProperties.App app = feishuProperties.getApp();
        int sent = 0;
        for (String chatId : chatIds) {
            if (sendTextToChat(app.getId(), app.getSecret(), chatId, text)) {
                sent++;
            }
        }
        return sent;
    }

    /**
     * 用 PMC机器人凭证发文本到其配置群。
     */
    public int sendTextAsPmcBot(String text) {
        if (!StringUtils.hasText(text)) {
            return 0;
        }
        FeishuProperties.Pmc pmc = feishuProperties.getPmc();
        if (pmc == null || !StringUtils.hasText(pmc.getId()) || !StringUtils.hasText(pmc.getSecret())) {
            log.warn("飞书 PMC机器人未配置 app id/secret，跳过发送");
            return 0;
        }
        List<String> chatIds = splitChatIds(pmc.getChatId());
        if (chatIds.isEmpty()) {
            log.warn("飞书 PMC机器人未配置 chat-id，跳过发送");
            return 0;
        }
        int sent = 0;
        for (String chatId : chatIds) {
            if (sendTextToChat(pmc.getId(), pmc.getSecret(), chatId, text)) {
                sent++;
            }
        }
        return sent;
    }

    /** 用 PMC 应用查询群名称 */
    public String fetchChatNameAsPmc(String chatId) {
        FeishuProperties.Pmc pmc = feishuProperties.getPmc();
        if (pmc == null) return null;
        return fetchChatName(pmc.getId(), pmc.getSecret(), chatId);
    }

    public String fetchChatName(String appId, String appSecret, String chatId) {
        if (!StringUtils.hasText(chatId) || !StringUtils.hasText(appId) || !StringUtils.hasText(appSecret)) {
            return null;
        }
        String token = getTenantAccessToken(appId, appSecret);
        if (!StringUtils.hasText(token)) {
            return null;
        }
        try {
            String body = HttpRequest.get(CHATS_URL + "/" + chatId)
                    .header("Authorization", "Bearer " + token)
                    .timeout(15000)
                    .execute()
                    .body();
            JSONObject json = JSONObject.parseObject(body);
            if (json == null || json.getIntValue("code") != 0) {
                return null;
            }
            JSONObject data = json.getJSONObject("data");
            if (data == null) {
                return null;
            }
            String name = data.getString("name");
            if (!StringUtils.hasText(name)) {
                name = data.getString("chat_name");
            }
            return StringUtils.hasText(name) ? name.trim() : null;
        } catch (Exception e) {
            log.debug("查询飞书群名失败 chatId={}: {}", chatId, e.getMessage());
            return null;
        }
    }

    public static List<String> splitChatIds(String raw) {
        List<String> ids = new ArrayList<>();
        if (!StringUtils.hasText(raw)) {
            return ids;
        }
        String[] parts = raw.split("[,，;；\\s]+");
        for (String part : parts) {
            String chatId = part == null ? "" : part.trim();
            if (StringUtils.hasText(chatId) && !ids.contains(chatId)) {
                ids.add(chatId);
            }
        }
        return ids;
    }

    private String getTenantAccessToken(String appId, String appSecret) {
        long now = Instant.now().getEpochSecond();
        CachedToken cached = tokenByAppId.get(appId);
        if (cached != null && now < cached.expireAtEpochSec - 60 && StringUtils.hasText(cached.token)) {
            return cached.token;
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
                log.error("获取飞书 tenant_access_token 失败 appId={}: {}", appId, body);
                return null;
            }
            String token = json.getString("tenant_access_token");
            int expire = json.getIntValue("expire");
            if (!StringUtils.hasText(token)) {
                log.error("飞书 tenant_access_token 为空 appId={}: {}", appId, body);
                return null;
            }
            tokenByAppId.put(appId, new CachedToken(token, now + Math.max(expire, 300)));
            return token;
        } catch (Exception e) {
            log.error("获取飞书 tenant_access_token 异常 appId={}", appId, e);
            return null;
        }
    }
}
