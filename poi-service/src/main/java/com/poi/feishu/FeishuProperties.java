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
    /**
     * 私信个人专用应用（须与 file_vault_user.userid 同源）。
     * 与 PVA 库存私聊、飞书「豆包」等同一套；不要用群推送的 PMC App。
     */
    private Dm dm = new Dm();
    /**
     * 网页飞书授权登录（OAuth 2.0 授权码）。
     * App ID/Secret 未配时回退使用 feishu.dm（须与开发者后台「安全设置 > 重定向 URL」一致）。
     */
    private Oauth oauth = new Oauth();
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
    public static class Dm {
        /** 显示名，如 豆包 */
        private String name = "私信机器人";
        /** 与人员库 open_id 同源的 App ID */
        private String id = "";
        private String secret = "";
    }

    @Data
    public static class Oauth {
        /** 总开关；关闭后登录页不提供飞书入口 */
        private boolean enabled = true;
        /** 显示名；空则用 dm.name */
        private String appName = "";
        /** 专用 App ID；空则回退 feishu.dm.id */
        private String appId = "";
        /** 专用 App Secret；空则回退 feishu.dm.secret */
        private String appSecret = "";
        /**
         * 授权回调地址，必须与飞书开发者后台完全一致。
         * 本地示例：http://127.0.0.1:8091/poi-api/file-vault/auth/feishu/callback
         * 生产示例：https://rdpmc.apps.innolight.com:18888/poi-api/file-vault/auth/feishu/callback
         */
        private String redirectUri = "";
        /**
         * 登录成功后浏览器跳转的前端地址（会附带 feishu_ticket）。
         * 本地默认 /main/；生产可配完整 URL。
         */
        private String frontendSuccessUrl = "/main/";
        /**
         * 飞书登录未匹配到系统账号时，按飞书姓名（规范名）自动写入 file_vault_user。
         * 角色走「全员默认」（portal_user_role 为空时门户按 default 角色解析可见页）。
         */
        private boolean autoCreateVaultUser = true;
    }

    @Data
    public static class Screenshot {
        /** 最新截图本地缓存目录 */
        private String directory = "./data/feishu-screenshots";
    }

    @Data
    public static class Notify {
        /**
         * 门户前端根地址（深链），例如 http://10.162.122.141/main/ 或正式门户 /main/
         * 推送失败告警私信会拼 sysRecords/
         */
        private String linkBase = "";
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
        /**
         * 消息里「打开单据」链接的前端基址，例如 http://localhost:8091/main/
         * 会拼上 ?formId=&formNo=。进门户主页后定位外发泰国，沿用浏览器已有登录，不再单独打开 /outTH/。
         */
        private String formLinkBase = "";
        /**
         * 推送失败时尝试私信告警的人员姓名（逗号分隔），须在推送人库 file_vault_user.username 匹配且填好 userid(open_id)
         */
        private String failAlertNames = "赖金荣";
    }

    @Data
    public static class AgentPush {
        /** 是否启用 Agent 导出成功后推飞书（走原有 app） */
        private boolean enabled = true;
    }
}
