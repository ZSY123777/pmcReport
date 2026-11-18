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

    /** 与模版一致：产品线 Join 列不合并，从 PC 列起合并到优先级。 */
    public int metaMergeColStart0() {
        return pcCol;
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
        int productFamilyCol = findAnyColumn(header, new String[]{"产品组", "产品族", "ProductFamily"}, pcCol + 1);
        int pmCol = findColumn(header, "PM", productFamilyCol + 1);
        int projectNameCol = findAnyColumn(header, new String[]{"项目名称", "ProjectName"}, pmCol + 1);
        int projectCodeCol = findAnyColumn(header, new String[]{"项目代码", "ProjectCode"}, projectNameCol + 1);
        int batchQtyCol = findAnyColumn(header, new String[]{"批量", "厂区", "厂别", "BatchQty"}, projectCodeCol + 1);
        int lineTypeCol = findAnyColumn(header, new String[]{"线别", "组织", "LineType"}, batchQtyCol + 1);
        int processStageCol = findAnyColumn(header, new String[]{"制程", "ProcessStage"}, lineTypeCol + 1);
        int processSubCol = findAnyColumn(header, new String[]{"制程细分", "制程周期", "ProcessSub"}, processStageCol + 1);
        // 优先级：先按表头名找，找不到时用 Item 前的那一列（页面固定顺序：制程周期 → 优先级 → Item）
        int priorityCol = -1;
        if (withPriority) {
            priorityCol = findAnyColumn(header, new String[]{"优先级", "PriorityLevel"}, processSubCol + 1);
            if (priorityCol <= processSubCol && itemCol > processSubCol + 1) {
                priorityCol = itemCol - 1;
            }
        }
        int joinColStart = 0;
        // PC 已在 A 列（Join 列已物理删除）时不能再把 A 当 Join 列，否则 PC 会被清空/隐藏。
        int joinColEnd = pcCol > 0 ? pcCol - 1 : -1;
        return new PpSheetLayout(joinColStart, joinColEnd, pcCol, productFamilyCol, pmCol, projectNameCol,
                projectCodeCol, batchQtyCol, lineTypeCol, processStageCol, processSubCol, priorityCol, itemCol);
    }

    /** 表头文字 → 0-based 列号，给不经过 POI 的导出用。 */
    static PpSheetLayout forNameMap(java.util.Map<String, Integer> cols, boolean withPriority) {
        int itemCol = nameOf(cols, new String[]{"Item"}, withPriority ? 15 : 13);
        int pcCol = nameOf(cols, new String[]{"PC"}, 4);
        int productFamilyCol = nameOf(cols, new String[]{"产品组", "产品族", "ProductFamily"}, pcCol + 1);
        int pmCol = nameOf(cols, new String[]{"PM"}, productFamilyCol + 1);
        int projectNameCol = nameOf(cols, new String[]{"项目名称", "ProjectName"}, pmCol + 1);
        int projectCodeCol = nameOf(cols, new String[]{"项目代码", "ProjectCode"}, projectNameCol + 1);
        int batchQtyCol = nameOf(cols, new String[]{"批量", "厂区", "厂别", "BatchQty"}, projectCodeCol + 1);
        int lineTypeCol = nameOf(cols, new String[]{"线别", "组织", "LineType"}, batchQtyCol + 1);
        int processStageCol = nameOf(cols, new String[]{"制程", "ProcessStage"}, lineTypeCol + 1);
        int processSubCol = nameOf(cols, new String[]{"制程细分", "制程周期", "ProcessSub"}, processStageCol + 1);
        int priorityCol = withPriority ? nameOf(cols, new String[]{"优先级", "PriorityLevel"}, processSubCol + 1) : -1;
        int joinColEnd = pcCol > 0 ? pcCol - 1 : -1;
        return new PpSheetLayout(0, joinColEnd, pcCol, productFamilyCol, pmCol, projectNameCol, projectCodeCol,
                batchQtyCol, lineTypeCol, processStageCol, processSubCol, priorityCol, itemCol);
    }

    private static int nameOf(java.util.Map<String, Integer> cols, String[] names, int fallback) {
        if (cols == null) {
            return fallback;
        }
        for (java.util.Map.Entry<String, Integer> e : cols.entrySet()) {
            String t = e.getKey() == null ? "" : e.getKey().trim();
            for (String name : names) {
                if (name.equalsIgnoreCase(t) || name.equals(t)) {
                    return e.getValue();
                }
            }
        }
        return fallback;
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
