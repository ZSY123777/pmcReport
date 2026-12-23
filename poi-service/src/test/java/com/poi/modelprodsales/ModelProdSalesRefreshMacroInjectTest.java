package com.poi.modelprodsales;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesRefreshMacroInjectTest {

    private static final byte[] FAKE_BIN = "FAKE-REFRESH-VBA".getBytes(StandardCharsets.UTF_8);

    @Test
    void injectAddsRefreshMacrosAndRibbon() throws Exception {
        byte[] out = ModelProdSalesRefreshMacroInject.inject(buildXlsx(), FAKE_BIN);
        Map<String, byte[]> zip = readZip(out);

        assertArrayEquals(FAKE_BIN, zip.get("xl/vbaProject.bin"));
        String workbookXml = text(zip.get("xl/workbook.xml"));
        assertTrue(workbookXml.contains("name=\"MpsApiBase\""));
        assertTrue(workbookXml.contains(ModelProdSalesMacroLinks.LOCAL_BASE));
        String rev = ModelProdSalesMacroLinks.revisionOf(
                ModelProdSalesMacroLinks.sourceFor(ModelProdSalesMacroLinks.LOCAL_BASE));
        assertTrue(workbookXml.contains("name=\"MpsMacroRev\""));
        assertTrue(workbookXml.contains(rev));
        byte[] embedded = Files.readAllBytes(Paths.get(
                "src/main/resources/modelprodsales/vbaProject-refresh.bin"));
        String gbk = new String(embedded, "GBK");
        assertTrue(gbk.contains("并刷新"), "嵌进生成模板的宏应是当前源码");
        assertTrue(gbk.contains("公式转数值"), "注入宏应带公式转数值");
        assertTrue(gbk.contains("转换所选"), "公式转数值应能挑选要转换的表");
        assertTrue(!gbk.contains("产销配置表名"), "公式转数值不应再读产销配置表名");
        assertTrue(!gbk.contains("配置里有、这份工作簿没有的表"), "公式转数值不应再提示配置缺表");
        assertTrue(!gbk.contains("未逐条列出"), "生成模板不应再嵌逐格名单那一版宏");
        String contentTypes = text(zip.get("[Content_Types].xml"));
        assertTrue(contentTypes.contains("macroEnabled.main+xml"));
        assertTrue(contentTypes.contains("vbaProject.bin"));
        assertTrue(!zip.containsKey("customUI/customUI14.xml"));
        assertTrue(ModelProdSalesRefreshMacroInject.xlsmName("产销填写_12月.xlsx").endsWith(".xlsm"));
    }

    @Test
    void injectRealBinIntoPlantWorkbook() throws Exception {
        byte[] out = ModelProdSalesRefreshMacroInject.inject(samplePlantBook());
        Map<String, byte[]> zip = readZip(out);
        assertTrue(zip.get("xl/vbaProject.bin").length > 1000);
        assertTrue(text(zip.get("[Content_Types].xml")).contains("macroEnabled.main+xml"));
        assertTrue(!zip.containsKey("customUI/customUI14.xml"));
        Path dir = Paths.get("target");
        Files.createDirectories(dir);
        Files.write(dir.resolve("mps-refresh-smoke.xlsm"), out);
    }

    private static byte[] samplePlantBook() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet ws = wb.createSheet("1000");
            String[] heads = {"部门", "项目号", "类别", "2026-12", "26/12/1", "Total"};
            ws.createRow(13);
            for (int c = 0; c < heads.length; c++) {
                ws.getRow(13).createCell(c).setCellValue(heads[c]);
            }
            Sheet plant = ws;
            plant.getRow(13);
            writeRow(plant, 14, "量产", "P1", "销售预测", 4);
            writeRow(plant, 15, "量产", "P1", "PMC回复出货", 0);
            plant.getRow(15).createCell(3).setCellFormula("E16");
            plant.getRow(15).getCell(4).setCellFormula("4");
            writeRow(plant, 17, "量产", "P1", "瓶颈投产-物料", 7);
            writeRow(plant, 18, "量产", "P1", "投产-光学差异", 1);
            plant.getRow(18).createCell(3).setCellFormula("1");
            plant.getRow(14).createCell(5).setCellFormula("D15");
            Sheet proj = wb.createSheet("项目");
            proj.createRow(13).createCell(1).setCellValue("项目号");
            proj.getRow(13).createCell(2).setCellValue("业务分类");
            proj.getRow(13).createCell(4).setCellValue("26/12/1");
            proj.createRow(14).createCell(1).setCellValue("P1");
            proj.getRow(14).createCell(2).setCellValue("销售预测");
            proj.createRow(15).createCell(1).setCellValue("P1");
            proj.getRow(15).createCell(2).setCellValue("瓶颈物料");
            wb.write(bos);
            return bos.toByteArray();
        }
    }

    private static void writeRow(Sheet sheet, int row0, String dept, String project, String cat, double week) {
        if (sheet.getRow(row0) == null) {
            sheet.createRow(row0);
        }
        sheet.getRow(row0).createCell(0).setCellValue(dept);
        sheet.getRow(row0).createCell(1).setCellValue(project);
        sheet.getRow(row0).createCell(2).setCellValue(cat);
        sheet.getRow(row0).createCell(4).setCellValue(week);
    }

    private static byte[] buildXlsx() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            wb.createSheet("1000");
            wb.write(bos);
            return bos.toByteArray();
        }
    }

    private static Map<String, byte[]> readZip(byte[] zip) throws Exception {
        Map<String, byte[]> map = new LinkedHashMap<String, byte[]>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                if (!entry.isDirectory()) {
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    byte[] buf = new byte[1024];
                    int n;
                    while ((n = in.read(buf)) >= 0) {
                        if (n > 0) {
                            bos.write(buf, 0, n);
                        }
                    }
                    map.put(entry.getName(), bos.toByteArray());
                }
            }
        }
        return map;
    }

    private static String text(byte[] bytes) {
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
