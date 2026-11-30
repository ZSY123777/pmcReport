package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesExcelUtils;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 用户手改/上传产销表：仅检查「需要汇总」的月格与 Total 是否仍是公式。
 * <p>周格、手填项常数不提示。不中断流程，只返回提示文案。5001 等透传 Sheet 不扫。</p>
 */
public final class ModelProdSalesMonthTotalFormulaWarnSupport {

    private static final int MAX_DETAIL = 40;

    private ModelProdSalesMonthTotalFormulaWarnSupport() {
    }

    public static List<String> scanWorkbook(Workbook wb, String fileLabel) {
        List<String> out = new ArrayList<String>();
        if (wb == null) {
            return out;
        }
        String prefix = (fileLabel == null || fileLabel.trim().isEmpty())
                ? ""
                : (fileLabel.trim() + " / ");
        int hidden = 0;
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
            boolean group = ModelProdSalesConstants.isGroupSummarySheetName(name);
            // 中文厂名不在数字厂号名单里，也要扫；和生成/汇总同一套「厂别结果页」判断
            boolean plant = !group && ModelProdSalesSummaryModuleRollupSupport.countsAsPlantResultSheet(sheet);
            if (!plant && !group) {
                continue;
            }
            hidden += scanSheet(sheet, plant, prefix + name, out);
        }
        if (hidden > 0) {
            out.add("另有 " + hidden + " 处月格/Total 为常数未列出（建议用 SUM 公式）");
        }
        return out;
    }

    private static int scanSheet(Sheet sheet, boolean plantBlock, String sheetLabel, List<String> out) {
        ModelProdSalesColumnMap cols = columnMapFromHeader(sheet, plantBlock);
        if (cols == null || cols.monthCount() <= 0) {
            return 0;
        }
        int catCol = ModelProdSalesHeaderCatalog.plantCategoryColIndex();
        if (catCol < 0) {
            catCol = ModelProdSalesLayout.colItem();
        }
        int rowsPer = plantBlock
                ? ModelProdSalesLayout.ROWS_PER_BLOCK
                : ModelProdSalesLayout.GROUP_ROWS_PER_BLOCK;
        // 集团 scanSuiteBlockStarts 按 8 行步进；集团实际 10 行。集团改用数据起点按 10 行扫。
        List<Integer> starts = new ArrayList<Integer>();
        if (plantBlock) {
            for (ModelProdSalesSummaryModuleRollupSupport.SuiteBlock block
                    : ModelProdSalesSummaryModuleRollupSupport.listSuiteBlocks(sheet)) {
                starts.add(Integer.valueOf(block.row0));
            }
        } else if (!plantBlock) {
            int dataStart = ModelProdSalesLayout.groupSummaryDataStartRow0();
            int last = sheet.getLastRowNum();
            for (int r = dataStart; r <= last; r += rowsPer) {
                starts.add(Integer.valueOf(r));
            }
        }
        int hidden = 0;
        String monthFirst = ModelProdSalesExcelUtils.colLetterFromIndex(cols.monthStart());
        String monthLast = ModelProdSalesExcelUtils.colLetterFromIndex(cols.monthEnd());
        for (Integer startObj : starts) {
            if (startObj == null) {
                continue;
            }
            int blockStart = startObj.intValue();
            for (int i = 0; i < rowsPer; i++) {
                int row0 = blockStart + i;
                Row row = sheet.getRow(row0);
                if (row == null) {
                    continue;
                }
                String cat = readCat(row, catCol);
                if (cat == null || cat.isEmpty()) {
                    continue;
                }
                int excelRow = row0 + 1;
                List<Integer> years = cols.getYears();
                for (int yi = 0; yi < years.size(); yi++) {
                    for (int month = 1; month <= ModelProdSalesLayout.MONTHS_PER_YEAR; month++) {
                        int monthCol = cols.monthCol(yi, month);
                        if (!isConstantNeedWarn(row.getCell(monthCol))) {
                            continue;
                        }
                        String tip = sheetLabel + " 第" + excelRow + "行「" + cat + "」月列 "
                                + ModelProdSalesLayout.monthHeaderText(years.get(yi).intValue(), month)
                                + "（" + ModelProdSalesExcelUtils.colLetterFromIndex(monthCol) + excelRow
                                + "）为常数，建议用 SUM(四周)";
                        if (out.size() < MAX_DETAIL) {
                            out.add(tip);
                        } else {
                            hidden++;
                        }
                    }
                }
                if (isConstantNeedWarn(row.getCell(cols.bridgeTotalCol()))) {
                    String tip = sheetLabel + " 第" + excelRow + "行「" + cat + "」Total（"
                            + ModelProdSalesExcelUtils.colLetterFromIndex(cols.bridgeTotalCol()) + excelRow
                            + "）为常数，建议用 SUM(" + monthFirst + excelRow + ":" + monthLast + excelRow + ")";
                    if (out.size() < MAX_DETAIL) {
                        out.add(tip);
                    } else {
                        hidden++;
                    }
                }
            }
        }
        return hidden;
    }

    /** 有内容且不是公式 → 提示；空格不提示。 */
    private static boolean isConstantNeedWarn(Cell cell) {
        if (cell == null) {
            return false;
        }
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA) {
            return false;
        }
        if (type == CellType.BLANK) {
            return false;
        }
        if (type == CellType.NUMERIC) {
            return true;
        }
        if (type == CellType.STRING) {
            String t = cell.getStringCellValue();
            if (t == null) {
                return false;
            }
            t = t.trim();
            if (t.isEmpty() || "-".equals(t) || "—".equals(t)) {
                return false;
            }
            // 文本数字也算常数
            try {
                Double.parseDouble(t.replace(",", ""));
                return true;
            } catch (NumberFormatException ignored) {
                return false;
            }
        }
        return false;
    }

    private static String readCat(Row row, int catCol) {
        Cell c = row.getCell(catCol);
        if (c == null) {
            return null;
        }
        if (c.getCellType() == CellType.STRING) {
            String t = c.getStringCellValue();
            return t == null ? null : t.trim();
        }
        return null;
    }

    private static ModelProdSalesColumnMap columnMapFromHeader(Sheet sheet, boolean plantLike) {
        int preferred = plantLike
                ? ModelProdSalesLayout.rowHeader() - 1
                : ModelProdSalesLayout.groupSummaryHeaderRow0();
        Row header = findMonthHeaderRow(sheet, preferred);
        if (header == null) {
            return null;
        }
        List<Integer> years = yearsFromHeaderRow(header);
        if (years.isEmpty()) {
            return null;
        }
        return ModelProdSalesLayout.columnMap(years);
    }

    private static Row findMonthHeaderRow(Sheet sheet, int preferred0) {
        Row preferred = sheet.getRow(preferred0);
        if (preferred != null && !yearsFromHeaderRow(preferred).isEmpty()) {
            return preferred;
        }
        int last = Math.min(sheet.getLastRowNum(), 20);
        for (int r = 0; r <= last; r++) {
            Row row = sheet.getRow(r);
            if (row != null && !yearsFromHeaderRow(row).isEmpty()) {
                return row;
            }
        }
        return null;
    }

    private static List<Integer> yearsFromHeaderRow(Row header) {
        List<Integer> years = new ArrayList<Integer>();
        if (header == null) {
            return years;
        }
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
        return years;
    }
}
