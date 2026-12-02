package com.pva.service;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArrivalPlanProcurementRowGuardTest {

    private static final String SHEET = "RD瓶颈（汇总)";
    private final ArrivalPlanImportService importService = new ArrivalPlanImportService();

    @Test
    void rejectsMiddleArrivalInsertByPartNo() throws Exception {
        byte[] baseline = arrivalPair(false);
        byte[] edited = arrivalPair(true);
        List<Map<String, Object>> hits = importService.probeProcurementNewRows(
                baseline, baseline, edited, "战思宇", SHEET);
        assertEquals(1, hits.size());
        assertTrue(String.valueOf(hits.get(0).get("message")).contains("料号"),
                hits.get(0).get("message").toString());
        assertTrue(String.valueOf(hits.get(0).get("message")).contains("禁止新增到料行"),
                hits.get(0).get("message").toString());
    }

  /** 只在第 3 行多出一条到料计划行（模拟原 31 行插行）。 */
    private static byte[] arrivalPair(boolean extraArrivalRow) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet s = wb.createSheet(SHEET);
            Row h = s.createRow(0);
            h.createCell(0).setCellValue("机种");
            h.createCell(1).setCellValue("料号");
            h.createCell(2).setCellValue("采购");
            Row g1 = s.createRow(1);
            g1.createCell(0).setCellValue("总需求");
            g1.createCell(1).setCellValue("160-2297");
            g1.createCell(2).setCellValue("战思宇");
            Row arr = s.createRow(2);
            arr.createCell(0).setCellValue("到料计划160-2297");
            arr.createCell(2).setCellValue("战思宇");
            if (extraArrivalRow) {
                Row ins = s.createRow(3);
                ins.createCell(0).setCellValue("到料计划160-2297");
                ins.createCell(2).setCellValue("战思宇");
            }
            return bytes(wb);
        }
    }

    private static byte[] bytes(XSSFWorkbook wb) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        wb.write(out);
        return out.toByteArray();
    }
}