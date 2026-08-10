package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class BottleneckSheetResolverInternalSheetTest {

    @Test
    void removeInternalSheets_stripsOpLogAndUserTemplate() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            wb.createSheet("投产计划");
            wb.createSheet(BottleneckConstants.USER_SHEET_NAME);
            wb.createSheet(BottleneckConstants.OP_LOG_SHEET_NAME);
            wb.createSheet("504-2699");

            BottleneckSheetResolver.removeInternalSheets(wb);

            assertEquals(2, wb.getNumberOfSheets());
            assertNull(wb.getSheet(BottleneckConstants.USER_SHEET_NAME));
            assertNull(wb.getSheet(BottleneckConstants.OP_LOG_SHEET_NAME));
        }
    }

    @Test
    void isInternalSheet_detectsMarkerSheets() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet user = wb.createSheet("配置");
            BottleneckExcelUtils.setCellString(user, 0, 25, BottleneckConstants.USER_CLIENT_MARKER);
            Sheet log = wb.createSheet("日志");
            BottleneckExcelUtils.setCellString(log, 0, BottleneckConstants.OP_LOG_MARKER_COL - 1,
                    BottleneckConstants.OP_LOG_SHEET_MARKER);

            assertEquals(true, BottleneckSheetResolver.isInternalSheet(user));
            assertEquals(true, BottleneckSheetResolver.isInternalSheet(log));
            assertEquals(false, BottleneckSheetResolver.isInternalSheet(wb.createSheet("BOM清单")));
        }
    }
}
