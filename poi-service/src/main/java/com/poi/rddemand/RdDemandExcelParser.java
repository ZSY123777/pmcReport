package com.poi.rddemand;

import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellRangeAddress;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 把 xlsx 读成「每个 sheet 一份表头 + 行对象」。
 * 「物料需求 (RD)」表头固定在第 2 行；其余 sheet 在前若干行里选最像表头的一行。
 * 不重算公式，只用单元格里已经缓存的显示值。合并区域按需取值，不把整片合并格展开到内存。
 */
final class RdDemandExcelParser {

    private static final int DETECT_SCAN_ROWS = 12;
    private static final int MAX_COLUMNS = 512;
    private static final int MAX_CELL_CHARS = 8000;
    /** 约 1954–2118，避开数量 0 和普通整数表头。 */
    private static final double EXCEL_DATE_SERIAL_MIN = 20000d;
    private static final double EXCEL_DATE_SERIAL_MAX = 80000d;
    private static final Pattern LOCALE_ID = Pattern.compile("\\[\\$-([0-9A-Fa-f]+)\\]");
    private static final Pattern BARE_SERIAL = Pattern.compile("\\d{4,6}");
    private static final DateTimeFormatter MONTH_YEAR = DateTimeFormatter.ofPattern("MMM-yy", Locale.US);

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
            text = "";
        }
        if (text == null) {
            text = "";
        }
        text = text.replace('\r', ' ').replace('\n', ' ').trim();
        String dated = excelDateLabel(cell, text);
        if (dated != null) {
            text = dated;
        }
        if (text.length() > MAX_CELL_CHARS) {
            text = text.substring(0, MAX_CELL_CHARS);
        }
        return text;
    }

    /**
     * 格式 {@code [$-409]mmm\-yy} 这类日期，POI 认不出时会把 2027-02-01 印成 46419。
     * 只有格式本身是日期、且显示文本仍是序列号时才改写。
     */
    static String excelDateLabel(Cell cell, String formatted) {
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA) {
            type = cell.getCachedFormulaResultType();
        }
        if (type != CellType.NUMERIC) {
            return null;
        }
        String format = null;
        try {
            if (cell.getCellStyle() != null) {
                format = cell.getCellStyle().getDataFormatString();
            }
        } catch (Exception ignored) {
            return null;
        }
        if (!isDateLikeFormat(format)) {
            return null;
        }
        double serial = cell.getNumericCellValue();
        if (serial < EXCEL_DATE_SERIAL_MIN || serial > EXCEL_DATE_SERIAL_MAX) {
            return null;
        }
        if (!isBareSerial(formatted, serial) && !forcesEnglishMonth(format)) {
            return null;
        }
        try {
            LocalDate date = cell.getLocalDateTimeCellValue().toLocalDate();
            return date.format(displayPattern(format, localeOf(format)));
        } catch (Exception ignored) {
            return null;
        }
    }

    /**
     * 已入库的表头若仍是连续的月初序列号（46419、46447…），读出来时改成 Feb-27 这种月份。
     * 单独一个整数表头不动。
     */
    static Map<String, String> monthSerialHeaderRenames(List<String> columns) {
        Map<String, String> rename = new LinkedHashMap<>();
        if (columns == null || columns.isEmpty()) {
            return rename;
        }
        LocalDate[] dates = new LocalDate[columns.size()];
        for (int i = 0; i < columns.size(); i++) {
            dates[i] = firstOfMonth(columns.get(i));
        }
        boolean[] relabel = new boolean[columns.size()];
        int i = 0;
        while (i < dates.length) {
            if (dates[i] == null) {
                i++;
                continue;
            }
            int j = i;
            while (j < dates.length && dates[j] != null) {
                j++;
            }
            if (j - i >= 2) {
                for (int k = i; k < j; k++) {
                    relabel[k] = true;
                }
            }
            i = j;
        }
        List<String> used = new ArrayList<>(columns);
        for (int k = 0; k < columns.size(); k++) {
            if (!relabel[k]) {
                continue;
            }
            String label = dates[k].format(MONTH_YEAR);
            String unique = label;
            int n = 2;
            while (used.contains(unique)) {
                unique = label + " (" + n + ")";
                n++;
            }
            used.add(unique);
            if (!unique.equals(columns.get(k))) {
                rename.put(columns.get(k), unique);
            }
        }
        return rename;
    }

    static Map<String, String> renameRowKeys(Map<String, String> row, Map<String, String> rename) {
        if (row == null || rename == null || rename.isEmpty()) {
            return row;
        }
        Map<String, String> copy = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : row.entrySet()) {
            String key = rename.getOrDefault(entry.getKey(), entry.getKey());
            copy.put(key, entry.getValue());
        }
        return copy;
    }

    private static LocalDate firstOfMonth(String token) {
        if (token == null || !BARE_SERIAL.matcher(token.trim()).matches()) {
            return null;
        }
        double serial;
        try {
            serial = Double.parseDouble(token.trim());
        } catch (NumberFormatException e) {
            return null;
        }
        if (serial < EXCEL_DATE_SERIAL_MIN || serial > EXCEL_DATE_SERIAL_MAX) {
            return null;
        }
        LocalDate date = DateUtil.getLocalDateTime(serial).toLocalDate();
        if (date.getDayOfMonth() != 1) {
            return null;
        }
        return date;
    }

    /** `[$-409]mmm-yy` 在中文系统上会被格式成「2月-27」，Excel 实际显示 Feb-27。 */
    private static boolean forcesEnglishMonth(String format) {
        if (format == null) {
            return false;
        }
        Matcher matcher = LOCALE_ID.matcher(format);
        if (!matcher.find()) {
            return false;
        }
        try {
            int lang = Integer.parseInt(matcher.group(1), 16) & 0xFFFF;
            return lang == 0x409 || lang == 0x809 || lang == 0xC09;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static boolean isBareSerial(String formatted, double serial) {
        if (formatted == null || formatted.isEmpty()) {
            return true;
        }
        String compact = formatted.replace(",", "").trim();
        if (!compact.matches("-?\\d+(\\.0+)?")) {
            return false;
        }
        try {
            return Math.abs(Double.parseDouble(compact) - serial) < 0.001d;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    static boolean isDateLikeFormat(String format) {
        if (format == null || format.isEmpty()) {
            return false;
        }
        String stripped = stripExcelFormat(format).toLowerCase(Locale.ROOT);
        if (stripped.isEmpty() || "general".equals(stripped)) {
            return false;
        }
        if (stripped.indexOf('#') >= 0 || stripped.indexOf('0') >= 0) {
            return false;
        }
        boolean year = stripped.indexOf('y') >= 0 || stripped.contains("年");
        boolean month = stripped.indexOf('m') >= 0 || stripped.contains("月");
        boolean day = stripped.indexOf('d') >= 0 || stripped.contains("日");
        return (year && month) || (year && day) || (month && day);
    }

    private static String stripExcelFormat(String format) {
        String section = format;
        int semi = section.indexOf(';');
        if (semi >= 0) {
            section = section.substring(0, semi);
        }
        StringBuilder sb = new StringBuilder(section.length());
        for (int i = 0; i < section.length(); i++) {
            char c = section.charAt(i);
            if (c == '[') {
                int end = section.indexOf(']', i);
                if (end > i) {
                    i = end;
                    continue;
                }
            }
            if (c == '\\' || c == '"') {
                continue;
            }
            sb.append(c);
        }
        return sb.toString().trim();
    }

    private static Locale localeOf(String format) {
        if (format == null) {
            return Locale.US;
        }
        Matcher matcher = LOCALE_ID.matcher(format);
        if (matcher.find()) {
            try {
                int lang = Integer.parseInt(matcher.group(1), 16) & 0xFFFF;
                if (lang == 0x804 || lang == 0x404) {
                    return Locale.CHINA;
                }
            } catch (NumberFormatException ignored) {
                // 用英文月份缩写
            }
        }
        if (format.contains("年") || format.contains("月")) {
            return Locale.CHINA;
        }
        return Locale.US;
    }

    private static DateTimeFormatter displayPattern(String format, Locale locale) {
        String stripped = stripExcelFormat(format == null ? "" : format).toLowerCase(Locale.ROOT);
        String pattern;
        if (stripped.contains("年") || stripped.contains("月")) {
            pattern = "yyyy年M月";
            locale = Locale.CHINA;
        } else if (stripped.contains("mmmm")) {
            pattern = stripped.contains("yyyy") ? "MMMM yyyy" : "MMMM-yy";
        } else if (stripped.contains("mmm")) {
            pattern = stripped.contains("yyyy") ? "MMM yyyy" : "MMM-yy";
        } else if (stripped.contains("yyyy") && stripped.contains("d")) {
            pattern = "yyyy-MM-dd";
        } else if (stripped.contains("yy") && stripped.contains("d")) {
            pattern = "yy-MM-dd";
        } else if (stripped.contains("yyyy")) {
            pattern = "yyyy-MM";
        } else if (stripped.contains("yy")) {
            pattern = "MMM-yy";
        } else {
            pattern = "yyyy-MM-dd";
        }
        return DateTimeFormatter.ofPattern(pattern, locale);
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
