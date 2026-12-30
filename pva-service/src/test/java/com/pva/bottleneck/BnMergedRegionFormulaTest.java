package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 合并区内「非左上角」单元格通常不带公式；风险列是例外，整组要靠每行公式筛选。
 *
 * <p>现场症状：{@code 瓶颈汇总*.xlsx} 打开时提示
 * 「已删除的记录: /xl/worksheets/sheet12.xml 部分的 公式」（sheet13/14 同）。</p>
 *
 * <p>根因：{@code writeMetaFormulasEveryRow} 在块内每行都写品类/采购/版本/描述/供应商公式，
 * 但这几列在块内是纵向合并的（{@code mergeCell B4:B8}），
 * Excel 规定合并区内除左上角外不能有内容。</p>
 */
class BnMergedRegionFormulaTest {

    @Test
    void stripsFormulaInMergedInnerCell() {
        String xml = "<worksheet><sheetData>"
                + "<row r=\"4\"><c r=\"B4\"><f>VLOOKUP(N4,A:B,2,0)</f></c></row>"
                + "<row r=\"5\"><c r=\"B5\"><f>VLOOKUP(N5,A:B,2,0)</f></c></row>"
                + "<row r=\"6\"><c r=\"B6\"><f>VLOOKUP(N6,A:B,2,0)</f></c></row>"
                + "</sheetData>"
                + "<mergeCells count=\"1\"><mergeCell ref=\"B4:B6\"/></mergeCells></worksheet>";
        String out = new String(
                BnOoxmlFormulaSanitizer.stripFormulasInsideMergedRegions(
                        xml.getBytes(StandardCharsets.UTF_8)),
                StandardCharsets.UTF_8);
        assertTrue(out.contains("<c r=\"B4\"><f>"), "左上角公式必须保留: " + out);
        assertFalse(out.contains("<c r=\"B5\"><f>"), "B5 在合并区内，公式必须去掉: " + out);
        assertFalse(out.contains("<c r=\"B6\"><f>"), "B6 在合并区内，公式必须去掉: " + out);
        assertTrue(out.contains("<c r=\"B5\">"), "单元格本身和样式要保留: " + out);
    }

    /** 合并区外的公式一个都不能动。 */
    @Test
    void keepsFormulaOutsideMergedRegion() {
        String xml = "<worksheet><sheetData>"
                + "<row r=\"4\"><c r=\"B4\"><f>SUM(1)</f></c><c r=\"Z4\"><f>SUM(2)</f></c></row>"
                + "<row r=\"5\"><c r=\"Z5\"><f>SUM(3)</f></c></row>"
                + "</sheetData>"
                + "<mergeCells count=\"1\"><mergeCell ref=\"B4:B4\"/></mergeCells></worksheet>";
        String out = new String(
                BnOoxmlFormulaSanitizer.stripFormulasInsideMergedRegions(
                        xml.getBytes(StandardCharsets.UTF_8)),
                StandardCharsets.UTF_8);
        assertTrue(out.contains("<c r=\"Z4\"><f>SUM(2)</f>"), out);
        assertTrue(out.contains("<c r=\"Z5\"><f>SUM(3)</f>"), out);
    }

    /** 横向 + 纵向合并都要处理。 */
    @Test
    void handlesTwoDimensionalMerge() {
        String xml = "<worksheet><sheetData>"
                + "<row r=\"4\"><c r=\"B4\"><f>A</f></c><c r=\"C4\"><f>B</f></c></row>"
                + "<row r=\"5\"><c r=\"B5\"><f>C</f></c><c r=\"C5\"><f>D</f></c></row>"
                + "</sheetData>"
                + "<mergeCells count=\"1\"><mergeCell ref=\"B4:C5\"/></mergeCells></worksheet>";
        String out = new String(
                BnOoxmlFormulaSanitizer.stripFormulasInsideMergedRegions(
                        xml.getBytes(StandardCharsets.UTF_8)),
                StandardCharsets.UTF_8);
        assertTrue(out.contains("<c r=\"B4\"><f>A</f>"), "只有 B4 保留: " + out);
        assertFalse(out.contains("<c r=\"C4\"><f>"), out);
        assertFalse(out.contains("<c r=\"B5\"><f>"), out);
        assertFalse(out.contains("<c r=\"C5\"><f>"), out);
    }

    /** 分机种风险列：整组写同一条公式再合并，合并区内公式必须保留，筛选才不会拆组。 */
    @Test
    void keepsRiskFormulaInMergedInnerCells() {
        String risk = "IFERROR(IF(1,\"紧急停线风险\",\"潜在风险监控\"),\"\")";
        String xml = "<worksheet><sheetData>"
                + "<row r=\"4\"><c r=\"H4\"><f>" + risk + "</f></c></row>"
                + "<row r=\"5\"><c r=\"H5\"><f>" + risk + "</f></c></row>"
                + "<row r=\"6\"><c r=\"H6\"><f>" + risk + "</f></c></row>"
                + "</sheetData>"
                + "<mergeCells count=\"1\"><mergeCell ref=\"H4:H6\"/></mergeCells></worksheet>";
        String out = new String(
                BnOoxmlFormulaSanitizer.stripFormulasInsideMergedRegions(
                        xml.getBytes(StandardCharsets.UTF_8)),
                StandardCharsets.UTF_8);
        assertTrue(out.contains("<c r=\"H4\"><f>"), out);
        assertTrue(out.contains("<c r=\"H5\"><f>"), out);
        assertTrue(out.contains("<c r=\"H6\"><f>"), out);
    }

    /** 没有合并区时原样返回，不做任何改动。 */
    @Test
    void noMergeMeansNoChange() {
        String xml = "<worksheet><sheetData><row r=\"4\"><c r=\"B4\"><f>A</f></c></row></sheetData></worksheet>";
        byte[] in = xml.getBytes(StandardCharsets.UTF_8);
        assertTrue(java.util.Arrays.equals(in, BnOoxmlFormulaSanitizer.stripFormulasInsideMergedRegions(in)));
    }
}
