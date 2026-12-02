package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

import java.util.ArrayList;
import java.util.List;

/**
 * 数据版：先按公式版口径求值，再只把厂别表（产销xxxx）上的公式固化为数值。
 * 无值 / 文本「-」写成 0，由千分格式显示「-」。
 * 「汇总」「集团汇总」保留活公式（SUM 厂别表、差异行减法），求值结果留在缓存里。
 * <p>只对项目 / 产销xxxx / 汇总 / 集团汇总求值，跳过公共坑位等无关 Sheet，避免整簿 evaluateAll。</p>
 */
public final class ModelProdSalesFormulaValueFlattener {

    private ModelProdSalesFormulaValueFlattener() {
    }

    /**
     * 固化厂别表上的公式为数值。「汇总」「集团汇总」不固化。
     */
    public static int flattenOutputSheets(Workbook wb, ModelProdSalesIntegrateLog log) {
        if (wb == null) {
            return 0;
        }
        FormulaEvaluator evaluator = wb.getCreationHelper().createFormulaEvaluator();
        long t0 = System.currentTimeMillis();
        try {
            evaluateRelevantSheets(wb, evaluator, log);
        } catch (RuntimeException ex) {
            if (log != null) {
                log.info("公式相关表计算告警：" + ex.getMessage());
            }
        }
        if (log != null) {
            log.stat("data_mode_evaluate_all_ms", System.currentTimeMillis() - t0);
        }
        int total = 0;
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (!ModelProdSalesSummaryModuleRollupSupport.countsAsPlantResultSheet(sheet)) {
                continue;
            }
            total += flattenSheetFromCache(sheet, log);
        }
        if (log != null) {
            log.stat("data_mode_flattened_total", total);
            log.info("数据版厂别表已固化为数值；「汇总」「集团汇总」保留公式");
        }
        return total;
    }

    /**
     * 按依赖顺序求值：项目汇总 → 产销xxxx → 产销汇总；跳过 PCS 等公共表。
     * <p>供数据版固化、以及生成后「瓶颈投产-物料 ≤ 投产计划-DP」校验共用。</p>
     */
    public static void evaluateRelevantSheets(Workbook wb, FormulaEvaluator evaluator,
                                              ModelProdSalesIntegrateLog log) {
        List<Sheet> ordered = new ArrayList<Sheet>();
        Sheet project = ModelProdSalesConstants.findProjectSummarySheet(wb);
        if (project != null) {
            ordered.add(project);
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (ModelProdSalesSummaryModuleRollupSupport.countsAsPlantResultSheet(sheet)) {
                ordered.add(sheet);
            }
        }
        Sheet summary = ModelProdSalesConstants.findSummarySheet(wb);
        if (summary != null) {
            ordered.add(summary);
        }
        Sheet group = wb.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
        if (group != null) {
            ordered.add(group);
        }
        int formulaCells = 0;
        for (Sheet sheet : ordered) {
            formulaCells += evaluateSheetFormulas(sheet, evaluator);
        }
        if (log != null) {
            log.info("数据版仅求值相关 Sheet " + ordered.size() + " 张，公式格约 " + formulaCells);
            log.stat("data_mode_evaluate_sheet_count", ordered.size());
            log.stat("data_mode_evaluate_formula_cells", formulaCells);
        }
    }

    private static int evaluateSheetFormulas(Sheet sheet, FormulaEvaluator evaluator) {
        int count = 0;
        for (Row row : sheet) {
            if (row == null) {
                continue;
            }
            for (Cell cell : row) {
                if (cell == null || cell.getCellType() != CellType.FORMULA) {
                    continue;
                }
                // LET 的数值缓存在写公式时已经记下。POI 再求值会失败并把缓存盖成 0。
                if (ModelProdSalesPlantBottleneckDpValidateSupport.isUnevaluableLetFormula(cell)) {
                    continue;
                }
                try {
                    evaluator.evaluateFormulaCell(cell);
                    count++;
                } catch (RuntimeException ignored) {
                    // 单格失败不影响整表；flatten 时再回退数值 0
                }
            }
        }
        return count;
    }

    /**
     * 仅固化「产销xxxx」Sheet 上的公式；「项目汇总」「产销汇总」保持原样。
     * @deprecated 请用 {@link #flattenOutputSheets}
     */
    public static int flattenPlantSheets(Workbook wb, ModelProdSalesIntegrateLog log) {
        return flattenOutputSheets(wb, log);
    }

    /** 固化指定 Sheet。若已对相关表求值，请改用 {@link #flattenOutputSheets}。 */
    public static int flattenNamedSheet(Workbook wb, String sheetName, ModelProdSalesIntegrateLog log) {
        if (wb == null || sheetName == null) {
            return 0;
        }
        Sheet sheet = wb.getSheet(sheetName);
        if (sheet == null) {
            return 0;
        }
        FormulaEvaluator evaluator = wb.getCreationHelper().createFormulaEvaluator();
        try {
            evaluateRelevantSheets(wb, evaluator, log);
        } catch (RuntimeException ex) {
            if (log != null) {
                log.info("公式相关表计算告警（" + sheetName + "）：" + ex.getMessage());
            }
        }
        return flattenSheetFromCache(sheet, log);
    }

    private static int flattenSheetFromCache(Sheet sheet, ModelProdSalesIntegrateLog log) {
        int flattened = 0;
        int failed = 0;
        for (Row row : sheet) {
            if (row == null) {
                continue;
            }
            for (Cell cell : row) {
                if (cell == null || cell.getCellType() != CellType.FORMULA) {
                    continue;
                }
                // 两行差异的周、月都保持减法公式。数值版也不收成数字。
                if (isDiffRow(sheet, cell.getRowIndex())
                        || keepMonthOrTotalFormula(sheet, cell.getColumnIndex())
                        || keepProjectInfoFormula(sheet, cell.getColumnIndex())) {
                    continue;
                }
                try {
                    flattenOneFromCache(cell);
                    flattened++;
                } catch (RuntimeException ex) {
                    try {
                        writeDashValue(cell);
                    } catch (RuntimeException ignored) {
                        // keep formula if even dash write fails
                    }
                    failed++;
                }
            }
        }
        if (log != null) {
            log.info("数据版固化「" + sheet.getSheetName() + "」：成功 " + flattened + " 格"
                    + (failed > 0 ? "，失败回退 0 " + failed + " 格" : ""));
            log.stat("data_mode_flattened_" + sheet.getSheetName(), flattened);
        }
        return flattened;
    }

    /** 这一行是「投产-光学差异」或「投产-模块差异」。整行公式都不固化。 */
    private static boolean isDiffRow(Sheet sheet, int row0) {
        int col = ModelProdSalesLayout.colItem();
        String cat = ModelProdSalesCellReader.read(sheet, row0, col);
        return ModelProdSalesLayout.isSuiteDiffLabel(cat);
    }

    /** 项目信息列保持指向项目表的公式，不收成文字。 */
    private static boolean keepProjectInfoFormula(Sheet sheet, int col0) {
        int header0 = ModelProdSalesLayout.rowHeader() - 1;
        String name = ModelProdSalesCellReader.read(sheet, header0, col0);
        if (name == null || name.trim().isEmpty()) {
            return false;
        }
        return ModelProdSalesProjectInfoLinkSupport.isProjectInfoHeader(name.trim());
    }

    /** 月格、Total 保留 SUM，含锚点之前的月和顶部合计行。 */
    private static boolean keepMonthOrTotalFormula(Sheet sheet, int col0) {
        int header0 = ModelProdSalesLayout.rowHeader() - 1;
        Row header = sheet.getRow(header0);
        if (header == null) {
            return false;
        }
        Cell h = header.getCell(col0);
        if (h == null) {
            return false;
        }
        String text;
        if (h.getCellType() == CellType.STRING) {
            text = h.getStringCellValue();
        } else if (h.getCellType() == CellType.NUMERIC) {
            // 偶发被 Excel 认成日期时仍按月列保留
            text = null;
        } else {
            return false;
        }
        if (text != null) {
            text = text.trim();
            if ("Total".equalsIgnoreCase(text) || text.matches("\\d{4}-\\d{2}")
                    || text.matches("[A-Za-z]{3}-\\d{2}")) {
                return true;
            }
        }
        // 结构兜底：落在标准月区 / Total 桥接列
        try {
            java.util.List<Integer> years = new java.util.ArrayList<Integer>();
            for (int c = 0; c < header.getLastCellNum(); c++) {
                Cell hc = header.getCell(c);
                if (hc == null || hc.getCellType() != CellType.STRING) {
                    continue;
                }
                String t = hc.getStringCellValue();
                if (t != null && t.matches("\\d{4}-\\d{2}")) {
                    int y = Integer.parseInt(t.substring(0, 4));
                    if (!years.contains(Integer.valueOf(y))) {
                        years.add(Integer.valueOf(y));
                    }
                }
            }
            if (!years.isEmpty()) {
                ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(years);
                return cols.isMonthCol(col0) || col0 == cols.bridgeTotalCol();
            }
        } catch (RuntimeException ignored) {
            // fall through
        }
        return false;
    }

    /** 依赖求值写入的缓存结果，就地去掉公式。 */
    private static void flattenOneFromCache(Cell cell) {
        CellType cached = cell.getCachedFormulaResultType();
        if (cached == CellType.NUMERIC) {
            double v = cell.getNumericCellValue();
            cell.removeFormula();
            cell.setCellValue(v);
            return;
        }
        if (cached == CellType.STRING) {
            String s = cell.getStringCellValue();
            cell.removeFormula();
            if (s == null || s.trim().isEmpty() || "-".equals(s.trim())) {
                cell.setCellValue(0);
            } else {
                cell.setCellValue(s);
            }
            return;
        }
        if (cached == CellType.BOOLEAN) {
            boolean v = cell.getBooleanCellValue();
            cell.removeFormula();
            cell.setCellValue(v);
            return;
        }
        writeDashValue(cell);
    }

    /** 求值失败或非数值：写成 0，千分格式显示「-」。 */
    private static void writeDashValue(Cell cell) {
        if (cell.getCellType() == CellType.FORMULA) {
            cell.removeFormula();
        }
        cell.setCellValue(0);
    }
}
