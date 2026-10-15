package com.pva.service;

import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PpXlsmInjectTest {

    @Test
    void injectProducesOpenableXlsm() throws Exception {
        try (Workbook wb = WorkbookFactory.create(true)) {
            wb.createSheet("投产明细（填写）");
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            wb.write(bos);
            byte[] xlsx = bos.toByteArray();
            byte[] vba = loadVba();
            org.junit.jupiter.api.Assumptions.assumeTrue(vba != null && vba.length > 0);
            byte[] xlsm = PvaInventoryXlsmExporter.injectPpProdDemandSubmit(xlsx, vba, 8);
            PvaInventoryXlsmExporter.assertValidXlsmPackage(xlsm);
            try (Workbook opened = WorkbookFactory.create(new ByteArrayInputStream(xlsm))) {
                assertTrue(opened.getNumberOfSheets() >= 1);
            }
            assertNotNull(xlsm);
            assertTrue(xlsm.length > xlsx.length);
        }
    }

    private static byte[] loadVba() throws Exception {
        try (java.io.InputStream in = PpXlsmInjectTest.class.getResourceAsStream("/templates/PP_ProdDemandSubmit.zip")) {
            if (in == null) {
                return null;
            }
            try (java.util.zip.ZipInputStream zis = new java.util.zip.ZipInputStream(in)) {
                java.util.zip.ZipEntry e;
                while ((e = zis.getNextEntry()) != null) {
                    if ("xl/vbaProject.bin".equals(e.getName())) {
                        return zis.readAllBytes();
                    }
                }
            }
        }
        return null;
    }
}
