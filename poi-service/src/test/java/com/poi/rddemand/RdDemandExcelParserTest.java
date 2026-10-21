package com.poi.rddemand;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RdDemandExcelParserTest {

    @Test
    void monthHeader_mmmYy_isNotExcelSerial() throws Exception {
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            XSSFSheet sheet = workbook.createSheet("物料需求 (RD)");
            Row header = sheet.createRow(1);
            Cell month = header.createCell(0);
            month.setCellValue(46419d);
            CellStyle monthStyle = workbook.createCellStyle();
            monthStyle.setDataFormat(workbook.getCreationHelper().createDataFormat()
                    .getFormat("[$-409]mmm\\-yy;@"));
            month.setCellStyle(monthStyle);

            Cell qtyHeader = header.createCell(1);
            qtyHeader.setCellValue("BOM料号");

            Row data = sheet.createRow(2);
            Cell qty = data.createCell(0);
            qty.setCellValue(33d);
            CellStyle qtyStyle = workbook.createCellStyle();
            qtyStyle.setDataFormat(workbook.getCreationHelper().createDataFormat().getFormat("#,##0"));
            qty.setCellStyle(qtyStyle);
            data.createCell(1).setCellValue("PN-1");

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            workbook.write(out);
            RdDemandExcelParser.ParsedWorkbook parsed = RdDemandExcelParser.parse(out.toByteArray());
            RdDemandExcelParser.ParsedSheet rd = parsed.sheets.get(0);
            assertEquals("Feb-27", rd.columns.get(0),
                    "format=" + month.getCellStyle().getDataFormatString());
            assertEquals("BOM料号", rd.columns.get(1));
            assertEquals("33", rd.rows.get(0).get("Feb-27"));
            assertFalse(rd.columns.get(0).contains("46419"));
        }
    }

    @Test
    void storedSerialHeaders_relabelConsecutiveMonthsOnly() {
        List<String> columns = Arrays.asList("BOM料号", "46419", "46447", "46478", "12345");
        Map<String, String> rename = RdDemandExcelParser.monthSerialHeaderRenames(columns);
        assertEquals("Feb-27", rename.get("46419"));
        assertEquals("Mar-27", rename.get("46447"));
        assertEquals("Apr-27", rename.get("46478"));
        assertFalse(rename.containsKey("12345"));
        assertFalse(rename.containsKey("BOM料号"));

        Map<String, String> row = new LinkedHashMap<>();
        row.put("BOM料号", "PN-1");
        row.put("46419", "12");
        row.put("12345", "9");
        Map<String, String> labeled = RdDemandExcelParser.renameRowKeys(row, rename);
        assertEquals("12", labeled.get("Feb-27"));
        assertEquals("9", labeled.get("12345"));
        assertTrue(RdDemandExcelParser.isDateLikeFormat("[$-409]mmm\\-yy;@"));
        assertFalse(RdDemandExcelParser.isDateLikeFormat("#,##0"));
    }
}
