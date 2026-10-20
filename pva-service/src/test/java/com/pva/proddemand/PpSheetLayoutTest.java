package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PpSheetLayoutTest {

    @Test
    void resolvesPcAtColumnCWhenOnlyTwoJoinColumns() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("detail");
            Row header = sheet.createRow(2);
            header.createCell(0).setCellValue("产品线A");
            header.createCell(1).setCellValue("产品线B");
            header.createCell(2).setCellValue("PC");
            header.createCell(3).setCellValue("产品组");
            header.createCell(4).setCellValue("PM");
            header.createCell(5).setCellValue("项目名称");
            header.createCell(6).setCellValue("项目代码");
            header.createCell(7).setCellValue("批量");
            header.createCell(8).setCellValue("线别");
            header.createCell(9).setCellValue("制程");
            header.createCell(10).setCellValue("制程细分");
            header.createCell(11).setCellValue("优先级");
            header.createCell(12).setCellValue("Item");

            PpSheetLayout layout = PpSheetLayout.forYieldOrDetailHeader(header);
            assertEquals(2, layout.pcCol);
            assertEquals(12, layout.itemCol);
            assertEquals(1, layout.joinColEnd);
        }
    }
}
