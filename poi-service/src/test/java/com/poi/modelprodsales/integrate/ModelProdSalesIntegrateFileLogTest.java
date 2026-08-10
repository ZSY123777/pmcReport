package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesIntegrateFileLogTest {

    @Test
    void integrateWritesDiagnosticLogWithSourceAndFormulas(@TempDir Path tempDir) throws Exception {
        String prev = System.getProperty("user.dir");
        try {
            System.setProperty("user.dir", tempDir.toString());

            byte[] source = buildMinimalSource();
            List<Integer> years = Arrays.asList(2026);
            ModelProdSalesIntegrateEngine engine = new ModelProdSalesIntegrateEngine();
            engine.integrate(source, true, years, false);

            Path latest = ModelProdSalesIntegrateFileLog.latestPath();
            assertTrue(Files.exists(latest), "应生成 latest 日志: " + latest);
            String text = Files.readString(latest);
            assertTrue(text.contains("源数据读取"), text);
            assertTrue(text.contains("制程周期解析"), text);
            assertTrue(text.contains("输出 Sheet"), text);
            assertTrue(text.contains("模块投入"), text);
            assertTrue(text.contains("模块产出"), text);
            assertTrue(text.contains("=IF"), text);
        } finally {
            if (prev != null) {
                System.setProperty("user.dir", prev);
            }
        }
    }

    private static byte[] buildMinimalSource() throws Exception {
        org.apache.poi.xssf.usermodel.XSSFWorkbook wb = new org.apache.poi.xssf.usermodel.XSSFWorkbook();

        org.apache.poi.xssf.usermodel.XSSFSheet plant = wb.createSheet(ModelProdSalesConstants.SHEET_PLANT_MASTER);
        org.apache.poi.ss.usermodel.Row pH = plant.createRow(0);
        pH.createCell(0).setCellValue("大机种");
        pH.createCell(1).setCellValue("机种-DP/MRP");
        pH.createCell(2).setCellValue("客户");
        pH.createCell(3).setCellValue("配置");
        pH.createCell(4).setCellValue("比例");
        pH.createCell(16).setCellValue("Jan-26");
        pH.createCell(20).setCellValue("26/3/1");
        pH.createCell(21).setCellValue("26/4/1");
        org.apache.poi.ss.usermodel.Row pD = plant.createRow(1);
        pD.createCell(0).setCellValue("M1");
        pD.createCell(1).setCellValue("DP1");
        pD.createCell(2).setCellValue("C1");
        pD.createCell(3).setCellValue("CFG1");
        pD.createCell(4).setCellValue("1000");
        pD.createCell(16).setCellValue(100);
        pD.createCell(20).setCellValue(5000);
        pD.createCell(21).setCellValue(5000);

        org.apache.poi.xssf.usermodel.XSSFSheet yield = wb.createSheet(ModelProdSalesConstants.SHEET_YIELD_CYCLE);
        org.apache.poi.ss.usermodel.Row yH = yield.createRow(0);
        yH.createCell(0).setCellValue("大机种");
        yH.createCell(1).setCellValue("机种-DP/MRP");
        yH.createCell(2).setCellValue("客户");
        yH.createCell(3).setCellValue("配置");
        yH.createCell(4).setCellValue("Item");
        yH.createCell(5).setCellValue("制程");
        yH.createCell(6).setCellValue("制程周期");
        yH.createCell(7).setCellValue("2026/3/1");
        yH.createCell(8).setCellValue("2026/4/1");
        yH.createCell(9).setCellValue("2026/5/1");
        org.apache.poi.ss.usermodel.Row yOpt = yield.createRow(1);
        yOpt.createCell(0).setCellValue("M1");
        yOpt.createCell(1).setCellValue("DP1");
        yOpt.createCell(2).setCellValue("C1");
        yOpt.createCell(3).setCellValue("CFG1");
        yOpt.createCell(4).setCellValue(ModelProdSalesConstants.YIELD_ITEM_LABEL);
        yOpt.createCell(5).setCellValue(ModelProdSalesConstants.PROCESS_OPTICAL);
        yOpt.createCell(6).setCellValue(-4);
        yOpt.createCell(7).setCellValue(0.8);
        yOpt.createCell(8).setCellValue(0.8);
        org.apache.poi.ss.usermodel.Row yMod = yield.createRow(2);
        yMod.createCell(0).setCellValue("M1");
        yMod.createCell(1).setCellValue("DP1");
        yMod.createCell(2).setCellValue("C1");
        yMod.createCell(3).setCellValue("CFG1");
        yMod.createCell(4).setCellValue(ModelProdSalesConstants.YIELD_ITEM_LABEL);
        yMod.createCell(5).setCellValue("模块");
        yMod.createCell(6).setCellValue(-4);
        yMod.createCell(8).setCellValue(0.8);
        yMod.createCell(9).setCellValue(0.8);

        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        wb.write(bos);
        wb.close();
        return bos.toByteArray();
    }
}
