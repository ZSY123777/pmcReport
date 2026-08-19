package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;

import java.util.Locale;

/**
 * 对齐 VBA {@code GetSheetHeaderRow} / {@code DetectHeaderRowByAnchor}。
 */
public final class BottleneckSheetHeaderResolver {

    static final int SRC_PLAN = 1;
    static final int SRC_BOM = 2;
    static final int SRC_MAT = 3;
    static final int SRC_STOCK = 4;
    static final int SRC_RD = 5;
    static final int SRC_ARRIVE = 6;

    private BottleneckSheetHeaderResolver() {
    }

    public static int resolveHeaderRow(BottleneckIntegrateContext ctx, Sheet ws) {
        if (ws == null) {
            return BottleneckConstants.DEFAULT_SHEET_HDR_ROW;
        }
        int sourceId = sourceIdForWs(ws);
        int hr = lookupHdrRowFromUserList(ctx, ws.getSheetName());
        if (hr < 1) {
            hr = lookupHdrRowFromUserList(ctx, sheetLogicalKey(ws));
        }
        if (hr > 0 && sourceId > 0) {
            if (rowLooksLikeTableHeader(ws, hr) || rowMatchesHeaderAnchor(ws, sourceId, hr)) {
                return hr;
            }
        } else if (hr > 0 && rowLooksLikeTableHeader(ws, hr)) {
            return hr;
        }
        if (sourceId > 0) {
            int anchorRow = detectHeaderRowByAnchor(ws, sourceId);
            if (anchorRow > 0) {
                return anchorRow;
            }
            int detected = detectSourceSheetHeaderRow(ws, sourceId);
            if (detected > 0) {
                return detected;
            }
        }
        if (hr > 0) {
            return hr;
        }
        return BottleneckConstants.DEFAULT_SHEET_HDR_ROW;
    }

    /** 对齐 VBA DetectSourceSheetHeaderRow（锚点失败后扫描像表头的行） */
    private static int detectSourceSheetHeaderRow(Sheet ws, int sourceId) {
        int anchor = detectHeaderRowByAnchor(ws, sourceId);
        if (anchor > 0) {
            return anchor;
        }
        for (int r = 1; r <= 30; r++) {
            if (rowLooksLikeTableHeader(ws, r) && rowMatchesHeaderAnchor(ws, sourceId, r)) {
                return r;
            }
        }
        for (int r = 1; r <= 30; r++) {
            if (rowLooksLikeTableHeader(ws, r)) {
                return r;
            }
        }
        return 0;
    }

    private static int lookupHdrRowFromUserList(BottleneckIntegrateContext ctx, String sheetName) {
        if (ctx.getWsUser() == null || sheetName == null || sheetName.isEmpty()) {
            return 0;
        }
        for (int r = BottleneckConstants.UI_LIST_START_ROW; r <= BottleneckConstants.UI_LIST_MAX_ROW; r++) {
            String name = BottleneckExcelUtils.cellString(ctx.getWsUser(), r - 1,
                    BottleneckConstants.UI_COL_NAME - 1);
            if (name.isEmpty()) {
                continue;
            }
            if (name.equalsIgnoreCase(sheetName)) {
                String hr = BottleneckExcelUtils.cellString(ctx.getWsUser(), r - 1,
                        BottleneckConstants.UI_COL_HDR_ROW - 1);
                try {
                    int v = (int) Double.parseDouble(hr.trim());
                    if (v > 0) {
                        return v;
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return 0;
    }

    static String sheetLogicalKey(Sheet ws) {
        if (ws == null) {
            return "";
        }
        String nm = ws.getSheetName();
        if (BottleneckConstants.SHEET_PLAN.equalsIgnoreCase(nm)) {
            return BottleneckConstants.SHEET_PLAN;
        }
        if (BottleneckConstants.SHEET_MAT.equalsIgnoreCase(nm)) {
            return BottleneckConstants.SHEET_MAT;
        }
        if (nm.toUpperCase(Locale.ROOT).contains("BOM")) {
            return "BOM";
        }
        if (BottleneckConstants.SHEET_STOCK.equalsIgnoreCase(nm)
                || nm.contains("库存")) {
            return BottleneckConstants.SHEET_STOCK;
        }
        if (BottleneckConstants.SHEET_RD.equalsIgnoreCase(nm)
                || nm.contains("RD")) {
            return BottleneckConstants.SHEET_RD;
        }
        if (BottleneckConstants.SHEET_ARRIVE.equalsIgnoreCase(nm)
                || nm.contains("到料")) {
            return BottleneckConstants.SHEET_ARRIVE;
        }
        return nm;
    }

    static int sourceIdForWs(Sheet ws) {
        String key = sheetLogicalKey(ws);
        if (BottleneckConstants.SHEET_PLAN.equalsIgnoreCase(key)) {
            return SRC_PLAN;
        }
        if ("BOM".equalsIgnoreCase(key)) {
            return SRC_BOM;
        }
        if (BottleneckConstants.SHEET_MAT.equalsIgnoreCase(key)) {
            return SRC_MAT;
        }
        if (BottleneckConstants.SHEET_STOCK.equalsIgnoreCase(key)) {
            return SRC_STOCK;
        }
        if (key.contains("RD") || BottleneckConstants.SHEET_RD.equalsIgnoreCase(key)) {
            return SRC_RD;
        }
        if (BottleneckConstants.SHEET_ARRIVE.equalsIgnoreCase(key)) {
            return SRC_ARRIVE;
        }
        return 0;
    }

    private static boolean rowLooksLikeTableHeader(Sheet ws, int rowIdx) {
        if (ws == null || rowIdx < 1) {
            return false;
        }
        int lastC = BottleneckExcelUtils.lastColWithData(ws, rowIdx - 1);
        int n = 0;
        for (int c = 0; c <= lastC; c++) {
            if (!BottleneckExcelUtils.cellString(ws, rowIdx - 1, c).isEmpty()) {
                n++;
            }
        }
        return n >= 2;
    }

    private static boolean rowMatchesHeaderAnchor(Sheet ws, int sourceId, int hdrRow) {
        if (ws == null || hdrRow < 1) {
            return false;
        }
        switch (sourceId) {
            case SRC_PLAN:
                return planRowHasModelAnchor(ws, hdrRow) && planRowHasProcAnchor(ws, hdrRow);
            case SRC_BOM:
                return findAnchorColExact(ws, hdrRow, "料号") > 0;
            case SRC_ARRIVE:
                // 窄表「到料计划」用「料号」；看板/整表常用「物料号」
                return findAnchorColExact(ws, hdrRow, "料号") > 0
                        || findAnchorColExact(ws, hdrRow, "物料号") > 0
                        || findAnchorColExact(ws, hdrRow, "PN") > 0;
            case SRC_MAT:
            case SRC_STOCK:
                return findAnchorColExact(ws, hdrRow, "物料号") > 0;
            case SRC_RD:
                return findAnchorColExact(ws, hdrRow, "BOM料号") > 0;
            default:
                return false;
        }
    }

    private static int detectHeaderRowByAnchor(Sheet ws, int sourceId) {
        if (ws == null) {
            return 0;
        }
        for (int r = 1; r <= 30; r++) {
            if (rowMatchesHeaderAnchor(ws, sourceId, r)) {
                return r;
            }
        }
        return 0;
    }

    private static boolean planRowHasModelAnchor(Sheet ws, int hdrRow) {
        return BottleneckColumnMapResolver.findColExactInRow(ws, hdrRow, "机型", "机种") > 0
                || BottleneckColumnMapResolver.findColContainsInRow(ws, hdrRow, "机型", "机种") > 0;
    }

    private static boolean planRowHasProcAnchor(Sheet ws, int hdrRow) {
        return BottleneckColumnMapResolver.findColExactInRow(ws, hdrRow, "制程端", "制程端/PCBA料号", "制程") > 0
                || BottleneckColumnMapResolver.findColContainsInRow(ws, hdrRow, "制程端", "制程") > 0;
    }

    private static int findAnchorColExact(Sheet ws, int hdrRow, String anchorText) {
        return BottleneckColumnMapResolver.findColExactInRow(ws, hdrRow, anchorText);
    }
}
