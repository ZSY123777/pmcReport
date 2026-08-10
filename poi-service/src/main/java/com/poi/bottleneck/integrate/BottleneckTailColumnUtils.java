package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;

/** 尾部列共用工具（公式版/数值版） */
public final class BottleneckTailColumnUtils {

    private BottleneckTailColumnUtils() {
    }

    public static int resolveTailEndCol(BottleneckIntegrateContext ctx) {
        int tailStart = ctx.getColGapDays();
        int tailEnd = ctx.getTailEndOut();
        if (tailStart < 1) {
            return 0;
        }
        if (tailEnd < tailStart) {
            tailEnd = ctx.getColOrderNote() > 0 ? ctx.getColOrderNote()
                    : ctx.outColFromEmbed(BottleneckConstants.COL_TAIL_END);
        }
        return tailEnd;
    }

    /** 对齐 VBA ClearBlockTailNonMainRows：清空 mainR+1…ordR 尾部区，保留主行 */
    public static void clearBlockTailNonMainRows(Sheet wsOut, int mainR, int tailStartCol, int tailEndCol) {
        if (tailStartCol < 1 || tailEndCol < tailStartCol) {
            return;
        }
        int ordR = mainR + BottleneckConstants.BLOCK_SIZE - 1;
        if (ordR > mainR) {
            BottleneckExcelUtils.clearRange(wsOut, mainR, tailStartCol - 1, ordR - 1, tailEndCol - 1);
        }
    }
}
