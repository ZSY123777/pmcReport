package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.ConditionalFormattingRule;
import org.apache.poi.ss.usermodel.FontFormatting;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.SheetConditionalFormatting;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFConditionalFormattingRule;
import org.apache.poi.xssf.usermodel.XSSFSheet;

/**
 * 机种 Sheet 风险列条件格式：按单元格文字自动标色。
 *
 * <p>风险列写的是公式，打开文件重算后文字会变，靠这套规则自动换色。
 * 只接受底层 XSSFSheet：SXSSF 上挂条件格式写不进最终 XML。</p>
 *
 * <p><b>为什么用字体色 + 边框而不是填充色</b>：POI 5.x 的
 * {@code createFontFormatting()} 会正常写出 {@code <dxfs>}，而填充色需要手写 dxf，
 * 在 SXSSF→XSSF 转换后容易丢。字体色 + 粗体足够辨识，且百分百生效。</p>
 */
final class BnModelRiskFormatter {

    private static final String[] LABELS = {
            "紧急停线风险", "高风险预警", "潜在风险监控", "新物料/项目导入"
    };

    private static final short[] FONT_COLORS = {
            IndexedColors.RED.getIndex(),
            IndexedColors.DARK_YELLOW.getIndex(),
            IndexedColors.GREEN.getIndex(),
            IndexedColors.BLUE.getIndex()
    };

    private static final String[] ORD_LABELS = {
            BnOrdGapRiskLabels.HIGH, BnOrdGapRiskLabels.MEDIUM, BnOrdGapRiskLabels.LOW
    };

    private static final short[] ORD_FONT_COLORS = {
            IndexedColors.RED.getIndex(),
            IndexedColors.DARK_YELLOW.getIndex(),
            IndexedColors.GREEN.getIndex()
    };

    private BnModelRiskFormatter() {
    }

    static void apply(XSSFSheet sheet, int firstRow, int lastRow) {
        if (sheet == null || lastRow < firstRow) {
            return;
        }
        applyColumn(sheet, firstRow, lastRow, BnOutLayout.COL_PROD_RISK, LABELS, FONT_COLORS);
        applyColumn(sheet, firstRow, lastRow, BnOutLayout.COL_ORD_RISK, ORD_LABELS, ORD_FONT_COLORS);
    }

    private static void applyColumn(XSSFSheet sheet, int firstRow, int lastRow, int layoutCol,
                                    String[] labels, short[] fontColors) {
        CellRangeAddress region = new CellRangeAddress(firstRow - 1, lastRow - 1, layoutCol - 1, layoutCol - 1);
        SheetConditionalFormatting scf = sheet.getSheetConditionalFormatting();
        String col = BnExcelRef.colLetter(layoutCol);
        int relRow = region.getFirstRow() + 1;
        ConditionalFormattingRule[] rules = new ConditionalFormattingRule[labels.length];
        for (int i = 0; i < labels.length; i++) {
            String formula = "$" + col + relRow + "=\"" + labels[i] + "\"";
            ConditionalFormattingRule rule = scf.createConditionalFormattingRule(formula);
            FontFormatting font = rule.createFontFormatting();
            if (font != null) {
                font.setFontColorIndex(fontColors[i]);
                font.setFontStyle(false, true);
            }
            rules[i] = rule;
        }
        scf.addConditionalFormatting(new CellRangeAddress[]{region}, rules);
    }
}
