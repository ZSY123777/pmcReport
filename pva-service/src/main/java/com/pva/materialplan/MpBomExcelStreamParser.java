package com.pva.materialplan;

import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.opc.PackageAccess;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.util.XMLHelper;
import org.apache.poi.xssf.eventusermodel.ReadOnlySharedStringsTable;
import org.apache.poi.xssf.eventusermodel.XSSFReader;
import org.apache.poi.xssf.eventusermodel.XSSFSheetXMLHandler;
import org.apache.poi.xssf.model.SharedStrings;
import org.apache.poi.xssf.model.StylesTable;
import org.apache.poi.xssf.usermodel.XSSFComment;
import org.xml.sax.InputSource;
import org.xml.sax.XMLReader;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 大 xlsx 只流式读目标 BOM Sheet，避免 {@link org.apache.poi.ss.usermodel.WorkbookFactory} 整本进堆。
 */
final class MpBomExcelStreamParser {

    private MpBomExcelStreamParser() {
    }

    static MpBomExcelImportService.ParseResult parse(File xlsx, Map<String, String> labelToKey) throws Exception {
        MpBomExcelImportService.ParseResult preferred = null;
        MpBomExcelImportService.ParseResult fallback = null;
        try (OPCPackage pkg = OPCPackage.open(xlsx, PackageAccess.READ)) {
            XSSFReader reader = new XSSFReader(pkg);
            SharedStrings sst = new ReadOnlySharedStringsTable(pkg);
            StylesTable styles = reader.getStylesTable();
            XSSFReader.SheetIterator sheets = (XSSFReader.SheetIterator) reader.getSheetsData();
            while (sheets.hasNext()) {
                try (InputStream sheetStream = sheets.next()) {
                    String sheetName = sheets.getSheetName();
                    int pri = sheetPriority(sheetName);
                    if (pri < 0) {
                        continue;
                    }
                    MpBomExcelImportService.ParseResult parsed = parseSheet(
                            sheetStream, styles, sst, sheetName, labelToKey);
                    if (pri == 0) {
                        return parsed;
                    }
                    if (pri == 1) {
                        preferred = parsed;
                    } else if (fallback == null) {
                        fallback = parsed;
                    }
                }
            }
        }
        if (preferred != null) {
            return preferred;
        }
        if (fallback != null) {
            return fallback;
        }
        throw new IllegalArgumentException("没找到 BOM 工作表（需要「BOM清单&需求-DP」或「BOM维护」）");
    }

    private static int sheetPriority(String name) {
        if (name == null) {
            return -1;
        }
        if (com.pva.mrp.MrpBomService.BOM_DEMAND_SHEET_NAME.equals(name)) {
            return 0;
        }
        if ("BOM维护".equals(name)) {
            return 1;
        }
        if (name.contains("BOM") && (name.contains("需求") || name.contains("维护") || name.contains("DP"))) {
            return 2;
        }
        return -1;
    }

    private static MpBomExcelImportService.ParseResult parseSheet(
            InputStream sheetStream,
            StylesTable styles,
            SharedStrings sst,
            String sheetName,
            Map<String, String> labelToKey) throws Exception {
        BomSheetHandler handler = new BomSheetHandler(sheetName, labelToKey);
        XMLReader xmlReader = XMLHelper.newXMLReader();
        xmlReader.setContentHandler(new XSSFSheetXMLHandler(
                styles, sst, handler, new org.apache.poi.ss.usermodel.DataFormatter(Locale.ROOT), false));
        xmlReader.parse(new InputSource(sheetStream));
        return handler.finish();
    }

    private static final class BomSheetHandler implements XSSFSheetXMLHandler.SheetContentsHandler {

        private final String sheetName;
        private final Map<String, String> labelToKey;

        private final Map<Integer, String> current = new HashMap<Integer, String>();

        private boolean headerLocked;
        private int headerRowIndex = -1;
        private int bestScore = -1;
        private Map<Integer, String> bestHeaderCells = new HashMap<Integer, String>();
        private Map<String, Integer> colByKey;

        private final List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        private int skippedRows;
        private int maxCol;

        BomSheetHandler(String sheetName, Map<String, String> labelToKey) {
            this.sheetName = sheetName;
            this.labelToKey = labelToKey;
        }

        @Override
        public void startRow(int rowNum) {
            current.clear();
        }

        @Override
        public void cell(String cellReference, String formattedValue, XSSFComment comment) {
            if (cellReference == null) {
                return;
            }
            int col = new CellReference(cellReference).getCol();
            if (col > maxCol) {
                maxCol = col;
            }
            if (formattedValue != null) {
                current.put(col, formattedValue.trim());
            }
        }

        @Override
        public void endRow(int rowNum) {
            if (!headerLocked) {
                int score = scoreCells(current, labelToKey);
                if (score > bestScore) {
                    bestScore = score;
                    headerRowIndex = rowNum;
                    bestHeaderCells = new HashMap<Integer, String>(current);
                }
                boolean canLock = bestScore >= 5 && headerRowIndex >= 0
                        && (rowNum > headerRowIndex || rowNum >= 24);
                if (canLock) {
                    lockHeader();
                } else if (rowNum >= 24) {
                    lockHeader();
                } else {
                    return;
                }
            }
            if (rowNum <= headerRowIndex) {
                return;
            }
            if (current.isEmpty()) {
                skippedRows++;
                return;
            }
            Map<String, Object> row = rowFromCells(current, colByKey);
            if (!MpBomExcelImportService.isImportableRow(row)) {
                skippedRows++;
                return;
            }
            rows.add(row);
        }

        private void lockHeader() {
            if (headerLocked) {
                return;
            }
            headerLocked = true;
            if (bestScore < 5 || headerRowIndex < 0) {
                throw new IllegalArgumentException("在工作表「" + sheetName
                        + "」前 25 行没找到 BOM 表头（需含「BOM料号」「机种」等）");
            }
            colByKey = mapHeaderCells(bestHeaderCells, labelToKey);
            if (!colByKey.containsKey("bomMaterialNo") && !colByKey.containsKey("qtyBom")) {
                throw new IllegalArgumentException("表头未识别到「BOM料号」——当前工作表「" + sheetName + "」");
            }
        }

        MpBomExcelImportService.ParseResult finish() {
            if (!headerLocked) {
                lockHeader();
            }
            if (rows.isEmpty()) {
                throw new IllegalArgumentException("工作表「" + sheetName + "」在表头下没有可导入的 BOM 行");
            }
            MpBomExcelImportService.ParseResult out = new MpBomExcelImportService.ParseResult();
            out.sheetName = sheetName;
            out.headerRowIndex = headerRowIndex;
            out.matchedHeaders = colByKey.size();
            out.skippedRows = skippedRows;
            out.rows = rows;
            return out;
        }
    }

    private static Map<String, Integer> mapHeaderCells(
            Map<Integer, String> cells, Map<String, String> labelToKey) {
        Map<String, Integer> colByKey = new LinkedHashMap<String, Integer>();
        for (Map.Entry<Integer, String> e : cells.entrySet()) {
            String key = MpBomExcelImportService.resolveLabelKey(e.getValue(), labelToKey);
            if (key != null && !colByKey.containsKey(key)) {
                colByKey.put(key, e.getKey());
            }
        }
        return colByKey;
    }

    private static Map<String, Object> rowFromCells(
            Map<Integer, String> cells, Map<String, Integer> colByKey) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        for (Map.Entry<String, Integer> e : colByKey.entrySet()) {
            String key = e.getKey();
            if ("versionNo".equals(key)) {
                continue;
            }
            String raw = cells.get(e.getValue());
            row.put(key, MpBomExcelImportService.parseCellText(key, raw));
        }
        return row;
    }

    private static int scoreCells(Map<Integer, String> cells, Map<String, String> labelToKey) {
        int score = 0;
        boolean hasPn = false;
        boolean hasQty = false;
        for (String label : cells.values()) {
            String key = MpBomExcelImportService.resolveLabelKey(label, labelToKey);
            if (key == null) {
                continue;
            }
            score++;
            if ("bomMaterialNo".equals(key)) {
                hasPn = true;
            }
            if ("qtyBom".equals(key)) {
                hasQty = true;
            }
        }
        if (hasPn) {
            score += 3;
        }
        if (hasQty) {
            score++;
        }
        return score;
    }
}