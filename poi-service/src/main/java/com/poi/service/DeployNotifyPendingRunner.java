package com.poi.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Ubuntu 正式环境：消费 deploy-notify-pending.json（ubuntu-run 部署后落盘），启动后补发部署私信。
 */
@Slf4j
@Component
public class DeployNotifyPendingRunner implements ApplicationRunner {

    @Autowired
    private DeployNotifyConfigService deployNotifyConfigService;

    @Override
    public void run(ApplicationArguments args) {
        Thread t = new Thread(() -> {
            try {
                // 等 Feishu / DB 就绪
                Thread.sleep(8_000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            try {
                deployNotifyConfigService.consumePendingNotifyIfAny();
            } catch (Exception e) {
                log.warn("消费部署私信 pending 失败: {}", e.getMessage());
            }
        }, "deploy-notify-pending");
        t.setDaemon(true);
        t.start();
    }
}
