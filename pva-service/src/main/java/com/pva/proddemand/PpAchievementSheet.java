package com.pva.proddemand;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.CellValue;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.springframework.jdbc.core.JdbcTemplate;

import java.awt.Color;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 达成率（<97%）：只生成上一周实投/理论 &lt; 97% 的行。两边都是 0、100% 以及 ≥97% 不进这张表。 */
final class PpAchievementSheet {

    static final String SHEET_NAME = "达成率（<97%）";

    private PpAchievementSheet() {
    }

    static void write(Workbook wb, Sheet detail, PpSheetLayout layout) {
        write(wb, detail, layout, null);
    }

    /**
     * 全量导出用：直接对导出明细的单元格求值（含 Module Plan Input 的公式理论值，
     * 与用户在表里看到的数完全一致），列出上一周实投 < 理论×97% 的行。
     */
    static void write(Workbook wb, Sheet detail, PpSheetLayout layout, String versionNo) {
        if (wb == null || detail == null || layout == null) {
            return;
        }
        int existing = wb.getSheetIndex(SHEET_NAME);
        if (existing >= 0) {
            wb.removeSheetAt(existing);
        }
        List<Integer> weeks = weekColumns(detail, layout);
        if (weeks.isEmpty()) {
            return;
        }
        Map<String, Pair> pairs = pairRows(detail, layout);
        if (pairs.isEmpty()) {
            return;
        }
        Sheet sheet = wb.createSheet(SHEET_NAME);
        FormulaEvaluator evaluator = wb.getCreationHelper().createFormulaEvaluator();
        CellStyle header = headerStyle(wb);
        CellStyle text = textStyle(wb, false);
        CellStyle date = textStyle(wb, true);
        CellStyle qty = integerStyle(wb, text);
        CellStyle pct = percentStyle(wb, text);
        LocalDate previousWeek = versionNo != null ? PpAchievementQuery.targetWeek(versionNo)
                : PpAchievementQuery.previousWeekAnchor(LocalDate.now());
        String[] titles = {"PC", "项目名称", "厂区", "线别", "制程", "周次", "理论Plan Input", "实投Real Input", "达成率"};
        Row head = sheet.createRow(0);
        for (int c = 0; c < titles.length; c++) {
            Cell cell = head.createCell(c);
            cell.setCellValue(titles[c]);
            cell.setCellStyle(header);
        }
        String quoted = "'" + detail.getSheetName().replace("'", "''") + "'";
        int excelRow = 2;
        int debugPairs = 0;
        int debugTargetHit = 0;
        int debugPlanNull = 0;
        int debugIncluded = 0;
        for (Pair pair : pairs.values()) {
            if (pair.planRow1 <= 0 || pair.realRow1 <= 0) {
                continue;
            }
            debugPairs++;
            for (int col0 : weeks) {
                LocalDate day = PpExportSheetStyles.dateAt(detail.getRow(PpPlanSheetRows.HEADER_ROW_0).getCell(col0));
                if (previousWeek != null && (day == null || !day.equals(previousWeek))) {
                    continue;
                }
                debugTargetHit++;
                Row planSrc = detail.getRow(pair.planRow1 - 1);
                Row realSrc = detail.getRow(pair.realRow1 - 1);
                BigDecimal planQty = numberOf(planSrc == null ? null : planSrc.getCell(col0), evaluator);
                if (planQty == null) {
                    debugPlanNull++;
                }
                BigDecimal realQty = numberOf(realSrc == null ? null : realSrc.getCell(col0), evaluator);
                if (!include(planQty, realQty)) {
                    continue;
                }
                debugIncluded++;
                Row row = sheet.createRow(excelRow - 1);
                put(row, 0, pair.pc, text);
                put(row, 1, pair.project, text);
                put(row, 2, pair.factory, text);
                put(row, 3, pair.line, text);
                put(row, 4, pair.process, text);
                Cell week = row.createCell(5);
                if (day != null) {
                    week.setCellValue(java.sql.Date.valueOf(day));
                }
                week.setCellStyle(date);
                String col = PpExportTemplateTrim.columnName(col0 + 1);
                String planRef = quoted + "!" + col + pair.planRow1;
                String realRef = quoted + "!" + col + pair.realRow1;
                Cell plan = row.createCell(6);
                plan.setCellFormula(planRef);
                plan.setCellStyle(qty);
                Cell real = row.createCell(7);
                real.setCellFormula(realRef);
                real.setCellStyle(qty);
                Cell rate = row.createCell(8);
                rate.setCellFormula(realRef + "/" + planRef);
                rate.setCellStyle(pct);
                excelRow++;
            }
        }
        if (excelRow == 2) {
            org.slf4j.LoggerFactory.getLogger(PpAchievementSheet.class).info(
                    "pp achievement detail-eval empty: pairs={} targetCells={} planNull={} included={} targetWeek={}",
                    debugPairs, debugTargetHit, debugPlanNull, debugIncluded, previousWeek);
            wb.removeSheetAt(wb.getSheetIndex(SHEET_NAME));
            return;
        }
        for (int c = 0; c < titles.length; c++) {
            sheet.setColumnWidth(c, (c == 1 ? 28 : 16) * 256);
        }
        sheet.setAutoFilter(new CellRangeAddress(0, excelRow - 2, 0, titles.length - 1));
        sheet.createFreezePane(0, 1);
        placeSecondToLast(wb);
    }

    /** 全量导出：与网页达成率 Tab 同源（库表 Plan/Real Input）。 */
    static void write(Workbook wb, JdbcTemplate jdbc, String uploadUser, String versionNo, String restrictPc) {
        if (wb == null || jdbc == null) {
            return;
        }
        int existing = wb.getSheetIndex(SHEET_NAME);
        if (existing >= 0) {
            wb.removeSheetAt(existing);
        }
        List<PpAchievementQuery.Line> lines = PpAchievementQuery.load(jdbc, uploadUser, versionNo, restrictPc);
        if (lines.isEmpty()) {
            return;
        }
        Sheet sheet = wb.createSheet(SHEET_NAME);
        CellStyle header = headerStyle(wb);
        CellStyle text = textStyle(wb, false);
        CellStyle date = textStyle(wb, true);
        CellStyle qty = integerStyle(wb, text);
        CellStyle pct = percentStyle(wb, text);
        String[] titles = {"PC", "项目名称", "厂区", "线别", "制程", "周次", "理论Plan Input", "实投Real Input", "达成率"};
        Row head = sheet.createRow(0);
        for (int c = 0; c < titles.length; c++) {
            Cell cell = head.createCell(c);
            cell.setCellValue(titles[c]);
            cell.setCellStyle(header);
        }
        int excelRow = 2;
        for (PpAchievementQuery.Line line : lines) {
            Row row = sheet.createRow(excelRow - 1);
            put(row, 0, line.pc, text);
            put(row, 1, line.projectName, text);
            put(row, 2, line.batchQty, text);
            put(row, 3, line.lineType, text);
            put(row, 4, line.processStage, text);
            Cell week = row.createCell(5);
            if (line.weekDate != null) {
                week.setCellValue(java.sql.Date.valueOf(line.weekDate));
            }
            week.setCellStyle(date);
            Cell plan = row.createCell(6);
            plan.setCellValue(line.planInput.doubleValue());
            plan.setCellStyle(qty);
            Cell real = row.createCell(7);
            real.setCellValue(line.realInput.doubleValue());
            real.setCellStyle(qty);
            Cell rate = row.createCell(8);
            if (line.planInput.compareTo(BigDecimal.ZERO) != 0) {
                rate.setCellValue(line.realInput.divide(line.planInput, 4, java.math.RoundingMode.HALF_UP)
                        .doubleValue());
            }
            rate.setCellStyle(pct);
            excelRow++;
        }
        for (int c = 0; c < titles.length; c++) {
            sheet.setColumnWidth(c, (c == 1 ? 28 : 16) * 256);
        }
        sheet.setAutoFilter(new CellRangeAddress(0, excelRow - 2, 0, titles.length - 1));
        sheet.createFreezePane(0, 1);
        placeSecondToLast(wb);
    }

    /** 理论为 0（含两边都是 0）或达成率 ≥ 97% 时不生成。 */
    static boolean include(BigDecimal plan, BigDecimal real) {
        if (plan == null || plan.compareTo(BigDecimal.ZERO) == 0) {
            return false;
        }
        BigDecimal actual = real == null ? BigDecimal.ZERO : real;
        return actual.multiply(BigDecimal.valueOf(100)).compareTo(plan.multiply(new BigDecimal("97"))) < 0;
    }

    static void placeSecondToLast(Workbook wb) {
        if (wb == null) {
            return;
        }
        int idx = wb.getSheetIndex(SHEET_NAME);
        if (idx < 0 || wb.getNumberOfSheets() < 2) {
            return;
        }
        wb.setSheetOrder(SHEET_NAME, wb.getNumberOfSheets() - 2);
    }

    private static BigDecimal numberOf(Cell cell, FormulaEvaluator evaluator) {
        if (cell == null) {
            return null;
        }
        try {
            CellType type = cell.getCellType();
            if (type == CellType.FORMULA && evaluator != null) {
                CellValue cv = evaluator.evaluate(cell);
                if (cv == null) {
                    return null;
                }
                if (cv.getCellType() == CellType.NUMERIC) {
                    return BigDecimal.valueOf(cv.getNumberValue());
                }
                if (cv.getCellType() == CellType.STRING) {
                    return parseNumber(cv.getStringValue());
                }
                return null;
            }
            if (type == CellType.NUMERIC) {
                return BigDecimal.valueOf(cell.getNumericCellValue());
            }
            if (type == CellType.STRING) {
                return parseNumber(cell.getStringCellValue());
            }
        } catch (RuntimeException ignored) {
            return null;
        }
        return null;
    }

    private static BigDecimal parseNumber(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim().replace(",", "");
        if (trimmed.isEmpty() || "-".equals(trimmed)) {
            return null;
        }
        try {
            return new BigDecimal(trimmed);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static Map<String, Pair> pairRows(Sheet detail, PpSheetLayout layout) {
        Map<String, Pair> pairs = new LinkedHashMap<>();
        String pc = "";
        String project = "";
        String factory = "";
        String line = "";
        String process = "";
        int last = detail.getLastRowNum();
        for (int r = 3; r <= last; r++) {
            Row row = detail.getRow(r);
            if (row == null) {
                continue;
            }
            String pcCell = literalText(row, layout.pcCol);
            if (!pcCell.isEmpty()) {
                pc = pcCell;
                project = literalText(row, layout.projectNameCol);
                factory = PpFactoryField.factoryKey(literalText(row, layout.batchQtyCol));
                line = literalText(row, layout.lineTypeCol);
                process = literalText(row, layout.processStageCol);
            }
            String item = PpModuleInputFormulas.itemKind(text(row, layout.itemCol));
            if (!"PI".equals(item) && !"RI".equals(item)) {
                continue;
            }
            if (pc.isEmpty()) {
                continue;
            }
            String keyPc = pc;
            String keyProject = project;
            String keyFactory = factory;
            String keyLine = line;
            String keyProcess = process;
            String key = keyPc + "|" + keyProject + "|" + keyFactory + "|" + keyLine + "|" + keyProcess;
            Pair pair = pairs.computeIfAbsent(key,
                    k -> new Pair(keyPc, keyProject, keyFactory, keyLine, keyProcess));
            if ("PI".equals(item)) {
                pair.planRow1 = r + 1;
            } else {
                pair.realRow1 = r + 1;
            }
        }
        return pairs;
    }

    private static List<Integer> weekColumns(Sheet detail, PpSheetLayout layout) {
        List<Integer> cols = new ArrayList<>();
        Row header = detail.getRow(PpPlanSheetRows.HEADER_ROW_0);
        if (header == null) {
            return cols;
        }
        short last = header.getLastCellNum();
        for (int c = layout.itemCol + 1; c < last; c++) {
            if (PpExportSheetStyles.dateAt(header.getCell(c)) != null) {
                cols.add(c);
            }
        }
        return cols;
    }

    private static void put(Row row, int col, String value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value == null ? "" : value);
        cell.setCellStyle(style);
    }

    private static String text(Row row, int col0) {
        if (row == null || col0 < 0) {
            return "";
        }
        Cell cell = row.getCell(col0);
        if (cell == null) {
            return "";
        }
        return com.pva.excel.CellValues.rawCellText(cell).trim();
    }

    /** 只读字面值：子行的元数据列是跟随公式（无缓存值，读出来是 "0"），须继承上一行携带值。 */
    private static String literalText(Row row, int col0) {
        if (row == null || col0 < 0) {
            return "";
        }
        Cell cell = row.getCell(col0);
        if (cell == null || cell.getCellType() == CellType.FORMULA) {
            return "";
        }
        return com.pva.excel.CellValues.rawCellText(cell).trim();
    }

    private static CellStyle headerStyle(Workbook wb) {
        XSSFCellStyle style = (XSSFCellStyle) wb.createCellStyle();
        style.setFillForegroundColor(new XSSFColor(new Color(207, 226, 243), null));
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        border(style);
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        Font font = wb.createFont();
        font.setFontName("Calibri");
        font.setBold(true);
        font.setFontHeightInPoints((short) 9);
        style.setFont(font);
        return style;
    }

    private static CellStyle textStyle(Workbook wb, boolean date) {
        XSSFCellStyle style = (XSSFCellStyle) wb.createCellStyle();
        border(style);
        style.setAlignment(HorizontalAlignment.LEFT);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        Font font = wb.createFont();
        font.setFontName("Calibri");
        font.setFontHeightInPoints((short) 9);
        style.setFont(font);
        if (date) {
            style.setDataFormat(wb.createDataFormat().getFormat("yyyy/m/d"));
        }
        return style;
    }

    /** 显示成整数，格子里仍是明细上的实际数。 */
    private static CellStyle integerStyle(Workbook wb, CellStyle base) {
        CellStyle style = wb.createCellStyle();
        style.cloneStyleFrom(base);
        style.setDataFormat(wb.createDataFormat().getFormat("#,##0"));
        return style;
    }

    private static CellStyle percentStyle(Workbook wb, CellStyle base) {
        CellStyle style = wb.createCellStyle();
        style.cloneStyleFrom(base);
        style.setDataFormat(wb.createDataFormat().getFormat("0%"));
        return style;
    }

    private static void border(XSSFCellStyle style) {
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
    }

    private static final class Pair {
        final String pc;
        final String project;
        final String factory;
        final String line;
        final String process;
        int planRow1;
        int realRow1;

        Pair(String pc, String project, String factory, String line, String process) {
            this.pc = pc;
            this.project = project;
            this.factory = factory;
            this.line = line;
            this.process = process;
        }
    }
}
