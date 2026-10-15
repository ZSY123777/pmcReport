package com.pva.excel;

import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.opc.PackageAccess;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.util.XMLHelper;
import org.apache.poi.xssf.eventusermodel.ReadOnlySharedStringsTable;
import org.apache.poi.xssf.eventusermodel.XSSFReader;
import org.apache.poi.xssf.eventusermodel.XSSFSheetXMLHandler;
import org.apache.poi.xssf.model.SharedStrings;
import org.apache.poi.xssf.model.StylesTable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xml.sax.InputSource;
import org.xml.sax.XMLReader;

import java.io.File;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * EVBBOM.xlsx：固定列 + 动态月份列（竖存：每行 Excel × 每月一条 DB 记录）。
 */
public final class PvaEvbBomSheetParser {

    private static final Logger log = LoggerFactory.getLogger(PvaEvbBomSheetParser.class);
    private static final int EMPTY_ROW_STOP = 20;
    private static final int HEADER_SCAN_ROWS = 5;

    private PvaEvbBomSheetParser() {
    }

    public static List<Object[]> parse(File file, TableSpec spec) throws Exception {
        String name = file.getName() == null ? "" : file.getName().toLowerCase();
        if (name.endsWith(".xlsx") || name.endsWith(".xlsm")) {
            List<Object[]> streamed = parseXlsxStream(file, spec);
            if (!streamed.isEmpty()) {
                return streamed;
            }
        }
        try (Workbook workbook = WorkbookFactory.create(file)) {
            Sheet sheet = workbook.getNumberOfSheets() > 0 ? workbook.getSheetAt(0) : null;
            if (sheet == null) {
                return new ArrayList<Object[]>();
            }
            return parseSheetPoi(sheet, spec);
        }
    }

    private static List<Object[]> parseXlsxStream(File xlsx, TableSpec spec) throws Exception {
        StreamCollector collector = new StreamCollector(spec);
        try (OPCPackage pkg = OPCPackage.open(xlsx, PackageAccess.READ)) {
            XSSFReader reader = new XSSFReader(pkg);
            SharedStrings sst = new ReadOnlySharedStringsTable(pkg);
            StylesTable styles = reader.getStylesTable();
            XSSFReader.SheetIterator sheets = (XSSFReader.SheetIterator) reader.getSheetsData();
            if (!sheets.hasNext()) {
                return new ArrayList<Object[]>();
            }
            try (InputStream sheetStream = sheets.next()) {
                XMLReader xmlReader = XMLHelper.newXMLReader();
                xmlReader.setContentHandler(new XSSFSheetXMLHandler(
                        styles, sst, collector, CellValues.exactNumberFormatter(), false));
                xmlReader.parse(new InputSource(sheetStream));
            }
        }
        log.info("EVB BOM stream parsed {} db rows", collector.rows.size());
        return collector.rows;
    }

    private static List<Object[]> parseSheetPoi(Sheet sheet, TableSpec spec) {
        HeaderMap header = findHeader(sheet, HEADER_SCAN_ROWS);
        if (header == null) {
            throw new IllegalArgumentException(
                    "EVB BOM 未识别表头：需 Innolight P/N 与至少一列月份（如 9月、10月）");
        }
        List<Object[]> out = new ArrayList<Object[]>();
        int emptyStreak = 0;
        int colCount = spec.getColumns().size();
        for (int r = header.headerRowIdx + 1; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row == null || isEmptyDataRowPoi(row, header)) {
                emptyStreak++;
                if (emptyStreak >= EMPTY_ROW_STOP) {
                    break;
                }
                continue;
            }
            emptyStreak = 0;
            out.addAll(expandRow(spec, colCount, header, r + 1, row, null));
        }
        return out;
    }

    private static HeaderMap findHeader(Sheet sheet, int scanRows) {
        int scanLast = Math.min(sheet.getLastRowNum(), scanRows);
        for (int r = 0; r <= scanLast; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            HeaderMap trial = headerFromCells(rowCellMap(row));
            if (trial != null) {
                trial.headerRowIdx = r;
                return trial;
            }
        }
        return null;
    }

    private static Map<Integer, String> rowCellMap(Row row) {
        Map<Integer, String> map = new HashMap<Integer, String>();
        short lastCell = row.getLastCellNum();
        for (int c = 0; c < lastCell; c++) {
            String header = CellValues.normalizeHeader(text(row.getCell(c)));
            if (!header.isEmpty()) {
                map.put(c, header);
            }
        }
        return map;
    }

    private static HeaderMap headerFromCells(Map<Integer, String> cells) {
        HeaderMap h = new HeaderMap();
        for (Map.Entry<Integer, String> e : cells.entrySet()) {
            String header = e.getValue();
            String field = mapFixedField(header);
            if (field != null) {
                h.fieldCol.put(field, e.getKey());
                continue;
            }
            if (isTotalHeader(header)) {
                h.totalCol = e.getKey();
                continue;
            }
            if ("项目名称".equals(header)) {
                h.uploadNameCol = e.getKey();
                continue;
            }
            if ("MC".equalsIgnoreCase(header)) {
                h.uploadMcCol = e.getKey();
                continue;
            }
            if (isMonthHeader(header)) {
                h.monthCols.add(new MonthCol(e.getKey(), header));
            }
        }
        if (!h.fieldCol.containsKey("MaterialNo") || h.monthCols.isEmpty()) {
            return null;
        }
        for (int i = 0; i < h.monthCols.size(); i++) {
            h.monthCols.get(i).sort = i + 1;
        }
        return h;
    }

    private static List<Object[]> expandRow(TableSpec spec, int colCount, HeaderMap header, int sourceRowNo,
                                            Row poiRow, Map<Integer, String> streamCells) {
        Object[] base = new Object[colCount];
        for (Map.Entry<String, Integer> e : header.fieldCol.entrySet()) {
            set(spec, base, e.getKey(), readCell(poiRow, streamCells, e.getValue()));
        }
        set(spec, base, "SourceRowNo", sourceRowNo);
        if (header.uploadNameCol >= 0) {
            set(spec, base, "UploadProjectName", readCell(poiRow, streamCells, header.uploadNameCol));
        }
        if (header.uploadMcCol >= 0) {
            set(spec, base, "UploadMc", readCell(poiRow, streamCells, header.uploadMcCol));
        }
        BigDecimal total = decimalCell(poiRow, streamCells, header.totalCol);
        List<Object[]> lines = new ArrayList<Object[]>(header.monthCols.size());
        for (MonthCol mc : header.monthCols) {
            Object[] line = base.clone();
            set(spec, line, "MonthSort", mc.sort);
            set(spec, line, "MonthLabel", mc.label);
            set(spec, line, "MonthQty", decimalCell(poiRow, streamCells, mc.colIndex));
            set(spec, line, "SixMonthDemand", total);
            lines.add(line);
        }
        return lines;
    }

    private static boolean isEmptyDataRowPoi(Row row, HeaderMap header) {
        Integer matCol = header.fieldCol.get("MaterialNo");
        if (matCol != null && !readCell(row, null, matCol).isEmpty()) {
            return false;
        }
        for (MonthCol mc : header.monthCols) {
            if (decimalCell(row, null, mc.colIndex) != null) {
                return false;
            }
        }
        return true;
    }

    private static boolean isEmptyDataRowStream(Map<Integer, String> cells, HeaderMap header) {
        Integer matCol = header.fieldCol.get("MaterialNo");
        if (matCol != null) {
            String part = CellValues.normalizePartNo(text(cells.get(matCol)));
            if (!part.isEmpty()) {
                return false;
            }
        }
        for (MonthCol mc : header.monthCols) {
            if (CellValues.fromText(cells.get(mc.colIndex), ColumnType.DECIMAL) != null) {
                return false;
            }
        }
        return true;
    }

    private static String readCell(Row row, Map<Integer, String> streamCells, int col) {
        if (streamCells != null) {
            return text(streamCells.get(col));
        }
        return text(row == null ? null : row.getCell(col));
    }

    private static String mapFixedField(String header) {
        if ("项目号".equals(header)) {
            return "ProjectNo";
        }
        if ("PCBA".equalsIgnoreCase(header)) {
            return "Pcba";
        }
        if ("PCBA版本".equals(header)) {
            return "PcbaVersion";
        }
        if ("TopPN".equals(header)) {
            return "TopPn";
        }
        if ("ParentPN".equals(header)) {
            return "ParentPn";
        }
        if ("InnolightP/N".equalsIgnoreCase(header)) {
            return "MaterialNo";
        }
        if ("Rev.".equalsIgnoreCase(header)) {
            return "Rev";
        }
        if ("Owner".equalsIgnoreCase(header)) {
            return "OwnerName";
        }
        if ("PartType".equalsIgnoreCase(header)) {
            return "PartType";
        }
        if ("Description".equalsIgnoreCase(header)) {
            return "Description";
        }
        if ("Qty".equalsIgnoreCase(header)) {
            return "QtyBom";
        }
        if ("报废率".equals(header)) {
            return "ScrapRate";
        }
        if ("Suppier".equalsIgnoreCase(header) || "Supplier".equalsIgnoreCase(header)) {
            return "Supplier";
        }
        if ("Remark".equalsIgnoreCase(header)) {
            return "Remark";
        }
        if ("AlternateGroup".equalsIgnoreCase(header)) {
            return "AlternateGroup";
        }
        if ("Priority".equalsIgnoreCase(header)) {
            return "Priority";
        }
        if ("MaterialPhase".equalsIgnoreCase(header)) {
            return "MaterialPhase";
        }
        if ("需求用量".equals(header)) {
            return "DemandQty";
        }
        return null;
    }

    private static boolean isMonthHeader(String header) {
        return header != null && header.matches("\\d{1,2}月");
    }

    private static boolean isTotalHeader(String header) {
        return "Total".equalsIgnoreCase(header);
    }

    private static void set(TableSpec spec, Object[] row, String dbColumn, Object value) {
        for (int i = 0; i < spec.getColumns().size(); i++) {
            if (dbColumn.equals(spec.getColumns().get(i).getDbColumn())) {
                if ("DemandQty".equals(dbColumn) || "QtyBom".equals(dbColumn)
                        || "ScrapRate".equals(dbColumn) || "MonthQty".equals(dbColumn)
                        || "SixMonthDemand".equals(dbColumn)) {
                    row[i] = toDecimal(value);
                } else if ("MonthSort".equals(dbColumn) || "SourceRowNo".equals(dbColumn)) {
                    row[i] = toInt(value);
                } else {
                    row[i] = value == null ? null : String.valueOf(value).trim();
                }
                return;
            }
        }
    }

    private static Integer toInt(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return Integer.valueOf(((Number) value).intValue());
        }
        try {
            return Integer.valueOf(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static BigDecimal toDecimal(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof BigDecimal) {
            return (BigDecimal) value;
        }
        Object parsed = CellValues.fromText(String.valueOf(value), ColumnType.DECIMAL);
        return parsed instanceof BigDecimal ? (BigDecimal) parsed : null;
    }

    private static String text(Cell cell) {
        if (cell == null) {
            return "";
        }
        Object v = CellValues.read(cell, ColumnType.STRING);
        return v == null ? "" : String.valueOf(v).trim();
    }

    private static String text(String raw) {
        return raw == null ? "" : raw.trim();
    }

    private static BigDecimal decimalCell(Row row, Map<Integer, String> streamCells, int col) {
        if (col < 0) {
            return null;
        }
        if (streamCells != null) {
            Object v = CellValues.fromText(streamCells.get(col), ColumnType.DECIMAL);
            return v instanceof BigDecimal ? (BigDecimal) v : null;
        }
        if (row == null) {
            return null;
        }
        Object v = CellValues.read(row.getCell(col), ColumnType.DECIMAL);
        return v instanceof BigDecimal ? (BigDecimal) v : null;
    }

    private static final class HeaderMap {
        int headerRowIdx;
        final Map<String, Integer> fieldCol = new HashMap<String, Integer>();
        final List<MonthCol> monthCols = new ArrayList<MonthCol>();
        int totalCol = -1;
        int uploadNameCol = -1;
        int uploadMcCol = -1;
    }

    private static final class MonthCol {
        final int colIndex;
        final String label;
        int sort;

        MonthCol(int colIndex, String label) {
            this.colIndex = colIndex;
            this.label = label;
        }
    }

    private static final class StreamCollector implements XSSFSheetXMLHandler.SheetContentsHandler {
        private final TableSpec spec;
        private final List<Object[]> rows = new ArrayList<Object[]>();
        private final Map<Integer, String> current = new HashMap<Integer, String>();
        private HeaderMap header;
        private int emptyStreak;
        private boolean skipRest;
        private int rowIndex = -1;

        StreamCollector(TableSpec spec) {
            this.spec = spec;
        }

        @Override
        public void startRow(int rowNum) {
            current.clear();
            rowIndex = rowNum;
        }

        @Override
        public void cell(String cellReference, String formattedValue,
                         org.apache.poi.xssf.usermodel.XSSFComment comment) {
            if (skipRest || cellReference == null) {
                return;
            }
            int col = new CellReference(cellReference).getCol();
            current.put(col, formattedValue);
        }

        @Override
        public void endRow(int rowNum) {
            if (skipRest) {
                return;
            }
            if (header == null) {
                if (rowIndex > HEADER_SCAN_ROWS) {
                    skipRest = true;
                    return;
                }
                HeaderMap trial = headerFromCells(normalizeRow(current));
                if (trial != null) {
                    trial.headerRowIdx = rowIndex;
                    header = trial;
                    log.info("EVB BOM stream headerRow={} months={}", rowIndex + 1, header.monthCols.size());
                }
                return;
            }
            if (isEmptyDataRowStream(current, header)) {
                emptyStreak++;
                if (emptyStreak >= EMPTY_ROW_STOP) {
                    skipRest = true;
                }
                return;
            }
            emptyStreak = 0;
            rows.addAll(expandRow(spec, spec.getColumns().size(), header, rowIndex + 1, null, current));
        }

        private static Map<Integer, String> normalizeRow(Map<Integer, String> raw) {
            Map<Integer, String> out = new HashMap<Integer, String>();
            for (Map.Entry<Integer, String> e : raw.entrySet()) {
                out.put(e.getKey(), CellValues.normalizeHeader(e.getValue()));
            }
            return out;
        }
    }
}
