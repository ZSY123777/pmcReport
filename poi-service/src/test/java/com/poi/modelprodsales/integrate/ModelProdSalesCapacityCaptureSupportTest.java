package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class ModelProdSalesCapacityCaptureSupportTest {

    @Test
    void readsKeyAndFillsOpticalAlias() {
        try (XSSFWorkbook source = new XSSFWorkbook(); XSSFWorkbook target = new XSSFWorkbook()) {
            Sheet plant = source.createSheet("1000");
            write(plant, 0, new String[] {
                    "项目号", "大机种", "机种-DP/MRP", "客户", "配置", "类别", "2026-11", "26/11/1"
            });
            write(plant, 1, new String[] {"P100", "大甲", "机种甲", "客户甲", "配置甲", "销售预测", "", ""});
            write(plant, 2, new String[] {"", "", "", "", "", "瓶颈投产-产能", "12", "3"});
            write(plant, 3, new String[] {"", "", "", "", "", "模块-产能", "8", "2"});
            write(plant, 4, new String[] {"P200", "大乙", "机种乙", "客户乙", "配置乙", "销售预测", "", ""});
            write(plant, 5, new String[] {"", "", "", "", "", "瓶颈投产-光学产能", "5", "1"});

            List<ModelProdSalesCapacityCaptureSupport.Captured> rows =
                    ModelProdSalesCapacityCaptureSupport.read(source);
            assertEquals(3, rows.size());
            assertEquals("P100", rows.get(0).projectNo);
            assertEquals("机种甲", rows.get(0).model);
            assertEquals("瓶颈投产-产能", rows.get(0).category);
            assertEquals("12", rows.get(0).months.get("2026-11"));
            assertEquals("3", rows.get(0).weeks.get("26/11/1"));
            assertEquals("模块-产能", rows.get(1).category);
            assertEquals("瓶颈投产-产能", rows.get(2).category);
            assertEquals("P200", rows.get(2).projectNo);

            Sheet dest = target.createSheet("1000");
            write(dest, 0, new String[] {
                    "项目号", "大机种", "机种-DP/MRP", "客户", "配置", "类别", "2026-11", "26/11/1"
            });
            write(dest, 1, new String[] {"P100", "大甲", "机种甲", "客户甲", "配置甲", "销售预测", "", ""});
            write(dest, 2, new String[] {"", "", "", "", "", "瓶颈投产-光学产能", "", ""});
            write(dest, 3, new String[] {"", "", "", "", "", "模块-产能", "", ""});
            write(dest, 4, new String[] {"P100", "大甲", "另一机种", "客户甲", "配置甲", "销售预测", "", ""});
            write(dest, 5, new String[] {"", "", "", "", "", "瓶颈投产-光学产能", "9", "9"});

            ModelProdSalesCapacityCaptureSupport.ApplyResult applied =
                    ModelProdSalesCapacityCaptureSupport.apply(target, rows);
            assertEquals(2, applied.written);
            assertEquals(2, applied.matchedRows);
            assertEquals(1, applied.missed.size());
            assertEquals("SUM(H3:H3)", dest.getRow(2).getCell(6).getCellFormula());
            assertEquals("3", ModelProdSalesCellReader.read(dest, 2, 7));
            assertEquals("SUM(H4:H4)", dest.getRow(3).getCell(6).getCellFormula());
            assertEquals("2", ModelProdSalesCellReader.read(dest, 3, 7));
            assertEquals("9", ModelProdSalesCellReader.read(dest, 5, 6));
        } catch (Exception ex) {
            throw new RuntimeException(ex);
        }
    }

    @Test
    void matchesOldOpticalNameAndModuleHyphen() {
        try (XSSFWorkbook target = new XSSFWorkbook()) {
            Sheet dest = target.createSheet("1000");
            write(dest, 0, new String[] {
                    "项目号", "大机种", "机种-DP/MRP", "客户", "配置", "类别", "2026-11", "26/11/1"
            });
            write(dest, 1, new String[] {"P100", "大甲", "机种甲", "客户甲", "配置甲", "销售预测", "", ""});
            write(dest, 2, new String[] {"", "", "", "", "", "瓶颈投产－光学产能", "", ""});
            write(dest, 3, new String[] {"", "", "", "", "", "模块－产能", "", ""});

            ModelProdSalesCapacityCaptureSupport.Captured optical = captured("瓶颈投产-光学产能", "6", "4");
            ModelProdSalesCapacityCaptureSupport.Captured module = captured("模块产能", "7", "5");
            ModelProdSalesCapacityCaptureSupport.ApplyResult applied =
                    ModelProdSalesCapacityCaptureSupport.apply(target, java.util.Arrays.asList(optical, module));
            assertEquals(2, applied.written);
            assertEquals(2, applied.matchedRows);
            assertEquals(0, applied.missed.size());
            assertEquals("SUM(H3:H3)", dest.getRow(2).getCell(6).getCellFormula());
            assertEquals("4", ModelProdSalesCellReader.read(dest, 2, 7));
            assertEquals("SUM(H4:H4)", dest.getRow(3).getCell(6).getCellFormula());
            assertEquals("5", ModelProdSalesCellReader.read(dest, 3, 7));
        } catch (Exception ex) {
            throw new RuntimeException(ex);
        }
    }

    @Test
    void replacesZeroFormulaSoExcelKeepsTheValue() throws Exception {
        try (XSSFWorkbook target = new XSSFWorkbook()) {
            Sheet dest = target.createSheet("1000");
            write(dest, 0, new String[] {
                    "项目号", "大机种", "机种-DP/MRP", "客户", "配置", "类别", "2026-11", "26/11/1"
            });
            write(dest, 1, new String[] {"P100", "大甲", "机种甲", "客户甲", "配置甲", "销售预测", "", ""});
            write(dest, 2, new String[] {"", "", "", "", "", "瓶颈投产-产能", "", ""});
            dest.getRow(2).getCell(6).setCellFormula("SUM(H3)");
            dest.getRow(2).getCell(7).setCellFormula("0");

            ModelProdSalesCapacityCaptureSupport.apply(
                    target, java.util.Collections.singletonList(captured("瓶颈投产-产能", "18", "18")));

            assertEquals(org.apache.poi.ss.usermodel.CellType.FORMULA, dest.getRow(2).getCell(6).getCellType());
            assertEquals("SUM(H3)", dest.getRow(2).getCell(6).getCellFormula());
            assertEquals(org.apache.poi.ss.usermodel.CellType.NUMERIC, dest.getRow(2).getCell(7).getCellType());
            assertEquals(18d, dest.getRow(2).getCell(7).getNumericCellValue(), 0.001);
        }
    }

    @Test
    void compareLeavesCellsAndApplyWritesWeeksOnly() throws Exception {
        try (XSSFWorkbook target = new XSSFWorkbook()) {
            Sheet dest = target.createSheet("1000");
            write(dest, 0, new String[] {
                    "项目号", "大机种", "机种-DP/MRP", "客户", "配置", "类别",
                    "2026-11", "26/11/1", "26/11/8", "26/11/15", "26/11/22"
            });
            write(dest, 1, new String[] {
                    "P100", "大甲", "机种甲", "客户甲", "配置甲", "销售预测", "", "77", "", "", ""
            });
            write(dest, 2, new String[] {
                    "", "", "", "", "", "瓶颈投产-产能", "1", "", "", "", ""
            });
            write(dest, 3, new String[] {
                    "P200", "大乙", "机种乙", "客户乙", "配置乙", "销售预测", "", "9", "", "", ""
            });

            ModelProdSalesCapacityCaptureSupport.Captured hit = captured("瓶颈投产-产能", "99", "11");
            hit.weeks.put("26/11/8", "12");
            hit.weeks.put("26/11/15", "13");
            hit.weeks.put("26/11/22", "14");
            ModelProdSalesCapacityCaptureSupport.Captured miss = captured("瓶颈投产-产能", "1", "1");
            miss.projectNo = "P300";
            miss.model = "没有的机种";

            java.util.List<ModelProdSalesCapacityCaptureSupport.Captured> rows =
                    java.util.Arrays.asList(hit, miss);
            ModelProdSalesCapacityCaptureSupport.ApplyResult compared =
                    ModelProdSalesCapacityCaptureSupport.compare(target, rows);
            assertEquals(1, compared.hitKeys.size());
            assertEquals(1, compared.missKeys.size());
            assertEquals("1", ModelProdSalesCellReader.read(dest, 2, 6));
            assertEquals("77", ModelProdSalesCellReader.read(dest, 1, 7));
            assertEquals("9", ModelProdSalesCellReader.read(dest, 3, 7));

            ModelProdSalesCapacityCaptureSupport.ApplyResult applied =
                    ModelProdSalesCapacityCaptureSupport.apply(target, rows);
            assertEquals(1, applied.hitKeys.size());
            assertEquals(4, applied.written);
            assertEquals("SUM(H3:K3)", dest.getRow(2).getCell(6).getCellFormula());
            assertFalse(dest.getRow(2).getCell(6).getCellFormula().contains("$"));
            assertEquals(11d, dest.getRow(2).getCell(7).getNumericCellValue(), 0.001);
            assertEquals(14d, dest.getRow(2).getCell(10).getNumericCellValue(), 0.001);
            assertEquals("77", ModelProdSalesCellReader.read(dest, 1, 7));
            assertEquals("9", ModelProdSalesCellReader.read(dest, 3, 7));
            assertEquals(1, applied.missed.size());
        }
    }

    @Test
    void fillsEveryIdenticalSuiteAndLeavesRepair() throws Exception {
        try (XSSFWorkbook target = new XSSFWorkbook()) {
            Sheet dest = target.createSheet("1000");
            write(dest, 0, new String[] {
                    "项目号", "大机种", "机种-DP/MRP", "客户", "配置", "类别", "2026-11", "26/11/1"
            });
            writeSuite(dest, 1);
            writeSuite(dest, 11);
            write(dest, 21, new String[] {"", "", "", "", "", "瓶颈投产-产能", "77", "77"});

            ModelProdSalesCapacityCaptureSupport.Captured first = captured("瓶颈投产-产能", "5", "5");
            ModelProdSalesCapacityCaptureSupport.Captured second = captured("瓶颈投产-产能", "9", "9");
            ModelProdSalesCapacityCaptureSupport.apply(target, java.util.Arrays.asList(first, second));

            assertEquals(5d, dest.getRow(5).getCell(7).getNumericCellValue(), 0.001);
            assertEquals(9d, dest.getRow(15).getCell(7).getNumericCellValue(), 0.001);
            assertEquals("77", ModelProdSalesCellReader.read(dest, 21, 7));
            assertEquals("SUM(H6:H6)", dest.getRow(5).getCell(6).getCellFormula());
            assertEquals("SUM(H16:H16)", dest.getRow(15).getCell(6).getCellFormula());
        }
    }

    @Test
    void repeatsLastCapacityWhenSuitesOutnumberRows() throws Exception {
        try (XSSFWorkbook target = new XSSFWorkbook()) {
            Sheet dest = target.createSheet("1000");
            write(dest, 0, new String[] {
                    "项目号", "大机种", "机种-DP/MRP", "客户", "配置", "类别", "2026-11", "26/11/1"
            });
            writeSuite(dest, 1);
            writeSuite(dest, 11);
            writeSuite(dest, 21);

            ModelProdSalesCapacityCaptureSupport.apply(
                    target, java.util.Collections.singletonList(captured("模块-产能", "4", "4")));

            assertEquals(4d, dest.getRow(8).getCell(7).getNumericCellValue(), 0.001);
            assertEquals(4d, dest.getRow(18).getCell(7).getNumericCellValue(), 0.001);
            assertEquals(4d, dest.getRow(28).getCell(7).getNumericCellValue(), 0.001);
        }
    }

    @Test
    void matchesProjectFormulaWhenCacheIsMissing() throws Exception {
        try (XSSFWorkbook target = new XSSFWorkbook()) {
            Sheet project = target.createSheet("项目");
            write(project, 1, new String[] {"P100", "大甲", "机种甲", "客户甲", "配置甲"});

            Sheet dest = target.createSheet("1000");
            write(dest, 0, new String[] {
                    "项目号", "大机种", "机种-DP/MRP", "客户", "配置", "类别", "2026-11", "26/11/1"
            });
            org.apache.poi.ss.usermodel.Row suite = dest.createRow(1);
            suite.createCell(0).setCellFormula("项目!A2");
            suite.createCell(1).setCellFormula("项目!B2");
            suite.createCell(2).setCellFormula("项目!C2");
            suite.createCell(3).setCellFormula("项目!D2");
            suite.createCell(4).setCellFormula("项目!E2");
            suite.createCell(5).setCellValue("销售预测");
            write(dest, 2, new String[] {"", "", "", "", "", "瓶颈投产-产能", "", ""});

            ModelProdSalesCapacityCaptureSupport.apply(
                    target, java.util.Collections.singletonList(captured("瓶颈投产-产能", "18", "18")));

            assertEquals(org.apache.poi.ss.usermodel.CellType.NUMERIC, dest.getRow(2).getCell(7).getCellType());
            assertEquals(18d, dest.getRow(2).getCell(7).getNumericCellValue(), 0.001);
            assertEquals("SUM(H3:H3)", dest.getRow(2).getCell(6).getCellFormula());
        }
    }

    private static void writeSuite(Sheet sheet, int start) {
        write(sheet, start, new String[] {"P100", "大甲", "机种甲", "客户甲", "配置甲", "销售预测", "", ""});
        for (int i = 1; i < 10; i++) {
            String category = "";
            if (i == 4) {
                category = "瓶颈投产-产能";
            } else if (i == 7) {
                category = "模块-产能";
            }
            write(sheet, start + i, new String[] {"P100", "大甲", "机种甲", "客户甲", "配置甲", category, "", ""});
        }
    }

    private static ModelProdSalesCapacityCaptureSupport.Captured captured(String category, String month, String week) {
        ModelProdSalesCapacityCaptureSupport.Captured row = new ModelProdSalesCapacityCaptureSupport.Captured();
        row.plant = "1000";
        row.projectNo = "P100";
        row.majorModel = "大甲";
        row.model = "机种甲";
        row.customer = "客户甲";
        row.config = "配置甲";
        row.category = category;
        row.months.put("2026-11", month);
        row.weeks.put("26/11/1", week);
        return row;
    }

    private static void write(Sheet sheet, int row0, String[] values) {
        Row row = sheet.createRow(row0);
        for (int c = 0; c < values.length; c++) {
            row.createCell(c).setCellValue(values[c]);
        }
    }
}
