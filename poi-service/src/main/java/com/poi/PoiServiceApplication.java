package com.poi;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.util.TimeZone;

/**
 * POI服务启动类
 * 
 * @author poi-service
 */
@SpringBootApplication
@MapperScan("com.poi.mapper")
@EnableAsync
@EnableScheduling
public class PoiServiceApplication {
    
    @Value("${server.port}")
    private String serverPort;
    
    @Value("${server.servlet.context-path}")
    private String contextPath;
    
    @Value("${app.startup.host:localhost}")
    private String host;
    
    public static void main(String[] args) {
        // 生产服务器 JVM 默认时区常为 UTC：启动即强制全局北京时间，
        // 让 LocalDateTime.now()/new Date()/ZoneId.systemDefault() 与数据库 GETDATE()（北京时间）一致。
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"));
        SpringApplication.run(PoiServiceApplication.class, args);
    }
    
    @EventListener(ApplicationReadyEvent.class)
    public void printStartupInfo() {
        String baseUrl = "http://" + host + ":" + serverPort + contextPath;
        System.out.println("\n========================================");
        System.out.println("   POI服务启动成功！");
        System.out.println("   访问地址: " + baseUrl);
        System.out.println("   数据库: SQL Server (BudgetDB)");
        System.out.println("========================================\n");
    }
}

