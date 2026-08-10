package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;

/**
 * 公式生成上下文：集成时已解析的列号、数据区域、周列映射。
 * 公式只引用此处结果，不再在 Excel 内 XMATCH 定位字段/月份。
 */
public final class BottleneckFormulaContext {

    private static final int DATA_LAST_ROW_PAD = 64;

    private final BottleneckIntegrateContext ctx;
    private final BottleneckWeekColMap weekCols;

    private BottleneckFormulaContext(BottleneckIntegrateContext ctx, BottleneckWeekColMap weekCols) {
        this.ctx = ctx;
        this.weekCols = weekCols;
    }

    public static BottleneckFormulaContext of(BottleneckIntegrateContext ctx) {
        return new BottleneckFormulaContext(ctx, ctx.getWeekColMap());
    }

    public static BottleneckFormulaContext forOutput(BottleneckIntegrateContext ctx, Sheet wsOut, int weekCnt) {
        BottleneckWeekColMap map = BottleneckWeekColMap.build(ctx, wsOut, weekCnt);
        ctx.setWeekColMap(map);
        return new BottleneckFormulaContext(ctx, map);
    }

    public BottleneckIntegrateContext integrateContext() {
        return ctx;
    }

    public BottleneckWeekColMap weekCols() {
        return weekCols;
    }

    /** 1-based 列号字面量（供 INDEX(d,,n) 使用） */
    public static String col(int col1Based) {
        return col1Based < 1 ? "1" : String.valueOf(col1Based);
    }

    /**
     * 有界数据区：{@code '表'!$A$5:$AZ$5000}，替代整列 {@code A:AZ}。
     */
    public String dataRange(Sheet ws) {
        if (ws == null) {
            return "0";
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

    public int planWeekCol(int outCol) {
        return weekCols == null ? 0 : weekCols.planCol(outCol);
    }

    public int arriveWeekCol(int outCol) {
        return weekCols == null ? 0 : weekCols.arriveCol(outCol);
    }

    public int rdWeekCol(int outCol) {
        return weekCols == null ? 0 : weekCols.rdCol(outCol);
    }

    /** @deprecated 周列映射在 Java {@link BottleneckWeekColMap}，公式直连源表 */
    @Deprecated
    public static String weekMetaPlanRef(int outCol) {
        return String.valueOf(outCol);
    }

    @Deprecated
    public static String weekMetaArriveRef(int outCol) {
        return String.valueOf(outCol);
    }

    @Deprecated
    public static String weekMetaRdRef(int outCol) {
        return String.valueOf(outCol);
    }

    public static String cacheStkSheet() {
        return sheetRef(BottleneckCacheSheetWriter.SHEET_META);
    }

    public static String cacheBomSheet() {
        return sheetRef(BottleneckCacheSheetWriter.SHEET_META);
    }

    public static String cacheArrSheet() {
        return sheetRef(BottleneckCacheSheetWriter.SHEET_META);
    }

    public static String cacheRdSheet() {
        return sheetRef(BottleneckCacheSheetWriter.SHEET_META);
    }

    private static String sheetRef(String name) {
        return "'" + name.replace("'", "''") + "'";
    }
}
