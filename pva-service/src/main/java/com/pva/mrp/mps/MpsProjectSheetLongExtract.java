package com.pva.mrp.mps;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 从「项目」Sheet 抽长表（对齐 poi {@code ModelProdSalesProjectSheetLongExtractSupport}）。
 */
public final class MpsProjectSheetLongExtract {

    private static final int MAX_BODY_ROWS = 25_000;
    private static final int MAX_TIME_COL_SCAN = 480;
    private static final int MAX_TIME_COLS = 160;
    private static final int HEADER_BLANK_BREAK = 24;

    private MpsProjectSheetLongExtract() {
    }

    public static MpsProjectSheetExtractBundle extractBundle(Workbook wb) {
        Sheet sheet = MpsProjectSheetMeta.locateProjectSheet(wb);
        if (sheet == null) {
            return new MpsProjectSheetExtractBundle(List.of(), List.of());
        }
        return extractBundle(sheet);
    }

    public static List<LongRow> extract(Workbook wb) {
        return extractBundle(wb).getRows();
    }

    public static MpsProjectSheetExtractBundle extractBundle(Sheet sheet) {
        List<LongRow> out = new ArrayList<>();
        if (sheet == null) {
            return new MpsProjectSheetExtractBundle(List.of(), out);
        }
        int headerRow0 = MpsProjectSheetMeta.HEADER_ROW_1_BASED - 1;
        Map<String, Integer> colByHeader = readHeaderMap(sheet, headerRow0);
        int bizCol = indexOfHeader(colByHeader, MpsProjectSheetMeta.COL_BIZ_CATEGORY);
        if (bizCol < 0) {
            bizCol = indexOfHeader(colByHeader, "类别");
        }
        if (bizCol < 0) {
            return new MpsProjectSheetExtractBundle(List.of(), out);
        }
        List<TimeCol> timeCols = readTimeColumnsFromToday(sheet, headerRow0, bizCol + 1, LocalDate.now());
        List<MpsProjectSheetExtractBundle.PeriodColumn> periods = new ArrayList<>();
        for (int i = 0; i < timeCols.size(); i++) {
            TimeCol tc = timeCols.get(i);
            LocalDate bs = MpsWeekLabelParse.parseBucketStart(tc.label);
            if (bs == null) {
                continue;
            }
            periods.add(new MpsProjectSheetExtractBundle.PeriodColumn(i, tc.label, bs));
        }
        Workbook workbook = sheet.getWorkbook();
        int last = Math.min(sheet.getLastRowNum(), headerRow0 + MAX_BODY_ROWS);
        int suiteSeq = 0;
        for (int r = headerRow0 + 1; r <= last; ) {
            String headBiz = MpsExcelCells.read(sheet, r, bizCol);
            if (!MpsProjectSheetMeta.isSalesForecastBizCategory(headBiz)) {
                r++;
                continue;
            }
            int suiteLen = MpsProjectSuiteWalk.suiteLengthAt(sheet, r, bizCol, last);
            if (suiteLen <= 0) {
                break;
            }
            int suiteAnchorExcel = r + 1;
            Map<String, String> projectFields = readProjectFixedFields(sheet, r, colByHeader, workbook);
            String salesPlant = MpsProjectSheetMeta.parseExclusiveSalesForecastPlant(headBiz);
            if (salesPlant != null && !salesPlant.isBlank()) {
                projectFields.put(MpsProjectSheetMeta.FIELD_SALES_FORECAST_PLANT, salesPlant);
            }
            out.add(new LongRow(
                    projectFields,
                    salesPlant,
                    norm(headBiz),
                    "",
                    "",
                    suiteAnchorExcel,
                    suiteSeq,
                    suiteAnchorExcel,
                    null));
            for (int i = 0; i < suiteLen; i++) {
                int row0 = r + i;
                String metric = norm(MpsExcelCells.read(sheet, row0, bizCol));
                if (metric.isEmpty()) {
                    continue;
                }
                Row dataRow = sheet.getRow(row0);
                if (dataRow == null) {
                    continue;
                }
                for (int pi = 0; pi < timeCols.size(); pi++) {
                    TimeCol tc = timeCols.get(pi);
                    Cell cell = dataRow.getCell(tc.col0);
                    if (cell == null) {
                        continue;
                    }
                    String text = MpsExcelCells.readCell(cell, workbook);
                    if (text == null || text.isEmpty()) {
                        continue;
                    }
                    out.add(new LongRow(
                            projectFields,
                            salesPlant,
                            metric,
                            tc.label,
                            text,
                            row0 + 1,
                            suiteSeq,
                            suiteAnchorExcel,
                            Integer.valueOf(pi)));
                }
            }
            suiteSeq++;
            r += suiteLen;
        }
        return new MpsProjectSheetExtractBundle(periods, out);
    }

    /** 抽取结束清 POI 线程缓存 */
    public static void finishExtract() {
        MpsExcelCells.clearCaches();
    }

    private static Map<String, String> readProjectFixedFields(Sheet sheet, int anchorRow0,
            Map<String, Integer> colByHeader, Workbook workbook) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String h : MpsProjectSheetMeta.PROJECT_INFO_HEADERS) {
            Integer c = MpsProjectSheetMeta.findHeaderCol(colByHeader, h);
            if (c == null) {
                continue;
            }
            String v = MpsExcelCells.readSuiteField(sheet, anchorRow0, c);
            if (v != null && !v.isBlank()) {
                out.put(MpsProjectSheetMeta.canonicalHeader(h), v.trim());
            }
        }
        return out;
    }

    private static List<TimeCol> readTimeColumnsFromToday(Sheet sheet, int headerRow0, int fromCol0,
            LocalDate today) {
        List<TimeCol> list = new ArrayList<>();
        Row header = sheet.getRow(headerRow0);
        if (header == null) {
            return list;
        }
        int lastCol = Math.min(
                Math.max(fromCol0, header.getLastCellNum()),
                fromCol0 + MAX_TIME_COL_SCAN);
        int blankRun = 0;
        for (int c = fromCol0; c < lastCol && list.size() < MAX_TIME_COLS; c++) {
            String label = norm(MpsExcelCells.read(sheet, headerRow0, c));
            if (label.isEmpty()) {
                blankRun++;
                if (blankRun >= HEADER_BLANK_BREAK) {
                    break;
                }
                continue;
            }
            blankRun = 0;
            if (!MpsWeekLabelParse.importWithinHorizon(label, today, 2)) {
                continue;
            }
            list.add(new TimeCol(c, label));
        }
        return list;
    }

    private static Map<String, Integer> readHeaderMap(Sheet sheet, int headerRow0) {
        Map<String, Integer> colByHeader = new LinkedHashMap<>();
        if (sheet.getRow(headerRow0) == null) {
            return colByHeader;
        }
        short last = sheet.getRow(headerRow0).getLastCellNum();
        for (int c = 0; c < last; c++) {
            String text = MpsExcelCells.read(sheet, headerRow0, c);
            if (text != null && !text.isBlank()) {
                colByHeader.putIfAbsent(text.trim(), c);
            }
        }
        return colByHeader;
    }

    private static int indexOfHeader(Map<String, Integer> colByHeader, String name) {
        if (colByHeader == null || name == null) {
            return -1;
        }
        for (Map.Entry<String, Integer> e : colByHeader.entrySet()) {
            if (e.getKey() != null && MpsProjectSheetMeta.headerSame(name, e.getKey())) {
                return e.getValue();
            }
        }
        return -1;
    }

    private static String norm(String s) {
        return s == null ? "" : s.trim();
    }

    public static final class LongRow {
        private final Map<String, String> projectFields;
        private final String salesForecastPlant;
        private final String metric;
        private final String time;
        private final String value;
        private final int excelRow1;
        private final int suiteSeq;
        private final int suiteAnchorExcelRow;
        private final Integer periodColOrd;

        public LongRow(Map<String, String> projectFields, String salesForecastPlant,
                String metric, String time, String value, int excelRow1,
                int suiteSeq, int suiteAnchorExcelRow, Integer periodColOrd) {
            this.projectFields = projectFields;
            this.salesForecastPlant = salesForecastPlant;
            this.metric = metric;
            this.time = time;
            this.value = value;
            this.excelRow1 = excelRow1;
            this.suiteSeq = suiteSeq;
            this.suiteAnchorExcelRow = suiteAnchorExcelRow;
            this.periodColOrd = periodColOrd;
        }

        public Map<String, String> getProjectFields() {
            return projectFields;
        }

        public String getSalesForecastPlant() {
            return salesForecastPlant;
        }

        public String getMetric() {
            return metric;
        }

        public String getTime() {
            return time;
        }

        public String getValue() {
            return value;
        }

        public int getExcelRow1() {
            return excelRow1;
        }

        public int getSuiteSeq() {
            return suiteSeq;
        }

        public int getSuiteAnchorExcelRow() {
            return suiteAnchorExcelRow;
        }

        public Integer getPeriodColOrd() {
            return periodColOrd;
        }
    }

    private static final class TimeCol {
        final int col0;
        final String label;

        TimeCol(int col0, String label) {
            this.col0 = col0;
            this.label = label;
        }
    }
}