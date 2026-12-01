package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
            assertEquals(4, applied.written);
            assertEquals(2, applied.matchedRows);
            assertEquals(1, applied.missed.size());
            assertEquals("12", ModelProdSalesCellReader.read(dest, 2, 6));
            assertEquals("3", ModelProdSalesCellReader.read(dest, 2, 7));
            assertEquals("8", ModelProdSalesCellReader.read(dest, 3, 6));
            assertEquals("9", ModelProdSalesCellReader.read(dest, 5, 6));
        } catch (Exception ex) {
            throw new RuntimeException(ex);
        }
    }

    private static void write(Sheet sheet, int row0, String[] values) {
        Row row = sheet.createRow(row0);
        for (int c = 0; c < values.length; c++) {
            row.createCell(c).setCellValue(values[c]);
        }
    }
}
