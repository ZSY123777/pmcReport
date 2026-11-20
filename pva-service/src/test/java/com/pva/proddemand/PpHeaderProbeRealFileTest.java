package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** 用真实上传文件校验表头自动探测（文件不存在时跳过）。 */
class PpHeaderProbeRealFileTest {

    private static final String[] CANDIDATES = {
            "C:/Users/eva.zhan/Downloads/2026投产需求计划11.12.xlsx",
            "C:/Users/eva.zhan/Downloads/2026投产需求计划 11.12.xlsx"
    };

    @Test
    void realUploadFileHeaderRows() throws Exception {
        Path p = null;
        for (String c : CANDIDATES) {
            if (Files.isRegularFile(Path.of(c))) {
                p = Path.of(c);
                break;
            }
        }
        assumeTrue(p != null, "user file missing");
        byte[] raw;
        try {
            raw = com.pva.excel.PvaExcelBytes.loadExcelBytes(p);
        } catch (Exception ex) {
            assumeTrue(false, "cannot load user file (DLP?): " + ex.getMessage());
            return;
        }
        try (Workbook wb = WorkbookFactory.create(new java.io.ByteArrayInputStream(raw))) {
            Sheet detail = null;
            Sheet yield = null;
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                String n = wb.getSheetName(i);
                if (n.contains("投产明细") && n.contains("填写")) {
                    detail = wb.getSheetAt(i);
                }
                if (n.contains("良率")) {
                    yield = wb.getSheetAt(i);
                }
            }
            assertTrue(detail != null && yield != null, "sheet missing");

            int d = PpSheetHeaderProbe.findDetailHeaderRow1(detail);
            int y = PpSheetHeaderProbe.findYieldHeaderRow1(yield);
            System.out.println("detailHeaderRow=" + d + " yieldHeaderRow=" + y);
            assertTrue(d == 3, "detail header expected row 3 but " + d);
            assertTrue(y == 3, "yield header expected row 3 but " + y);

            PpSheetLayout dl = PpSheetLayout.forYieldOrDetailHeader(detail.getRow(d - 1));
            List<PpPeriodHeader> dp = PpPeriodHeader.listImportWeeks(detail, d, dl.itemCol + 1);
            PpSheetLayout yl = PpSheetLayout.forYieldOrDetailHeader(yield.getRow(y - 1));
            List<PpPeriodHeader> yp = PpPeriodHeader.listImportWeeks(yield, y, yl.itemCol + 2);
            System.out.println("detail itemCol=" + dl.itemCol + " periods=" + dp.size());
            System.out.println("yield itemCol=" + yl.itemCol + " periods=" + yp.size());
            if (!dp.isEmpty()) {
                System.out.println("detail first=" + dp.get(0).colNo + "/" + PpPeriodHeader.weekLabel(dp.get(0)));
            }
            if (!yp.isEmpty()) {
                System.out.println("yield first=" + yp.get(0).colNo + "/" + PpPeriodHeader.weekLabel(yp.get(0)));
            }
            assertTrue(!dp.isEmpty(), "detail periods empty");
            assertTrue(!yp.isEmpty(), "yield periods empty");
        }
    }
}