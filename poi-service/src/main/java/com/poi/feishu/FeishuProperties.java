package com.poi.feishu;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 飞书通知配置：原应用（Agent/导出等）+ 新增 PMC机器人（单据变更）互不影响。
 */
@Data
@Component
@ConfigurationProperties(prefix = "feishu")
public class FeishuProperties {

    private Webhook webhook = new Webhook();
    /** 原有自建应用（Agent 推文件、截图等） */
    private App app = new App();
    /** 新增：PMC机器人（外发单据变更提醒） */
    private Pmc pmc = new Pmc();
    private Screenshot screenshot = new Screenshot();
    private Notify notify = new Notify();
    /** Agent 导出成功后自动推飞书（定时任务 / 查询反馈触发） */
    private AgentPush agentPush = new AgentPush();

    @Data
    public static class Webhook {
        /** 是否启用飞书 Webhook 发送 */
        private boolean enabled = false;
        /** 群自定义机器人 Webhook 地址 */
        private String url = "";
    }

    @Data
    public static class App {
        /** 应用显示名（管理页展示） */
        private String name = "导出推送机器人";
        /** 飞书自建应用 App ID（上传图片拿 image_key） */
        private String id = "";
        /** 飞书自建应用 App Secret */
        private String secret = "";
        /** 可选：指定推送群 chat_id；支持逗号分隔多个；为空则自动取应用已加入的群 */
        private String chatId = "";
    }

    @Data
    public static class Pmc {
        /** 应用显示名（飞书开放平台建议命名为 PMC机器人） */
        private String name = "PMC机器人";
        private String id = "";
        private String secret = "";
        /** 单据提醒推送群，逗号分隔 */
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
        private OutthForm outthForm = new OutthForm();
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

    @Data
    public static class OutthForm {
        /** 外发泰国单据变更是否由 PMC机器人 推飞书群 */
        private boolean enabled = true;
    }

    @Data
    public static class AgentPush {
        /** 是否启用 Agent 导出成功后推飞书（走原有 app） */
        private boolean enabled = true;
    }
}
