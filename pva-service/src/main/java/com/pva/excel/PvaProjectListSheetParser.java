package com.pva.excel;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 解析库存导出 Excel 中的「项目清单」参考 Sheet（表头在第 1 行）。 */
public final class PvaProjectListSheetParser {

    public static final String PROJECT_LIST_SHEET = "项目清单";

    private PvaProjectListSheetParser() {
    }

    public static List<Map<String, String>> parseRows(Workbook workbook) {
        if (workbook == null) {
            return new ArrayList<Map<String, String>>();
        }
        Sheet sheet = workbook.getSheet(PROJECT_LIST_SHEET);
        if (sheet == null) {
            for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
                Sheet candidate = workbook.getSheetAt(i);
                if (candidate != null && PROJECT_LIST_SHEET.equals(candidate.getSheetName().trim())) {
                    sheet = candidate;
                    break;
                }
            }
        }
        if (sheet == null) {
            return new ArrayList<Map<String, String>>();
        }
        DataFormatter formatter = new DataFormatter();
        int headerRowIdx = resolveHeaderRowIndex(sheet, formatter);
        if (headerRowIdx < 0) {
            return new ArrayList<Map<String, String>>();
        }
        Row headerRow = sheet.getRow(headerRowIdx);
        if (headerRow == null) {
            return new ArrayList<Map<String, String>>();
        }
        Map<Integer, String> headers = readHeaders(headerRow, formatter);
        int keyCol = findRowKeyColumn(headers);
        if (keyCol < 0) {
            return new ArrayList<Map<String, String>>();
        }
        List<Map<String, String>> rows = new ArrayList<Map<String, String>>();
        int emptyStreak = 0;
        for (int r = headerRowIdx + 1; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                emptyStreak++;
                if (emptyStreak >= 8) {
                    break;
                }
                continue;
            }
            String keyVal = cellText(row, keyCol, formatter);
            if (keyVal.isEmpty()) {
                emptyStreak++;
                if (emptyStreak >= 8) {
                    break;
                }
                continue;
            }
            emptyStreak = 0;
            Map<String, String> item = new LinkedHashMap<String, String>();
            for (Map.Entry<Integer, String> entry : headers.entrySet()) {
                item.put(entry.getValue(), cellText(row, entry.getKey().intValue(), formatter));
            }
            rows.add(item);
        }
        return rows;
    }

    private static int resolveHeaderRowIndex(Sheet sheet, DataFormatter formatter) {
        int last = Math.min(sheet.getLastRowNum(), 4);
        for (int r = 0; r <= last; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            if (findRowKeyColumn(readHeaders(row, formatter)) >= 0) {
                return r;
            }
        }
        return -1;
    }

    /** 行主键列：优先「代码」，兼容旧表「项目号」。 */
    private static int findRowKeyColumn(Map<Integer, String> headers) {
        int projectNoCol = -1;
        for (Map.Entry<Integer, String> entry : headers.entrySet()) {
            String h = entry.getValue();
            if ("代码".equals(h) || "ProjectCode".equalsIgnoreCase(h) || "项目代码".equals(h)) {
                return entry.getKey().intValue();
            }
            if ("项目号".equals(h) || "ProjectNo".equalsIgnoreCase(h)) {
                projectNoCol = entry.getKey().intValue();
            }
        }
        return projectNoCol;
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

    private static String cellText(Row row, int col0, DataFormatter formatter) {
        if (row == null) {
            return "";
        }
        Cell cell = row.getCell(col0);
        return cell == null ? "" : text(formatter.formatCellValue(cell));
    }

    private static String text(String value) {
        return value == null ? "" : value.trim();
    }
}
