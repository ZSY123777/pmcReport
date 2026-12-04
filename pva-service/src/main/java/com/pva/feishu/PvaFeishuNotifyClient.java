package com.pva.feishu;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.lark.oapi.Client;
import com.lark.oapi.service.im.v1.model.CreateMessageReq;
import com.lark.oapi.service.im.v1.model.CreateMessageReqBody;
import com.lark.oapi.service.im.v1.model.CreateMessageResp;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 飞书群消息（PVA 库存项目 MC 变更提醒），使用官方 SDK 发送。
 */
@Component
public class PvaFeishuNotifyClient {

    private static final Logger log = LoggerFactory.getLogger(PvaFeishuNotifyClient.class);
    private static final String TOKEN_URL =
            "https://open.feishu.cn/open-apis/auth/v3/tenant_access_token/internal";
    private static final String FILE_URL =
            "https://open.feishu.cn/open-apis/im/v1/files";
    private static final String IMAGE_URL =
            "https://open.feishu.cn/open-apis/im/v1/images";

    private final ObjectMapper objectMapper;
    private final RestTemplate restTemplate;
    private final ConcurrentHashMap<String, Client> clients = new ConcurrentHashMap<String, Client>();
    private final ConcurrentHashMap<String, CachedTenantToken> tenantTokens =
            new ConcurrentHashMap<String, CachedTenantToken>();

    public PvaFeishuNotifyClient(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(30_000);
        factory.setReadTimeout(60_000);
        this.restTemplate = new RestTemplate(factory);
    }

    public boolean sendTextToChat(String appId, String appSecret, String chatId, String text) {
        return sendText(appId, appSecret, "chat_id", chatId, text);
    }

    /** 私信用户（receive_id 为 open_id）。 */
    public boolean sendTextToUser(String appId, String appSecret, String openId, String text) {
        return sendText(appId, appSecret, "open_id", openId, text);
    }

    /** 上传 xlsx 等二进制，返回 file_key（需 im:file 权限）。 */
    public String uploadImFile(String appId, String appSecret, byte[] fileBytes, String filename) {
        if (fileBytes == null || fileBytes.length == 0 || isBlank(appId) || isBlank(appSecret)) {
            return "";
        }
        String token = tenantAccessToken(appId, appSecret);
        if (token.isEmpty()) {
            return "";
        }
        final String safeName = isBlank(filename) ? "export.xlsx" : filename.trim();
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<String, Object>();
        body.add("file_type", "stream");
        body.add("file_name", safeName);
        body.add("file", new ByteArrayResource(fileBytes) {
            @Override
            public String getFilename() {
                return safeName;
            }
        });
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        headers.setBearerAuth(token);
        try {
            ResponseEntity<String> resp = restTemplate.postForEntity(
                    FILE_URL, new HttpEntity<MultiValueMap<String, Object>>(body, headers), String.class);
            JsonNode root = objectMapper.readTree(resp.getBody());
            if (root == null || root.path("code").asInt(-1) != 0) {
                log.warn("飞书上传文件失败: {}", resp.getBody());
                return "";
            }
            String fileKey = root.path("data").path("file_key").asText("");
            if (fileKey.isEmpty()) {
                log.warn("飞书上传文件未返回 file_key: {}", resp.getBody());
                return "";
            }
            log.info("飞书文件上传成功 file_key={} name={}", fileKey, safeName);
            return fileKey;
        } catch (Exception ex) {
            log.warn("飞书上传文件异常 name={}: {}", safeName, ex.getMessage());
            return "";
        }
    }

    /** 私信用户发送文件消息（receive_id 为 open_id）。 */
    public boolean sendFileToUser(String appId, String appSecret, String openId, String fileKey) {
        return sendFile(appId, appSecret, "open_id", openId, fileKey);
    }

    /** 向群发送文件消息（receive_id 为 chat_id）。 */
    public boolean sendFileToChat(String appId, String appSecret, String chatId, String fileKey) {
        return sendFile(appId, appSecret, "chat_id", chatId, fileKey);
    }

    /** 上传 PNG/JPEG，返回 image_key（需 im:image 权限）。 */
    public String uploadImImage(String appId, String appSecret, byte[] imageBytes, String filename) {
        if (imageBytes == null || imageBytes.length == 0 || isBlank(appId) || isBlank(appSecret)) {
            return "";
        }
        String token = tenantAccessToken(appId, appSecret);
        if (token.isEmpty()) {
            return "";
        }
        final String safeName = isBlank(filename) ? "inventory-change.png" : filename.trim();
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<String, Object>();
        body.add("image_type", "message");
        body.add("image", new ByteArrayResource(imageBytes) {
            @Override
            public String getFilename() {
                return safeName;
            }
        });
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        headers.setBearerAuth(token);
        try {
            ResponseEntity<String> resp = restTemplate.postForEntity(
                    IMAGE_URL, new HttpEntity<MultiValueMap<String, Object>>(body, headers), String.class);
            JsonNode root = objectMapper.readTree(resp.getBody());
            if (root == null || root.path("code").asInt(-1) != 0) {
                log.warn("飞书上传图片失败: {}", resp.getBody());
                return "";
            }
            String imageKey = root.path("data").path("image_key").asText("");
            if (imageKey.isEmpty()) {
                log.warn("飞书上传图片未返回 image_key: {}", resp.getBody());
                return "";
            }
            log.info("飞书图片上传成功 image_key={} name={}", imageKey, safeName);
            return imageKey;
        } catch (Exception ex) {
            log.warn("飞书上传图片异常 name={}: {}", safeName, ex.getMessage());
            return "";
        }
    }

    /** 私信用户发送图片消息（receive_id 为 open_id）。 */
    public boolean sendImageToUser(String appId, String appSecret, String openId, String imageKey) {
        return sendImage(appId, appSecret, "open_id", openId, imageKey);
    }

    private boolean sendImage(String appId, String appSecret, String receiveIdType, String receiveId, String imageKey) {
        if (isBlank(appId) || isBlank(appSecret) || isBlank(receiveId) || isBlank(imageKey)) {
            return false;
        }
        try {
            Client client = clients.computeIfAbsent(appId, id -> Client.newBuilder(id, appSecret).build());
            ObjectNode content = objectMapper.createObjectNode();
            content.put("image_key", imageKey.trim());
            CreateMessageReq req = CreateMessageReq.newBuilder()
                    .receiveIdType(receiveIdType)
                    .createMessageReqBody(CreateMessageReqBody.newBuilder()
                            .receiveId(receiveId.trim())
                            .msgType("image")
                            .content(objectMapper.writeValueAsString(content))
                            .build())
                    .build();
            CreateMessageResp resp = client.im().message().create(req);
            if (resp == null || !resp.success()) {
                log.warn("飞书图片发送失败 type={} receiveId={} code={} msg={}",
                        receiveIdType,
                        receiveId,
                        resp == null ? -1 : resp.getCode(),
                        resp == null ? "" : resp.getMsg());
                return false;
            }
            log.info("飞书图片已发送 type={} receiveId={}", receiveIdType, receiveId);
            return true;
        } catch (Exception ex) {
            log.warn("飞书图片发送异常 type={} receiveId={}: {}", receiveIdType, receiveId, ex.getMessage());
            return false;
        }
    }

    private boolean sendFile(String appId, String appSecret, String receiveIdType, String receiveId, String fileKey) {
        if (isBlank(appId) || isBlank(appSecret) || isBlank(receiveId) || isBlank(fileKey)) {
            return false;
        }
        try {
            Client client = clients.computeIfAbsent(appId, id -> Client.newBuilder(id, appSecret).build());
            ObjectNode content = objectMapper.createObjectNode();
            content.put("file_key", fileKey.trim());
            CreateMessageReq req = CreateMessageReq.newBuilder()
                    .receiveIdType(receiveIdType)
                    .createMessageReqBody(CreateMessageReqBody.newBuilder()
                            .receiveId(receiveId.trim())
                            .msgType("file")
                            .content(objectMapper.writeValueAsString(content))
                            .build())
                    .build();
            CreateMessageResp resp = client.im().message().create(req);
            if (resp == null || !resp.success()) {
                log.warn("飞书文件发送失败 type={} receiveId={} code={} msg={}",
                        receiveIdType,
                        receiveId,
                        resp == null ? -1 : resp.getCode(),
                        resp == null ? "" : resp.getMsg());
                return false;
            }
            log.info("飞书文件已发送 type={} receiveId={}", receiveIdType, receiveId);
            return true;
        } catch (Exception ex) {
            log.warn("飞书文件发送异常 type={} receiveId={}: {}", receiveIdType, receiveId, ex.getMessage());
            return false;
        }
    }

    public RestTemplate sharedRestTemplate() {
        return restTemplate;
    }

    public String tenantAccessTokenPublic(String appId, String appSecret) {
        return tenantAccessToken(appId, appSecret);
    }

    private String tenantAccessToken(String appId, String appSecret) {
        long nowSec = System.currentTimeMillis() / 1000L;
        CachedTenantToken cached = tenantTokens.get(appId);
        if (cached != null && nowSec < cached.expireAtEpochSec - 60 && !cached.token.isEmpty()) {
            return cached.token;
        }
        try {
            ObjectNode req = objectMapper.createObjectNode();
            req.put("app_id", appId.trim());
            req.put("app_secret", appSecret.trim());
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            ResponseEntity<String> resp = restTemplate.postForEntity(
                    TOKEN_URL, new HttpEntity<String>(objectMapper.writeValueAsString(req), headers), String.class);
            JsonNode root = objectMapper.readTree(resp.getBody());
            if (root == null || root.path("code").asInt(-1) != 0) {
                log.warn("获取飞书 tenant_access_token 失败 appId={}: {}", appId, resp.getBody());
                return "";
            }
            String token = root.path("tenant_access_token").asText("");
            int expire = root.path("expire").asInt(7200);
            if (token.isEmpty()) {
                return "";
            }
            tenantTokens.put(appId, new CachedTenantToken(token, nowSec + Math.max(expire, 300)));
            return token;
        } catch (Exception ex) {
            log.warn("获取飞书 tenant_access_token 异常 appId={}: {}", appId, ex.getMessage());
            return "";
        }
    }

    private static final class CachedTenantToken {
        private final String token;
        private final long expireAtEpochSec;

        private CachedTenantToken(String token, long expireAtEpochSec) {
            this.token = token;
            this.expireAtEpochSec = expireAtEpochSec;
        }
    }

    private boolean sendText(String appId, String appSecret, String receiveIdType, String receiveId, String text) {
        if (isBlank(appId) || isBlank(appSecret) || isBlank(receiveId) || isBlank(text)) {
            return false;
        }
        try {
            Client client = clients.computeIfAbsent(appId, id -> Client.newBuilder(id, appSecret).build());
            ObjectNode content = objectMapper.createObjectNode();
            content.put("text", text);
            CreateMessageReq req = CreateMessageReq.newBuilder()
                    .receiveIdType(receiveIdType)
                    .createMessageReqBody(CreateMessageReqBody.newBuilder()
                            .receiveId(receiveId.trim())
                            .msgType("text")
                            .content(objectMapper.writeValueAsString(content))
                            .build())
                    .build();
            CreateMessageResp resp = client.im().message().create(req);
            if (resp == null || !resp.success()) {
                log.warn("飞书发送失败 type={} receiveId={} code={} msg={} logId={}",
                        receiveIdType,
                        receiveId,
                        resp == null ? -1 : resp.getCode(),
                        resp == null ? "" : resp.getMsg(),
                        resp == null ? "" : resp.getRequestId());
                return false;
            }
            log.info("飞书消息已发送 type={} receiveId={}", receiveIdType, receiveId);
            return true;
        } catch (Exception ex) {
            log.warn("飞书发送异常 type={} receiveId={}: {}", receiveIdType, receiveId, ex.getMessage());
            return false;
        }
    }

    /** 比较 MC 负责人是否变化（支持多人、逗号/顿号分隔）。 */
    public static boolean mcHolderChanged(String oldMc, String newMc) {
        Set<String> oldSet = mcTokens(oldMc);
        Set<String> newSet = mcTokens(newMc);
        if (newSet.isEmpty()) {
            return false;
        }
        if (oldSet.isEmpty()) {
            return true;
        }
        return !oldSet.equals(newSet);
    }

    /** 展示用：取新 MC 第一个负责人姓名（保留原文大小写）。 */
    public static String primaryMcName(String mc) {
        if (mc == null) {
            return "";
        }
        String raw = mc.trim();
        if (raw.isEmpty() || "NA".equalsIgnoreCase(raw)) {
            return "";
        }
        for (String part : raw.split("[,，、;/；]")) {
            String name = part == null ? "" : part.trim();
            if (!name.isEmpty() && !"NA".equalsIgnoreCase(name)) {
                return name;
            }
        }
        return raw;
    }

    /** 解析配置：姓名=open_id，逗号分隔。 */
    public static Map<String, String> parseAtMentions(String raw) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        if (raw == null || raw.trim().isEmpty()) {
            return out;
        }
        for (String part : raw.split("[,，]")) {
            String item = part == null ? "" : part.trim();
            if (item.isEmpty()) {
                continue;
            }
            int eq = item.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String name = item.substring(0, eq).trim();
            String openId = item.substring(eq + 1).trim();
            if (!name.isEmpty() && !openId.isEmpty()) {
                out.put(name.toLowerCase(Locale.ROOT), openId);
            }
        }
        return out;
    }

    public static String resolveOpenId(String mcName, Map<String, String> mentionsByLowerName) {
        if (mcName == null || mcName.trim().isEmpty() || mentionsByLowerName == null) {
            return "";
        }
        String openId = mentionsByLowerName.get(mcName.trim().toLowerCase(Locale.ROOT));
        return openId == null ? "" : openId.trim();
    }

    /** 有 open_id 时发飞书真艾特，否则退回纯文本 @姓名。 */
    public static String formatMcAt(String mcName, Map<String, String> mentionsByLowerName) {
        if (mcName == null || mcName.trim().isEmpty()) {
            return "@—";
        }
        String name = mcName.trim();
        String openId = mentionsByLowerName == null ? null : mentionsByLowerName.get(name.toLowerCase(Locale.ROOT));
        if (!isBlank(openId)) {
            return "<at user_id=\"" + openId.trim() + "\">" + name + "</at>";
        }
        return "@" + name;
    }

    /** 展示用：MC 负责人姓名列表（保留原文、去重）。 */
    public static Set<String> mcDisplayNames(String mc) {
        Set<String> out = new LinkedHashSet<String>();
        if (mc == null) {
            return out;
        }
        String raw = mc.trim();
        if (raw.isEmpty() || "NA".equalsIgnoreCase(raw)) {
            return out;
        }
        for (String part : raw.split("[,，、;/；]")) {
            String name = part == null ? "" : part.trim();
            if (!name.isEmpty() && !"NA".equalsIgnoreCase(name)) {
                out.add(name);
            }
        }
        return out;
    }

    /** 项目改到新 MC 后，需要通知的新增负责人（相对旧 MC）。 */
    public static Set<String> mcNamesToNotify(String oldMc, String newMc) {
        return holderNamesToNotify(oldMc, newMc);
    }

    /** 项目改到新 PC 后，需要通知的新 PC（相对旧 PC，规则同 MC）。 */
    public static Set<String> pcNamesToNotify(String oldPc, String newPc) {
        return holderNamesToNotify(oldPc, newPc);
    }

    /** 项目变更私信收件人：新 MC + 新 PC，同一人只保留一条。 */
    public static Set<String> projectChangeRecipientNames(String oldMc, String newMc, String oldPc, String newPc) {
        return projectChangeRecipientNamesForKind(null, false, oldMc, newMc, oldPc, newPc);
    }

    /**
     * 按物料分类决定收件人：库存原材料→MC；成品/半成品→PC；
     * OPO 原材料与 PIC→MC，成品/半成品→PC。
     */
    public static Set<String> projectChangeRecipientNamesForKind(String stockKind, boolean opoContext,
                                                                 String oldMc, String newMc,
                                                                 String oldPc, String newPc) {
        Set<String> out = new LinkedHashSet<String>();
        if (com.pva.excel.PvaStockKind.notifyMcForProjectChange(stockKind, opoContext)) {
            mergeRecipientNames(out, projectChangeTargetHolders(newMc));
        }
        if (com.pva.excel.PvaStockKind.notifyPcForProjectChange(stockKind, opoContext)) {
            mergeRecipientNames(out, projectChangeTargetHolders(newPc));
        }
        return out;
    }

    /** 项目变更后通知变更后项目上的 MC/PC 负责人（不限于负责人字符串 diff）。 */
    private static Set<String> projectChangeTargetHolders(String holderField) {
        Set<String> names = mcDisplayNames(holderField);
        if (!names.isEmpty()) {
            return names;
        }
        Set<String> fallback = new LinkedHashSet<String>();
        String primary = primaryMcName(holderField);
        if (!primary.isEmpty()) {
            fallback.add(primary);
        }
        return fallback;
    }

    private static Set<String> holderNamesToNotify(String oldHolder, String newHolder) {
        Set<String> oldNames = mcDisplayNames(oldHolder);
        Set<String> newNames = mcDisplayNames(newHolder);
        Set<String> added = new LinkedHashSet<String>();
        for (String name : newNames) {
            if (!containsName(oldNames, name)) {
                added.add(name);
            }
        }
        if (!added.isEmpty()) {
            return added;
        }
        String primary = primaryMcName(newHolder);
        if (!primary.isEmpty()) {
            added.add(primary);
        }
        return added;
    }

    private static void mergeRecipientNames(Set<String> into, Set<String> names) {
        if (into == null || names == null) {
            return;
        }
        for (String name : names) {
            if (name == null || name.trim().isEmpty()) {
                continue;
            }
            if (!containsName(into, name)) {
                into.add(name.trim());
            }
        }
    }

    public static String formatMcAtList(Set<String> mcNames, Map<String, String> mentionsByLowerName) {
        if (mcNames == null || mcNames.isEmpty()) {
            return "@—";
        }
        StringBuilder sb = new StringBuilder();
        for (String name : mcNames) {
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(formatMcAt(name, mentionsByLowerName));
        }
        return sb.toString();
    }

    private static boolean containsName(Set<String> names, String target) {
        if (names == null || target == null) {
            return false;
        }
        String key = target.trim().toLowerCase(Locale.ROOT);
        for (String name : names) {
            if (name != null && name.trim().toLowerCase(Locale.ROOT).equals(key)) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> mcTokens(String mc) {
        Set<String> out = new LinkedHashSet<String>();
        if (mc == null) {
            return out;
        }
        String raw = mc.trim();
        if (raw.isEmpty() || "NA".equalsIgnoreCase(raw)) {
            return out;
        }
        for (String part : raw.split("[,，、;/；]")) {
            String name = part == null ? "" : part.trim();
            if (!name.isEmpty() && !"NA".equalsIgnoreCase(name)) {
                out.add(name.toLowerCase());
            }
        }
        return out;
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
