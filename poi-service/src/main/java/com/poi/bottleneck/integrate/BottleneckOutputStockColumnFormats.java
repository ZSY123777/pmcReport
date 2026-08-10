package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 输出表库存列（O/P/Q 等）千分位样式：公式版与数值版共用，对齐内嵌版式 {@link BottleneckConstants#NUM_FMT_STOCK_THOUSAND}。
 */
public final class BottleneckOutputStockColumnFormats {

    private BottleneckOutputStockColumnFormats() {
    }

    public static void applyForRow(BottleneckIntegrateContext ctx, Sheet wsOut, int rowR1,
                                    BottleneckOutputColumnMap cols) {
        if (ctx == null || wsOut == null || cols == null || ctx.getWorkbook() == null || rowR1 < 1) {
            return;
        }
        int embRow = BottleneckConstants.ROW_DATA_START;
        int r0 = rowR1 - 1;
        for (int col : stockOutCols(cols)) {
            BottleneckExcelUtils.ensureStockColumnFormatFromEmbed(ctx, wsOut, r0, col, embRow);
        }
    }

    public static void applyForGroup(BottleneckIntegrateContext ctx, Sheet wsOut, int grpFirstRow,
                                    List<String> grp) {
        if (grp == null || grp.isEmpty()) {
            return;
        }
        BottleneckOutputColumnMap cols = cols(ctx);
        int baseRow = grpFirstRow;
        for (String matKey : grp) {
            BottleneckMaterialItem mat = ctx.getMatStore().get(matKey);
            if (mat == null) {
                baseRow += BottleneckConstants.BLOCK_SIZE;
                continue;
            }
            String pn = mat.getPn() == null ? "" : mat.getPn().trim();
            if (!pn.isEmpty()) {
                if (mat.isMerged()) {
                    for (int i = 0; i < mat.getMembers().size() && i < BottleneckConstants.BLOCK_SIZE; i++) {
                        if (!isFirstMemberPn(mat.getMembers(), i)) {
                            continue;
                        }
                        applyForRow(ctx, wsOut, baseRow + i, cols);
                    }
                } else {
                    applyForRow(ctx, wsOut, baseRow, cols);
                }
            }
            baseRow += BottleneckConstants.BLOCK_SIZE;
        }
    }

    public static void applyForModel(BottleneckIntegrateContext ctx, Sheet wsOut,
                                      List<String> procOrder, Map<String, List<String>> procItems) {
        if (procOrder == null || procItems == null) {
            return;
        }
        int baseRow = BottleneckConstants.OUT_ROW_DATA_START;
        for (String planProc : procOrder) {
            List<String> grp = procItems.get(planProc);
            if (grp == null || grp.isEmpty()) {
                continue;
            }
            baseRow += BottleneckConstants.GROUP_HDR_ROWS;
            applyForGroup(ctx, wsOut, baseRow, grp);
            baseRow += grp.size() * BottleneckConstants.BLOCK_SIZE;
        }
    }

    private static BottleneckOutputColumnMap cols(BottleneckIntegrateContext ctx) {
        BottleneckOutputColumnMap m = ctx.getOutCols();
        if (m == null) {
            m = BottleneckOutputColumnMap.resolve(ctx);
            ctx.setOutCols(m);
        }
        return m;
    }

    private static int[] stockOutCols(BottleneckOutputColumnMap cols) {
        return new int[]{
                cols.rdStkM5000(), cols.rdStkM2000(), cols.rdOpr(), cols.rdStk(), cols.rdOpen()
        };
    }

    static boolean isFirstMemberPn(List<BottleneckMaterialItem.Member> members, int idx) {
        if (members == null || idx < 0 || idx >= members.size()) {
            return false;
        }
        String pn = members.get(idx).getPn();
        if (pn == null || pn.trim().isEmpty()) {
            return false;
        }
        String key = pn.trim().toUpperCase(Locale.ROOT);
        for (int i = 0; i < idx; i++) {
            String prev = members.get(i).getPn();
            if (prev != null && prev.trim().toUpperCase(Locale.ROOT).equals(key)) {
                return false;
            }
        }
        return true;
    }
}
