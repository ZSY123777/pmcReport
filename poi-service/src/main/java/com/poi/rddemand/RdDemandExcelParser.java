package com.poi.rddemand;

import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellRangeAddress;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 把 xlsx 读成「每个 sheet 一份表头 + 行对象」。
 * 「物料需求 (RD)」表头固定在第 2 行；其余 sheet 在前若干行里选最像表头的一行。
 * 不重算公式，只用单元格里已经缓存的显示值。合并区域按需取值，不把整片合并格展开到内存。
 */
final class RdDemandExcelParser {

    private static final int DETECT_SCAN_ROWS = 12;
    private static final int MAX_COLUMNS = 512;
    private static final int MAX_CELL_CHARS = 8000;

    private RdDemandExcelParser() {
    }

    static ParsedWorkbook parse(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw new RdDemandRejectException("文件是空的，未入库");
        }
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            DataFormatter formatter = new DataFormatter();
            ParsedWorkbook parsed = new ParsedWorkbook();
            int sheetCount = workbook.getNumberOfSheets();
            for (int i = 0; i < sheetCount; i++) {
                Sheet sheet = workbook.getSheetAt(i);
                if (sheet == null) {
                    continue;
                }
                parsed.sheets.add(parseSheet(sheet, i, formatter));
            }
            int total = 0;
            for (ParsedSheet sheet : parsed.sheets) {
                total += sheet.rows.size();
            }
            parsed.totalRows = total;
            if (parsed.sheets.isEmpty() || total == 0) {
                throw new RdDemandRejectException("读取结果为 0 行，未入库");
            }
            return parsed;
        } catch (RdDemandRejectException e) {
            throw e;
        } catch (EncryptedDocumentException e) {
            throw new RdDemandRejectException("文件无法按表格打开（可能仍是密文或已加密），未入库");
        } catch (Exception e) {
            if (isNotSpreadsheet(e)) {
                throw new RdDemandRejectException("不是合法的 xlsx，未入库");
            }
            if (e instanceof IOException || e.getClass().getName().contains("POIXML")) {
                throw new RdDemandRejectException("文件无法按表格打开，未入库");
            }
            if (e instanceof RuntimeException) {
                throw (RuntimeException) e;
            }
            throw new RdDemandRejectException("文件无法按表格打开，未入库");
        }
    }

    private static boolean isNotSpreadsheet(Throwable e) {
        Throwable cur = e;
        while (cur != null) {
            String name = cur.getClass().getName();
            if (name.contains("NotOfficeXml")
                    || name.contains("OLE2")
                    || name.contains("InvalidFormat")
                    || name.contains("OfficeXmlFile")
                    || name.contains("EmptyFileException")
                    || name.contains("UnsupportedFileFormat")) {
                return true;
            }
            cur = cur.getCause();
        }
        return false;
    }

    private static ParsedSheet parseSheet(Sheet sheet, int index, DataFormatter formatter) {
        List<CellRangeAddress> regions = regionsOf(sheet);
        int headerIndex = headerRowIndex(sheet, formatter);
        int width = headerWidth(sheet, headerIndex, formatter, regions);
        List<String> columns = headerColumns(sheet, headerIndex, width, formatter, regions);
        List<Map<String, String>> rows = new ArrayList<>();
        int lastRow = sheet.getLastRowNum();
        for (int r = headerIndex + 1; r <= lastRow; r++) {
            Map<String, String> row = new LinkedHashMap<>();
            boolean any = false;
            for (int c = 0; c < columns.size(); c++) {
                String text = cellText(sheet, r, c, formatter, regions);
                if (!text.isEmpty()) {
                    any = true;
                }
                row.put(columns.get(c), text);
            }
            if (any) {
                rows.add(row);
            }
        }
        ParsedSheet parsed = new ParsedSheet();
        parsed.index = index;
        parsed.name = trimSheetName(sheet.getSheetName());
        parsed.headerRow = headerIndex + 1;
        parsed.columns = columns;
        parsed.rows = rows;
        return parsed;
    }

    /** 0-based。名称含「物料需求」和 RD 时固定第 2 行。 */
    private static int headerRowIndex(Sheet sheet, DataFormatter formatter) {
        String compact = compactSheetName(sheet.getSheetName());
        if (compact.contains("物料需求") && compact.contains("RD")) {
            return 1;
        }
        int last = Math.min(sheet.getLastRowNum(), DETECT_SCAN_ROWS - 1);
        int bestRow = 0;
        int bestScore = -1;
        for (int r = 0; r <= last; r++) {
            int nonEmpty = 0;
            int textLike = 0;
            Row row = sheet.getRow(r);
            if (row != null) {
                int cells = Math.min(row.getLastCellNum(), MAX_COLUMNS);
                for (int c = 0; c < cells; c++) {
                    String text = rawCellText(row.getCell(c), formatter);
                    if (text.isEmpty()) {
                        continue;
                    }
                    nonEmpty++;
                    if (!text.matches("^-?\\d+(\\.\\d+)?$")) {
                        textLike++;
                    }
                }
            }
            int score = textLike * 10 + nonEmpty;
            if (score > bestScore) {
                bestScore = score;
                bestRow = r;
            }
        }
        return bestRow;
    }

    private static int headerWidth(Sheet sheet, int headerIndex, DataFormatter formatter, List<CellRangeAddress> regions) {
        int last = 0;
        for (int c = 0; c < MAX_COLUMNS; c++) {
            if (!cellText(sheet, headerIndex, c, formatter, regions).isEmpty()) {
                last = c + 1;
            }
        }
        return Math.max(last, 1);
    }

    private static List<String> headerColumns(Sheet sheet, int headerIndex, int width, DataFormatter formatter,
                                              List<CellRangeAddress> regions) {
        List<String> columns = new ArrayList<>();
        Map<String, Integer> used = new LinkedHashMap<>();
        for (int c = 0; c < width; c++) {
            String name = cellText(sheet, headerIndex, c, formatter, regions);
            if (name.isEmpty()) {
                name = "列" + (c + 1);
            }
            int seen = used.getOrDefault(name, 0) + 1;
            used.put(name, seen);
            if (seen > 1) {
                name = name + " (" + seen + ")";
            }
            columns.add(name);
        }
        return columns;
    }

    private static List<CellRangeAddress> regionsOf(Sheet sheet) {
        List<CellRangeAddress> list = new ArrayList<>();
        int count = sheet.getNumMergedRegions();
        for (int i = 0; i < count; i++) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (region != null) {
                list.add(region);
            }
        }
        return list;
    }

    private static String cellText(Sheet sheet, int rowIndex, int colIndex, DataFormatter formatter,
                                   List<CellRangeAddress> regions) {
        String text = rawCellText(cellAt(sheet, rowIndex, colIndex), formatter);
        if (!text.isEmpty()) {
            return text;
        }
        for (CellRangeAddress region : regions) {
            if (!region.isInRange(rowIndex, colIndex)) {
                continue;
            }
            return rawCellText(cellAt(sheet, region.getFirstRow(), region.getFirstColumn()), formatter);
        }
        return "";
    }

    private static Cell cellAt(Sheet sheet, int rowIndex, int colIndex) {
        Row row = sheet.getRow(rowIndex);
        if (row == null) {
            return null;
        }
        return row.getCell(colIndex);
    }

    private static String rawCellText(Cell cell, DataFormatter formatter) {
        if (cell == null || cell.getCellType() == CellType.BLANK) {
            return "";
        }
        String text;
        try {
            text = formatter.formatCellValue(cell);
        } catch (Exception e) {
            return "";
        }
        if (text == null) {
            return "";
        }
        text = text.replace('\r', ' ').replace('\n', ' ').trim();
        if (text.length() > MAX_CELL_CHARS) {
            text = text.substring(0, MAX_CELL_CHARS);
        }
        return text;
    }

    private static String compactSheetName(String name) {
        if (name == null) {
            return "";
        }
        return name.replace(" ", "")
                .replace("（", "(")
                .replace("）", ")")
                .toUpperCase(Locale.ROOT);
    }

    private static String trimSheetName(String name) {
        String text = name == null ? "" : name.trim();
        if (text.isEmpty()) {
            return "Sheet";
        }
        return text.length() > 200 ? text.substring(0, 200) : text;
    }

    static final class ParsedWorkbook {
        final List<ParsedSheet> sheets = new ArrayList<>();
        int totalRows;
    }

    static final class ParsedSheet {
        int index;
        String name;
        int headerRow;
        List<String> columns = new ArrayList<>();
        List<Map<String, String>> rows = new ArrayList<>();
    }
}
