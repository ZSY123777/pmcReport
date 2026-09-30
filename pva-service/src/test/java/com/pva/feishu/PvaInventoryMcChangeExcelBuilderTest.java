package com.pva.feishu;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PvaInventoryMcChangeExcelBuilderTest {

    @Test
    void buildXlsx_writesMaterialProjectPcMcColumns() throws Exception {
        List<PvaInventoryProjectNotifyService.McTransferItem> items = new ArrayList<>();
        PvaInventoryProjectNotifyService.McTransferItem item =
                new PvaInventoryProjectNotifyService.McTransferItem();
        item.materialNo = "110-1009-4303";
        item.projectNo = "R00411";
        item.projectName = "ProjA";
        item.oldMc = "赵永晓";
        item.newMc = "孙静";
        item.pc = "张三";
        item.submitUser = "赵永晓";
        items.add(item);

        byte[] bytes = PvaInventoryMcChangeExcelBuilder.buildXlsx(items, "赵永晓");
        assertTrue(bytes.length > 0);

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet sheet = wb.getSheetAt(0);
            Row header = sheet.getRow(0);
            assertEquals("物料号", header.getCell(0).getStringCellValue());
            assertEquals("PC", header.getCell(5).getStringCellValue());
            Row data = sheet.getRow(1);
            assertEquals("110-1009-4303", data.getCell(0).getStringCellValue());
            assertEquals("R00411", data.getCell(1).getStringCellValue());
            assertEquals("张三", data.getCell(5).getStringCellValue());
        }
    }
}
