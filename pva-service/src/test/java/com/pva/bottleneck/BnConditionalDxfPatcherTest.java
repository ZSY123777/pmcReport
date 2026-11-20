package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 风险列条件格式填充色：POI(SXSSF) 不写 {@code <dxfs>}，靠 zip 后处理补。
 *
 * <p>两个关键点：</p>
 * <ol>
 *   <li>{@code styles.xml} 末尾追加 4+3 个纯色填充 dxf</li>
 *   <li>worksheet 的 {@code <cfRule>} 按公式文字把 dxfId 改到「填充色」那一段索引</li>
 * </ol>
 */
class BnConditionalDxfPatcherTest {

    @Test
    void stylesGetsSolidFillDxfs() {
        String styles = "<?xml version=\"1.0\"?><styleSheet>"
                + "<cellXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/></cellXfs>"
                + "<dxfs count=\"1\"><dxf><font><b/></font></dxf></dxfs>"
                + "</styleSheet>";
        byte[] out = BnConditionalDxfPatcher.patchStyles(styles.getBytes(StandardCharsets.UTF_8));
        String s = new String(out, StandardCharsets.UTF_8);

        assertTrue(s.contains("FFFF0000"), "应有红色填充: " + s);
        assertTrue(s.contains("FFFFFF00"), "应有黄色填充: " + s);
        assertTrue(s.contains("92D050"), "应有绿色填充: " + s);
        // 条件格式 dxf 的 solid 填充必须写 bgColor（写 fgColor 只有文字没底色）
        assertTrue(s.contains("<bgColor rgb=\"FFFF0000\"/>"), "dxf 填充必须用 bgColor: " + s);
        assertFalse(s.contains("<fgColor rgb=\"FFFF0000\"/>"), "dxf 里不能只写 fgColor: " + s);
        // count 要跟着增加（原有 1 + 风险色 7）
        assertTrue(s.contains("count=\"8\""), "dxfs count 应更新: " + s);
    }

    /** 历史遗留的 fgColor 写法要迁移成 bgColor，且索引不变。 */
    @Test
    void legacyFgColorFillMigratedToBgColor() {
        String styles = "<styleSheet><cellXfs count=\"1\"/>"
                + "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles>"
                + "<dxfs count=\"2\">"
                + "<dxf><font><b/></font></dxf>"
                + "<dxf><fill><patternFill patternType=\"solid\">"
                + "<fgColor rgb=\"FFFF0000\"/></patternFill></fill></dxf>"
                + "</dxfs></styleSheet>";
        String s = new String(BnConditionalDxfPatcher.patchStyles(styles.getBytes(StandardCharsets.UTF_8)),
                StandardCharsets.UTF_8);
        assertTrue(s.contains("<bgColor rgb=\"FFFF0000\"/>"), "旧节点应迁成 bgColor: " + s);
        assertFalse(s.contains("<fgColor rgb=\"FFFF0000\"/>"), s);
        // 迁移是原地替换，原有 dxf 索引（1）不变，仍然只有 2 + 7 个
        assertTrue(s.contains("<dxfs count=\"9\">"), s);
    }

    /** 关键回归：dxfs 不能出现在 cellStyles 之前，否则 Excel 判 styles.xml 非法、整段样式被删。 */
    @Test
    void dxfsStaysAfterCellStyles() {
        String styles = "<styleSheet>"
                + "<cellXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/></cellXfs>"
                + "</styleSheet>";
        byte[] normalized = BnStylesXmlNormalizer.normalize(styles.getBytes(StandardCharsets.UTF_8));
        String s = new String(BnConditionalDxfPatcher.patchStyles(normalized), StandardCharsets.UTF_8);

        int xfs = s.indexOf("</cellXfs>");
        int cellStyles = s.indexOf("<cellStyles");
        int dxfs = s.indexOf("<dxfs");
        assertTrue(xfs >= 0, s);
        assertTrue(cellStyles > xfs, "cellStyles 应在 cellXfs 之后: " + s);
        assertTrue(dxfs > cellStyles, "dxfs 应在 cellStyles 之后: " + s);
    }

    /** POI 已经写过 dxfs：cellStyles 仍要插在 dxfs 之前，不能排到末尾。 */
    @Test
    void cellStylesInsertedBeforeExistingDxfs() {
        String styles = "<styleSheet>"
                + "<cellXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/></cellXfs>"
                + "<dxfs count=\"1\"><dxf><font><b/></font></dxf></dxfs>"
                + "</styleSheet>";
        String s = new String(BnStylesXmlNormalizer.normalize(styles.getBytes(StandardCharsets.UTF_8)),
                StandardCharsets.UTF_8);
        assertTrue(s.indexOf("<cellStyles") < s.indexOf("<dxfs"),
                "cellStyles 必须在 dxfs 之前: " + s);
        assertTrue(s.indexOf("<cellStyles") > s.indexOf("</cellXfs>"),
                "cellStyles 必须在 cellXfs 之后: " + s);
    }

    @Test
    void stylesWithoutDxfsBlockCreatesIt() {
        String styles = "<styleSheet><cellXfs count=\"1\"/>"
                + "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles>"
                + "</styleSheet>";
        byte[] out = BnConditionalDxfPatcher.patchStyles(styles.getBytes(StandardCharsets.UTF_8));
        String s = new String(out, StandardCharsets.UTF_8);
        assertTrue(s.contains("<dxfs"), s);
        assertTrue(s.contains("FFFF0000"), s);
        assertTrue(s.indexOf("<dxfs") > s.indexOf("</cellStyles>"), s);
        assertTrue(s.indexOf("<dxfs") < s.indexOf("</styleSheet>"), s);
    }

    /** 自闭合 {@code <dxfs count="0"/>} 也要能扩展成带内容的块。 */
    @Test
    void selfClosingDxfsExpanded() {
        String styles = "<styleSheet><cellXfs count=\"1\"/>"
                + "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles>"
                + "<dxfs count=\"0\"/></styleSheet>";
        String s = new String(BnConditionalDxfPatcher.patchStyles(styles.getBytes(StandardCharsets.UTF_8)),
                StandardCharsets.UTF_8);
        assertTrue(s.contains("<dxfs count=\"7\">"), s);
        assertFalse(s.contains("<dxfs count=\"0\"/>"), s);
        assertTrue(s.contains("FF92D050"), s);
    }

    /** 已带 dxfId 的 cfRule 也要被改成填充色索引（原来指向字体色 dxf）。 */
    @Test
    void cfRuleDxfIdRepointedToFill() {
        String sheet = "<worksheet><conditionalFormatting sqref=\"H3:H650\">"
                + "<cfRule type=\"expression\" dxfId=\"0\" priority=\"1\">"
                + "<formula>$H3=\"紧急停线风险\"</formula></cfRule>"
                + "<cfRule type=\"expression\" dxfId=\"1\" priority=\"2\">"
                + "<formula>$H3=\"高风险预警\"</formula></cfRule>"
                + "</conditionalFormatting></worksheet>";
        byte[] out = BnConditionalDxfPatcher.patchWorksheet(sheet.getBytes(StandardCharsets.UTF_8), 35);
        String s = new String(out, StandardCharsets.UTF_8);
        assertTrue(s.contains("dxfId=\"35\""), "紧急停线应指向第1个填充: " + s);
        assertTrue(s.contains("dxfId=\"36\""), "高风险预警应指向第2个填充: " + s);
        assertFalse(s.contains("dxfId=\"0\""), s);
    }

    /** base 偏移正确：填充色追加在已有 35 个 dxf 之后。 */
    @Test
    void baseOffsetApplied() {
        String sheet = "<conditionalFormatting><cfRule type=\"expression\">"
                + "<formula>$H3=\"潜在风险监控\"</formula></cfRule></conditionalFormatting>";
        byte[] out = BnConditionalDxfPatcher.patchWorksheet(sheet.getBytes(StandardCharsets.UTF_8), 35);
        String s = new String(out, StandardCharsets.UTF_8);
        assertTrue(s.contains("dxfId=\"37\""), "潜在风险是第3个填充(35+2): " + s);
    }

    /** 非风险规则不动。 */
    @Test
    void unrelatedRuleUntouched() {
        String sheet = "<conditionalFormatting><cfRule type=\"expression\" dxfId=\"5\">"
                + "<formula>$W5<0</formula></cfRule></conditionalFormatting>";
        byte[] out = BnConditionalDxfPatcher.patchWorksheet(sheet.getBytes(StandardCharsets.UTF_8), 35);
        assertEquals(sheet, new String(out, StandardCharsets.UTF_8));
    }

    /** 订单风险三档（高风险/中风险/低风险）也要上色。 */
    @Test
    void ordRiskLabelsGetFill() {
        String sheet = "<conditionalFormatting><cfRule type=\"expression\">"
                + "<formula>$A3=\"高风险\"</formula></cfRule>"
                + "<cfRule type=\"expression\"><formula>$A3=\"中风险\"</formula></cfRule>"
                + "<cfRule type=\"expression\"><formula>$A3=\"低风险\"</formula></cfRule>"
                + "</conditionalFormatting>";
        byte[] out = BnConditionalDxfPatcher.patchWorksheet(sheet.getBytes(StandardCharsets.UTF_8), 35);
        String s = new String(out, StandardCharsets.UTF_8);
        assertTrue(s.contains("dxfId=\"39\""), "高风险: " + s);
        assertTrue(s.contains("dxfId=\"40\""), "中风险: " + s);
        assertTrue(s.contains("dxfId=\"41\""), "低风险: " + s);
    }
}
