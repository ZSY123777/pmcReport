package com.poi.schedule;

import com.poi.schema.SysPortKeepaliveService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 每 5 分钟探测本机端口是否在听。页面只读上次结果，不再跟着刷新现探。
 */
@Slf4j
@Component
public class SysPortKeepaliveJob {

    private final AtomicBoolean running = new AtomicBoolean(false);

    @Autowired
    private SysPortKeepaliveService keepaliveService;

    public void scanOnce() {
        if (!running.compareAndSet(false, true)) {
            log.warn("端口保活：上一轮仍在执行，本轮跳过");
            return;
        }
        try {
            keepaliveService.scanOnce();
        } finally {
            running.set(false);
        }
    }
}
