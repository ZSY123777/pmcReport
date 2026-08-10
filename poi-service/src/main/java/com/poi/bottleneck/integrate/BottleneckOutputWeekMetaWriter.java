package com.poi.bottleneck.integrate;

import org.apache.poi.ss.usermodel.Sheet;

/**
 * 输出周列映射（Java 内存 {@link BottleneckWeekColMap}）；_L1Meta 仅表头，不再写 C:F 周元数据。
 */
public final class BottleneckOutputWeekMetaWriter {

    private BottleneckOutputWeekMetaWriter() {
    }

    public static void write(BottleneckIntegrateContext ctx, Sheet wsOut, int weekCnt) {
        if (wsOut == null || weekCnt < 1) {
            return;
        }
        BottleneckWeekColMap map = ctx.getWeekColMap();
        if (map == null) {
            map = BottleneckWeekColMap.build(ctx, wsOut, weekCnt);
            ctx.setWeekColMap(map);
        }
    }

    public static void hideWeekMetaRows(Sheet wsOut) {
        // no-op
    }
}
