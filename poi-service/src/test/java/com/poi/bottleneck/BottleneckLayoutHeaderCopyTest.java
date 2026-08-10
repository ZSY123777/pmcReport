package com.poi.bottleneck;

import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BottleneckLayoutHeaderCopyTest {

    @Test
    void headerCopySkipsEmbedFormulas() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet layout = wb.createSheet("用户端模板");
            Sheet out = wb.createSheet("out");
            int embedR = BottleneckExcelUtils.layoutRow(1) - 1;
            int embedC = BottleneckExcelUtils.layoutCol(19) - 1;
            BottleneckExcelUtils.setFormula(layout, embedR, embedC,
                    "=BottleneckPeriodSpanDays($S2)+IF(BottleneckIsPeriodHdr(OFFSET($S2,0,-1)),0,0)");
            BottleneckExcelUtils.setCellString(layout, embedR, embedC - 1, "天数");

            BottleneckExcelUtils.copyLayoutEmbedRange(layout, out,
                    1, 1, 2, 25, 1, 1, wb, true, false, false);

            assertFalse(BottleneckExcelUtils.isFormulaCell(out.getRow(0).getCell(18)),
                    "must not copy UDF formula from embed to output header");

            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            wb.write(bos);
            try (Workbook wb2 = WorkbookFactory.create(new ByteArrayInputStream(bos.toByteArray()))) {
                Sheet out2 = wb2.getSheet("out");
                assertFalse(BottleneckExcelUtils.isFormulaCell(out2.getRow(0).getCell(18)));
            }
        }
    }
}
