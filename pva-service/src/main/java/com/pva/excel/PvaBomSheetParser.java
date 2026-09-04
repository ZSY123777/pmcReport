package com.pva.excel;

import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.opc.PackageAccess;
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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * BOM清册 / EVB BOM：按表头名找「物料号」和「总需求」列；找不到时回退到原表列号（清册 DC、EVB AA）。
 * 数字与其它上传表一样读原始值，不用单元格显示格式。
 */
public final class PvaBomSheetParser {

    private static final Logger log = LoggerFactory.getLogger(PvaBomSheetParser.class);
    private static final int EMPTY_ROW_STOP = 20;
    private static final int BOM_DC_COL = 106;
    private static final int EVB_AA_COL = 26;

    private PvaBomSheetParser() {
    }

    public static List<Object[]> parse(File file, boolean evb, int versionMonth) throws Exception {
        String name = file.getName() == null ? "" : file.getName().toLowerCase();
        if (name.endsWith(".xlsx")) {
            List<Object[]> streamed = parseXlsx(file, evb, versionMonth);
            if (!streamed.isEmpty()) {
                return streamed;
            }
        }
        try (Workbook workbook = WorkbookFactory.create(file)) {
            return parseWorkbook(workbook, evb, versionMonth);
        }
    }

    private static List<Object[]> parseXlsx(File xlsx, boolean evb, int versionMonth) throws Exception {
        List<Object[]> preferred = new ArrayList<Object[]>();
        List<Object[]> fallback = new ArrayList<Object[]>();
        try (OPCPackage pkg = OPCPackage.open(xlsx, PackageAccess.READ)) {
            XSSFReader reader = new XSSFReader(pkg);
            SharedStrings sst = new ReadOnlySharedStringsTable(pkg);
            StylesTable styles = reader.getStylesTable();
            XSSFReader.SheetIterator sheets = (XSSFReader.SheetIterator) reader.getSheetsData();
            while (sheets.hasNext()) {
                try (InputStream sheetStream = sheets.next()) {
                    String sheetName = sheets.getSheetName();
                    SheetCollector collector = new SheetCollector(evb, versionMonth);
                    XMLReader xmlReader = XMLHelper.newXMLReader();
                    xmlReader.setContentHandler(new XSSFSheetXMLHandler(
                            styles, sst, collector, CellValues.exactNumberFormatter(), false));
                    xmlReader.parse(new InputSource(sheetStream));
                    if (collector.rows.isEmpty()) {
                        continue;
                    }
                    log.info("BOM sheet={} parsed {} rows", sheetName, collector.rows.size());
                    if (preferSheet(sheetName, evb)) {
                        preferred.addAll(collector.rows);
                    } else {
                        fallback.addAll(collector.rows);
                    }
                }
            }
        }
        return preferred.isEmpty() ? fallback : preferred;
    }

    private static List<Object[]> parseWorkbook(Workbook workbook, boolean evb, int versionMonth) {
        List<Object[]> preferred = new ArrayList<Object[]>();
        List<Object[]> fallback = new ArrayList<Object[]>();
        int sheetTotal = workbook.getNumberOfSheets();
        for (int s = 0; s < sheetTotal; s++) {
            Sheet sheet = workbook.getSheetAt(s);
            if (sheet == null) {
                continue;
            }
            List<Object[]> rows = parseSheet(sheet, evb, versionMonth);
            if (rows.isEmpty()) {
                continue;
            }
            if (preferSheet(sheet.getSheetName(), evb)) {
                preferred.addAll(rows);
            } else {
                fallback.addAll(rows);
            }
        }
        return preferred.isEmpty() ? fallback : preferred;
    }

    private static List<Object[]> parseSheet(Sheet sheet, boolean evb, int versionMonth) {
        int last = Math.min(sheet.getLastRowNum(), 20);
        int headerRow = -1;
        int materialCol = -1;
        int demandCol = -1;
        for (int i = 0; i <= last; i++) {
            Row row = sheet.getRow(i);
            if (row == null) {
                continue;
            }
            Map<Integer, String> headers = new HashMap<Integer, String>();
            short lastCell = row.getLastCellNum();
            for (int c = 0; c < lastCell; c++) {
                String text = CellValues.headerText(row.getCell(c));
                if (!text.isEmpty()) {
                    headers.put(c, text);
                }
            }
            int[] mapped = mapColumns(headers, evb, versionMonth);
            if (mapped != null) {
                headerRow = i;
                materialCol = mapped[0];
                demandCol = mapped[1];
                break;
            }
        }
        if (headerRow < 0 || materialCol < 0) {
            return new ArrayList<Object[]>();
        }
        List<Object[]> rows = new ArrayList<Object[]>();
        int emptyStreak = 0;
        int lastRow = sheet.getLastRowNum();
        int width = Math.max(materialCol, demandCol);
        for (int r = headerRow + 1; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row == null || CellValues.isRowEmpty(row, width)) {
                emptyStreak++;
                if (emptyStreak >= EMPTY_ROW_STOP) {
                    break;
                }
                continue;
            }
            emptyStreak = 0;
            String part = CellValues.normalizePartNo(CellValues.headerText(row.getCell(materialCol)));
            if (part.isEmpty()) {
                Object raw = CellValues.read(row.getCell(materialCol), ColumnType.STRING);
                part = CellValues.normalizePartNo(raw == null ? "" : String.valueOf(raw));
            }
            if (part.isEmpty()) {
                continue;
            }
            Object demand = demandCol < 0 ? null : CellValues.read(row.getCell(demandCol), ColumnType.DECIMAL);
            rows.add(new Object[]{part, demand});
        }
        log.info("BOM sheet={} parsed {} rows (poi)", sheet.getSheetName(), rows.size());
        return rows;
    }

    static boolean preferSheet(String sheetName, boolean evb) {
        String name = sheetName == null ? "" : sheetName.toUpperCase();
        if (evb) {
            return name.contains("EVB");
        }
        return name.contains("清册") || (name.contains("BOM") && !name.contains("EVB"));
    }

    static int[] mapColumns(Map<Integer, String> headers, boolean evb, int versionMonth) {
        int materialCol = -1;
        int demandCol = -1;
        int monthDemandCol = -1;
        int juneDemandCol = -1;
        int totalDemandCol = -1;
        for (Map.Entry<Integer, String> entry : headers.entrySet()) {
            String header = CellValues.normalizeHeader(entry.getValue());
            if (header.isEmpty()) {
                continue;
            }
            if (materialCol < 0 && isMaterialHeader(header)) {
                materialCol = entry.getKey();
            }
            if (header.equals(versionMonth + "月总需求")) {
                monthDemandCol = entry.getKey();
            } else if (header.equals("6月总需求") || header.contains("6月总需求")) {
                juneDemandCol = entry.getKey();
            } else if ("总需求".equals(header) || header.endsWith("总需求")) {
                if (totalDemandCol < 0) {
                    totalDemandCol = entry.getKey();
                }
            }
        }
        if (evb) {
            demandCol = totalDemandCol >= 0 ? totalDemandCol
                    : (monthDemandCol >= 0 ? monthDemandCol : juneDemandCol);
            if (demandCol < 0) {
                demandCol = EVB_AA_COL;
            }
        } else {
            demandCol = monthDemandCol >= 0 ? monthDemandCol
                    : (juneDemandCol >= 0 ? juneDemandCol : totalDemandCol);
            if (demandCol < 0) {
                demandCol = BOM_DC_COL;
            }
        }
        if (materialCol < 0) {
            return null;
        }
        return new int[]{materialCol, demandCol};
    }

    private static boolean isMaterialHeader(String header) {
        if (header.contains("项目号") || header.contains("物料组") || header.contains("描述")) {
            return false;
        }
        return "物料号".equals(header)
                || "BOM料号".equals(header)
                || "料号".equals(header)
                || "物料".equals(header)
                || "物料编码".equals(header)
                || "零件号".equals(header)
                || "SAP料号".equals(header)
                || header.endsWith("物料号");
    }

    private static class SheetCollector implements XSSFSheetXMLHandler.SheetContentsHandler {
        private final boolean evb;
        private final int versionMonth;
        private final Map<Integer, String> current = new HashMap<Integer, String>();
        private final List<Object[]> rows = new ArrayList<Object[]>();
        private boolean headerFound;
        private int materialCol = -1;
        private int demandCol = -1;
        private int emptyStreak;
        private boolean skipRest;
        private int rowIndex = -1;

        SheetCollector(boolean evb, int versionMonth) {
            this.evb = evb;
            this.versionMonth = versionMonth;
        }

        @Override
        public void startRow(int rowNum) {
            current.clear();
            rowIndex = rowNum;
        }

        @Override
        public void cell(String cellReference, String formattedValue, org.apache.poi.xssf.usermodel.XSSFComment comment) {
            if (skipRest || cellReference == null) {
                return;
            }
            int col = new CellReference(cellReference).getCol();
            current.put(Integer.valueOf(col), formattedValue);
        }

        @Override
        public void endRow(int rowNum) {
            if (skipRest) {
                return;
            }
            if (!headerFound) {
                if (rowIndex > 20) {
                    skipRest = true;
                    return;
                }
                Map<Integer, String> headers = new HashMap<Integer, String>();
                for (Map.Entry<Integer, String> entry : current.entrySet()) {
                    headers.put(entry.getKey(), CellValues.normalizeHeader(entry.getValue()));
                }
                int[] mapped = mapColumns(headers, evb, versionMonth);
                if (mapped != null) {
                    materialCol = mapped[0];
                    demandCol = mapped[1];
                    headerFound = true;
                }
                return;
            }
            String part = CellValues.normalizePartNo(text(current.get(Integer.valueOf(materialCol))));
            if (part.isEmpty()) {
                emptyStreak++;
                if (emptyStreak >= EMPTY_ROW_STOP) {
                    skipRest = true;
                }
                return;
            }
            emptyStreak = 0;
            Object demand = CellValues.fromText(current.get(Integer.valueOf(demandCol)), ColumnType.DECIMAL);
            rows.add(new Object[]{part, demand});
        }

        private static String text(String raw) {
            return raw == null ? "" : raw.trim();
        }
    }
}
