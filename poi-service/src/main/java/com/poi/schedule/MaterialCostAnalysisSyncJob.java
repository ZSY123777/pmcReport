package com.poi.schedule;

import com.poi.service.MaterialCostService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 扫描还没写入物耗的分析汇总-PDM 月份，解析后入库。页面只打开已解析结果。
 */
@Slf4j
@Component
public class MaterialCostAnalysisSyncJob {

    private final AtomicBoolean running = new AtomicBoolean(false);

    @Autowired
    private MaterialCostService materialCostService;

    public void scanOnce() {
        if (!running.compareAndSet(false, true)) {
            log.warn("物耗分析汇总预解析：上一轮仍在执行，本轮跳过");
            return;
        }
        try {
            materialCostService.syncUnparsedAnalysisSummaries();
        } finally {
            running.set(false);
        }
    }
}
