package com.poi.modelprodsales;

import com.poi.modelprodsales.integrate.ModelProdSalesBundleWeekFactIndex;
import com.poi.modelprodsales.integrate.ModelProdSalesCellReader;
import com.poi.modelprodsales.integrate.ModelProdSalesIntegrateEngine;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFRichTextString;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 自建样例数据验证：模板文案、第三步校验、销售按厂落位、A–R 合并。
 * 产物写入 {@code d:/report/_bn_debug/mps_self_verify/}。
 */
class ModelProdSalesSelfVerifyManualTest {

    private static final YearMonth YM = YearMonth.of(2026, 8);
    private static final List<Integer> YEARS =
            ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(YM);
    private static final Path OUT = Paths.get("d:/report/_bn_debug/mps_self_verify");

    @AfterEach
    void cleanup() {
        ModelProdSalesLayout.clearPeriodAnchor();
        ModelProdSalesCellReader.clearCaches();
        ModelProdSalesBundleWeekFactIndex.clearCache();
    }

    @Test
    void selfVerify_allScenarios() throws Exception {
        Files.createDirectories(OUT);
        ModelProdSalesLayout.setPeriodAnchor(YM);

        verifyTemplateLabelAndRichText();
        verifySalesLandsOnTaggedPlantOnly();
        verifyValidateRules();
        verifyMergeSameAR();

        System.out.println("==== SELF-VERIFY PASSED, files in " + OUT.toAbsolutePath() + " ====");
    }

    private void verifyTemplateLabelAndRichText() throws Exception {
        System.out.println("\n[1] 模板：销售预测（需填写厂别）红字 + Optics/Module 周期橙字");
        Map<String, String> master = new LinkedHashMap<>();
        for (String h : ModelProdSalesConstants.PROJECT_INFO_HEADERS) {
            master.put(h, "");
        }
        master.put("项目号", "TV001");
        master.put("机种-DP/MRP", "机种TV");
        master.put("大机种", "大机种TV");
        master.put("客户", "客户TV");
        master.put("配置", "配置TV");
        master.put("量产PC", "1000-SZ");
        master.put("PIC版本", "PIC");

        byte[] pcs;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet s = wb.createSheet("PCS_DP_DETAIL");
            s.createRow(0).createCell(0).setCellValue("项目号");
            s.createRow(1).createCell(0).setCellValue("TV001");
            wb.write(bos);
            pcs = bos.toByteArray();
        }
        byte[] tpl = ModelProdSalesPersonalDateTemplateSupport.buildDateTemplateFromMasterRows(
                Collections.singletonList(master), pcs, null, YM).getBytes();
        Files.write(OUT.resolve("01_template.xlsx"), tpl);

        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(tpl, "tpl")) {
            Sheet sh = wb.getSheetAt(0);
            int hr = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            int bizCol = ModelProdSalesHeaderCatalog.fillBizCategoryColIndex();
            Cell sales = sh.getRow(hr + 1).getCell(bizCol);
            Cell opticsCycle = sh.getRow(hr + 1 + 4).getCell(bizCol);
            Cell moduleCycle = sh.getRow(hr + 1 + 5).getCell(bizCol);
            assertEquals("销售预测（需填写厂别）", sales.getStringCellValue());
            assertTrue(sales.getRichStringCellValue() instanceof XSSFRichTextString);
            XSSFRichTextString rich = (XSSFRichTextString) sales.getRichStringCellValue();
            assertTrue(rich.numFormattingRuns() >= 1, "「需填写厂别」应为红字富文本分段");
            assertTrue(opticsCycle.getStringCellValue().contains("Optics 周期"));
            assertTrue(moduleCycle.getStringCellValue().contains("Module 周期"));
            System.out.println("  OK template sales/cycle labels + rich text runs=" + rich.numFormattingRuns());
        }
    }

    private void verifySalesLandsOnTaggedPlantOnly() throws Exception {
        System.out.println("\n[2] 销售预测（1000）只落 1000，5000=0");
        byte[] bundle = buildBundle("销售预测（1000）", 1100, 500, 0.9, 0.8, true, true);
        Files.write(OUT.resolve("02_bundle_sales1000.xlsx"), bundle);

        ModelProdSalesIntegrateEngine engine = new ModelProdSalesIntegrateEngine();
        ModelProdSalesIntegrateResult result = engine.integrate(bundle, true, YEARS, false);
        Files.write(OUT.resolve("02_out_formula.xlsx"), result.getWorkbookBytes());

        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(result.getWorkbookBytes(), "out")) {
            Sheet p1000 = wb.getSheet("1000");
            Sheet p5000 = wb.getSheet("5000");
            assertNotNull(p1000);
            assertNotNull(p5000);
            String week = ModelProdSalesLayout.weekHeaderText(2026, 9, 0);
            double s1000 = evalItem(p1000, ModelProdSalesLayout.ITEM_SALES_FORECAST, week);
            double s5000 = evalItem(p5000, ModelProdSalesLayout.ITEM_SALES_FORECAST, week);
            assertEquals(1100.0, s1000, 0.6, "1000 销售应整额");
            assertEquals(0.0, s5000, 0.6, "5000 销售应为 0");
            System.out.println("  OK sales1000=" + s1000 + " sales5000=" + s5000);
        }
    }

    private void verifyValidateRules() throws Exception {
        System.out.println("\n[3] 校验：未填厂别 / 多厂别 / 瓶颈>DP 失败；模糊厂别通过");
        ModelProdSalesIntegrateEngine engine = new ModelProdSalesIntegrateEngine();

        IllegalArgumentException a = assertThrows(IllegalArgumentException.class, () ->
                engine.integrate(buildBundle("销售预测（需填写厂别）", 100, 10, 0.9, 0.8, true, false),
                        true, YEARS, false));
        assertTrue(a.getMessage().contains("厂别") || a.getMessage().contains("1000"), a.getMessage());
        System.out.println("  OK 未填厂别 → " + firstLine(a.getMessage()));

        IllegalArgumentException b = assertThrows(IllegalArgumentException.class, () ->
                engine.integrate(buildBundle("销售预测（1000/2000）", 100, 10, 0.9, 0.8, true, false),
                        true, YEARS, false));
        assertTrue(b.getMessage().contains("厂别") || b.getMessage().contains("唯一"), b.getMessage());
        System.out.println("  OK 多厂别 → " + firstLine(b.getMessage()));

        IllegalArgumentException c = assertThrows(IllegalArgumentException.class, () ->
                engine.integrate(buildBundle("销售预测（1000）", 100, 200, 0.9, 0.8, true, false),
                        true, YEARS, false));
        assertTrue(c.getMessage().contains("瓶颈") || c.getMessage().contains("投产计划"), c.getMessage());
        System.out.println("  OK 瓶颈>DP → " + firstLine(c.getMessage()));

        ModelProdSalesIntegrateResult ok = engine.integrate(
                buildBundle("销售预测（厂别1000-SZ）", 100, 50, 0.9, 0.8, true, false),
                true, YEARS, false);
        Files.write(OUT.resolve("03_ok_fuzzy1000.xlsx"), ok.getWorkbookBytes());
        assertTrue(ok.getWorkbookBytes().length > 1000);
        System.out.println("  OK 模糊「厂别1000-SZ」通过");
    }

    private void verifyMergeSameAR() throws Exception {
        System.out.println("\n[4] 同 A–R 两套合并：销售 SUM=300，厂别仅一块");
        List<String[]> all = new ArrayList<>();
        all.addAll(readDataRows(buildBundle("销售预测（1000）", 100, 40, 0.9, 0.8, true, false)));
        all.addAll(readDataRows(buildBundle("销售预测（1000）", 200, 40, 0.9, 0.8, true, false)));
        byte[] two = ModelProdSalesPersonalDateTemplateSupport.buildStyledFromDataRows(YM, all);
        Files.write(OUT.resolve("04_bundle_two_suites.xlsx"), two);

        ModelProdSalesIntegrateEngine engine = new ModelProdSalesIntegrateEngine();
        ModelProdSalesIntegrateResult result = engine.integrate(two, true, YEARS, false);
        Files.write(OUT.resolve("04_out_merged.xlsx"), result.getWorkbookBytes());

        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(result.getWorkbookBytes(), "merge")) {
            Sheet p1000 = wb.getSheet("1000");
            assertNotNull(p1000);
            int salesRows = 0;
            int itemCol = ModelProdSalesLayout.COL_ITEM;
            for (int r = ModelProdSalesLayout.ROW_DATA_START - 1; r <= p1000.getLastRowNum(); r++) {
                Row row = p1000.getRow(r);
                if (row == null || row.getCell(itemCol) == null) {
                    continue;
                }
                if ("销售预测".equals(row.getCell(itemCol).toString())) {
                    salesRows++;
                }
            }
            assertEquals(1, salesRows, "同 A–R 合并后销售预测应只有 1 块");
            String week = ModelProdSalesLayout.weekHeaderText(2026, 9, 0);
            double sales = evalItem(p1000, ModelProdSalesLayout.ITEM_SALES_FORECAST, week);
            assertEquals(300.0, sales, 0.6, "两套 100+200 合并");
            System.out.println("  OK salesRows=" + salesRows + " salesSum=" + sales);
        }
    }

    private static byte[] buildBundle(String salesBiz, double salesQty, double bnQty,
                                      double oy, double my, boolean plant1000, boolean plant5000)
            throws Exception {
        String[] cats = ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES.clone();
        cats[0] = salesBiz;
        List<String[]> rows = new ArrayList<>();
        for (String cat : cats) {
            String[] row = new String[ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS.length];
            row[2] = "1000-SZ";
            row[3] = "P001";
            row[7] = "大机种A";
            row[8] = "机种A";
            row[9] = "客户A";
            row[10] = "配置A";
            row[17] = "PIC";
            row[18] = cat;
            rows.add(row);
        }
        byte[] styled = ModelProdSalesPersonalDateTemplateSupport.buildStyledFromDataRows(YM, rows);
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(styled, "b");
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.getSheetAt(0);
            int headerRow0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            Row header = sheet.getRow(headerRow0);
            int firstDyn = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS.length;
            int dataStart = headerRow0 + 1;
            int bizCol = ModelProdSalesHeaderCatalog.fillBizCategoryColIndex();
            sheet.getRow(dataStart).getCell(bizCol).setCellValue(salesBiz);

            for (int m = 7; m <= 10; m++) {
                for (int wi = 0; wi < 4; wi++) {
                    String lab = ModelProdSalesLayout.weekHeaderText(2026, m, wi);
                    int col = findCol(header, firstDyn, lab);
                    if (col < 0) {
                        continue;
                    }
                    sheet.getRow(dataStart + 2).createCell(col).setCellValue(oy);
                    sheet.getRow(dataStart + 3).createCell(col).setCellValue(my);
                    sheet.getRow(dataStart + 4).createCell(col).setCellValue(4);
                    sheet.getRow(dataStart + 5).createCell(col).setCellValue(1);
                    if (plant1000) {
                        sheet.getRow(dataStart + 6).createCell(col).setCellValue(1.0);
                        sheet.getRow(dataStart + 10).createCell(col).setCellValue(1.0);
                    }
                    if (plant5000) {
                        sheet.getRow(dataStart + 8).createCell(col).setCellValue(1.0);
                        sheet.getRow(dataStart + 12).createCell(col).setCellValue(1.0);
                    }
                }
            }
            int sc = findCol(header, firstDyn, ModelProdSalesLayout.weekHeaderText(2026, 9, 0));
            assertTrue(sc >= 0, "缺 26/9/1");
            sheet.getRow(dataStart).createCell(sc).setCellValue(salesQty);
            sheet.getRow(dataStart + 1).createCell(sc).setCellValue(bnQty);
            wb.write(out);
            return out.toByteArray();
        }
    }

    private static List<String[]> readDataRows(byte[] xlsx) throws Exception {
        List<String[]> rows = new ArrayList<>();
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(xlsx, "r")) {
            Sheet sh = wb.getSheetAt(0);
            int hr = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            Row header = sh.getRow(hr);
            int lastCol = header.getLastCellNum();
            for (int r = hr + 1; r <= sh.getLastRowNum(); r++) {
                Row row = sh.getRow(r);
                if (row == null) {
                    continue;
                }
                String[] vals = new String[lastCol];
                for (int c = 0; c < lastCol; c++) {
                    Cell cell = row.getCell(c);
                    vals[c] = cell == null ? "" : ModelProdSalesCellReader.read(cell, wb);
                }
                rows.add(vals);
            }
        }
        return rows;
    }

    private static int findCol(Row header, int firstDyn, String label) {
        for (int c = firstDyn; c < header.getLastCellNum(); c++) {
            Cell cell = header.getCell(c);
            if (cell != null && label.equals(cell.getStringCellValue())) {
                return c;
            }
        }
        return -1;
    }

    private static double evalItem(Sheet sheet, int itemIdx, String weekLabel) {
        int row0 = ModelProdSalesLayout.ROW_DATA_START - 1 + itemIdx;
        int headerRow0 = ModelProdSalesLayout.ROW_HEADER - 1;
        Row hr = sheet.getRow(headerRow0);
        int weekCol = -1;
        for (int c = 0; c < hr.getLastCellNum(); c++) {
            Cell cell = hr.getCell(c);
            if (cell == null) {
                continue;
            }
            String t = ModelProdSalesCellReader.read(cell, sheet.getWorkbook());
            if (weekLabel.equals(t)) {
                weekCol = c;
                break;
            }
        }
        assertTrue(weekCol >= 0, "缺周列 " + weekLabel);
        Cell cell = sheet.getRow(row0).getCell(weekCol);
        assertNotNull(cell, "缺格 item=" + itemIdx + " " + weekLabel);
        if (cell.getCellType() == CellType.FORMULA) {
            FormulaEvaluator ev = sheet.getWorkbook().getCreationHelper().createFormulaEvaluator();
            org.apache.poi.ss.usermodel.CellValue cv = ev.evaluate(cell);
            if (cv.getCellType() == CellType.NUMERIC) {
                return cv.getNumberValue();
            }
            if (cv.getCellType() == CellType.STRING) {
                String s = cv.getStringValue();
                if (s == null || s.isBlank() || "-".equals(s)) {
                    return 0;
                }
                return Double.parseDouble(s);
            }
            return 0;
        }
        if (cell.getCellType() == CellType.NUMERIC) {
            return cell.getNumericCellValue();
        }
        return 0;
    }

    private static String firstLine(String s) {
        int i = s.indexOf('\n');
        return i < 0 ? s : s.substring(0, i);
    }
}
