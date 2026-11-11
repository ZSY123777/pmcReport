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

/**
 * 机种 Sheet 风险列条件格式（已弃用于 PVA 导出，改由 {@link BnModelBlockBorderPainter} 写 CellStyle）。
 * 保留类仅供 POI/旧路径参考。
 */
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

    private static final String[] ORD_LABELS = {
            BnOrdGapRiskLabels.HIGH, BnOrdGapRiskLabels.MEDIUM, BnOrdGapRiskLabels.LOW
    };

    private static final int[][] ORD_RGB = {
            {255, 0, 0},
            {255, 255, 0},
            {146, 208, 80},
    };

    static void apply(Sheet sheet, int firstRow, int lastRow) {
        if (sheet == null || lastRow < firstRow) {
            return;
        }
        applyColumn(sheet, firstRow, lastRow, BnOutLayout.COL_PROD_RISK, LABELS, RGB);
        applyColumn(sheet, firstRow, lastRow, BnOutLayout.COL_ORD_RISK, ORD_LABELS, ORD_RGB);
    }

    private static void applyColumn(Sheet sheet, int firstRow, int lastRow, int layoutCol,
                                    String[] labels, int[][] rgb) {
        CellRangeAddress region = new CellRangeAddress(firstRow - 1, lastRow - 1, layoutCol - 1, layoutCol - 1);
        SheetConditionalFormatting scf = sheet.getSheetConditionalFormatting();
        String col = BnExcelRef.colLetter(layoutCol);
        int relRow = region.getFirstRow() + 1;
        ConditionalFormattingRule[] rules = new ConditionalFormattingRule[labels.length];
        for (int i = 0; i < labels.length; i++) {
            String formula = "$" + col + relRow + "=\"" + labels[i] + "\"";
            ConditionalFormattingRule rule = scf.createConditionalFormattingRule(formula);
            if (rule instanceof XSSFConditionalFormattingRule) {
                XSSFPatternFormatting fill = ((XSSFConditionalFormattingRule) rule).getPatternFormatting();
                if (fill != null) {
                    fill.setFillForegroundColor(new XSSFColor(new byte[]{
                            (byte) rgb[i][0], (byte) rgb[i][1], (byte) rgb[i][2]}, new DefaultIndexedColorMap()));
                    fill.setFillPattern(PatternFormatting.SOLID_FOREGROUND);
                }
            }
            rules[i] = rule;
        }
        scf.addConditionalFormatting(new CellRangeAddress[]{region}, rules);
    }
}
