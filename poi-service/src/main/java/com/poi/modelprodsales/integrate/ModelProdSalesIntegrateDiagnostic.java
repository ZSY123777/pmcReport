package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesExcelUtils;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.util.List;

/**
 * 将集成读到的源数据、解析出的制程周期，以及输出 Sheet 公式写入文件诊断日志。
 */
public final class ModelProdSalesIntegrateDiagnostic {

    private static final int[] FORMULA_ITEM_INDICES = {
            ModelProdSalesLayout.ITEM_SALES_FORECAST,
            ModelProdSalesLayout.ITEM_PMC_REPLY,
            ModelProdSalesLayout.ITEM_DP_PLAN,
            ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL,
            ModelProdSalesLayout.ITEM_MODULE_INPUT,
            ModelProdSalesLayout.ITEM_MODULE_OUTPUT
    };

    private ModelProdSalesIntegrateDiagnostic() {
    }

    public static void logDataset(ModelProdSalesDatasetBuilder.BuildResult dataset,
                                  Sheet yieldSheet, Sheet plantSheet, Sheet salesForecastSheet,
                                  List<Integer> years) {
        if (!ModelProdSalesIntegrateFileLog.isActive() || dataset == null) {
            return;
        }
        ModelProdSalesIntegrateFileLog.section("源数据读取");

        List<ModelProdSalesRecord> records = dataset.getRecords();
        ModelProdSalesIntegrateFileLog.line("数据集",
                "记录套数=" + (records == null ? 0 : records.size())
                        + " 厂区=" + dataset.getPlantIds()
                        + " 投产驱动=" + dataset.isPlantDriven());

        if (records != null) {
            for (int i = 0; i < records.size(); i++) {
                ModelProdSalesRecord r = records.get(i);
                ModelProdSalesIntegrateFileLog.line("四键#" + (i + 1), recordKeys(r));
            }
        }

        logYieldSheet(dataset, yieldSheet, records, years);
        logSalesForecastSheet(dataset, salesForecastSheet, records);
        logPlantSheet(dataset, plantSheet, records, years);
        logResolvedCycles(dataset, yieldSheet, records);
    }

    public static void logOutputSheet(Sheet sheet, String sheetName, List<Integer> years,
                                      boolean formulaMode, List<ModelProdSalesRecord> records) {
        if (!ModelProdSalesIntegrateFileLog.isActive() || sheet == null) {
            return;
        }
        ModelProdSalesIntegrateFileLog.section("输出 Sheet「" + sheetName + "」"
                + (formulaMode ? "（公式版）" : "（数据版）"));

        ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(years);
        int blockCount;
        if (records != null && !records.isEmpty()) {
            blockCount = records.size();
        } else {
            blockCount = ModelProdSalesLayout.SAMPLE_BLOCK_COUNT;
        }

        for (int block = 0; block < blockCount; block++) {
            int blockStart = ModelProdSalesLayout.ROW_DATA_START - 1
                    + block * ModelProdSalesLayout.ROWS_PER_BLOCK;
            ModelProdSalesRecord record = (records != null && block < records.size())
                    ? records.get(block) : null;
            ModelProdSalesIntegrateFileLog.line("数据块#" + (block + 1),
                    record == null ? "(样例)" : recordKeys(record));

            for (int itemIdx : FORMULA_ITEM_INDICES) {
                logItemFormulas(sheet, cols, blockStart, itemIdx, years, formulaMode);
            }
        }
    }

    private static void logYieldSheet(ModelProdSalesDatasetBuilder.BuildResult dataset,
                                      Sheet yieldSheet, List<ModelProdSalesRecord> records,
                                      List<Integer> years) {
        ModelProdSalesYieldCycleLayout layout = dataset.getYieldCycleLayout();
        if (layout == null || yieldSheet == null) {
            ModelProdSalesIntegrateFileLog.line("良率+生产周期", "未定位或跳过");
            return;
        }
        ModelProdSalesIntegrateFileLog.line("良率+生产周期",
                "表头行=" + (layout.getHeaderRow0() + 1)
                        + " 周列数=" + layout.getWeekColByLabel().size()
                        + " 制程列=" + colLabel(layout.processCol())
                        + " 制程周期列=" + colLabel(layout.processCycleCol())
                        + " 制程索引行数=" + dataset.getYieldProcessIndex().entryCount());

        int last = layout.resolveLastDataRow0(yieldSheet);
        for (int r = layout.getDataStartRow0(); r <= last; r++) {
            String keys = readYieldKeys(yieldSheet, layout, r);
            if (keys.isEmpty()) {
                continue;
            }
            String item = ModelProdSalesCellReader.read(yieldSheet, r, layout.itemCol());
            String process = layout.processCol() == null ? ""
                    : ModelProdSalesCellReader.read(yieldSheet, r, layout.processCol());
            String cycle = layout.processCycleCol() == null ? ""
                    : ModelProdSalesCellReader.read(yieldSheet, r, layout.processCycleCol());
            StringBuilder weekVals = new StringBuilder();
            appendWeekSamples(yieldSheet, layout, r, years, weekVals);
            ModelProdSalesIntegrateFileLog.line("良率行R" + (r + 1),
                    keys + " Item=" + item
                            + (process.isEmpty() ? "" : " 制程=" + process)
                            + (cycle.isEmpty() ? "" : " 制程周期=" + cycle)
                            + weekVals);
        }

        if (records != null && layout.processCol() != null) {
            for (int i = 0; i < records.size(); i++) {
                ModelProdSalesRecord rec = records.get(i);
                logProcessMatch(dataset, yieldSheet, rec, i + 1,
                        ModelProdSalesConstants.PROCESS_OPTICAL);
                logProcessMatch(dataset, yieldSheet, rec, i + 1,
                        ModelProdSalesConstants.PROCESS_MODULE);
            }
        }
    }

    private static void logProcessMatch(ModelProdSalesDatasetBuilder.BuildResult dataset,
                                        Sheet yieldSheet, ModelProdSalesRecord rec, int idx,
                                        String process) {
        ModelProdSalesYieldCycleLayout layout = dataset.getYieldCycleLayout();
        Integer row0 = dataset.getYieldProcessIndex().rowFor(rec, process);
        if (row0 == null) {
            ModelProdSalesIntegrateFileLog.line("制程匹配#" + idx,
                    recordKeys(rec) + " " + process + " → 无行");
            return;
        }
        String cycleText = layout.processCycleCol() == null ? "?"
                : ModelProdSalesCellReader.read(yieldSheet, row0, layout.processCycleCol());
        ModelProdSalesIntegrateFileLog.line("制程匹配#" + idx,
                recordKeys(rec) + " " + process + " → R" + (row0 + 1)
                        + " 表内制程周期=" + cycleText
                        + " 解析周期="
                        + ModelProdSalesYieldCycleLinker.resolveProcessCycleWeeks(
                        layout, process, rec, yieldSheet, dataset.getYieldProcessIndex()));
    }

    private static void logSalesForecastSheet(ModelProdSalesDatasetBuilder.BuildResult dataset,
                                              Sheet salesForecastSheet,
                                              List<ModelProdSalesRecord> records) {
        ModelProdSalesSheetLayout layout = dataset.salesForecastLayout();
        if (layout == null) {
            ModelProdSalesIntegrateFileLog.line("销售预测", "未定位或跳过");
            return;
        }
        Integer bizCol = layout.optionalCol(ModelProdSalesConstants.COL_BIZ_CATEGORY);
        String bizNote = bizCol == null
                ? "未找到「业务分类」列（PMC回复出货将无法按计划回复筛选）"
                : "业务分类列=" + colLabel(bizCol);
        ModelProdSalesIntegrateFileLog.line("销售预测",
                "表头行=" + (layout.getHeaderRow0() + 1)
                        + " 月列数=" + layout.getMonthColByLabel().size()
                        + " " + bizNote);
        if (records == null || records.isEmpty() || salesForecastSheet == null || bizCol == null) {
            return;
        }
        for (int i = 0; i < Math.min(records.size(), 3); i++) {
            ModelProdSalesRecord rec = records.get(i);
            ModelProdSalesIntegrateFileLog.line("销售预测匹配#" + (i + 1),
                    recordKeys(rec)
                            + " 销售预测行=" + formatSalesForecastRows(salesForecastSheet, dataset, rec, false)
                            + " PMC(计划回复)行=" + formatSalesForecastRows(salesForecastSheet, dataset, rec, true));
        }
    }

    private static String formatSalesForecastRows(Sheet sheet,
                                                  ModelProdSalesDatasetBuilder.BuildResult dataset,
                                                  ModelProdSalesRecord rec, boolean pmc) {
        ModelProdSalesSheetLayout layout = dataset.salesForecastLayout();
        if (layout == null || sheet == null) {
            return "无";
        }
        List<Integer> rows = pmc
                ? ModelProdSalesSalesForecastLinker.resolvePmcMatchRows(
                sheet, layout, rec, dataset.getSalesForecastIndex())
                : ModelProdSalesSalesForecastLinker.resolveSalesForecastMatchRows(
                sheet, layout, rec, dataset.getSalesForecastIndex());
        if (rows.isEmpty()) {
            return "无";
        }
        StringBuilder sb = new StringBuilder();
        for (int j = 0; j < rows.size(); j++) {
            if (j > 0) {
                sb.append(',');
            }
            sb.append('R').append(rows.get(j) + 1);
        }
        return sb.toString();
    }

    private static void logPlantSheet(ModelProdSalesDatasetBuilder.BuildResult dataset,
                                      Sheet plantSheet, List<ModelProdSalesRecord> records,
                                      List<Integer> years) {
        ModelProdSalesPlantMasterLayout layout = dataset.getPlantMasterLayout();
        if (layout == null || plantSheet == null) {
            ModelProdSalesIntegrateFileLog.line("投产厂区", "未定位或跳过");
            return;
        }
        ModelProdSalesIntegrateFileLog.line("投产厂区",
                "表头行=" + (layout.getHeaderRow0() + 1)
                        + " 月列数=" + layout.getMonthColByLabel().size());

        if (records == null) {
            return;
        }
        for (int i = 0; i < records.size(); i++) {
            ModelProdSalesRecord rec = records.get(i);
            Integer row0 = dataset.getPlantMasterIndex().rowFor(rec);
            if (row0 == null) {
                ModelProdSalesIntegrateFileLog.line("投产厂区#" + (i + 1),
                        recordKeys(rec) + " → 无匹配行");
                continue;
            }
            StringBuilder sb = new StringBuilder();
            sb.append(recordKeys(rec)).append(" → R").append(row0 + 1);
            appendPlantWeekSamples(plantSheet, layout, row0, years, sb);
            ModelProdSalesIntegrateFileLog.line("投产厂区#" + (i + 1), sb.toString());
        }
    }

    private static void logResolvedCycles(ModelProdSalesDatasetBuilder.BuildResult dataset,
                                          Sheet yieldSheet, List<ModelProdSalesRecord> records) {
        if (records == null || dataset.getYieldCycleLayout() == null || yieldSheet == null) {
            return;
        }
        ModelProdSalesYieldCycleLayout layout = dataset.getYieldCycleLayout();
        ModelProdSalesIntegrateFileLog.section("制程周期解析（模块投入/产出用）");
        for (int i = 0; i < records.size(); i++) {
            ModelProdSalesRecord rec = records.get(i);
            int optical = ModelProdSalesYieldCycleLinker.resolveProcessCycleWeeks(
                    layout, ModelProdSalesConstants.PROCESS_OPTICAL,
                    rec, yieldSheet, dataset.getYieldProcessIndex());
            int module = ModelProdSalesYieldCycleLinker.resolveProcessCycleWeeks(
                    layout, ModelProdSalesConstants.PROCESS_MODULE,
                    rec, yieldSheet, dataset.getYieldProcessIndex());
            ModelProdSalesIntegrateFileLog.line("周期#" + (i + 1),
                    recordKeys(rec) + " 光学=" + optical + " 周 Module=" + module + " 周");
        }
    }

    private static void logItemFormulas(Sheet sheet, ModelProdSalesColumnMap cols,
                                        int blockStartRow0, int itemIdx,
                                        List<Integer> years, boolean formulaMode) {
        String itemLabel = ModelProdSalesLayout.ITEM_LABELS[itemIdx];
        int excelRow = blockStartRow0 + itemIdx + 1;

        for (int yearIdx = 0; yearIdx < years.size(); yearIdx++) {
            int year = years.get(yearIdx);
            for (int month = 1; month <= ModelProdSalesLayout.MONTHS_PER_YEAR; month++) {
                int monthCol = cols.monthCol(yearIdx, month);
                String monthHeader = ModelProdSalesLayout.monthHeaderText(year, month);
                logCell(sheet, itemLabel, monthHeader, "月", excelRow, monthCol, formulaMode);

                int weekFirst = cols.weekCol(yearIdx, month, 0);
                int weekLast = cols.weekColEnd(yearIdx, month);
                for (int wc = weekFirst; wc <= weekLast; wc++) {
                    int w = wc - weekFirst;
                    String weekHeader = ModelProdSalesLayout.weekHeaderText(year, month, w);
                    logCell(sheet, itemLabel, monthHeader + " " + weekHeader, "周",
                            excelRow, wc, formulaMode);
                }
            }
        }
    }

    private static void logCell(Sheet sheet, String itemLabel, String period, String kind,
                                int excelRow, int col0, boolean formulaMode) {
        Row row = sheet.getRow(excelRow - 1);
        if (row == null) {
            return;
        }
        Cell cell = row.getCell(col0);
        if (cell == null) {
            return;
        }
        String addr = ModelProdSalesExcelUtils.cellRef(col0, excelRow);
        String value = describeCell(cell, formulaMode);
        if ("(空)".equals(value)) {
            return;
        }
        ModelProdSalesIntegrateFileLog.line("公式",
                addr + " [" + itemLabel + " " + period + " " + kind + "] " + value);
    }

    private static String describeCell(Cell cell, boolean formulaMode) {
        if (cell.getCellType() == CellType.FORMULA) {
            return "=" + compactFormula(cell.getCellFormula());
        }
        if (cell.getCellType() == CellType.NUMERIC) {
            return String.valueOf(cell.getNumericCellValue());
        }
        if (cell.getCellType() == CellType.STRING) {
            String s = cell.getStringCellValue();
            return s == null || s.isEmpty() ? "(空)" : "\"" + s + "\"";
        }
        if (cell.getCellType() == CellType.BLANK) {
            return "(空)";
        }
        return cell.toString();
    }

    private static String compactFormula(String formula) {
        if (formula == null) {
            return "";
        }
        return formula.replace('\n', ' ').replace('\r', ' ').replaceAll(" +", " ").trim();
    }

    private static String recordKeys(ModelProdSalesRecord r) {
        String plant = r.hasPlantRatio() ? " 厂区=" + r.getRatio() : "";
        return "大机种=" + r.getMajorModel()
                + " 机种=" + r.getModelDpMrp()
                + " 客户=" + r.getCustomer()
                + " 配置=" + r.getConfig()
                + plant;
    }

    private static String readYieldKeys(Sheet sheet, ModelProdSalesYieldCycleLayout layout, int row0) {
        String major = ModelProdSalesCellReader.read(sheet, row0,
                layout.keyCol(ModelProdSalesSheetLayout.KEY_MAJOR_MODEL));
        String model = ModelProdSalesCellReader.read(sheet, row0,
                layout.keyCol(ModelProdSalesSheetLayout.KEY_MODEL_DP_MRP));
        String customer = ModelProdSalesCellReader.read(sheet, row0,
                layout.keyCol(ModelProdSalesSheetLayout.KEY_CUSTOMER));
        String config = ModelProdSalesCellReader.read(sheet, row0,
                layout.keyCol(ModelProdSalesSheetLayout.KEY_CONFIG));
        if (major.isEmpty() && model.isEmpty() && customer.isEmpty() && config.isEmpty()) {
            return "";
        }
        return major + "|" + model + "|" + customer + "|" + config;
    }

    private static void appendWeekSamples(Sheet sheet, ModelProdSalesYieldCycleLayout layout,
                                          int row0, List<Integer> years, StringBuilder sb) {
        int yearIdx = 0;
        if (years.isEmpty()) {
            return;
        }
        int year = years.get(yearIdx);
        int[] sampleMonths = {3, 4, 5, 7};
        sb.append(" 周样本:");
        for (int month : sampleMonths) {
            for (int w = 0; w < ModelProdSalesLayout.WEEKS_PER_MONTH; w++) {
                String label = ModelProdSalesLayout.weekHeaderText(year, month, w);
                Integer col = layout.weekCol(label);
                if (col == null) {
                    continue;
                }
                String v = ModelProdSalesCellReader.read(sheet, row0, col);
                if (!v.isEmpty() && !"-".equals(v)) {
                    sb.append(' ').append(label).append('=').append(v);
                }
            }
        }
    }

    private static void appendPlantWeekSamples(Sheet sheet, ModelProdSalesPlantMasterLayout layout,
                                               int row0, List<Integer> years, StringBuilder sb) {
        if (years.isEmpty()) {
            return;
        }
        int year = years.get(0);
        int[] sampleMonths = {3, 4, 5, 7};
        sb.append(" 周样本:");
        for (int month : sampleMonths) {
            for (int w = 0; w < ModelProdSalesLayout.WEEKS_PER_MONTH; w++) {
                String label = ModelProdSalesLayout.weekHeaderText(year, month, w);
                Integer col = layout.weekCol(label);
                if (col == null) {
                    continue;
                }
                String v = ModelProdSalesCellReader.read(sheet, row0, col);
                if (!v.isEmpty() && !"-".equals(v)) {
                    sb.append(' ').append(label).append('=').append(v);
                }
            }
        }
    }

    private static String colLabel(Integer col) {
        return col == null ? "无" : ModelProdSalesExcelUtils.colLetterFromIndex(col);
    }
}
