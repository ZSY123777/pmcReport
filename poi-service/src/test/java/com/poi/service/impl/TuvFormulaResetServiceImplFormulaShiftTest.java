package com.poi.service.impl;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TuvFormulaResetServiceImplFormulaShiftTest {

    @Test
    void shouldMoveFormulaFromOldTToNewTAndShiftRightSideColumns() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("S1");

            // header row(Excel第8行) 让 findHeaderColumns 不报空
            Row header = sheet.createRow(7);
            header.createCell(19).setCellValue("普通列");
            header.createCell(20).setCellValue("普通列");
            header.createCell(30).setCellValue("普通列");

            // 准备公式依赖
            Row r3 = sheet.createRow(2);
            r3.createCell(1).setCellValue(5); // B3

            // Excel第20行（POI row=19）
            Row r20 = sheet.createRow(19);
            // 旧T公式：期望链路为 T->U(复制公式语义) -> 删T语义 -> 最终落到新T
            r20.createCell(19).setCellFormula("T20-$B3");
            // 旧U原值（会被旧T公式覆盖）
            r20.createCell(20).setCellValue(777d);
            // 右侧列公式，验证 AE->AD 且列引用减一（绝对列不变）
            r20.createCell(30).setCellFormula("AE20-$B3");

            // 专门验证用户提出场景：复制 T->U 时 T5+1 必须先变 U5+1，删 T 后回到 T5+1（不能变 #REF!）
            Row r42 = sheet.createRow(41);
            r42.createCell(19).setCellFormula("T5+1");
            r42.createCell(20).setCellValue(123d);

            TuvFormulaResetServiceImpl impl = new TuvFormulaResetServiceImpl();
            Method m = TuvFormulaResetServiceImpl.class.getDeclaredMethod(
                    "verifyCollectClearAndRefill",
                    org.apache.poi.ss.usermodel.Workbook.class,
                    int.class,
                    com.poi.service.tuv.TuvFormulaProgressReporter.class,
                    int.class,
                    int.class,
                    int.class,
                    int.class,
                    int.class);
            m.setAccessible(true);
            m.invoke(impl, wb, 0, null, 0, 100, 1, 1, 1);

            String newT = sheet.getRow(19).getCell(19).getCellFormula();
            String newAD = sheet.getRow(19).getCell(29).getCellFormula();
            String newT42 = sheet.getRow(41).getCell(19).getCellFormula();
            assertEquals("T20-$B3", newT, "新T公式应继承旧T链路并完成删T语义后的列调整");
            assertEquals("AD20-$B3", newAD, "旧AE左移到新AD后，公式引用应同步左移，$B保持不变");
            assertEquals("T5+1", newT42, "复制 T->U 再删 T 后，公式应回到 T5+1，不能出现 #REF!");
            org.apache.poi.ss.usermodel.Cell oldAe = sheet.getRow(19).getCell(30);
            assertTrue(oldAe == null || oldAe.getCellType() == org.apache.poi.ss.usermodel.CellType.BLANK,
                    "旧AE位置无后续单元格左移时应为空");
        }
    }

    @Test
    void shouldKeepComplexSelfReferenceFormulaAfterCopyAndDelete() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("S1");
            Row header = sheet.createRow(7);
            header.createCell(19).setCellValue("普通列");
            header.createCell(20).setCellValue("普通列");

            // 你给的真实形态公式（不含 '='）
            String oldTFormula = "+T42*$O42*(1+$P42)+T44*$O44*(1+$P44)";

            // 放在 Excel 第122行（POI row=121）
            Row r122 = sheet.createRow(121);
            r122.createCell(19).setCellFormula(oldTFormula);
            r122.createCell(20).setCellValue(999d);

            // 依赖行补齐，避免评估时空引用干扰（本测试重点是公式字符串）
            Row r42 = sheet.createRow(41);
            r42.createCell(14).setCellValue(2d); // O42
            r42.createCell(15).setCellValue(0.1d); // P42
            r42.createCell(19).setCellValue(3d); // T42
            Row r44 = sheet.createRow(43);
            r44.createCell(14).setCellValue(4d); // O44
            r44.createCell(15).setCellValue(0.2d); // P44
            r44.createCell(19).setCellValue(5d); // T44

            TuvFormulaResetServiceImpl impl = new TuvFormulaResetServiceImpl();
            Method m = TuvFormulaResetServiceImpl.class.getDeclaredMethod(
                    "verifyCollectClearAndRefill",
                    org.apache.poi.ss.usermodel.Workbook.class,
                    int.class,
                    com.poi.service.tuv.TuvFormulaProgressReporter.class,
                    int.class,
                    int.class,
                    int.class,
                    int.class,
                    int.class);
            m.setAccessible(true);
            m.invoke(impl, wb, 0, null, 0, 100, 1, 1, 1);

            String newTFormula = sheet.getRow(121).getCell(19).getCellFormula();
            assertEquals("+T42*$O42*(1+$P42)+T44*$O44*(1+$P44)", newTFormula);
            assertTrue(!newTFormula.contains("#REF!"), "新T公式不应出现 #REF!");
        }
    }

}

