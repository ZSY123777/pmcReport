package com.pva.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
@ConfigurationProperties(prefix = "pva.auto-fetch")
public class PvaAutoFetchProperties {

    private boolean enabled = false;
    /** 默认定时：工作日 08:30 */
    private String cron = "0 30 8 * * MON-FRI";
    /** 定时任务写入执行记录的提交人（视为 admin 登录触发） */
    private String defaultTriggerUser = "admin";
    /**
     * 一台常开的 Windows 解密地址，例如 http://10.x.x.x:18765/latest。
     * 任意用户点抓取都由 Linux 来问这台机器，不要求每个同事本机装助手。
     */
    private String windowsDecryptUrl = "";
    private Map<String, Source> sources = new LinkedHashMap<String, Source>();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getCron() {
        return cron;
    }

    public void setCron(String cron) {
        this.cron = cron;
    }

    public String getDefaultTriggerUser() {
        return defaultTriggerUser;
    }

    public void setDefaultTriggerUser(String defaultTriggerUser) {
        this.defaultTriggerUser = defaultTriggerUser;
    }

    public String getWindowsDecryptUrl() {
        return windowsDecryptUrl;
    }

    public void setWindowsDecryptUrl(String windowsDecryptUrl) {
        this.windowsDecryptUrl = windowsDecryptUrl == null ? "" : windowsDecryptUrl;
    }

    public Map<String, Source> getSources() {
        return sources;
    }

    public void setSources(Map<String, Source> sources) {
        this.sources = sources == null ? new LinkedHashMap<String, Source>() : sources;
    }

    public static class Source {
        private boolean enabled = true;
        private String tableKey;
        private String label;
        private String watchDir;
        /** 可用环境变量覆盖 watchDir（Linux 挂载路径等） */
        private String envDirKey;
        private String filePattern = "RD需求汇总*.xlsx";
        /** 命中后跳过，如 RD需求汇总 26.9.07- DP.xlsx */
        private List<String> excludeFilePatterns = new ArrayList<String>();
        private String cron;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getTableKey() {
            return tableKey;
        }

        public void setTableKey(String tableKey) {
            this.tableKey = tableKey;
        }

        public String getLabel() {
            return label;
        }

        public void setLabel(String label) {
            this.label = label;
        }

        public String getWatchDir() {
            return watchDir;
        }

        public void setWatchDir(String watchDir) {
            this.watchDir = watchDir;
        }

        public String getEnvDirKey() {
            return envDirKey;
        }

        public void setEnvDirKey(String envDirKey) {
            this.envDirKey = envDirKey;
        }

        public String getFilePattern() {
            return filePattern;
        }

        public void setFilePattern(String filePattern) {
            this.filePattern = filePattern;
        }

        public List<String> getExcludeFilePatterns() {
            return excludeFilePatterns;
        }

        public void setExcludeFilePatterns(List<String> excludeFilePatterns) {
            this.excludeFilePatterns = excludeFilePatterns == null
                    ? new ArrayList<String>() : excludeFilePatterns;
        }

        public String getCron() {
            return cron;
        }

        public void setCron(String cron) {
            this.cron = cron;
        }

        /**
         * 解密助手的取件类型：空=默认 BOM（RD需求汇总）；material-master=物料主数据。
         * 对应 Windows 解密助手 /latest?kind= 参数；PVA_BOM_DECRYPT_URL 配置不需要变。
         */
        private String decryptKind = "";

        public String getDecryptKind() {
            return decryptKind;
        }

        public void setDecryptKind(String decryptKind) {
            this.decryptKind = decryptKind == null ? "" : decryptKind.trim();
        }

        /**
         * 文件本身是明文（如 SAP 导出的 GBK TSV，扩展名 .xls 的文本）：
         * 不做 zip 检查、不找解密机，Linux/Windows 都直接读。
         */
        private boolean plainText = false;

        public boolean isPlainText() {
            return plainText;
        }

        public void setPlainText(boolean plainText) {
            this.plainText = plainText;
        }

        /**
         * watch-dir 下按日期分层目录（如 SAP相关数据\20261227\）：
         * 先在目录本身找，找不到就在子目录里取修改时间最新的一个接着找。
         */
        private boolean latestSubdir = false;

        public boolean isLatestSubdir() {
            return latestSubdir;
        }

        public void setLatestSubdir(boolean latestSubdir) {
            this.latestSubdir = latestSubdir;
        }
    }
}
