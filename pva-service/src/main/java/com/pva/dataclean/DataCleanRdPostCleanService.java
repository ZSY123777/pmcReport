package com.pva.dataclean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * RD 物料总需求清洗完成后：单线程后台依次执行大替代组同步、RD需求汇总（BN_DemandSummary）导入。
 *
 * <p>不占用上传请求：清洗接口在存档后立刻返回，页面「清洗中」不会等这两步。</p>
 */
@Service
public class DataCleanRdPostCleanService {

    private static final Logger log = LoggerFactory.getLogger(DataCleanRdPostCleanService.class);

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(new ThreadFactory() {
        private final AtomicInteger n = new AtomicInteger();

        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "dc-rd-post-clean-" + n.incrementAndGet());
            t.setDaemon(true);
            return t;
        }
    });

    @Autowired
    private DataCleanAltGroupSyncService altGroupSyncService;

    @Autowired
    private DataCleanDemandSummarySyncService demandSummarySyncService;

    public void scheduleAfterClean(Path cleanedWorkbook, String triggeredBy, String sourceFileName) {
        if (cleanedWorkbook == null || !Files.isRegularFile(cleanedWorkbook)) {
            return;
        }
        if (!DataCleanRdDemandWorkbook.isRdDemandFileName(sourceFileName)) {
            return;
        }
        final String actor = triggeredBy == null ? "" : triggeredBy.trim();
        final String src = sourceFileName;
        EXECUTOR.execute(() -> {
            // 先让上传接口把「清洗完成」返回给页面，再开始整本 POI 导入
            try {
                Thread.sleep(1500L);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                return;
            }
            try {
                int altRows = altGroupSyncService.syncFromFile(cleanedWorkbook, actor, src);
                if (altRows > 0) {
                    log.info("后台大替代组：{} 行，来源={}", altRows, src);
                }
            } catch (Exception ex) {
                log.warn("后台大替代组同步失败 file={}: {}", cleanedWorkbook, ex.toString(), ex);
            }
            try {
                int demandRows = demandSummarySyncService.syncFromFile(cleanedWorkbook, actor, src);
                if (demandRows > 0) {
                    log.info("后台 RD需求汇总：{} 行，来源={}", demandRows, src);
                }
            } catch (Exception ex) {
                log.warn("后台 RD需求汇总同步失败 file={}: {}", cleanedWorkbook, ex.toString(), ex);
            }
        });
    }
}