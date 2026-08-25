package com.poi.workorder;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkOrderExcelExportServiceTest {

    @Test
    void formatPaintCopiesMergeFromMWithoutClearingOrderNo() throws Exception {
        WorkOrderExcelExportService service = new WorkOrderExcelExportService();
        List<WorkOrderBatchJobItemView> items = new ArrayList<>();
        items.add(item("KY1", row("p1"), row("p2"), row("p3")));
        items.add(item("KY2", row("q1"), row("q2"), row("q3")));

        ResponseEntity<byte[]> response = service.export("webFetch2", items, null, "t.xlsx");
        byte[] bytes = response.getBody();
        assertTrue(bytes != null && bytes.length > 0);

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            XSSFSheet sheet = wb.getSheet("导出内容");
            assertEquals("KY1", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("KY1", sheet.getRow(2).getCell(0).getStringCellValue());
            assertEquals("KY1", sheet.getRow(3).getCell(0).getStringCellValue());

            boolean foundA = false;
            boolean foundM = false;
            for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
                CellRangeAddress region = sheet.getMergedRegion(i);
                if (region.getFirstRow() == 1 && region.getLastRow() == 3 && region.getFirstColumn() == 0) {
                    foundA = true;
                }
                if (region.getFirstRow() == 1 && region.getLastRow() == 3 && region.getFirstColumn() == 12) {
                    foundM = true;
                }
            }
            assertTrue(foundM, "M 列应先合并");
            assertTrue(foundA, "格式刷后 A 列应带上 M 列的合并区域");

            sheet.removeMergedRegion(indexOf(sheet, 1, 3, 0));
            assertEquals("KY1", cellText(sheet.getRow(1).getCell(0)));
            assertEquals("KY1", cellText(sheet.getRow(2).getCell(0)));
            assertEquals("KY1", cellText(sheet.getRow(3).getCell(0)));
        }
    }

    private static int indexOf(XSSFSheet sheet, int firstRow, int lastRow, int col) {
        for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (region.getFirstRow() == firstRow && region.getLastRow() == lastRow && region.getFirstColumn() == col) {
                return i;
            }
        }
        throw new IllegalStateException("未找到合并区域");
    }

    private static String cellText(Cell cell) {
        return cell == null ? "" : cell.getStringCellValue();
    }

    private static WorkOrderBatchJobItemView item(String orderNo, Map<String, Object>... rows) {
        WorkOrderBatchJobItemView item = new WorkOrderBatchJobItemView();
        item.setOrderNo(orderNo);
        item.setFormId(1L);
        item.setSuccess(true);
        item.setRows(java.util.Arrays.asList(rows));
        return item;
    }

    private static Map<String, Object> row(String process) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("process", process);
        row.put("type", "主件");
        row.put("input", 0);
        row.put("output", 0);
        row.put("firstYield", 0);
        row.put("finalYield", 0);
        return row;
    }
}
