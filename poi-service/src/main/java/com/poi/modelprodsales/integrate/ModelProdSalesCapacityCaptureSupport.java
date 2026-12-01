package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderNames;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCell;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 从分厂表读取「瓶颈投产-产能」「模块-产能」的月格和周格。
 * 一套的键是项目号、大机种、机种-DP/MRP、客户、配置。
 * 填进目标表时只写周格。「瓶颈投产-产能」和「模块-产能」的月格保持 SUM(四周)，不改。
 */
public final class ModelProdSalesCapacityCaptureSupport {

    public static final String CAT_BOTTLENECK = "瓶颈投产-产能";
    public static final String CAT_OPTICAL = "瓶颈投产-光学产能";
    public static final String CAT_MODULE = "模块-产能";

    private ModelProdSalesCapacityCaptureSupport() {
    }

    public static final class Captured {
        public String plant = "";
        public String projectNo = "";
        public String majorModel = "";
        public String model = "";
        public String customer = "";
        public String config = "";
        public String category = "";
        public Long id;
        public final Map<String, String> months = new LinkedHashMap<String, String>();
        public final Map<String, String> weeks = new LinkedHashMap<String, String>();
    }

    public static final class ApplyResult {
        public int written;
        public int matchedRows;
        public final List<String> missed = new ArrayList<String>();
        public final List<Map<String, String>> missedRows = new ArrayList<Map<String, String>>();
        public final Set<String> hitKeys = new LinkedHashSet<String>();
        public final Set<String> missKeys = new LinkedHashSet<String>();
        public final Map<String, List<Long>> idsByKey = new LinkedHashMap<String, List<Long>>();
    }

    public static String canonicalCategory(String text) {
        String value = foldCategory(text);
        if (value.isEmpty()) {
            return "";
        }
        if ("瓶颈投产产能".equals(value) || "瓶颈投产光学产能".equals(value)) {
            return CAT_BOTTLENECK;
        }
        if ("模块产能".equals(value)) {
            return CAT_MODULE;
        }
        return "";
    }

    /** 去掉空白和各种横线，旧名「瓶颈投产-光学产能」与「瓶颈投产-产能」折成可比较的字。 */
    private static String foldCategory(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch == ' ' || ch == '\u00A0' || ch == '\u3000' || ch == '\t' || ch == '\r' || ch == '\n') {
                continue;
            }
            if (ch == '-' || ch == '－' || ch == '—' || ch == '–' || ch == '−' || ch == '‐' || ch == '‒') {
                continue;
            }
            out.append(ch);
        }
        return out.toString();
    }

    public static List<Captured> read(Workbook workbook) {
        List<Captured> out = new ArrayList<Captured>();
        if (workbook == null) {
            return out;
        }
        for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
            Sheet sheet = workbook.getSheetAt(i);
            if (sheet == null || skipSheet(sheet.getSheetName())) {
                continue;
            }
            int header = findHeader(sheet);
            if (header < 0) {
                continue;
            }
            int projectCol = columnOf(sheet, header, "项目号");
            int majorCol = columnOf(sheet, header, "大机种");
            int modelCol = columnOf(sheet, header, "机种-DP/MRP");
            int customerCol = columnOf(sheet, header, "客户");
            int configCol = columnOf(sheet, header, "配置");
            int catCol = categoryColumn(sheet, header);
            if (projectCol < 0 || catCol < 0) {
                continue;
            }
            List<Integer> monthCols = columnsMatching(sheet, header, true);
            List<Integer> weekCols = columnsMatching(sheet, header, false);
            String[] key = new String[] {"", "", "", "", ""};
            int last = sheet.getLastRowNum();
            for (int r = header + 1; r <= last; r++) {
                String category = ModelProdSalesCellReader.read(sheet, r, catCol);
                String projectNo = ModelProdSalesCellReader.read(sheet, r, projectCol);
                if (category.startsWith("销售预测") || !projectNo.isEmpty()) {
                    key = new String[] {
                            projectNo,
                            readCol(sheet, r, majorCol),
                            readCol(sheet, r, modelCol),
                            readCol(sheet, r, customerCol),
                            readCol(sheet, r, configCol)
                    };
                }
                String canon = canonicalCategory(category);
                if (canon.isEmpty()) {
                    continue;
                }
                if (key[0].isEmpty() && key[1].isEmpty() && key[2].isEmpty()
                        && key[3].isEmpty() && key[4].isEmpty()) {
                    continue;
                }
                Captured row = new Captured();
                row.plant = sheet.getSheetName() == null ? "" : sheet.getSheetName().trim();
                row.projectNo = key[0];
                row.majorModel = key[1];
                row.model = key[2];
                row.customer = key[3];
                row.config = key[4];
                row.category = canon;
                putValues(sheet, r, header, monthCols, row.months);
                putValues(sheet, r, header, weekCols, row.weeks);
                if (row.months.isEmpty() && row.weeks.isEmpty()) {
                    continue;
                }
                out.add(row);
            }
        }
        return out;
    }

    public static ApplyResult compare(Workbook workbook, List<Captured> rows) {
        return match(workbook, rows, false);
    }

    public static ApplyResult apply(Workbook workbook, List<Captured> rows) {
        return match(workbook, rows, true);
    }

    private static ApplyResult match(Workbook workbook, List<Captured> rows, boolean write) {
        ApplyResult result = new ApplyResult();
        if (workbook == null || rows == null) {
            return result;
        }
        for (int i = 0; i < rows.size(); i++) {
            Captured row = rows.get(i);
            if (row == null) {
                continue;
            }
            rememberRow(result, row);
            Sheet sheet = workbook.getSheet(row.plant);
            if (sheet == null) {
                addMiss(result, row, "没有分厂表「" + row.plant + "」");
                continue;
            }
            int header = findHeader(sheet);
            int catCol = header < 0 ? -1 : categoryColumn(sheet, header);
            int projectCol = header < 0 ? -1 : columnOf(sheet, header, "项目号");
            if (header < 0 || catCol < 0 || projectCol < 0) {
                addMiss(result, row, "表「" + row.plant + "」没有项目号和类别表头");
                continue;
            }
            int target = findTargetRow(sheet, header, projectCol, catCol, row);
            if (target < 0) {
                addMiss(result, row, "没有对上的项目");
                continue;
            }
            if (write) {
                keepMonthSums(sheet, target, header);
            }
            int wrote = write
                    ? writeMap(sheet, target, header, row.weeks, false)
                    : countMap(sheet, header, row.weeks, false);
            if (wrote > 0) {
                result.matchedRows++;
                result.written += wrote;
                result.hitKeys.add(projectKey(row));
            } else {
                addMiss(result, row, "表头里没有对应的周");
            }
        }
        return result;
    }

    private static int findTargetRow(Sheet sheet, int header, int projectCol, int catCol, Captured row) {
        int majorCol = columnOf(sheet, header, "大机种");
        int modelCol = columnOf(sheet, header, "机种-DP/MRP");
        int customerCol = columnOf(sheet, header, "客户");
        int configCol = columnOf(sheet, header, "配置");
        String[] key = new String[] {"", "", "", "", ""};
        int suiteStart = -1;
        int last = sheet.getLastRowNum();
        int found = -1;
        for (int r = header + 1; r <= last; r++) {
            String category = ModelProdSalesCellReader.read(sheet, r, catCol);
            String projectNo = ModelProdSalesCellReader.read(sheet, r, projectCol);
            if (category.startsWith("销售预测") || !projectNo.isEmpty()) {
                key = new String[] {
                        projectNo,
                        readCol(sheet, r, majorCol),
                        readCol(sheet, r, modelCol),
                        readCol(sheet, r, customerCol),
                        readCol(sheet, r, configCol)
                };
                suiteStart = r;
            }
            if (suiteStart < 0 || !sameKey(key, row)) {
                continue;
            }
            String want = canonicalCategory(row.category);
            if (!want.isEmpty() && want.equals(canonicalCategory(category))) {
                found = r;
            }
        }
        return found;
    }

    private static boolean sameKey(String[] key, Captured row) {
        return key[0].equals(row.projectNo)
                && key[1].equals(row.majorModel)
                && key[2].equals(row.model)
                && key[3].equals(row.customer)
                && key[4].equals(row.config);
    }

    /** 这两行的月格始终是当月四周合计。已是公式的不动，被写成数字的改回 SUM。 */
    private static void keepMonthSums(Sheet sheet, int row, int header) {
        Row headerRow = sheet.getRow(header);
        if (headerRow == null) {
            return;
        }
        Map<String, List<Integer>> weeksByMonth = new LinkedHashMap<String, List<Integer>>();
        short last = headerRow.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String title = ModelProdSalesCellReader.read(sheet, header, c);
            if (!isWeekHeader(title)) {
                continue;
            }
            String[] parts = title.trim().split("/");
            if (parts.length < 2) {
                continue;
            }
            String key = monthKey(parts[0], parts[1]);
            List<Integer> cols = weeksByMonth.get(key);
            if (cols == null) {
                cols = new ArrayList<Integer>();
                weeksByMonth.put(key, cols);
            }
            cols.add(Integer.valueOf(c));
        }
        int excelRow = row + 1;
        for (int c = 0; c < last; c++) {
            String title = ModelProdSalesCellReader.read(sheet, header, c);
            if (!isMonthHeader(title)) {
                continue;
            }
            String[] parts = title.trim().split("-");
            if (parts.length < 2) {
                continue;
            }
            int year = Integer.parseInt(parts[0]);
            List<Integer> cols = weeksByMonth.get(monthKey(String.valueOf(year % 100), parts[1]));
            if (cols == null || cols.isEmpty()) {
                continue;
            }
            Cell cell = cell(sheet, row, c);
            if (cell.getCellType() == CellType.FORMULA) {
                continue;
            }
            int first = cols.get(0).intValue();
            int end = cols.get(cols.size() - 1).intValue();
            if (end - first + 1 != cols.size()) {
                continue;
            }
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                    cell, ModelProdSalesExcelFormula.sumMonthWeeks(first, end, excelRow));
        }
    }

    private static String monthKey(String yearText, String monthText) {
        int year = Integer.parseInt(yearText.trim());
        int month = Integer.parseInt(monthText.trim());
        return (year % 100) + "/" + month;
    }

    private static int countMap(Sheet sheet, int header, Map<String, String> values, boolean month) {
        if (values == null || values.isEmpty()) {
            return 0;
        }
        Row headerRow = sheet.getRow(header);
        if (headerRow == null) {
            return 0;
        }
        int found = 0;
        short last = headerRow.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String title = ModelProdSalesCellReader.read(sheet, header, c);
            if (month ? !isMonthHeader(title) : !isWeekHeader(title)) {
                continue;
            }
            String value = values.get(title);
            if (value == null || value.trim().isEmpty()) {
                continue;
            }
            found++;
        }
        return found;
    }

    private static int writeMap(Sheet sheet, int row, int header, Map<String, String> values, boolean month) {
        if (values == null || values.isEmpty()) {
            return 0;
        }
        int wrote = 0;
        Row headerRow = sheet.getRow(header);
        if (headerRow == null) {
            return 0;
        }
        short last = headerRow.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String title = ModelProdSalesCellReader.read(sheet, header, c);
            if (month ? !isMonthHeader(title) : !isWeekHeader(title)) {
                continue;
            }
            String value = values.get(title);
            if (value == null || value.trim().isEmpty()) {
                continue;
            }
            Cell cell = cell(sheet, row, c);
            writeValue(cell, value.trim());
            wrote++;
        }
        return wrote;
    }

    private static void writeValue(Cell cell, String value) {
        clearFormula(cell);
        if (value.matches("-?\\d+(\\.\\d+)?")) {
            cell.setCellValue(Double.parseDouble(value));
            return;
        }
        cell.setCellValue(value);
    }

    /** 公式版周格是公式 0。只改缓存的话，Excel 打开会按公式算回 0。月格不写，合计公式留着。 */
    private static void clearFormula(Cell cell) {
        if (cell instanceof XSSFCell) {
            CTCell ct = ((XSSFCell) cell).getCTCell();
            if (ct.isSetF()) {
                ct.unsetF();
            }
            return;
        }
        if (cell.getCellType() == CellType.FORMULA) {
            cell.setBlank();
        }
    }

    private static void putValues(Sheet sheet, int row, int header, List<Integer> cols, Map<String, String> into) {
        for (int i = 0; i < cols.size(); i++) {
            int col = cols.get(i).intValue();
            String title = ModelProdSalesCellReader.read(sheet, header, col);
            String value = ModelProdSalesCellReader.read(sheet, row, col);
            if (title.isEmpty() || value.isEmpty()) {
                continue;
            }
            into.put(title, value);
        }
    }

    private static List<Integer> columnsMatching(Sheet sheet, int header, boolean month) {
        List<Integer> out = new ArrayList<Integer>();
        Row row = sheet.getRow(header);
        if (row == null) {
            return out;
        }
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String text = ModelProdSalesCellReader.read(sheet, header, c);
            if (month ? isMonthHeader(text) : isWeekHeader(text)) {
                out.add(Integer.valueOf(c));
            }
        }
        return out;
    }

    static boolean isMonthHeader(String text) {
        return text != null && text.trim().matches("\\d{4}-\\d{2}");
    }

    static boolean isWeekHeader(String text) {
        return text != null && text.trim().matches("\\d{2}/\\d{1,2}/\\d{1,2}");
    }

    private static boolean skipSheet(String name) {
        if (name == null || name.trim().isEmpty()) {
            return true;
        }
        String trimmed = name.trim();
        return ModelProdSalesConstants.isProjectSummarySheetName(trimmed)
                || ModelProdSalesConstants.isGroupSummarySheetName(trimmed)
                || ModelProdSalesConstants.isSummarySheetName(trimmed)
                || ModelProdSalesConstants.isSortMapSheet(trimmed)
                || ModelProdSalesConstants.isPublicSheetSlot(trimmed);
    }

    private static int findHeader(Sheet sheet) {
        int last = Math.min(sheet.getLastRowNum(), 80);
        for (int r = 0; r <= last; r++) {
            if (columnOf(sheet, r, "项目号") >= 0 && categoryColumn(sheet, r) >= 0) {
                return r;
            }
        }
        return -1;
    }

    private static int categoryColumn(Sheet sheet, int row) {
        int cat = columnOf(sheet, row, "类别");
        if (cat >= 0) {
            return cat;
        }
        return columnOf(sheet, row, "业务分类");
    }

    private static int columnOf(Sheet sheet, int row, String header) {
        Row line = sheet.getRow(row);
        if (line == null || header == null) {
            return -1;
        }
        short n = line.getLastCellNum();
        for (int c = 0; c < n; c++) {
            if (header.equals(ModelProdSalesCellReader.read(sheet, row, c))
                    || ModelProdSalesHeaderNames.same(header, ModelProdSalesCellReader.read(sheet, row, c))) {
                return c;
            }
        }
        return -1;
    }

    private static String readCol(Sheet sheet, int row, int col) {
        if (col < 0) {
            return "";
        }
        return ModelProdSalesCellReader.read(sheet, row, col);
    }

    private static Cell cell(Sheet sheet, int row0, int col) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            row = sheet.createRow(row0);
        }
        Cell cell = row.getCell(col);
        if (cell == null) {
            cell = row.createCell(col);
        }
        CellStyle style = cell.getCellStyle();
        if (style != null) {
            cell.setCellStyle(style);
        }
        return cell;
    }

    private static void rememberRow(ApplyResult result, Captured row) {
        if (row.id == null) {
            return;
        }
        String key = projectKey(row);
        List<Long> ids = result.idsByKey.get(key);
        if (ids == null) {
            ids = new ArrayList<Long>();
            result.idsByKey.put(key, ids);
        }
        ids.add(row.id);
    }

    private static String projectKey(Captured row) {
        return row.plant + "\u0001" + row.projectNo + "\u0001" + row.majorModel + "\u0001"
                + row.model + "\u0001" + row.customer + "\u0001" + row.config;
    }

    private static void addMiss(ApplyResult result, Captured row, String reason) {
        result.missKeys.add(projectKey(row));
        result.missed.add(missText(row, reason));
        Map<String, String> one = new LinkedHashMap<String, String>();
        one.put("plant", row.plant);
        one.put("project_no", row.projectNo);
        one.put("model", row.model);
        one.put("category", row.category);
        one.put("reason", reason);
        result.missedRows.add(one);
    }

    private static String missText(Captured row, String reason) {
        return row.plant + " / " + row.projectNo + " / " + row.model + " / " + row.category + "：" + reason;
    }
}
