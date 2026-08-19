package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;

/**
 * 公式直连源表：集成时烘焙有界区域字面量，不经 {@code _L1Meta} 间接层。
 */
public final class BottleneckFormulaDirectRefs {

    private BottleneckFormulaDirectRefs() {
    }

    public static String colRng(BottleneckIntegrateContext ctx, Sheet ws, int col1Based, int anchorCol0Based) {
        return BottleneckOutputHdrColCache.colRange(ctx, ws, col1Based, anchorCol0Based);
    }

    public static String dataRng(BottleneckIntegrateContext ctx, Sheet ws) {
        return BottleneckOutputHdrColCache.dataRange(ctx, ws);
    }

    public static String hdrRowRng(BottleneckIntegrateContext ctx, Sheet ws) {
        if (ws == null) {
            return "";
        }
        int hdr = ctx.getSheetHeaderRow(ws);
        int lastCol = BottleneckExcelUtils.lastColWithData(ws, hdr - 1) + 1;
        if (lastCol < 1) {
            lastCol = 1;
        }
        String sh = BottleneckExcelUtils.sheetRefName(ws);
        String last = BottleneckExcelUtils.colLetter(lastCol);
        return sh + "!$A$" + hdr + ":$" + last + "$" + hdr;
    }

    public static String colLit(int col1Based) {
        return BottleneckFormulaContext.col(col1Based);
    }

    public static String bomModelCol(BottleneckIntegrateContext ctx) {
        return colRng(ctx, ctx.getWsBom(), ctx.getBomColModel(), ctx.getBomColModel() - 1);
    }

    public static String bomProcCol(BottleneckIntegrateContext ctx) {
        return colRng(ctx, ctx.getWsBom(), ctx.getBomColProc(), ctx.getBomColModel() - 1);
    }

    public static String bomPnCol(BottleneckIntegrateContext ctx) {
        return colRng(ctx, ctx.getWsBom(), ctx.getBomColPn(), ctx.getBomColModel() - 1);
    }

    public static String bomQtyCol(BottleneckIntegrateContext ctx) {
        return colRng(ctx, ctx.getWsBom(), ctx.getBomColQty(), ctx.getBomColModel() - 1);
    }

    public static String bomProjectCol(BottleneckIntegrateContext ctx) {
        return colRng(ctx, ctx.getWsBom(), ctx.getBomColProject(), ctx.getBomColModel() - 1);
    }

    public static String bomRetCol(BottleneckIntegrateContext ctx, int returnCol) {
        return colRng(ctx, ctx.getWsBom(), returnCol, ctx.getBomColModel() - 1);
    }

    public static String matCol(BottleneckIntegrateContext ctx, int col1Based) {
        int anchor = ctx.getMatColPn() > 0 ? ctx.getMatColPn() - 1 : col1Based - 1;
        return colRng(ctx, ctx.getWsMat(), col1Based, anchor);
    }

    public static String rdCol(BottleneckIntegrateContext ctx, int col1Based) {
        int anchor = ctx.getRdColPn() > 0 ? ctx.getRdColPn() - 1 : col1Based - 1;
        return colRng(ctx, ctx.getWsRd(), col1Based, anchor);
    }

    public static String stkCol(BottleneckIntegrateContext ctx, int col1Based) {
        int anchor = ctx.getStkColPn() > 0 ? ctx.getStkColPn() - 1 : col1Based - 1;
        return colRng(ctx, ctx.getWsStock(), col1Based, anchor);
    }

    public static String arrCol(BottleneckIntegrateContext ctx, int col1Based) {
        int anchor = ctx.getArrColPn() > 0 ? ctx.getArrColPn() - 1 : col1Based - 1;
        return colRng(ctx, ctx.getWsArrive(), col1Based, anchor);
    }

    public static String planModelCol(BottleneckIntegrateContext ctx) {
        int anchor = ctx.getPlanColModel() > 0 ? ctx.getPlanColModel() - 1 : 0;
        return colRng(ctx, ctx.getWsPlan(), ctx.getPlanColModel(), anchor);
    }

    public static String planProcCol(BottleneckIntegrateContext ctx) {
        int anchor = ctx.getPlanColModel() > 0 ? ctx.getPlanColModel() - 1 : 0;
        return colRng(ctx, ctx.getWsPlan(), ctx.getPlanColProc(), anchor);
    }
}
