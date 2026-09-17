package com.pva.bottleneck;

import com.pva.excel.PvaExcelBytes;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class BnPythonWorkbookTest {

    @Test
    void loadDlpUploadBytesLikePvaImport() throws Exception {
        Path source = Paths.get("C:/Users/eva.zhan/Downloads/20260906 瓶颈表 新~.xlsx");
        assumeTrue(Files.isRegularFile(source), "skip: sample xlsx missing");
        byte[] poiBytes = PvaExcelBytes.loadExcelBytes(source);
        assertTrue(PvaExcelBytes.hasZipMagic(poiBytes));
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(poiBytes))) {
            assertTrue(wb.getSheet("投产计划") != null || wb.getNumberOfSheets() > 0);
        }
    }
}
