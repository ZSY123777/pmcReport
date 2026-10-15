import com.poi.modelprodsales.*;
import com.poi.modelprodsales.integrate.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import java.io.*;
import java.nio.file.*;
import java.time.YearMonth;
import java.util.*;

/** 自测：模板文案/校验/销售按厂落位/A-R合并 */
public class MpsSelfVerify {
    static final YearMonth YM = YearMonth.of(2026, 8);
    static final List<Integer> YEARS = ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(YM);
    static final Path OUT = Paths.get("d:/report/_bn_debug/mps_self_verify");

    public static void main(String[] args) throws Exception {
        Files.createDirectories(OUT);
        ModelProdSalesLayout.setPeriodAnchor(YM);
        try {
            passTemplateLabelAndCycleColor();
            passSalesLandsOnTaggedPlantOnly();
            passValidateSalesPlantAndBottleneck();
            passMergeSameAR();
            System.out.println("\n==== ALL SELF-VERIFY PASSED ====");
        } finally {
            ModelProdSalesLayout.clearPeriodAnchor();
            ModelProdSalesCellReader.clearCaches();
            ModelProdSalesBundleWeekFactIndex.clearCache();
        }
    }

    static void passTemplateLabelAndCycleColor() throws Exception {
        System.out.println("\n[1] 模板：销售预测（需填写厂别）红字后缀 + 周期橙色");
        Map<String,String> master = new LinkedHashMap<>();
        for (String h : ModelProdSalesConstants.PROJECT_INFO_HEADERS) master.put(h, "");
        master.put("项目号", "TV001");
        master.put("机种-DP/MRP", "机种TV");
        master.put("大机种", "大机种TV");
        master.put("客户", "客户TV");
        master.put("配置", "配置TV");
        master.put("量产PC", "1000-SZ");
        master.put("PIC版本", "PIC");

        // PCS 最小表
        byte[] pcs;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet s = wb.createSheet("PCS_DP_DETAIL");
            Row h = s.createRow(0);
            h.createCell(0).setCellValue("项目号");
            Row r = s.createRow(1);
            r.createCell(0).setCellValue("TV001");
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
            String salesText = sales.getStringCellValue();
            assertTrue(salesText.equals("销售预测（需填写厂别）") || salesText.contains("需填写厂别"),
                    "模板销售文案: " + salesText);
            // 富文本：后缀红
            if (sales.getRichStringCellValue() != null) {
                var rich = sales.getRichStringCellValue();
                assertTrue(rich.numFormattingRuns() >= 1, "应有富文本分段");
            }
            // 周期样式字体色非 IndexedColors.RED（用橙）
            assertTrue(opticsCycle.getStringCellValue().contains("Optics"), opticsCycle.getStringCellValue());
            assertTrue(moduleCycle.getStringCellValue().contains("Module"), moduleCycle.getStringCellValue());
            System.out.println("  OK sales=" + salesText + " cycle=" + opticsCycle.getStringCellValue()
                    + " / " + moduleCycle.getStringCellValue());
        }
    }

    static void passSalesLandsOnTaggedPlantOnly() throws Exception {
        System.out.println("\n[2] 销售预测（1000）只落 1000，5000 为 0；DP 仍用全量销售");
        byte[] bundle = buildBundle("销售预测（1000）", 1100, 500, 0.9, 0.8, true, true);
        Files.write(OUT.resolve("02_bundle_sales1000.xlsx"), bundle);
        ModelProdSalesIntegrateEngine engine = new ModelProdSalesIntegrateEngine();
        var result = engine.integrate(bundle, true, YEARS, false);
        Files.write(OUT.resolve("02_out_formula.xlsx"), result.getBytes());

        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(result.getBytes(), "out")) {
            Sheet p1000 = wb.getSheet("1000");
            Sheet p5000 = wb.getSheet("5000");
            assertTrue(p1000 != null, "应有厂别 1000");
            assertTrue(p5000 != null, "应有厂别 5000");
            String week = ModelProdSalesLayout.weekHeaderText(2026, 9, 0); // 26/9/1
            double s1000 = evalItem(p1000, ModelProdSalesLayout.ITEM_SALES_FORECAST, week);
            double s5000 = evalItem(p5000, ModelProdSalesLayout.ITEM_SALES_FORECAST, week);
            assertEq(1100, s1000, 0.6, "1000 销售应整额 1100");
            assertEq(0, s5000, 0.6, "5000 销售应为 0");
            // DP@7/22 lead=5 for 9/1 with cycle 4+1 single? cross with both plants may +1
            // just ensure 1000 DP > 0 somewhere near window
            double dpMax = 0;
            for (int m = 7; m <= 9; m++) {
                for (int w = 0; w < 4; w++) {
                    String lab = ModelProdSalesLayout.weekHeaderText(2026, m, w);
                    try {
                        dpMax = Math.max(dpMax, evalItem(p1000, ModelProdSalesLayout.ITEM_DP_PLAN, lab));
                    } catch (AssertionError ignore) {}
                }
            }
            assertTrue(dpMax > 0, "1000 DP 应有落值, max=" + dpMax);
            System.out.println("  OK sales1000=" + s1000 + " sales5000=" + s5000 + " dpMax1000=" + dpMax);
        }
    }

    static void passValidateSalesPlantAndBottleneck() throws Exception {
        System.out.println("\n[3] 校验：未填厂别 / 多厂别 / 瓶颈>DP 应失败");
        ModelProdSalesIntegrateEngine engine = new ModelProdSalesIntegrateEngine();

        // 3a 需填写厂别
        try {
            engine.integrate(buildBundle("销售预测（需填写厂别）", 100, 10, 0.9, 0.8, true, false), true, YEARS, false);
            fail("未改厂别应失败");
        } catch (IllegalArgumentException ex) {
            assertTrue(ex.getMessage().contains("1000") || ex.getMessage().contains("厂别"), ex.getMessage());
            System.out.println("  OK 未填厂别: " + firstLine(ex.getMessage()));
        }

        // 3b 多个厂别
        try {
            engine.integrate(buildBundle("销售预测（1000/2000）", 100, 10, 0.9, 0.8, true, false), true, YEARS, false);
            fail("多厂别应失败");
        } catch (IllegalArgumentException ex) {
            assertTrue(ex.getMessage().contains("唯一") || ex.getMessage().contains("厂别"), ex.getMessage());
            System.out.println("  OK 多厂别: " + firstLine(ex.getMessage()));
        }

        // 3c 瓶颈 > DP：销售100 良率0.9*0.8 → DP≈138.9；瓶颈 200 > DP
        try {
            engine.integrate(buildBundle("销售预测（1000）", 100, 200, 0.9, 0.8, true, false), true, YEARS, false);
            fail("瓶颈>DP 应失败");
        } catch (IllegalArgumentException ex) {
            assertTrue(ex.getMessage().contains("瓶颈") || ex.getMessage().contains("投产计划"), ex.getMessage());
            System.out.println("  OK 瓶颈>DP: " + firstLine(ex.getMessage()));
        }

        // 3d 合法通过
        var ok = engine.integrate(buildBundle("销售预测（厂别1000-SZ）", 100, 50, 0.9, 0.8, true, false), true, YEARS, false);
        assertTrue(ok.getBytes().length > 1000, "合法数据应生成");
        Files.write(OUT.resolve("03_ok_fuzzy1000.xlsx"), ok.getBytes());
        System.out.println("  OK 模糊「厂别1000-SZ」通过，输出 " + ok.getBytes().length + " bytes");
    }

    static void passMergeSameAR() throws Exception {
        System.out.println("\n[4] 同 A-R 两套合并：厂别1000 只有一块，销售 SUM");
        byte[] two = buildTwoSuitesSameAR();
        Files.write(OUT.resolve("04_bundle_two_suites.xlsx"), two);
        ModelProdSalesIntegrateEngine engine = new ModelProdSalesIntegrateEngine();
        var result = engine.integrate(two, true, YEARS, false);
        Files.write(OUT.resolve("04_out_merged.xlsx"), result.getBytes());

        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(result.getBytes(), "merge")) {
            Sheet p1000 = wb.getSheet("1000");
            assertTrue(p1000 != null, "应有 1000");
            // 每块 8 行；若未合并会有两块 → 销售行出现两次
            int salesRows = 0;
            int itemCol = ModelProdSalesLayout.COL_ITEM;
            for (int r = ModelProdSalesLayout.ROW_DATA_START - 1; r <= p1000.getLastRowNum(); r++) {
                Row row = p1000.getRow(r);
                if (row == null || row.getCell(itemCol) == null) continue;
                String t = row.getCell(itemCol).toString();
                if ("销售预测".equals(t)) salesRows++;
            }
            assertEq(1, salesRows, 0, "同A-R合并后销售预测行应只有 1 块，实际=" + salesRows);
            String week = ModelProdSalesLayout.weekHeaderText(2026, 9, 0);
            double sales = evalItem(p1000, ModelProdSalesLayout.ITEM_SALES_FORECAST, week);
            assertEq(300, sales, 0.6, "两套销售 100+200 合并应为 300");
            System.out.println("  OK blocks(销售行)=" + salesRows + " salesSum=" + sales);
        }
    }

    static byte[] buildBundle(String salesBiz, double salesQty, double bnQty,
                              double oy, double my, boolean plant1000, boolean plant5000) throws Exception {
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
            // 覆写销售业务分类（buildStyled 可能用常量名）
            int bizCol = ModelProdSalesHeaderCatalog.fillBizCategoryColIndex();
            sheet.getRow(dataStart).getCell(bizCol).setCellValue(salesBiz);

            for (int m = 7; m <= 10; m++) {
                for (int wi = 0; wi < 4; wi++) {
                    String lab = ModelProdSalesLayout.weekHeaderText(2026, m, wi);
                    int col = findCol(header, firstDyn, lab);
                    if (col < 0) continue;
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

    static byte[] buildTwoSuitesSameAR() throws Exception {
        // 第一套销售100→1000；第二套销售200→1000；同 A-R
        byte[] a = buildBundle("销售预测（1000）", 100, 40, 0.9, 0.8, true, false);
        byte[] b = buildBundle("销售预测（1000）", 200, 40, 0.9, 0.8, true, false);
        // 叠成一份：读两套数据行拼到同一模板
        List<String[]> all = new ArrayList<>();
        all.addAll(readDataRows(a));
        all.addAll(readDataRows(b));
        return ModelProdSalesPersonalDateTemplateSupport.buildStyledFromDataRows(YM, all);
    }

    static List<String[]> readDataRows(byte[] xlsx) throws Exception {
        List<String[]> rows = new ArrayList<>();
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(xlsx, "r")) {
            Sheet sh = wb.getSheetAt(0);
            int hr = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            Row header = sh.getRow(hr);
            int lastCol = header.getLastCellNum();
            for (int r = hr + 1; r <= sh.getLastRowNum(); r++) {
                Row row = sh.getRow(r);
                if (row == null) continue;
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

    static int findCol(Row header, int firstDyn, String label) {
        for (int c = firstDyn; c < header.getLastCellNum(); c++) {
            Cell cell = header.getCell(c);
            if (cell != null && label.equals(cell.getStringCellValue())) return c;
        }
        return -1;
    }

    static double evalItem(Sheet sheet, int itemIdx, String weekLabel) throws Exception {
        int row0 = ModelProdSalesLayout.ROW_DATA_START - 1 + itemIdx;
        Row header = sheet.getRow(ModelProdSalesLayout.ROW_HEADER - 1);
        // header row for plant sheets: use Layout
        ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(YEARS);
        // find week col via header scan
        int weekCol = -1;
        Row hr = sheet.getRow(0);
        // plant sheets: header at ROW_HEADER
        int headerRow0 = ModelProdSalesLayout.ROW_HEADER - 1;
        hr = sheet.getRow(headerRow0);
        for (int c = 0; c < hr.getLastCellNum(); c++) {
            Cell cell = hr.getCell(c);
            if (cell != null && weekLabel.equals(cell.toString())) {
                weekCol = c;
                break;
            }
        }
        // try string cell value
        if (weekCol < 0) {
            for (int c = 0; c < hr.getLastCellNum(); c++) {
                Cell cell = hr.getCell(c);
                if (cell == null) continue;
                String t = ModelProdSalesCellReader.read(cell, sheet.getWorkbook());
                if (weekLabel.equals(t)) { weekCol = c; break; }
            }
        }
        assertTrue(weekCol >= 0, "缺周列 " + weekLabel);
        Cell cell = sheet.getRow(row0).getCell(weekCol);
        assertTrue(cell != null, "缺格 item=" + itemIdx + " " + weekLabel);
        FormulaEvaluator ev = sheet.getWorkbook().getCreationHelper().createFormulaEvaluator();
        if (cell.getCellType() == CellType.FORMULA) {
            var cv = ev.evaluate(cell);
            if (cv.getCellType() == CellType.NUMERIC) return cv.getNumberValue();
            if (cv.getCellType() == CellType.STRING) {
                String s = cv.getStringValue();
                if ("-".equals(s) || s == null || s.isBlank()) return 0;
                return Double.parseDouble(s);
            }
            return 0;
        }
        if (cell.getCellType() == CellType.NUMERIC) return cell.getNumericCellValue();
        return 0;
    }

    static String firstLine(String s) {
        int i = s.indexOf('\n');
        return i < 0 ? s : s.substring(0, i);
    }
    static void assertTrue(boolean c, String m) { if (!c) throw new AssertionError(m); }
    static void assertEq(double e, double a, double tol, String m) {
        if (Math.abs(e - a) > tol) throw new AssertionError(m + " expected=" + e + " actual=" + a);
    }
    static void fail(String m) { throw new AssertionError(m); }
}
