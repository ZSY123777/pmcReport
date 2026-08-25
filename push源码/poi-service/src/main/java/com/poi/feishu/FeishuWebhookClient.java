package com.poi.feishu;

import cn.hutool.http.HttpUtil;
import com.alibaba.fastjson.JSONObject;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 飞书群自定义机器人 Webhook 客户端
 */
@Slf4j
@Service
public class FeishuWebhookClient {

    @Autowired
    private FeishuProperties feishuProperties;

    /**
     * 发送纯文本消息到飞书群
     *
     * @return 是否发送成功
     */
    public boolean sendText(String text) {
        FeishuProperties.Webhook webhook = feishuProperties.getWebhook();
        if (!webhook.isEnabled()) {
            log.warn("飞书 Webhook 未启用，跳过发送");
            return false;
        }
        if (!StringUtils.hasText(webhook.getUrl())) {
            log.warn("飞书 Webhook URL 未配置，跳过发送");
            return false;
        }
        if (!StringUtils.hasText(text)) {
            log.warn("飞书消息内容为空，跳过发送");
            return false;
        }

        JSONObject content = new JSONObject();
        content.put("text", text);

        JSONObject body = new JSONObject();
        body.put("msg_type", "text");
        body.put("content", content);

        return postWebhook(webhook.getUrl(), body);
    }

    /**
     * 发送图片消息（需先通过开放平台上传拿到 image_key）
     */
    public boolean sendImage(String imageKey) {
        FeishuProperties.Webhook webhook = feishuProperties.getWebhook();
        if (!webhook.isEnabled() || !StringUtils.hasText(webhook.getUrl())) {
            log.warn("飞书 Webhook 未启用或未配置，跳过发送图片");
            return false;
        }
        if (!StringUtils.hasText(imageKey)) {
            log.warn("飞书 image_key 为空，跳过发送图片");
            return false;
        }

        JSONObject content = new JSONObject();
        content.put("image_key", imageKey);

        JSONObject body = new JSONObject();
        body.put("msg_type", "image");
        body.put("content", content);

        return postWebhook(webhook.getUrl(), body);
    }

    private boolean postWebhook(String url, JSONObject body) {
        try {
            String response = HttpUtil.post(url, body.toJSONString());
            log.info("飞书消息发送完成，响应: {}", response);
            JSONObject json = JSONObject.parseObject(response);
            if (json != null && json.containsKey("code")) {
                return json.getIntValue("code") == 0;
            }
            if (json != null && json.containsKey("StatusCode")) {
                return json.getIntValue("StatusCode") == 0;
            }
            return true;
        } catch (Exception e) {
            log.error("飞书消息发送失败", e);
            return false;
        }
    }
}
