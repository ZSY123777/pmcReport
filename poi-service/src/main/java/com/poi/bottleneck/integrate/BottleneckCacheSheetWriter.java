package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 源表预读（数值版）+ {@code _L1Meta} 表头落盘。
 * 用量：每个键最多 10 列单格公式（各指向一条 BOM Qty），输出表用量用 + 加总。
 * <p>键 = {@code 机种|制程桶|料号}：
 * <ul>
 *   <li>相同机种+料号 → 始终占用同一行，原地刷新公式（第一次/第二次生成共用同一内容）</li>
 *   <li>新键 → 末尾滚动追加（不整表清空）</li>
 *   <li>同键若有重复行 → 只保留首行，清掉重复键，避免 MATCH 命中旧行</li>
 * </ul>
 */
@Component
public class BottleneckCacheSheetWriter {

    public static final String SHEET_META = L1MetaRegions.SHEET;

    private final BottleneckSourceDataLoader sourceDataLoader;

    public BottleneckCacheSheetWriter(BottleneckSourceDataLoader sourceDataLoader) {
        this.sourceDataLoader = sourceDataLoader;
    }

    /** 全工作簿：预读源表索引（数值版用）+ 写 _L1Meta 各 Sheet 表头行 */
    public void writeGlobal(BottleneckIntegrateContext ctx) {
        sourceDataLoader.loadGlobal(ctx);
        BottleneckOutputHdrColCache.write(ctx, null);
        writeBomQtyCache(ctx);
        if (ctx.getOpLog() != null) {
            ctx.getOpLog().step("Cache", "L1Meta:用量键同机种料号原地刷新，新键追加");
        }
    }

    /** 按机种：预读到料/RD 等（数值版用）；公式版不再写 _L1Meta 缓存 */
    public void writeModelScope(BottleneckIntegrateContext ctx, String modelKey, Sheet wsOut, int weekCnt) {
        sourceDataLoader.loadForModel(ctx, modelKey, wsOut, weekCnt);
    }

    /**
     * 用量十列：{@code _L1Meta!V} 写键，{@code W:AF} 各写一条 BOM Qty 单格公式（无数组）。
     */
    void writeBomQtyCache(BottleneckIntegrateContext ctx) {
        if (ctx == null || ctx.getWorkbook() == null || ctx.getWsBom() == null
                || ctx.getBomColModel() < 1 || ctx.getBomColPn() < 1 || ctx.getBomColQty() < 1) {
            return;
        }
        Sheet wsBom = ctx.getWsBom();
        int hdr = ctx.getSheetHeaderRow(wsBom);
        int last = BottleneckExcelUtils.lastRowWithData(wsBom, ctx.getBomColPn() - 1) + 1;
        if (last < hdr + 1) {
            last = hdr + 1;
        }
        Sheet meta = BottleneckOutputHdrColCache.ensureMetaSheet(ctx.getWorkbook());
        Map<String, Integer> existing = indexExistingQtyKeys(meta);
        dedupeQtyKeys(meta, existing);
        ctx.getBomQtyPartRowByKey().clear();

        Map<String, QtyCacheEntry> keys = new LinkedHashMap<>();
        List<String> planModels = ctx.getPlanModelDataset();
        for (int r = hdr + 1; r <= last; r++) {
            String pn = BottleneckExcelUtils.normalizeText(
                    BottleneckExcelUtils.cellString(wsBom, r - 1, ctx.getBomColPn() - 1));
            if (pn.isEmpty()) {
                continue;
            }
            String bomModel = BottleneckExcelUtils.normalizeText(
                    BottleneckExcelUtils.cellString(wsBom, r - 1, ctx.getBomColModel() - 1));
            String ownerModel = BottleneckExcelUtils.resolveBestPlanModelOwner(bomModel, planModels);
            if (ownerModel == null || ownerModel.isEmpty()) {
                continue;
            }
            String bomProc = BottleneckExcelUtils.normalizeText(
                    BottleneckExcelUtils.cellBomProc(
                            wsBom, r - 1, ctx.getBomColProc(), ctx.getBomColParent()));
            if (bomProc.isEmpty()) {
                continue;
            }
            String bucket = bomProc.startsWith(BottleneckConstants.PCBA_PREFIX)
                    ? BottleneckConstants.ITEM_PCBA : bomProc;
            keys.putIfAbsent(qtyKey(ownerModel, bucket, pn), new QtyCacheEntry(ownerModel, bucket, pn));
        }
        int appended = 0;
        int refreshed = 0;
        int row0 = nextQtyCacheRow0(meta);
        for (Map.Entry<String, QtyCacheEntry> e : keys.entrySet()) {
            QtyCacheEntry entry = e.getValue();
            Integer existRow1 = existing.get(normalizeQtyKey(e.getKey()));
            if (existRow1 == null) {
                existRow1 = existing.get(e.getKey());
            }
            if (existRow1 != null && existRow1 > 0) {
                int existRow0 = existRow1 - 1;
                // 同机种+料号：写回同一行，保证第一次/第二次生成引用相同内容
                BottleneckExcelUtils.setCellString(meta, existRow0, L1MetaRegions.BOM_KEY, e.getKey());
                writeQtyParts(ctx, meta, wsBom, existRow0, entry);
                ctx.getBomQtyPartRowByKey().put(e.getKey(), existRow1);
                refreshed++;
                continue;
            }
            int row1 = row0 + 1;
            BottleneckExcelUtils.setCellString(meta, row0, L1MetaRegions.BOM_KEY, e.getKey());
            writeQtyParts(ctx, meta, wsBom, row0, entry);
            ctx.getBomQtyPartRowByKey().put(e.getKey(), row1);
            existing.put(normalizeQtyKey(e.getKey()), row1);
            row0++;
            appended++;
        }
        if (ctx.getOpLog() != null) {
            ctx.getOpLog().step("Cache", "用量键原地刷新=" + refreshed
                    + " 新键追加=" + appended
                    + " 合计=" + ctx.getBomQtyPartRowByKey().size());
        }
    }

    private static void writeQtyParts(BottleneckIntegrateContext ctx, Sheet meta, Sheet wsBom,
                                       int row0, QtyCacheEntry entry) {
        List<Integer> bomRows = BottleneckIntegrateLookup.listBomQtyMatchRows(
                ctx, entry.model, entry.bucket, entry.pn, L1MetaRegions.BOM_QTY_PART_COUNT);
        for (int i = 0; i < L1MetaRegions.BOM_QTY_PART_COUNT; i++) {
            int col0 = L1MetaRegions.BOM_QTY_PART_START + i;
            if (i < bomRows.size()) {
                BottleneckExcelUtils.setFormula(meta, row0, col0,
                        BottleneckFormulaBuilder.bomQtyPartCellFormula(wsBom, ctx.getBomColQty(), bomRows.get(i)));
            } else {
                BottleneckExcelUtils.setFormula(meta, row0, col0, "0");
            }
        }
    }

    /**
     * 读取已有用量键 → 1-based 行号。
     * 索引键做大小写归一，避免同机种料号因大小写差被当成新键再追加一行。
     */
    static Map<String, Integer> indexExistingQtyKeys(Sheet meta) {
        Map<String, Integer> map = new LinkedHashMap<>();
        if (meta == null) {
            return map;
        }
        int last = meta.getLastRowNum();
        for (int r = 1; r <= last; r++) {
            String key = BottleneckExcelUtils.normalizeText(
                    BottleneckExcelUtils.cellString(meta, r, L1MetaRegions.BOM_KEY));
            if (key.isEmpty() || !key.contains("|")) {
                continue;
            }
            map.putIfAbsent(normalizeQtyKey(key), r + 1);
        }
        return map;
    }

    /** 同键多行时只留首行，其余清掉键，避免 MATCH 命中旧副本导致两次生成用量不一致。 */
    static void dedupeQtyKeys(Sheet meta, Map<String, Integer> keepFirst) {
        if (meta == null || keepFirst == null || keepFirst.isEmpty()) {
            return;
        }
        int last = meta.getLastRowNum();
        for (int r = 1; r <= last; r++) {
            String key = BottleneckExcelUtils.normalizeText(
                    BottleneckExcelUtils.cellString(meta, r, L1MetaRegions.BOM_KEY));
            if (key.isEmpty() || !key.contains("|")) {
                continue;
            }
            Integer keepRow1 = keepFirst.get(normalizeQtyKey(key));
            if (keepRow1 != null && keepRow1 != r + 1) {
                BottleneckExcelUtils.clearCell(meta, r, L1MetaRegions.BOM_KEY);
                for (int i = 0; i < L1MetaRegions.BOM_QTY_PART_COUNT; i++) {
                    BottleneckExcelUtils.clearCell(meta, r, L1MetaRegions.BOM_QTY_PART_START + i);
                }
            }
        }
    }

    /** 用量键区下一空行（0-based）：紧接最后一个非空 BOM_KEY 之后。 */
    static int nextQtyCacheRow0(Sheet meta) {
        if (meta == null) {
            return 1;
        }
        int lastNonEmpty = 0;
        int last = meta.getLastRowNum();
        for (int r = 1; r <= last; r++) {
            String key = BottleneckExcelUtils.normalizeText(
                    BottleneckExcelUtils.cellString(meta, r, L1MetaRegions.BOM_KEY));
            if (!key.isEmpty()) {
                lastNonEmpty = r;
            }
        }
        return Math.max(lastNonEmpty + 1, 1);
    }

    static String qtyKey(String model, String bucket, String pn) {
        return BottleneckExcelUtils.normalizeText(model) + "|" + bucket + "|" + BottleneckExcelUtils.normalizeText(pn);
    }

    static String normalizeQtyKey(String key) {
        return BottleneckExcelUtils.normalizeText(key).toUpperCase(Locale.ROOT);
    }

    private static final class QtyCacheEntry {
        final String model;
        final String bucket;
        final String pn;

        QtyCacheEntry(String model, String bucket, String pn) {
            this.model = model;
            this.bucket = bucket;
            this.pn = pn;
        }
    }
}
