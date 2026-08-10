package com.poi.service.tuv;

/**
 * 瓶颈汇总处理进度回调（0~100）
 */
@FunctionalInterface
public interface TuvFormulaProgressReporter {

    void report(int percent, String stage);

    static TuvFormulaProgressReporter noop() {
        return (p, s) -> { /* no-op */ };
    }
}
