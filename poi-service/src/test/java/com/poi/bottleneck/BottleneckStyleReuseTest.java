package com.poi.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 集成时大量贴料号块须复用模板 CellStyle，不能每格 createCellStyle。
 */
class BottleneckStyleReuseTest {

    @AfterEach
    void tearDown() {
        BottleneckExcelUtils.clearStyleCaches();
    }

    @Test
    void copyLayoutEmbedRangeReusesStylesWithinWorkbook() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet layout = wb.createSheet("用户端模板");
            Sheet out = wb.createSheet("OUT");
            int embedCol = BottleneckConstants.LAYOUT_EMBED_COL - 1;
            int embedRow = BottleneckConstants.LAYOUT_EMBED_ROW - 1;
            for (int r = 0; r < 5; r++) {
                Row row = layout.createRow(embedRow + r);
                for (int c = 0; c < 10; c++) {
                    Cell cell = row.createCell(embedCol + c);
                    CellStyle st = wb.createCellStyle();
                    st.setDataFormat((short) (r % 3));
                    cell.setCellStyle(st);
                }
            }
            int stylesBefore = wb.getStylesSource().getNumCellStyles();
            for (int block = 0; block < 200; block++) {
                int destRow = BottleneckConstants.OUT_ROW_DATA_START + block * BottleneckConstants.BLOCK_SIZE;
                BottleneckExcelUtils.copyLayoutEmbedRange(layout, out,
                        BottleneckConstants.ROW_DATA_START, 1,
                        BottleneckConstants.ROW_DATA_START + BottleneckConstants.BLOCK_SIZE - 1, 10,
                        destRow, 1, wb, false, true);
            }
            int stylesAfter = wb.getStylesSource().getNumCellStyles();
            int created = stylesAfter - stylesBefore;
            assertTrue(created < 50,
                    "200 料号块贴版式后新增样式应极少(复用模板)，实际新增=" + created
                            + " before=" + stylesBefore + " after=" + stylesAfter);
        }
    }
}
