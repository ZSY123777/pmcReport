package com.poi.feishu;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 飞书群机器人通知配置
 */
@Data
@Component
@ConfigurationProperties(prefix = "feishu")
public class FeishuProperties {

    private Webhook webhook = new Webhook();
    private App app = new App();
    private Screenshot screenshot = new Screenshot();
    private Notify notify = new Notify();

    @Data
    public static class Webhook {
        /** 是否启用飞书 Webhook 发送 */
        private boolean enabled = false;
        /** 群自定义机器人 Webhook 地址 */
        private String url = "";
    }

    @Data
    public static class App {
        /** 飞书自建应用 App ID（上传图片拿 image_key） */
        private String id = "";
        /** 飞书自建应用 App Secret */
        private String secret = "";
        /** 可选：指定推送群 chat_id；支持逗号分隔多个；为空则自动取应用已加入的群 */
        private String chatId = "";
    }

    @Data
    public static class Screenshot {
        /** 最新截图本地缓存目录 */
        private String directory = "./data/feishu-screenshots";
    }

    @Data
    public static class Notify {
        private Budget budget = new Budget();
    }

    @Data
    public static class Budget {
        /** 是否启用预算表定时推送 */
        private boolean enabled = false;
        /** Cron 表达式，默认工作日 09:00 */
        private String cron = "0 0 9 * * MON-FRI";
        /** 查询年份，为空则取当前年 */
        private Integer year;
        /** 版本号，为空则取该年最新版本 */
        private String version = "";
    }
}
