package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 源表预读（数值版）+ {@code _L1Meta} 表头落盘。
 * 用量：每个键最多 10 列单格公式（各指向一条 BOM Qty），输出表用量用 + 加总。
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
            ctx.getOpLog().step("Cache", "L1Meta:各源表表头 + 用量十列单格公式已写入");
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
        clearQtyCache(meta);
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
            String ownerModel = resolvePlanModelOwner(bomModel, planModels);
            if (ownerModel == null || ownerModel.isEmpty()) {
                continue;
            }
            String bomProc = ctx.getBomColProc() > 0
                    ? BottleneckExcelUtils.normalizeText(
                    BottleneckExcelUtils.cellString(wsBom, r - 1, ctx.getBomColProc() - 1))
                    : "";
            if (bomProc.isEmpty()) {
                continue;
            }
            String bucket = bomProc.startsWith(BottleneckConstants.PCBA_PREFIX)
                    ? BottleneckConstants.ITEM_PCBA : bomProc;
            keys.putIfAbsent(qtyKey(ownerModel, bucket, pn), new QtyCacheEntry(ownerModel, bucket, pn));
        }
        int row0 = Math.max(meta.getLastRowNum() + 1, 1);
        for (Map.Entry<String, QtyCacheEntry> e : keys.entrySet()) {
            QtyCacheEntry entry = e.getValue();
            int row1 = row0 + 1;
            BottleneckExcelUtils.setCellString(meta, row0, L1MetaRegions.BOM_KEY, e.getKey());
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
            ctx.getBomQtyPartRowByKey().put(e.getKey(), row1);
            row0++;
        }
    }

    private static void clearQtyCache(Sheet meta) {
        int last = meta.getLastRowNum();
        for (int r = 1; r <= last; r++) {
            BottleneckExcelUtils.clearCell(meta, r, L1MetaRegions.BOM_KEY);
            for (int i = 0; i < L1MetaRegions.BOM_QTY_PART_COUNT; i++) {
                BottleneckExcelUtils.clearCell(meta, r, L1MetaRegions.BOM_QTY_PART_START + i);
            }
            BottleneckExcelUtils.clearCell(meta, r, L1MetaRegions.BOM_DESC);
            BottleneckExcelUtils.clearCell(meta, r, L1MetaRegions.BOM_SUPP);
            BottleneckExcelUtils.clearCell(meta, r, L1MetaRegions.BOM_SCRAP);
        }
    }

    static String qtyKey(String model, String bucket, String pn) {
        return BottleneckExcelUtils.normalizeText(model) + "|" + bucket + "|" + BottleneckExcelUtils.normalizeText(pn);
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

    private static String resolvePlanModelOwner(String bomModel, List<String> planModels) {
        if (bomModel == null || bomModel.trim().isEmpty() || planModels == null) {
            return null;
        }
        String bom = bomModel.trim();
        for (String planModel : planModels) {
            if (planModel != null && bom.equalsIgnoreCase(planModel.trim())) {
                return planModel.trim();
            }
        }
        for (String planModel : planModels) {
            if (planModel != null && BottleneckExcelUtils.modelMatches(bom, planModel)) {
                return planModel.trim();
            }
        }
        return null;
    }
}
