package com.pva;

import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.util.IOUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.util.TimeZone;

@SpringBootApplication
@EnableScheduling
public class PvaServiceApplication {

    @Value("${server.port}")
    private String serverPort;

    @Value("${server.servlet.context-path}")
    private String contextPath;

    @Value("${app.startup.host:localhost}")
    private String host;

    static {
        ZipSecureFile.setMinInflateRatio(0.001);
        // 大 xlsx（如 RD 需求汇总）单条记录可超过 512MB；用 MAX_VALUE（勿写 2*1024^3，会 int 溢出成负数）
        IOUtils.setByteArrayMaxOverride(Integer.MAX_VALUE);
    }

    public static void main(String[] args) {
        // 与 poi-service 一致：生产 JVM 常为 UTC，强制北京时间避免业务时间偏 8 小时
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"));
        SpringApplication.run(PvaServiceApplication.class, args);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void printStartupInfo() {
        String baseUrl = "http://" + host + ":" + serverPort + contextPath;
        System.out.println("\n========================================");
        System.out.println("   PVA 原始表导入服务启动成功");
        System.out.println("   访问地址: " + baseUrl);
        System.out.println("   健康检查: " + baseUrl + "/health");
        System.out.println("   数据库: SQL Server (ProjMTR)");
        System.out.println("========================================\n");
    }
}
