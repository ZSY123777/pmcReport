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

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * RD需求汇总 / BOM清册：第 1 行分配类型（精准分配、预分配、DP），第 2 行 A~U 表头，数据从第 3 行起。
 * 物料号取「BOM料号」列；6个月总需求 = 第 1 行精准分配+预分配各列之和（预分配段截止，遇 DP 止；合并格向左填充），求和后四舍五入取整。
 */
public final class PvaBomCatalogSheetParser {

    private static final Logger log = LoggerFactory.getLogger(PvaBomCatalogSheetParser.class);
    private static final int EMPTY_ROW_STOP = 20;
    /** 分配行合并单元格向右填充的最远列数（流式读入无 merge 元数据） */
    private static final int ALLOC_TAG_FILL_MAX = 120;
    /** 时间轴扫描上界：需求用量右侧再加缓冲，防止无限扩展 */
    private static final int DEMAND_SCAN_PADDING = 8;
    /** B~U 列（0-based 1~20），表头识别失败时按固定列位回退 */
    private static final int POS_FIRST = 1;
    private static final int POS_LAST = 20;

    private PvaBomCatalogSheetParser() {
    }

    public static List<Object[]> parse(File file, TableSpec spec, String versionNo) throws Exception {
        String name = file.getName() == null ? "" : file.getName().toLowerCase();
        if (name.endsWith(".xlsx")) {
            try {
                List<Object[]> streamed = parseXlsxFile(file, spec, versionNo);
                if (!streamed.isEmpty()) {
                    return streamed;
                }
            } catch (Exception ex) {
                log.warn("BOM xlsx stream parse failed, fallback to workbook: {}", ex.getMessage());
            }
            if (file.length() > 4L * 1024 * 1024) {
                throw new IllegalArgumentException(
                        "BOM清册流式解析未读到有效行（请确认表头含 BOM料号、分配行含精准分配/预分配）；"
                                + "文件较大无法降级全量加载，请检查 Sheet「物料需求」结构");
            }
        }
        try (Workbook workbook = WorkbookFactory.create(file)) {
            return parseWorkbook(workbook, spec, versionNo);
        }
    }

    /** 从内存解析，避免 Windows 上临时文件被 POI 误读为损坏 zip。 */
    public static List<Object[]> parseBytes(byte[] data, TableSpec spec, String versionNo) throws Exception {
        if (data == null || data.length < 4) {
            throw new IllegalArgumentException("BOM xlsx 内容为空");
        }
        try {
            List<Object[]> streamed = parseXlsxBytes(data, spec, versionNo);
            if (!streamed.isEmpty()) {
                return streamed;
            }
        } catch (Exception ex) {
            log.warn("BOM xlsx stream parse failed (bytes), fallback to workbook: {}", ex.getMessage());
        }
        if (data.length > 4 * 1024 * 1024) {
            throw new IllegalArgumentException(
                    "BOM清册流式解析未读到有效行（请确认表头含 BOM料号、分配行含精准分配/预分配）；"
                            + "文件较大无法降级全量加载，请检查 Sheet「物料需求」结构");
        }
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(data))) {
            return parseWorkbook(workbook, spec, versionNo);
        }
    }

    private static List<Object[]> parseXlsxFile(File xlsx, TableSpec spec, String versionNo) throws Exception {
        try (OPCPackage pkg = OPCPackage.open(xlsx, PackageAccess.READ)) {
            return parseXlsxPackage(pkg, spec, versionNo);
        }
    }

    private static List<Object[]> parseXlsxBytes(byte[] data, TableSpec spec, String versionNo) throws Exception {
        try (OPCPackage pkg = OPCPackage.open(new ByteArrayInputStream(data))) {
            return parseXlsxPackage(pkg, spec, versionNo);
        }
    }

    private static List<Object[]> parseXlsxPackage(OPCPackage pkg, TableSpec spec, String versionNo) throws Exception {
        List<Object[]> preferred = new ArrayList<Object[]>();
        List<Object[]> fallback = new ArrayList<Object[]>();
        XSSFReader reader = new XSSFReader(pkg);
        SharedStrings sst = new ReadOnlySharedStringsTable(pkg);
        StylesTable styles = reader.getStylesTable();
        XSSFReader.SheetIterator sheets = (XSSFReader.SheetIterator) reader.getSheetsData();
        while (sheets.hasNext()) {
            try (InputStream sheetStream = sheets.next()) {
                String sheetName = sheets.getSheetName();
                SheetCollector collector = new SheetCollector(spec, versionNo);
                XMLReader xmlReader = XMLHelper.newXMLReader();
                xmlReader.setContentHandler(new XSSFSheetXMLHandler(
                        styles, sst, collector, CellValues.exactNumberFormatter(), false));
                xmlReader.parse(new InputSource(sheetStream));
                if (collector.rows.isEmpty()) {
                    continue;
                }
                log.info("BOM catalog sheet={} parsed {} rows", sheetName, collector.rows.size());
                if (preferSheet(sheetName)) {
                    preferred.addAll(collector.rows);
                } else {
                    fallback.addAll(collector.rows);
                }
            }
        }
        return preferred.isEmpty() ? fallback : preferred;
    }

    private static List<Object[]> parseWorkbook(Workbook workbook, TableSpec spec, String versionNo) {
        List<Object[]> preferred = new ArrayList<Object[]>();
        List<Object[]> fallback = new ArrayList<Object[]>();
        for (int s = 0; s < workbook.getNumberOfSheets(); s++) {
            Sheet sheet = workbook.getSheetAt(s);
            if (sheet == null) {
                continue;
            }
            List<Object[]> rows = parseSheet(sheet, spec, versionNo);
            if (rows.isEmpty()) {
                continue;
            }
            if (preferSheet(sheet.getSheetName())) {
                preferred.addAll(rows);
            } else {
                fallback.addAll(rows);
            }
        }
        return preferred.isEmpty() ? fallback : preferred;
    }

    private static List<Object[]> parseSheet(Sheet sheet, TableSpec spec, String versionNo) {
        int lastScan = Math.min(sheet.getLastRowNum(), 25);
        int allocationRow = -1;
        int headerRow = -1;
        Map<Integer, String> allocationCells = new HashMap<Integer, String>();
        Map<Integer, String> headerCells = new HashMap<Integer, String>();
        for (int i = 0; i <= lastScan; i++) {
            Row row = sheet.getRow(i);
            if (row == null) {
                continue;
            }
            Map<Integer, String> cells = readHeaderRow(row);
            if (headerRow < 0 && rowHasBomMaterialHeader(cells)) {
                headerRow = i;
                headerCells = cells;
                if (allocationRow < 0 && i > 0) {
                    Row prev = sheet.getRow(i - 1);
                    if (prev != null) {
                        allocationCells = readHeaderRow(prev);
                        allocationRow = i - 1;
                    }
                }
                break;
            }
        }
        if (headerRow < 0) {
            return new ArrayList<Object[]>();
        }
        Layout layout = buildLayout(spec, allocationCells, headerCells, versionNo);
        if (layout == null || layout.materialCol < 0) {
            return new ArrayList<Object[]>();
        }
        List<Object[]> rows = new ArrayList<Object[]>();
        int emptyStreak = 0;
        for (int r = headerRow + 1; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                emptyStreak++;
                if (emptyStreak >= EMPTY_ROW_STOP) {
                    break;
                }
                continue;
            }
            Object[] parsed = layout.parseRow(readRow(row));
            if (parsed == null) {
                emptyStreak++;
                if (emptyStreak >= EMPTY_ROW_STOP) {
                    break;
                }
                continue;
            }
            emptyStreak = 0;
            rows.add(parsed);
        }
        log.info("BOM catalog sheet={} parsed {} rows (poi)", sheet.getSheetName(), rows.size());
        return rows;
    }

    private static Map<Integer, String> readRow(Row row) {
        Map<Integer, String> cells = new HashMap<Integer, String>();
        short lastCell = row.getLastCellNum();
        for (int c = 0; c < lastCell; c++) {
            String text = CellValues.rawCellText(row.getCell(c));
            if (!text.isEmpty()) {
                cells.put(c, text);
            }
        }
        return cells;
    }

    /** 表头行：规整空白后用于列名匹配。 */
    private static Map<Integer, String> readHeaderRow(Row row) {
        Map<Integer, String> cells = new HashMap<Integer, String>();
        short lastCell = row.getLastCellNum();
        for (int c = 0; c < lastCell; c++) {
            String text = CellValues.headerText(row.getCell(c));
            if (!text.isEmpty()) {
                cells.put(c, text);
            }
        }
        return cells;
    }

    static boolean preferSheet(String sheetName) {
        String name = sheetName == null ? "" : sheetName.trim();
        String upper = name.toUpperCase();
        if (name.contains("物料需求") || name.contains("需求汇总")) {
            return true;
        }
        if (name.contains("清册") || (upper.contains("BOM") && !upper.contains("EVB"))) {
            return true;
        }
        return false;
    }

    private static boolean rowHasBomMaterialHeader(Map<Integer, String> cells) {
        for (String text : cells.values()) {
            String header = CellValues.normalizeHeader(text);
            if (PvaTableRegistry.matchesHeader(PvaTableRegistry.require("bomCatalog"),
                    columnByDb("MaterialNo"), header)) {
                return true;
            }
        }
        return false;
    }

    private static ColumnDef columnByDb(String dbColumn) {
        TableSpec spec = PvaTableRegistry.require("bomCatalog");
        for (ColumnDef col : spec.getColumns()) {
            if (dbColumn.equals(col.getDbColumn())) {
                return col;
            }
        }
        throw new IllegalStateException("missing bomCatalog column: " + dbColumn);
    }

    static Layout buildLayout(TableSpec spec, Map<Integer, String> allocationCells,
                              Map<Integer, String> headerCells, String versionNo) {
        int[] colIndex = mapDataColumns(spec, headerCells);
        if (colIndex == null) {
            return null;
        }
        int materialCol = colIndex[materialColumnIndex(spec)];
        if (materialCol < 0) {
            return null;
        }
        List<Integer> demandCols = resolveDemandCols(allocationCells, headerCells);
        if (demandCols.isEmpty()) {
            log.warn("BOM catalog: no 精准分配/预分配 columns found from allocation row");
            return null;
        }
        log.info("BOM catalog: {} demand columns for SixMonthDemand (cols {}-{})",
                demandCols.size(), demandCols.get(0) + 1, demandCols.get(demandCols.size() - 1) + 1);
        int sixMonthIdx = sixMonthColumnIndex(spec);
        int versionIdx = versionColumnIndex(spec);
        return new Layout(spec, colIndex, materialCol, demandCols, sixMonthIdx, versionIdx, versionNo);
    }

    /**
     * 按第 1 行分配类型动态识别需求列：从「需求用量」右侧起，合并格向左值向右填充，
     * 只纳入精准分配/预分配；预分配段结束或遇到 DP 即停止（不含 DP 及之后列）。
     */
    static List<Integer> resolveDemandCols(Map<Integer, String> allocationCells,
                                           Map<Integer, String> headerCells) {
        int startCol = demandStartCol(headerCells);
        if (startCol < 0) {
            return new ArrayList<Integer>();
        }
        int maxAllocCol = maxIndexedCol(allocationCells, headerCells, startCol);
        int maxHeaderCol = maxIndexedCol(headerCells, startCol);
        int maxCol = Math.max(maxAllocCol, maxHeaderCol);
        int bound = Math.min(maxCol + DEMAND_SCAN_PADDING, startCol + ALLOC_TAG_FILL_MAX);
        Map<Integer, String> effectiveTags = forwardFillAllocationTags(allocationCells, startCol, bound);
        List<Integer> demandCols = new ArrayList<Integer>();
        boolean seenDemand = false;
        for (int c = startCol; c <= bound; c++) {
            String tag = effectiveTags.get(c);
            if (tag == null) {
                tag = "";
            } else {
                tag = normalizeAllocationTag(tag);
            }
            if (!tag.isEmpty()) {
                if (isDpAllocationTag(tag)) {
                    break;
                }
                if (!isDemandAllocationTag(tag)) {
                    if (seenDemand) {
                        break;
                    }
                    continue;
                }
            } else if (seenDemand) {
                break;
            } else {
                continue;
            }
            String header = CellValues.normalizeHeader(headerCells.get(c));
            if ("预分配".equals(header) && isFixedBomHeaderAdjacent(headerCells, c)) {
                continue;
            }
            if (isFixedBomHeader(header)) {
                continue;
            }
            if (header.isEmpty()) {
                if (c > maxHeaderCol) {
                    if (seenDemand) {
                        break;
                    }
                    continue;
                }
                if (!isDemandAllocationTag(tag)) {
                    if (seenDemand) {
                        break;
                    }
                    continue;
                }
            }
            demandCols.add(c);
            seenDemand = true;
        }
        return demandCols;
    }

    /**
     * 合并格在流式解析里只有左上角有字：用上一段标签向右填充，但限制最大跨度。
     */
    static Map<Integer, String> forwardFillAllocationTags(Map<Integer, String> allocationCells,
                                                          int startCol, int endCol) {
        Map<Integer, String> out = new HashMap<Integer, String>();
        String carried = "";
        int fillRemain = 0;
        for (int c = startCol; c <= endCol; c++) {
            String raw = allocationCells.get(c);
            if (raw != null && !raw.trim().isEmpty()) {
                carried = raw.trim();
                fillRemain = ALLOC_TAG_FILL_MAX;
                out.put(c, carried);
                continue;
            }
            if (!carried.isEmpty() && fillRemain > 0) {
                out.put(c, carried);
                fillRemain--;
            }
        }
        return out;
    }

    /** U 列旁的「预分配」汇总列（非周/月时间轴）。 */
    private static boolean isFixedBomHeaderAdjacent(Map<Integer, String> headerCells, int col) {
        if (col <= 0) {
            return true;
        }
        String prev = CellValues.normalizeHeader(headerCells.get(col - 1));
        return "需求用量".equals(prev);
    }

    private static int demandStartCol(Map<Integer, String> headerCells) {
        int demandQtyCol = -1;
        int lastHeaderCol = -1;
        for (Map.Entry<Integer, String> entry : headerCells.entrySet()) {
            String header = CellValues.normalizeHeader(entry.getValue());
            if (header.isEmpty()) {
                continue;
            }
            lastHeaderCol = Math.max(lastHeaderCol, entry.getKey().intValue());
            if ("需求用量".equals(header)) {
                demandQtyCol = entry.getKey().intValue();
            }
        }
        if (demandQtyCol >= 0) {
            int start = demandQtyCol + 1;
            String next = CellValues.normalizeHeader(headerCells.get(start));
            if ("预分配".equals(next)) {
                start++;
            }
            return start;
        }
        return lastHeaderCol >= 0 ? lastHeaderCol + 1 : -1;
    }

    private static int maxIndexedCol(Map<Integer, String> cells, int atLeast) {
        int maxCol = atLeast;
        for (Integer col : cells.keySet()) {
            if (col.intValue() >= atLeast) {
                maxCol = Math.max(maxCol, col.intValue());
            }
        }
        return maxCol;
    }

    private static int maxIndexedCol(Map<Integer, String> allocationCells,
                                     Map<Integer, String> headerCells,
                                     int atLeast) {
        return Math.max(maxIndexedCol(allocationCells, atLeast), maxIndexedCol(headerCells, atLeast));
    }

    private static String normalizeAllocationTag(String raw) {
        return CellValues.normalizeHeader(raw);
    }

    private static boolean isDemandAllocationTag(String tag) {
        return "精准分配".equals(tag) || "预分配".equals(tag);
    }

    private static boolean isDpAllocationTag(String tag) {
        if (tag == null || tag.isEmpty()) {
            return false;
        }
        return "DP".equals(tag) || tag.contains("DP");
    }

    /** A~U 固定字段表头，不能当成需求周期列。 */
    private static boolean isFixedBomHeader(String header) {
        TableSpec spec = PvaTableRegistry.require("bomCatalog");
        for (ColumnDef col : spec.getColumns()) {
            String db = col.getDbColumn();
            if ("SixMonthDemand".equals(db) || "VersionNo".equals(db)) {
                continue;
            }
            if (PvaTableRegistry.matchesHeader(spec, col, header)) {
                return true;
            }
        }
        return false;
    }

    private static int materialColumnIndex(TableSpec spec) {
        for (int i = 0; i < spec.getColumns().size(); i++) {
            if ("MaterialNo".equals(spec.getColumns().get(i).getDbColumn())) {
                return i;
            }
        }
        return -1;
    }

    private static int sixMonthColumnIndex(TableSpec spec) {
        for (int i = 0; i < spec.getColumns().size(); i++) {
            if ("SixMonthDemand".equals(spec.getColumns().get(i).getDbColumn())) {
                return i;
            }
        }
        return -1;
    }

    private static int versionColumnIndex(TableSpec spec) {
        for (int i = 0; i < spec.getColumns().size(); i++) {
            if ("VersionNo".equals(spec.getColumns().get(i).getDbColumn())) {
                return i;
            }
        }
        return -1;
    }

    private static int[] mapDataColumns(TableSpec spec, Map<Integer, String> headerCells) {
        int[] result = new int[spec.getColumns().size()];
        for (int i = 0; i < result.length; i++) {
            result[i] = -1;
        }
        boolean[] used = new boolean[spec.getColumns().size()];
        int hits = 0;
        int maxCol = 0;
        for (Integer col : headerCells.keySet()) {
            if (col > maxCol) {
                maxCol = col;
            }
        }
        for (int excelCol = 0; excelCol <= maxCol; excelCol++) {
            String header = CellValues.normalizeHeader(headerCells.get(excelCol));
            if (header.isEmpty()) {
                continue;
            }
            for (int c = 0; c < spec.getColumns().size(); c++) {
                if (used[c]) {
                    continue;
                }
                String db = spec.getColumns().get(c).getDbColumn();
                if ("SixMonthDemand".equals(db) || "VersionNo".equals(db)) {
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
        applyPositionalFallback(spec, result);
        if (hits < 6 && result[materialColumnIndex(spec)] < 0) {
            return null;
        }
        return result;
    }

    /** A~U 固定列位：B=机种 … U=需求用量 */
    private static void applyPositionalFallback(TableSpec spec, int[] result) {
        int pos = 0;
        for (int c = 0; c < spec.getColumns().size(); c++) {
            String db = spec.getColumns().get(c).getDbColumn();
            if ("SixMonthDemand".equals(db) || "VersionNo".equals(db)) {
                continue;
            }
            if (result[c] < 0 && pos < (POS_LAST - POS_FIRST + 1)) {
                result[c] = POS_FIRST + pos;
            }
            pos++;
        }
    }

    static final class Layout {
        private final TableSpec spec;
        private final int[] colIndex;
        private final int materialCol;
        private final List<Integer> demandCols;
        private final int sixMonthIdx;
        private final int versionIdx;
        private final String versionNo;

        Layout(TableSpec spec, int[] colIndex, int materialCol, List<Integer> demandCols,
               int sixMonthIdx, int versionIdx, String versionNo) {
            this.spec = spec;
            this.colIndex = colIndex;
            this.materialCol = materialCol;
            this.demandCols = demandCols;
            this.sixMonthIdx = sixMonthIdx;
            this.versionIdx = versionIdx;
            this.versionNo = versionNo;
        }

        Object[] parseRow(Map<Integer, String> cells) {
            String part = CellValues.normalizePartNo(text(cells.get(materialCol)));
            if (part.isEmpty()) {
                return null;
            }
            Object[] values = new Object[spec.getColumns().size()];
            boolean any = false;
            for (int c = 0; c < spec.getColumns().size(); c++) {
                ColumnDef def = spec.getColumns().get(c);
                if ("SixMonthDemand".equals(def.getDbColumn())) {
                    values[c] = sumDemandCols(cells);
                    any = true;
                    continue;
                }
                if ("VersionNo".equals(def.getDbColumn())) {
                    values[c] = versionNo;
                    any = true;
                    continue;
                }
                int excelCol = colIndex[c];
                if (excelCol < 0) {
                    continue;
                }
                Object v = CellValues.fromText(cells.get(excelCol), def.getType());
                values[c] = v;
                if (v != null && !(v instanceof String && ((String) v).isEmpty())) {
                    any = true;
                }
            }
            return any ? values : null;
        }

        private BigDecimal sumDemandCols(Map<Integer, String> cells) {
            if (demandCols.isEmpty()) {
                return BigDecimal.ZERO;
            }
            BigDecimal sum = BigDecimal.ZERO;
            for (Integer col : demandCols) {
                String raw = cells.get(col);
                if (raw == null) {
                    continue;
                }
                String text = raw.trim();
                if (text.isEmpty() || "-".equals(text)) {
                    continue;
                }
                Object v = CellValues.fromText(text, ColumnType.DECIMAL);
                if (v instanceof BigDecimal) {
                    sum = sum.add((BigDecimal) v);
                }
            }
            return sum.setScale(0, java.math.RoundingMode.HALF_UP);
        }

        private static String text(String raw) {
            return raw == null ? "" : raw.trim();
        }
    }

    private static class SheetCollector implements XSSFSheetXMLHandler.SheetContentsHandler {
        private final TableSpec spec;
        private final String versionNo;
        private final Map<Integer, String> current = new HashMap<Integer, String>();
        private final List<Object[]> rows = new ArrayList<Object[]>();
        private Map<Integer, String> allocationCells = new HashMap<Integer, String>();
        private Map<Integer, String> previousRow = new HashMap<Integer, String>();
        private Layout layout;
        private int emptyStreak;
        private boolean skipRest;
        private int rowIndex = -1;
        private boolean headerFound;

        SheetCollector(TableSpec spec, String versionNo) {
            this.spec = spec;
            this.versionNo = versionNo;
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
            if (!headerFound) {
                if (rowIndex > 25) {
                    skipRest = true;
                    return;
                }
                if (rowHasBomMaterialHeader(current)) {
                    if (!previousRow.isEmpty() && hasAllocationTag(previousRow)) {
                        allocationCells = new HashMap<Integer, String>(previousRow);
                    }
                    layout = buildLayout(spec, allocationCells, current, versionNo);
                    headerFound = layout != null;
                    if (!headerFound) {
                        skipRest = true;
                    }
                    return;
                }
                if (!current.isEmpty()) {
                    if (hasAllocationTag(current)) {
                        allocationCells = new HashMap<Integer, String>(current);
                    }
                    previousRow = new HashMap<Integer, String>(current);
                }
                return;
            }
            Object[] parsed = layout.parseRow(current);
            if (parsed == null) {
                emptyStreak++;
                if (emptyStreak >= EMPTY_ROW_STOP) {
                    skipRest = true;
                }
                return;
            }
            emptyStreak = 0;
            rows.add(parsed);
        }

        private static boolean hasAllocationTag(Map<Integer, String> cells) {
            for (String text : cells.values()) {
                String tag = CellValues.normalizeHeader(text);
                if (isDemandAllocationTag(tag) || isDpAllocationTag(tag)) {
                    return true;
                }
            }
            return false;
        }
    }
}
