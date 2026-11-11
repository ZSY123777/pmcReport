package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/** 风险等级底色（瓶颈汇总 / 分机种 sheet 共用）。 */
final class BnRiskTheme {

    private final XSSFWorkbook workbook;
    private final XSSFFont font;
    private final CellStyle[] remarkBorderCache = new CellStyle[16];
    private final CellStyle[][] riskRemarkBorderCache = new CellStyle[7][16];

    BnRiskTheme(XSSFWorkbook workbook, XSSFFont font) {
        this.workbook = workbook;
        this.font = font;
    }

    CellStyle remarkBorder(int edges) {
        int idx = edges & 0xF;
        CellStyle cached = remarkBorderCache[idx];
        if (cached != null) {
            return cached;
        }
        XSSFCellStyle st = borderCell(workbook, font, 255, 255, 255, null);
        BnSummaryBorderSupport.applyVerticalColumnBorders(st, edges);
        remarkBorderCache[idx] = st;
        return st;
    }

    CellStyle riskRemarkBorder(String risk, int edges) {
        int riskIdx = riskIndex(risk);
        int idx = edges & 0xF;
        if (riskIdx < 0) {
            return remarkBorder(edges);
        }
        CellStyle cached = riskRemarkBorderCache[riskIdx][idx];
        if (cached != null) {
            return cached;
        }
        int[] rgb = riskRgb(riskIdx);
        XSSFCellStyle st = borderCell(workbook, font, rgb[0], rgb[1], rgb[2], null);
        BnSummaryBorderSupport.applyVerticalColumnBorders(st, edges);
        riskRemarkBorderCache[riskIdx][idx] = st;
        return st;
    }

    static int riskIndex(String risk) {
        if ("紧急停线风险".equals(risk)) {
            return 0;
        }
        if ("高风险预警".equals(risk)) {
            return 1;
        }
        if ("潜在风险监控".equals(risk)) {
            return 2;
        }
        if ("新物料/项目导入".equals(risk)) {
            return 3;
        }
        if (BnOrdGapRiskLabels.HIGH.equals(risk)) {
            return 4;
        }
        if (BnOrdGapRiskLabels.MEDIUM.equals(risk)) {
            return 5;
        }
        if (BnOrdGapRiskLabels.LOW.equals(risk)) {
            return 6;
        }
        return -1;
    }

    private static int[] riskRgb(int riskIdx) {
        switch (riskIdx) {
            case 0:
                return new int[]{255, 0, 0};
            case 1:
                return new int[]{255, 255, 0};
            case 2:
                return new int[]{146, 208, 80};
            case 3:
                return new int[]{0, 176, 240};
            case 4:
                return new int[]{255, 0, 0};
            case 5:
                return new int[]{255, 255, 0};
            case 6:
            default:
                return new int[]{146, 208, 80};
        }
    }

    private static XSSFCellStyle borderCell(XSSFWorkbook wb, XSSFFont font, int r, int g, int b, String fmt) {
        XSSFCellStyle st = wb.createCellStyle();
        st.setFont(font);
        st.setAlignment(HorizontalAlignment.LEFT);
        st.setVerticalAlignment(VerticalAlignment.TOP);
        st.setWrapText(true);
        st.setFillPattern(org.apache.poi.ss.usermodel.FillPatternType.SOLID_FOREGROUND);
        st.setFillForegroundColor(new org.apache.poi.xssf.usermodel.XSSFColor(
                new byte[]{(byte) r, (byte) g, (byte) b},
                new org.apache.poi.xssf.usermodel.DefaultIndexedColorMap()));
        if (fmt != null) {
            st.setDataFormat(wb.createDataFormat().getFormat(fmt));
        }
        return st;
    }
}
