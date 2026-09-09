package com.poi.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

/**
 * 瓶颈集成长任务线程池：与 Tomcat 请求线程分离，避免集成期间阻塞进度轮询等接口。
 * 堆内存充足时可允许最多 2 路并行集成；仍勿盲目再抬高，以免两份大 workbook 抢堆。
 */
@Configuration
public class BottleneckIntegrateAsyncConfig {

    @Bean(name = "bottleneckIntegrateExecutor")
    public Executor bottleneckIntegrateExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(2);
        executor.setThreadNamePrefix("bottleneck-integrate-");
        executor.initialize();
        return executor;
    }
}
