package com.poi.schema;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Map;

@Slf4j
@Component
@Order(20)
public class SchemaPatchStartupRunner implements ApplicationRunner {

    @Autowired
    private SchemaPatchService schemaPatchService;

    @Override
    public void run(ApplicationArguments args) {
        try {
            Map<String, Object> result = schemaPatchService.applyPendingOnStartup();
            log.info("启动 schema-patch 结果: {}", result);
        } catch (Exception e) {
            log.error("启动 schema-patch 异常（不影响服务启动）: {}", e.getMessage(), e);
        }
    }
}
