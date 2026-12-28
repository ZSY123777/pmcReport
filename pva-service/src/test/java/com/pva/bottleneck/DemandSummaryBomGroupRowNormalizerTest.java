package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DemandSummaryBomGroupRowNormalizerTest {

    @Test
    void normalizesOpticalSpanInclusive() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet(DemandSummaryLayout.UPLOAD_SHEET_RD_BOM);
            Row g = sheet.createRow(0);
            int c0 = 27;
            g.createCell(c0).setCellValue("《光学投产-DP");
            g.createCell(c0 + 1).setCellValue("光学投产");
            g.createCell(c0 + 2).setCellValue("光学投产-DP》");
            DemandSummaryBomGroupRowNormalizer.normalize(sheet, 1, c0);
            assertEquals(BnDemandSummaryValues.GROUP_OPTICAL_DP, text(g, c0));
            assertEquals(BnDemandSummaryValues.GROUP_OPTICAL_DP, text(g, c0 + 1));
            assertEquals(BnDemandSummaryValues.GROUP_OPTICAL_DP, text(g, c0 + 2));
        }
    }

    @Test
    void normalizesBottleneckSpan() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet(DemandSummaryLayout.UPLOAD_SHEET_RD_BOM);
            Row g = sheet.createRow(0);
            int c0 = 40;
            g.createCell(c0).setCellValue("《瓶颈物料");
            g.createCell(c0 + 1).setCellValue("瓶颈物料");
            g.createCell(c0 + 2).setCellValue("瓶颈物料》");
            DemandSummaryBomGroupRowNormalizer.normalize(sheet, 1, c0);
            assertEquals(BnDemandSummaryValues.GROUP_BN_ALLOC, text(g, c0));
            assertEquals(BnDemandSummaryValues.GROUP_BN_ALLOC, text(g, c0 + 1));
            assertEquals(BnDemandSummaryValues.GROUP_BN_ALLOC, text(g, c0 + 2));
        }
    }

    @Test
    void markerOnLastFixedColStillFillsMonthColumns() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet(DemandSummaryLayout.UPLOAD_SHEET_RD_BOM);
            Row g = sheet.createRow(0);
            g.createCell(25).setCellValue("光学投产-DP》");
            g.createCell(99).setCellValue("《光学投产-DP");
            g.createCell(100).setCellValue("瓶颈物料》");
            DemandSummaryBomGroupRowNormalizer.normalize(sheet, 1, 27);
            assertEquals("光学投产-DP》", text(g, 25));
            assertEquals(BnDemandSummaryValues.GROUP_OPTICAL_DP, text(g, 26));
            assertEquals(BnDemandSummaryValues.GROUP_OPTICAL_DP, text(g, 38));
            assertEquals(BnDemandSummaryValues.GROUP_BN_ALLOC, text(g, 100));
        }
    }

    @Test
    void normalizeLabelMapsDecorativeHeaders() {
        assertEquals(BnDemandSummaryValues.GROUP_OPTICAL_DP,
                DemandSummaryBomGroupRowNormalizer.normalizeLabel("光学投产-DP 周》"));
        assertEquals(BnDemandSummaryValues.GROUP_BN_ALLOC,
                DemandSummaryBomGroupRowNormalizer.normalizeLabel("《瓶颈物料"));
        assertTrue(DemandSummaryBomGroupRowNormalizer.matchesOpticalKeyword("光学投产-DP》"));
        assertEquals("", DemandSummaryBomGroupRowNormalizer.normalizeLabel("1A"));
        assertTrue(DemandSummaryBomGroupRowNormalizer.shouldAdvanceCarryGroup("《光学投产-DP", BnDemandSummaryValues.GROUP_OPTICAL_DP));
        assertTrue(!DemandSummaryBomGroupRowNormalizer.shouldAdvanceCarryGroup("光学投产-DP》", BnDemandSummaryValues.GROUP_OPTICAL_DP));
    }

    private static String text(Row row, int col0) {
        return row.getCell(col0).getStringCellValue();
    }
}