package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.ConditionalFormattingRule;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.usermodel.PatternFormatting;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.SheetConditionalFormatting;
import org.apache.poi.xssf.usermodel.DefaultIndexedColorMap;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFConditionalFormattingRule;
import org.apache.poi.xssf.usermodel.XSSFPatternFormatting;
import org.apache.poi.xssf.usermodel.XSSFSheet;

/** 机种 Sheet 风险列着色（与瓶颈汇总图例一致）。 */
final class BnModelRiskFormatter {

    private static final String[] LABELS = {
            "紧急停线风险", "高风险预警", "潜在风险监控", "新物料/项目导入"
    };

    private static final int[][] RGB = {
            {255, 0, 0},
            {255, 255, 0},
            {146, 208, 80},
            {0, 176, 240}
    };

    private BnModelRiskFormatter() {
    }

    static void apply(Sheet sheet, int firstRow, int lastRow) {
        if (!(sheet instanceof XSSFSheet) || lastRow < firstRow) {
            return;
        }
        CellRangeAddress region = new CellRangeAddress(firstRow - 1, lastRow - 1,
                BnOutLayout.COL_RISK - 1, BnOutLayout.COL_RISK - 1);
        SheetConditionalFormatting scf = sheet.getSheetConditionalFormatting();
        String col = BnExcelRef.colLetter(BnOutLayout.COL_RISK);
        int relRow = region.getFirstRow() + 1;
        ConditionalFormattingRule[] rules = new ConditionalFormattingRule[LABELS.length];
        for (int i = 0; i < LABELS.length; i++) {
            String formula = "$" + col + relRow + "=\"" + LABELS[i] + "\"";
            ConditionalFormattingRule rule = scf.createConditionalFormattingRule(formula);
            if (rule instanceof XSSFConditionalFormattingRule) {
                XSSFPatternFormatting fill = ((XSSFConditionalFormattingRule) rule).getPatternFormatting();
                if (fill != null) {
                    fill.setFillForegroundColor(new XSSFColor(new byte[]{
                            (byte) RGB[i][0], (byte) RGB[i][1], (byte) RGB[i][2]}, new DefaultIndexedColorMap()));
                    fill.setFillPattern(PatternFormatting.SOLID_FOREGROUND);
                }
            }
            rules[i] = rule;
        }
        scf.addConditionalFormatting(new CellRangeAddress[]{region}, rules);
    }
}
