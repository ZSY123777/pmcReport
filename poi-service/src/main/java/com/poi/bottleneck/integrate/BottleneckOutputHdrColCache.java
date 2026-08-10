package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFSheet;

/**
 * {@code _L1Meta}：仅落盘各源表（及输出表）表头行，供查阅/对照；公式直连源表，不读本 Sheet 元数据区。
 */
public final class BottleneckOutputHdrColCache {

    private static final String META_SHEET = "_L1Meta";
    private static final String MARKER = "BOTTLENECK_L1_HEADERS";
    private static final int DATA_LAST_ROW_PAD = 64;

    private BottleneckOutputHdrColCache() {
    }

    /** @deprecated 公式已改直连源表，保留枚举仅供历史测试/日志引用 */
    @Deprecated
    public enum Slot {
        PLAN_MODEL, PLAN_PROC, BOM_MODEL, BOM_PROC, BOM_PN, BOM_DO, BOM_QTY, BOM_SCRAP, BOM_PROJECT,
        MAT_PN, MAT_DESC, MAT_BUY, MAT_LT, MAT_MOQ, MAT_CATEGORY,
        STK_PN, STK_RD, STK_OPEN, STK_OPR, STK_FAC, STK_LS,
        RD_PN, RD_MODEL, RD_PROJ, ARR_PN, MAT_ASSEMBLY_SCRAP, MAT_VER, MAT_SUPP
    }

    /** @deprecated 公式已改直连源表 */
    @Deprecated
    public enum DataRng { BOM, PLAN, MAT, RD, STK, ARRIVE }

    public static void write(BottleneckIntegrateContext ctx, Sheet wsOut) {
        Workbook wb = ctx.getWorkbook();
        if (wb == null) {
            return;
        }
        Sheet meta = ensureMetaSheet(wb);
        BottleneckExcelUtils.setCellString(meta, 0, 0, MARKER);
        BottleneckExcelUtils.setCellString(meta, 0, 1, "Sheet");
        int row = 2;
        row = writeSheetHeaderRow(meta, row, ctx, ctx.getWsBom());
        row = writeSheetHeaderRow(meta, row, ctx, ctx.getWsPlan());
        row = writeSheetHeaderRow(meta, row, ctx, ctx.getWsMat());
        row = writeSheetHeaderRow(meta, row, ctx, ctx.getWsRd());
        row = writeSheetHeaderRow(meta, row, ctx, ctx.getWsStock());
        row = writeSheetHeaderRow(meta, row, ctx, ctx.getWsArrive());
        if (wsOut != null) {
            writeSheetHeaderRow(meta, row, ctx, wsOut);
        }
    }

    private static int writeSheetHeaderRow(Sheet meta, int row1Based, BottleneckIntegrateContext ctx, Sheet ws) {
        if (ws == null) {
            return row1Based;
        }
        int hdr0 = ctx.getSheetHeaderRow(ws) - 1;
        int lastCol = BottleneckExcelUtils.lastColWithData(ws, hdr0) + 1;
        if (lastCol < 1) {
            lastCol = 1;
        }
        int r0 = row1Based - 1;
        BottleneckExcelUtils.setCellString(meta, r0, 0, ws.getSheetName());
        for (int c = 1; c <= lastCol; c++) {
            BottleneckExcelUtils.setCellString(meta, r0, c,
                    BottleneckExcelUtils.cellString(ws, hdr0, c - 1));
        }
        return row1Based + 1;
    }

    static Sheet ensureMetaSheet(Workbook wb) {
        Sheet sh = wb.getSheet(META_SHEET);
        if (sh == null) {
            sh = wb.createSheet(META_SHEET);
        }
        if (sh instanceof XSSFSheet) {
            wb.setSheetHidden(wb.getSheetIndex(sh), true);
        }
        return sh;
    }

    /**
     * 集成时烘焙：源表单列有界区域（公式字面量）。
     * 末行只按锚定列（如物料主数据料号列）计算，保证同表同锚的各列等高，
     * 满足 XLOOKUP 查找区与返回区行数一致（勿再取目标列末行 max，否则会 2424/2425 错位）。
     */
    static String colRange(BottleneckIntegrateContext ctx, Sheet ws, int col1Based, int anchorCol0Based) {
        if (ws == null || col1Based < 1) {
            return "";
        }
        int hdr = ctx.getSheetHeaderRow(ws);
        int startRow = hdr + 1;
        int anchor = anchorCol0Based >= 0 ? anchorCol0Based : col1Based - 1;
        int last0 = BottleneckExcelUtils.lastRowWithData(ws, anchor);
        int lastRow = last0 + 1;
        if (lastRow < startRow) {
            lastRow = startRow;
        }
        lastRow = Math.min(lastRow + DATA_LAST_ROW_PAD, 50_000);
        String sh = BottleneckExcelUtils.sheetRefName(ws);
        String col = BottleneckExcelUtils.colLetter(col1Based);
        return sh + "!$" + col + "$" + startRow + ":$" + col + "$" + lastRow;
    }

    /** 集成时烘焙：源表矩形数据区 d（LET 内 INDEX 用） */
    static String dataRange(BottleneckIntegrateContext ctx, Sheet ws) {
        if (ws == null) {
            return "";
        }
        int hdr = ctx.getSheetHeaderRow(ws);
        int dataStart = hdr + 1;
        int lastRow = BottleneckExcelUtils.lastRowWithData(ws, 0) + 1;
        if (lastRow < dataStart) {
            lastRow = dataStart;
        }
        lastRow = Math.min(lastRow + DATA_LAST_ROW_PAD, 50_000);
        int lastCol = BottleneckExcelUtils.lastColWithData(ws, hdr - 1) + 1;
        if (lastCol < 26) {
            lastCol = 26;
        }
        String sheet = BottleneckExcelUtils.sheetRefName(ws);
        return sheet + "!$A$" + dataStart + ":$" + BottleneckExcelUtils.colLetter(lastCol) + "$" + lastRow;
    }
}
