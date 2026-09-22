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

/** 机种 Sheet 投产缺口周列：结果为负时字体红色（订单缺口用 L/T 范围绿/灰底，见 {@link BnOrdGapWeekStyle}）。 */
final class BnModelGapFormatter {

    private static final String PROD_GAP = "投产缺口";
    private static final String ORD_GAP = "订单缺口";

    private BnModelGapFormatter() {
    }

    static void applySheet(XSSFSheet sheet, int firstDataRow, int lastDataRow, int lastWeekCol) {
        if (lastDataRow < firstDataRow || lastWeekCol < BnOutLayout.COL_WEEK_START) {
            return;
        }
        int weekColStart = BnOutLayout.COL_WEEK_START;
        SheetConditionalFormatting scf = sheet.getSheetConditionalFormatting();
        for (int row = firstDataRow; row <= lastDataRow; row++) {
            String label = rowLabel(sheet, row);
            if (!PROD_GAP.equals(label) && !ORD_GAP.equals(label)) {
                continue;
            }
            CellRangeAddress region = new CellRangeAddress(row - 1, row - 1, weekColStart - 1, lastWeekCol - 1);
            String formula = BnExcelRef.colLetter(weekColStart) + row + "<0";
            ConditionalFormattingRule rule = scf.createConditionalFormattingRule(formula);
            FontFormatting font = rule.createFontFormatting();
            if (font != null) {
                font.setFontColorIndex(IndexedColors.RED.getIndex());
            }
            scf.addConditionalFormatting(new CellRangeAddress[]{region}, rule);
        }
    }

    private static String rowLabel(XSSFSheet sheet, int layoutRow) {
        Row row = sheet.getRow(layoutRow - 1);
        if (row == null) {
            return "";
        }
        Cell cell = row.getCell(BnOutLayout.COL_ITEM - 1);
        if (cell == null || cell.getCellType() != CellType.STRING) {
            return "";
        }
        String text = cell.getStringCellValue();
        return text == null ? "" : text.trim();
    }
}
