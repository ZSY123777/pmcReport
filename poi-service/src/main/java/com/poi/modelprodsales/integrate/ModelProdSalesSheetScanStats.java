package com.poi.modelprodsales.integrate;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 单 Sheet 扫描统计（写入集成日志）。
 */
@Data
public class ModelProdSalesSheetScanStats {

    private final String sheetName;
    private int headerRow0 = -1;
    private int lastRow0;
    private int lastRowWithKey0 = -1;
    private int dataStartRow0;
    private int rowsScanned;
    private int rowsWithAnyKey;
    private int rowsAdded;
    private int rowsDuplicate;
    private int rowsEmpty;
    private int monthHeadersMatched;
    private int monthHeadersExpected;
    private boolean earlyStopped;
    private boolean skipped;
    private String skipReason;

    public ModelProdSalesSheetScanStats(String sheetName) {
        this.sheetName = sheetName;
    }

    public void toLogLines(ModelProdSalesIntegrateLog log) {
        if (skipped) {
            log.info("Sheet「" + sheetName + "」跳过：" + skipReason);
            return;
        }
        log.info("Sheet「" + sheetName + "」表头行=" + (headerRow0 + 1)
                + "，物理末行=" + (lastRow0 + 1)
                + "，有效数据末行=" + (lastRowWithKey0 >= 0 ? lastRowWithKey0 + 1 : "—")
                + "，扫描数据行=" + rowsScanned
                + "（自第 " + (dataStartRow0 + 1) + " 行起）");
        log.info("  → 有四键=" + rowsWithAnyKey
                + "，新增=" + rowsAdded
                + "，重复跳过=" + rowsDuplicate
                + "，空行跳过=" + rowsEmpty
                + (earlyStopped ? "，已提前停止扫描" : ""));
        log.info("  → 月表头匹配=" + monthHeadersMatched + "/" + monthHeadersExpected);
    }
}
