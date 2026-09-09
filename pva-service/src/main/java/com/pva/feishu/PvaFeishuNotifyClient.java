package com.pva.feishu;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.lark.oapi.Client;
import com.lark.oapi.service.im.v1.model.CreateMessageReq;
import com.lark.oapi.service.im.v1.model.CreateMessageReqBody;
import com.lark.oapi.service.im.v1.model.CreateMessageResp;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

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

    private final ObjectMapper objectMapper;
    private final ConcurrentHashMap<String, Client> clients = new ConcurrentHashMap<String, Client>();

    public PvaFeishuNotifyClient(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public boolean sendTextToChat(String appId, String appSecret, String chatId, String text) {
        return sendText(appId, appSecret, "chat_id", chatId, text);
    }

    /** 私信用户（receive_id 为 open_id）。 */
    public boolean sendTextToUser(String appId, String appSecret, String openId, String text) {
        return sendText(appId, appSecret, "open_id", openId, text);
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
        Set<String> oldNames = mcDisplayNames(oldMc);
        Set<String> newNames = mcDisplayNames(newMc);
        Set<String> added = new LinkedHashSet<String>();
        for (String name : newNames) {
            if (!containsName(oldNames, name)) {
                added.add(name);
            }
        }
        if (!added.isEmpty()) {
            return added;
        }
        String primary = primaryMcName(newMc);
        if (!primary.isEmpty()) {
            added.add(primary);
        }
        return added;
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
