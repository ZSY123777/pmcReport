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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 分机种 Sheet 用户填写内容：按 Sheet 名 + 料号 + 块内行号(1~5) 回写备注（不绑 Excel 绝对行）。
 */
public final class BnSheetExtraStore {

    static final String TABLE = "BN_SheetExtra";
    static final int OUTLINE_ROW = 0;
    /** 集成中间表，不是机种备注区，不参与 SheetExtra 导入 */
    static final String SHEET_L1_META = "_L1Meta";

    private static final String[] BLOCK_ROW_LABELS = {"其他机种", "到料计划", "投产缺口", "订单缺口"};

    /** Sheet + BlockLine(1~5) + MaterialNo */
    private final Map<String, RowExtra> blockByKey = new HashMap<>();
    /** 旧版：Sheet + Excel LayoutRow + MaterialNo */
    private final Map<String, RowExtra> legacyFullByKey = new HashMap<>();
    /** 旧版：Sheet + Excel 行号 */
    private final Map<String, RowExtra> legacyRowByKey = new HashMap<>();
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
            // 合并多机种后块行数可变；库内 blockLine 仍按块内相对行号存
            if (layoutRow >= 1 && layoutRow <= 64) {
                store.blockByKey.put(blockKey(sheet, pn, layoutRow), extra);
            } else {
                store.legacyFullByKey.put(legacyFullKey(sheet, layoutRow, pn), extra);
                store.legacyRowByKey.put(legacyRowKey(sheet, layoutRow), extra);
            }
        }
        return store;
    }

    /** Sheet + 块内行 1~5 + 料号；{@code legacyExcelRow} 仅兼容旧库绝对行号。 */
    public String remark(String sheetName, String materialNo, int blockLine, int legacyExcelRow) {
        RowExtra extra = lookup(sheetName, materialNo, blockLine, legacyExcelRow);
        return extra == null ? "" : extra.remark;
    }

    public String supplierRemark(String sheetName, String materialNo, int blockLine, int legacyExcelRow) {
        RowExtra extra = lookup(sheetName, materialNo, blockLine, legacyExcelRow);
        return extra == null ? "" : extra.supplierRemark;
    }

    private RowExtra lookup(String sheetName, String materialNo, int blockLine, int legacyExcelRow) {
        String sheet = normalizeSheetName(sheetName);
        String pn = normalizePn(materialNo);
        if (blockLine >= 1 && blockLine <= 64) {
            RowExtra extra = blockByKey.get(blockKey(sheet, pn, blockLine));
            if (extra != null) {
                return extra;
            }
        }
        if (legacyExcelRow >= BnOutLayout.ROW_DATA_START) {
            RowExtra extra = legacyFullByKey.get(legacyFullKey(sheet, legacyExcelRow, pn));
            if (extra != null) {
                return extra;
            }
            if (!pn.isEmpty()) {
                extra = legacyFullByKey.get(legacyFullKey(sheet, legacyExcelRow, ""));
                if (extra != null) {
                    return extra;
                }
            }
            return legacyRowByKey.get(legacyRowKey(sheet, legacyExcelRow));
        }
        return null;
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
        Set<String> allowedModelSheets = BnModelOutputSheetNames.allowedFromProdPlan(jdbc, user);
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            String sheetName = normalizeSheetName(sheet.getSheetName());
            if (BnSheetNames.rawSheets().contains(sheetName) || BnSummaryLayout.SHEET.equals(sheetName)
                    || BnSummaryLayout.SHEET_RISK.equals(sheetName)
                    || SHEET_L1_META.equals(sheetName)) {
                continue;
            }
            if (!allowedModelSheets.contains(sheetName)) {
                continue;
            }
            importSheetRows(jdbc, sheet, sheetName, user, now, batchId, batchImport);
            importSheetOutline(jdbc, sheet, sheetName, user, now, batchId, batchImport);
        }
    }

    private static void importSheetRows(JdbcTemplate jdbc, Sheet sheet, String sheetName, String user, Timestamp now,
                                        long batchId, boolean batchImport) {
        BnModelSheetColumns cols = BnModelSheetColumns.fromHeaderRow(sheet);
        int remarkCol = cols.remarkCol;
        int orderNoteCol = cols.orderNoteCol;
        int pnCol = cols.bomPnCol;
        int last = sheet.getLastRowNum();
        Map<String, PendingImportRow> dedupe = new LinkedHashMap<>();
        int r = BnOutLayout.ROW_DATA_START - 1;
        while (r <= last) {
            if (isProcGroupHeaderRow(sheet, r, pnCol)) {
                r++;
                continue;
            }
            int base = r;
            String mainPn = mainPnAtBlockStart(sheet, base, pnCol);
            if (mainPn.isEmpty()) {
                r++;
                continue;
            }
            int blockSize = detectBlockSize(sheet, base, last);
            for (int line = 1; line <= blockSize; line++) {
                int row0 = base + line - 1;
                if (row0 > last) {
                    break;
                }
                Row row = sheet.getRow(row0);
                if (row == null) {
                    continue;
                }
                String remark = cellText(row, remarkCol - 1);
                String supplier = orderNoteCol > 0 ? cellText(row, orderNoteCol - 1) : "";
                if (remark.isEmpty() && supplier.isEmpty()) {
                    continue;
                }
                String key = blockKey(sheetName, mainPn, line);
                dedupe.put(key, new PendingImportRow(line, mainPn, remark, supplier));
            }
            r = base + blockSize;
        }
        for (PendingImportRow pending : dedupe.values()) {
            insertRow(jdbc, user, sheetName, pending.blockLine, pending.materialNo, pending.remark,
                    pending.supplier, null, now, batchId, batchImport);
        }
    }

    /** 从块首扫到「订单缺口」行，兼容单机种 5 行与多机种合并块。 */
    static int detectBlockSize(Sheet sheet, int blockStartRow0, int lastRow0) {
        for (int i = 0; i < 64; i++) {
            int row0 = blockStartRow0 + i;
            if (row0 > lastRow0) {
                break;
            }
            String item = normalizeItemLabel(cellItemText(sheet, row0));
            if (itemLabelEquals(item, "订单缺口")) {
                return i + 1;
            }
            if (i > 0 && isProcGroupHeaderRow(sheet, row0, BnOutLayout.COL_PN)) {
                return Math.max(BnOutLayout.BLOCK_SIZE, i);
            }
            Row row = sheet.getRow(row0);
            if (i > 0 && row != null && looksLikeBomPn(cellText(row, BnOutLayout.COL_PN - 1))
                    && !itemLabelEquals(item, "其他机种")
                    && !itemLabelEquals(item, "到料计划")
                    && !itemLabelEquals(item, "投产缺口")
                    && i >= BnOutLayout.BLOCK_SIZE) {
                return i;
            }
        }
        return BnOutLayout.BLOCK_SIZE;
    }

    /** 块首行 BOM 料号列上的主料（替代组块内第 2~5 行可能是其他料号，备注仍挂主料）。 */
    static String mainPnAtBlockStart(Sheet sheet, int blockStartRow0, int pnCol) {
        Row row = sheet.getRow(blockStartRow0);
        if (row == null) {
            return "";
        }
        return normalizePn(cellText(row, pnCol - 1));
    }

    static boolean looksLikeBomPn(String raw) {
        if (raw == null || raw.isEmpty()) {
            return false;
        }
        return raw.trim().matches("\\d{3}-\\S+");
    }

    private static String normalizeItemLabel(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        return raw.replace('\n', ' ').replace('\r', ' ').trim();
    }

    private static boolean itemLabelEquals(String cell, String label) {
        if (cell.isEmpty() || label.isEmpty()) {
            return false;
        }
        return label.equals(cell) || cell.startsWith(label) || cell.contains(label);
    }

    private static boolean isProcGroupHeaderRow(Sheet sheet, int row0, int pnCol) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            return false;
        }
        if (looksLikeBomPn(cellText(row, pnCol - 1))) {
            return false;
        }
        String item = normalizeItemLabel(cellItemText(sheet, row0));
        if (item.isEmpty()) {
            return false;
        }
        if (isBlockInnerItemLabel(item)) {
            return false;
        }
        if (BnOutLayout.isPcbaProcess(item) || item.startsWith(BnOutLayout.PCBA_PREFIX)) {
            return true;
        }
        for (String canon : BnOutLayout.canonPlanProcs()) {
            if (canon.equalsIgnoreCase(item)) {
                return true;
            }
        }
        // OB 等自定义制程：项目列非块内标签且不是料号，即视为制程组头
        return true;
    }

    private static boolean isBlockInnerItemLabel(String item) {
        for (String label : BLOCK_ROW_LABELS) {
            if (itemLabelEquals(item, label)) {
                return true;
            }
        }
        return false;
    }

    private static String cellItemText(Sheet sheet, int row0) {
        Row row = sheet.getRow(row0);
        return row == null ? "" : cellText(row, BnOutLayout.COL_ITEM - 1);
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

    private static String blockKey(String sheetName, String materialNo, int blockLine) {
        return normalizeSheetName(sheetName) + '\t' + normalizePn(materialNo) + '\t' + blockLine;
    }

    private static String legacyRowKey(String sheetName, int excelRow) {
        return normalizeSheetName(sheetName) + "\t" + excelRow;
    }

    private static String legacyFullKey(String sheetName, int excelRow, String materialNo) {
        return legacyRowKey(sheetName, excelRow) + '\t' + normalizePn(materialNo);
    }

    static String normalizeSheetName(String sheetName) {
        return sheetName == null ? "" : sheetName.trim();
    }

    static String normalizePn(String pn) {
        return pn == null ? "" : pn.trim();
    }

    private static boolean tableExists(JdbcTemplate jdbc, String table) {
        try {
            Integer n = jdbc.queryForObject(
                    "SELECT COUNT(1) FROM sys.tables WHERE name=? AND schema_id=SCHEMA_ID('dbo')",
                    Integer.class, table);
            return n != null && n > 0;
        } catch (Exception ex) {
            return false;
        }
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

    private static final class PendingImportRow {
        final int blockLine;
        final String materialNo;
        final String remark;
        final String supplier;

        PendingImportRow(int blockLine, String materialNo, String remark, String supplier) {
            this.blockLine = blockLine;
            this.materialNo = materialNo;
            this.remark = remark;
            this.supplier = supplier;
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
