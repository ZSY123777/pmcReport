package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.ConditionalFormattingRule;
import org.apache.poi.ss.usermodel.FontFormatting;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.SheetConditionalFormatting;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFSheet;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** 缺口类行：周列结果为负时字体标红（条件格式，公式重算后仍生效）。 */
final class BnNegativeGapFormatting {

    private BnNegativeGapFormatting() {
    }

    static void applyLabelRows(XSSFSheet sheet, int firstDataRow, int lastDataRow, int labelCol,
                               int weekStartCol, int lastWeekCol, String... rowLabels) {
        if (lastDataRow < firstDataRow || lastWeekCol < weekStartCol || rowLabels.length == 0) {
            return;
        }
        Set<String> wanted = new HashSet<>(Arrays.asList(rowLabels));
        SheetConditionalFormatting scf = sheet.getSheetConditionalFormatting();
        String weekLetter = BnExcelRef.colLetter(weekStartCol);
        for (int row = firstDataRow; row <= lastDataRow; row++) {
            String label = cellText(sheet, row, labelCol);
            if (!wanted.contains(label)) {
                continue;
            }
            CellRangeAddress region = new CellRangeAddress(row - 1, row - 1, weekStartCol - 1, lastWeekCol - 1);
            String formula = weekLetter + row + "<0";
            ConditionalFormattingRule rule = scf.createConditionalFormattingRule(formula);
            FontFormatting font = rule.createFontFormatting();
            if (font != null) {
                font.setFontColorIndex(IndexedColors.RED.getIndex());
            }
            scf.addConditionalFormatting(new CellRangeAddress[]{region}, rule);
        }
    }

    private static String cellText(XSSFSheet sheet, int layoutRow, int layoutCol) {
        Row row = sheet.getRow(layoutRow - 1);
        if (row == null) {
            return "";
        }
        Cell cell = row.getCell(layoutCol - 1);
        if (cell == null || cell.getCellType() != CellType.STRING) {
            return "";
        }
        String text = cell.getStringCellValue();
        return text == null ? "" : text.trim();
    }
}
