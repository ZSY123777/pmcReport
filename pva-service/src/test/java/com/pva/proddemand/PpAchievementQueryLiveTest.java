package com.pva.proddemand;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 达成率（<97%）：连 dev 库验证。只看所选版本规划周的上一周。
 * 用户举例：202611W1（版本日 11.5 → 规划周 11.8 → 看 11.1）：
 * Nova / Fiber KIT(MMC East) / 2026-11-01 / Plan 100 / Real 42 = 42%，必须出现。
 */
@SpringBootTest
class PpAchievementQueryLiveTest {

    private static final String VERSION = "202611W1";

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void previousWeekBelow97PercentListed() {
        LocalDate target = PpAchievementQuery.targetWeek(VERSION);
        assertEquals(LocalDate.of(2026, 11, 1), target, "202611W1 版本日 11.5 → 上一周 11.1");
        System.out.println("target week = " + target);

        List<PpAchievementQuery.Line> lines = PpAchievementQuery.load(jdbc, "admin", VERSION, null);
        System.out.println("achievement lines=" + lines.size());
        boolean found42 = false;
        boolean foundItla = false;
        for (PpAchievementQuery.Line line : lines) {
            System.out.println(line.pc + " | " + line.projectName + " | " + line.lineType + " | " + line.processStage
                    + " | " + line.weekDate + " | plan=" + line.planInput + " | real=" + line.realInput);
            assertEquals(target, line.weekDate, "只应包含版本上一周 " + target);
            assertTrue(line.realInput.multiply(java.math.BigDecimal.valueOf(100))
                            .compareTo(line.planInput.multiply(java.math.BigDecimal.valueOf(97))) < 0,
                    "存在 ≥97% 的行: " + line.projectName);
            if ("Nova".equalsIgnoreCase(line.pc)
                    && line.projectName.contains("Fiber KIT(MMC East)")
                    && line.realInput.compareTo(java.math.BigDecimal.valueOf(42)) == 0
                    && line.planInput.compareTo(java.math.BigDecimal.valueOf(100)) == 0) {
                found42 = true;
            }
            // ITLA Module 理论 1380/1269（注：网页 Tab 用库内近似理论；导出 sheet 才按公式求值，见 PpExportAchievementLiveTest）
            if (line.projectName.contains("ITLA")
                    && line.processStage.contains("Module")
                    && line.planInput.compareTo(java.math.BigDecimal.valueOf(1380)) == 0
                    && line.realInput.compareTo(java.math.BigDecimal.valueOf(1269)) == 0) {
                foundItla = true;
            }
        }
        assertTrue(found42, "Nova Fiber KIT(MMC East) 2026-11-01 100/42 = 42% 应在达成率（<97%）里");
        assertTrue(foundItla, "ITLA Module 理论 1380 / 实投 1269 = 91.9% 应在达成率（<97%）里");
    }

    @Test
    void weekAnchorMath() {
        // 版本 → 达成率周（历史边界=版本周周一所在周锚点）：全部按用户规则验证
        assertEquals(LocalDate.of(2026, 11, 1), PpAchievementQuery.targetWeek("202611W1"));   // 11.5→11.2→11.1
        assertEquals(LocalDate.of(2026, 11, 8), PpAchievementQuery.targetWeek("202611W2"));   // 11.12→11.9→11.8
        assertEquals(LocalDate.of(2026, 11, 15), PpAchievementQuery.targetWeek("202611W3"));
        assertEquals(LocalDate.of(2026, 11, 22), PpAchievementQuery.targetWeek("202611W4"));
        assertEquals(LocalDate.of(2026, 10, 22), PpAchievementQuery.targetWeek("202610W5"));  // 10.29→10.26→10.22
        assertEquals(LocalDate.of(2026, 9, 22), PpAchievementQuery.targetWeek("202610W1"));    // 10.1→9.28→9.22
        assertEquals(LocalDate.of(2026, 10, 1), PpAchievementQuery.targetWeek("202610W2"));    // 10.8→10.5→10.1
        assertEquals(LocalDate.of(2026, 10, 8), PpAchievementQuery.targetWeek("202610W3"));    // 10.15→10.12→10.8
        assertEquals(LocalDate.of(2026, 10, 15), PpAchievementQuery.targetWeek("202610W4"));   // 10.22→10.19→10.15
        // 锚点网格
        assertEquals(LocalDate.of(2026, 11, 8), PpAchievementQuery.weekAnchorOf(LocalDate.of(2026, 11, 11)));
        assertEquals(LocalDate.of(2026, 11, 1), PpAchievementQuery.weekAnchorOf(LocalDate.of(2026, 11, 7)));
        assertEquals(LocalDate.of(2026, 11, 22), PpAchievementQuery.weekAnchorOf(LocalDate.of(2026, 11, 30)));
        // 月边界：11.1 的上一格是 10.22
        assertEquals(LocalDate.of(2026, 10, 22), PpAchievementQuery.previousWeekAnchor(LocalDate.of(2026, 11, 1)));
    }
}
