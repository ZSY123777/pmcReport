package com.pva.service;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 按单元格比对两份到料计划，并在管理员整表保存时做三路合并。
 *
 * <p>管理员打开汇总页后，采购可能已经把行写进总表。若仍用编辑器里那份旧整表覆盖，
 * 采购刚保存的格子会被盖掉。这里只把「相对打开时基线真正改过的格子」写回当前总表。</p>
 */
public final class ArrivalPlanWorkbookDiff {

    public static final int MAX_CHANGES = 800;

    private ArrivalPlanWorkbookDiff() {
    }

    public static final class ApplyResult {
        public byte[] bytes;
        public List<Map<String, Object>> changes = new ArrayList<Map<String, Object>>();
        public boolean truncated;
        public boolean structureChanged;
    }

    /** 比对 before → after，列出值或公式发生变化的格子。 */
    public static List<Map<String, Object>> diff(byte[] before, byte[] after) throws IOException {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        if (before == null || after == null) {
            return out;
        }
        DataFormatter fmt = new DataFormatter();
        try (Workbook a = new XSSFWorkbook(new ByteArrayInputStream(before));
             Workbook b = new XSSFWorkbook(new ByteArrayInputStream(after))) {
            int n = Math.min(a.getNumberOfSheets(), b.getNumberOfSheets());
            for (int si = 0; si < n; si++) {
                Sheet sa = a.getSheetAt(si);
                Sheet sb = b.getSheetAt(si);
                if (sa == null || sb == null) {
                    continue;
                }
                if (!sa.getSheetName().equals(sb.getSheetName())) {
                    sb = b.getSheet(sa.getSheetName());
                    if (sb == null) {
                        continue;
                    }
                }
                collectSheetDiff(sa, sb, fmt, out);
                if (out.size() >= MAX_CHANGES) {
                    break;
                }
            }
        }
        return out;
    }

    /**
     * 把 edited 相对 openedBase 的改动，写到当前总表 master 上。
     *
     * <p>别人在这期间写入总表、而管理员没改过的格子，保持总表现值。</p>
     */
    public static ApplyResult applyAdminEdits(byte[] master, byte[] openedBase, byte[] edited)
            throws IOException {
        ApplyResult r = new ApplyResult();
        if (master == null) {
            r.bytes = edited;
            return r;
        }
        if (openedBase == null || edited == null) {
            r.bytes = master;
            return r;
        }
        DataFormatter fmt = new DataFormatter();
        try (Workbook mwb = new XSSFWorkbook(new ByteArrayInputStream(master));
             Workbook bwb = new XSSFWorkbook(new ByteArrayInputStream(openedBase));
             Workbook ewb = new XSSFWorkbook(new ByteArrayInputStream(edited))) {
            for (int si = 0; si < ewb.getNumberOfSheets(); si++) {
                Sheet es = ewb.getSheetAt(si);
                if (es == null) {
                    continue;
                }
                Sheet ms = mwb.getSheet(es.getSheetName());
                Sheet bs = bwb.getSheet(es.getSheetName());
                if (ms == null || bs == null) {
                    continue;
                }
                int eLast = es.getLastRowNum();
                int bLast = bs.getLastRowNum();
                int mLast = ms.getLastRowNum();
                if (eLast != bLast || mLast != bLast) {
                    r.structureChanged = true;
                }
                int last = Math.max(eLast, Math.max(bLast, mLast));
                int headerRow = ArrivalPlanArchiveFilter.findHeaderRow(ms, fmt);
                int ownerCol = ArrivalPlanArchiveFilter.findOwnerCol(ms, headerRow, fmt);
                int partCol = ArrivalPlanImportService.findPartCol(ms, headerRow, fmt);
                for (int rowIdx = 0; rowIdx <= last; rowIdx++) {
                    Row eRow = es.getRow(rowIdx);
                    Row bRow = bs.getRow(rowIdx);
                    Row mRow = ms.getRow(rowIdx);
                    int lastCell = Math.max(lastCellNum(eRow), lastCellNum(bRow));
                    for (int c = 0; c < lastCell; c++) {
                        CellSnap ev = snap(eRow, c, fmt);
                        CellSnap bv = snap(bRow, c, fmt);
                        if (ev.same(bv)) {
                            continue;
                        }
                        if (mRow == null) {
                            mRow = ms.createRow(rowIdx);
                        }
                        CellSnap ov = snap(mRow, c, fmt);
                        writeSnap(mRow, c, ev);
                        if (r.changes.size() < MAX_CHANGES) {
                            r.changes.add(changeOf(ms.getSheetName(), ms, headerRow, ownerCol,
                                    partCol, rowIdx, c, ov, ev, fmt));
                        } else {
                            r.truncated = true;
                        }
                    }
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream(master.length / 2 + 8192);
            mwb.write(out);
            r.bytes = out.toByteArray();
        }
        return r;
    }

    public static Map<String, Object> changeOf(String sheet, Sheet ws, int headerRow,
                                               int ownerCol, int partCol, int rowIdx, int col,
                                               CellSnap oldV, CellSnap newV, DataFormatter fmt) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        int excelRow = rowIdx + 1;
        m.put("sheet", sheet == null ? "" : sheet);
        m.put("rowNo", excelRow);
        m.put("col", col);
        m.put("cell", CellReference.convertNumToColString(col) + excelRow);
        m.put("header", headerText(ws, headerRow, col, fmt));
        m.put("partNo", partOf(ws, headerRow, partCol, rowIdx, fmt));
        m.put("owner", ownerCol < 0 ? "" : ArrivalPlanArchiveFilter.cellText(
                ws == null ? null : ws.getRow(rowIdx), ownerCol, fmt));
        m.put("oldValue", oldV == null ? "" : oldV.display());
        m.put("newValue", newV == null ? "" : newV.display());
        return m;
    }

    static void collectSheetDiff(Sheet before, Sheet after, DataFormatter fmt,
                                 List<Map<String, Object>> out) {
        int headerRow = ArrivalPlanArchiveFilter.findHeaderRow(after, fmt);
        int ownerCol = ArrivalPlanArchiveFilter.findOwnerCol(after, headerRow, fmt);
        int partCol = ArrivalPlanImportService.findPartCol(after, headerRow, fmt);
        int last = Math.max(before.getLastRowNum(), after.getLastRowNum());
        for (int rowIdx = 0; rowIdx <= last; rowIdx++) {
            Row a = before.getRow(rowIdx);
            Row b = after.getRow(rowIdx);
            int lastCell = Math.max(lastCellNum(a), lastCellNum(b));
            for (int c = 0; c < lastCell; c++) {
                CellSnap ov = snap(a, c, fmt);
                CellSnap nv = snap(b, c, fmt);
                if (ov.same(nv)) {
                    continue;
                }
                out.add(changeOf(after.getSheetName(), after, headerRow, ownerCol, partCol,
                        rowIdx, c, ov, nv, fmt));
                if (out.size() >= MAX_CHANGES) {
                    return;
                }
            }
        }
    }

    static CellSnap snap(Row row, int col, DataFormatter fmt) {
        CellSnap s = new CellSnap();
        if (row == null) {
            return s;
        }
        Cell cell = row.getCell(col);
        if (cell == null) {
            return s;
        }
        if (cell.getCellType() == CellType.FORMULA) {
            s.formula = true;
            s.text = cell.getCellFormula() == null ? "" : cell.getCellFormula();
            return s;
        }
        s.text = ArrivalPlanArchiveFilter.cellText(row, col, fmt);
        return s;
    }

    static void writeSnap(Row row, int col, CellSnap snap) {
        Cell cell = row.getCell(col);
        if (cell == null) {
            cell = row.createCell(col);
        }
        if (snap != null && snap.formula) {
            cell.setCellFormula(snap.text == null ? "" : snap.text);
            return;
        }
        String v = snap == null || snap.text == null ? "" : snap.text;
        if (v.isEmpty()) {
            cell.setBlank();
            return;
        }
        if (v.matches("-?\\d+(\\.\\d+)?")) {
            try {
                cell.setCellValue(Double.parseDouble(v));
                return;
            } catch (NumberFormatException ignore) {
                // 落到字符串
            }
        }
        cell.setCellValue(v);
    }

    static String headerText(Sheet ws, int headerRow, int col, DataFormatter fmt) {
        if (ws == null || headerRow < 0) {
            return "";
        }
        return ArrivalPlanArchiveFilter.cellText(ws.getRow(headerRow), col, fmt)
                .replace('\n', ' ').trim();
    }

    static String partOf(Sheet ws, int headerRow, int partCol, int rowIdx, DataFormatter fmt) {
        if (ws == null || partCol < 0) {
            return "";
        }
        for (int r = rowIdx; r > headerRow; r--) {
            String p = ArrivalPlanArchiveFilter.cellText(ws.getRow(r), partCol, fmt);
            if (!p.isEmpty()) {
                return p;
            }
        }
        return "";
    }

    static int lastCellNum(Row row) {
        return row == null ? 0 : Math.max(row.getLastCellNum(), 0);
    }

    static final class CellSnap {
        boolean formula;
        String text = "";

        boolean same(CellSnap other) {
            if (other == null) {
                return !formula && (text == null || text.isEmpty());
            }
            if (formula != other.formula) {
                return false;
            }
            String a = text == null ? "" : text;
            String b = other.text == null ? "" : other.text;
            if (formula) {
                return a.replace("$", "").equals(b.replace("$", ""));
            }
            return a.equals(b);
        }

        String display() {
            if (formula) {
                return "=" + (text == null ? "" : text);
            }
            return text == null ? "" : text;
        }
    }
}
