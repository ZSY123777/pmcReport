package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * BOM 替代组分组（对齐 modBomAltGroup.bas / BOMGroupByAlternateCore）。
 * <p>组号键：同机种 + 同「制程端/PCBA料号」+ 同 AlternateGroup → 同一组号（Top/Parent 见 PVA 分机种导出）。
 */
public final class BottleneckBomAltGroupRunner {

    private static final int MAX_HEADER_SCAN_ROW = 50;
    private static final int MAX_HEADER_SCAN_COL = 200;

    private BottleneckBomAltGroupRunner() {
    }

    public static String run(Sheet bomSheet, int[] stats) {
        if (bomSheet == null) {
            return "找不到 BOM 工作表。";
        }
        Sheet ws = bomSheet;
        int[] cols = new int[7];
        int headerRow = findHeaderRow(ws, cols);
        if (headerRow == 0) {
            return "未找到全部表头（机种/Parent PN/料号/制程端或制程端/PCBA料号/AlternateGroup/Priority）。";
        }
        int colModel = cols[0];
        int colParent = cols[1];
        int colPart = cols[2];
        int colProc = cols[3];
        int colAlt = cols[4];
        int colPriority = cols[5];
        int colTop = cols[6];
        int colGroupOut = findGroupOutputColumn(ws, headerRow, colModel, colParent, colPart, colProc, colAlt, colPriority);
        if (colGroupOut == 0) {
            return "无法确定分组输出列。";
        }
        int lastRow = getLastDataRow(ws, headerRow, colModel, colParent, colPart, colProc, colAlt, colPriority);
        if (lastRow <= headerRow) {
            return "BOM 表头下无数据。";
        }
        List<BomRow> bomRows = loadBomRows(ws, headerRow, lastRow, colModel, colTop, colParent, colPart, colProc,
                colAlt, colPriority);
        stats[0] = bomRows.size();
        BottleneckExcelUtils.setCellString(ws, headerRow - 1, colGroupOut - 1, "组号");
        if (bomRows.isEmpty()) {
            clearGroupColumn(ws, headerRow, lastRow, colGroupOut);
            stats[1] = 0;
            stats[2] = colGroupOut;
            return "";
        }
        clearGroupColumn(ws, headerRow, lastRow, colGroupOut);
        int written = assignGroupNumbersAndWrite(ws, bomRows, colGroupOut);
        stats[1] = written;
        stats[2] = colGroupOut;
        return "";
    }

    private static int findHeaderRow(Sheet ws, int[] outCols) {
        for (int r = 1; r <= MAX_HEADER_SCAN_ROW; r++) {
            int tmpModel = 0, tmpParent = 0, tmpPart = 0, tmpProc = 0, tmpAlt = 0, tmpPriority = 0, tmpTop = 0;
            int lastCol = headerRowLastCol(ws, r);
            for (int c = 1; c <= lastCol; c++) {
                String v = BottleneckExcelUtils.normalizeText(BottleneckExcelUtils.cellString(ws, r - 1, c - 1));
                if (tmpModel == 0 && headerMatch(v, "机种")) {
                    tmpModel = c;
                }
                if (tmpTop == 0 && headerMatch(v, "Top PN")) {
                    tmpTop = c;
                }
                if (tmpParent == 0 && headerMatch(v, "Parent PN")) {
                    tmpParent = c;
                }
                if (tmpPart == 0 && headerMatch(v, "料号")) {
                    tmpPart = c;
                }
                if (tmpProc == 0 && isProcHeader(v)) {
                    tmpProc = c;
                }
                if (tmpAlt == 0 && (headerMatch(v, "AlternateGroup") || headerMatch(v, "替代组"))) {
                    tmpAlt = c;
                }
                if (tmpPriority == 0 && headerMatch(v, "Priority")) {
                    tmpPriority = c;
                }
            }
            if (tmpModel > 0 && tmpParent > 0 && tmpPart > 0 && tmpProc > 0 && tmpAlt > 0 && tmpPriority > 0) {
                outCols[0] = tmpModel;
                outCols[1] = tmpParent;
                outCols[2] = tmpPart;
                outCols[3] = tmpProc;
                outCols[4] = tmpAlt;
                outCols[5] = tmpPriority;
                outCols[6] = tmpTop;
                return r;
            }
        }
        return 0;
    }

    /** 对齐 {@link BottleneckColumnMapResolver}：优先「制程端/PCBA料号」「制程端」。 */
    private static boolean isProcHeader(String cellVal) {
        if (cellVal == null || cellVal.isEmpty()) {
            return false;
        }
        if (headerMatch(cellVal, "制程端/PCBA料号") || headerMatch(cellVal, "制程端")) {
            return true;
        }
        String n = cellVal.toUpperCase(Locale.ROOT);
        return n.contains("制程端");
    }

    private static boolean headerMatch(String cellVal, String headerText) {
        return cellVal.equalsIgnoreCase(BottleneckExcelUtils.normalizeText(headerText));
    }

    private static int headerRowLastCol(Sheet ws, int hdrRow) {
        int lc = BottleneckExcelUtils.lastColWithData(ws, hdrRow - 1);
        if (lc < 1) {
            lc = 1;
        }
        return Math.max(lc, MAX_HEADER_SCAN_COL);
    }

    private static int findGroupOutputColumn(Sheet ws, int headerRow, int colModel, int colParent,
                                              int colPart, int colProc, int colAlt, int colPriority) {
        for (int c = 1; c <= MAX_HEADER_SCAN_COL; c++) {
            String v = BottleneckExcelUtils.normalizeText(BottleneckExcelUtils.cellString(ws, headerRow - 1, c - 1));
            if (headerMatch(v, "分组") || headerMatch(v, "组号")) {
                return c;
            }
        }
        int lastUsed = 0;
        for (int c = 1; c <= MAX_HEADER_SCAN_COL; c++) {
            String v = BottleneckExcelUtils.normalizeText(BottleneckExcelUtils.cellString(ws, headerRow - 1, c - 1));
            if (!v.isEmpty()) {
                lastUsed = c;
            }
        }
        int minRequired = Math.max(colPriority + 1,
                Math.max(colAlt, Math.max(colProc, Math.max(colPart, Math.max(colParent, colModel)))));
        if (lastUsed < minRequired) {
            lastUsed = minRequired;
        }
        return lastUsed + 1;
    }

    private static int getLastDataRow(Sheet ws, int headerRow, int colModel, int colParent,
                                       int colPart, int colProc, int colAlt, int colPriority) {
        int maxRow = headerRow;
        maxRow = Math.max(maxRow, BottleneckExcelUtils.lastRowWithData(ws, colModel - 1) + 1);
        maxRow = Math.max(maxRow, BottleneckExcelUtils.lastRowWithData(ws, colParent - 1) + 1);
        maxRow = Math.max(maxRow, BottleneckExcelUtils.lastRowWithData(ws, colPart - 1) + 1);
        maxRow = Math.max(maxRow, BottleneckExcelUtils.lastRowWithData(ws, colProc - 1) + 1);
        maxRow = Math.max(maxRow, BottleneckExcelUtils.lastRowWithData(ws, colAlt - 1) + 1);
        maxRow = Math.max(maxRow, BottleneckExcelUtils.lastRowWithData(ws, colPriority - 1) + 1);
        return maxRow;
    }

    private static List<BomRow> loadBomRows(Sheet ws, int headerRow, int lastRow,
                                             int colModel, int colTop, int colParent, int colPart,
                                             int colProc, int colAlt, int colPriority) {
        List<BomRow> result = new ArrayList<>();
        for (int r = headerRow + 1; r <= lastRow; r++) {
            String modelVal = BottleneckExcelUtils.normalizeText(BottleneckExcelUtils.cellString(ws, r - 1, colModel - 1));
            String topVal = colTop > 0
                    ? BottleneckExcelUtils.normalizeText(BottleneckExcelUtils.cellString(ws, r - 1, colTop - 1))
                    : "";
            String parentVal = BottleneckExcelUtils.normalizeText(BottleneckExcelUtils.cellString(ws, r - 1, colParent - 1));
            String partVal = BottleneckExcelUtils.normalizeText(BottleneckExcelUtils.cellString(ws, r - 1, colPart - 1));
            String procVal = BottleneckExcelUtils.normalizeText(
                    BottleneckExcelUtils.cellBomProc(ws, r - 1, colProc, colParent));
            String altVal = BottleneckExcelUtils.normalizeText(BottleneckExcelUtils.cellString(ws, r - 1, colAlt - 1));
            String priorityVal = BottleneckExcelUtils.normalizeText(BottleneckExcelUtils.cellString(ws, r - 1, colPriority - 1));
            if (isEmptyBomRow(modelVal, parentVal, partVal, procVal, altVal, priorityVal)) {
                continue;
            }
            if (partVal.isEmpty()) {
                throw new IllegalArgumentException("第 " + r + " 行料号为空。");
            }
            if (altVal.isEmpty()) {
                continue;
            }
            result.add(new BomRow(r, modelVal, procVal, altVal, topVal, parentVal));
        }
        return result;
    }

    private static boolean isEmptyBomRow(String modelVal, String parentVal, String partVal,
                                          String procVal, String altVal, String priorityVal) {
        return modelVal.isEmpty() && parentVal.isEmpty() && partVal.isEmpty()
                && procVal.isEmpty() && altVal.isEmpty() && priorityVal.isEmpty();
    }

    private static void clearGroupColumn(Sheet ws, int headerRow, int lastRow, int colGroupOut) {
        if (lastRow <= headerRow) {
            return;
        }
        for (int r = headerRow + 1; r <= lastRow; r++) {
            BottleneckExcelUtils.setCellString(ws, r - 1, colGroupOut - 1, "");
        }
    }

    private static int assignGroupNumbersAndWrite(Sheet ws, List<BomRow> bomRows, int colGroupOut) {
        Map<String, Integer> modelOrder = new LinkedHashMap<>();
        // 机种 →（制程端|AlternateGroup → 序号）
        Map<String, Map<String, Integer>> modelStates = new LinkedHashMap<>();
        int written = 0;
        for (BomRow rec : bomRows) {
            modelOrder.putIfAbsent(rec.model, modelOrder.size() + 1);
            int modelIndex = modelOrder.get(rec.model);
            Map<String, Integer> stateMap = modelStates.computeIfAbsent(rec.model, k -> new LinkedHashMap<>());
            String stateKey = procAltStateKey(rec.proc, rec.alt);
            stateMap.putIfAbsent(stateKey, stateMap.size() + 1);
            int groupNum = stateMap.get(stateKey);
            String groupLabel = modelSeriesPrefix(modelIndex) + groupNum;
            BottleneckExcelUtils.setCellString(ws, rec.row - 1, colGroupOut - 1, groupLabel);
            written++;
        }
        return written;
    }

    /** 机种内唯一键：制程端/PCBA料号 + AlternateGroup（大小写不敏感）；Top/Parent 仅 PVA 分机种 Sheet 逻辑。 */
    static String procAltStateKey(String proc, String alt) {
        String p = proc == null ? "" : proc.trim().toUpperCase(Locale.ROOT);
        String a = alt == null ? "" : alt.trim().toUpperCase(Locale.ROOT);
        return p + "\u0001" + a;
    }

    private static String modelSeriesPrefix(int modelIndex) {
        StringBuilder sb = new StringBuilder();
        int n = modelIndex;
        while (n > 0) {
            sb.insert(0, (char) ('A' + ((n - 1) % 26)));
            n = (n - 1) / 26;
        }
        return sb.toString();
    }

    private static final class BomRow {
        final int row;
        final String model;
        final String proc;
        final String alt;
        final String topPn;
        final String parentPn;

        BomRow(int row, String model, String proc, String alt, String topPn, String parentPn) {
            this.row = row;
            this.model = model;
            this.proc = proc == null ? "" : proc;
            this.alt = alt;
            this.topPn = topPn == null ? "" : topPn;
            this.parentPn = parentPn == null ? "" : parentPn;
        }
    }
}
