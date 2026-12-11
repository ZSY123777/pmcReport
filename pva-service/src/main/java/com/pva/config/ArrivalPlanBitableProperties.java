package com.pva.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "pva.arrival-plan-bitable")
public class ArrivalPlanBitableProperties {

    /** 总开关：false 时定时与手工均不可用 */
    private boolean enabled = true;
    /** 是否跑 8:00 / 12:00 定时（手工提取不受此项影响） */
    private boolean schedulerEnabled = true;
    private String appId = "";
    private String appSecret = "";
    /** 飞书 base token（URL /base/ 后面那段） */
    private String appToken = "";
    private String tableId = "";
    /** 未填 tableId 时按名称解析 */
    private String tableName = "数据表";
    private String fieldPartNo = "料号";
    private String fieldYear = "年份";
    /** 多维表格里特殊处理后的归属区间；入库以该列为准（空时再按到料日期推算） */
    private String fieldPeriod = "归属时间";
    private String fieldArrivalDate = "到料日期";
    private String fieldQuantity = "到料数量";
    private String cronMorning = "0 0 8 * * ?";
    private String cronNoon = "0 0 12 * * ?";
    /** 浏览器打开多维表格用（与 app-token 拼 /base/{token}） */
    private String bitableWebBase = "https://zj-innolight.feishu.cn";
    private final Notify notify = new Notify();

    public static final class Notify {
        private boolean enabled = true;
        private String chatId = "";

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getChatId() {
            return chatId == null ? "" : chatId.trim();
        }

        public void setChatId(String chatId) {
            this.chatId = chatId;
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isSchedulerEnabled() {
        return schedulerEnabled;
    }

    public void setSchedulerEnabled(boolean schedulerEnabled) {
        this.schedulerEnabled = schedulerEnabled;
    }

    public String getAppId() {
        return appId == null ? "" : appId.trim();
    }

    public void setAppId(String appId) {
        this.appId = appId;
    }

    public String getAppSecret() {
        return appSecret == null ? "" : appSecret.trim();
    }

    public void setAppSecret(String appSecret) {
        this.appSecret = appSecret;
    }

    public String getAppToken() {
        return appToken == null ? "" : appToken.trim();
    }

    public void setAppToken(String appToken) {
        this.appToken = appToken;
    }

    public String getTableId() {
        return tableId == null ? "" : tableId.trim();
    }

    public void setTableId(String tableId) {
        this.tableId = tableId;
    }

    public String getTableName() {
        return tableName == null ? "" : tableName.trim();
    }

    public void setTableName(String tableName) {
        this.tableName = tableName;
    }

    public String getFieldPartNo() {
        return fieldPartNo == null ? "料号" : fieldPartNo.trim();
    }

    public void setFieldPartNo(String fieldPartNo) {
        this.fieldPartNo = fieldPartNo;
    }

    public String getFieldYear() {
        return fieldYear == null ? "年份" : fieldYear.trim();
    }

    public void setFieldYear(String fieldYear) {
        this.fieldYear = fieldYear;
    }

    public String getFieldPeriod() {
        return fieldPeriod == null ? "归属时间" : fieldPeriod.trim();
    }

    public void setFieldPeriod(String fieldPeriod) {
        this.fieldPeriod = fieldPeriod;
    }

    public String getFieldArrivalDate() {
        return fieldArrivalDate == null ? "到料日期" : fieldArrivalDate.trim();
    }

    public void setFieldArrivalDate(String fieldArrivalDate) {
        this.fieldArrivalDate = fieldArrivalDate;
    }

    public String getFieldQuantity() {
        return fieldQuantity == null ? "到料数量" : fieldQuantity.trim();
    }

    public void setFieldQuantity(String fieldQuantity) {
        this.fieldQuantity = fieldQuantity;
    }

    public String getCronMorning() {
        return cronMorning == null ? "0 0 8 * * ?" : cronMorning.trim();
    }

    public void setCronMorning(String cronMorning) {
        this.cronMorning = cronMorning;
    }

    public String getCronNoon() {
        return cronNoon == null ? "0 0 12 * * ?" : cronNoon.trim();
    }

    public void setCronNoon(String cronNoon) {
        this.cronNoon = cronNoon;
    }

    public Notify getNotify() {
        return notify;
    }

    public boolean isFeishuConfigured() {
        return !getAppId().isEmpty() && !getAppSecret().isEmpty() && !getAppToken().isEmpty();
    }

    public String getBitableWebBase() {
        return bitableWebBase == null ? "https://zj-innolight.feishu.cn" : bitableWebBase.trim();
    }

    public void setBitableWebBase(String bitableWebBase) {
        this.bitableWebBase = bitableWebBase;
    }

    /** 页面「同步来源」跳转链接 */
    public String sourceUrl() {
        if (getAppToken().isEmpty()) {
            return "";
        }
        String base = getBitableWebBase().replaceAll("/+$", "");
        return base + "/base/" + getAppToken() + "?from=from_copylink";
    }
}