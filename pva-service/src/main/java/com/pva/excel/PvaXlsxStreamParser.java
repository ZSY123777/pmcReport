package com.pva.excel;

import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.opc.PackageAccess;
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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * xlsx 流式导入。数字列走 {@link CellValues#exactNumberFormatter()}，
 * 取公式栏原始值（如 6.8067），不用单元格显示格式（如 7）。
 */
public class PvaXlsxStreamParser {

    private static final Logger log = LoggerFactory.getLogger(PvaXlsxStreamParser.class);
    private static final int EMPTY_ROW_STOP = 20;

    private PvaXlsxStreamParser() {
    }

    public static ParseResult parse(File xlsx, TableSpec spec) throws Exception {
        ParseResult named = parseInternal(xlsx, spec, true);
        if (!named.rows.isEmpty() || !spec.hasSheetName() || spec.isSheetNamePrefixPattern()) {
            return named;
        }
        log.warn("{} sheet={} not found, fallback to first header-matching sheet",
                spec.getTableName(), spec.getSheetName());
        return parseInternal(xlsx, spec, false);
    }

    private static ParseResult parseInternal(File xlsx, TableSpec spec, boolean enforceSheetName) throws Exception {
        List<Object[]> rows = new ArrayList<Object[]>();
        int usedSheets = 0;
        try (OPCPackage pkg = OPCPackage.open(xlsx, PackageAccess.READ)) {
            XSSFReader reader = new XSSFReader(pkg);
            SharedStrings sst = new ReadOnlySharedStringsTable(pkg);
            StylesTable styles = reader.getStylesTable();
            XSSFReader.SheetIterator sheets = (XSSFReader.SheetIterator) reader.getSheetsData();
            while (sheets.hasNext()) {
                try (InputStream sheetStream = sheets.next()) {
                    String sheetName = sheets.getSheetName();
                    if (spec.isExcludedSheet(sheetName)) {
                        log.info("{} sheet={} skipped (excluded)", spec.getTableName(), sheetName);
                        continue;
                    }
                    if (enforceSheetName && spec.hasSheetName() && !spec.matchesSheet(sheetName)) {
                        log.info("{} sheet={} skipped (name filter {})",
                                spec.getTableName(), sheetName, spec.getSheetName());
                        continue;
                    }
                    SheetCollector collector = new SheetCollector(spec);
                    XMLReader xmlReader = XMLHelper.newXMLReader();
                    xmlReader.setContentHandler(new XSSFSheetXMLHandler(
                            styles, sst, collector, CellValues.exactNumberFormatter(), false));
                    xmlReader.parse(new InputSource(sheetStream));
                    if (collector.rows.isEmpty()) {
                        continue;
                    }
                    rows.addAll(collector.rows);
                    usedSheets++;
                    log.info("{} sheet={} parsed {} rows (stream)", spec.getTableName(), sheetName, collector.rows.size());
                    if (!spec.isReadAllSheets()) {
                        break;
                    }
                }
            }
        }
        ParseResult result = new ParseResult();
        result.rows = rows;
        result.sheetCount = usedSheets;
        return result;
    }

    public static class ParseResult {
        public List<Object[]> rows;
        public int sheetCount;
    }

    private static class SheetCollector implements XSSFSheetXMLHandler.SheetContentsHandler {
        private final TableSpec spec;
        private final Map<Integer, String> current = new HashMap<Integer, String>();
        private final List<Object[]> rows = new ArrayList<Object[]>();
        private int[] colIndex;
        private boolean headerFound;
        private int emptyStreak;
        private boolean skipRest;

        SheetCollector(TableSpec spec) {
            this.spec = spec;
        }

        @Override
        public void startRow(int rowNum) {
            current.clear();
        }

        @Override
        public void cell(String cellReference, String formattedValue, org.apache.poi.xssf.usermodel.XSSFComment comment) {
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
            if (!headerFound) {
                if (rowNum > 15) {
                    skipRest = true;
                    return;
                }
                int[] mapped = mapHeaders(current, spec);
                if (mapped != null) {
                    colIndex = mapped;
                    headerFound = true;
                }
                return;
            }
            Object[] values = new Object[spec.getColumns().size()];
            boolean any = false;
            for (int c = 0; c < spec.getColumns().size(); c++) {
                if (colIndex[c] < 0) {
                    continue;
                }
                ColumnDef col = spec.getColumns().get(c);
                String cellText = current.get(colIndex[c]);
                Object v = ("opo".equals(spec.getKey()) || "materialMaster".equals(spec.getKey()))
                        && col.getType() == ColumnType.DATE
                        ? OpoExcelDates.parse(cellText)
                        : CellValues.fromText(cellText, col.getType());
                values[c] = v;
                if (v != null) {
                    any = true;
                }
            }
            if (any) {
                rows.add(values);
                emptyStreak = 0;
            } else {
                emptyStreak++;
                if (emptyStreak >= EMPTY_ROW_STOP) {
                    skipRest = true;
                }
            }
        }
    }

    private static int[] mapHeaders(Map<Integer, String> headerCells, TableSpec spec) {
        if (headerCells.isEmpty()) {
            return null;
        }
        int[] result = new int[spec.getColumns().size()];
        for (int i = 0; i < result.length; i++) {
            result[i] = -1;
        }
        boolean[] used = new boolean[spec.getColumns().size()];
        int maxCol = 0;
        for (Integer col : headerCells.keySet()) {
            if (col > maxCol) {
                maxCol = col;
            }
        }
        int hits = 0;
        for (int excelCol = 0; excelCol <= maxCol; excelCol++) {
            String header = CellValues.normalizeHeader(headerCells.get(excelCol));
            if (header == null || header.isEmpty()) {
                continue;
            }
            for (int c = 0; c < spec.getColumns().size(); c++) {
                if (used[c]) {
                    continue;
                }
                if (PvaTableRegistry.matchesHeader(spec, spec.getColumns().get(c), header)) {
                    result[c] = excelCol;
                    used[c] = true;
                    hits++;
                    break;
                }
            }
        }
        PvaTableRegistry.fillPositionalMatchType(spec, result);
        if (hits < PvaTableRegistry.headerHitThreshold(spec)) {
            return null;
        }
        int missing = 0;
        for (int idx : result) {
            if (idx < 0) {
                missing++;
            }
        }
        if (!"rdInventory".equals(spec.getKey()) && missing > spec.getColumns().size() / 3) {
            return null;
        }
        return result;
    }
}
