package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderNames;
import com.poi.modelprodsales.ModelProdSalesWorkbookFinish;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 拆分要能读到还没被 Excel 算过的项目信息公式。
 */
class ModelProdSalesFinalPcSplitEngineTest {

    @Test
    void splitKeepsXlsmAndStaysOpenable() throws Exception {
        byte[] source;
        int first = ModelProdSalesLayout.rowDataStart() - 1;
        int second = first + ModelProdSalesLayout.ROWS_PER_BLOCK;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            Row projectHead = project.createRow(0);
            projectHead.createCell(4).setCellValue(ModelProdSalesFinalPcSplitEngine.PC_HEADER);
            project.createRow(14).createCell(4).setCellValue("张三");
            project.createRow(22).createCell(4).setCellValue("李四");
            writePlantLike(wb, ModelProdSalesConstants.SUMMARY_SHEET_NAME, first, second);
            writePlantLike(wb, "1000", first, second);
            wb.setSheetHidden(wb.getSheetIndex(ModelProdSalesConstants.SUMMARY_SHEET_NAME), true);
            ModelProdSalesWorkbookFinish.write(wb, bos);
            source = bos.toByteArray();
        }

        ModelProdSalesFinalPcSplitEngine.Outcome outcome = ModelProdSalesFinalPcSplitEngine.split(source);
        List<ModelProdSalesFinalPcSplitEngine.Piece> pieces = outcome.ok;
        assertFalse(pieces.isEmpty());
        byte[] out = pieces.get(0).bytes;
        assertTrue(out.length > 4 && out[0] == 'P' && out[1] == 'K', "拆分结果必须是 zip/OOXML");
        String packed = new String(out, StandardCharsets.ISO_8859_1);
        assertFalse(packed.contains("xl/vbaProject.bin"), "拆分不再嵌排序/生成汇总宏");
        try (XSSFWorkbook reopened = new XSSFWorkbook(new ByteArrayInputStream(out))) {
            assertTrue(reopened.getNumberOfSheets() >= 2);
            assertFalse(reopened.isMacroEnabled(), "拆分结果应为普通工作簿");
            Sheet plant = reopened.getSheet("1000");
            assertEquals("销售预测", plant.getRow(first).getCell(ModelProdSalesLayout.COL_ITEM).getStringCellValue());
            // 别人的套已删；原 second 位置可能被底部返修行占用，只要不再是李四的销售预测即可
            assertTrue(plant.getRow(second) == null
                    || !"销售预测".equals(cellText(plant.getRow(second).getCell(ModelProdSalesLayout.COL_ITEM)))
                    || !"李四".equals(cellText(plant.getRow(second).getCell(4))),
                    "别人的套应删除");
        }
    }

    @Test
    void splitFollowsProjectFormulaAndKeepsSummaryHidden() throws Exception {
        byte[] source;
        int first = ModelProdSalesLayout.rowDataStart() - 1;
        int second = first + ModelProdSalesLayout.ROWS_PER_BLOCK;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            Row projectHead = project.createRow(0);
            projectHead.createCell(4).setCellValue(ModelProdSalesFinalPcSplitEngine.PC_HEADER);
            project.createRow(14).createCell(4).setCellValue("张三");
            project.createRow(22).createCell(4).setCellValue("李四");

            writePlantLike(wb, ModelProdSalesConstants.SUMMARY_SHEET_NAME, first, second);
            writePlantLike(wb, "1000", first, second);
            wb.setSheetHidden(wb.getSheetIndex(ModelProdSalesConstants.SUMMARY_SHEET_NAME), true);
            wb.write(bos);
            source = bos.toByteArray();
        }

        ModelProdSalesFinalPcSplitEngine.Outcome outcome = ModelProdSalesFinalPcSplitEngine.split(source);
        List<ModelProdSalesFinalPcSplitEngine.Piece> pieces = outcome.ok;
        assertEquals(2, pieces.size(), pieces.stream().map(p -> p.pc + ":" + p.blocks)
                .reduce("", (a, b) -> a + " " + b));
        assertEquals("张三", pieces.get(0).pc);
        assertEquals(1, pieces.get(0).blocks);
        assertEquals("李四", pieces.get(1).pc);
        assertEquals(1, pieces.get(1).blocks);

        try (XSSFWorkbook out = new XSSFWorkbook(new ByteArrayInputStream(pieces.get(0).bytes))) {
            assertTrue(out.isSheetHidden(out.getSheetIndex(ModelProdSalesConstants.SUMMARY_SHEET_NAME)));
            Sheet summary = out.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME);
            assertEquals("销售预测", summary.getRow(first).getCell(ModelProdSalesLayout.COL_ITEM).getStringCellValue());
            assertEquals("销售预测", summary.getRow(second).getCell(ModelProdSalesLayout.COL_ITEM).getStringCellValue(),
                    "汇总不参与拆分，别人的套留在原行");
            Sheet plant = out.getSheet("1000");
            assertEquals("销售预测", plant.getRow(first).getCell(ModelProdSalesLayout.COL_ITEM).getStringCellValue());
            assertTrue(plant.getRow(second) == null
                    || !"销售预测".equals(cellText(plant.getRow(second).getCell(ModelProdSalesLayout.COL_ITEM)))
                    || !"李四".equals(cellText(plant.getRow(second).getCell(4))));
        }
    }

    @Test
    void splitFindsRenamedPcColumnAfterItMoves() throws Exception {
        Map<String, String> former = new LinkedHashMap<String, String>();
        former.put("RD/智禾 PC", "负责PC");
        former.put("部门", "单位");
        ModelProdSalesHeaderNames.install(former);
        try {
            byte[] source;
            int header = 5;
            int first = header + 1;
            try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
                project.createRow(14).createCell(7).setCellValue("张三");

                Sheet sheet = wb.createSheet("1000");
                Row head = sheet.createRow(header);
                head.createCell(0).setCellValue("单位");
                head.createCell(2).setCellValue("类别");
                head.createCell(7).setCellValue("负责PC");
                int end = first + ModelProdSalesLayout.ROWS_PER_BLOCK - 1;
                for (int r = first; r <= end; r++) {
                    Row row = sheet.createRow(r);
                    if (r == first) {
                        row.createCell(2).setCellValue("销售预测");
                        row.createCell(7).setCellFormula("'项目'!H15");
                    }
                }
                wb.write(bos);
                source = bos.toByteArray();
            }
            ModelProdSalesFinalPcSplitEngine.Outcome outcome = ModelProdSalesFinalPcSplitEngine.split(source);
        List<ModelProdSalesFinalPcSplitEngine.Piece> pieces = outcome.ok;
            assertEquals(1, pieces.size());
            assertEquals("张三", pieces.get(0).pc);
        } finally {
            ModelProdSalesHeaderNames.install(null);
        }
    }

    @Test
    void splitUsesConfiguredHeaderAndSkipsTheCopyRow() throws Exception {
        byte[] source;
        int header = ModelProdSalesLayout.rowHeader() - 1;
        int first = ModelProdSalesLayout.rowDataStart() - 1;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            project.createRow(14).createCell(4).setCellValue("张三");

            Sheet sheet = wb.createSheet("1000");
            Row copy = sheet.createRow(0);
            copy.createCell(0).setCellValue("部门");
            copy.createCell(2).setCellValue("类别");
            copy.createCell(4).setCellValue(ModelProdSalesFinalPcSplitEngine.PC_HEADER);
            Row decoy = sheet.createRow(1);
            decoy.createCell(2).setCellValue("销售预测");
            decoy.createCell(4).setCellValue("错人");

            Row head = sheet.createRow(header);
            head.createCell(0).setCellValue("部门");
            head.createCell(2).setCellValue("类别");
            head.createCell(4).setCellValue(ModelProdSalesFinalPcSplitEngine.PC_HEADER);
            Row suite = sheet.createRow(first);
            suite.createCell(2).setCellValue("销售预测（1000）");
            suite.createCell(4).setCellFormula("'项目'!E15");
            wb.write(bos);
            source = bos.toByteArray();
        }

        ModelProdSalesFinalPcSplitEngine.Outcome outcome = ModelProdSalesFinalPcSplitEngine.split(source);
        List<ModelProdSalesFinalPcSplitEngine.Piece> pieces = outcome.ok;
        assertEquals(1, pieces.size());
        assertEquals("张三", pieces.get(0).pc);
        assertEquals(1, pieces.get(0).blocks);
    }

    @Test
    void splitFollowsProjectSuiteGapInsteadOfTenRows() throws Exception {
        byte[] source;
        int header = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        int first = header + 1;
        int gap = 12;
        int second = first + gap;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            Row head = project.createRow(header);
            head.createCell(0).setCellValue("部门");
            head.createCell(2).setCellValue("类别");
            head.createCell(4).setCellValue(ModelProdSalesFinalPcSplitEngine.PC_HEADER);
            Row one = project.createRow(first);
            one.createCell(2).setCellValue("销售预测（需填写厂别）");
            one.createCell(4).setCellValue("张三");
            project.createRow(first + 6).createCell(2).setCellValue("瓶颈物料");
            Row two = project.createRow(second);
            two.createCell(2).setCellValue("销售预测");
            two.createCell(4).setCellValue("李四");
            project.createRow(second + gap - 1).createCell(2).setCellValue("Module 周期");
            wb.write(bos);
            source = bos.toByteArray();
        }

        ModelProdSalesFinalPcSplitEngine.Outcome outcome = ModelProdSalesFinalPcSplitEngine.split(source);
        List<ModelProdSalesFinalPcSplitEngine.Piece> pieces = outcome.ok;
        assertEquals(2, pieces.size());
        assertEquals("张三", pieces.get(0).pc);
        assertEquals("李四", pieces.get(1).pc);

        try (XSSFWorkbook out = new XSSFWorkbook(new ByteArrayInputStream(pieces.get(0).bytes))) {
            Sheet project = out.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            assertEquals("销售预测（需填写厂别）",
                    project.getRow(first).getCell(2).getStringCellValue());
            assertEquals("瓶颈物料", project.getRow(first + 6).getCell(2).getStringCellValue());
            assertTrue(project.getRow(second) == null || project.getRow(second).getCell(2) == null,
                    "别人的套应删除");
        }
    }

    @Test
    void splitSkipsUnmatchedSheetAndKeepsUnevenSuites() throws Exception {
        byte[] source;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet noise = wb.createSheet("备注");
            noise.createRow(0).createCell(0).setCellValue("没有表头");
            noise.createRow(3).createCell(0).setCellValue("销售预测");

            Sheet sheet = wb.createSheet("1000");
            Row head = sheet.createRow(2);
            head.createCell(1).setCellValue("业务分类");
            head.createCell(8).setCellValue(ModelProdSalesFinalPcSplitEngine.PC_HEADER);
            sheet.createRow(3).createCell(1).setCellValue("销售预测");
            sheet.getRow(3).createCell(8).setCellValue("张三");
            sheet.createRow(10).createCell(1).setCellValue("模块产出");
            sheet.createRow(11).createCell(1).setCellValue("销售预测（需填写厂别）");
            sheet.getRow(11).createCell(8).setCellValue("");
            sheet.createRow(18).createCell(1).setCellValue("对账");
            sheet.createRow(19).createCell(1).setCellValue("销售预测");
            sheet.getRow(19).createCell(8).setCellValue("李四");
            sheet.createRow(32).createCell(1).setCellValue("瓶颈投产-物料");
            sheet.createRow(33).createCell(1).setCellValue("瓶颈投产-物料");
            wb.write(bos);
            source = bos.toByteArray();
        }

        ModelProdSalesFinalPcSplitEngine.Outcome outcome = ModelProdSalesFinalPcSplitEngine.split(source);
        List<ModelProdSalesFinalPcSplitEngine.Piece> pieces = outcome.ok;
        assertEquals(2, pieces.size());
        assertEquals("张三", pieces.get(0).pc);
        assertEquals(1, pieces.get(0).blocks);
        assertEquals("李四", pieces.get(1).pc);
        assertEquals(1, pieces.get(1).blocks);

        try (XSSFWorkbook out = new XSSFWorkbook(new ByteArrayInputStream(pieces.get(0).bytes))) {
            Sheet noiseOut = out.getSheet("备注");
            assertEquals("没有表头", noiseOut.getRow(0).getCell(0).getStringCellValue());
            assertEquals("销售预测", noiseOut.getRow(3).getCell(0).getStringCellValue());
            Sheet sheet = out.getSheet("1000");
            assertEquals("销售预测", sheet.getRow(3).getCell(1).getStringCellValue());
            assertEquals("模块产出", sheet.getRow(10).getCell(1).getStringCellValue());
            // 未填 PC 与别人的套一并删除；夹行/后续套上移，原 11/19 行不应再是那些套首
            assertTrue(sheet.getRow(11) == null
                    || !"销售预测（需填写厂别）".equals(cellText(sheet.getRow(11).getCell(1))));
            assertTrue(sheet.getRow(19) == null
                    || !"销售预测".equals(cellText(sheet.getRow(19).getCell(1)))
                    || !"李四".equals(cellText(sheet.getRow(19).getCell(8))));
        }
    }

    @Test
    void splitDeletesOrphanBottleneckRowsUnderHeader() throws Exception {
        byte[] source;
        int header = ModelProdSalesLayout.rowHeader() - 1;
        int other = header + 1;
        int orphanMat = other + ModelProdSalesLayout.ROWS_PER_BLOCK;
        int orphanCap = orphanMat + 1;
        int mine = orphanCap + 1;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            project.createRow(14).createCell(4).setCellValue("张三");
            project.createRow(22).createCell(4).setCellValue("李四");

            Sheet sheet = wb.createSheet("1000");
            Row head = sheet.createRow(header);
            head.createCell(0).setCellValue("部门");
            head.createCell(ModelProdSalesLayout.COL_ITEM).setCellValue("类别");
            head.createCell(4).setCellValue(ModelProdSalesFinalPcSplitEngine.PC_HEADER);
            for (int i = 0; i < ModelProdSalesLayout.ROWS_PER_BLOCK; i++) {
                Row row = sheet.createRow(other + i);
                if (i == 0) {
                    row.createCell(ModelProdSalesLayout.COL_ITEM).setCellValue("销售预测");
                    row.createCell(4).setCellFormula("'项目'!E23");
                } else if (i == ModelProdSalesLayout.ROWS_PER_BLOCK - 2) {
                    row.createCell(ModelProdSalesLayout.COL_ITEM).setCellValue("瓶颈投产-物料");
                } else if (i == ModelProdSalesLayout.ROWS_PER_BLOCK - 1) {
                    row.createCell(ModelProdSalesLayout.COL_ITEM).setCellValue("瓶颈投产-产能");
                }
            }
            sheet.createRow(orphanMat).createCell(ModelProdSalesLayout.COL_ITEM).setCellValue("瓶颈投产-物料");
            sheet.createRow(orphanCap).createCell(ModelProdSalesLayout.COL_ITEM).setCellValue("瓶颈投产-产能");
            Row mineRow = sheet.createRow(mine);
            mineRow.createCell(ModelProdSalesLayout.COL_ITEM).setCellValue("销售预测");
            mineRow.createCell(4).setCellFormula("'项目'!E15");
            wb.write(bos);
            source = bos.toByteArray();
        }

        ModelProdSalesFinalPcSplitEngine.Outcome outcome = ModelProdSalesFinalPcSplitEngine.split(source);
        List<ModelProdSalesFinalPcSplitEngine.Piece> pieces = outcome.ok;
        assertEquals(2, pieces.size());
        ModelProdSalesFinalPcSplitEngine.Piece zhang = null;
        for (ModelProdSalesFinalPcSplitEngine.Piece piece : pieces) {
            if ("张三".equals(piece.pc)) {
                zhang = piece;
            }
        }
        assertTrue(zhang != null);
        try (XSSFWorkbook out = new XSSFWorkbook(new ByteArrayInputStream(zhang.bytes))) {
            Sheet sheet = out.getSheet("1000");
            // 别人的套与夹行删除后，自己的套上移到表头下一行
            assertEquals("销售预测",
                    sheet.getRow(other).getCell(ModelProdSalesLayout.COL_ITEM).getStringCellValue());
            String f = sheet.getRow(other).getCell(4).getCellFormula();
            assertTrue("项目!E15".equals(f) || "'项目'!E15".equals(f), f);
            assertTrue(sheet.getRow(mine) == null
                    || sheet.getRow(mine).getCell(ModelProdSalesLayout.COL_ITEM) == null);
        }
    }

    @Test
    void splitDeletesBottleneckGapBetweenOwnSuites() throws Exception {
        byte[] source;
        int header = 2;
        int first = 3;
        // 套内已有瓶颈，套间再夹一对重复瓶颈（与真实终表一致）
        int innerMat = first + 3;
        int innerCap = first + 4;
        int gapMat = first + 10;
        int gapCap = first + 11;
        int second = first + 12;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("1000");
            Row head = sheet.createRow(header);
            head.createCell(1).setCellValue("业务分类");
            head.createCell(8).setCellValue(ModelProdSalesFinalPcSplitEngine.PC_HEADER);
            sheet.createRow(first).createCell(1).setCellValue("销售预测");
            sheet.getRow(first).createCell(8).setCellValue("张三");
            sheet.createRow(innerMat).createCell(1).setCellValue("瓶颈投产-物料");
            sheet.createRow(innerCap).createCell(1).setCellValue("瓶颈投产-产能");
            sheet.createRow(first + 9).createCell(1).setCellValue("模块产出");
            sheet.createRow(gapMat).createCell(1).setCellValue("瓶颈投产-物料");
            sheet.createRow(gapCap).createCell(1).setCellValue("瓶颈投产-产能");
            sheet.createRow(second).createCell(1).setCellValue("销售预测");
            sheet.getRow(second).createCell(8).setCellValue("张三");
            sheet.createRow(second + 9).createCell(1).setCellValue("模块产出");
            wb.write(bos);
            source = bos.toByteArray();
        }
        ModelProdSalesFinalPcSplitEngine.Outcome outcome = ModelProdSalesFinalPcSplitEngine.split(source);
        List<ModelProdSalesFinalPcSplitEngine.Piece> pieces = outcome.ok;
        assertEquals(1, pieces.size());
        try (XSSFWorkbook out = new XSSFWorkbook(new ByteArrayInputStream(pieces.get(0).bytes))) {
            Sheet sheet = out.getSheet("1000");
            assertEquals("销售预测", sheet.getRow(first).getCell(1).getStringCellValue());
            assertEquals("瓶颈投产-物料", sheet.getRow(innerMat).getCell(1).getStringCellValue());
            // 夹行删掉后第二套上移两行：原 second=first+12 → first+10
            int shiftedSecond = first + 10;
            assertEquals("销售预测", sheet.getRow(shiftedSecond).getCell(1).getStringCellValue());
            assertEquals("张三", sheet.getRow(shiftedSecond).getCell(8).getStringCellValue());
            assertTrue(sheet.getRow(gapMat) == null
                    || !"瓶颈投产-物料".equals(cellText(sheet.getRow(gapMat).getCell(1)))
                    || sheet.getRow(gapMat).getCell(1) == sheet.getRow(innerMat).getCell(1));
        }
    }

    @Test
    void splitKeepsProjectRowsReferencedByPlantEvenWithoutPcColumn() throws Exception {
        byte[] source;
        int header = ModelProdSalesLayout.rowHeader() - 1;
        int first = ModelProdSalesLayout.rowDataStart() - 1;
        int second = first + ModelProdSalesLayout.ROWS_PER_BLOCK;
        int projectFirst = first;
        int projectSecond = second;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            Row projectHead = project.createRow(header);
            projectHead.createCell(ModelProdSalesLayout.COL_ITEM).setCellValue("类别");
            // 项目表故意不写 PC 列；分厂用公式引用项目行
            Row p1 = project.createRow(projectFirst);
            p1.createCell(ModelProdSalesLayout.COL_ITEM).setCellValue("销售预测（需填写厂别）");
            p1.createCell(5).setCellValue(100);
            project.createRow(projectFirst + 2).createCell(5).setCellValue(0.98);
            Row p2 = project.createRow(projectSecond);
            p2.createCell(ModelProdSalesLayout.COL_ITEM).setCellValue("销售预测");
            p2.createCell(5).setCellValue(200);

            Sheet plant = wb.createSheet("1000");
            Row head = plant.createRow(header);
            for (int c = 0; c < ModelProdSalesLayout.FIXED_HEADERS.length; c++) {
                head.createCell(c).setCellValue(ModelProdSalesLayout.FIXED_HEADERS[c]);
            }
            head.createCell(4).setCellValue(ModelProdSalesFinalPcSplitEngine.PC_HEADER);
            Row s1 = plant.createRow(first);
            s1.createCell(ModelProdSalesLayout.COL_ITEM).setCellValue("销售预测");
            s1.createCell(4).setCellValue("张三");
            // 模拟投产计划-DP 对项目多行的引用（不走 POI LET 解析）
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                    s1.createCell(10), "项目!F" + (projectFirst + 1));
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                    s1.createCell(11), "项目!F" + (projectFirst + 3));
            Row s2 = plant.createRow(second);
            s2.createCell(ModelProdSalesLayout.COL_ITEM).setCellValue("销售预测");
            s2.createCell(4).setCellValue("李四");
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                    s2.createCell(10), "项目!F" + (projectSecond + 1));
            wb.write(bos);
            source = bos.toByteArray();
        }

        ModelProdSalesFinalPcSplitEngine.Outcome outcome = ModelProdSalesFinalPcSplitEngine.split(source);
        List<ModelProdSalesFinalPcSplitEngine.Piece> pieces = outcome.ok;
        ModelProdSalesFinalPcSplitEngine.Piece zhang = null;
        for (ModelProdSalesFinalPcSplitEngine.Piece piece : pieces) {
            if ("张三".equals(piece.pc)) {
                zhang = piece;
            }
        }
        assertTrue(zhang != null);
        try (XSSFWorkbook out = new XSSFWorkbook(new ByteArrayInputStream(zhang.bytes))) {
            Sheet plant = out.getSheet("1000");
            String f10 = plant.getRow(first).getCell(10).getCellFormula();
            String f11 = plant.getRow(first).getCell(11).getCellFormula();
            assertFalse(f10.contains("#REF!"), f10);
            assertFalse(f11.contains("#REF!"), f11);
            Sheet project = out.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            assertEquals(100d, project.getRow(projectFirst).getCell(5).getNumericCellValue(), 0.001);
            assertEquals(0.98d, project.getRow(projectFirst + 2).getCell(5).getNumericCellValue(), 0.001);
        }
    }

    @Test
    void splitMultiPcLeavesNumericAndShiftsSiblingFormula() throws Exception {
        byte[] source;
        int header = 2;
        int first = 3;
        int gapMat = first + 10;
        int gapCap = first + 11;
        int second = first + 12;
        int other = second + 12;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            project.createRow(14).createCell(4).setCellValue("张三");
            project.createRow(22).createCell(4).setCellValue("李四");

            Sheet sheet = wb.createSheet("1000");
            Row head = sheet.createRow(header);
            head.createCell(1).setCellValue("业务分类");
            head.createCell(8).setCellValue(ModelProdSalesFinalPcSplitEngine.PC_HEADER);
            sheet.createRow(first).createCell(1).setCellValue("销售预测");
            sheet.getRow(first).createCell(8).setCellValue("张三");
            sheet.getRow(first).createCell(0).setCellValue(42); // 数值，拆分后不得改成公式
            sheet.createRow(first + 3).createCell(1).setCellValue("瓶颈投产-物料");
            sheet.createRow(first + 4).createCell(1).setCellValue("瓶颈投产-产能");
            sheet.createRow(first + 9).createCell(1).setCellValue("模块产出");
            sheet.createRow(gapMat).createCell(1).setCellValue("瓶颈投产-物料");
            sheet.createRow(gapCap).createCell(1).setCellValue("瓶颈投产-产能");
            sheet.createRow(second).createCell(1).setCellValue("销售预测");
            sheet.getRow(second).createCell(8).setCellValue("张三");
            // 指向本套下一行；夹行删除后本套上移，行号应跟着改
            sheet.getRow(second).createCell(3).setCellFormula("A" + (second + 2));
            sheet.createRow(second + 1).createCell(0).setCellValue(7);
            sheet.createRow(second + 9).createCell(1).setCellValue("模块产出");
            sheet.createRow(other).createCell(1).setCellValue("销售预测");
            sheet.getRow(other).createCell(8).setCellValue("李四");
            sheet.createRow(other + 9).createCell(1).setCellValue("模块产出");
            wb.write(bos);
            source = bos.toByteArray();
        }

        ModelProdSalesFinalPcSplitEngine.Outcome outcome = ModelProdSalesFinalPcSplitEngine.split(source);
        List<ModelProdSalesFinalPcSplitEngine.Piece> pieces = outcome.ok;
        assertEquals(2, pieces.size());
        assertEquals("张三", pieces.get(0).pc);
        assertEquals("李四", pieces.get(1).pc);

        try (XSSFWorkbook out = new XSSFWorkbook(new ByteArrayInputStream(pieces.get(0).bytes))) {
            Sheet sheet = out.getSheet("1000");
            Cell numeric = sheet.getRow(first).getCell(0);
            assertEquals(CellType.NUMERIC, numeric.getCellType(), "数值格不得改成公式");
            assertEquals(42d, numeric.getNumericCellValue(), 0.001);

            int shiftedSecond = first + 10;
            assertEquals("销售预测", sheet.getRow(shiftedSecond).getCell(1).getStringCellValue());
            Cell formula = sheet.getRow(shiftedSecond).getCell(3);
            assertEquals(CellType.FORMULA, formula.getCellType());
            assertEquals("A" + (shiftedSecond + 2), formula.getCellFormula(),
                    "同表行号应随删夹行上移");
            assertTrue(sheet.getRow(other) == null
                    || !"销售预测".equals(cellText(sheet.getRow(other).getCell(1)))
                    || !"李四".equals(cellText(sheet.getRow(other).getCell(8))));
        }
    }

    private static String cellText(Cell cell) {
        if (cell == null) {
            return "";
        }
        if (cell.getCellType() == CellType.STRING) {
            return cell.getStringCellValue();
        }
        if (cell.getCellType() == CellType.FORMULA) {
            return cell.getCellFormula();
        }
        if (cell.getCellType() == CellType.NUMERIC) {
            return String.valueOf(cell.getNumericCellValue());
        }
        return "";
    }

    private static void writePlantLike(XSSFWorkbook wb, String name, int first, int second) {
        Sheet sheet = wb.createSheet(name);
        int header = ModelProdSalesLayout.rowHeader() - 1;
        Row head = sheet.createRow(header);
        for (int c = 0; c < ModelProdSalesLayout.FIXED_HEADERS.length; c++) {
            head.createCell(c).setCellValue(ModelProdSalesLayout.FIXED_HEADERS[c]);
        }
        writeSuite(sheet, first, "'项目'!E15");
        writeSuite(sheet, second, "'项目'!E23");
    }

    private static void writeSuite(Sheet sheet, int start, String formula) {
        for (int i = 0; i < ModelProdSalesLayout.ROWS_PER_BLOCK; i++) {
            Row row = sheet.createRow(start + i);
            if (i == 0) {
                row.createCell(ModelProdSalesLayout.COL_ITEM).setCellValue("销售预测");
                row.createCell(4).setCellFormula(formula);
            }
        }
    }
}
