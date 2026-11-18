package com.poi.feishu;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * Demand Plan 页面截图推送飞书
 */
@Slf4j
@Service
public class DemandPlanScreenshotNotifyService {

    private static final DateTimeFormatter TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final ZoneId ZONE_BEIJING = ZoneId.of("Asia/Shanghai");

    @Autowired
    private FeishuProperties feishuProperties;

    @Autowired
    private FeishuOpenApiClient feishuOpenApiClient;

    @Autowired
    private FeishuWebhookClient feishuWebhookClient;

    /**
     * 接收前端截图并推送飞书（上传图片拿 image_key，Webhook 发图到群）
     */
    public boolean sendScreenshot(MultipartFile file, String caption) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("截图文件为空");
        }
        byte[] bytes = file.getBytes();
        if (bytes.length > 10 * 1024 * 1024) {
            throw new IllegalArgumentException("截图超过 10MB，请缩小页面或降低清晰度");
        }

        assertAppCredentialsConfigured();

        saveLatest(bytes);

        String title = StringUtils.hasText(caption) ? caption.trim() : "【Demand Plan 页面截图】";
        String timeLine = "推送时间：" + LocalDateTime.now(ZONE_BEIJING).format(TIME_FORMATTER);

        String imageKey = feishuOpenApiClient.uploadImage(bytes, "demand-plan.png");
        if (!StringUtils.hasText(imageKey)) {
            throw new IllegalStateException(
                    "飞书图片上传失败，请检查应用是否已开启机器人能力、开通 im:resource 权限并已发布");
        }

        feishuWebhookClient.sendText(title + "\n" + timeLine);
        if (!feishuWebhookClient.sendImage(imageKey)) {
            throw new IllegalStateException("飞书图片消息发送失败，请检查 Webhook 配置");
        }
        return true;
    }

    private void assertAppCredentialsConfigured() {
        FeishuProperties.App app = feishuProperties.getApp();
        if (!StringUtils.hasText(app.getId()) || !StringUtils.hasText(app.getSecret())) {
            throw new IllegalStateException(
                    "未配置飞书应用凭证，无法发送图片。请在服务器环境变量中设置 FEISHU_APP_ID 和 FEISHU_APP_SECRET");
        }
    }

    public byte[] readLatestScreenshot() throws IOException {
        Path path = resolveLatestPath();
        if (!Files.isRegularFile(path)) {
            return null;
        }
        return Files.readAllBytes(path);
    }

    private void saveLatest(byte[] bytes) throws IOException {
        Path dir = Paths.get(feishuProperties.getScreenshot().getDirectory());
        Files.createDirectories(dir);
        Files.write(resolveLatestPath(), bytes);
    }

    private Path resolveLatestPath() {
        return Paths.get(feishuProperties.getScreenshot().getDirectory(), "demand-plan-latest.png");
    }
}
