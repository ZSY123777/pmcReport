package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.util.Map;

/**
 * 投产明细周期格默认公式：Plan Output = 偏移后的 Input × 良率。
 * 良率按 项目名称 + 项目代码 + 制程 匹配（不看线别/厂区）。
 */
final class PpDetailPeriodFormulas {

    private static final String YIELD_SHEET = "良率";

    private PpDetailPeriodFormulas() {
    }

    static boolean supportsDefaultFormula(PpPeriodHeader ph) {
        return ph != null && PpPeriodHeader.KIND_WEEK.equals(ph.kind);
    }

    static String defaultFormula(PpSheetLayout layout, int excelRow1, int col1, Map<String, Object> meta) {
        return defaultFormula(layout, null, excelRow1, col1, meta);
    }

    static String defaultFormula(PpSheetLayout detailLayout, PpSheetLayout yieldLayout,
                                 int excelRow1, int col1, Map<String, Object> meta) {
        return defaultFormula(detailLayout, yieldLayout, excelRow1, col1, meta, null);
    }

    /** 所有公式格的唯一入口：Plan Output、Module Plan Input、月/年汇总都从这里取。 */
    static String defaultFormula(PpSheetLayout detailLayout, PpSheetLayout yieldLayout,
                                 int excelRow1, int col1, Map<String, Object> meta,
                                 java.util.List<Integer> weekCols) {
        return defaultFormula(detailLayout, yieldLayout, excelRow1, col1, meta, weekCols, null);
    }

    /**
     * @param placed 行引用列表（Module Plan Input 需要找同项目的光学 Plan Output 行）
     */
    static String defaultFormula(PpSheetLayout detailLayout, PpSheetLayout yieldLayout,
                                 int excelRow1, int col1, Map<String, Object> meta,
                                 java.util.List<Integer> weekCols,
                                 java.util.List<PpModuleInputFormulas.RowRef> placed) {
        if (detailLayout == null || meta == null) {
            return null;
        }
        String item = str(meta.get("Item"));
        if (isPlanOutput(item)) {
            Integer cycle = PpModulePlanInputCalc.cycleOf(meta.get("ProcessSub"));
            return planOutputYieldFormula(detailLayout, yieldLayout, excelRow1, col1, weekCols, cycle);
        }
        // Module 的 Plan Input：跟随光学的 Plan Output（页面同样写公式）
        if ("PI".equals(PpModuleInputFormulas.itemKind(item))
                && "MOD".equals(PpModuleInputFormulas.processKind(meta.get("ProcessStage")))
                && placed != null && weekCols != null) {
            for (PpModuleInputFormulas.RowRef self : placed) {
                if (self.excelRow1 != excelRow1) {
                    continue;
                }
                return PpModuleInputFormulas.formula(self, col1, placed, weekCols);
            }
        }
        return null;
    }

    static void writeMissingFormulas(Sheet sheet, PpSheetLayout layout, int excelRow1, Map<String, Object> meta,
                                      java.util.Collection<Integer> weekCols1Based,
                                      java.util.Set<Integer> manualCols1Based) {
        writeMissingFormulas(sheet, layout, excelRow1, meta, weekCols1Based, manualCols1Based, null, null);
    }

    static void writeMissingFormulas(Sheet sheet, PpSheetLayout layout, int excelRow1, Map<String, Object> meta,
                                      java.util.Collection<Integer> weekCols1Based,
                                      java.util.Set<Integer> manualCols1Based,
                                      java.util.Map<Integer, java.time.LocalDate> colToDate) {
        writeMissingFormulas(sheet, layout, excelRow1, meta, weekCols1Based, manualCols1Based, colToDate, null);
    }

    /** @param versionNo 历史边界按版本算：历史周保持值，不写公式 */
    static void writeMissingFormulas(Sheet sheet, PpSheetLayout layout, int excelRow1, Map<String, Object> meta,
                                      java.util.Collection<Integer> weekCols1Based,
                                      java.util.Set<Integer> manualCols1Based,
                                      java.util.Map<Integer, java.time.LocalDate> colToDate,
                                      String versionNo) {
        writeMissingFormulas(sheet, layout, excelRow1, meta, weekCols1Based, manualCols1Based, colToDate, versionNo,
                null);
    }

    static void writeMissingFormulas(Sheet sheet, PpSheetLayout layout, int excelRow1, Map<String, Object> meta,
                                      java.util.Collection<Integer> weekCols1Based,
                                      java.util.Set<Integer> manualCols1Based,
                                      java.util.Map<Integer, java.time.LocalDate> colToDate,
                                      String versionNo,
                                      java.util.List<PpModuleInputFormulas.RowRef> placed) {
        if (sheet == null || layout == null || weekCols1Based == null) {
            return;
        }
        PpSheetLayout yieldLayout = yieldLayoutOf(sheet);
        for (int col1 : weekCols1Based) {
            if (manualCols1Based != null && manualCols1Based.contains(col1)) {
                continue;
            }
            if (colToDate != null && PpAchievementQuery.isHistoricalForVersion(colToDate.get(col1), versionNo)) {
                continue;
            }
            String f = defaultFormula(layout, yieldLayout, excelRow1, col1, meta,
                    new java.util.ArrayList<>(weekCols1Based), placed);
            if (f == null) {
                continue;
            }
            Row row = sheet.getRow(excelRow1 - 1);
            if (row == null) {
                row = sheet.createRow(excelRow1 - 1);
            }
            Cell cell = row.getCell(col1 - 1);
            if (cell == null) {
                cell = row.createCell(col1 - 1);
            }
            // 已是公式的格子保留（可能已带缓存值），有值的格子也不覆盖；只给真正的空格写公式。
            if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.FORMULA
                    || cell.getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC) {
                continue;
            }
            if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.STRING
                    && !cell.getStringCellValue().trim().isEmpty()) {
                continue;
            }
            cell.setCellFormula(stripLeadingEquals(f));
        }
    }

    /** 供导出侧取良率表布局（列位置）。 */
    static PpSheetLayout yieldLayoutFor(Sheet detail) {
        return yieldLayoutOf(detail);
    }

    private static PpSheetLayout yieldLayoutOf(Sheet detail) {        if (detail == null || detail.getWorkbook() == null) {
            return null;
        }
        for (int i = 0; i < detail.getWorkbook().getNumberOfSheets(); i++) {
            Sheet s = detail.getWorkbook().getSheetAt(i);
            if (s != null && s.getSheetName() != null && s.getSheetName().contains(YIELD_SHEET)) {
                try {
                    return PpSheetLayout.forYieldOrDetailHeader(s.getRow(PpPlanSheetRows.HEADER_ROW_0));
                } catch (RuntimeException ex) {
                    return null;
                }
            }
        }
        return null;
    }

    /**
     * Plan Output = 源周输入 × 良率。
     *
     * <p>源周列在 Java 侧直接按制程周期做列偏移算好（如 -4 就往左 4 个周列），
     * 公式里只出现固定单元格引用，不再嵌套 OFFSET / COUNT 判断，短且直观。</p>
     */
    private static String planOutputYieldFormula(PpSheetLayout detail, PpSheetLayout yield,
                                                 int excelRow1, int col1) {
        return planOutputYieldFormula(detail, yield, excelRow1, col1, null, null);
    }

    /**
     * @param weekCols   全部周列（1-based，升序），用于按制程周期做列偏移
     * @param cycle      制程周期（负数表示回推），为空按 0
     * @param openFrom   可填起点：源周早于它视为已发生 → 用 Real Input，否则 Plan Input
     */
    static String planOutputYieldFormula(PpSheetLayout detail, PpSheetLayout yield,
                                         int excelRow1, int col1,
                                         java.util.List<Integer> weekCols, Integer cycle) {
        int srcCol1 = sourceWeekCol1(weekCols, col1, cycle);
        if (srcCol1 <= 0) {
            return null;
        }
        String src = PpExportTemplateTrim.columnName(srcCol1);
        int piRow = Math.max(1, excelRow1 - 1);
        int riRow = Math.max(1, excelRow1 - 2);
        // 源周是否已发生：直接看源周表头日期与可填起点
        java.time.LocalDate openFrom = PpWeekWindow.editableFrom(PpWeekWindow.today());
        String input;
        if (openFrom != null && weekCols != null && cycle != null) {
            long serial = java.time.temporal.ChronoUnit.DAYS.between(
                    java.time.LocalDate.of(1899, 12, 30), openFrom);
            String head = src + "$1";
            input = "IF(N(" + head + ")<" + serial + "," + src + riRow + "," + src + piRow + ")";
        } else {
            input = src + piRow;
        }
        String yieldCell = yieldCellFor(detail, yield, excelRow1, srcCol1);
        if (yieldCell == null) {
            return null;
        }
        // 源输入为空 → 返回空白（与页面一致，不要显示 0）；有值才算 输入×良率。
        String srcCell = input.startsWith("IF(") ? null : input;
        if (srcCell != null) {
            return "IFERROR(IF(COUNT(" + srcCell + ")=0,\"\",IF(" + srcCell + "=0,0," + srcCell + "*"
                    + yieldCell + ")),\"\")";
        }
        return "IFERROR(" + input + "*" + yieldCell + ",\"\")";
    }

    /** 源周列号：按周列序列回推 cycle 个周（不是按日历列号硬减）。 */
    static int sourceWeekCol1(java.util.List<Integer> weekCols, int col1, Integer cycle) {
        int k = cycle == null ? 0 : cycle;
        if (weekCols == null || weekCols.isEmpty()) {
            return k == 0 ? col1 : -1;
        }
        int idx = weekCols.indexOf(col1);
        if (idx < 0) {
            return -1;
        }
        int target = idx + k;
        if (target < 0 || target >= weekCols.size()) {
            return -1;
        }
        return weekCols.get(target);
    }

    /** 良率单元格：同项目+代码+制程、源周列。 */
    private static String yieldCellFor(PpSheetLayout detail, PpSheetLayout yield, int excelRow1, int srcCol1) {
        String yCol = PpExportTemplateTrim.columnName(srcCol1);
        if (yield != null && yield.projectNameCol >= 0 && yield.projectCodeCol >= 0 && yield.processStageCol >= 0
                && detail.projectNameCol >= 0 && detail.projectCodeCol >= 0 && detail.processStageCol >= 0) {
            String dName = PpExportTemplateTrim.columnName(detail.projectNameCol + 1) + excelRow1;
            String dCode = PpExportTemplateTrim.columnName(detail.projectCodeCol + 1) + excelRow1;
            String dProc = PpExportTemplateTrim.columnName(detail.processStageCol + 1) + excelRow1;
            int dataRow = PpPlanSheetRows.DATA_START_ROW_1;
            String yName = PpExportTemplateTrim.columnName(yield.projectNameCol + 1);
            String yCode = PpExportTemplateTrim.columnName(yield.projectCodeCol + 1);
            String yProc = PpExportTemplateTrim.columnName(yield.processStageCol + 1);
            return "SUMIFS('" + YIELD_SHEET + "'!" + yCol + "$" + dataRow + ":" + yCol + "$4000,"
                    + "'" + YIELD_SHEET + "'!" + yName + "$" + dataRow + ":" + yName + "$4000," + dName + ","
                    + "'" + YIELD_SHEET + "'!" + yCode + "$" + dataRow + ":" + yCode + "$4000," + dCode + ","
                    + "'" + YIELD_SHEET + "'!" + yProc + "$" + dataRow + ":" + yProc + "$4000," + dProc + ")";
        }
        return null;
    }

    private static int legacyYieldKeyCol1(PpSheetLayout layout) {
        if (layout.joinColEnd >= layout.joinColStart + 1) {
            return layout.joinColStart + 2;
        }
        return layout.joinColStart + 1;
    }

    private static boolean isPlanOutput(String item) {
        String t = item == null ? "" : item.trim().toLowerCase();
        return t.contains("plan") && t.contains("output");
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static String stripLeadingEquals(String formula) {
        String f = formula == null ? "" : formula.trim();
        return f.startsWith("=") ? f.substring(1) : f;
    }
}
