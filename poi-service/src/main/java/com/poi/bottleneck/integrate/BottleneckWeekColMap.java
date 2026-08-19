package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;

import java.util.HashMap;
import java.util.Map;

/**
 * 输出周列 → 各源表真实列号（Month Cache，集成时一次计算）。
 */
public final class BottleneckWeekColMap {

    private final int weekStart;
    private final int weekCnt;
    private final int[] planCol;
    private final int[] arriveCol;
    private final int[] rdCol;

    private BottleneckWeekColMap(int weekStart, int weekCnt, int[] planCol, int[] arriveCol, int[] rdCol) {
        this.weekStart = weekStart;
        this.weekCnt = weekCnt;
        this.planCol = planCol;
        this.arriveCol = arriveCol;
        this.rdCol = rdCol;
    }

    public static BottleneckWeekColMap build(BottleneckIntegrateContext ctx, Sheet wsOut, int weekCnt) {
        BottleneckOutputColumnMap cols = ctx.getOutCols() != null
                ? ctx.getOutCols() : BottleneckOutputColumnMap.resolve(ctx);
        int weekStart = cols.weekStart();
        int[] plan = new int[Math.max(weekCnt, 0)];
        int[] arr = new int[Math.max(weekCnt, 0)];
        int[] rd = new int[Math.max(weekCnt, 0)];
        if (weekCnt < 1 || wsOut == null) {
            return new BottleneckWeekColMap(weekStart, 0, plan, arr, rd);
        }
        Map<String, Integer> arrHdrToCol = headerIndex(ctx.getWsArrive(), ctx);
        Map<String, Integer> rdHdrToCol = headerIndex(ctx.getWsRd(), ctx);
        Sheet wsPlan = ctx.getWsPlan();
        int planHdr = wsPlan == null ? 0 : ctx.getSheetHeaderRow(wsPlan);
        int planLast = wsPlan == null ? 0 : BottleneckExcelUtils.lastColWithData(wsPlan, planHdr - 1) + 1;
        int w = 0;
        for (int c = ctx.getPlanColWeekStart(); wsPlan != null && c <= planLast && w < weekCnt; c++) {
            if (BottleneckPlanWeekHdr.textAt(wsPlan, planHdr, c).isEmpty()) {
                continue;
            }
            int outCol = weekStart + w;
            plan[w] = c;
            String hdr = weekHdrOnOutput(wsOut, outCol);
            arr[w] = resolveHdrCol(arrHdrToCol, hdr);
            rd[w] = resolveHdrCol(rdHdrToCol, hdr);
            w++;
        }
        return new BottleneckWeekColMap(weekStart, w, plan, arr, rd);
    }

    private static Map<String, Integer> headerIndex(Sheet ws, BottleneckIntegrateContext ctx) {
        Map<String, Integer> m = new HashMap<>();
        if (ws == null) {
            return m;
        }
        int hdr = ctx.getSheetHeaderRow(ws);
        int last = BottleneckExcelUtils.lastColWithData(ws, hdr - 1) + 1;
        for (int c = 1; c <= last; c++) {
            String h = BottleneckExcelUtils.normHdr(BottleneckPlanWeekHdr.normalizeOutputWeekHdrText(
                    BottleneckPlanWeekHdr.textAt(ws, hdr, c)));
            if (!h.isEmpty() && !m.containsKey(h)) {
                m.put(h, c);
            }
        }
        return m;
    }

    private static String weekHdrOnOutput(Sheet wsOut, int outCol) {
        return BottleneckExcelUtils.normHdr(BottleneckPlanWeekHdr.normalizeOutputWeekHdrText(
                BottleneckExcelUtils.cellString(wsOut, BottleneckConstants.ROW_HDR - 1, outCol - 1)));
    }

    private static int resolveHdrCol(Map<String, Integer> hdrToCol, String hdr) {
        if (hdr == null || hdr.isEmpty() || hdrToCol == null || hdrToCol.isEmpty()) {
            return 0;
        }
        Integer c = hdrToCol.get(hdr);
        if (c != null) {
            return c;
        }
        for (Map.Entry<String, Integer> e : hdrToCol.entrySet()) {
            if (hdr.equalsIgnoreCase(e.getKey())) {
                return e.getValue();
            }
        }
        // 模糊：3/3-3/9 ↔ 2025/03/03~2025/03/09 等
        for (Map.Entry<String, Integer> e : hdrToCol.entrySet()) {
            if (BottleneckPlanWeekHdr.weekHeadersMatch(hdr, e.getKey())) {
                return e.getValue();
            }
        }
        return 0;
    }

    public int weekStart() {
        return weekStart;
    }

    public int weekCount() {
        return weekCnt;
    }

    private int indexForOutCol(int outCol) {
        if (outCol < weekStart || weekCnt < 1) {
            return -1;
        }
        int i = outCol - weekStart;
        return i < weekCnt ? i : -1;
    }

    public int planCol(int outCol) {
        int i = indexForOutCol(outCol);
        return i < 0 ? 0 : planCol[i];
    }

    public int arriveCol(int outCol) {
        int i = indexForOutCol(outCol);
        return i < 0 ? 0 : arriveCol[i];
    }

    public int rdCol(int outCol) {
        int i = indexForOutCol(outCol);
        return i < 0 ? 0 : rdCol[i];
    }
}
