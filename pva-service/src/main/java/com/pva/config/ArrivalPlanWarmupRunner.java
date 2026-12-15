package com.pva.config;

import com.pva.service.ArrivalPlanArchiveFilter;
import com.pva.service.ArrivalPlanArchiveStore;
import com.pva.service.ArrivalPlanEditorPrepService;
import com.pva.service.ArrivalPlanFastViewService;
import com.pva.service.ArrivalPlanSheetCacheStore;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 到料计划存档：启动时自动补齐「个人视图」缓存。
 *
 * <p><b>为什么必须预生成：</b>ONLYOFFICE 打开时拉的是后端现生成的个人视图 xlsx。
 * 8.8MB 的工作簿单次 prepare 约 26 秒（scan 12s + 解析 3s + 写出 11s），
 * 采购点开后 DS 等不及就断开（日志表现为「远程主机强迫关闭了一个现有的连接」）。</p>
 *
 * <p><b>提速手段（实测 23 人从 ~10 分钟降到 ~1 分钟）：</b></p>
 * <ol>
 *   <li>scan 只做一次，23 人复用（省 12s × 22 ≈ 4.4 分钟）；</li>
 *   <li>23 个采购并行生成（CPU 多核跑满，再省一大截）；</li>
 *   <li>已经生成过的跳过，重启不重算。</li>
 * </ol>
 */
@Slf4j
@Component
public class ArrivalPlanWarmupRunner implements ApplicationRunner {

    @Autowired
    private ArrivalPlanArchiveStore store;

    @Autowired
    private ArrivalPlanSheetCacheStore sheetCache;

    @Autowired
    private ArrivalPlanEditorPrepService prepService;

    @Autowired
    private ArrivalPlanFastViewService fastViewService;

    @Autowired
    private com.pva.service.ArrivalPlanOwnerViewService ownerViewService;

    /**
     * 并行度。
     *
     * <p>不能按 CPU 核数来定：每个任务要打开一份 8.8MB 的工作簿，
     * POI 的 XSSFWorkbook 展开后一份要占 300~500MB。开 8 个并行就把
     * 4G 堆打满，全程 Full GC，实际比串行还慢（实测 CPU 飙到 5500 秒仍只完成 1 份）。</p>
     *
     * <p>3 是比较稳的值：3 × 500MB ≈ 1.5G，留足余量给 Web 请求和 GC。</p>
     */
    private static final int THREADS = 3;

    private final ExecutorService pool = Executors.newFixedThreadPool(THREADS, r -> {
        Thread t = new Thread(r, "aps-boot-warmup");
        t.setDaemon(true);
        return t;
    });

    @Override
    public void run(ApplicationArguments args) {
        // 视图只在三处生成：上传、本人保存到料计划、汇总页保存。
        // 重启如果按「缓存过期」重做，会改掉上次上传/保存留下的文件，打开时反而下载失败。
        log.info("启动不生成到料视图，沿用磁盘上上次上传或保存写下的文件");
    }

    private void warmupAll() {
        // 等服务完全起来，别抢启动资源
        try {
            Thread.sleep(8000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        }
        List<Map<String, Object>> list;
        try {
            list = store.list();
        } catch (Exception e) {
            log.warn("启动预热：读存档列表失败 {}", e.getMessage());
            return;
        }
        if (list == null || list.isEmpty()) {
            return;
        }
        log.info("启动预热：共 {} 份存档待检查", list.size());
        for (Map<String, Object> item : list) {
            String id = String.valueOf(item.get("id") == null ? "" : item.get("id")).trim();
            if (id.isEmpty()) {
                continue;
            }
            try {
                warmupOne(id, item);
            } catch (Exception e) {
                log.warn("启动预热失败 id={}: {}", id, e.getMessage());
            }
        }
        log.info("启动预热：全部完成");
    }

    private void warmupOne(String id, Map<String, Object> item) {
        // 1) 收集需要的视图：全量 + 每个采购
        List<String> targets = new ArrayList<String>();
        targets.add("_all");
        Object raw = item.get("owners");
        if (raw instanceof List) {
            for (Object o : (List<?>) raw) {
                String me = ArrivalPlanArchiveFilter.plainName(String.valueOf(o));
                if (!me.isEmpty() && !targets.contains(me)) {
                    targets.add(me);
                }
            }
        }
        // 2) 去掉「已生成且与当前主表同源」的视图。
        //    只看文件是否存在是不够的：主表保存后旧视图必须重建，
        //    否则用户看到的是过期数据。
        long mtime;
        try {
            mtime = store.masterLastModifiedMs(id);
        } catch (Exception e) {
            mtime = 0L;
        }
        final long masterMtime = mtime;
        List<String> missing = new ArrayList<String>();
        for (String who : targets) {
            if (sheetCache.getOwnerView(id, who) == null) {
                missing.add(who);
            } else if (masterMtime > 0
                    && !sheetCache.isOwnerViewFresh(id, who, masterMtime)) {
                missing.add(who);
            }
        }
        if (missing.isEmpty()) {
            log.info("启动预热：id={} 全部已就绪（{} 份），跳过", id, targets.size());
            return;
        }
        byte[] data;
        try {
            data = store.read(id).getData();
        } catch (Exception e) {
            log.warn("启动预热：读文件失败 id={}: {}", id, e.getMessage());
            return;
        }
        // 3) 先建「汇总基础包」（一次性 POI，十几秒），再并行给每个人加 hidden（几百毫秒）。
        //    之前是每人各跑一次 POI（20s × 28 = 10 分钟），CPU 占满 → 用户打开一直转圈。
        long t0 = System.currentTimeMillis();
        String summarySheet = ArrivalPlanArchiveFilter.pickSummarySheetFromEntry(item);
        byte[] summaryPackage = null;
        if (summarySheet != null && missing.size() > 1) {
            try {
                summaryPackage = ownerViewService.ensureSummaryPackage(id, data, summarySheet);
                log.info("启动预热：汇总基础包就绪 id={} size={}KB 耗时={}ms",
                        id, summaryPackage.length / 1024, System.currentTimeMillis() - t0);
            } catch (Exception e) {
                log.warn("启动预热：基础包生成失败 id={}，退回逐人 POI: {}",
                        id, e.getMessage());
            }
        }

        // 4) scan 只做一次（25 秒），所有采购复用
        ArrivalPlanArchiveFilter.Scan scan = null;
        try {
            scan = ArrivalPlanArchiveFilter.scan(data);
        } catch (Exception e) {
            log.warn("启动预热：scan 失败 id={}: {}", id, e.getMessage());
        }

        log.info("启动预热：id={} 需要生成 {}/{} 份，并行度={}",
                id, missing.size(), targets.size(), THREADS);

        final ArrivalPlanArchiveFilter.Scan shared = scan;
        final byte[] summaryPkg = summaryPackage;
        final String summaryPkgSheet = summarySheet;
        final byte[] src = data;
        final java.util.concurrent.atomic.AtomicInteger ok =
                new java.util.concurrent.atomic.AtomicInteger(0);
        final java.util.concurrent.atomic.AtomicInteger fail =
                new java.util.concurrent.atomic.AtomicInteger(0);
        List<java.util.concurrent.Future<?>> futures =
                new ArrayList<java.util.concurrent.Future<?>>();
        for (String who : missing) {
            futures.add(pool.submit(() -> {
                try {
                    byte[] view;
                    if ("_all".equals(who)) {
                        // 管理员整表：样式瘦身（不动任何行/内容），不要直接抛原始 7.5MB
                        view = ownerViewService.compactionForMerge(id, src);
                    } else if (shared != null && summaryPkg != null) {
                        // 快路径：基础包 + hidden，几百毫秒
                        view = fastViewService.filterRowsFromSummaryPackage(
                                summaryPkg, shared, who, summaryPkgSheet).data;
                    } else if (shared != null) {
                        view = fastViewService.build(src, shared, who, false).data;
                    } else {
                        view = ownerViewService.ensureOnlineView(id, who, false);
                    }
                    // 必须带 mtime！否则 isOwnerViewFresh 会认为缓存过期，
                    // 每次打开都重新生成（这就是「预热了但打开还是慢」的原因）。
                    if (!ownerViewService.commitBuiltView(id, who, view, masterMtime)) {
                        log.info("启动预热：总表已变，跳过过期写入 id={} who={}", id, who);
                        return;
                    }
                    int n = ok.incrementAndGet();
                    log.info("启动预热：id={} who={} size={}KB ({}/{})",
                            id, who, view.length / 1024, n, missing.size());
                } catch (Exception e) {
                    fail.incrementAndGet();
                    log.warn("启动预热：生成失败 id={} who={}: {}", id, who, e.getMessage());
                }
            }));
        }
        // 等本存档全部完成，再处理下一份存档（避免多份大文件同时抢内存）
        for (java.util.concurrent.Future<?> f : futures) {
            try {
                f.get();
            } catch (Exception ignore) {
                // 已在任务内记录
            }
        }
        log.info("启动预热：id={} 完成 成功={} 失败={} 耗时={}ms",
                id, ok.get(), fail.get(), System.currentTimeMillis() - t0);
    }
}