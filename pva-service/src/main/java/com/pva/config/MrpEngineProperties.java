package com.pva.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * MRP Python 引擎路径与超时（计算在 mrp_engine，Java 只编排）。
 */
@Component
@ConfigurationProperties(prefix = "pva.mrp")
public class MrpEngineProperties {

    /** python 可执行文件，默认 python */
    private String python = "python";

    /**
     * mrp_engine 目录（含 run_mrp.py）。相对路径以进程工作目录为基准，
     * 本地一般为 {@code pva-service} 或仓库根。
     */
    private String engineDir = "mrp_engine";

    /** 运算子进程最长等待（毫秒），规划书目标 10 分钟内 */
    private long runTimeoutMs = 600_000L;

    /** selfcheck / init-schema 超时 */
    private long adminTimeoutMs = 120_000L;

    public String getPython() {
        return python;
    }

    public void setPython(String python) {
        this.python = python;
    }

    public String getEngineDir() {
        return engineDir;
    }

    public void setEngineDir(String engineDir) {
        this.engineDir = engineDir;
    }

    public long getRunTimeoutMs() {
        return runTimeoutMs;
    }

    public void setRunTimeoutMs(long runTimeoutMs) {
        this.runTimeoutMs = runTimeoutMs;
    }

    public long getAdminTimeoutMs() {
        return adminTimeoutMs;
    }

    public void setAdminTimeoutMs(long adminTimeoutMs) {
        this.adminTimeoutMs = adminTimeoutMs;
    }
}