package com.poi.modelprodsales.rollup;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import com.poi.modelprodsales.integrate.ModelProdSalesSummaryModuleRollupSupport;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;

import java.time.YearMonth;

/**
 * 最终汇总·分厂/汇总收尾（与生成产销 / 生成下月口径一致，实现独立，不改那两条路径的方法）。
 * <p>表头行冻结，上方行隐藏（通常 1–39 隐藏、40 冻结）。
 * 瓶颈条件格式浅红已停用（2026-12-04），不再写入。
 */
final class ModelProdSalesRollupPlantFinishSupport {

    private ModelProdSalesRollupPlantFinishSupport() {
    }

    /** @param period 保留参数，与调用方一致；冻结不依赖目标月 */
    static void applyFreeze(Workbook wb, YearMonth period) {
        if (wb == null) {
            return;
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null) {
                continue;
            }
            String name = sheet.getSheetName();
            if (ModelProdSalesConstants.isSummarySheetName(name)
                    || ModelProdSalesSummaryModuleRollupSupport.countsAsPlantResultSheet(sheet)) {
                applyPlantHeaderFreezeForRollup(sheet);
            }
        }
    }

    /**
     * 分厂/汇总：上部 Total 收起。空行和两行表头保持可见。不冻左侧列。
     * 与 {@code ModelProdSalesSheetBuilder.applyPlantHeaderFreeze} 行为一致，代码独立。
     */
    static void applyPlantHeaderFreezeForRollup(Sheet sheet) {
        if (!(sheet instanceof XSSFSheet)) {
            return;
        }
        XSSFSheet xssf = (XSSFSheet) sheet;
        int headerExcel = ModelProdSalesLayout.rowHeader();
        int header0 = headerExcel - 1;
        int hideUntil0 = header0 - 3;
        for (int r = 0; r <= hideUntil0; r++) {
            XSSFRow row = xssf.getRow(r);
            if (row == null) {
                row = xssf.createRow(r);
            }
            row.setZeroHeight(true);
        }
        for (int r = Math.max(0, header0 - 2); r <= header0; r++) {
            XSSFRow row = xssf.getRow(r);
            if (row == null) {
                row = xssf.createRow(r);
            }
            row.setZeroHeight(false);
        }
        xssf.createFreezePane(0, headerExcel);
    }
}
