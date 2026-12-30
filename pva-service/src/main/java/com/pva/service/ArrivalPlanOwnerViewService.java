package com.pva.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 按采购生成「个人视图」xlsx。
 *
 * <p><b>在线 ONLYOFFICE 与「导出 Excel」共用同一套 {@code ooview__} 缓存</b>——
 * 页面里看到的和下载的是一份文件，以总表最后修改时间校验是否过期。</p>
 *
 * <p>采购个人页只下发「RD瓶颈（汇总)」单 Sheet（{@link ArrivalPlanEditorPrepService#prepareDistributedSummary}，
 * POI 保样式）；仅 POI 失败时回退 FastView 整本 hidden。</p>
 */
@Slf4j
@Service
public class ArrivalPlanOwnerViewService {

    private static final class ScanSlot {
        final long fileLength;
        final long masterMtime;
        final ArrivalPlanArchiveFilter.Scan scan;

        ScanSlot(long fileLength, long masterMtime, ArrivalPlanArchiveFilter.Scan scan) {
            this.fileLength = fileLength;
            this.masterMtime = masterMtime;
            this.scan = scan;
        }
    }

    private final ConcurrentHashMap<String, ScanSlot> scans = new ConcurrentHashMap<String, ScanSlot>();
    private final ConcurrentHashMap<String, Object> buildLocks = new ConcurrentHashMap<String, Object>();

    private final ExecutorService warmPool = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "aps-owner-view-warm");
        t.setDaemon(true);
        return t;
    });

    @Autowired
    private ArrivalPlanArchiveStore store;

    @Autowired
    private ArrivalPlanSheetCacheStore sheetCache;

    @Autowired
    private ArrivalPlanFastViewService fastViewService;

    @Autowired
    private ArrivalPlanEditorPrepService prepService;

    @Autowired
    private XlsxStyleCompactor styleCompactor;

    @Lazy
    @Autowired
    private ArrivalPlanMcMergeService mcMerge;

    /** 瘦身后的主表缓存：key = archiveId，value = 瘦身字节 + 源长度。 */
    private final ConcurrentHashMap<String, CompactedSlot> compacted =
            new ConcurrentHashMap<String, CompactedSlot>();

    /** 「只剩汇总 Sheet」的基础包缓存：key = archiveId + sheet 名。 */
    private final ConcurrentHashMap<String, CompactedSlot> summaryPackages =
            new ConcurrentHashMap<String, CompactedSlot>();

    private static final class CompactedSlot {
        final long sourceLength;
        final long mtime;
        final byte[] data;

        CompactedSlot(long sourceLength, long mtime, byte[] data) {
            this.sourceLength = sourceLength;
            this.mtime = mtime;
            this.data = data;
        }
    }

    /**
     * 取「样式瘦身后的主表」。
     *
     * <p>{@code styles.xml} 里有几万条没人用的命名样式（实测 14.5MB），
     * 每份个人视图、每次 ONLYOFFICE 打开/保存都要解析它。
     * 这里只删死数据、原样保留 cellXfs 顺序，所以显示效果不变。</p>
     *
     * <p>缓存键 = 字节长度 + 文件 mtime，两者都要一致才算同一版本
     * （只看长度会漏掉「长度相同的保存」）。</p>
     */
    private byte[] compactedRaw(String archiveId, byte[] raw) {
        long mtime = masterMtimeSafe(archiveId);
        CompactedSlot slot = compacted.get(archiveId);
        if (slot != null && slot.sourceLength == raw.length && slot.mtime == mtime) {
            return slot.data;
        }
        synchronized (lockFor(archiveId, "_compact")) {
            mtime = masterMtimeSafe(archiveId);
            slot = compacted.get(archiveId);
            if (slot != null && slot.sourceLength == raw.length && slot.mtime == mtime) {
                return slot.data;
            }
            try {
                XlsxStyleCompactor.Result r = styleCompactor.compact(raw);
                compacted.put(archiveId, new CompactedSlot(raw.length, mtime, r.data));
                return r.data;
            } catch (Exception e) {
                log.warn("样式瘦身失败 id={}，改用原表: {}", archiveId, e.getMessage());
                return raw;
            }
        }
    }

    /** 主表 mtime；取不到时返回 -1（退化为「每次重算」，不会用到脏缓存）。 */
    private long masterMtimeSafe(String archiveId) {
        try {
            return store.masterLastModifiedMs(archiveId);
        } catch (Exception e) {
            return -1L;
        }
    }

    /**
     * 对外：把主表换成「瘦身版」——<b>合并时必须用这份</b>。
     *
     * <p>编辑器打开的是瘦身视图（cellXfs 顺序虽未变，但 cellStyleXfs 已重排），
     * 如果拿原始主表去 merge，两边的样式索引体系不同，写回后会出现
     * 「边框串到别的行」。所以保存路径也要先瘦身，保证与编辑器同源。</p>
     */
    public byte[] compactionForMerge(String archiveId, byte[] raw) {
        return compactedRaw(archiveId, raw);
    }

    /** 保存后主表已变化：丢掉瘦身缓存，下次按新内容重算。 */
    public void invalidateCompacted(String archiveId) {
        compacted.remove(archiveId);
        // 基础包也基于旧内容，必须一起失效
        summaryPackages.keySet().removeIf(k -> k.startsWith(archiveId + "\0"));
    }

    /**
     * 主文件被覆盖后调用。个人 xlsx 由 {@code dropArchive} 清掉；
     * scan 只跟行结构有关，改单元格不重扫（见 {@link #scanOrReuse}）。
     */
    public void invalidateArchive(String archiveId) {
        // 故意不 scans.remove：保存后仅改值时复用 scan，重建个人视图约 2～3 秒
    }

    private Object lockFor(String archiveId, String ownerKey) {
        String k = archiveId + "\0" + ownerKey;
        return buildLocks.computeIfAbsent(k, x -> new Object());
    }

    private ArrivalPlanArchiveFilter.Scan scanOrReuse(String archiveId, byte[] raw, long masterMtime)
            throws IOException {
        ScanSlot slot = scans.get(archiveId);
        if (slot != null && slot.fileLength == raw.length && slot.masterMtime == masterMtime) {
            return slot.scan;
        }
        synchronized (lockFor(archiveId, "_scan")) {
            slot = scans.get(archiveId);
            if (slot != null && slot.fileLength == raw.length) {
                if (slot.masterMtime == masterMtime) {
                    return slot.scan;
                }
                scans.put(archiveId, new ScanSlot(raw.length, masterMtime, slot.scan));
                log.info("scan 复用（总表已更新、结构未变）id={} size={}KB",
                        archiveId, raw.length / 1024);
                return slot.scan;
            }
            long t0 = System.currentTimeMillis();
            ArrivalPlanArchiveFilter.Scan scan = ArrivalPlanArchiveFilter.scan(raw);
            scans.put(archiveId, new ScanSlot(raw.length, masterMtime, scan));
            log.info("个人视图 scan 完成 id={} size={}KB 耗时={}ms",
                    archiveId, raw.length / 1024, System.currentTimeMillis() - t0);
            return scan;
        }
    }

    public static final class OnlineViewResult {
        public final byte[] data;
        public final boolean cacheHit;

        OnlineViewResult(byte[] data, boolean cacheHit) {
            this.data = data;
            this.cacheHit = cacheHit;
        }
    }

    /**
     * 采购个人视图：仅「RD瓶颈（汇总)」+ 隐藏非本人行。
     *
     * <p><b>优先走「基础包」</b>：上传时已用 POI 生成过一次「只剩汇总表」的包，
     * 这里只需给它加 hidden（几百毫秒）。基础包不存在时才现场 POI（十几秒），
     * 生成后立即存下来给后面 27 个人复用 —— 绝不能让每次打开都重跑 POI。</p>
     */
    private byte[] buildProcurementDistributed(String archiveId, byte[] raw, String viewer,
                                               Map<String, Object> entry,
                                               ArrivalPlanArchiveFilter.Scan scan)
            throws IOException {
        String summary = ArrivalPlanArchiveFilter.pickSummarySheetFromEntry(entry);
        if (summary == null) {
            summary = ArrivalPlanArchiveFilter.pickSummarySheet(
                    new java.util.ArrayList<String>(scan.ownerColBySheet.keySet()));
        }
        if (summary == null) {
            return fastViewService.build(raw, scan, viewer, false).data;
        }
        final String sheetName = summary;
        // ① 快路径：基础包 + 加 hidden
        try {
            byte[] pkg = summaryPackage(archiveId, raw, sheetName);
            return fastViewService.filterRowsFromSummaryPackage(pkg, scan, viewer, sheetName).data;
        } catch (Exception e) {
            log.warn("基础包快路径失败 id={} viewer={}：{}，回退 POI 单表",
                    archiveId, viewer, e.getMessage());
        }
        // ② 慢路径（仅兜底）：POI 现场生成单表
        try {
            return prepService.prepareDistributedSummary(
                    compactedRaw(archiveId, raw), viewer, sheetName, scan);
        } catch (Exception e) {
            log.warn("POI 汇总单表失败 viewer={} sheet={}，回退 FastView 整本 hidden: {}",
                    viewer, sheetName, e.getMessage());
            return fastViewService.build(raw, scan, viewer, false).data;
        }
    }

    /**
     * 取「只剩汇总 Sheet」的基础包（上传时生成过一次，之后全公司复用）。
     *
     * <p>缓存按「主表字节长度」判断是否过期：保存后长度变化会自动重建。</p>
     */
    private byte[] summaryPackage(String archiveId, byte[] raw, String sheetName)
            throws IOException {
        String key = archiveId + "\0" + sheetName;
        long mtime = masterMtimeSafe(archiveId);
        CompactedSlot slot = summaryPackages.get(key);
        if (slot != null && slot.sourceLength == raw.length && slot.mtime == mtime) {
            return slot.data;
        }
        synchronized (lockFor(archiveId, "_pkg_" + sheetName)) {
            slot = summaryPackages.get(key);
            if (slot != null && slot.sourceLength == raw.length && slot.mtime == mtime) {
                return slot.data;
            }
            long t0 = System.currentTimeMillis();
            byte[] pkg = prepService.buildSummaryOnlyPackage(raw, sheetName);
            // 基础包里带着 14.5MB 死样式，一并瘦身（无损，已单测覆盖）
            try {
                pkg = styleCompactor.compact(pkg).data;
            } catch (Exception e) {
                log.warn("基础包样式瘦身失败 id={}，用原包: {}", archiveId, e.getMessage());
            }
            summaryPackages.put(key, new CompactedSlot(raw.length, mtime, pkg));
            log.info("汇总基础包已生成并缓存 id={} {}KB 耗时={}ms",
                    archiveId, pkg.length / 1024, System.currentTimeMillis() - t0);
            return pkg;
        }
    }

    /** 上传后（或保存后）预生成基础包，让第一个打开的人也不用等。 */
    public void warmSummaryPackage(String archiveId) {
        warmPool.submit(() -> {
            try {
                Map<String, Object> entry = store.findRaw(archiveId);
                String sheetName = ArrivalPlanArchiveFilter.pickSummarySheetFromEntry(entry);
                if (sheetName == null) {
                    return;
                }
                byte[] raw = store.read(archiveId).getData();
                summaryPackage(archiveId, raw, sheetName);
            } catch (Exception e) {
                log.warn("预生成汇总基础包失败 id={}: {}", archiveId, e.getMessage());
            }
        });
    }

    /**
     * 对外：确保「汇总单表基础包」已生成并返回它。
     * 预热与打开共用同一个缓存，谁先到谁生成，后来者直接复用。
     */
    public byte[] ensureSummaryPackage(String archiveId, byte[] raw, String sheetName)
            throws IOException {
        return summaryPackage(archiveId, raw, sheetName);
    }

    /**
     * 上传存档后：为 index 里所有采购名预生成「汇总 Sheet + 本人行」分发视图。
     *
     * <p><b>顺序很关键</b>：先用 POI 建一次「汇总单表基础包」（十几秒，一次性），
     * 再给 28 个人各加 hidden（几百毫秒/份）。之前每个人各跑一次 POI
     * （20 秒 × 28 = 10 分钟）会把 CPU 占满，用户打开时只能转圈。</p>
     *
     * @return 成功预热的人数
     */
    public int warmAllProcurementDistributed(String archiveId) throws IOException {
        Map<String, Object> entry = store.findRaw(archiveId);
        if (entry == null) {
            return 0;
        }
        List<String> owners = ArrivalPlanArchiveFilter.distributionOwners(entry);
        // 先建基础包：失败就退化成逐人 POI（慢但正确）
        try {
            String sheetName = ArrivalPlanArchiveFilter.pickSummarySheetFromEntry(entry);
            if (sheetName != null) {
                summaryPackage(archiveId, store.read(archiveId).getData(), sheetName);
            }
        } catch (Exception e) {
            log.warn("预热基础包失败 id={}: {}", archiveId, e.getMessage());
        }
        int ok = 0;
        for (String who : owners) {
            try {
                ensureOnlineView(archiveId, who, false);
                ok++;
            } catch (Exception e) {
                log.warn("预热采购分发视图失败 id={} viewer={}: {}", archiveId, who, e.getMessage());
            }
        }
        log.info("采购分发视图批量预热 id={} 人数={}", archiveId, ok);
        return ok;
    }

    /**
     * 打开/下载只读缓存，<b>绝不在这次请求里生成或改写</b>。
     *
     * <p>视图只在三处落盘：上传（汇总 + 每个采购）、本人保存到料计划
     * （自己的个人视图 + 汇总视图）、汇总页有权限的人保存（全部个人 + 汇总）。
     * 打开、重启、发版都不重做。磁盘上有就原样下发；没有才返回 null。</p>
     */
    public byte[] openFromCache(String archiveId, String viewer, boolean seeAll) {
        String ownerKey = seeAll ? "_all" : ArrivalPlanArchiveFilter.plainName(viewer);
        return sheetCache.getOwnerView(archiveId, ownerKey);
    }

    /**
     * 启动预热与打开补缓存都会写同一份个人表。
     * 必须跟 {@link #ensureOnlineViewEx} 用同一把锁，并且总表在构建期间变过就丢掉这次结果，
     * 避免后完成的旧任务覆盖刚保存出来的新缓存。
     *
     * @return true 已写入或已有同版本缓存；false 因总表已变而放弃
     */
    public boolean commitBuiltView(String archiveId, String viewerKey, byte[] data,
                                   long builtFromMtime) throws IOException {
        if (data == null) {
            return false;
        }
        synchronized (lockFor(archiveId, viewerKey)) {
            long now = masterMtimeSafe(archiveId);
            if (builtFromMtime > 0 && now > 0 && now != builtFromMtime) {
                log.info("放弃过期个人缓存 id={} viewer={} 构建时={} 当前={}",
                        archiveId, viewerKey, builtFromMtime, now);
                return false;
            }
            long stamp = now > 0 ? now : builtFromMtime;
            if (stamp > 0 && sheetCache.isOwnerViewFresh(archiveId, viewerKey, stamp)) {
                return true;
            }
            sheetCache.putOwnerView(archiveId, viewerKey, data, stamp);
            return true;
        }
    }

    /** ONLYOFFICE 拉取：快速隐藏（不破坏公式）。仅后台预热调用，打开路径禁止走这里。 */
    public byte[] ensureOnlineView(String archiveId, String viewer, boolean seeAll)
            throws IOException {
        return ensureOnlineViewEx(archiveId, viewer, seeAll).data;
    }

    /** 有效版本：基表或任一 MC 增量变了，视图缓存都算过期。 */
    private long effectiveMtime(String archiveId) {
        return mcMerge == null ? masterMtimeSafe(archiveId) : mcMerge.effectiveMtime(archiveId);
    }

    public OnlineViewResult ensureOnlineViewEx(String archiveId, String viewer, boolean seeAll)
            throws IOException {
        String ownerKey = seeAll ? "_all" : ArrivalPlanArchiveFilter.plainName(viewer);
        long masterMtime = effectiveMtime(archiveId);
        if (sheetCache.isOwnerViewFresh(archiveId, ownerKey, masterMtime)) {
            byte[] hit = sheetCache.getOwnerView(archiveId, ownerKey);
            if (hit != null) {
                return new OnlineViewResult(hit, true);
            }
        }
        synchronized (lockFor(archiveId, ownerKey)) {
            masterMtime = effectiveMtime(archiveId);
            if (sheetCache.isOwnerViewFresh(archiveId, ownerKey, masterMtime)) {
                byte[] hit = sheetCache.getOwnerView(archiveId, ownerKey);
                if (hit != null) {
                    return new OnlineViewResult(hit, true);
                }
            }
            ArrivalPlanArchiveStore.ArchiveFile raw = store.read(archiveId);
            // MC 增量叠加：采购/管理员看到的都基于「基表 + MC 行」的合并视图
            byte[] effective = mcMerge == null ? raw.getData()
                    : mcMerge.mergedOrRaw(archiveId, raw.getData());
            masterMtime = effectiveMtime(archiveId);
            if (seeAll) {
                // 管理员/上传人拿全表：整本 + 样式瘦身（不动任何行/内容）。
                // 编辑器要的是「能编辑的整表」，这里不做单表裁剪。
                byte[] allView = compactedRaw(archiveId, effective);
                long nowAll = effectiveMtime(archiveId);
                if (masterMtime > 0 && nowAll > 0 && nowAll != masterMtime) {
                    log.info("生成期间总表已变化，放弃写入全量缓存 id={}", archiveId);
                    return new OnlineViewResult(allView, false);
                }
                sheetCache.putOwnerView(archiveId, "_all", allView, masterMtime);
                return new OnlineViewResult(allView, false);
            }
            Map<String, Object> entry = store.findRaw(archiveId);
            ArrivalPlanArchiveFilter.Scan scan =
                    scanOrReuse(archiveId, effective, masterMtime);
            long t0 = System.currentTimeMillis();
            byte[] view = buildProcurementDistributed(archiveId, effective, viewer, entry, scan);
            long now = effectiveMtime(archiveId);
            if (masterMtime > 0 && now > 0 && now != masterMtime) {
                log.info("生成期间总表已变化，放弃写入 id={} viewer={}", archiveId, ownerKey);
                return new OnlineViewResult(view, false);
            }
            if (now > 0 && sheetCache.isOwnerViewFresh(archiveId, ownerKey, now)) {
                byte[] hit = sheetCache.getOwnerView(archiveId, ownerKey);
                if (hit != null) {
                    return new OnlineViewResult(hit, true);
                }
            }
            sheetCache.putOwnerView(archiveId, ownerKey, view, masterMtime);
            log.info("采购分发视图已生成 id={} viewer={} 耗时={}ms",
                    archiveId, ownerKey, System.currentTimeMillis() - t0);
            return new OnlineViewResult(view, false);
        }
    }

    /** 与 {@link #ensureOnlineView} 相同（导出不再单独生成）。 */
    public byte[] ensureExportView(String archiveId, String viewer, boolean seeAll)
            throws IOException {
        return ensureOnlineView(archiveId, viewer, seeAll);
    }

    public byte[] ensureOwnerView(String archiveId, String viewer, boolean seeAll)
            throws IOException {
        return ensureOnlineView(archiveId, viewer, seeAll);
    }

    /**
     * 总表写完之后在后台对齐缓存，不在保存请求里生成。
     *
     * <ul>
     *   <li>本人保存到料计划：只重做他自己的个人视图，以及汇总视图（总表里已含他刚写入的行）。其他人的个人视图不动。</li>
     *   <li>汇总页保存（管理员/上传人）：重做汇总视图和全部个人视图。</li>
     * </ul>
     */
    public void refreshAfterSave(String archiveId, String viewer, boolean seeAll) {
        if (archiveId == null || archiveId.isEmpty()) {
            return;
        }
        warmPool.submit(() -> {
            try {
                refreshAfterSaveNow(archiveId, viewer, seeAll);
            } catch (Exception e) {
                log.warn("保存后对齐个人缓存失败 id={} viewer={}: {}",
                        archiveId, viewer, e.getMessage());
            }
        });
    }

    /**
     * 在保存锁里同步做完：先有新总表，再生成视图，下一个人才能基于这份新文件往下合。
     */
    public void refreshAfterSaveNow(String archiveId, String viewer, boolean seeAll) throws IOException {
        invalidateCompacted(archiveId);
        if (seeAll) {
            ensureOnlineView(archiveId, viewer, true);
            int n = warmAllProcurementDistributed(archiveId);
            log.info("汇总页保存，已重做汇总视图和全部个人视图 id={} 人数={}", archiveId, n);
        } else {
            ensureOnlineView(archiveId, viewer, false);
            ensureOnlineView(archiveId, viewer, true);
            // 别人的行没变，个人表不用重做；时间戳跟上，页面才能判定「已同步完」。
            sheetCache.stampOtherOwnerMetas(archiveId, store.masterLastModifiedMs(archiveId),
                    ArrivalPlanArchiveFilter.plainName(viewer));
            log.info("本人保存到料计划，已更新个人视图和汇总视图 id={} viewer={}",
                    archiveId, ArrivalPlanArchiveFilter.plainName(viewer));
        }
    }

    /**
     * MC 填写保存后：合并视图变了，必须重做全量汇总视图和全部采购视图。
     *
     * <p>不能走 {@link #refreshAfterSaveNow(String, String, boolean)} 的
     * {@code seeAll=false} 分支：那条只适合采购改自己的行（别人的行不变，
     * 只需改时间戳）。MC 新增的行可能分给任意采购，所以每个采购视图
     * 都要基于最新的「基表 + 全部 MC 增量」重新生成。</p>
     */
    public void refreshAfterMcSave(String archiveId, String mc) throws IOException {
        if (archiveId == null || archiveId.isEmpty()) {
            return;
        }
        invalidateCompacted(archiveId);
        ensureOnlineView(archiveId, mc, true);
        int n = warmAllProcurementDistributed(archiveId);
        log.info("MC 填写保存，已重做汇总视图和全部采购视图 id={} mc={} 人数={}",
                archiveId, mc, n);
    }

    public void warmAsync(String archiveId, String viewer, boolean seeAll) {
        if (archiveId == null || archiveId.isEmpty()) {
            return;
        }
        warmPool.submit(() -> {
            try {
                ensureOnlineView(archiveId, viewer, seeAll);
            } catch (Exception e) {
                log.warn("后台预热个人视图失败 id={} viewer={}: {}",
                        archiveId, viewer, e.getMessage());
            }
        });
    }

    public boolean isViewReady(String archiveId, String viewer, boolean seeAll) {
        String ownerKey = seeAll ? "_all" : ArrivalPlanArchiveFilter.plainName(viewer);
        try {
            long mtime = mcMerge == null
                    ? store.masterLastModifiedMs(archiveId) : mcMerge.effectiveMtime(archiveId);
            return sheetCache.isOwnerViewFresh(archiveId, ownerKey, mtime);
        } catch (Exception e) {
            return false;
        }
    }
}