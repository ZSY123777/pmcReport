package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 从分厂表读取「瓶颈投产-产能」「模块-产能」的月格和周格。
 * 一套的键是项目号、大机种、机种-DP/MRP、客户、配置。
 * 写出和存库的类别是「瓶颈投产-产能」。读旧表时「瓶颈投产-光学产能」仍视为同一行。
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
        public final Map<String, String> months = new LinkedHashMap<String, String>();
        public final Map<String, String> weeks = new LinkedHashMap<String, String>();
    }

    public static final class ApplyResult {
        public int written;
        public int matchedRows;
        public final List<String> missed = new ArrayList<String>();
    }

    public static String canonicalCategory(String text) {
        if (text == null) {
            return "";
        }
        String value = text.trim();
        if (CAT_BOTTLENECK.equals(value) || CAT_OPTICAL.equals(value)) {
            return CAT_BOTTLENECK;
        }
        if (CAT_MODULE.equals(value)) {
            return CAT_MODULE;
        }
        return "";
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

    public static ApplyResult apply(Workbook workbook, List<Captured> rows) {
        ApplyResult result = new ApplyResult();
        if (workbook == null || rows == null) {
            return result;
        }
        for (int i = 0; i < rows.size(); i++) {
            Captured row = rows.get(i);
            if (row == null) {
                continue;
            }
            Sheet sheet = workbook.getSheet(row.plant);
            if (sheet == null) {
                result.missed.add(missText(row, "没有分厂表「" + row.plant + "」"));
                continue;
            }
            int header = findHeader(sheet);
            int catCol = header < 0 ? -1 : categoryColumn(sheet, header);
            int projectCol = header < 0 ? -1 : columnOf(sheet, header, "项目号");
            if (header < 0 || catCol < 0 || projectCol < 0) {
                result.missed.add(missText(row, "表「" + row.plant + "」没有项目号和类别表头"));
                continue;
            }
            int target = findTargetRow(sheet, header, projectCol, catCol, row);
            if (target < 0) {
                result.missed.add(missText(row, "没有对上的套"));
                continue;
            }
            int wrote = writeMap(sheet, target, header, row.months, true)
                    + writeMap(sheet, target, header, row.weeks, false);
            if (wrote > 0) {
                result.matchedRows++;
                result.written += wrote;
            } else {
                result.missed.add(missText(row, "表头里没有对应的月或周"));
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
            if (row.category.equals(canonicalCategory(category))) {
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
        if (value.matches("-?\\d+(\\.\\d+)?")) {
            cell.setCellValue(Double.parseDouble(value));
            return;
        }
        cell.setCellValue(value);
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
            if (header.equals(ModelProdSalesCellReader.read(sheet, row, c))) {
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

    private static String missText(Captured row, String reason) {
        return row.plant + " / " + row.projectNo + " / " + row.model + " / " + row.category + "：" + reason;
    }
}
