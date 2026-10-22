package com.pva.excel;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import java.io.InputStream;
import java.util.Collections;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 解析 SAP 库存明细导出 Excel（第 1 行按钮、第 2 行英文字段名、第 3 行表头；兼容旧版字段名在表头下）。 */
public final class PvaInventoryImportExcelParser {

    private static final String INVENTORY_SHEET = "PVA_Inventory";
    private static final String PROJECT_LIST_SHEET = "项目清单";
    private static final String SNAP_SHEET = "_PVA_Snap";
    /** 与导出快照列顺序一致：工厂/物料/仓库 + 7 个黄列。 */
    private static final String[] SNAP_FIELDS = {
            "Plant", "MaterialNo", "StorageLocation", "ProjectName", "MaterialBelong",
            "Advice", "SharedType", "Remark", "ConsumeRule", "ConsumeRemark"
    };

    private PvaInventoryImportExcelParser() {
    }

    public static final class ParsedWorkbook {
        public final List<Map<String, String>> inventoryRows;
        public final List<Map<String, String>> projectListRows;

        public ParsedWorkbook(List<Map<String, String>> inventoryRows,
                                List<Map<String, String>> projectListRows) {
            this.inventoryRows = inventoryRows == null
                    ? Collections.<Map<String, String>>emptyList() : inventoryRows;
            this.projectListRows = projectListRows == null
                    ? Collections.<Map<String, String>>emptyList() : projectListRows;
        }
    }

    public static ParsedWorkbook parseWorkbook(InputStream input) throws Exception {
        try (Workbook workbook = WorkbookFactory.create(input)) {
            List<Map<String, String>> inventory = parseInventorySheet(workbook);
            List<Map<String, String>> projectList = PvaProjectListSheetParser.parseRows(workbook);
            return new ParsedWorkbook(inventory, projectList);
        }
    }

    public static List<Map<String, String>> parseRows(InputStream input) throws Exception {
        return parseWorkbook(input).inventoryRows;
    }

    private static List<Map<String, String>> parseInventorySheet(Workbook workbook) throws Exception {
        DataFormatter formatter = new DataFormatter();
            Sheet sheet = resolveSheet(workbook);
            if (sheet == null) {
                throw new IllegalArgumentException("Excel 中没有工作表");
            }
            int headerRowIdx = resolveHeaderRowIndex(sheet, formatter);
            if (headerRowIdx < 0) {
                throw new IllegalArgumentException("无法识别库存明细表头，请使用 SAP 库存明细页面导出的 Excel");
            }
            Row headerRow = sheet.getRow(headerRowIdx);
            if (headerRow == null) {
                throw new IllegalArgumentException("Excel 表头为空");
            }
            Map<Integer, String> headers = readHeaders(headerRow, formatter);
            int dataStartRow = resolveDataStartRow(sheet, headerRowIdx, formatter);
            Sheet snap = workbook.getSheet(SNAP_SHEET);
            List<Map<String, String>> rows = new ArrayList<Map<String, String>>();
            int emptyMaterialStreak = 0;
            for (int r = dataStartRow; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    emptyMaterialStreak++;
                    if (emptyMaterialStreak >= 8) {
                        break;
                    }
                    continue;
                }
                Map<String, String> item = new LinkedHashMap<String, String>();
                for (Map.Entry<Integer, String> entry : headers.entrySet()) {
                    Cell cell = row.getCell(entry.getKey().intValue());
                    String value = cell == null ? "" : text(formatter.formatCellValue(cell));
                    item.put(entry.getValue(), value);
                }
                if (!rowHasMaterialNo(item)) {
                    emptyMaterialStreak++;
                    if (emptyMaterialStreak >= 8) {
                        break;
                    }
                    continue;
                }
                emptyMaterialStreak = 0;
                attachSnapshot(item, snap, r, formatter);
                rows.add(item);
            }
            if (rows.isEmpty()) {
                throw new IllegalArgumentException("Excel 中未读到有效数据行，请确认文件来自 SAP 库存明细导出且未删改表头");
            }
            return rows;
    }

    private static Sheet resolveSheet(Workbook workbook) {
        Sheet named = workbook.getSheet(INVENTORY_SHEET);
        if (named != null) {
            return named;
        }
        for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
            Sheet sheet = workbook.getSheetAt(i);
            if (sheet == null || isReferenceSheet(sheet.getSheetName())) {
                continue;
            }
            if (resolveHeaderRowIndex(sheet, new DataFormatter()) >= 0) {
                return sheet;
            }
        }
        return workbook.getNumberOfSheets() > 0 ? workbook.getSheetAt(0) : null;
    }

    static int resolveHeaderRowIndex(Sheet sheet, DataFormatter formatter) {
        if (sheet == null) {
            return -1;
        }
        Row row1 = sheet.getRow(1);
        Row row2 = sheet.getRow(2);
        if (row1 != null && rowLooksLikeDbFieldRow(row1, formatter)
                && rowLooksLikeInventoryHeader(row2, formatter)) {
            return 2;
        }
        if (rowLooksLikeInventoryHeader(row1, formatter)) {
            return 1;
        }
        if (rowLooksLikeInventoryHeader(row2, formatter)
                && !rowLooksLikeDbFieldRow(row2, formatter)) {
            return 2;
        }
        if (rowLooksLikeInventoryHeader(sheet.getRow(0), formatter)) {
            return 0;
        }
        return -1;
    }

    static int resolveDataStartRow(Sheet sheet, int headerRowIdx, DataFormatter formatter) {
        if (headerRowIdx == 2) {
            Row dbRow = sheet.getRow(1);
            if (dbRow != null && rowLooksLikeDbFieldRow(dbRow, formatter)) {
                return 3;
            }
            return headerRowIdx + 1;
        }
        if (headerRowIdx == 1) {
            Row dbRow = sheet.getRow(2);
            if (dbRow != null && rowLooksLikeDbFieldRow(dbRow, formatter)) {
                return 3;
            }
            return 2;
        }
        return headerRowIdx + 1;
    }

    private static Map<Integer, String> readHeaders(Row headerRow, DataFormatter formatter) {
        Map<Integer, String> headers = new LinkedHashMap<Integer, String>();
        for (Cell cell : headerRow) {
            String header = text(formatter.formatCellValue(cell));
            if (!header.isEmpty()) {
                headers.put(Integer.valueOf(cell.getColumnIndex()), header);
            }
        }
        return headers;
    }

    private static boolean rowLooksLikeInventoryHeader(Row row, DataFormatter formatter) {
        if (row == null) {
            return false;
        }
        boolean hasPlant = false;
        boolean hasMaterial = false;
        for (Cell cell : row) {
            String header = text(formatter.formatCellValue(cell));
            if ("工厂".equals(header) || "Plant".equalsIgnoreCase(header)) {
                hasPlant = true;
            }
            if (isMaterialHeader(header)) {
                hasMaterial = true;
            }
        }
        return hasPlant && hasMaterial;
    }

    static boolean rowHasMaterialNo(Map<String, String> row) {
        if (row == null || row.isEmpty()) {
            return false;
        }
        for (String key : row.keySet()) {
            if (isMaterialHeader(key) && !text(row.get(key)).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private static boolean isMaterialHeader(String header) {
        if (header == null) {
            return false;
        }
        String h = header.trim();
        return "物料号".equals(h) || "MaterialNo".equalsIgnoreCase(h)
                || "物料".equals(h) || "料号".equals(h) || "物料编号".equals(h);
    }

    private static boolean rowLooksLikeDbFieldRow(Row row, DataFormatter formatter) {
        if (row == null) {
            return false;
        }
        for (Cell cell : row) {
            String value = text(formatter.formatCellValue(cell));
            if ("Plant".equalsIgnoreCase(value) || "MaterialNo".equalsIgnoreCase(value)
                    || "StorageLocation".equalsIgnoreCase(value) || "ProjectName".equalsIgnoreCase(value)) {
                return true;
            }
        }
        return false;
    }

    private static String text(String value) {
        return value == null ? "" : value.trim();
    }

    private static boolean isReferenceSheet(String name) {
        if (name == null) {
            return false;
        }
        String trimmed = name.trim();
        return "_PVA".equalsIgnoreCase(trimmed)
                || SNAP_SHEET.equalsIgnoreCase(trimmed)
                || PROJECT_LIST_SHEET.equals(trimmed)
                || "PVA_ProjectList".equalsIgnoreCase(trimmed);
    }

    /** 导出时的黄列原值。网页导入只认相对这份快照改过的格子，不用项目名对行。 */
    private static void attachSnapshot(Map<String, String> item, Sheet snap, int rowIndex, DataFormatter formatter) {
        if (snap == null) {
            return;
        }
        item.put("__hasSnap", "1");
        Row snapRow = snap.getRow(rowIndex);
        for (int i = 0; i < SNAP_FIELDS.length; i++) {
            String value = "";
            if (snapRow != null) {
                Cell cell = snapRow.getCell(i);
                value = cell == null ? "" : text(formatter.formatCellValue(cell));
            }
            item.put("__snap:" + SNAP_FIELDS[i], value);
        }
    }
}
