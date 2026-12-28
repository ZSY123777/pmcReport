package com.pva.feishu;

/**
 * 多维表格只读 GET 全局限速，避免连续 list_records 触发飞书 1254290。
 */
public final class FeishuBitableReadPacer {

    private static final long MIN_GAP_MS = 320L;
    private static long lastRequestAt;

    private FeishuBitableReadPacer() {
    }

    public static void beforeRead() throws InterruptedException {
        synchronized (FeishuBitableReadPacer.class) {
            long elapsed = System.currentTimeMillis() - lastRequestAt;
            if (elapsed < MIN_GAP_MS) {
                Thread.sleep(MIN_GAP_MS - elapsed);
            }
            lastRequestAt = System.currentTimeMillis();
        }
    }
}