package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 个人投产明细 / 良率导出：列宽、行高、表头文案与页面 {@code ppBuildUniverWorkbook} 对齐。 */
final class PpExportPersonalLayout {

    private static final float HDR_HEIGHT_PT = 28f;
    private static final float DATA_ROW_HEIGHT_PT = 20f;

    private PpExportPersonalLayout() {
    }

    static void applyDetail(Sheet sheet, PpSheetLayout layout, int headerRow1, int dataStart1, int dataEnd1,
                            String versionNo, List<Integer> weekCols, int paintLastCol1) {
        if (sheet == null || layout == null || versionNo == null || versionNo.isBlank()) {
            return;
        }
        syncPeriodHeadersFromLayout(sheet, layout, headerRow1, versionNo, weekCols, paintLastCol1);
        applyDetailColumnWidths(sheet, layout, weekCols, paintLastCol1);
        applyRowHeights(sheet, headerRow1, dataStart1, dataEnd1);
    }

    static void applyYield(Sheet sheet, PpSheetLayout layout, int headerRow1, int dataStart1, int dataEnd1,
                           List<Integer> weekCols) {
        if (sheet == null || layout == null) {
            return;
        }
        applyYieldColumnWidths(sheet, layout, weekCols);
        applyRowHeights(sheet, headerRow1, dataStart1, dataEnd1);
    }

    /**
     * 固定周期列（Total / 周 / JAN-yy）按 {@link PpVersionPeriodLayout} 写回表头，与页面 periodColumns 一致。
     */
    private static void syncPeriodHeadersFromLayout(Sheet sheet, PpSheetLayout layout, int headerRow1, String versionNo,
                                                    List<Integer> weekCols, int paintLastCol1) {
        PpVersionPeriodLayout.Context ctx = PpVersionPeriodLayout.fromVersion(versionNo);
        List<Map<String, Object>> cols = ctx.detailPeriodColumns();
        int anchor = layout.itemCol + 2 - PpFixedPeriodLayout.FIRST_PERIOD_COL_NO;
        int rollupStart0 = PpExportSheetStyles.detailRollupStartCol0(sheet, headerRow1);
        int baseYear = ctx.baseYear;
        for (Map<String, Object> col : cols) {
            int colNo = periodKeyColNo(col.get("key"));
            if (colNo <= 0) {
                continue;
            }
            String kind = String.valueOf(col.getOrDefault("kind", "")).toUpperCase(Locale.ROOT);
            int physicalCol1;
            if (PpPeriodHeader.KIND_MONTH.equals(kind) || (PpPeriodHeader.KIND_YEAR_TOTAL.equals(kind) && colNo > 14)) {
                if (rollupStart0 < 0) {
                    continue;
                }
                int idx = colNo - PpFixedPeriodLayout.detailRollupStartColNo(ctx.prependPriorDec22);
                if (idx < 0) {
                    continue;
                }
                physicalCol1 = rollupStart0 + idx + 1;
            } else {
                physicalCol1 = colNo + anchor;
            }
            if (physicalCol1 > paintLastCol1) {
                continue;
            }
            if (PpPeriodHeader.KIND_WEEK.equals(kind)) {
                LocalDate d = periodDate(col);
                if (d != null) {
                    PpCellWriter.set(sheet, headerRow1, physicalCol1,
                            Date.from(d.atStartOfDay(ZoneId.systemDefault()).toInstant()));
                }
            } else {
                String label = String.valueOf(col.getOrDefault("label", "")).trim();
                if (!label.isEmpty()) {
                    PpCellWriter.set(sheet, headerRow1, physicalCol1, label);
                }
            }
        }
        PpExportWeekHeaders.applyDetail(sheet, versionNo);
        PpExportSheetStyles.applyWeekHeaderDateFormats(sheet, layout, headerRow1, versionNo);
    }

    private static LocalDate periodDate(Map<String, Object> col) {
        Object raw = col.get("periodDate");
        if (raw == null) {
            return PpPeriodHeader.parseWeekLabel(String.valueOf(col.getOrDefault("labelFull", col.get("label"))));
        }
        String s = String.valueOf(raw).trim();
        if (s.length() >= 10) {
            try {
                return LocalDate.parse(s.substring(0, 10));
            } catch (Exception ignored) {
                return PpPeriodHeader.parseWeekLabel(s);
            }
        }
        return PpPeriodHeader.parseWeekLabel(s);
    }

    private static int periodKeyColNo(Object key) {
        if (key == null) {
            return -1;
        }
        String k = String.valueOf(key).trim().toLowerCase(Locale.ROOT);
        if (!k.startsWith("p")) {
            return -1;
        }
        try {
            return Integer.parseInt(k.substring(1));
        } catch (NumberFormatException ex) {
            return -1;
        }
    }

    private static void applyDetailColumnWidths(Sheet sheet, PpSheetLayout layout, List<Integer> weekCols,
                                                int paintLastCol1) {
        setColumnPx(sheet, layout.pcCol, 56);
        setColumnPx(sheet, layout.productFamilyCol, 64);
        setColumnPx(sheet, layout.projectCodeCol, 88);
        setColumnPx(sheet, layout.processSubCol, 56);
        setColumnPx(sheet, layout.priorityCol, 56);
        setColumnPx(sheet, layout.projectNameCol, 128);
        setColumnPx(sheet, layout.pmCol, 72);
        setColumnPx(sheet, layout.batchQtyCol, 56);
        setColumnPx(sheet, layout.lineTypeCol, 56);
        setColumnPx(sheet, layout.processStageCol, 64);
        setColumnPx(sheet, layout.itemCol, 72);
        if (weekCols != null) {
            for (int col1 : weekCols) {
                setColumnPx(sheet, col1 - 1, 96);
            }
        }
        int rollupStart = PpExportSheetStyles.detailRollupStartCol0(sheet, PpPlanSheetRows.HEADER_ROW_1);
        int rollupEnd = PpExportSheetStyles.detailRollupEndCol0(sheet, PpPlanSheetRows.HEADER_ROW_1);
        if (rollupStart >= 0 && rollupEnd >= rollupStart) {
            int end = Math.min(rollupEnd, paintLastCol1 > 0 ? paintLastCol1 - 1 : rollupEnd);
            for (int c = rollupStart; c <= end; c++) {
                setColumnPx(sheet, c, 96);
            }
        }
        for (int c = layout.joinColStart; c <= layout.joinColEnd; c++) {
            sheet.setColumnHidden(c, true);
            sheet.setColumnWidth(c, 0);
        }
    }

    private static void applyYieldColumnWidths(Sheet sheet, PpSheetLayout layout, List<Integer> weekCols) {
        setColumnPx(sheet, layout.pcCol, 56);
        setColumnPx(sheet, layout.productFamilyCol, 64);
        setColumnPx(sheet, layout.pmCol, 72);
        setColumnPx(sheet, layout.projectCodeCol, 88);
        setColumnPx(sheet, layout.projectNameCol, 128);
        setColumnPx(sheet, layout.batchQtyCol, 56);
        setColumnPx(sheet, layout.lineTypeCol, 56);
        setColumnPx(sheet, layout.processStageCol, 72);
        setColumnPx(sheet, layout.processSubCol, 56);
        setColumnPx(sheet, layout.itemCol, 72);
        int avgCol = findHeaderCol(sheet, PpPlanSheetRows.HEADER_ROW_1, "AVG");
        if (avgCol >= 0) {
            setColumnPx(sheet, avgCol, 56);
        }
        if (weekCols != null) {
            for (int col1 : weekCols) {
                setColumnPx(sheet, col1 - 1, 96);
            }
        }
        for (int c = layout.joinColStart; c <= layout.joinColEnd; c++) {
            sheet.setColumnHidden(c, true);
            sheet.setColumnWidth(c, 0);
        }
    }

    private static void applyRowHeights(Sheet sheet, int headerRow1, int dataStart1, int dataEnd1) {
        Row header = sheet.getRow(headerRow1 - 1);
        if (header != null) {
            header.setHeightInPoints(HDR_HEIGHT_PT);
        }
        for (int r = dataStart1; r <= dataEnd1; r++) {
            Row row = sheet.getRow(r - 1);
            if (row == null) {
                row = sheet.createRow(r - 1);
            }
            if (row.getHeightInPoints() < DATA_ROW_HEIGHT_PT) {
                row.setHeightInPoints(DATA_ROW_HEIGHT_PT);
            }
        }
    }

    private static void setColumnPx(Sheet sheet, int col0, int px) {
        if (sheet == null || col0 < 0) {
            return;
        }
        int width = Math.min(260 * 256 / 7, Math.max(48, (px - 5) * 256 / 7));
        sheet.setColumnWidth(col0, width);
        sheet.setColumnHidden(col0, false);
    }

    private static int findHeaderCol(Sheet sheet, int headerRow1, String name) {
        Row row = sheet.getRow(headerRow1 - 1);
        if (row == null) {
            return -1;
        }
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            Cell cell = row.getCell(c);
            if (cell != null && name.equalsIgnoreCase(com.pva.excel.CellValues.rawCellText(cell).trim())) {
                return c;
            }
        }
        return -1;
    }
}