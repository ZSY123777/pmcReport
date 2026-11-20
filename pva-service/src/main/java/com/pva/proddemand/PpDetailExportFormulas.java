package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 投产明细导出：周列默认公式（良率 PO、Module 联动），样式处理后再刷一遍以免被覆盖。 */
final class PpDetailExportFormulas {

    private static int cycleOfProjectModPo(List<PpModuleInputFormulas.RowRef> placed,
                                           PpModuleInputFormulas.RowRef self) {
        for (PpModuleInputFormulas.RowRef r : placed) {
            if (!self.projectKey.equals(r.projectKey) || !"MOD".equals(r.process) || !"PO".equals(r.item)) {
                continue;
            }
            if (r.factory.equalsIgnoreCase(self.factory) && r.cycle != 0) {
                return r.cycle;
            }
        }
        return self.cycle;
    }

    private PpDetailExportFormulas() {
    }

    /** 页面联动结果（用于公式格缓存值）：Module PI 取光学 Plan Output 的当前单元格值。 */
    private static String pageValueFor(Sheet sheet, int excelRow1, int col,
                                       List<PpModuleInputFormulas.RowRef> placed, List<Integer> weekCols) {
        PpModuleInputFormulas.RowRef self = null;
        for (PpModuleInputFormulas.RowRef r : placed) {
            if (r.excelRow1 == excelRow1) {
                self = r;
                break;
            }
        }
        if (self == null) {
            return null;
        }
        java.math.BigDecimal v = cachedModuleValue(sheet, self, col, placed, weekCols);
        return v == null ? null : v.stripTrailingZeros().toPlainString();
    }

    /** Module Plan Input 的缓存值：取同项目「同线别」光学 Plan Output 同周（或按周期偏移）的值。 */
    private static java.math.BigDecimal cachedModuleValue(Sheet sheet, PpModuleInputFormulas.RowRef self, int col,
                                                          List<PpModuleInputFormulas.RowRef> placed,
                                                          List<Integer> weekCols) {
        PpModuleInputFormulas.RowRef optical = null;
        for (PpModuleInputFormulas.RowRef r : placed) {
            if (!self.projectKey.equals(r.projectKey)) {
                continue;
            }
            if (!"OPT".equals(r.process) || !"PO".equals(r.item)
                    || !PpFactoryField.isBaselineFactory(r.factory)) {
                continue;
            }
            // 同线别优先：5000 MFG Module 取 1000 MFG 光学，不能取 1000 Lab
            if (optical == null) {
                optical = r;
            }
            if (sameLineName(self.line, r.line)) {
                optical = r;
                break;
            }
        }
        if (optical == null) {
            return null;
        }
        int srcCol = col;
        if (!self.factory.equalsIgnoreCase(optical.factory)) {
            int cycle = cycleOfProjectModPo(placed, self);
            int idx = weekCols.indexOf(col);
            int target = idx + cycle;
            if (idx < 0 || target < 0 || target >= weekCols.size()) {
                return null;
            }
            srcCol = weekCols.get(target);
        }
        Row orow = sheet.getRow(optical.excelRow1 - 1);
        if (orow == null) {
            return null;
        }
        Cell ocell = orow.getCell(srcCol - 1);
        if (ocell == null) {
            return null;
        }
        try {
            if (ocell.getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC) {
                return java.math.BigDecimal.valueOf(ocell.getNumericCellValue());
            }
            if (ocell.getCellType() == org.apache.poi.ss.usermodel.CellType.FORMULA
                    && ocell.getCachedFormulaResultType() == org.apache.poi.ss.usermodel.CellType.NUMERIC) {
                return java.math.BigDecimal.valueOf(ocell.getNumericCellValue());
            }
        } catch (RuntimeException ignored) {
            // 读取失败返回 null
        }
        return null;
    }

    private static boolean sameLineName(String a, String b) {
        String x = a == null ? "" : a.trim();
        String y = b == null ? "" : b.trim();
        return !x.isEmpty() && x.equalsIgnoreCase(y);
    }

    /**
     * 周列是否把库里的 QtyValue 写进格子。
     * Plan Output / 公式 Module Plan Input：无批注则留空走公式；有批注才写入手填数。
     */
    static boolean writeDbWeekQty(Map<String, Object> meta, Collection<Map<String, Object>> scopeRows, String note) {
        return writeDbWeekQty(meta, scopeRows, note, false);
    }

    /**
     * @param hasStoredQty 库里有 QtyValue（含上传时公式缓存/手填数）时，Plan Output 也应写回格子。
     */
    static boolean writeDbWeekQty(Map<String, Object> meta, Collection<Map<String, Object>> scopeRows, String note,
                                  boolean hasStoredQty) {
        if (note != null && !note.trim().isEmpty()) {
            return true;
        }
        String item = str(meta.get("Item")).toLowerCase(Locale.ROOT);
        if (item.contains("plan") && item.contains("output")) {
            return hasStoredQty;
        }
        if (item.contains("plan") && item.contains("input") && isModuleStage(meta.get("ProcessStage"))) {
            String line = projectLineKey(meta);
            int modPi = 0;
            for (Map<String, Object> r : scopeRows) {
                if (!projectLineKey(r).equals(line)) {
                    continue;
                }
                String it = str(r.get("Item")).toLowerCase(Locale.ROOT);
                if (it.contains("plan") && it.contains("input") && isModuleStage(r.get("ProcessStage"))) {
                    modPi++;
                }
            }
            if (modPi <= 1) {
                // 单厂区：库里有手填值就按手填值显示，没有走公式
                return hasStoredQty;
            }
            // 双厂区：基准厂或库里有手填值都按数值显示，另一厂空则走公式
            return hasStoredQty || PpFactoryField.isBaselineFactory(str(meta.get("BatchQty")));
        }
        return true;
    }

    private static boolean isModuleStage(Object stage) {
        String t = str(stage).toLowerCase(Locale.ROOT);
        return t.contains("module") || t.contains("模块");
    }

    /** 不看线别：项目名称 + 项目代码。 */
    private static String projectLineKey(Map<String, Object> row) {
        return str(row.get("ProjectName")) + "|" + str(row.get("ProjectCode"));
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    /**
     * 与导出公式链一致：优先第 3 行周表头；空则回退第 1、2 行日期带（用户看见的 yyyy/M/d）。
     */
    static java.time.LocalDate weekDateAtColumn(Sheet sheet, int headerRow1, int col0) {
        if (sheet == null || col0 < 0) {
            return null;
        }
        Row header = sheet.getRow(headerRow1 - 1);
        Row band0 = headerRow1 > 2 ? sheet.getRow(0) : null;
        java.time.LocalDate d = weekHeaderDate(header, band0, col0, headerRow1);
        if (d != null) {
            return d;
        }
        if (headerRow1 <= 2) {
            return null;
        }
        for (int bandRow0 : new int[]{1}) {
            Row band = sheet.getRow(bandRow0);
            if (band == null) {
                continue;
            }
            Cell cell = band.getCell(col0);
            d = PpExportSheetStyles.dateAt(cell);
            if (d == null && cell != null) {
                PpPeriodHeader h = PpPeriodHeader.parse(cell, col0 + 1);
                if (h != null && h.periodDate != null) {
                    d = h.periodDate;
                }
            }
            if (d != null) {
                return d;
            }
        }
        return null;
    }

    static java.time.LocalDate weekHeaderDate(Row header, Row dateBand, int col0, int headerRow1) {
        java.time.LocalDate d = PpExportSheetStyles.dateAt(header == null ? null : header.getCell(col0));
        if (d != null) {
            PpPeriodHeader h = PpPeriodHeader.parse(header.getCell(col0), col0 + 1);
            if (h != null && PpPeriodHeader.KIND_WEEK.equals(h.kind)) {
                return d;
            }
            if (PpExportSheetStyles.dateAt(header.getCell(col0)) != null) {
                return d;
            }
        }
        if (headerRow1 > 2 && dateBand != null) {
            PpPeriodHeader h = PpPeriodHeader.parse(dateBand.getCell(col0), col0 + 1);
            if (h != null && PpPeriodHeader.KIND_WEEK.equals(h.kind) && h.periodDate != null) {
                return h.periodDate;
            }
            d = PpExportSheetStyles.dateAt(dateBand.getCell(col0));
            if (d != null) {
                return d;
            }
        }
        return null;
    }

    /** 全量导出 XML 填完后，按表上已有行补写 Plan Output / Module Plan Input 公式。 */
    static void applyFromSheet(Sheet sheet, PpSheetLayout layout, int headerRow1, int dataStart1, int dataEnd1) {
        applyFromSheet(sheet, layout, headerRow1, dataStart1, dataEnd1, Map.of(), null);
    }

    static void applyFromSheet(Sheet sheet, PpSheetLayout layout, int headerRow1, int dataStart1, int dataEnd1,
                               Map<String, BigDecimal> yields) {
        applyFromSheet(sheet, layout, headerRow1, dataStart1, dataEnd1, yields, null);
    }

    /** @param versionNo 历史边界按版本算（≤ 版本上传周周一所在周锚点都算历史，公式格保持值） */
    static void applyFromSheet(Sheet sheet, PpSheetLayout layout, int headerRow1, int dataStart1, int dataEnd1,
                               Map<String, BigDecimal> yields, String versionNo) {
        if (sheet == null || layout == null || dataEnd1 < dataStart1) {
            return;
        }
        Row header = sheet.getRow(headerRow1 - 1);
        if (header == null) {
            return;
        }
        Row dateBand = headerRow1 > 2 ? sheet.getRow(0) : null;
        List<Integer> weekCols = new ArrayList<>();
        Map<Integer, java.time.LocalDate> colToDate = new java.util.HashMap<>();
        int last = Math.max(header.getLastCellNum(), dateBand == null ? 0 : dateBand.getLastCellNum());
        for (int c = Math.max(0, layout.itemCol + 1); c < last; c++) {
            java.time.LocalDate d = weekHeaderDate(header, dateBand, c, headerRow1);
            if (d != null) {
                weekCols.add(c + 1);
                colToDate.put(c + 1, d);
            }
        }
        if (weekCols.isEmpty()) {
            return;
        }
        List<PpModuleInputFormulas.RowRef> placed = new ArrayList<>();
        List<Map<String, Object>> placedMeta = new ArrayList<>();
        Map<String, Object> carried = new LinkedHashMap<>();
        for (int r = dataStart1; r <= dataEnd1; r++) {
            Row row = sheet.getRow(r - 1);
            if (row == null) {
                continue;
            }
            String pc = textAt(row, layout.pcCol);
            if (!pc.isEmpty()) {
                carried.put("PC", pc);
                putIfPresent(carried, "ProductFamily", textAt(row, layout.productFamilyCol));
                putIfPresent(carried, "PM", textAt(row, layout.pmCol));
                putIfPresent(carried, "ProjectName", textAt(row, layout.projectNameCol));
                putIfPresent(carried, "ProjectCode", textAt(row, layout.projectCodeCol));
                putIfPresent(carried, "BatchQty", textAt(row, layout.batchQtyCol));
                putIfPresent(carried, "LineType", textAt(row, layout.lineTypeCol));
                putIfPresent(carried, "ProcessStage", textAt(row, layout.processStageCol));
            }
            if (str(carried.get("PC")).isEmpty()) {
                continue;
            }
            Map<String, Object> meta = new LinkedHashMap<>(carried);
            String processSub = textAt(row, layout.processSubCol);
            if (!processSub.isEmpty()) {
                meta.put("ProcessSub", processSub);
            }
            String item = textAt(row, layout.itemCol);
            if (!item.isEmpty()) {
                meta.put("Item", item);
            }
            HashSet<Integer> manual = new HashSet<>();
            for (int col1 : weekCols) {
                Cell cell = row.getCell(col1 - 1);
                if (cell == null) {
                    continue;
                }
                // 数值格 = 库里的手填值（XML 阶段先清行再写），公式行也保留，不得被公式覆盖
                if (cell.getCellType() == CellType.NUMERIC) {
                    manual.add(col1);
                }
                if (PpAchievementQuery.isHistoricalForVersion(colToDate.get(col1), versionNo)) {
                    manual.add(col1);
                }
            }
            placed.add(new PpModuleInputFormulas.RowRef(r, meta, manual, layout.processSubCol + 1));
            placedMeta.add(meta);
        }
        applyWeekFormulas(sheet, layout, placed, placedMeta, weekCols, colToDate, versionNo);
    }

    private static void putIfPresent(Map<String, Object> meta, String key, String value) {
        if (value != null && !value.isEmpty()) {
            meta.put(key, value);
        }
    }

    private static String textAt(Row row, int col0) {
        if (row == null || col0 < 0) {
            return "";
        }
        try {
            return com.pva.excel.CellValues.rawCellText(row.getCell(col0)).trim();
        } catch (RuntimeException ex) {
            return "";
        }
    }

    static void applyWeekFormulas(Sheet sheet, PpSheetLayout layout,
                                  List<PpModuleInputFormulas.RowRef> placed,
                                  List<Map<String, Object>> placedMeta,
                                  List<Integer> weekCols) {
        applyWeekFormulas(sheet, layout, placed, placedMeta, weekCols, null, null);
    }

    static void applyWeekFormulas(Sheet sheet, PpSheetLayout layout,
                                  List<PpModuleInputFormulas.RowRef> placed,
                                  List<Map<String, Object>> placedMeta,
                                  List<Integer> weekCols,
                                  Map<Integer, java.time.LocalDate> colToDate) {
        applyWeekFormulas(sheet, layout, placed, placedMeta, weekCols, colToDate, null);
    }

    /** @param versionNo 历史边界按版本算：历史周保持值，不写公式 */
    static void applyWeekFormulas(Sheet sheet, PpSheetLayout layout,
                                  List<PpModuleInputFormulas.RowRef> placed,
                                  List<Map<String, Object>> placedMeta,
                                  List<Integer> weekCols,
                                  Map<Integer, java.time.LocalDate> colToDate,
                                  String versionNo) {
        applyWeekFormulas(sheet, layout, placed, placedMeta, weekCols, colToDate, versionNo, null);
    }

    static void applyWeekFormulas(Sheet sheet, PpSheetLayout layout,
                                  List<PpModuleInputFormulas.RowRef> placed,
                                  List<Map<String, Object>> placedMeta,
                                  List<Integer> weekCols,
                                  Map<Integer, java.time.LocalDate> colToDate,
                                  String versionNo,
                                  Map<Integer, Map<Integer, String>> pageValuesByRow) {
        if (sheet == null || layout == null || placed == null || weekCols == null || placed.isEmpty()) {
            return;
        }
        for (int i = 0; i < placed.size(); i++) {
            PpModuleInputFormulas.RowRef self = placed.get(i);
            Map<String, Object> meta = placedMeta != null && i < placedMeta.size()
                    ? placedMeta.get(i) : Map.of();
            PpDetailPeriodFormulas.writeMissingFormulas(sheet, layout, self.excelRow1, meta, weekCols,
                    self.manualWeekCols, colToDate, versionNo, placed);
        }
        for (PpModuleInputFormulas.RowRef self : placed) {
            for (int col : weekCols) {
                if (self.manualWeekCols.contains(col)) {
                    continue;
                }
                java.time.LocalDate wd = colToDate == null ? null : colToDate.get(col);
                if (PpAchievementQuery.isHistoricalForVersion(wd, versionNo)) {
                    continue;
                }
                String formula = PpModuleInputFormulas.formula(self, col, placed, weekCols);
                if (formula == null || formula.isEmpty()) {
                    continue;
                }
                // 页面这一格没有联动值时不写公式（避免导出比页面多出数）
                java.math.BigDecimal pageVal = null;
                if (pageValuesByRow != null) {
                    Map<Integer, String> pc = pageValuesByRow.get(self.excelRow1);
                    if (pc != null) {
                        String pv = pc.get(col);
                        if (pv != null && !pv.trim().isEmpty() && !"-".equals(pv.trim())) {
                            try {
                                pageVal = new java.math.BigDecimal(pv.trim().replace(",", ""));
                            } catch (RuntimeException ignored) {
                                pageVal = null;
                            }
                        }
                    }
                }
                if (pageVal == null) {
                    continue;
                }
                Row row = sheet.getRow(self.excelRow1 - 1);
                if (row == null) {
                    row = sheet.createRow(self.excelRow1 - 1);
                }
                Cell cell = row.getCell(col - 1);
                if (cell == null) {
                    cell = row.createCell(col - 1);
                }
                // 有值 / 已是公式的格子都跳过：有值优先，不被后写公式覆盖。
                if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.FORMULA
                        || cell.getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC) {
                    continue;
                }
                if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.STRING
                        && !cell.getStringCellValue().trim().isEmpty()) {
                    continue;
                }
                String stored = formula.startsWith("=") ? formula.substring(1) : formula;
                cell.setCellFormula(stored);
                // 立即补缓存值（页面联动结果），避免公式格打开显示 0
                String cachedText = pageValueFor(sheet, self.excelRow1, col, placed, weekCols);
                if (cachedText != null && !cachedText.trim().isEmpty()
                        && cell instanceof org.apache.poi.xssf.usermodel.XSSFCell) {
                    try {
                        java.math.BigDecimal dv = new java.math.BigDecimal(cachedText.trim().replace(",", ""));
                        ((org.apache.poi.xssf.usermodel.XSSFCell) cell).getCTCell()
                                .setV(dv.stripTrailingZeros().toPlainString());
                    } catch (RuntimeException ignored) {
                        // 非数值缓存跳过
                    }
                }
            }
        }
    }
}
