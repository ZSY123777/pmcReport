package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 分机种 Sheet 用户填写内容：按 Sheet 名 + 行号 + 料号 回写备注。
 */
public final class BnSheetExtraStore {

    static final String TABLE = "BN_SheetExtra";
    static final int OUTLINE_ROW = 0;
    /** 集成中间表，不是机种备注区，不参与 SheetExtra 导入 */
    static final String SHEET_L1_META = "_L1Meta";

    /** Sheet + LayoutRow + MaterialNo */
    private final Map<String, RowExtra> fullByKey = new HashMap<>();
    /** 旧数据兼容：未存料号时按 Sheet + 行号 */
    private final Map<String, RowExtra> rowByKey = new HashMap<>();
    private final Map<String, List<OutlineGroup>> outlinesBySheet = new HashMap<>();

    private BnSheetExtraStore() {
    }

    public static BnSheetExtraStore load(JdbcTemplate jdbc, String user) {
        BnSheetExtraStore store = new BnSheetExtraStore();
        if (!tableExists(jdbc, TABLE)) {
            return store;
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                BnUserDataScope.applyUserFilter(jdbc,
                        "SELECT SheetName, LayoutRow, MaterialNo, Remark, SupplierRemark, SheetOutline FROM dbo."
                                + TABLE + " WHERE UploadUser=?"),
                BnUserDataScope.bindUser(jdbc, user));
        for (Map<String, Object> row : rows) {
            String sheet = normalizeSheetName(str(row.get("SheetName")));
            int layoutRow = intVal(row.get("LayoutRow"));
            if (layoutRow == OUTLINE_ROW) {
                store.outlinesBySheet.put(sheet, parseOutlineJson(str(row.get("SheetOutline"))));
                continue;
            }
            String pn = normalizePn(str(row.get("MaterialNo")));
            RowExtra extra = new RowExtra(str(row.get("Remark")), str(row.get("SupplierRemark")));
            store.fullByKey.put(fullKey(sheet, layoutRow, pn), extra);
            store.rowByKey.put(rowKey(sheet, layoutRow), extra);
        }
        return store;
    }

    /** Sheet 名 + 行号 + 料号；旧数据无料号时回退 Sheet + 行号。 */
    public String remark(String sheetName, String materialNo, int layoutRow) {
        RowExtra extra = lookup(sheetName, materialNo, layoutRow);
        return extra == null ? "" : extra.remark;
    }

    public String supplierRemark(String sheetName, String materialNo, int layoutRow) {
        RowExtra extra = lookup(sheetName, materialNo, layoutRow);
        return extra == null ? "" : extra.supplierRemark;
    }

    private RowExtra lookup(String sheetName, String materialNo, int layoutRow) {
        String sheet = normalizeSheetName(sheetName);
        RowExtra extra = fullByKey.get(fullKey(sheet, layoutRow, materialNo));
        if (extra != null) {
            return extra;
        }
        return rowByKey.get(rowKey(sheet, layoutRow));
    }

    public List<OutlineGroup> outlines(String sheetName) {
        return outlinesBySheet.getOrDefault(normalizeSheetName(sheetName), List.of());
    }

    public static void replaceFromWorkbook(JdbcTemplate jdbc, Workbook wb, String user, long batchId,
                                           boolean batchImport) {
        if (!tableExists(jdbc, TABLE)) {
            return;
        }
        Timestamp now = Timestamp.valueOf(LocalDateTime.now());
        // 唯一键不含 ImportBatchId；批次/非批次均先清该用户旧行，再写入本次 Excel
        BnUploadUserCleaner.deleteByUploadUser(jdbc, TABLE, user);
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            String sheetName = normalizeSheetName(sheet.getSheetName());
            if (BnSheetNames.rawSheets().contains(sheetName) || BnSummaryLayout.SHEET.equals(sheetName)
                    || SHEET_L1_META.equals(sheetName)) {
                continue;
            }
            importSheetRows(jdbc, sheet, sheetName, user, now, batchId, batchImport);
            importSheetOutline(jdbc, sheet, sheetName, user, now, batchId, batchImport);
        }
    }

    private static void importSheetRows(JdbcTemplate jdbc, Sheet sheet, String sheetName, String user, Timestamp now,
                                        long batchId, boolean batchImport) {
        int orderNoteCol = findHeaderCol(sheet, BnOutLayout.ROW_HDR, BnTailHeaders.ORDER_NOTE);
        int last = sheet.getLastRowNum();
        for (int r = BnOutLayout.ROW_DATA_START - 1; r <= last; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            String remark = cellText(row, BnOutLayout.COL_REMARK - 1);
            String supplier = orderNoteCol > 0 ? cellText(row, orderNoteCol - 1) : "";
            String materialNo = normalizePn(cellText(row, BnOutLayout.COL_PN - 1));
            if (remark.isEmpty() && supplier.isEmpty()) {
                continue;
            }
            insertRow(jdbc, user, sheetName, r + 1, materialNo, remark, supplier, null, now, batchId, batchImport);
        }
    }

    private static int findHeaderCol(Sheet sheet, int headerRow, String label) {
        if (sheet == null || label == null || label.isEmpty()) {
            return -1;
        }
        Row row = sheet.getRow(headerRow - 1);
        if (row == null) {
            return -1;
        }
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String text = cellText(row, c);
            if (label.equals(text) || label.equals(text.replace("\n", ""))) {
                return c + 1;
            }
        }
        return -1;
    }

    private static void importSheetOutline(JdbcTemplate jdbc, Sheet sheet, String sheetName, String user, Timestamp now,
                                           long batchId, boolean batchImport) {
        List<OutlineGroup> groups = collectOutline(sheet);
        if (groups.isEmpty()) {
            return;
        }
        insertRow(jdbc, user, sheetName, OUTLINE_ROW, null, null, null, toOutlineJson(groups), now, batchId,
                batchImport);
    }

    private static List<OutlineGroup> collectOutline(Sheet sheet) {
        List<OutlineGroup> groups = new ArrayList<>();
        int last = sheet.getLastRowNum();
        int start = -1;
        int level = 0;
        for (int r = BnOutLayout.ROW_DATA_START - 1; r <= last; r++) {
            Row row = sheet.getRow(r);
            int lv = row == null ? 0 : row.getOutlineLevel();
            if (lv > 0 && start < 0) {
                start = r + 1;
                level = lv;
            } else if (lv == 0 && start > 0) {
                groups.add(new OutlineGroup(start, r, level, false));
                start = -1;
            }
        }
        if (start > 0) {
            groups.add(new OutlineGroup(start, last + 1, level, false));
        }
        return groups;
    }

    private static void insertRow(JdbcTemplate jdbc, String user, String sheetName, int layoutRow,
                                String materialNo, String remark, String supplierRemark, String sheetOutline,
                                Timestamp now, long batchId, boolean batchImport) {
        if (batchImport) {
            jdbc.update("INSERT INTO dbo." + TABLE
                    + "(UploadUser,SheetName,LayoutRow,MaterialNo,Remark,SupplierRemark,SheetOutline,UploadTime,ImportBatchId) "
                    + "VALUES (?,?,?,?,?,?,?,?,?)",
                    user, sheetName, layoutRow, emptyToNull(materialNo), emptyToNull(remark),
                    emptyToNull(supplierRemark), emptyToNull(sheetOutline), now, batchId);
            return;
        }
        jdbc.update("INSERT INTO dbo." + TABLE
                + "(UploadUser,SheetName,LayoutRow,MaterialNo,Remark,SupplierRemark,SheetOutline,UploadTime) "
                + "VALUES (?,?,?,?,?,?,?,?)",
                user, sheetName, layoutRow, emptyToNull(materialNo), emptyToNull(remark),
                emptyToNull(supplierRemark), emptyToNull(sheetOutline), now);
    }

    private static String emptyToNull(String s) {
        return s == null || s.isEmpty() ? null : s;
    }

    private static String rowKey(String sheetName, int layoutRow) {
        return normalizeSheetName(sheetName) + "\t" + layoutRow;
    }

    private static String fullKey(String sheetName, int layoutRow, String materialNo) {
        return rowKey(sheetName, layoutRow) + "\t" + normalizePn(materialNo);
    }

    static String normalizeSheetName(String sheetName) {
        return sheetName == null ? "" : sheetName.trim();
    }

    static String normalizePn(String pn) {
        return pn == null ? "" : pn.trim();
    }

    private static boolean tableExists(JdbcTemplate jdbc, String table) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(1) FROM sys.tables WHERE name=? AND schema_id=SCHEMA_ID('dbo')",
                Integer.class, table);
        return n != null && n > 0;
    }

    private static String cellText(Row row, int col0) {
        Cell cell = row.getCell(col0);
        if (cell == null) {
            return "";
        }
        switch (cell.getCellType()) {
            case STRING:
                return cell.getStringCellValue() == null ? "" : cell.getStringCellValue().trim();
            case NUMERIC:
                return String.valueOf(cell.getNumericCellValue());
            case BOOLEAN:
                return String.valueOf(cell.getBooleanCellValue());
            default:
                return "";
        }
    }

    private static String toOutlineJson(List<OutlineGroup> groups) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < groups.size(); i++) {
            OutlineGroup g = groups.get(i);
            if (i > 0) {
                sb.append(',');
            }
            sb.append("{\"start\":").append(g.startRow)
                    .append(",\"end\":").append(g.endRow)
                    .append(",\"level\":").append(g.level)
                    .append(",\"collapsed\":").append(g.collapsed ? "true" : "false")
                    .append('}');
        }
        return sb.append(']').toString();
    }

    private static List<OutlineGroup> parseOutlineJson(String json) {
        List<OutlineGroup> list = new ArrayList<>();
        if (json == null || json.isEmpty()) {
            return list;
        }
        String s = json.trim();
        if (!s.startsWith("[") || !s.endsWith("]")) {
            return list;
        }
        s = s.substring(1, s.length() - 1).trim();
        if (s.isEmpty()) {
            return list;
        }
        for (String part : s.split("(?<=\\}),(?=\\{)")) {
            int start = indexOfInt(part, "\"start\":");
            int end = indexOfInt(part, "\"end\":");
            int level = indexOfInt(part, "\"level\":");
            boolean collapsed = part.contains("\"collapsed\":true");
            if (start > 0 && end > 0) {
                list.add(new OutlineGroup(start, end, level > 0 ? level : 1, collapsed));
            }
        }
        return list;
    }

    private static int indexOfInt(String text, String key) {
        int i = text.indexOf(key);
        if (i < 0) {
            return -1;
        }
        int j = i + key.length();
        StringBuilder num = new StringBuilder();
        while (j < text.length()) {
            char c = text.charAt(j);
            if (Character.isDigit(c)) {
                num.append(c);
                j++;
            } else if (num.length() == 0) {
                j++;
            } else {
                break;
            }
        }
        if (num.length() == 0) {
            return -1;
        }
        try {
            return Integer.parseInt(num.toString());
        } catch (NumberFormatException ex) {
            return -1;
        }
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static int intVal(Object o) {
        if (o instanceof Number) {
            return ((Number) o).intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(o));
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    private static final class RowExtra {
        final String remark;
        final String supplierRemark;

        RowExtra(String remark, String supplierRemark) {
            this.remark = remark == null ? "" : remark;
            this.supplierRemark = supplierRemark == null ? "" : supplierRemark;
        }
    }

    public static final class OutlineGroup {
        public final int startRow;
        public final int endRow;
        public final int level;
        public final boolean collapsed;

        OutlineGroup(int startRow, int endRow, int level, boolean collapsed) {
            this.startRow = startRow;
            this.endRow = endRow;
            this.level = level;
            this.collapsed = collapsed;
        }
    }
}
