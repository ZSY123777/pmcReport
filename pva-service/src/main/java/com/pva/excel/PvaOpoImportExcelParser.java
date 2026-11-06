package com.pva.excel;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 解析 OPO MC 维护导出 Excel（与库存相同：第 1 行按钮、第 2 行英文字段名、第 3 行表头）。 */
public final class PvaOpoImportExcelParser {

    private static final String DATA_SHEET = "PVA_Opo";
    private static final String SNAP_SHEET = "_PVA_Snap";
    /** 与 OPO 导出快照列顺序一致。 */
    private static final String[] SNAP_FIELDS = {
            "CompanyCode", "PurchaseOrder", "ItemNo", "MaterialNo",
            "ProjectName", "CancelFlag", "McRemark", "PurchaseReply"
    };

    private PvaOpoImportExcelParser() {
    }

    public static List<Map<String, String>> parseRows(InputStream input) throws Exception {
        try (Workbook workbook = WorkbookFactory.create(input)) {
            DataFormatter formatter = new DataFormatter();
            Sheet sheet = resolveSheet(workbook);
            if (sheet == null) {
                throw new IllegalArgumentException("Excel 中没有工作表");
            }
            int headerRowIdx = resolveHeaderRowIndex(sheet, formatter);
            if (headerRowIdx < 0) {
                throw new IllegalArgumentException("无法识别 OPO 明细表头，请使用 OPO 维护页导出的 Excel");
            }
            Row headerRow = sheet.getRow(headerRowIdx);
            Map<Integer, String> headers = readHeaders(headerRow, formatter);
            int dataStartRow = headerRowIdx + 1;
            if (sheet.getRow(headerRowIdx - 1) != null) {
                dataStartRow = headerRowIdx + 1;
            }
            Row dbRow = sheet.getRow(headerRowIdx - 1);
            if (dbRow != null && dbRow.getZeroHeight()) {
                dataStartRow = headerRowIdx + 1;
            } else if (headerRowIdx >= 2) {
                dataStartRow = headerRowIdx + 1;
            }
            Sheet snap = workbook.getSheet(SNAP_SHEET);
            List<Map<String, String>> rows = new ArrayList<Map<String, String>>();
            int emptyStreak = 0;
            for (int r = dataStartRow; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    emptyStreak++;
                    if (emptyStreak >= 8) {
                        break;
                    }
                    continue;
                }
                Map<String, String> item = new LinkedHashMap<String, String>();
                for (Map.Entry<Integer, String> entry : headers.entrySet()) {
                    Cell cell = row.getCell(entry.getKey().intValue());
                    item.put(entry.getValue(), cell == null ? "" : formatter.formatCellValue(cell).trim());
                }
                String material = firstNonEmpty(item.get("MaterialNo"), item.get("物料号"));
                if (material.isEmpty()) {
                    emptyStreak++;
                    if (emptyStreak >= 8) {
                        break;
                    }
                    continue;
                }
                emptyStreak = 0;
                attachSnapshot(item, snap, r, formatter);
                rows.add(item);
            }
            return rows;
        }
    }

    private static Sheet resolveSheet(Workbook workbook) {
        Sheet sheet = workbook.getSheet(DATA_SHEET);
        if (sheet != null) {
            return sheet;
        }
        if (workbook.getNumberOfSheets() > 0) {
            return workbook.getSheetAt(0);
        }
        return null;
    }

    private static int resolveHeaderRowIndex(Sheet sheet, DataFormatter formatter) {
        for (int r = 0; r <= Math.min(5, sheet.getLastRowNum()); r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (Cell cell : row) {
                if (cell == null) {
                    continue;
                }
                String text = formatter.formatCellValue(cell).trim();
                if ("物料号".equals(text) || "采购订单".equals(text) || "公司代码".equals(text)) {
                    return r;
                }
            }
        }
        return sheet.getLastRowNum() >= 2 ? 2 : -1;
    }

    private static Map<Integer, String> readHeaders(Row headerRow, DataFormatter formatter) {
        Map<Integer, String> headers = new LinkedHashMap<Integer, String>();
        if (headerRow == null) {
            return headers;
        }
        Row dbRow = headerRow.getSheet().getRow(headerRow.getRowNum() - 1);
        Map<Integer, String> dbNames = new LinkedHashMap<Integer, String>();
        if (dbRow != null && dbRow.getZeroHeight()) {
            for (Cell cell : dbRow) {
                if (cell != null) {
                    String db = formatter.formatCellValue(cell).trim();
                    if (!db.isEmpty()) {
                        dbNames.put(Integer.valueOf(cell.getColumnIndex()), db);
                    }
                }
            }
        }
        for (Cell cell : headerRow) {
            if (cell == null) {
                continue;
            }
            int col = cell.getColumnIndex();
            String db = dbNames.get(Integer.valueOf(col));
            String label = formatter.formatCellValue(cell).trim();
            headers.put(Integer.valueOf(col), db != null && !db.isEmpty() ? db : label);
        }
        return headers;
    }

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
                value = cell == null ? "" : formatter.formatCellValue(cell).trim();
            }
            item.put("__snap:" + SNAP_FIELDS[i], value);
        }
    }

    private static String firstNonEmpty(String a, String b) {
        if (a != null && !a.isEmpty()) {
            return a;
        }
        return b == null ? "" : b;
    }
}
