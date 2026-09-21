package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCol;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCols;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTWorksheet;

/**
 * 产销汇总 Sheet 列宽（POI 单位：字符宽 × 256）。
 */
public final class ModelProdSalesColumnWidths {

    /** 约 11 个字符 — 月 2026-01、周 26/1/1 */
    private static final int W_PERIOD = 11 * 256;

    /** 约 14 个字符 — 部门、客户、量产PC 等 */
    private static final int W_SHORT = 14 * 256;

    /** 约 16 个字符 — 类别、配置、上月未开工单等 */
    private static final int W_MEDIUM = 16 * 256;

    /** 约 28 个字符 — 机种-DP/MRP / 项目号 / WIP */
    private static final int W_DP_MRP = 28 * 256;

    /** 约 12 个字符 — Total */
    private static final int W_BRIDGE = 12 * 256;

    /** 约 20 个字符 — 历史差异列宽（当前桥接仅 Total+备注） */
    private static final int W_BRIDGE_DIFF = 20 * 256;

    /** 备注 */
    private static final int W_NARROW = 10 * 256;

    private static final int W_SPACER = 2 * 256;

    private ModelProdSalesColumnWidths() {
    }

    /**
     * 默认导出视图：列宽；固定区全部可见。
     */
    public static void applyDefaultSheetView(Sheet sheet, ModelProdSalesColumnMap cols) {
        if (sheet instanceof XSSFSheet) {
            applyDefaultSheetView((XSSFSheet) sheet, cols);
            return;
        }
        int last = cols.totalCols() - 1;
        for (int c = 0; c <= last; c++) {
            sheet.setColumnHidden(c, ModelProdSalesLayout.isDefaultHiddenFixedCol(c));
            sheet.setColumnWidth(c, widthFor(c, cols));
        }
    }

    private static void applyDefaultSheetView(XSSFSheet sheet, ModelProdSalesColumnMap cols) {
        sheet.setDisplayGuts(false);
        CTWorksheet ct = sheet.getCTWorksheet();
        while (ct.sizeOfColsArray() > 0) {
            ct.removeCols(0);
        }
        CTCols ctCols = ct.addNewCols();
        int last = cols.totalCols() - 1;
        for (int c = 0; c <= last; c++) {
            CTCol col = ctCols.addNewCol();
            long excelCol = c + 1L;
            col.setMin(excelCol);
            col.setMax(excelCol);
            int width = widthFor(c, cols);
            col.setWidth((double) width / 256);
            col.setCustomWidth(true);
            if (ModelProdSalesLayout.isDefaultHiddenFixedCol(c)) {
                col.setHidden(true);
            }
        }
        for (int c = 0; c <= last; c++) {
            sheet.setColumnHidden(c, ModelProdSalesLayout.isDefaultHiddenFixedCol(c));
        }
    }

    /**
     * 冻结固定列（含「类别」）及表头行，横向滚动时保持可见。
     */
    public static void applyDefaultFreezePane(Sheet sheet) {
        sheet.createFreezePane(
                ModelProdSalesHeaderCatalog.plantFixedCount(),
                ModelProdSalesLayout.DEFAULT_FREEZE_ROW_SPLIT);
    }

    /**
     * 设置全部列宽，并取消隐藏/大纲（调试用）。
     */
    public static void applyAllVisible(Sheet sheet, ModelProdSalesColumnMap cols) {
        if (sheet instanceof XSSFSheet) {
            applyAllVisible((XSSFSheet) sheet, cols);
            return;
        }
        int last = cols.totalCols() - 1;
        for (int c = 0; c <= last; c++) {
            sheet.setColumnHidden(c, false);
            sheet.setColumnWidth(c, widthFor(c, cols));
        }
    }

    private static void applyAllVisible(XSSFSheet sheet, ModelProdSalesColumnMap cols) {
        sheet.setDisplayGuts(false);
        CTWorksheet ct = sheet.getCTWorksheet();
        while (ct.sizeOfColsArray() > 0) {
            ct.removeCols(0);
        }
        CTCols ctCols = ct.addNewCols();
        int last = cols.totalCols() - 1;
        for (int c = 0; c <= last; c++) {
            CTCol col = ctCols.addNewCol();
            long excelCol = c + 1L;
            col.setMin(excelCol);
            col.setMax(excelCol);
            int width = widthFor(c, cols);
            col.setWidth((double) width / 256);
            col.setCustomWidth(true);
        }
        for (int c = 0; c <= last; c++) {
            sheet.setColumnHidden(c, false);
        }
    }

    public static void apply(SheetLike sheet, ModelProdSalesColumnMap cols) {
        int last = cols.totalCols() - 1;
        for (int c = 0; c <= last; c++) {
            sheet.setColumnWidth(c, widthFor(c, cols));
        }
    }

    public static int widthFor(int col0, ModelProdSalesColumnMap cols) {
        if (col0 == ModelProdSalesHeaderCatalog.plantCategoryColIndex()) {
            return W_MEDIUM;
        }
        if (col0 >= 0 && col0 < ModelProdSalesHeaderCatalog.plantCategoryColIndex()) {
            if (col0 == ModelProdSalesLayout.colModel()
                    || col0 == ModelProdSalesLayout.colMajorModel()
                    || col0 == ModelProdSalesLayout.colProjectNo()
                    || col0 == ModelProdSalesLayout.colWipModule()
                    || col0 == ModelProdSalesLayout.colLastMonthOpen()) {
                return W_DP_MRP;
            }
            if (col0 == ModelProdSalesLayout.colConfig()
                    || col0 == ModelProdSalesLayout.colRdPc()
                    || col0 == ModelProdSalesLayout.colPlatform()
                    || col0 == ModelProdSalesLayout.colSmMm()) {
                return W_MEDIUM;
            }
            return W_SHORT;
        }
        if ((cols.spacerLeft() >= 0 && col0 == cols.spacerLeft())
                || (cols.spacerRight() >= 0 && col0 == cols.spacerRight())) {
            return W_SPACER;
        }
        if (col0 >= cols.bridgeStart() && col0 <= cols.bridgeEnd()) {
            int bridgeIdx = col0 - cols.bridgeStart();
            if (bridgeIdx == 0) {
                return W_BRIDGE;
            }
            // 备注
            return W_NARROW;
        }
        if (col0 >= cols.monthStart() && col0 <= cols.monthEnd()) {
            return W_PERIOD;
        }
        if (col0 >= cols.weekStart() && col0 <= cols.weekEnd()) {
            return W_PERIOD;
        }
        return W_SHORT;
    }

    public interface SheetLike {
        void setColumnWidth(int col0, int width);
    }
}
