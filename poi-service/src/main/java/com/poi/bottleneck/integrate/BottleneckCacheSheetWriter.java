package com.poi.bottleneck.integrate;

import org.apache.poi.ss.usermodel.Sheet;
import org.springframework.stereotype.Component;

/**
 * 源表预读（数值版）+ {@code _L1Meta} 表头落盘。不再向 _L1Meta 写 KV 缓存区。
 */
@Component
public class BottleneckCacheSheetWriter {

    public static final String SHEET_META = L1MetaRegions.SHEET;

    private final BottleneckSourceDataLoader sourceDataLoader;

    public BottleneckCacheSheetWriter(BottleneckSourceDataLoader sourceDataLoader) {
        this.sourceDataLoader = sourceDataLoader;
    }

    /** 全工作簿：预读源表索引（数值版用）+ 写 _L1Meta 各 Sheet 表头行 */
    public void writeGlobal(BottleneckIntegrateContext ctx) {
        sourceDataLoader.loadGlobal(ctx);
        BottleneckOutputHdrColCache.write(ctx, null);
        if (ctx.getOpLog() != null) {
            ctx.getOpLog().step("Cache", "L1Meta:各源表表头已写入（公式直连源表）");
        }
    }

    /** 按机种：预读到料/RD 等（数值版用）；公式版不再写 _L1Meta 缓存 */
    public void writeModelScope(BottleneckIntegrateContext ctx, String modelKey, Sheet wsOut, int weekCnt) {
        sourceDataLoader.loadForModel(ctx, modelKey, wsOut, weekCnt);
    }
}
