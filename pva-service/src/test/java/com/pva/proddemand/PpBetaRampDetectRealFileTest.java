package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** 用真实上传文件校验：Beta~Ramp 项目表能被识别并解析出周期列。 */
class PpBetaRampDetectRealFileTest {

    private static final String[] CANDIDATES = {
            "C:/Users/eva.zhan/Downloads/2026投产需求计划11.12.xlsx",
            "C:/Users/eva.zhan/Downloads/2026投产需求计划 11.12.xlsx"
    };

    @Test
    void betaRampSheetDetectedAndParsed() throws Exception {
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
            List<Sheet> sheets = invokeDetect(wb);
            System.out.println("projectSheets=" + sheets.size());
            for (Sheet s : sheets) {
                System.out.println("  sheet=" + s.getSheetName());
            }
            assertTrue(!sheets.isEmpty(), "Beta~Ramp sheet not detected");

            Sheet beta = null;
            for (Sheet s : sheets) {
                if (s.getSheetName().contains("Beta")) {
                    beta = s;
                }
            }
            assertTrue(beta != null, "Beta~Ramp sheet missing from detected list");

            Row header = beta.getRow(0);
            PpSheetLayout layout = PpSheetLayout.forBetaHeader(header);
            List<PpPeriodHeader> periods = PpPeriodHeader.listImportWeeks(beta, 1, layout.itemCol + 1);
            System.out.println("beta itemCol=" + layout.itemCol + " periods=" + periods.size());
            if (!periods.isEmpty()) {
                System.out.println("beta first=" + periods.get(0).colNo + "/" + PpPeriodHeader.weekLabel(periods.get(0)));
            }
            assertTrue(!periods.isEmpty(), "beta periods empty");
        }
    }

    /** 通过反射调用包内私有方法，避免为测试放宽可见性。 */
    @SuppressWarnings("unchecked")
    private static List<Sheet> invokeDetect(Workbook wb) throws Exception {
        java.lang.reflect.Method m = PpProdDemandImporter.class
                .getDeclaredMethod("detectProjectSheets", Workbook.class);
        m.setAccessible(true);
        return (List<Sheet>) m.invoke(null, wb);
    }
}