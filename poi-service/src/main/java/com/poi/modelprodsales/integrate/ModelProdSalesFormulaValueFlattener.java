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
 * 数据版：先按公式版口径求值，再把「产销xxxx / 产销汇总」上的公式固化为数值（或 "-"）。
 * <p>只对项目汇总 / 产销xxxx / 产销汇总求值，跳过公共坑位等无关 Sheet，避免整簿 evaluateAll。</p>
 */
public final class ModelProdSalesFormulaValueFlattener {

    private ModelProdSalesFormulaValueFlattener() {
    }

    /**
     * 固化「产销xxxx」与「产销汇总」上的公式为数值。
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
            String name = sheet.getSheetName();
            if (!ModelProdSalesConstants.isPlantOutputSheetName(name)
                    && !ModelProdSalesConstants.isSummarySheetName(name)
                    && !ModelProdSalesConstants.isGroupSummarySheetName(name)) {
                continue;
            }
            total += flattenSheetFromCache(sheet, log);
        }
        if (log != null) {
            log.stat("data_mode_flattened_total", total);
            if (ModelProdSalesConstants.findSummarySheet(wb) != null) {
                log.info("数据版「汇总」已固化为数值（不再保留 SUM 公式）");
            }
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
        Sheet project = wb.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
        if (project != null) {
            ordered.add(project);
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (ModelProdSalesConstants.isPlantOutputSheetName(sheet.getSheetName())) {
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
                try {
                    evaluator.evaluateFormulaCell(cell);
                    count++;
                } catch (RuntimeException ignored) {
                    // 单格失败不影响整表；flatten 时再回退 "-"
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
                    + (failed > 0 ? "，失败回退 \"-\" " + failed + " 格" : ""));
            log.stat("data_mode_flattened_" + sheet.getSheetName(), flattened);
        }
        return flattened;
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
            cell.setCellValue(s == null || s.isEmpty() ? "-" : s);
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

    private static void writeDashValue(Cell cell) {
        if (cell.getCellType() == CellType.FORMULA) {
            cell.removeFormula();
        }
        cell.setCellValue("-");
    }
}
