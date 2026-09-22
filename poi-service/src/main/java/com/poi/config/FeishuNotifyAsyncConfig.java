package com.poi.config;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * 飞书推送独立线程池：与业务请求线程解耦，推送成败不影响原业务事务。
 */
@Configuration
public class FeishuNotifyAsyncConfig {

    @Bean(name = "feishuNotifyExecutor")
    public Executor feishuNotifyExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(200);
        executor.setThreadNamePrefix("feishu-notify-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.initialize();
        return executor;
    }

    /** Outbox 消费心跳：续约 claimed_at，避免慢消费被误回收 */
    @Bean(name = "feishuOutboxHeartbeatScheduler", destroyMethod = "shutdownNow")
    public ScheduledExecutorService feishuOutboxHeartbeatScheduler() {
        return Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "feishu-outbox-hb");
            t.setDaemon(true);
            return t;
        });
    }
}
