package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 *  bundled 模版上的周期列（含全年周列），用于网页列定义与年合计；与库里实际有数的列合并，不单靠 DISTINCT。
 */
final class PpTemplatePeriodCatalog {

    private static final int MAX_PERIOD_SCAN_COL = 512;

    private static volatile List<Map<String, Object>> DETAIL_COLUMNS;

    private PpTemplatePeriodCatalog() {
    }

    static List<Map<String, Object>> mergeDetailColumns(List<Map<String, Object>> fromDb) {
        List<Map<String, Object>> tpl = detailColumnsFromTemplate();
        if (tpl.isEmpty()) {
            return fromDb;
        }
        Map<Integer, Map<String, Object>> merged = new TreeMap<>();
        for (Map<String, Object> col : tpl) {
            int no = colNo(col);
            if (no >= 0) {
                merged.put(no, col);
            }
        }
        // 本版本入库/上传的表头（PeriodLabel）必须覆盖 bundled 模版，否则 p53 等列号对、日期错行。
        for (Map<String, Object> col : fromDb) {
            int no = colNo(col);
            if (no >= 0) {
                merged.put(no, col);
            }
        }
        return new ArrayList<>(merged.values());
    }

    private static List<Map<String, Object>> detailColumnsFromTemplate() {
        List<Map<String, Object>> cached = DETAIL_COLUMNS;
        if (cached != null) {
            return cached;
        }
        synchronized (PpTemplatePeriodCatalog.class) {
            if (DETAIL_COLUMNS != null) {
                return DETAIL_COLUMNS;
            }
            DETAIL_COLUMNS = loadDetailColumns();
            return DETAIL_COLUMNS;
        }
    }

    private static List<Map<String, Object>> loadDetailColumns() {
        try (Workbook wb = WorkbookFactory.create(
                new ByteArrayInputStream(PpBundledTemplateResource.loadPlainBytes()))) {
            Sheet sheet = findDetailSheet(wb);
            if (sheet == null) {
                return List.of();
            }
            Row header = sheet.getRow(2);
            if (header == null) {
                return List.of();
            }
            PpSheetLayout layout = PpSheetLayout.forYieldOrDetailHeader(header);
            Row dateBand = sheet.getRow(0);
            List<PpPeriodHeader> periods = readPeriods(header, layout.itemCol + 1, dateBand);
            List<Map<String, Object>> cols = new ArrayList<>();
            for (PpPeriodHeader ph : periods) {
                cols.add(periodHeaderToMap(ph));
            }
            return cols;
        } catch (Exception ex) {
            return List.of();
        }
    }

    private static Sheet findDetailSheet(Workbook wb) {
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            String n = wb.getSheetName(i);
            if (n != null && n.contains("投产明细") && n.contains("填写")) {
                return wb.getSheetAt(i);
            }
        }
        return null;
    }

    /** 与 {@link PpProdDemandImporter} 周列识别一致。 */
    private static List<PpPeriodHeader> readPeriods(Row header, int startCol0, Row dateBand) {
        Map<Integer, PpPeriodHeader> byCol = new LinkedHashMap<>();
        int limit = Math.max(header.getLastCellNum(), dateBand == null ? 0 : dateBand.getLastCellNum());
        limit = Math.min(limit, MAX_PERIOD_SCAN_COL);
        int blankStreak = 0;
        for (int c = startCol0; c < limit; c++) {
            PpPeriodHeader ph = PpPeriodHeader.parse(header.getCell(c), c + 1);
            if (ph == null || !ph.importable()) {
                if (dateBand != null && (ph == null || PpPeriodHeader.KIND_WEEK.equals(ph.kind))) {
                    PpPeriodHeader band = PpPeriodHeader.parse(dateBand.getCell(c), c + 1);
                    if (band != null && PpPeriodHeader.KIND_WEEK.equals(band.kind)) {
                        blankStreak = 0;
                        byCol.putIfAbsent(c + 1, band);
                        continue;
                    }
                }
                blankStreak++;
                if (blankStreak >= 16 && !byCol.isEmpty()) {
                    break;
                }
                continue;
            }
            blankStreak = 0;
            byCol.put(c + 1, ph);
        }
        return new ArrayList<>(byCol.values());
    }

    private static Map<String, Object> periodHeaderToMap(PpPeriodHeader ph) {
        Map<String, Object> col = new LinkedHashMap<>();
        col.put("key", "p" + ph.colNo);
        col.put("label", ph.label);
        col.put("kind", ph.kind);
        if (ph.periodDate != null) {
            col.put("periodDate", ph.periodDate.toString());
        }
        return col;
    }

    private static int colNo(Map<String, Object> col) {
        Object key = col.get("key");
        if (key == null) {
            return -1;
        }
        String s = String.valueOf(key);
        if (!s.startsWith("p")) {
            return -1;
        }
        try {
            return Integer.parseInt(s.substring(1));
        } catch (NumberFormatException ex) {
            return -1;
        }
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static java.time.LocalDate parseLabelWeekDate(String label) {
        return PpPeriodHeader.parseWeekLabel(label);
    }
}
