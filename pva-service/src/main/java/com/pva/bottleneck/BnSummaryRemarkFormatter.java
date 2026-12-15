package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.ConditionalFormattingRule;
import org.apache.poi.ss.usermodel.PatternFormatting;
import org.apache.poi.ss.usermodel.SheetConditionalFormatting;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.DefaultIndexedColorMap;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFConditionalFormattingRule;
import org.apache.poi.xssf.usermodel.XSSFPatternFormatting;

/** 瓶颈汇总备注列：按单元格文字自动上色（须在 SXSSF flush 之后、作用于底层 XSSFSheet）。 */
final class BnSummaryRemarkFormatter {

    private static final String[] LABELS = {
            "紧急停线风险", "高风险预警", "潜在风险监控", "新物料/项目导入"
    };

    private static final int[][] RGB = {
            {255, 0, 0},
            {255, 255, 0},
            {146, 208, 80},
            {0, 176, 240}
    };

    private BnSummaryRemarkFormatter() {
    }

    static void apply(XSSFSheet sheet, int lastDataRow) {
        if (sheet == null || lastDataRow < BnSummaryLayout.ROW_DATA_START) {
            return;
        }
        int first = BnSummaryLayout.ROW_DATA_START - 1;
        int last = lastDataRow - 1;
        CellRangeAddress region = new CellRangeAddress(first, last,
                BnSummaryLayout.COL_REMARK - 1, BnSummaryLayout.COL_REMARK - 1);
        SheetConditionalFormatting scf = sheet.getSheetConditionalFormatting();
        ConditionalFormattingRule[] rules = new ConditionalFormattingRule[LABELS.length];
        String col = BnExcelRef.colLetter(BnSummaryLayout.COL_REMARK);
        int relRow = region.getFirstRow() + 1;
        for (int i = 0; i < LABELS.length; i++) {
            rules[i] = riskRule(scf, col, relRow, RGB[i][0], RGB[i][1], RGB[i][2], LABELS[i]);
        }
        scf.addConditionalFormatting(new CellRangeAddress[]{region}, rules);
    }

    private static ConditionalFormattingRule riskRule(SheetConditionalFormatting scf, String col, int relRow,
                                                      int r, int g, int b, String label) {
        String formula = "$" + col + relRow + "=\"" + label + "\"";
        ConditionalFormattingRule rule = scf.createConditionalFormattingRule(formula);
        if (rule instanceof XSSFConditionalFormattingRule) {
            XSSFPatternFormatting fill = ((XSSFConditionalFormattingRule) rule).getPatternFormatting();
            if (fill != null) {
                fill.setFillForegroundColor(new XSSFColor(new byte[]{(byte) r, (byte) g, (byte) b},
                        new DefaultIndexedColorMap()));
                fill.setFillPattern(PatternFormatting.SOLID_FOREGROUND);
            }
        } else {
            PatternFormatting fill = rule.createPatternFormatting();
            fill.setFillPattern(PatternFormatting.SOLID_FOREGROUND);
        }
        return rule;
    }
}
