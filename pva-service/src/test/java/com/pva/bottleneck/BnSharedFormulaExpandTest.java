package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 公式登记 + zip 注入后不得残留共享公式或空 {@code <f/>}。 */
class BnSharedFormulaExpandTest {

    @Test
    void registryInjectProducesIndependentFormulas() throws Exception {
        byte[] bytes;
        BnTestExport.open();
        try (SXSSFWorkbook wb = new SXSSFWorkbook(50)) {
            Sheet sh = wb.createSheet("test");
            CellStyle style = wb.createCellStyle();
            for (int r = 1; r <= 30; r++) {
                for (int c = 1; c <= 10; c++) {
                    BnExportCells.formula(sh, r, c, "A1+" + c + "*" + r, style);
                }
            }
            bytes = BnTestExport.finish(wb, 0);
        } finally {
            BnTestExport.close();
        }
        int siCount = 0;
        int emptyF = 0;
        int normalF = 0;
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                if (!e.getName().endsWith(".xml")) {
                    continue;
                }
                String xml = new String(zis.readAllBytes(), StandardCharsets.UTF_8);
                if (xml.contains("si=\"")) {
                    siCount++;
                }
                if (xml.contains("<f/>")) {
                    emptyF++;
                }
                if (xml.contains("t=\"normal\"")) {
                    normalF++;
                }
            }
        }
        assertEquals(0, siCount);
        assertEquals(0, emptyF);
        assertEquals(1, normalF);
    }
}
