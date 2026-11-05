package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;

/**
 * 「项目」/ 产销数据填写模板视图：隐藏 Excel 1～12 行；冻结至第 14 行（表头在 13～14）。
 * 适用于第二步填写模板、第三步月集成、第四步生成、第六步终表等凡含该结构的 Sheet。
 */
public final class ModelProdSalesProjectSheetViewSupport {

    private ModelProdSalesProjectSheetViewSupport() {
    }

    public static void applyHideAndFreeze(Workbook wb) {
        if (wb == null) {
            return;
        }
        Sheet project = ModelProdSalesConstants.findProjectSummarySheet(wb);
        if (project != null) {
            applyHideAndFreeze(project);
            return;
        }
        // 填写模板 / 月集成尚未改名为「项目」
        Sheet prod = wb.getSheet(ModelProdSalesConstants.SHEET_PROD_SALES_DATA);
        if (prod != null) {
            applyHideAndFreeze(prod);
        }
    }

    /** 对单张填写模板结构 Sheet 隐藏 1～12 行并冻结表头。 */
    public static void applyHideAndFreeze(Sheet sheet) {
        if (!(sheet instanceof XSSFSheet)) {
            return;
        }
        XSSFSheet xssf = (XSSFSheet) sheet;
        // 隐藏 Excel 第 1～12 行（0-based 0～11）
        for (int r = 0; r < 12; r++) {
            XSSFRow row = xssf.getRow(r);
            if (row == null) {
                row = xssf.createRow(r);
            }
            row.setZeroHeight(true);
        }
        // 确保表头行可见
        for (int r = 12; r <= 13; r++) {
            Row row = xssf.getRow(r);
            if (row instanceof XSSFRow) {
                ((XSSFRow) row).setZeroHeight(false);
            }
        }
        int freezeCol = Math.max(1, ModelProdSalesHeaderCatalog.fillFixedCount());
        // 冻结上方 14 行（含第 13～14 表头）；1～12 已隐藏，滚动时表头仍钉住
        xssf.createFreezePane(freezeCol, ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW);
    }
}
