package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

/**
 * 生成收尾（新路径）：厂别表月格强制 {@code SUM(四周)}。
 * 不写、不改 Total 列（列位置由写表阶段保留）。不碰 5001 等公共透传 Sheet。
 * 与旧的「月+Total 双强制」实现相互独立，互不调用。
 */
public final class ModelProdSalesPlantMonthForceSumSupport {

    private ModelProdSalesPlantMonthForceSumSupport() {
    }

    public static int rewriteMonthSumOnly(Workbook wb, ModelProdSalesIntegrateLog log) {
        if (wb == null) {
            return 0;
        }
        int rewritten = 0;
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null) {
                continue;
            }
            if (!ModelProdSalesSummaryModuleRollupSupport.countsAsPlantResultSheet(sheet)) {
                continue;
            }
            rewritten += rewriteOnePlantSheetMonths(sheet);
        }
        if (log != null) {
            log.info("厂别月已强制 SUM(四周)，改写格数 " + rewritten + "（未改 Total，未改 5001）");
            log.stat("plant_month_force_sum_rewritten", rewritten);
        }
        return rewritten;
    }

    private static int rewriteOnePlantSheetMonths(Sheet sheet) {
        if (sheet == null) {
            return 0;
        }
        ModelProdSalesColumnMap cols = columnMapFromHeader(sheet);
        if (cols == null || cols.monthCount() <= 0 || cols.weekCount() <= 0) {
            return 0;
        }
        List<ModelProdSalesSummaryModuleRollupSupport.SuiteBlock> blocks =
                ModelProdSalesSummaryModuleRollupSupport.listSuiteBlocks(sheet);
        if (blocks == null || blocks.isEmpty()) {
            return 0;
        }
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
                // Total 列：不写、不改，位置由写表阶段保留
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

    private static boolean keepExistingFormulaOrNumber(Cell cell) {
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

    private static boolean monthBeforeAnchor(Integer year, int month) {
        YearMonth anchor = ModelProdSalesLayout.periodAnchor();
        if (anchor == null || year == null || month < 1 || month > 12) {
            return false;
        }
        return YearMonth.of(year.intValue(), month).isBefore(anchor);
    }
}
