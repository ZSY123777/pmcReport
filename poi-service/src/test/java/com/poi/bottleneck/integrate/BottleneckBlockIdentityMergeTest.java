package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BottleneckBlockIdentityMergeTest {

    @Test
    void singlePnFillsEveryRowAndMergesBuyAndPn() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet out = wb.createSheet("out");
            BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
            ctx.setLayoutColLead(1);
            BottleneckOutputColumnMap cols = BottleneckOutputColumnMap.resolve(ctx);
            int mainR = 4;
            BottleneckExcelUtils.setCellString(out, mainR - 1, cols.buy() - 1, "张奇");
            BottleneckExcelUtils.setCellString(out, mainR - 1, cols.pn() - 1, "PN-1");
            BottleneckMaterialItem mat = new BottleneckMaterialItem();
            BottleneckMaterialItem.Member mem = new BottleneckMaterialItem.Member();
            mem.setPn("PN-1");
            mat.getMembers().add(mem);

            BottleneckBlockIdentityMerge.apply(out, mainR, cols, mat);

            int r2 = mainR + BottleneckConstants.BLOCK_SIZE - 2;
            for (int r = mainR - 1; r <= r2; r++) {
                assertEquals("张奇", BottleneckExcelUtils.cellString(out, r, cols.buy() - 1));
                assertEquals("PN-1", BottleneckExcelUtils.cellString(out, r, cols.pn() - 1));
            }
            assertTrue(hasMerge(out, mainR - 1, r2, cols.buy() - 1));
            assertTrue(hasMerge(out, mainR - 1, r2, cols.pn() - 1));
        }
    }

    @Test
    void singlePnWithoutMergePnKeepsFirstRowOnly() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet out = wb.createSheet("out");
            BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
            ctx.setLayoutColLead(1);
            BottleneckOutputColumnMap cols = BottleneckOutputColumnMap.resolve(ctx);
            int mainR = 4;
            BottleneckExcelUtils.setCellString(out, mainR - 1, cols.buy() - 1, "张奇");
            BottleneckExcelUtils.setCellString(out, mainR - 1, cols.pn() - 1, "PN-1");
            // 模拟版式/写块后曾填满 5 行
            int r2 = mainR + BottleneckConstants.BLOCK_SIZE - 2;
            for (int r = mainR; r <= r2; r++) {
                BottleneckExcelUtils.setCellString(out, r, cols.pn() - 1, "PN-1");
            }
            BottleneckMaterialItem mat = new BottleneckMaterialItem();
            BottleneckMaterialItem.Member mem = new BottleneckMaterialItem.Member();
            mem.setPn("PN-1");
            mat.getMembers().add(mem);

            BottleneckBlockIdentityMerge.apply(out, mainR, cols, mat, false);

            assertEquals("PN-1", BottleneckExcelUtils.cellString(out, mainR - 1, cols.pn() - 1));
            for (int r = mainR; r <= r2; r++) {
                assertEquals("", BottleneckExcelUtils.cellString(out, r, cols.pn() - 1));
            }
            assertTrue(hasMerge(out, mainR - 1, r2, cols.buy() - 1));
            assertFalse(hasMerge(out, mainR - 1, r2, cols.pn() - 1));
        }
    }

    @Test
    void unmergedPnInternalBordersMatchNeighborG() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet out = wb.createSheet("out");
            BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
            ctx.setLayoutColLead(1);
            BottleneckOutputColumnMap cols = BottleneckOutputColumnMap.resolve(ctx);
            int mainR = 4;
            int r1 = mainR - 1;
            int r2 = mainR + BottleneckConstants.BLOCK_SIZE - 2;
            XSSFCellStyle thinGrey = wb.createCellStyle();
            thinGrey.setBorderTop(BorderStyle.THIN);
            thinGrey.setBorderBottom(BorderStyle.THIN);
            thinGrey.setTopBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
            thinGrey.setBottomBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
            XSSFCellStyle thickBlack = wb.createCellStyle();
            thickBlack.setBorderTop(BorderStyle.MEDIUM);
            thickBlack.setBorderBottom(BorderStyle.MEDIUM);
            thickBlack.setTopBorderColor(IndexedColors.BLACK.getIndex());
            thickBlack.setBottomBorderColor(IndexedColors.BLACK.getIndex());

            BottleneckExcelUtils.setCellString(out, r1, cols.buy() - 1, "王紫慧");
            BottleneckExcelUtils.setCellString(out, r1, cols.pn() - 1, "220-0633");
            for (int r = r1; r <= r2; r++) {
                Row row = out.getRow(r);
                if (row == null) {
                    row = out.createRow(r);
                }
                Cell g = row.getCell(cols.rdOpr() - 1);
                if (g == null) {
                    g = row.createCell(cols.rdOpr() - 1);
                }
                g.setCellStyle(thinGrey);
                Cell i = row.getCell(cols.pn() - 1);
                if (i == null) {
                    i = row.createCell(cols.pn() - 1);
                }
                i.setCellStyle(thickBlack);
            }
            BottleneckMaterialItem mat = new BottleneckMaterialItem();
            BottleneckMaterialItem.Member mem = new BottleneckMaterialItem.Member();
            mem.setPn("220-0633");
            mat.getMembers().add(mem);

            BottleneckBlockIdentityMerge.apply(out, mainR, cols, mat, false);

            for (int r = r1; r <= r2; r++) {
                CellStyle pnStyle = out.getRow(r).getCell(cols.pn() - 1).getCellStyle();
                CellStyle gStyle = out.getRow(r).getCell(cols.rdOpr() - 1).getCellStyle();
                assertEquals(gStyle.getBorderBottom(), pnStyle.getBorderBottom());
                assertEquals(gStyle.getBorderTop(), pnStyle.getBorderTop());
                assertEquals(gStyle.getBottomBorderColor(), pnStyle.getBottomBorderColor());
                assertEquals(gStyle.getTopBorderColor(), pnStyle.getTopBorderColor());
            }
        }
    }

    @Test
    void altGroupDoesNotMergePnAndKeepsMemberPns() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet out = wb.createSheet("out");
            BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
            ctx.setLayoutColLead(1);
            BottleneckOutputColumnMap cols = BottleneckOutputColumnMap.resolve(ctx);
            int mainR = 4;
            BottleneckExcelUtils.setCellString(out, mainR - 1, cols.buy() - 1, "张奇");
            BottleneckExcelUtils.setCellString(out, mainR - 1, cols.pn() - 1, "PN-1");
            BottleneckExcelUtils.setCellString(out, mainR, cols.pn() - 1, "PN-2");
            BottleneckMaterialItem mat = new BottleneckMaterialItem();
            BottleneckMaterialItem.Member a = new BottleneckMaterialItem.Member();
            a.setPn("PN-1");
            BottleneckMaterialItem.Member b = new BottleneckMaterialItem.Member();
            b.setPn("PN-2");
            mat.getMembers().add(a);
            mat.getMembers().add(b);

            BottleneckBlockIdentityMerge.apply(out, mainR, cols, mat);

            assertEquals("张奇", BottleneckExcelUtils.cellString(out, mainR, cols.buy() - 1));
            assertEquals("PN-1", BottleneckExcelUtils.cellString(out, mainR - 1, cols.pn() - 1));
            assertEquals("PN-2", BottleneckExcelUtils.cellString(out, mainR, cols.pn() - 1));
            int r2 = mainR + BottleneckConstants.BLOCK_SIZE - 2;
            assertTrue(hasMerge(out, mainR - 1, r2, cols.buy() - 1));
            assertFalse(hasMerge(out, mainR - 1, r2, cols.pn() - 1));
        }
    }

    private static boolean hasMerge(Sheet sheet, int r1, int r2, int col0) {
        for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
            CellRangeAddress r = sheet.getMergedRegion(i);
            if (r.getFirstRow() == r1 && r.getLastRow() == r2
                    && r.getFirstColumn() == col0 && r.getLastColumn() == col0) {
                return true;
            }
        }
        return false;
    }
}
