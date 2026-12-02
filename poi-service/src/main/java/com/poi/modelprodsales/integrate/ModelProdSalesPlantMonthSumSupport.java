package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesExcelUtils;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 厂别表收尾：月格一律 {@code SUM(四周)}，Total 一律 {@code SUM(本行各月)}。
 * 禁止任何路径留下月/Total 常数。不碰 5001 等公共透传 Sheet。
 */
public final class ModelProdSalesPlantMonthSumSupport {

    private ModelProdSalesPlantMonthSumSupport() {
    }

    public static int rewriteAllPlantSheets(Workbook wb, ModelProdSalesIntegrateLog log) {
        return rewritePlantSheets(wb, log, false);
    }

    /** 只给锚点月之前还空着的月格补 SUM(四周)。不改已有公式，也不动周格。 */
    public static int fillBlankHistoryMonths(Workbook wb) {
        return rewritePlantSheets(wb, null, true);
    }

    private static int rewritePlantSheets(Workbook wb, ModelProdSalesIntegrateLog log, boolean historyOnly) {
        if (wb == null) {
            return 0;
        }
        int total = 0;
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null) {
                continue;
            }
            // 5001 / PCS 等公共坑位原样保留；配置外的旧厂别页同样改月/Total
            if (!ModelProdSalesSummaryModuleRollupSupport.countsAsPlantResultSheet(sheet)) {
                continue;
            }
            total += rewriteOnePlantSheet(sheet, historyOnly);
        }
        if (log != null) {
            log.info("厂别月/Total 已强制 SUM（四周/各月），改写格数 " + total + "（未改 5001）");
            log.stat("plant_month_sum_rewritten", total);
        }
        return total;
    }

    static int rewriteOnePlantSheet(Sheet sheet) {
        return rewriteOnePlantSheet(sheet, false);
    }

    private static int rewriteOnePlantSheet(Sheet sheet, boolean historyOnly) {
        if (sheet == null) {
            return 0;
        }
        ModelProdSalesColumnMap cols = columnMapFromHeader(sheet);
        if (cols == null || cols.monthCount() <= 0 || cols.weekCount() <= 0) {
            return 0;
        }
        java.util.List<ModelProdSalesSummaryModuleRollupSupport.SuiteBlock> blocks =
                ModelProdSalesSummaryModuleRollupSupport.listSuiteBlocks(sheet);
        if (blocks == null || blocks.isEmpty()) {
            return 0;
        }
        String monthFirst = ModelProdSalesExcelUtils.colLetterFromIndex(cols.monthStart());
        String monthLast = ModelProdSalesExcelUtils.colLetterFromIndex(cols.monthEnd());
        int rewritten = 0;
        for (ModelProdSalesSummaryModuleRollupSupport.SuiteBlock block : blocks) {
            if (block == null) {
                continue;
            }
            int blockStart = block.row0;
            for (int itemIdx = 0; itemIdx < ModelProdSalesLayout.ROWS_PER_BLOCK; itemIdx++) {
                int row0 = blockStart + itemIdx;
                String cat = ModelProdSalesCellReader.read(sheet, row0, ModelProdSalesLayout.colItem());
                if (ModelProdSalesLayout.isSuiteDiffItem(itemIdx)
                        || ModelProdSalesLayout.isSuiteDiffLabel(cat)) {
                    continue;
                }
                Row row = sheet.getRow(row0);
                if (row == null) {
                    row = sheet.createRow(row0);
                }
                int excelRow = row0 + 1;
                List<Integer> years = cols.getYears();
                for (int yi = 0; yi < years.size(); yi++) {
                    for (int month = 1; month <= ModelProdSalesLayout.MONTHS_PER_YEAR; month++) {
                        int monthCol = cols.monthCol(yi, month);
                        int weekFirst = cols.weekCol(yi, month, 0);
                        int weekLast = cols.weekColEnd(yi, month);
                        if (monthBeforeAnchor(years.get(yi), month)) {
                            rewritten += writeGapMonthSum(row, monthCol, weekFirst, weekLast, excelRow, true);
                            continue;
                        }
                        if (historyOnly) {
                            rewritten += writeGapMonthSum(row, monthCol, weekFirst, weekLast, excelRow, false);
                            continue;
                        }
                        Cell monthCell = row.getCell(monthCol);
                        if (monthCell == null) {
                            monthCell = row.createCell(monthCol);
                        }
                        CellStyle keep = monthCell.getCellStyle();
                        if (itemIdx == ModelProdSalesLayout.ITEM_PMC_REPLY) {
                            ModelProdSalesPmcPlantCells.openMonth(monthCell, keep);
                            for (int wc = weekFirst; wc <= weekLast; wc++) {
                                Cell weekCell = row.getCell(wc);
                                if (weekCell == null) {
                                    weekCell = row.createCell(wc);
                                }
                                ModelProdSalesPmcPlantCells.lockWeek(weekCell, keep);
                            }
                        } else {
                            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                                    monthCell,
                                    ModelProdSalesExcelFormula.sumMonthWeeks(weekFirst, weekLast, excelRow));
                            if (keep != null) {
                                monthCell.setCellStyle(keep);
                            }
                        }
                        rewritten++;
                    }
                }
                Cell total = row.getCell(cols.bridgeTotalCol());
                if (historyOnly && keepExistingFormulaOrNumber(total)) {
                    continue;
                }
                if (total == null) {
                    total = row.createCell(cols.bridgeTotalCol());
                }
                CellStyle totalStyle = total.getCellStyle();
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                        total,
                        ModelProdSalesExcelFormula.sumMonthRangeCoerced(monthFirst, monthLast, excelRow));
                if (totalStyle != null) {
                    total.setCellStyle(totalStyle);
                }
                rewritten++;
            }
        }
        return rewritten;
    }

    private static ModelProdSalesColumnMap columnMapFromHeader(Sheet sheet) {
        int header0 = ModelProdSalesLayout.rowHeader() - 1;
        Row header = sheet.getRow(header0);
        if (header == null) {
            return null;
        }
        List<Integer> years = new ArrayList<Integer>();
        short last = header.getLastCellNum();
        for (int c = 0; c < last; c++) {
            Cell hc = header.getCell(c);
            if (hc == null || hc.getCellType() != CellType.STRING) {
                continue;
            }
            String t = hc.getStringCellValue();
            if (t == null) {
                continue;
            }
            t = t.trim();
            if (t.matches("\\d{4}-\\d{2}")) {
                int y = Integer.parseInt(t.substring(0, 4));
                if (!years.contains(Integer.valueOf(y))) {
                    years.add(Integer.valueOf(y));
                }
            }
        }
        if (years.isEmpty()) {
            return null;
        }
        return ModelProdSalesLayout.columnMap(years);
    }

    /**
     * 已经有数字，或已经有不是常数 {@code 0} 的公式，就留着。
     * 公式刚好是 {@code 0} 的，当成还没写合计。
     */
    static boolean keepExistingFormulaOrNumber(Cell cell) {
        if (cell == null) {
            return false;
        }
        if (cell.getCellType() == CellType.NUMERIC) {
            return true;
        }
        if (cell.getCellType() != CellType.FORMULA) {
            return false;
        }
        String formula = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(cell);
        if (formula == null) {
            return false;
        }
        String text = formula.trim();
        if (text.startsWith("=")) {
            text = text.substring(1).trim();
        }
        return !"0".equals(text) && !"0.0".equals(text);
    }

    /**
     * 空格，以及公式刚好是 {@code 0} 的月格，写成 {@code SUM(四周)}。
     * 周格不动。{@code fillBlank} 为假时只替换常数 0，不给手填空格补公式。
     */
    private static int writeGapMonthSum(Row row, int monthCol, int weekFirst, int weekLast, int excelRow,
                                       boolean fillBlank) {
        Cell monthCell = row.getCell(monthCol);
        if (keepExistingFormulaOrNumber(monthCell)) {
            return 0;
        }
        boolean bareZero = monthCell != null && monthCell.getCellType() == CellType.FORMULA;
        if (monthCell == null || monthCell.getCellType() == CellType.BLANK) {
            if (!fillBlank) {
                return 0;
            }
        } else if (!bareZero) {
            return 0;
        }
        if (monthCell == null) {
            monthCell = row.createCell(monthCol);
        }
        CellStyle keep = monthCell.getCellStyle();
        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                monthCell, ModelProdSalesExcelFormula.sumMonthWeeks(weekFirst, weekLast, excelRow));
        if (keep != null) {
            monthCell.setCellStyle(keep);
        }
        return 1;
    }

    /** 当月之前的月。已有公式不改，空格才补 SUM。 */
    private static boolean monthBeforeAnchor(Integer year, int month) {
        YearMonth anchor = ModelProdSalesLayout.periodAnchor();
        if (anchor == null || year == null || month < 1 || month > 12) {
            return false;
        }
        return YearMonth.of(year.intValue(), month).isBefore(anchor);
    }
}
