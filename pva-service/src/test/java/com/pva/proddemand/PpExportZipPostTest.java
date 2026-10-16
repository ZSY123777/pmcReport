package com.pva.proddemand;

import com.pva.excel.PvaExcelBytes;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@SpringBootTest
class PpExportZipPostTest {

    @Autowired
    private PpBundledTemplate bundledTemplate;

    @Test
    void exportWorkbookOpensWithoutSharedFormulaSi() throws Exception {
        Path templateCopy = bundledTemplate.openWritableCopy();
        assumeTrue(templateCopy.toFile().isFile());
        byte[] raw;
        try (InputStream in = PvaExcelBytes.openExcelStream(templateCopy);
             Workbook wb = WorkbookFactory.create(in);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            wb.write(out);
            raw = out.toByteArray();
        }
        byte[] fixed = PpExportZipPost.finish(raw);
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(fixed))) {
            assertTrue(wb.getNumberOfSheets() > 0);
        }
        assertFalse(PpExportZipPost.containsSharedFormulaRef(fixed),
                "export zip should expand shared formula si= refs");
    }
}
