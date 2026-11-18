package com.poi.feishu;

import com.poi.service.ExcelFileService;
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
import java.util.List;

/**
 * LPlan 导出 Excel 推送飞书群
 */
@Slf4j
@Service
public class LPlanExportNotifyService {

    private static final DateTimeFormatter TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final ZoneId ZONE_BEIJING = ZoneId.of("Asia/Shanghai");
    private static final String LATEST_NAME = "lplan-export-latest.xlsx";

    @Autowired
    private FeishuProperties feishuProperties;

    @Autowired
    private FeishuOpenApiClient feishuOpenApiClient;

    @Autowired
    private FeishuWebhookClient feishuWebhookClient;

    @Autowired
    private ExcelFileService excelFileService;

    public boolean sendUploadedExport(MultipartFile file, String caption) throws Exception {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("导出文件为空");
        }
        String filename = file.getOriginalFilename();
        if (!StringUtils.hasText(filename)) {
            filename = "LPlan导出.xlsx";
        }
        return sendBytes(file.getBytes(), filename, caption);
    }

    public boolean sendGeneratedExport(Integer year, String caption) throws Exception {
        int y = year != null ? year : LocalDateTime.now().getYear();
        byte[] bytes = excelFileService.exportLplanSheetsWorkbook(y);
        String filename = "LPlan_全部数据_" + y + "_" + System.currentTimeMillis() + ".xlsx";
        String title = StringUtils.hasText(caption) ? caption : "【LPlan 导出】" + y + "年";
        return sendBytes(bytes, filename, title);
    }

    public byte[] readLatestExport() throws IOException {
        Path path = resolveLatestPath();
        if (!Files.isRegularFile(path)) {
            return null;
        }
        return Files.readAllBytes(path);
    }

    public boolean sendExcel(byte[] bytes, String filename, String caption) throws IOException {
        return sendBytes(bytes, filename, caption);
    }

    private boolean sendBytes(byte[] bytes, String filename, String caption) throws IOException {
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("导出文件为空");
        }
        if (bytes.length > 28 * 1024 * 1024) {
            throw new IllegalArgumentException("导出文件超过 28MB，飞书无法发送，请缩小年份范围后再试");
        }
        FeishuProperties.App app = feishuProperties.getApp();
        if (!StringUtils.hasText(app.getId()) || !StringUtils.hasText(app.getSecret())) {
            throw new IllegalStateException("未配置飞书应用凭证 FEISHU_APP_ID / FEISHU_APP_SECRET");
        }

        saveLatest(bytes);

        String title = StringUtils.hasText(caption) ? caption.trim() : "【LPlan 导出】";
        String text = title + "\n文件：" + filename + "\n大小：" + (bytes.length / 1024) + " KB\n推送时间："
                + LocalDateTime.now(ZONE_BEIJING).format(TIME_FORMATTER);
        feishuWebhookClient.sendText(text);

        String fileKey = feishuOpenApiClient.uploadFile(bytes, filename);
        if (!StringUtils.hasText(fileKey)) {
            throw new IllegalStateException(
                    "飞书文件上传失败，请确认应用已开通 im:file 权限并发布");
        }
        List<String> chatIds = feishuOpenApiClient.listChatIds();
        if (chatIds.isEmpty()) {
            throw new IllegalStateException(
                    "未找到可推送的飞书群。请把自建应用机器人拉进与自定义机器人相同的群，并开通 im:chat / im:message 权限后发布");
        }
        int sent = 0;
        for (String chatId : chatIds) {
            if (feishuOpenApiClient.sendFileToChat(chatId, fileKey)) {
                sent++;
            }
        }
        if (sent < 1) {
            throw new IllegalStateException("飞书文件消息发送失败，请检查应用是否已在目标群中");
        }
        log.info("LPlan 导出已推送飞书 filename={} chats={}", filename, sent);
        return true;
    }

    private void saveLatest(byte[] bytes) throws IOException {
        Path dir = Paths.get(feishuProperties.getScreenshot().getDirectory());
        Files.createDirectories(dir);
        Files.write(resolveLatestPath(), bytes);
    }

    private Path resolveLatestPath() {
        return Paths.get(feishuProperties.getScreenshot().getDirectory(), LATEST_NAME);
    }
}
