package com.pva.proddemand;

import com.pva.service.PvaProdDemandPlanService;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.CellValue;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * 达成率（<97%）导出验证：按用户在 202611W1 的实例——
 * 3.2T MBOM Module 理论 46 / 实投 26；ITLA Module 理论 1380 / 实投 1269；
 * Fiber KIT(MMC East) 100 / 42。全部应出现在导出的达成率 sheet。
 */
@SpringBootTest
class PpExportAchievementLiveTest {

    @Autowired
    private PvaProdDemandPlanService planService;

    @Test
    @Timeout(value = 10, unit = TimeUnit.MINUTES)
    void achievementSheetMatchesDisplayedValues() throws Exception {
        byte[] bytes = planService.exportExcel("admin", "202611W1", null, null, "full");
        Path out = Path.of("target", "pp-achievement-export.xlsx");
        Files.createDirectories(out.getParent());
        Files.write(out, bytes);

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            Sheet sheet = wb.getSheet(PpAchievementSheet.SHEET_NAME);
            if (sheet == null) {
                fail("导出里没有 " + PpAchievementSheet.SHEET_NAME + " sheet");
            }
            FormulaEvaluator ev = wb.getCreationHelper().createFormulaEvaluator();
            boolean found3t = false;
            boolean foundItla = false;
            boolean foundFiberKit = false;
            int rows = 0;
            for (int r = 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                String project = text(row.getCell(1));
                String stage = text(row.getCell(4));
                BigDecimal plan = numberOf(row.getCell(6), ev);
                BigDecimal real = numberOf(row.getCell(7), ev);
                if (plan == null) {
                    continue;
                }
                rows++;
                BigDecimal rate = real == null ? BigDecimal.ZERO : real;
                assertTrue(rate.multiply(BigDecimal.valueOf(100))
                                .compareTo(plan.multiply(BigDecimal.valueOf(97))) < 0,
                        "出现 ≥97% 的行: " + project);
                if (project.contains("3.2T MBOM") && stage.contains("Module")
                        && plan.compareTo(BigDecimal.valueOf(46)) == 0
                        && real != null && real.compareTo(BigDecimal.valueOf(26)) == 0) {
                    found3t = true;
                }
                if (project.contains("ITLA") && stage.contains("Module")
                        && plan.compareTo(BigDecimal.valueOf(1380)) == 0
                        && real != null && real.compareTo(BigDecimal.valueOf(1269)) == 0) {
                    foundItla = true;
                }
                if (project.contains("Fiber KIT(MMC East)")
                        && plan.compareTo(BigDecimal.valueOf(100)) == 0
                        && real != null && real.compareTo(BigDecimal.valueOf(42)) == 0) {
                    foundFiberKit = true;
                }
            }
            System.out.println("achievement rows=" + rows);
            assertTrue(rows > 0, "达成率 sheet 为空");
            assertTrue(found3t, "3.2T MBOM Module 46/26 = 56.5% 不在达成率里");
            assertTrue(foundItla, "ITLA Module 1380/1269 = 91.9% 不在达成率里");
            assertTrue(foundFiberKit, "Fiber KIT(MMC East) 100/42 = 42% 不在达成率里");
        }
    }

    private static String text(Cell cell) {
        if (cell == null) {
            return "";
        }
        try {
            String t = cell.getStringCellValue();
            return t == null ? "" : t.trim();
        } catch (RuntimeException ex) {
            return "";
        }
    }

    private static BigDecimal numberOf(Cell cell, FormulaEvaluator ev) {
        if (cell == null) {
            return null;
        }
        try {
            CellType type = cell.getCellType();
            if (type == CellType.FORMULA) {
                CellValue cv = ev.evaluate(cell);
                if (cv == null || cv.getCellType() != CellType.NUMERIC) {
                    return null;
                }
                return BigDecimal.valueOf(cv.getNumberValue());
            }
            if (type == CellType.NUMERIC) {
                return BigDecimal.valueOf(cell.getNumericCellValue());
            }
        } catch (RuntimeException ignored) {
            return null;
        }
        return null;
    }
}
