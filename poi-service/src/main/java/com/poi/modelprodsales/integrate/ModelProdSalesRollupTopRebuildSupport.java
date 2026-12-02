package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesMacroSupport;
import com.poi.modelprodsales.ModelProdSalesProdSalesDataSupport;
import com.poi.modelprodsales.ModelProdSalesWorkbookFinish;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.YearMonth;
import java.util.List;

/**
 * 单独功能：按当前配置重写分厂/汇总上部 Total，删除并重建「集团汇总」。
 * 不删套、不对齐表头、不跑拆分。5001 不动。
 */
public final class ModelProdSalesRollupTopRebuildSupport {

    private ModelProdSalesRollupTopRebuildSupport() {
    }

    /**
     * @param keepMacro true 时尽量保留/补宏（xlsm）；源是 xlsx 则仍出无宏包
     */
    public static byte[] rebuild(byte[] source, YearMonth period, boolean keepMacro) throws Exception {
        if (source == null || source.length == 0) {
            throw new IllegalArgumentException("终表内容为空");
        }
        YearMonth anchor = period != null ? period : ModelProdSalesLayout.periodAnchor();
        if (anchor == null) {
            anchor = YearMonth.now();
        }
        YearMonth previous = ModelProdSalesLayout.periodAnchor();
        ModelProdSalesLayout.setPeriodAnchor(anchor);
        XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(source));
        try {
            int groupIdx = wb.getSheetIndex(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
            if (groupIdx >= 0) {
                wb.removeSheetAt(groupIdx);
            }

            List<Integer> years = ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(anchor);
            ModelProdSalesColumnMap cols = new ModelProdSalesColumnMap(years, anchor);
            ModelProdSalesStyles styles = new ModelProdSalesStyles(wb);
            int dataStart0 = ModelProdSalesLayout.rowDataStart() - 1;

            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                Sheet sheet = wb.getSheetAt(i);
                if (sheet == null) {
                    continue;
                }
                String name = sheet.getSheetName();
                if (ModelProdSalesConstants.isPublicTailSheet(name)
                        || ModelProdSalesConstants.isPublicSheetSlot(name)) {
                    continue;
                }
                if (!ModelProdSalesSummaryModuleRollupSupport.countsAsPlantResultSheet(sheet)
                        && !ModelProdSalesConstants.isSummarySheetName(name)) {
                    continue;
                }
                int lastData0 = dataStart0 - 1;
                List<ModelProdSalesSummaryModuleRollupSupport.SuiteBlock> blocks =
                        ModelProdSalesSummaryModuleRollupSupport.listSuiteBlocks(sheet);
                if (!blocks.isEmpty()) {
                    ModelProdSalesSummaryModuleRollupSupport.SuiteBlock last = blocks.get(blocks.size() - 1);
                    lastData0 = last.row0 + ModelProdSalesLayout.ROWS_PER_BLOCK - 1;
                    if (lastData0 > sheet.getLastRowNum()) {
                        lastData0 = sheet.getLastRowNum();
                    }
                    // 数据套若压在标准 Total 区上，跳过该表，避免盖住套数据
                    if (blocks.get(0).row0 < dataStart0) {
                        continue;
                    }
                }
                ModelProdSalesSheetTopTotalSupport.writeTopTotal(sheet, cols, styles, lastData0, name);
            }

            ModelProdSalesGroupSummarySupport.buildFromSummary(wb, null);
            ModelProdSalesProjectInfoLinkSupport.applyWorkbook(wb, anchor);
            ModelProdSalesSheetBalanceSupport.applyWorkbook(wb);

            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            ModelProdSalesWorkbookFinish.writeValues(wb, bos);
            byte[] out = bos.toByteArray();
            if (keepMacro) {
                out = ModelProdSalesMacroSupport.ensureProject(out);
            } else {
                out = ModelProdSalesMacroSupport.stripProject(out);
            }
            return out;
        } finally {
            wb.close();
            if (previous != null) {
                ModelProdSalesLayout.setPeriodAnchor(previous);
            } else {
                ModelProdSalesLayout.clearPeriodAnchor();
            }
        }
    }
}
