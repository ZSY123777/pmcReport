package com.pva.service;

import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * TOP7 瓶颈明细 MC 填写：基表 + 每人一份增量。
 *
 * <p>基表（上传总表的「RD瓶颈（汇总)」单表基础包）只读；每个 MC 一份增量
 * （贴进来的行 + 导入的 sheet）。合并视图 = 基表 + 按名单叠加全部增量，
 * 采购视图从合并视图裁行。两个人同时保存写的是各自不同的文件，不会冲突；
 * 某人保存后只把他的小增量叠上去，秒级。</p>
 *
 * <p>MC 个人视图 = 基础包 + 本人增量（缓存为 {@code mcview}）。
 * 保存时：基表区（行 ≤ 基表末行）有任何改动 → 整次拒绝；追加区与导入
 * sheet → 写进本人增量文件。</p>
 */
@Slf4j
@Service
public class ArrivalPlanMcMergeService {

    private static final String VIEW_DIR = "mc-view";
    private static final String MERGE_DIR = "mc-merge";
    /** 改视图生成口径时递增（含 __MC行 与汇总表同行号回填）。 */
    private static final String VIEW_RECIPE = "paste-by-physical-cell-v1";

    @Value("${pva.arrival-plan-archive.directory:./data/arrival-plan-archive}")
    private String directory;

    @Autowired
    private ArrivalPlanArchiveStore store;

    @Autowired
    private ArrivalPlanMcOverlayStore overlayStore;

    @Autowired
    private ArrivalPlanSheetCacheStore sheetCache;

    @Lazy
    @Autowired
    private ArrivalPlanOwnerViewService ownerViewService;

    private static final class BaseSlot {
        final long masterMtime;
        final byte[] pkg;
        final int lastRow;
        final String sheetName;

        BaseSlot(long masterMtime, byte[] pkg, int lastRow, String sheetName) {
            this.masterMtime = masterMtime;
            this.pkg = pkg;
            this.lastRow = lastRow;
            this.sheetName = sheetName;
        }
    }

    private final ConcurrentHashMap<String, BaseSlot> bases = new ConcurrentHashMap<String, BaseSlot>();

    /** 有效版本：基表或任一增量变了，采购/管理员视图都要重建。 */
    public long effectiveMtime(String archiveId) {
        long master = 0L;
        try {
            master = store.masterLastModifiedMs(archiveId);
        } catch (Exception ignore) {
            // 存档读取失败按 0 处理
        }
        return Math.max(master, overlayStore.maxMtime(archiveId));
    }

    /** 基础包 + 基表末行（追加区从这之后开始）。 */
    public synchronized BaseSlot base(String archiveId) throws IOException {
        Map<String, Object> entry = store.findRaw(archiveId);
        String sheetName = ArrivalPlanArchiveFilter.pickSummarySheetFromEntry(entry);
        if (sheetName == null) {
            throw new IOException("找不到汇总 Sheet");
        }
        long mtime = store.masterLastModifiedMs(archiveId);
        BaseSlot slot = bases.get(archiveId);
        if (slot != null && slot.masterMtime == mtime) {
            return slot;
        }
        byte[] raw = store.read(archiveId).getData();
        byte[] pkg = ownerViewService.ensureSummaryPackage(archiveId, raw, sheetName);
        int lastRow = 0;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(pkg))) {
            Sheet sheet = wb.getSheet(sheetName);
            if (sheet != null) {
                // 不能用 getLastRowNum()：空模板常把样式/空行铺到几百行，
                // 那样 MC 连第 5 行都会被当成「基表区」禁止修改。
                // 基表末行按真实内容算（公式格也算内容）。
                lastRow = lastContentRow(sheet);
            }
        }
        slot = new BaseSlot(mtime, pkg, lastRow, sheetName);
        bases.put(archiveId, slot);
        return slot;
    }

    /** MC 个人视图（基表 + 本人增量）。已缓存且没过期就直接读文件。 */
    public synchronized byte[] personalView(String archiveId, String mc) throws IOException {
        BaseSlot base = base(archiveId);
        long overlayMtime = overlayStore.mtime(archiveId, mc);
        Path view = viewFile(archiveId, mc);
        Path meta = view.resolveSibling(view.getFileName() + ".meta");
        if (Files.isRegularFile(view) && Files.isRegularFile(meta)) {
            String metaText = new String(Files.readAllBytes(meta), StandardCharsets.UTF_8).trim();
            if (metaText.equals(base.masterMtime + "|" + overlayMtime + "|" + base.lastRow
                    + "|" + VIEW_RECIPE)) {
                return Files.readAllBytes(view);
            }
        }
        byte[] bytes = buildView(base, overlayStore.load(archiveId, mc));
        Files.createDirectories(view.getParent());
        Path tmp = view.resolveSibling(view.getFileName() + ".tmp");
        Files.write(tmp, bytes);
        Files.move(tmp, view, StandardCopyOption.REPLACE_EXISTING);
        Files.write(meta, (base.masterMtime + "|" + overlayMtime + "|" + base.lastRow
                        + "|" + VIEW_RECIPE).getBytes(StandardCharsets.UTF_8));
        return bytes;
    }

    /**
     * 从 Excel 导入粘贴块（保留公式 + 行引用平移）。
     *
     * <p>在线 Ctrl+V 从桌面 Excel 进 ONLYOFFICE 时，浏览器剪贴板常只有样式和值；
     * 在本地 Excel 贴好公式后，用「导出 → 改 → 导入」或只含粘贴块的 xlsx 走本接口。</p>
     *
     * @param pasteRow1Based 可选：汇总表目标起始行（Excel 行号，1-based）。
     *                        上传的是「只有粘贴块」的小文件时必须给；整份导出可 null。
     */
    public synchronized Map<String, Object> importPastedWorkbook(String archiveId, String mc,
                                                                 byte[] uploaded,
                                                                 Integer pasteRow1Based)
            throws IOException {
        BaseSlot base = base(archiveId);
        byte[] baseline = personalView(archiveId, mc);
        byte[] edited = weaveUploadIntoPersonalView(baseline, uploaded, base, pasteRow1Based);
        return saveFromEditor(archiveId, mc, edited, baseline);
    }

    /**
     * MC 保存：基表区只读校验 + 追加区/导入 sheet 写进本人增量。
     *
     * @param openedView 打开时下发的个人视图（保存前的基线）
     * @return 本次保存明细
     */
    public synchronized Map<String, Object> saveFromEditor(String archiveId, String mc,
                                                           byte[] edited, byte[] openedView)
            throws IOException {
        BaseSlot base = base(archiveId);
        if (openedView == null) {
            openedView = personalView(archiveId, mc);
        }
        // 1) 基表区只读：行 ≤ baseLastRow 有任何格子改动 → 整次拒绝
        List<Map<String, Object>> baseEdits = diffRows(openedView, edited,
                base.sheetName, 0, base.lastRow);
        if (!baseEdits.isEmpty()) {
            Map<String, Object> hit = baseEdits.get(0);
            throw new IllegalArgumentException("汇总基表是共享的，只能改自己贴的行和导入的 sheet。"
                    + "检测到你改了第 " + hit.get("rowNo") + " 行 " + hit.get("cell")
                    + "（原值「" + hit.get("oldValue") + "」→「" + hit.get("newValue")
                    + "」），请撤销后再保存；要改基表请联系管理员。");
        }

        byte[] overlay = overlayStore.load(archiveId, mc);
        int appendedRows = 0;
        List<String> sheets = new ArrayList<String>();
        try (Workbook owb = overlay == null
                ? new XSSFWorkbook() : new XSSFWorkbook(new ByteArrayInputStream(overlay));
             Workbook ewb = new XSSFWorkbook(new ByteArrayInputStream(edited))) {
            Sheet baseSheet = ewb.getSheet(base.sheetName);
            // 2) 追加区整块重建「__MC行」
            if (owb.getSheet(ArrivalPlanMcOverlayStore.MC_ROWS_SHEET) != null) {
                owb.removeSheetAt(owb.getSheetIndex(ArrivalPlanMcOverlayStore.MC_ROWS_SHEET));
            }
            if (baseSheet != null) {
                int eLast = lastContentRow(baseSheet);
                if (eLast > base.lastRow) {
                    Sheet rowsSheet = owb.createSheet(ArrivalPlanMcOverlayStore.MC_ROWS_SHEET);
                    int fromRow = base.lastRow + 1;
                    // __MC行 必须保留与汇总表相同的行号，否则保存时再平移公式会把
                    // ONLYOFFICE 里已贴好的相对引用（如 X100→X200）改错或洗成值。
                    ArrivalPlanSheetCopier.appendRows(rowsSheet, baseSheet, fromRow, eLast, fromRow);
                    appendedRows = eLast - fromRow + 1;
                }
            }
            // 3) 导入 sheet：同名替换，公式转值
            for (int si = 0; si < ewb.getNumberOfSheets(); si++) {
                String name = ewb.getSheetName(si);
                if (name == null || name.equals(base.sheetName)
                        || ArrivalPlanMcOverlayStore.MC_ROWS_SHEET.equals(name)) {
                    continue;
                }
                Sheet src = ewb.getSheetAt(si);
                if (src == null || src.getPhysicalNumberOfRows() == 0) {
                    continue;
                }
                if (owb.getSheet(name) != null) {
                    owb.removeSheetAt(owb.getSheetIndex(name));
                }
                ArrivalPlanSheetCopier.copySheet(owb, src, name);
                sheets.add(name);
            }
            if (owb.getNumberOfSheets() == 0) {
                owb.createSheet(ArrivalPlanMcOverlayStore.MC_ROWS_SHEET);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream(65536);
            owb.write(out);
            overlay = out.toByteArray();
        }
        overlayStore.save(archiveId, mc, overlay);
        invalidateViews(archiveId, mc);
        byte[] merged = mergedView(archiveId);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("appendedRows", appendedRows);
        out.put("sheets", sheets);
        out.put("mergedSize", merged == null ? 0 : merged.length);
        log.info("MC 保存 id={} mc={} 追加行={} 导入sheet={} ", archiveId, mc, appendedRows, sheets);
        return out;
    }

    /** 合并视图：基表 + 全部增量。无增量时缓存里就是基础包本身。 */
    public synchronized byte[] mergedView(String archiveId) throws IOException {
        BaseSlot base = base(archiveId);
        Path merged = mergeFile(archiveId);
        Path meta = merged.resolveSibling(merged.getFileName() + ".meta");
        long overlayMtime = overlayStore.maxMtime(archiveId);
        String expect = base.masterMtime + "|" + overlayMtime + "|" + VIEW_RECIPE;
        if (overlayMtime == 0L && Files.isRegularFile(meta)) {
            // 没有增量：直接用基础包，不落合并缓存
            return base.pkg;
        }
        if (Files.isRegularFile(merged) && Files.isRegularFile(meta)) {
            String metaText = new String(Files.readAllBytes(meta), StandardCharsets.UTF_8).trim();
            if (metaText.equals(expect)) {
                return Files.readAllBytes(merged);
            }
        }
        byte[] bytes;
        if (overlayMtime == 0L) {
            bytes = base.pkg;
        } else {
            try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(base.pkg))) {
                Sheet baseSheet = wb.getSheet(base.sheetName);
                // 空模板可能铺了几百行空白样式行，必须从基表真实内容末行之后开始叠。
                int appendAt = base.lastRow + 1;
                for (String mc : overlayStore.listMcs(archiveId)) {
                    byte[] overlay = overlayStore.load(archiveId, mc);
                    if (overlay == null) {
                        continue;
                    }
                    try (Workbook owb = new XSSFWorkbook(new ByteArrayInputStream(overlay))) {
                        Sheet rows = owb.getSheet(ArrivalPlanMcOverlayStore.MC_ROWS_SHEET);
                        if (rows != null && rows.getPhysicalNumberOfRows() > 0 && baseSheet != null) {
                            appendAt = stackOverlayForMerge(baseSheet, rows, appendAt) + 1;
                        }
                        for (int si = 0; si < owb.getNumberOfSheets(); si++) {
                            String name = owb.getSheetName(si);
                            if (ArrivalPlanMcOverlayStore.MC_ROWS_SHEET.equals(name)) {
                                continue;
                            }
                            Sheet src = owb.getSheetAt(si);
                            if (src == null || src.getPhysicalNumberOfRows() == 0) {
                                continue;
                            }
                            String target = name;
                            int seq = 2;
                            while (wb.getSheet(target) != null) {
                                target = name + "-MC" + (seq++);
                            }
                            ArrivalPlanSheetCopier.copySheet(wb, src, target);
                        }
                    }
                }
                ByteArrayOutputStream out = new ByteArrayOutputStream(base.pkg.length);
                wb.write(out);
                bytes = out.toByteArray();
            }
        }
        if (overlayMtime > 0L) {
            Files.createDirectories(merged.getParent());
            Path tmp = merged.resolveSibling(merged.getFileName() + ".tmp");
            Files.write(tmp, bytes);
            Files.move(tmp, merged, StandardCopyOption.REPLACE_EXISTING);
            Files.write(meta, expect.getBytes(StandardCharsets.UTF_8));
        }
        return bytes;
    }

    /** 视图生成入口：有增量用合并视图，没有就用总表原字节（零成本直通）。 */
    public byte[] mergedOrRaw(String archiveId, byte[] raw) {
        try {
            if (overlayStore.maxMtime(archiveId) == 0L) {
                return raw;
            }
            return mergedView(archiveId);
        } catch (Exception e) {
            log.warn("合并视图生成失败 id={}，退回总表: {}", archiveId, e.getMessage());
            return raw;
        }
    }

    /** 本人视图/合并视图缓存失效（本人增量变了只重建本人视图 + 合并视图）。 */
    public void invalidateViews(String archiveId, String mc) {
        bases.remove(archiveId);
        try {
            Files.deleteIfExists(mergeFile(archiveId));
            Files.deleteIfExists(mergeFile(archiveId).resolveSibling(
                    mergeFile(archiveId).getFileName() + ".meta"));
        } catch (Exception ignore) {
            // 缓存清理失败，靠 meta 校验兜底
        }
        if (mc != null) {
            try {
                Path view = viewFile(archiveId, mc);
                Files.deleteIfExists(view);
                Files.deleteIfExists(view.resolveSibling(view.getFileName() + ".meta"));
            } catch (Exception ignore) {
                // 同上
            }
        }
        if (sheetCache != null) {
            try {
                java.lang.reflect.Method m = ArrivalPlanSheetCacheStore.class
                        .getMethod("dropVolatileCacheKeepOwnerViews", String.class);
                m.invoke(sheetCache, archiveId);
            } catch (Exception ignore) {
                // 反射失败不致命
            }
        }
    }

    /** 管理员固化：把当前合并视图定成新总表，增量清空（内容已并入基表）。 */
    public void foldIntoMaster(String archiveId) {
        try {
            overlayStore.dropArchive(archiveId);
            invalidateViews(archiveId, null);
            log.info("MC 增量已并入总表并清空 id={}", archiveId);
        } catch (Exception e) {
            log.warn("清空 MC 增量失败 id={}: {}", archiveId, e.getMessage());
        }
    }

    /** 采购保存：把合并结果相对合并视图的格子改动写回总表（不固化 MC 行）。 */
    public byte[] applyCellChangesToMaster(String archiveId, byte[] master,
                                           byte[] before, byte[] after) throws IOException {
        List<Map<String, Object>> changes = ArrivalPlanWorkbookDiff.diff(before, after);
        if (changes.isEmpty()) {
            return master;
        }
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(master))) {
            DataFormatter fmt = new DataFormatter();
            for (Map<String, Object> ch : changes) {
                Sheet sheet = wb.getSheet(String.valueOf(ch.get("sheet")));
                if (sheet == null) {
                    continue;
                }
                int rowNo = ch.get("rowNo") instanceof Number
                        ? ((Number) ch.get("rowNo")).intValue() : 0;
                int col = ch.get("col") instanceof Number ? ((Number) ch.get("col")).intValue() : 0;
                Row row = sheet.getRow(rowNo - 1);
                if (row == null) {
                    continue;
                }
                ArrivalPlanWorkbookDiff.CellSnap nv = textSnap(String.valueOf(ch.get("newValue")));
                ArrivalPlanWorkbookDiff.writeSnap(row, col, nv);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream(master.length);
            wb.write(out);
            return out.toByteArray();
        }
    }

    private static ArrivalPlanWorkbookDiff.CellSnap textSnap(String text) {
        ArrivalPlanWorkbookDiff.CellSnap snap = new ArrivalPlanWorkbookDiff.CellSnap();
        snap.text = text == null || "null".equals(text) ? "" : text;
        return snap;
    }

    private byte[] buildView(BaseSlot base, byte[] overlay) throws IOException {
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(base.pkg))) {
            Sheet baseSheet = wb.getSheet(base.sheetName);
            if (overlay != null) {
                try (Workbook owb = new XSSFWorkbook(new ByteArrayInputStream(overlay))) {
                    Sheet rows = owb.getSheet(ArrivalPlanMcOverlayStore.MC_ROWS_SHEET);
                    if (rows != null && rows.getPhysicalNumberOfRows() > 0 && baseSheet != null) {
                        restoreOverlayToPersonal(baseSheet, rows, base);
                    }
                    for (int si = 0; si < owb.getNumberOfSheets(); si++) {
                        String name = owb.getSheetName(si);
                        if (ArrivalPlanMcOverlayStore.MC_ROWS_SHEET.equals(name)) {
                            continue;
                        }
                        Sheet src = owb.getSheetAt(si);
                        if (src == null || src.getPhysicalNumberOfRows() == 0) {
                            continue;
                        }
                        String target = name;
                        int seq = 2;
                        while (wb.getSheet(target) != null) {
                            target = name + "-MC" + (seq++);
                        }
                        ArrivalPlanSheetCopier.copySheet(wb, src, target);
                    }
                }
            }
            if (baseSheet != null) {
                int summaryIdx = wb.getSheetIndex(baseSheet);
                if (summaryIdx >= 0) {
                    wb.setActiveSheet(summaryIdx);
                    wb.setFirstVisibleTab(summaryIdx);
                }
                baseSheet.createFreezePane(0, 1);
            }
            // 保持上传文件的行列折叠/隐藏状态，线上与本地按同一套实际列位置粘贴。
            ByteArrayOutputStream out = new ByteArrayOutputStream(base.pkg.length + 65536);
            wb.write(out);
            return out.toByteArray();
        }
    }

    /** 两份文件中指定 sheet 的 [fromRow, toRow] 区间格子差异。 */
    private List<Map<String, Object>> diffRows(byte[] before, byte[] after,
                                               String sheetName, int fromRow, int toRow)
            throws IOException {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        DataFormatter fmt = new DataFormatter();
        try (Workbook a = new XSSFWorkbook(new ByteArrayInputStream(before));
             Workbook b = new XSSFWorkbook(new ByteArrayInputStream(after))) {
            Sheet sa = a.getSheet(sheetName);
            Sheet sb = b.getSheet(sheetName);
            if (sa == null || sb == null) {
                return out;
            }
            int headerRow = ArrivalPlanArchiveFilter.findHeaderRow(sb, fmt);
            int ownerCol = ArrivalPlanArchiveFilter.findOwnerCol(sb, headerRow, fmt);
            int partCol = ArrivalPlanImportService.findPartCol(sb, headerRow, fmt);
            int last = Math.min(toRow, Math.max(sa.getLastRowNum(), sb.getLastRowNum()));
            for (int r = Math.max(0, fromRow); r <= last; r++) {
                Row ra = sa.getRow(r);
                Row rb = sb.getRow(r);
                int lastCell = Math.max(ArrivalPlanWorkbookDiff.lastCellNum(ra),
                        ArrivalPlanWorkbookDiff.lastCellNum(rb));
                for (int c = 0; c < lastCell; c++) {
                    ArrivalPlanWorkbookDiff.CellSnap ov = ArrivalPlanWorkbookDiff.snap(ra, c, fmt);
                    ArrivalPlanWorkbookDiff.CellSnap nv = ArrivalPlanWorkbookDiff.snap(rb, c, fmt);
                    if (ov.same(nv)) {
                        continue;
                    }
                    out.add(ArrivalPlanWorkbookDiff.changeOf(sheetName, sb, headerRow,
                            ownerCol, partCol, r, c, ov, nv, fmt));
                    if (out.size() >= ArrivalPlanWorkbookDiff.MAX_CHANGES) {
                        return out;
                    }
                }
            }
        }
        return out;
    }

    /**
     * 个人视图：按「最原始粘贴」落格——源第 r 行 → 汇总第 r 行，列 c → 列 c；
     * 不因折叠/隐藏改列号。旧版增量从 0 行打包时仍接到基表末行之后。
     */
    private static void restoreOverlayToPersonal(Sheet baseSheet, Sheet rows, BaseSlot base) {
        int f = rows.getFirstRowNum();
        int t = rows.getLastRowNum();
        if (f > base.lastRow) {
            ArrivalPlanSheetCopier.appendRows(baseSheet, rows, f, t, f);
        } else {
            ArrivalPlanSheetCopier.appendRows(baseSheet, rows, f, t, base.lastRow + 1);
        }
    }

    /** 合并视图：多人按提交顺序往下堆叠（行号会变，公式随行平移）。 */
    private static int stackOverlayForMerge(Sheet baseSheet, Sheet rows, int appendAt0) {
        int f = rows.getFirstRowNum();
        int t = rows.getLastRowNum();
        return ArrivalPlanSheetCopier.appendRows(baseSheet, rows, f, t, appendAt0);
    }

    static byte[] weaveUploadIntoPersonalView(byte[] personal, byte[] uploaded, BaseSlot base,
                                              Integer pasteRow1Based) throws IOException {
        DataFormatter fmt = new DataFormatter();
        try (Workbook pw = new XSSFWorkbook(new ByteArrayInputStream(personal));
             Workbook uw = new XSSFWorkbook(new ByteArrayInputStream(uploaded))) {
            Sheet ps = pw.getSheet(base.sheetName);
            if (ps == null) {
                throw new IllegalArgumentException("个人视图缺少汇总 Sheet：" + base.sheetName);
            }
            Sheet us = resolveUploadSheet(uw, base.sheetName);
            int uFirst = firstContentRow(us, fmt);
            int uLast = lastContentRow(us);
            if (uLast < uFirst) {
                throw new IllegalArgumentException("上传文件里没有可导入的数据行");
            }
            int dstStart0;
            boolean byRowNumber;
            if (pasteRow1Based != null && pasteRow1Based > 0) {
                dstStart0 = pasteRow1Based - 1;
                byRowNumber = false;
            } else if (uFirst > base.lastRow || uLast > base.lastRow) {
                byRowNumber = true;
                dstStart0 = -1;
            } else {
                byRowNumber = false;
                dstStart0 = base.lastRow + 1;
            }
            if (byRowNumber) {
                int from = Math.max(base.lastRow + 1, uFirst);
                for (int r = from; r <= uLast; r++) {
                    ArrivalPlanSheetCopier.appendRows(ps, us, r, r, r);
                }
            } else {
                ArrivalPlanSheetCopier.appendRows(ps, us, uFirst, uLast, dstStart0);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream(
                    personal.length + uploaded.length + 65536);
            pw.write(out);
            return out.toByteArray();
        }
    }

    private static Sheet resolveUploadSheet(Workbook uw, String sheetName) {
        Sheet hit = uw.getSheet(sheetName);
        if (hit != null) {
            return hit;
        }
        if (uw.getNumberOfSheets() == 1) {
            return uw.getSheetAt(0);
        }
        for (int i = 0; i < uw.getNumberOfSheets(); i++) {
            String n = uw.getSheetName(i);
            if (sheetName != null && sheetName.equals(n)) {
                return uw.getSheetAt(i);
            }
        }
        return uw.getSheetAt(0);
    }

    private static int firstContentRow(Sheet sheet, DataFormatter fmt) {
        for (int r = 0; r <= sheet.getLastRowNum(); r++) {
            if (rowHasContent(sheet.getRow(r), fmt)) {
                return r;
            }
        }
        return 0;
    }

    private static boolean rowHasContent(Row row, DataFormatter fmt) {
        if (row == null) {
            return false;
        }
        for (int c = 0; c < row.getLastCellNum(); c++) {
            Cell cell = row.getCell(c);
            if (cell != null && cell.getCellType() == CellType.FORMULA) {
                return true;
            }
            String t = cell == null ? "" : fmt.formatCellValue(cell).trim();
            if (!t.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private static int lastContentRow(Sheet sheet) {
        int last = sheet.getLastRowNum();
        DataFormatter fmt = new DataFormatter();
        for (int r = last; r >= 0; r--) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = 0; c < row.getLastCellNum(); c++) {
                Cell cell = row.getCell(c);
                // 公式即使缓存结果为空也是有效内容，不能把这类基表行当空行。
                if (cell != null && cell.getCellType() == CellType.FORMULA) {
                    return r;
                }
                String t = ArrivalPlanArchiveFilter.cellText(row, c, fmt);
                if (t != null && !t.isEmpty()) {
                    return r;
                }
            }
        }
        return 0;
    }

    /** 本人 MC 视图文件修改时间（给 ONLYOFFICE document.key 用）。 */
    public long viewMtime(String archiveId, String mc) {
        try {
            Path view = viewFile(archiveId, mc);
            if (!Files.isRegularFile(view)) {
                return 0L;
            }
            return Files.getLastModifiedTime(view).toMillis();
        } catch (Exception e) {
            return 0L;
        }
    }

    private Path viewFile(String archiveId, String mc) {
        String who = mc == null ? "" : mc.replaceAll("[\\\\/:*?\"<>|]", "_");
        return Paths.get(directory).resolve(VIEW_DIR).resolve(safe(archiveId))
                .resolve(who + ".xlsx");
    }

    private Path mergeFile(String archiveId) {
        return Paths.get(directory).resolve(MERGE_DIR).resolve(safe(archiveId) + ".xlsx");
    }

    private static String safe(String raw) {
        String s = raw == null ? "" : raw.trim();
        return s.replaceAll("[\\\\/:*?\"<>|]", "_");
    }
}
