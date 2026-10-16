package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;

/**
 * 从表头行解析固定列位置（兼容「4 列 Join + PC」与「2 列 Join + PC」等模版差异）。
 */
public final class PpSheetLayout {

    public final int joinColStart;
    public final int joinColEnd;
    public final int pcCol;
    public final int productFamilyCol;
    public final int pmCol;
    public final int projectNameCol;
    public final int projectCodeCol;
    public final int batchQtyCol;
    public final int lineTypeCol;
    public final int processStageCol;
    public final int processSubCol;
    public final int priorityCol;
    public final int itemCol;

    private PpSheetLayout(int joinColStart, int joinColEnd, int pcCol, int productFamilyCol, int pmCol,
                          int projectNameCol, int projectCodeCol, int batchQtyCol, int lineTypeCol,
                          int processStageCol, int processSubCol, int priorityCol, int itemCol) {
        this.joinColStart = joinColStart;
        this.joinColEnd = joinColEnd;
        this.pcCol = pcCol;
        this.productFamilyCol = productFamilyCol;
        this.pmCol = pmCol;
        this.projectNameCol = projectNameCol;
        this.projectCodeCol = projectCodeCol;
        this.batchQtyCol = batchQtyCol;
        this.lineTypeCol = lineTypeCol;
        this.processStageCol = processStageCol;
        this.processSubCol = processSubCol;
        this.priorityCol = priorityCol;
        this.itemCol = itemCol;
    }

    /** Beta~Ramp 项目表（第 1 行表头）。 */
    public static PpSheetLayout forBetaHeader(Row header) {
        return resolve(header, 4, 13, false);
    }

    /** 良率 / 投产明细（第 3 行表头）。 */
    public static PpSheetLayout forYieldOrDetailHeader(Row header) {
        return resolve(header, 4, 15, true);
    }

    public int metaMergeColStart0() {
        return joinColStart;
    }

    /** 合并区：Join ~ 优先级（不含 Item 与周期列）。 */
    public int metaMergeColEnd0() {
        if (priorityCol >= 0) {
            return priorityCol;
        }
        return itemCol - 1;
    }

    public int blankScanFromCol0() {
        return joinColStart;
    }

    public int blankScanToCol0() {
        return Math.max(processSubCol, itemCol - 1);
    }

    private static PpSheetLayout resolve(Row header, int fallbackPc, int fallbackItem, boolean withPriority) {
        if (header == null) {
            throw new IllegalArgumentException("表头为空");
        }
        int itemCol = findColumn(header, "Item", fallbackItem);
        int pcCol = findColumn(header, "PC", fallbackPc);
        int productFamilyCol = findAnyColumn(header, new String[]{"产品组", "ProductFamily"}, pcCol + 1);
        int pmCol = findColumn(header, "PM", productFamilyCol + 1);
        int projectNameCol = findAnyColumn(header, new String[]{"项目名称", "ProjectName"}, pmCol + 1);
        int projectCodeCol = findAnyColumn(header, new String[]{"项目代码", "ProjectCode"}, projectNameCol + 1);
        int batchQtyCol = findAnyColumn(header, new String[]{"批量", "厂区", "BatchQty"}, projectCodeCol + 1);
        int lineTypeCol = findAnyColumn(header, new String[]{"线别", "LineType"}, batchQtyCol + 1);
        int processStageCol = findAnyColumn(header, new String[]{"制程", "ProcessStage"}, lineTypeCol + 1);
        int processSubCol = findAnyColumn(header, new String[]{"制程细分", "制程周期", "ProcessSub"}, processStageCol + 1);
        int priorityCol = withPriority ? findAnyColumn(header, new String[]{"优先级", "PriorityLevel"}, processSubCol + 1)
                : -1;
        int joinColStart = 0;
        int joinColEnd = Math.max(0, pcCol - 1);
        return new PpSheetLayout(joinColStart, joinColEnd, pcCol, productFamilyCol, pmCol, projectNameCol,
                projectCodeCol, batchQtyCol, lineTypeCol, processStageCol, processSubCol, priorityCol, itemCol);
    }

    private static int findColumn(Row header, String name, int fallback) {
        int limit = Math.min(header.getLastCellNum(), 160);
        for (int c = 0; c < limit; c++) {
            Cell cell = header.getCell(c);
            String t = cell == null ? "" : com.pva.excel.CellValues.rawCellText(cell).trim();
            if (name.equalsIgnoreCase(t)) {
                return c;
            }
        }
        return fallback;
    }

    private static int findAnyColumn(Row header, String[] names, int fallback) {
        int limit = Math.min(header.getLastCellNum(), 160);
        for (int c = 0; c < limit; c++) {
            Cell cell = header.getCell(c);
            String t = cell == null ? "" : com.pva.excel.CellValues.rawCellText(cell).trim();
            for (String name : names) {
                if (name.equalsIgnoreCase(t) || name.equals(t)) {
                    return c;
                }
            }
        }
        return fallback;
    }
}
