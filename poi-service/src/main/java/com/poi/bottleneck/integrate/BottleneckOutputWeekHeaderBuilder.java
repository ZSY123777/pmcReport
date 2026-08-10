package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

/**
 * 输出表周表头与第 1 行累积天数。
 * 数值版：第 1 行 Java 算值；公式版：第 1 行仅写公式（对齐 VBA {@code mUseFormulas}），不写缓存数值。
 */
public final class BottleneckOutputWeekHeaderBuilder {

    private BottleneckOutputWeekHeaderBuilder() {
    }

    /** 公式版：周表头 + 天数行公式（单元格类型为公式，非纯数值） */
    public static void buildForFormula(BottleneckIntegrateContext ctx, Sheet wsOut, int weekCnt) {
        buildWeekHeaders(ctx, wsOut, weekCnt, true);
    }

    /** 数值版：周表头 + 天数行纯数值（不写公式） */
    public static void buildForValue(BottleneckIntegrateContext ctx, Sheet wsOut, int weekCnt) {
        buildWeekHeaders(ctx, wsOut, weekCnt, false);
    }

    /** 末步：第 2 行有表头的列补写天数公式（不碰数值） */
    public static void reapplyLtDaysFromHeaders(BottleneckIntegrateContext ctx, Sheet wsOut, int weekCnt) {
        applyLtDaysFormulas(ctx, wsOut, weekCnt, false);
    }

    /** 公式版落盘前：确保第 1 行周列均为公式格；缺公式的列强制重写（不写缓存数值）。 */
    public static void ensureLtDaysFormulas(BottleneckIntegrateContext ctx, Sheet wsOut, int weekCnt) {
        applyLtDaysFormulas(ctx, wsOut, weekCnt, true);
    }

    private static void applyLtDaysFormulas(BottleneckIntegrateContext ctx, Sheet wsOut, int weekCnt,
                                           boolean ensureOnly) {
        if (wsOut == null || weekCnt < 1) {
            return;
        }
        int weekStart = resolveOutCols(ctx).weekStart();
        if (!ensureOnly) {
            fillUniversalLtDaysRow(ctx, wsOut, weekStart, weekCnt);
        } else {
            ensureUniversalLtDaysRow(ctx, wsOut, weekStart, weekCnt);
        }
    }

    /** 公式版：同一条 LET 公式写入每个有周表头的列（生成一次，向右填充） */
    private static void fillUniversalLtDaysRow(BottleneckIntegrateContext ctx, Sheet wsOut,
                                               int weekStart, int weekCnt) {
        String inner = BottleneckFormulaBuilder.weekCumDaysUniversalRow(weekStart);
        String formula = "=" + inner;
        if (formula.length() > BottleneckFormulaBuilder.EXCEL_MAX_FORMULA_LEN + 1) {
            throw new IllegalStateException("天数行通用公式超长 len=" + (formula.length() - 1));
        }
        int row0 = BottleneckConstants.ROW_LT_DAYS - 1;
        int endCol = weekEndCol(ctx, weekStart, weekCnt);
        for (int outCol = weekStart; outCol <= endCol; outCol++) {
            if (BottleneckExcelUtils.cellString(wsOut, BottleneckConstants.ROW_HDR - 1, outCol - 1).isEmpty()) {
                continue;
            }
            BottleneckExcelUtils.setFormula(wsOut, row0, outCol - 1, formula);
            validateLtDaysFormulaCell(wsOut, outCol);
        }
    }

    /** 落盘前：缺公式的周列补写通用公式 */
    private static void ensureUniversalLtDaysRow(BottleneckIntegrateContext ctx, Sheet wsOut,
                                                 int weekStart, int weekCnt) {
        String inner = BottleneckFormulaBuilder.weekCumDaysUniversalRow(weekStart);
        String formula = "=" + inner;
        int row0 = BottleneckConstants.ROW_LT_DAYS - 1;
        int endCol = weekEndCol(ctx, weekStart, weekCnt);
        for (int outCol = weekStart; outCol <= endCol; outCol++) {
            if (BottleneckExcelUtils.cellString(wsOut, BottleneckConstants.ROW_HDR - 1, outCol - 1).isEmpty()) {
                continue;
            }
            Cell cell = wsOut.getRow(row0) == null ? null : wsOut.getRow(row0).getCell(outCol - 1);
            if (cell == null || !BottleneckExcelUtils.isFormulaCell(cell)) {
                BottleneckExcelUtils.setFormula(wsOut, row0, outCol - 1, formula);
                validateLtDaysFormulaCell(wsOut, outCol);
            }
        }
    }

    private static int weekEndCol(BottleneckIntegrateContext ctx, int weekStart, int weekCnt) {
        return Math.min(
                weekStart + Math.max(weekCnt, 1) - 1,
                BottleneckOutputConditionalFormats.getPeriodDataEndCol(ctx));
    }

    public static int countLtDaysFormulas(Sheet wsOut, int weekStart, int weekCnt) {
        int n = 0;
        Row row = wsOut.getRow(BottleneckConstants.ROW_LT_DAYS - 1);
        for (int c = weekStart - 1; c < weekStart - 1 + weekCnt && c < BottleneckConstants.COL_TAIL_START - 1; c++) {
            Cell cell = row == null ? null : row.getCell(c);
            if (cell != null && BottleneckExcelUtils.isFormulaCell(cell)) {
                n++;
            }
        }
        return n;
    }

    private static void buildWeekHeaders(BottleneckIntegrateContext ctx, Sheet wsOut, int weekCnt,
                                          boolean formulaLtDays) {
        Sheet wsPlan = ctx.getWsPlan();
        if (weekCnt < 1 || wsPlan == null) {
            return;
        }
        BottleneckOutputColumnMap cols = resolveOutCols(ctx);
        int weekStart = cols.weekStart();
        clearOutputWeekHeaderArea(wsOut, weekStart);
        int hdrRow = ctx.getSheetHeaderRow(wsPlan);
        int last = BottleneckExcelUtils.lastColWithData(wsPlan, hdrRow - 1) + 1;
        int w = 0;
        for (int c = ctx.getPlanColWeekStart(); c <= last && w < weekCnt; c++) {
            String planHdr = BottleneckPlanWeekHdr.textAt(wsPlan, hdrRow, c);
            if (planHdr.isEmpty()) {
                continue;
            }
            w++;
            int outCol = weekStart + w - 1;
            BottleneckExcelUtils.setWeekHdrCell(wsOut, BottleneckConstants.ROW_HDR, outCol, planHdr);
            if (!formulaLtDays) {
                BottleneckWeekLtDaysValues.writeAtColumn(wsOut, outCol);
            }
        }
        if (formulaLtDays && w > 0) {
            fillUniversalLtDaysRow(ctx, wsOut, weekStart, w);
        }
        if (ctx.getOpLog() != null && w > 0) {
            String outHdr = BottleneckExcelUtils.cellString(wsOut, BottleneckConstants.ROW_HDR - 1, weekStart - 1);
            String planHdr0 = BottleneckPlanWeekHdr.textAt(wsPlan, hdrRow, ctx.getPlanColWeekStart());
            String sample = formulaLtDays
                    ? formulaSampleAt(wsOut, weekStart)
                    : String.valueOf(BottleneckExcelUtils.cellDouble(wsOut,
                    BottleneckConstants.ROW_LT_DAYS - 1, weekStart - 1));
            ctx.getOpLog().step("周表头", "计划表头行=" + hdrRow + " 周起点列="
                    + BottleneckExcelUtils.colLetter(ctx.getPlanColWeekStart())
                    + " 输出周起点=" + BottleneckExcelUtils.colLetter(weekStart)
                    + " 首周计划=" + planHdr0 + " 首周输出=" + outHdr
                    + " 天数样例=" + sample);
        }
    }

    private static void validateLtDaysFormulaCell(Sheet wsOut, int outCol) {
        int row0 = BottleneckConstants.ROW_LT_DAYS - 1;
        int col0 = outCol - 1;
        Row row = wsOut.getRow(row0);
        Cell cell = row == null ? null : row.getCell(col0);
        if (cell == null || !BottleneckExcelUtils.isFormulaCell(cell)) {
            throw new IllegalStateException("天数行第 " + outCol + " 列公式写入失败（不得落为常数）");
        }
        String f = BottleneckExcelUtils.cellFormulaText(cell);
        if (f.indexOf('@') >= 0) {
            throw new IllegalStateException("天数行第 " + outCol + " 列公式含 @: " + f);
        }
        if (f.contains("BottleneckPeriodSpanDays") || f.contains("BottleneckIsPeriodHdr")) {
            throw new IllegalStateException("天数行不得使用 VBA UDF: " + f);
        }
        if (!f.toUpperCase(java.util.Locale.ROOT).contains("LET(")) {
            throw new IllegalStateException("天数行须为通用 LET 公式: " + f);
        }
        if (!f.toUpperCase(java.util.Locale.ROOT).contains("SWITCH(") || !f.contains("DATEVALUE")) {
            throw new IllegalStateException("天数行须为 DATEVALUE+SWITCH 兼容版: " + f);
        }
        if (f.contains("$S$1") || f.contains("$T$1")) {
            throw new IllegalStateException("天数行不得引用首周单元格（删列会 #REF!）: " + f);
        }
    }

    private static String formulaSampleAt(Sheet wsOut, int outCol) {
        String f = BottleneckExcelUtils.cellFormulaText(wsOut, BottleneckConstants.ROW_LT_DAYS - 1, outCol - 1);
        if (f.length() > 48) {
            return f.substring(0, 48) + "…";
        }
        return f;
    }

    private static void clearOutputWeekHeaderArea(Sheet wsOut, int weekStartCol) {
        int endCol = Math.max(BottleneckConstants.COL_TAIL_START - 1, weekStartCol + 52);
        BottleneckExcelUtils.clearRange(wsOut,
                BottleneckConstants.ROW_LT_DAYS - 1, weekStartCol - 1,
                BottleneckConstants.ROW_HDR - 1, endCol - 1);
    }

    private static BottleneckOutputColumnMap resolveOutCols(BottleneckIntegrateContext ctx) {
        BottleneckOutputColumnMap m = ctx.getOutCols();
        if (m == null) {
            m = BottleneckOutputColumnMap.resolve(ctx);
            ctx.setOutCols(m);
        }
        return m;
    }
}