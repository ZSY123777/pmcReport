package com.poi.bottleneck.integrate;



import com.poi.bottleneck.BottleneckConstants;

import com.poi.bottleneck.BottleneckExcelUtils;

import org.apache.poi.ss.usermodel.*;

import org.apache.poi.ss.util.CellRangeAddress;

import org.apache.poi.xssf.usermodel.DefaultIndexedColorMap;

import org.apache.poi.xssf.usermodel.XSSFColor;

import org.apache.poi.xssf.usermodel.XSSFConditionalFormattingRule;

import org.apache.poi.xssf.usermodel.XSSFPatternFormatting;

import org.apache.poi.xssf.usermodel.XSSFSheet;

import org.apache.poi.xssf.usermodel.XSSFFontFormatting;



import java.util.List;

import java.util.Map;



/**

 * 输出表条件格式，对齐 VBA {@code ApplyOrdGapWeekColumnColors} /

 * {@code ApplyPeriodNegativeRedFont}。

 */

public final class BottleneckOutputConditionalFormats {



    /** VBA RGB(198, 239, 206) — 订单缺口正数 */

    private static final byte[] ORD_GAP_GREEN = {(byte) 198, (byte) 239, (byte) 206};

    /** VBA RGB(217, 217, 217) — 订单缺口负数 */

    private static final byte[] ORD_GAP_GRAY = {(byte) 217, (byte) 217, (byte) 217};



    private BottleneckOutputConditionalFormats() {

    }



    /** 对齐 VBA {@code GetPeriodDataEndCol}：周/月数据区末列恒为 {@code COL_TAIL_START - 1}（AU） */

    public static int getPeriodDataEndCol(BottleneckIntegrateContext ctx) {

        return BottleneckConstants.COL_TAIL_START - 1;

    }



    /** S 列起负数红字末列：至 BF（含缺料天数等尾部列，宽于 {@link #getPeriodDataEndCol} 的 AU） */

    public static int getNegativeRedFontEndCol(BottleneckIntegrateContext ctx) {

        int end = BottleneckConstants.COL_NEGATIVE_RED_FONT_END;

        if (ctx != null && ctx.getTailEndOut() > end) {

            end = ctx.getTailEndOut();

        }

        return end;

    }



    /** 对齐 VBA {@code GetWeekHeaderClearEndCol}：清表头/周区时的末列 */

    public static int getWeekHeaderClearEndCol(BottleneckIntegrateContext ctx) {

        if (ctx == null) {

            return BottleneckConstants.COL_TAIL_START - 1;

        }

        int end;

        if (ctx.getColGapDays() > BottleneckConstants.COL_WEEK_START) {

            end = ctx.getColGapDays() - 1;

        } else if (ctx.getColReplenQty() > BottleneckConstants.COL_WEEK_START) {

            end = ctx.getColReplenQty() - 1;

        } else {

            end = BottleneckConstants.COL_TAIL_START - 1;

        }

        return Math.min(Math.max(end, BottleneckConstants.COL_WEEK_START), BottleneckConstants.COL_OUTPUT_MAX);

    }



    /**

     * 对齐 VBA {@code ApplyOrdGapWeekColumnColors} + {@code ApplyOrdGapWeekColorsAll}。

     */

    public static void applyOrdGapWeekColumnColors(Sheet sheet, BottleneckIntegrateContext ctx,

                                                    List<String> procOrder,

                                                    Map<String, List<String>> procItems,

                                                    int weekStartCol, int periodEndCol,

                                                    int lastDataRow) {

        if (sheet == null || weekStartCol < 1 || periodEndCol < weekStartCol

                || lastDataRow < BottleneckConstants.ROW_LT_DAYS) {

            return;

        }

        clearConditionalFormatting(sheet,

                BottleneckConstants.ROW_LT_DAYS - 1, weekStartCol - 1,

                lastDataRow - 1, periodEndCol - 1);

        int baseRow = BottleneckConstants.OUT_ROW_DATA_START;

        for (String planProc : procOrder) {

            List<String> grp = procItems.get(planProc);

            if (grp == null || grp.isEmpty()) {

                continue;

            }

            baseRow += BottleneckConstants.GROUP_HDR_ROWS;

            for (String matKey : grp) {

                int ordR = baseRow + BottleneckConstants.BLOCK_SIZE - 1;

                applyOrdGapWeekColorsForBlock(sheet, ordR, weekStartCol, periodEndCol);

                baseRow += BottleneckConstants.BLOCK_SIZE;

            }

        }

    }



    /**

     * 集成末步：S 列起周/月区凡数值 &lt; 0 红字（最高优先级，仅字体）。

     * 须在整机种全部公式/底色条件格式写完后调用。

     */

    public static void applyPeriodNegativeRedFont(Sheet sheet, int weekStartCol, int periodEndCol,

                                                   int lastDataRow) {

        if (sheet == null || weekStartCol < 1 || periodEndCol < weekStartCol

                || lastDataRow < BottleneckConstants.ROW_LT_DAYS) {

            return;

        }

        if (!(sheet instanceof XSSFSheet)) {

            return;

        }



        CellRangeAddress range = new CellRangeAddress(

                BottleneckConstants.ROW_LT_DAYS - 1, lastDataRow - 1,

                weekStartCol - 1, periodEndCol - 1);



        removeCellValueLtRules(sheet, range);



        SheetConditionalFormatting scf = sheet.getSheetConditionalFormatting();

        ConditionalFormattingRule rule = scf.createConditionalFormattingRule(

                ComparisonOperator.LT, "0", null);

        FontFormatting font = rule.createFontFormatting();

        font.setFontColorIndex(IndexedColors.RED.getIndex());

        if (font instanceof XSSFFontFormatting) {

            XSSFFontFormatting xff = (XSSFFontFormatting) font;

            xff.setFontColor(new XSSFColor(new byte[]{(byte) 255, 0, 0}, new DefaultIndexedColorMap()));

        }

        scf.addConditionalFormatting(new CellRangeAddress[]{range}, new ConditionalFormattingRule[]{rule});

    }



    /**

     * 订单缺口行周列：正数浅绿底、负数灰底（按单元格值，非累计天数）。

     */

    static void applyOrdGapWeekColorsForBlock(Sheet sheet, int ordR,

                                              int weekStartCol, int periodEndCol) {

        if (sheet == null || ordR < 1 || weekStartCol < 1 || periodEndCol < weekStartCol) {

            return;

        }

        CellRangeAddress range = new CellRangeAddress(ordR - 1, ordR - 1, weekStartCol - 1, periodEndCol - 1);

        SheetConditionalFormatting scf = sheet.getSheetConditionalFormatting();



        String anchor = BottleneckExcelUtils.colLetter(weekStartCol) + ordR;

        String greenExpr = "AND(ISNUMBER(" + anchor + ")," + anchor + ">0)";

        String grayExpr = "AND(ISNUMBER(" + anchor + ")," + anchor + "<0)";



        ConditionalFormattingRule green = scf.createConditionalFormattingRule(greenExpr);

        applyFillColor(green, ORD_GAP_GREEN);

        scf.addConditionalFormatting(new CellRangeAddress[]{range}, new ConditionalFormattingRule[]{green});



        ConditionalFormattingRule gray = scf.createConditionalFormattingRule(grayExpr);

        applyFillColor(gray, ORD_GAP_GRAY);

        scf.addConditionalFormatting(new CellRangeAddress[]{range}, new ConditionalFormattingRule[]{gray});

    }



    /** 对齐 VBA {@code FormulaLtNumExpr} */

    static String formulaLtNumExpr(String ltAddr) {

        return "IFERROR(" + ltAddr + ",0)";

    }



    private static void applyFillColor(ConditionalFormattingRule rule, byte[] rgb) {

        PatternFormatting pf = rule.createPatternFormatting();

        pf.setFillPattern(PatternFormatting.SOLID_FOREGROUND);

        if (rule instanceof XSSFConditionalFormattingRule) {

            XSSFPatternFormatting xpf = (XSSFPatternFormatting) pf;

            XSSFColor c = new XSSFColor(rgb, new DefaultIndexedColorMap());

            xpf.setFillBackgroundColor(c);

            xpf.setFillForegroundColor(c);

        } else {

            pf.setFillBackgroundColor(IndexedColors.LIGHT_GREEN.getIndex());

        }

    }



    private static void removeCellValueLtRules(Sheet sheet, CellRangeAddress target) {

        SheetConditionalFormatting scf = sheet.getSheetConditionalFormatting();

        for (int i = scf.getNumConditionalFormattings() - 1; i >= 0; i--) {

            CellRangeAddress[] addrs = scf.getConditionalFormattingAt(i).getFormattingRanges();

            if (addrs == null) {

                continue;

            }

            boolean hits = false;

            for (CellRangeAddress a : addrs) {

                if (a != null && a.intersects(target)) {

                    hits = true;

                    break;

                }

            }

            if (!hits) {

                continue;

            }

            org.apache.poi.ss.usermodel.ConditionalFormatting cf = scf.getConditionalFormattingAt(i);

            for (int r = 0; r < cf.getNumberOfRules(); r++) {

                ConditionalFormattingRule rule = cf.getRule(r);

                if (rule.getConditionType() == ConditionType.CELL_VALUE_IS

                        && rule.getComparisonOperation() == ComparisonOperator.LT

                        && "0".equals(rule.getFormula1())) {

                    scf.removeConditionalFormatting(i);

                    break;

                }

            }

        }

    }



    private static void clearConditionalFormatting(Sheet sheet, int r0, int c0, int r1, int c1) {

        if (!(sheet instanceof XSSFSheet)) {

            return;

        }

        SheetConditionalFormatting scf = sheet.getSheetConditionalFormatting();

        CellRangeAddress target = new CellRangeAddress(r0, r1, c0, c1);

        for (int i = scf.getNumConditionalFormattings() - 1; i >= 0; i--) {

            CellRangeAddress[] addrs = scf.getConditionalFormattingAt(i).getFormattingRanges();

            if (addrs == null) {

                continue;

            }

            for (CellRangeAddress a : addrs) {

                if (a != null && a.intersects(target)) {

                    scf.removeConditionalFormatting(i);

                    break;

                }

            }

        }

    }

}


