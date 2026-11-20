package com.pva.proddemand;

import org.springframework.jdbc.core.JdbcTemplate;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * 全量导出直接改工作表 XML，只写入有值的格子。
 * 不经过 POI 把整本工作簿再写一遍。
 */
final class PpExportXmlFill {

    private static final int HEADER_DETAIL = PpPlanSheetRows.HEADER_ROW_1;
    private static final int DATA_DETAIL = PpPlanSheetRows.DATA_START_ROW_1;
    /** 良率「填写规则」合并区 E~N、第 1~2 行（与 2026 投产需求计划模版一致）。 */
    private static final int YIELD_RULE_COL_START = 5;
    private static final int YIELD_RULE_COL_END = 14;
    private static final int HEADER_BETA = 1;
    private static final int DATA_BETA = 2;
    private static final Pattern MONTH = Pattern.compile("^(\\d{1,2})\\s*月\\s*$");
    /** 透视月度列：表头就是 1～12，不是「1月」。 */
    private static final Pattern BARE_MONTH = Pattern.compile("^([1-9]|1[0-2])$");
    private static final Pattern DATE_TEXT = Pattern.compile("^(\\d{4})/(\\d{1,2})/(\\d{1,2})$");
    private static final Pattern EN_MONTH = Pattern.compile(
            "^(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)-(\\d{2}|\\d{4})$",
            Pattern.CASE_INSENSITIVE);
    private static final String[] EN_MONTHS = {
            "jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"
    };

    private static final LocalDate EXCEL_EPOCH = LocalDate.of(1899, 12, 30);

    private PpExportXmlFill() {
    }

    /**
     * 只改模版里已经是周列的格子的年份。列号跟表头走，避免按理论列号覆盖 Item / Total。
     */
    private static void writeWeekHeadersFromVersion(SheetXml xml, String versionNo) {
        if (xml == null || versionNo == null || versionNo.isBlank()) {
            return;
        }
        int baseYear = PpVersionPeriodLayout.fromVersion(versionNo).baseYear;
        int headerRow = HEADER_DETAIL;
        Map<Integer, String> labels = xml.rowLabels(headerRow);
        int templateYear = 0;
        List<Integer> cols = new ArrayList<>();
        List<LocalDate> dates = new ArrayList<>();
        for (Map.Entry<Integer, String> e : labels.entrySet()) {
            LocalDate d = PpPeriodHeader.parseWeekLabel(e.getValue());
            if (d == null) {
                continue;
            }
            int dom = d.getDayOfMonth();
            if (dom != 1 && dom != 8 && dom != 15 && dom != 22) {
                continue;
            }
            cols.add(e.getKey());
            dates.add(d);
            if (templateYear == 0 || d.getYear() < templateYear) {
                templateYear = d.getYear();
            }
        }
        if (cols.isEmpty() || templateYear <= 0 || templateYear == baseYear) {
            return;
        }
        int shift = baseYear - templateYear;
        for (int i = 0; i < cols.size(); i++) {
            LocalDate d = dates.get(i).plusYears(shift);
            long serial = d.toEpochDay() - EXCEL_EPOCH.toEpochDay();
            xml.setNumberPreserve(headerRow, cols.get(i), BigDecimal.valueOf(serial));
        }
    }

    static byte[] fill(byte[] xlsx, JdbcTemplate jdbc, String uploadUser, String versionNo, String projectType)
            throws IOException {
        Map<String, byte[]> zip = readZip(xlsx);
        String[] shared = sharedStrings(zip.get("xl/sharedStrings.xml"));
        boolean full = projectType == null || projectType.isEmpty();
        for (SheetRef sheet : listSheets(zip)) {
            String name = sheet.name;
            if (name.contains("投产明细") && name.contains("填写") && full) {
                patchDetail(zip, sheet, shared, jdbc, uploadUser, versionNo);
            } else if (name.contains("良率") && full) {
                patchYield(zip, sheet, shared, jdbc, uploadUser, versionNo);
            } else if (isBetaRampSheet(name)) {
                continue;
            } else if (!excluded(name) && isProjectSheet(zip, sheet, shared)) {
                String pt = cleanProjectType(name);
                if (!full && !projectType.equals(pt)) {
                    continue;
                }
                patchProject(zip, sheet, shared, jdbc, uploadUser, versionNo, pt);
            } else if (full && name.contains("总结")) {
                patchSummaryBanner(zip, sheet, shared, versionNo);
            }
        }
        return writeZip(zip);
    }

    private static void moveDiffSheetLast(Map<String, byte[]> zip) {
        byte[] wbBytes = zip.get("xl/workbook.xml");
        if (wbBytes == null) {
            return;
        }
        String wb = new String(wbBytes, StandardCharsets.UTF_8);
        Matcher m = Pattern.compile("<sheet\\b[^>]*/>").matcher(wb);
        List<String> sheets = new ArrayList<>();
        List<String> diff = new ArrayList<>();
        while (m.find()) {
            String tag = m.group();
            if (tag.contains("较上一版") || tag.contains("变动差异")) {
                diff.add(tag);
            } else {
                sheets.add(tag);
            }
        }
        if (diff.isEmpty()) {
            return;
        }
        sheets.addAll(diff);
        int open = wb.indexOf("<sheets");
        int close = wb.indexOf("</sheets>");
        if (open < 0 || close < 0) {
            return;
        }
        int gt = wb.indexOf('>', open);
        if (gt < 0) {
            return;
        }
        String rebuilt = wb.substring(0, gt + 1) + String.join("", sheets) + wb.substring(close);
        zip.put("xl/workbook.xml", rebuilt.getBytes(StandardCharsets.UTF_8));
    }

    private static void patchSummaryBanner(Map<String, byte[]> zip, SheetRef sheet, String[] shared, String version) {
        SheetXml xml = SheetXml.parse(new String(zip.get(sheet.path), StandardCharsets.UTF_8), shared);
        String stamp = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
        String title = "版本 " + version + "  ·  导出 " + stamp
                + "  ·  周列 " + PpSummaryReportWindow.rangeLabel();
        if (xml.hasCell(1, 2)) {
            xml.setTextPreserve(1, 2, title);
        } else {
            xml.setText(1, 1, title);
        }
        zip.put(sheet.path, xml.toXml().getBytes(StandardCharsets.UTF_8));
    }

    private static void patchDetail(Map<String, byte[]> zip, SheetRef sheet, String[] shared, JdbcTemplate jdbc,
                                    String user, String version) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT RowNo, JoinColA, JoinColB, JoinColC, JoinColD, PC, ProductFamily, PM, ProjectName, "
                        + "ProjectCode, BatchQty, LineType, ProcessStage, ProcessSub, PriorityLevel, Item, PeriodColNo, "
                        + "PeriodKind, PeriodDate, QtyValue, NoteText FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=? "
                        + "ORDER BY RowNo, PeriodColNo",                 user, version);
        SheetXml xml = SheetXml.parse(new String(zip.get(sheet.path), StandardCharsets.UTF_8), shared);
        writeWeekHeadersFromVersion(xml, version);
        if (rows.isEmpty()) {
            zip.put(sheet.path, xml.toXml().getBytes(StandardCharsets.UTF_8));
            return;
        }
        PpSheetLayout layout = PpSheetLayout.forNameMap(xml.headerNames(HEADER_DETAIL), true);
        Grouped grouped = group(rows, true, version);
        List<Integer> weekCols = xml.weekColumns(HEADER_DETAIL, layout.itemCol + 1);
        Map<String, Integer> headers = xml.headerNames(HEADER_DETAIL);
        int firstCol = layout.joinColStart + 1;
        int lastCol = detailLastCol(layout, weekCols, headers, xml, version);
        Map<Integer, LocalDate> colToDate = detailColToDate(xml, weekCols);
        Map<LocalDate, Integer> dateToCol = new LinkedHashMap<>();
        for (Map.Entry<Integer, LocalDate> e : colToDate.entrySet()) {
            dateToCol.putIfAbsent(e.getValue(), e.getKey());
        }
        Map<String, Map<String, Object>> lineCanon = PpProjectLineCanon.index(grouped.meta.values());
        List<Integer> order = PpDetailExportOrder.sortRowNosByPcThenRowNo(grouped.meta);
        List<Map<String, Object>> orderedMetas = new ArrayList<>();
        for (int rowNo : order) {
            Map<String, Object> meta = grouped.meta.get(rowNo);
            if (meta != null) {
                orderedMetas.add(meta);
            }
        }
        PpDetailMetaCarry.fillList(orderedMetas);
        PpDetailProcessSub.clearOnNonPlanOutputRows(orderedMetas);
        List<Map<String, Object>> scopeMeta = new ArrayList<>();
        for (Map<String, Object> meta : orderedMetas) {
            if (!str(meta.get("PC")).isEmpty()) {
                scopeMeta.add(PpProjectLineCanon.exportMeta(meta, lineCanon));
            }
        }
        List<Map<String, Object>> metaOrder = new ArrayList<>();
        List<PpModuleInputFormulas.RowRef> placed = new ArrayList<>();
        List<Integer> sourceRows = new ArrayList<>();
        List<java.util.Set<Integer>> manuals = new ArrayList<>();
        int seq = 0;
        for (int rowNo : order) {
            Map<String, Object> meta = grouped.meta.get(rowNo);
            if (meta == null || str(meta.get("PC")).isEmpty()) {
                continue;
            }
            seq++;
            int excelRow = DATA_DETAIL + seq - 1;
            Map<String, Object> exportMeta = PpProjectLineCanon.exportMeta(meta, lineCanon);
            metaOrder.add(exportMeta);
            xml.clearRowColumns(excelRow, firstCol, lastCol);
            writeMeta(xml, excelRow, layout, exportMeta, true);
            Map<LocalDate, BigDecimal> qtyByDate = grouped.weeks.getOrDefault(rowNo, Map.of());
            Map<LocalDate, String> rowNotes = grouped.notesByDate.getOrDefault(rowNo, Map.of());
            PpDetailNotes.markWeekNotes(excelRow, dateToCol, rowNotes);
            int periodStartCol = layout.itemCol + 2;
            java.util.Set<Integer> manualCols = new java.util.HashSet<>();
            for (Map.Entry<LocalDate, BigDecimal> pe : qtyByDate.entrySet()) {
                Integer col = dateToCol.get(pe.getKey());
                if (col == null || col < periodStartCol || !weekCols.contains(col)) {
                    continue;
                }
                BigDecimal v = pe.getValue();
                if (v == null) {
                    continue;
                }
                String note = rowNotes.getOrDefault(pe.getKey(), "");
                boolean past = PpAchievementQuery.isHistoricalForVersion(pe.getKey(), version);
                if (past && v.signum() == 0 && note.isEmpty()) {
                    continue;
                }
                if (shouldWriteDetailWeekDb(exportMeta, scopeMeta, note, past, true)) {
                    manualCols.add(col);
                    xml.setNumberPreserve(excelRow, col, v);
                }
            }
            for (int col : weekCols) {
                if (manualCols.contains(col)) {
                    continue;
                }
                LocalDate wd = colToDate.get(col);
                boolean past = PpAchievementQuery.isHistoricalForVersion(wd, version);
                if (past) {
                    if (!manualCols.contains(col)) {
                        xml.clearDash(excelRow, col);
                    }
                    continue;
                }
                String f = PpDetailPeriodFormulas.defaultFormula(layout, excelRow, col, exportMeta);
                if (f != null) {
                    xml.setFormula(excelRow, col, f);
                } else if (!manualCols.contains(col)) {
                    xml.clearDash(excelRow, col);
                }
            }
            writeMonthYear(xml, excelRow, HEADER_DETAIL, version);
            placed.add(new PpModuleInputFormulas.RowRef(excelRow, exportMeta, manualCols, layout.processSubCol + 1));
            sourceRows.add(rowNo);
            manuals.add(manualCols);
        }
        for (int i = 0; i < placed.size(); i++) {
            PpModuleInputFormulas.RowRef self = placed.get(i);
            for (int col : weekCols) {
                if (manuals.get(i).contains(col)) {
                    continue;
                }
                if (PpAchievementQuery.isHistoricalForVersion(colToDate.get(col), version)) {
                    continue;
                }
                String f = PpModuleInputFormulas.formula(self, col, placed, weekCols);
                if (f != null) {
                    xml.setFormula(self.excelRow1, col, f);
                }
            }
        }
        for (int i = 0; i < placed.size(); i++) {
            PpModuleInputFormulas.RowRef self = placed.get(i);
            if (!"PI".equals(self.item) || !"MOD".equals(self.process)) {
                continue;
            }
            int srcRowNo = sourceRows.get(i);
            Map<LocalDate, BigDecimal> wq = grouped.weeks.getOrDefault(srcRowNo, Map.of());
            for (Map.Entry<LocalDate, BigDecimal> pe : wq.entrySet()) {
                Integer col = dateToCol.get(pe.getKey());
                if (col == null || !weekCols.contains(col) || xml.hasCell(self.excelRow1, col)) {
                    continue;
                }
                if (pe.getValue() != null) {
                    xml.setNumberPreserve(self.excelRow1, col, pe.getValue());
                }
            }
        }
        xml.dropDataVerticalMerges(DATA_DETAIL);
        mergeFrontSequential(xml, DATA_DETAIL, layout, metaOrder);
        PpExportProjectMerge.writeMetaFollowFormulasXml(xml, layout, DATA_DETAIL, metaOrder);
        int lastDataRow = seq > 0 ? DATA_DETAIL + seq - 1 : HEADER_DETAIL;
        xml.dropRowsAfter(lastDataRow);
        xml.unfold();
        zip.put(sheet.path, xml.toXml().getBytes(StandardCharsets.UTF_8));
    }

    /** 表头周列 → 日期，用于判断过去/未来。 */
    private static Map<Integer, LocalDate> detailColToDate(SheetXml xml, List<Integer> weekCols) {
        Map<Integer, LocalDate> out = new java.util.HashMap<>();
        if (xml == null || weekCols == null) {
            return out;
        }
        Map<Integer, String> head = xml.rowLabels(HEADER_DETAIL);
        Map<Integer, String> band = HEADER_DETAIL > 2 ? xml.rowLabels(1) : Map.of();
        for (int col : weekCols) {
            String text = firstNonBlank(head.get(col), band.get(col));
            LocalDate d = parseHeaderDate(text);
            if (d != null) {
                out.put(col, d);
            }
        }
        return out;
    }

    private static void patchYield(Map<String, byte[]> zip, SheetRef sheet, String[] shared, JdbcTemplate jdbc,
                                   String user, String version) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT RowNo, JoinColA, JoinColB, JoinColC, JoinColD, PC, ProductFamily, PM, ProjectName, "
                        + "ProjectCode, BatchQty, LineType, ProcessStage, ProcessSub, Item, PeriodColNo, YieldValue "
                        + "FROM dbo.PP_Yield WHERE UploadUser=? AND VersionNo=? ORDER BY RowNo, PeriodColNo",
                user, version);
        SheetXml xml = SheetXml.parse(new String(zip.get(sheet.path), StandardCharsets.UTF_8), shared);
        writeWeekHeadersFromVersion(xml, version);
        if (rows.isEmpty()) {
            zip.put(sheet.path, xml.toXml().getBytes(StandardCharsets.UTF_8));
            return;
        }
        PpSheetLayout layout = PpSheetLayout.forNameMap(xml.headerNames(HEADER_DETAIL), false);
        Grouped grouped = group(rows, false, version);
        Map<String, Map<String, Object>> lineCanon = PpProjectLineCanon.index(grouped.meta.values());
        List<Map<String, Object>> yieldRows = new ArrayList<>(lineCanon.values());
        yieldRows.sort(java.util.Comparator.comparing(PpProjectLineCanon::projectProcessKey));
        int seq = 0;
        for (Map<String, Object> canonRow : yieldRows) {
            seq++;
            int excelRow = DATA_DETAIL + seq - 1;
            Map<String, Object> exportMeta = PpProjectLineCanon.exportMeta(canonRow, lineCanon);
            writeMeta(xml, excelRow, layout, exportMeta, false);
            String projectKey = PpProjectLineCanon.projectProcessKey(canonRow);
            for (int col : PpProjectLineCanon.yieldPeriodCols(projectKey, grouped.meta, grouped.byCol)) {
                BigDecimal v = PpProjectLineCanon.firstYieldValue(projectKey, col, grouped.meta, grouped.byCol);
                if (v != null) {
                    xml.setNumberPreserve(excelRow, col, v);
                }
            }
        }
        xml.ensureYieldHeaderLayout();
        xml.dropRowsAfter(seq > 0 ? DATA_DETAIL + seq - 1 : HEADER_DETAIL);
        xml.unfold();
        zip.put(sheet.path, xml.toXml().getBytes(StandardCharsets.UTF_8));
    }

    private static void patchProject(Map<String, byte[]> zip, SheetRef sheet, String[] shared, JdbcTemplate jdbc,
                                     String user, String version, String projectType) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT RowNo, Item, PC, ProductFamily, PM, ProjectName, ProjectCode, BatchQty, LineType, "
                        + "ProcessStage, ProcessSub, PeriodColNo, PeriodKind, PeriodDate, QtyValue "
                        + "FROM dbo.PP_BetaRamp WHERE UploadUser=? AND VersionNo=? AND ProjectType=? "
                        + "ORDER BY RowNo, PeriodColNo", user, version, projectType);
        if (rows.isEmpty()) {
            return;
        }
        SheetXml xml = SheetXml.parse(new String(zip.get(sheet.path), StandardCharsets.UTF_8), shared);
        Map<String, Integer> headers = xml.headerNames(HEADER_BETA);
        PpSheetLayout layout = PpSheetLayout.forNameMap(headers, hasHeader(headers, "优先级", "PriorityLevel"));
        Grouped grouped = group(rows, false);
        List<Integer> weekCols = xml.weekColumns(HEADER_BETA, layout.itemCol + 1);
        for (Map.Entry<Integer, Map<String, Object>> e : grouped.meta.entrySet()) {
            int excelRow = DATA_BETA + e.getKey() - 1;
            writeMeta(xml, excelRow, layout, e.getValue(), false);
            Map<Integer, BigDecimal> qty = grouped.byCol.getOrDefault(e.getKey(), Map.of());
            for (int col : weekCols) {
                BigDecimal v = qty.get(col);
                if (v != null) {
                    xml.setNumberPreserve(excelRow, col, v);
                } else {
                    xml.clearDash(excelRow, col);
                }
            }
            for (Map.Entry<Integer, BigDecimal> pe : qty.entrySet()) {
                if (pe.getValue() != null && !weekCols.contains(pe.getKey())) {
                    xml.setNumberPreserve(excelRow, pe.getKey(), pe.getValue());
                }
            }
            writeMonthYear(xml, excelRow, HEADER_BETA);
        }
        mergeFrontSequential(xml, DATA_BETA, layout, ordered(grouped.meta));
        xml.prepareFilter(HEADER_BETA, layout.joinColStart + 1, layout.itemCol + 1);
        zip.put(sheet.path, xml.toXml().getBytes(StandardCharsets.UTF_8));
    }

    private static final int DIFF_TITLE_ROW = 1;
    private static final int DIFF_DATE_ROW = 2;
    private static final int DIFF_VER_ROW = 3;
    private static final int DIFF_DATA_ROW = PpPlanSheetRows.DATA_START_ROW_1;

    @SuppressWarnings("unchecked")
    private static void writeDiff(Map<String, byte[]> zip, SheetRef sheet, String[] shared, JdbcTemplate jdbc,
                                  String user, String version) {
        String prev = PpVersionCompare.resolve(jdbc, user, version, null);
        LocalDate from = PpWeekWindow.diffWeekWindowStart();
        LocalDate to = PpWeekWindow.diffWeekWindowEnd();
        Map<String, Object> diff = new PpProdDetailDiff(jdbc).compute(
                user, version, prev, null, PpProdDetailDiff.WeekColumns.ROW_WEEKS, from, to);
        List<Map<String, Object>> diffRows = diff.get("rows") instanceof List
                ? (List<Map<String, Object>>) diff.get("rows") : List.of();
        List<String> allKeys = diff.get("weekKeys") instanceof List
                ? (List<String>) diff.get("weekKeys") : List.of();
        List<String> allLabels = diff.get("weeks") instanceof List
                ? (List<String>) diff.get("weeks") : List.of();
        PpExportDiffWeekFilter.Filtered weeksFiltered = PpExportDiffWeekFilter.filter(
                allKeys, allLabels, diffRows);
        List<String> weekKeys = weeksFiltered.weekKeys;
        List<String> weekLabels = weeksFiltered.weekLabels;
        SheetXml xml = SheetXml.parse(new String(zip.get(sheet.path), StandardCharsets.UTF_8), shared);
        xml.clearFrom(1);
        xml.clearMerges();
        xml.showAllRows();
        xml.showGrid();
        xml.stripDrawings();
        String compare = diff.get("compareVersion") == null ? "" : String.valueOf(diff.get("compareVersion"));
        String title;
        if (compare.isEmpty() || "null".equals(compare)) {
            Object msg = diff.get("message");
            title = msg == null ? "库内暂无可对比的上一版投产明细" : String.valueOf(msg);
        } else if (diffRows.isEmpty()) {
            title = "已对比现版 " + version + " 与上一版 " + compare + "，周数量没有差异。";
        } else {
            title = "现版 " + version + " 对比上一版 " + compare + "，变动 " + diff.get("totalChanged")
                    + " 行，净增减 " + diff.get("totalNet") + "。差值 = 现版 − 上一版（只列出有变动的周）。";
        }
        title = title + "；周列范围 " + from + "～" + to;
        xml.setText(DIFF_TITLE_ROW, 1, title);
        int col = 1;
        for (PpProdDetailDiffMeta.Field field : PpProdDetailDiffMeta.FIELDS) {
            xml.setText(DIFF_DATE_ROW, col, field.label());
            xml.addMergeRect(col, DIFF_DATE_ROW, col, DIFF_VER_ROW);
            col++;
        }
        xml.setText(DIFF_DATE_ROW, col, "净增减");
        xml.addMergeRect(col, DIFF_DATE_ROW, col, DIFF_VER_ROW);
        col++;
        String prevTag = compare.isEmpty() || "null".equals(compare) ? "—" : compare;
        for (String label : weekLabels) {
            xml.setText(DIFF_DATE_ROW, col, label);
            xml.addMergeRect(col, DIFF_DATE_ROW, col + 2, DIFF_DATE_ROW);
            xml.setText(DIFF_VER_ROW, col, "上一版(" + prevTag + ")");
            xml.setText(DIFF_VER_ROW, col + 1, "现版(" + version + ")");
            xml.setText(DIFF_VER_ROW, col + 2, "差值(现−上)");
            col += 3;
        }
        int excelRow = DIFF_DATA_ROW;
        for (Map<String, Object> row : diffRows) {
            Map<String, Object> meta = row.get("meta") instanceof Map
                    ? (Map<String, Object>) row.get("meta") : Map.of();
            int c = 1;
            for (PpProdDetailDiffMeta.Field field : PpProdDetailDiffMeta.FIELDS) {
                xml.setText(excelRow, c++, str(meta.get(field.key())));
            }
            BigDecimal net = dec(row.get("netDiff"));
            if (net != null) {
                xml.setNumber(excelRow, c, net);
            }
            c++;
            Map<String, Map<String, BigDecimal>> weeks = row.get("weekCells") instanceof Map
                    ? (Map<String, Map<String, BigDecimal>>) row.get("weekCells") : Map.of();
            for (String key : weekKeys) {
                Map<String, BigDecimal> cell = weeks.get(key);
                setNumMaybe(xml, excelRow, c++, cell == null ? null : cell.get("prev"));
                setNumMaybe(xml, excelRow, c++, cell == null ? null : cell.get("cur"));
                setNumMaybe(xml, excelRow, c++, cell == null ? null : cell.get("diff"));
            }
            excelRow++;
        }
        if (diffRows.isEmpty()) {
            xml.setText(DIFF_DATA_ROW, 1, title);
        }
        zip.put(sheet.path, xml.toXml().getBytes(StandardCharsets.UTF_8));
    }

    private static void setNumMaybe(SheetXml xml, int row, int col, BigDecimal v) {
        if (v != null) {
            xml.setNumber(row, col, v);
        }
    }

    private static void writeMeta(SheetXml xml, int excelRow, PpSheetLayout layout, Map<String, Object> meta,
                                  boolean withPriority) {
        String[] joins = {str(meta.get("JoinColA")), str(meta.get("JoinColB")), str(meta.get("JoinColC")),
                str(meta.get("JoinColD"))};
        for (int c = layout.joinColStart; c <= layout.joinColEnd && c - layout.joinColStart < joins.length; c++) {
            putText(xml, excelRow, c + 1, joins[c - layout.joinColStart]);
        }
        putText(xml, excelRow, layout.pcCol + 1, str(meta.get("PC")));
        putText(xml, excelRow, layout.productFamilyCol + 1, str(meta.get("ProductFamily")));
        putText(xml, excelRow, layout.pmCol + 1, str(meta.get("PM")));
        putText(xml, excelRow, layout.projectNameCol + 1, str(meta.get("ProjectName")));
        putText(xml, excelRow, layout.projectCodeCol + 1, str(meta.get("ProjectCode")));
        putText(xml, excelRow, layout.batchQtyCol + 1, PpFactoryField.excelText(meta.get("BatchQty")));
        putText(xml, excelRow, layout.lineTypeCol + 1, str(meta.get("LineType")));
        putText(xml, excelRow, layout.processStageCol + 1, str(meta.get("ProcessStage")));
        putText(xml, excelRow, layout.processSubCol + 1, PpDetailProcessSub.forDisplay(meta));
        if (withPriority && layout.priorityCol >= 0) {
            putText(xml, excelRow, layout.priorityCol + 1, str(meta.get("PriorityLevel")));
        }
        putText(xml, excelRow, layout.itemCol + 1, str(meta.get("Item")));
    }

    private static void putText(SheetXml xml, int row, int col, String text) {
        if (text != null && !text.isEmpty()) {
            xml.setText(row, col, text);
        }
    }

    private static void putNumberOrText(SheetXml xml, int row, int col, Object value) {
        BigDecimal n = dec(value);
        if (n != null) {
            xml.setNumber(row, col, n);
        } else {
            putText(xml, row, col, str(value));
        }
    }

    /**
     * 月份列、年度合计写成 SUM 公式。
     * 当年 Total = 该年周列；次年 Total = Jan-27… 月列再汇总。
     */
    private static void writeMonthYear(SheetXml xml, int excelRow, int headerRow1) {
        writeMonthYear(xml, excelRow, headerRow1, null);
    }

    private static void writeMonthYear(SheetXml xml, int excelRow, int headerRow1, String versionNo) {
        Map<Integer, String> head = xml.rowLabels(headerRow1);
        Map<Integer, String> dateBand = headerRow1 > 2 ? xml.rowLabels(1) : Map.of();
        Map<Integer, String> top = headerRow1 > 1 ? xml.rowLabels(headerRow1 - 1) : Map.of();
        java.util.TreeSet<Integer> weekCols = new java.util.TreeSet<>();
        weekCols.addAll(head.keySet());
        weekCols.addAll(dateBand.keySet());
        List<HeadWeek> weeks = new ArrayList<>();
        for (int col : weekCols) {
            LocalDate date = parseHeaderDate(firstNonBlank(head.get(col), dateBand.get(col)));
            if (date == null || !isWeekAnchorDay(date)) {
                continue;
            }
            String above = top.get(col);
            boolean grouped = xmlWeekGrouped(headerRow1, above, dateBand.get(col), date);
            if (headerRow1 > 1 && !grouped && date.getDayOfMonth() == 1) {
                continue;
            }
            weeks.add(new HeadWeek(col, date, bareMonthNumber(above)));
        }
        List<int[]> yearTotals = new ArrayList<>();
        java.util.Set<Integer> yearTotalCols = new java.util.LinkedHashSet<>();
        java.util.Map<Integer, List<Integer>> monthColsByYear = new java.util.LinkedHashMap<>();
        collectXmlYearTotals(head, yearTotals, yearTotalCols);
        collectXmlYearTotals(dateBand, yearTotals, yearTotalCols);
        int lastWeekCol = -1;
        for (HeadWeek w : weeks) {
            lastWeekCol = Math.max(lastWeekCol, w.col);
        }
        int rollupCap1 = -1;
        if (lastWeekCol >= 0 && versionNo != null && !versionNo.isBlank()) {
            rollupCap1 = xmlYearTotalCol1(xml, headerRow1, lastWeekCol);
        }
        for (Map.Entry<Integer, String> e : head.entrySet()) {
            int col = e.getKey();
            if (rollupCap1 > 0 && col > rollupCap1) {
                continue;
            }
            String label = e.getValue() == null ? "" : e.getValue();
            if (lastWeekCol >= 0 && col > lastWeekCol && versionNo != null && !versionNo.isBlank()) {
                continue;
            }
            if (label.toLowerCase(Locale.ROOT).contains("total")) {
                continue;
            }
            String above = top.get(col);
            boolean grouped = xmlWeekGrouped(headerRow1, above, dateBand.get(col),
                    parseHeaderDate(firstNonBlank(label, dateBand.get(col))));
            LocalDate date = parseHeaderDate(label);
            if (date == null) {
                date = parseHeaderDate(dateBand.get(col));
            }
            int[] en = yearMonthOf(label);
            if (en != null && (date == null || !grouped)) {
                setSum(xml, excelRow, col, weekCols(weeks, en[0], en[1], null));
                monthColsByYear.computeIfAbsent(en[0], k -> new ArrayList<>()).add(col);
                continue;
            }
            Integer bare = bareMonthNumber(label);
            if (bare != null && date == null) {
                setSum(xml, excelRow, col, weekCols(weeks, null, null, bare));
            }
        }
        Integer planYear = null;
        for (int[] yt : yearTotals) {
            if (planYear == null || yt[1] < planYear) {
                planYear = yt[1];
            }
        }
        for (int[] yt : yearTotals) {
            int col = yt[0];
            int year = yt[1];
            List<Integer> sumCols;
            if (planYear != null && year > planYear) {
                sumCols = new ArrayList<>(monthColsByYear.getOrDefault(year, List.of()));
            } else {
                sumCols = weekCols(weeks, year, null, null);
            }
            setSum(xml, excelRow, col, sumCols);
        }
        if (HEADER_DETAIL == headerRow1 && versionNo != null && !versionNo.isBlank()) {
            writeXmlNextYearMonthSums(xml, excelRow, headerRow1, weeks, versionNo);
        }
    }

    /** 次年月汇总 JAN-yy：只加 baseYear+1 对应周列（与 {@link PpExportSheetStyles#writeNextYearMonthSums} 一致）。 */
    private static void writeXmlNextYearMonthSums(SheetXml xml, int excelRow, int headerRow1,
                                                    List<HeadWeek> weeks, String versionNo) {
        int baseYear = PpVersionPeriodLayout.fromVersion(versionNo).baseYear;
        int nextYear = baseYear + 1;
        Map<Integer, String> head = xml.rowLabels(headerRow1);
        int lastWeek = -1;
        for (HeadWeek w : weeks) {
            lastWeek = Math.max(lastWeek, w.col);
        }
        if (lastWeek < 0) {
            return;
        }
        List<Integer> monthCols = new ArrayList<>();
        for (Map.Entry<Integer, String> e : head.entrySet()) {
            int col = e.getKey();
            if (col <= lastWeek) {
                continue;
            }
            String label = e.getValue() == null ? "" : e.getValue().trim();
            Integer month = resolveRollupMonth(label);
            if (month == null || month <= 0) {
                if (!monthCols.isEmpty() && label.toLowerCase(Locale.ROOT).contains("total")) {
                    setSum(xml, excelRow, col, monthCols);
                }
                break;
            }
            int bandYear = PpFixedPeriodLayout.yearFromBandLabel(label);
            if (bandYear > 0 && bandYear != nextYear) {
                continue;
            }
            List<Integer> cols = weekCols(weeks, nextYear, month, null);
            setSum(xml, excelRow, col, cols);
            monthCols.add(col);
        }
    }

    private static void setSum(SheetXml xml, int excelRow, int col, List<Integer> cols) {
        if (cols == null || cols.isEmpty()) {
            return;
        }
        List<Integer> sumCols = new ArrayList<>(cols);
        sumCols.removeIf(c -> c == col);
        String formula = sumColsFormula(excelRow, sumCols);
        if (formula != null) {
            xml.setFormula(excelRow, col, formula);
        }
    }

    private static boolean isWeekAnchorDay(LocalDate date) {
        if (date == null) {
            return false;
        }
        int dom = date.getDayOfMonth();
        return dom == 1 || dom == 8 || dom == 15 || dom == 22;
    }

    private static boolean xmlWeekGrouped(int headerRow1, String helperAbove, String dateBandText,
                                          LocalDate anchor) {
        if (headerRow1 == 1) {
            return true;
        }
        if (helperAbove != null && !helperAbove.isEmpty()) {
            return true;
        }
        return headerRow1 > 2 && dateBandText != null && !dateBandText.isEmpty() && anchor != null;
    }

    private static void collectXmlYearTotals(Map<Integer, String> labels, List<int[]> yearTotals,
                                             java.util.Set<Integer> cols) {
        for (Map.Entry<Integer, String> e : labels.entrySet()) {
            String label = e.getValue();
            if (!label.toLowerCase(Locale.ROOT).contains("total")) {
                continue;
            }
            Integer year = yearOf(label);
            if (year != null && cols.add(e.getKey())) {
                yearTotals.add(new int[] { e.getKey(), year });
            }
        }
    }

    private static String firstNonBlank(String a, String b) {
        if (a != null && !a.isEmpty() && !"0".equals(a.trim())) {
            return a;
        }
        return b == null ? "" : b;
    }

    private static List<Integer> weekCols(List<HeadWeek> weeks, Integer year, Integer month, Integer row1Month) {
        List<Integer> cols = new ArrayList<>();
        for (HeadWeek w : weeks) {
            if (year != null && w.date.getYear() != year) {
                continue;
            }
            if (month != null && w.date.getMonthValue() != month) {
                continue;
            }
            if (row1Month != null && (w.row1Month == null || w.row1Month != row1Month)) {
                continue;
            }
            cols.add(w.col);
        }
        cols.sort(Integer::compareTo);
        return cols;
    }

    /** Jan-27 → 2027-01。 */
    private static int[] yearMonthOf(String label) {
        Matcher en = EN_MONTH.matcher(label == null ? "" : label.trim());
        if (!en.matches()) {
            return null;
        }
        String mon = en.group(1).toLowerCase(Locale.ROOT);
        int month = 0;
        for (int i = 0; i < EN_MONTHS.length; i++) {
            if (EN_MONTHS[i].equals(mon)) {
                month = i + 1;
                break;
            }
        }
        if (month == 0) {
            return null;
        }
        int year = Integer.parseInt(en.group(2));
        if (year < 100) {
            year += 2000;
        }
        return new int[] { year, month };
    }

    private static LocalDate parseHeaderDate(String text) {
        Matcher d = DATE_TEXT.matcher(normalizeDateText(text));
        if (!d.matches()) {
            return null;
        }
        try {
            return LocalDate.of(Integer.parseInt(d.group(1)), Integer.parseInt(d.group(2)),
                    Integer.parseInt(d.group(3)));
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static String normalizeDateText(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.trim().replace("//", "/");
    }

    private static Integer bareMonthNumber(String text) {
        if (text == null) {
            return null;
        }
        Matcher m = BARE_MONTH.matcher(text.trim());
        if (!m.matches()) {
            return null;
        }
        return Integer.parseInt(m.group(1));
    }

    /** JAN-27 或 1～12，解析失败返回 null（避免 autounbox NPE）。 */
    private static Integer resolveRollupMonth(String label) {
        if (label == null || label.isEmpty()) {
            return null;
        }
        int[] en = yearMonthOf(label);
        if (en != null) {
            return en[1];
        }
        int band = PpFixedPeriodLayout.monthIndexFromBandLabel(label);
        if (band > 0) {
            return band;
        }
        return bareMonthNumber(label);
    }

    private static final class HeadWeek {
        final int col;
        final LocalDate date;
        final Integer row1Month;

        HeadWeek(int col, LocalDate date, Integer row1Month) {
            this.col = col;
            this.date = date;
            this.row1Month = row1Month;
        }
    }

    private static String sumColsFormula(int excelRow, List<Integer> cols1) {
        if (cols1 == null || cols1.isEmpty()) {
            return null;
        }
        // 一律连续段 SUM(K4:N4)：空串当 0（避免 A+B→#VALUE!），公式短，断档才逗号拼接
        return rangeSumFormula(excelRow, new java.util.TreeSet<>(cols1));
    }

    /** 连续周列：SUM(O4:BJ4)；断档用逗号。 */
    private static String rangeSumFormula(int excelRow, java.util.TreeSet<Integer> cols1) {
        StringBuilder sb = new StringBuilder("SUM(");
        Integer start = null;
        Integer prev = null;
        boolean first = true;
        for (int col : cols1) {
            if (start == null) {
                start = col;
                prev = col;
                continue;
            }
            if (col == prev + 1) {
                prev = col;
                continue;
            }
            first = appendRange(sb, excelRow, start, prev, first);
            start = col;
            prev = col;
        }
        appendRange(sb, excelRow, start, prev, first);
        sb.append(')');
        return sb.toString();
    }

    private static boolean appendRange(StringBuilder sb, int excelRow, int start, int end, boolean first) {
        if (!first) {
            sb.append(',');
        }
        String a = PpExportTemplateTrim.columnName(start) + excelRow;
        if (start == end) {
            sb.append(a);
        } else {
            sb.append(a).append(':').append(PpExportTemplateTrim.columnName(end)).append(excelRow);
        }
        return false;
    }

    /** PC～优先级（不含 Item）：同制程块内竖向合并。每行保留原值，筛选时整块行都会出来。 */
    private static void mergeFront(SheetXml xml, int dataStart, PpSheetLayout layout,
                                   List<Map<String, Object>> metas) {
        int i = 0;
        while (i < metas.size()) {
            String key = groupKey(metas.get(i));
            int j = i + 1;
            while (j < metas.size() && key.equals(groupKey(metas.get(j)))) {
                j++;
            }
            if (j - i > 1) {
                int r0 = dataStart + intVal(metas.get(i).get("RowNo")) - 1;
                int r1 = dataStart + intVal(metas.get(j - 1).get("RowNo")) - 1;
                if (r1 > r0) {
                    for (int c = layout.metaMergeColStart0(); c <= layout.metaMergeColEnd0(); c++) {
                        if (uniform(metas, i, j, c, layout)) {
                            xml.addMerge(c + 1, r0, r1);
                        }
                    }
                }
            }
            i = j;
        }
    }

    /** 明细已按 PC 重排为连续行时使用。厂区、优先级按三行一组。 */
    private static void mergeFrontSequential(SheetXml xml, int dataStart, PpSheetLayout layout,
                                             List<Map<String, Object>> metas) {
        PpDetailMerges.merge(layout, metas, dataStart, (col0, r0, r1) -> xml.addMerge(col0 + 1, r0, r1));
    }

    private static int detailLastCol(PpSheetLayout layout, List<Integer> weekCols, Map<String, Integer> headers,
                                     SheetXml xml, String version) {
        int maxWeek = layout.itemCol + 1;
        for (int c : weekCols) {
            maxWeek = Math.max(maxWeek, c);
        }
        if (version == null || version.isBlank()) {
            int max = maxWeek;
            if (headers != null) {
                for (int col0 : headers.values()) {
                    max = Math.max(max, col0 + 1);
                }
            }
            return max;
        }
        int yearTotal = xmlYearTotalCol1(xml, HEADER_DETAIL, maxWeek);
        if (yearTotal > maxWeek) {
            return yearTotal;
        }
        return maxWeek + 14;
    }

    /** 最后一个计划周列右侧的「Total」表头列（1-based），不含模版尾部字段列。 */
    private static int xmlYearTotalCol1(SheetXml xml, int headerRow1, int lastWeekCol1) {
        Map<Integer, String> head = xml.rowLabels(headerRow1);
        int found = -1;
        for (Map.Entry<Integer, String> e : head.entrySet()) {
            if (e.getKey() <= lastWeekCol1) {
                continue;
            }
            String label = e.getValue() == null ? "" : e.getValue().trim();
            if (label.isEmpty()) {
                continue;
            }
            if (label.toLowerCase(Locale.ROOT).contains("total")) {
                found = e.getKey();
                break;
            }
        }
        return found;
    }

    private static String groupKey(Map<String, Object> meta) {
        return str(meta.get("PC")) + '\u0001' + str(meta.get("ProductFamily")) + '\u0001' + str(meta.get("PM"))
                + '\u0001' + str(meta.get("ProjectName")) + '\u0001' + str(meta.get("ProjectCode")) + '\u0001'
                + str(meta.get("LineType")) + '\u0001' + str(meta.get("ProcessStage"));
    }

    private static boolean uniform(List<Map<String, Object>> rows, int from, int to, int col0, PpSheetLayout layout) {
        String first = null;
        for (int i = from; i < to; i++) {
            String v = valueAt(rows.get(i), col0, layout);
            if (first == null) {
                first = v;
            } else if (!first.equals(v)) {
                return false;
            }
        }
        return first != null && !first.isEmpty();
    }

    private static String valueAt(Map<String, Object> meta, int col0, PpSheetLayout layout) {
        if (col0 == layout.pcCol) {
            return str(meta.get("PC"));
        }
        if (col0 == layout.productFamilyCol) {
            return str(meta.get("ProductFamily"));
        }
        if (col0 == layout.pmCol) {
            return str(meta.get("PM"));
        }
        if (col0 == layout.projectNameCol) {
            return str(meta.get("ProjectName"));
        }
        if (col0 == layout.projectCodeCol) {
            return str(meta.get("ProjectCode"));
        }
        if (col0 == layout.batchQtyCol) {
            return str(meta.get("BatchQty"));
        }
        if (col0 == layout.lineTypeCol) {
            return str(meta.get("LineType"));
        }
        if (col0 == layout.processStageCol) {
            return str(meta.get("ProcessStage"));
        }
        if (col0 == layout.processSubCol) {
            return PpDetailProcessSub.forDisplay(meta);
        }
        if (layout.priorityCol >= 0 && col0 == layout.priorityCol) {
            return str(meta.get("PriorityLevel"));
        }
        return "";
    }

    private static Grouped group(List<Map<String, Object>> rows, boolean detailQty) {
        return group(rows, detailQty, null);
    }

    private static Grouped group(List<Map<String, Object>> rows, boolean detailQty, String versionNo) {
        Grouped g = new Grouped();
        PpVersionPeriodLayout.Context layout = versionNo != null
                ? PpVersionPeriodLayout.fromVersion(versionNo) : null;
        for (Map<String, Object> r : rows) {
            int rowNo = intVal(r.get("RowNo"));
            g.meta.putIfAbsent(rowNo, r);
            int colNo = intVal(r.get("PeriodColNo"));
            LocalDate weekDate = null;
            if ("WEEK".equalsIgnoreCase(str(r.get("PeriodKind")))) {
                weekDate = toDate(r.get("PeriodDate"));
                if (weekDate == null) {
                    weekDate = PpPeriodHeader.parseWeekLabel(str(r.get("PeriodLabel")));
                }
                if (layout != null && weekDate != null) {
                    int canon = detailQty
                            ? layout.resolveWeekColNo(weekDate)
                            : layout.resolveWeekColNoYield(weekDate);
                    if (canon > 0) {
                        colNo = canon;
                    }
                }
            }
            if (detailQty) {
                String note = str(r.get("NoteText"));
                if (!note.isEmpty()) {
                    LocalDate noteDate = weekDate != null ? weekDate : toDate(r.get("PeriodDate"));
                    if (noteDate == null) {
                        noteDate = PpPeriodHeader.parseWeekLabel(str(r.get("PeriodLabel")));
                    }
                    g.notesByRowCol.computeIfAbsent(rowNo, k -> new LinkedHashMap<>()).put(colNo, note);
                    if (noteDate != null) {
                        g.notesByDate.computeIfAbsent(rowNo, k -> new LinkedHashMap<>()).put(noteDate, note);
                    }
                }
            }
            BigDecimal qty = dec(detailQty ? r.get("QtyValue") : firstNonNull(r.get("QtyValue"), r.get("YieldValue")));
            if (qty == null) {
                continue;
            }
            g.byCol.computeIfAbsent(rowNo, k -> new LinkedHashMap<>()).put(colNo, qty);
            if (weekDate != null) {
                g.weeks.computeIfAbsent(rowNo, k -> new LinkedHashMap<>()).put(weekDate, qty);
            }
        }
        return g;
    }

    private static boolean shouldWriteDetailWeekDb(Map<String, Object> meta, Collection<Map<String, Object>> scopeRows,
                                                   String note, boolean past, boolean hasStoredQty) {
        if (past) {
            return true;
        }
        return PpDetailExportFormulas.writeDbWeekQty(meta, scopeRows, note, hasStoredQty);
    }

    private static List<Map<String, Object>> ordered(Map<Integer, Map<String, Object>> meta) {
        List<Map<String, Object>> list = new ArrayList<>();
        int max = 0;
        for (int n : meta.keySet()) {
            max = Math.max(max, n);
        }
        for (int i = 1; i <= max; i++) {
            Map<String, Object> row = meta.get(i);
            if (row != null) {
                list.add(row);
            }
        }
        return list;
    }

    /** Plan Output、模块 Plan Input 由公式生成，库里的数不写回单元格。 */
    private static boolean isGeneratedFormulaRow(Map<String, Object> meta) {
        if (meta == null) {
            return false;
        }
        String item = PpModuleInputFormulas.itemKind(meta.get("Item"));
        if ("PO".equals(item)) {
            return true;
        }
        return "PI".equals(item) && "MOD".equals(PpModuleInputFormulas.processKind(meta.get("ProcessStage")));
    }

    private static boolean isProjectSheet(Map<String, byte[]> zip, SheetRef sheet, String[] shared) {
        if (sheet.path == null || zip.get(sheet.path) == null) {
            return false;
        }
        SheetXml xml = SheetXml.parse(new String(zip.get(sheet.path), StandardCharsets.UTF_8), shared);
        String item = xml.headerNames(HEADER_BETA).keySet().stream().filter(k -> "Item".equalsIgnoreCase(k)).findFirst()
                .orElse("");
        if (item.isEmpty()) {
            return false;
        }
        Integer col = xml.headerNames(HEADER_BETA).get(item);
        return col != null && col >= 10 && col <= 16;
    }

    private static boolean isBetaRampSheet(String name) {
        if (name == null) {
            return false;
        }
        String s = name.toLowerCase(java.util.Locale.ROOT);
        return s.contains("beta") && s.contains("ramp");
    }

    private static boolean excluded(String name) {
        String n = name == null ? "" : name.trim();
        return n.contains("良率") || n.contains("投产明细") || n.contains("总结") || n.contains("投产汇总")
                || n.contains("参考代码") || n.toLowerCase().startsWith("sheet")
                || n.toLowerCase().contains("moduleoutput") || n.contains("变动") || n.contains("较上一版");
    }

    private static String cleanProjectType(String sheetName) {
        String n = sheetName == null ? "" : sheetName.trim().replace("项目", "").replaceAll("\\s+", "");
        return n.isEmpty() ? sheetName : n;
    }

    private static BigDecimal sumMonth(Map<LocalDate, BigDecimal> weeks, int month) {
        BigDecimal sum = BigDecimal.ZERO;
        boolean any = false;
        for (Map.Entry<LocalDate, BigDecimal> e : weeks.entrySet()) {
            if (e.getKey().getMonthValue() == month && e.getValue() != null) {
                sum = sum.add(e.getValue());
                any = true;
            }
        }
        return any ? sum : null;
    }

    private static boolean hasHeader(Map<String, Integer> headers, String... names) {
        if (headers == null || names == null) {
            return false;
        }
        for (String key : headers.keySet()) {
            String t = key == null ? "" : key.trim();
            for (String name : names) {
                if (t.equalsIgnoreCase(name)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static BigDecimal sumMonthRange(Map<LocalDate, BigDecimal> weeks, int fromMonth, int toMonth) {
        BigDecimal sum = BigDecimal.ZERO;
        boolean any = false;
        for (int m = fromMonth; m <= toMonth; m++) {
            BigDecimal part = sumMonth(weeks, m);
            if (part != null) {
                sum = sum.add(part);
                any = true;
            }
        }
        return any ? sum : null;
    }

    private static BigDecimal sumYear(Map<LocalDate, BigDecimal> weeks, int year) {
        BigDecimal sum = BigDecimal.ZERO;
        boolean any = false;
        for (Map.Entry<LocalDate, BigDecimal> e : weeks.entrySet()) {
            if (e.getKey().getYear() == year && e.getValue() != null) {
                sum = sum.add(e.getValue());
                any = true;
            }
        }
        return any ? sum : null;
    }

    private static Integer yearOf(String label) {
        String t = label.toLowerCase();
        if (t.contains("2026") || t.contains("y26")) {
            return 2026;
        }
        if (t.contains("2027") || t.contains("y27")) {
            return 2027;
        }
        Matcher m = Pattern.compile("(20\\d{2})").matcher(label);
        return m.find() ? Integer.parseInt(m.group(1)) : null;
    }

    private static Object firstNonNull(Object a, Object b) {
        return a != null ? a : b;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static int intVal(Object o) {
        if (o instanceof Number) {
            return ((Number) o).intValue();
        }
        try {
            return o == null ? 0 : Integer.parseInt(String.valueOf(o).trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static BigDecimal dec(Object o) {
        if (o == null) {
            return null;
        }
        if (o instanceof BigDecimal) {
            return (BigDecimal) o;
        }
        if (o instanceof Number) {
            return BigDecimal.valueOf(((Number) o).doubleValue());
        }
        try {
            String t = String.valueOf(o).trim();
            return t.isEmpty() ? null : new BigDecimal(t);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static LocalDate toDate(Object o) {
        if (o instanceof java.sql.Date) {
            return ((java.sql.Date) o).toLocalDate();
        }
        if (o instanceof java.util.Date) {
            return ((java.util.Date) o).toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
        }
        return null;
    }

    static final class SheetXml {
        private String before;
        private String after;
        private final TreeMap<Integer, RowEdit> rows;
        private final String[] shared;
        private final Map<Integer, String> columnStyles = new LinkedHashMap<>();
        private String forceStyle = "";
        private String exportTextAttr = "";
        private String exportNumAttr = "";

        private SheetXml(String before, String after, TreeMap<Integer, RowEdit> rows, String[] shared) {
            this.before = before;
            this.after = after;
            this.rows = rows;
            this.shared = shared == null ? new String[0] : shared;
        }

        static SheetXml parse(String xml, String[] shared) {
            int dataAt = xml.indexOf("<sheetData");
            if (dataAt < 0) {
                return new SheetXml(xml, "", new TreeMap<>(), shared);
            }
            int tagEnd = xml.indexOf('>', dataAt);
            int close = xml.indexOf("</sheetData>", tagEnd);
            String inner;
            String after;
            if (close >= 0) {
                inner = xml.substring(tagEnd + 1, close);
                after = xml.substring(close);
            } else {
                inner = "";
                after = xml.substring(tagEnd + 1);
            }
            TreeMap<Integer, RowEdit> rows = new TreeMap<>();
            int i = 0;
            while (i < inner.length()) {
                int at = inner.indexOf("<row", i);
                if (at < 0) {
                    break;
                }
                int rowTagEnd = inner.indexOf('>', at);
                if (rowTagEnd < 0) {
                    break;
                }
                int end;
                String open;
                if (inner.charAt(rowTagEnd - 1) == '/') {
                    open = inner.substring(at, rowTagEnd - 1) + ">";
                    end = rowTagEnd + 1;
                } else {
                    int rowClose = inner.indexOf("</row>", rowTagEnd);
                    if (rowClose < 0) {
                        break;
                    }
                    open = inner.substring(at, rowTagEnd + 1);
                    end = rowClose + "</row>".length();
                }
                int rowNo = attrInt(open, "r");
                if (rowNo > 0) {
                    RowEdit edit = new RowEdit(open);
                    if (inner.charAt(rowTagEnd - 1) != '/') {
                        edit.readCells(inner.substring(rowTagEnd + 1, end - "</row>".length()));
                    }
                    rows.put(rowNo, edit);
                }
                i = end;
            }
            return new SheetXml(xml.substring(0, tagEnd + 1), after, rows, shared);
        }

        Map<String, Integer> headerNames(int headerRow1) {
            Map<String, Integer> map = new LinkedHashMap<>();
            RowEdit row = rows.get(headerRow1);
            if (row == null) {
                return map;
            }
            for (Map.Entry<Integer, String> e : row.cells.entrySet()) {
                String text = cellText(e.getValue());
                if (!text.isEmpty()) {
                    map.putIfAbsent(text, e.getKey() - 1);
                }
            }
            return map;
        }

        Map<Integer, String> rowLabels(int row1) {
            Map<Integer, String> map = new LinkedHashMap<>();
            RowEdit row = rows.get(row1);
            if (row == null) {
                return map;
            }
            for (Map.Entry<Integer, String> e : row.cells.entrySet()) {
                String text = normalizeDateText(cellText(e.getValue()));
                if (!text.isEmpty()) {
                    map.put(e.getKey(), text);
                }
            }
            return map;
        }

        List<Integer> weekColumns(int headerRow1, int fromCol1) {
            java.util.TreeSet<Integer> cols = new java.util.TreeSet<>();
            RowEdit row = rows.get(headerRow1);
            RowEdit band = headerRow1 > 2 ? rows.get(1) : null;
            RowEdit helper = headerRow1 > 1 ? rows.get(headerRow1 - 1) : null;
            if (row != null) {
                addWeekColumnIndexes(cols, row, helper, band, headerRow1, fromCol1);
            }
            if (band != null) {
                addWeekColumnIndexes(cols, band, helper, band, headerRow1, fromCol1);
            }
            return new ArrayList<>(cols);
        }

        private void addWeekColumnIndexes(java.util.TreeSet<Integer> cols, RowEdit dateRow, RowEdit helper,
                                          RowEdit dateBand, int headerRow1, int fromCol1) {
            for (Map.Entry<Integer, String> e : dateRow.cells.entrySet()) {
                if (e.getKey() < fromCol1) {
                    continue;
                }
                String text = normalizeDateText(cellText(e.getValue()));
                Matcher date = DATE_TEXT.matcher(text);
                if (!date.matches()) {
                    continue;
                }
                LocalDate parsed = parseHeaderDate(text);
                if (parsed == null || !isWeekAnchorDay(parsed)) {
                    continue;
                }
                String above = helper == null ? null : helper.cells.get(e.getKey());
                String bandText = dateBand == null ? null : dateBand.cells.get(e.getKey());
                boolean grouped = xmlWeekGrouped(headerRow1,
                        above == null ? null : normalizeDateText(cellText(above)),
                        bandText == null ? null : normalizeDateText(cellText(bandText)),
                        parsed);
                int day = Integer.parseInt(date.group(3));
                if (headerRow1 > 1 && !grouped && day == 1) {
                    continue;
                }
                cols.add(e.getKey());
            }
        }

        void bindExportStyles(int textXf, int numXf) {
            exportTextAttr = " s=\"" + textXf + "\"";
            exportNumAttr = " s=\"" + numXf + "\"";
        }

        void clearRowColumns(int row1, int fromCol1, int toCol1) {
            RowEdit row = rows.get(row1);
            if (row == null) {
                return;
            }
            row.cells.keySet().removeIf(c -> c >= fromCol1 && c <= toCol1);
        }

        void setNumber(int row1, int col1, BigDecimal value) {
            if (value == null) {
                return;
            }
            RowEdit row = ensure(row1);
            String style = exportNumAttr.isEmpty() ? pickStyle(row.cells.get(col1), col1, false) : exportNumAttr;
            String ref = PpExportTemplateTrim.columnName(col1) + row1;
            row.cells.put(col1, "<c r=\"" + ref + "\"" + style + "><v>"
                    + value.stripTrailingZeros().toPlainString() + "</v></c>");
        }

        void setFormula(int row1, int col1, String formula) {
            if (formula == null || formula.isEmpty()) {
                return;
            }
            String stored = stripFormulaEquals(formula);
            RowEdit row = ensure(row1);
            String style = exportNumAttr.isEmpty() ? pickStyle(row.cells.get(col1), col1, false) : exportNumAttr;
            String ref = PpExportTemplateTrim.columnName(col1) + row1;
            row.cells.put(col1, "<c r=\"" + ref + "\"" + style + "><f>" + xmlEscape(stored) + "</f></c>");
        }

        void setText(int row1, int col1, String text) {
            if (text == null || text.isEmpty()) {
                return;
            }
            RowEdit row = ensure(row1);
            String style = exportTextAttr.isEmpty() ? pickStyle(row.cells.get(col1), col1, true) : exportTextAttr;
            String ref = PpExportTemplateTrim.columnName(col1) + row1;
            row.cells.put(col1, "<c r=\"" + ref + "\" t=\"inlineStr\"" + style + "><is><t>"
                    + xmlEscape(text) + "</t></is></c>");
        }

        boolean hasCell(int row1, int col1) {
            RowEdit row = rows.get(row1);
            return row != null && row.cells.containsKey(col1);
        }

        BigDecimal numberAt(int row1, int col1) {
            RowEdit row = rows.get(row1);
            if (row == null) {
                return null;
            }
            String cell = row.cells.get(col1);
            if (cell == null) {
                return null;
            }
            String raw;
            if (cell.contains("t=\"inlineStr\"") || cell.contains("<is>") || cell.contains("t=\"s\"")) {
                raw = cellText(cell);
            } else {
                raw = valueOf(cell);
            }
            if (raw == null) {
                return null;
            }
            raw = raw.trim().replace(",", "");
            if (raw.isEmpty() || "-".equals(raw)) {
                return null;
            }
            try {
                return new BigDecimal(raw);
            } catch (NumberFormatException ex) {
                return null;
            }
        }

        void setTextPreserve(int row1, int col1, String text) {
            if (text == null || text.isEmpty()) {
                return;
            }
            RowEdit row = rows.get(row1);
            String cell = row == null ? null : row.cells.get(col1);
            if (cell != null && (cell.contains("<is>") || cell.contains("t=\"s\""))) {
                if (cell.contains("<is>")) {
                    row.cells.put(col1, cell.replaceFirst("<t[^>]*>[^<]*</t>",
                            "<t>" + xmlEscape(text) + "</t>"));
                } else {
                    setText(row1, col1, text);
                }
                return;
            }
            setText(row1, col1, text);
        }

        void setNumberPreserve(int row1, int col1, BigDecimal value) {
            if (value == null) {
                return;
            }
            String plain = value.stripTrailingZeros().toPlainString();
            RowEdit row = rows.get(row1);
            String cell = row == null ? null : row.cells.get(col1);
            if (cell != null && cell.contains("<v>") && !cell.contains("<f>")) {
                row.cells.put(col1, cell.replaceFirst("<v>[^<]*</v>", "<v>" + plain + "</v>"));
                return;
            }
            if (cell != null && cell.contains("<f>")) {
                String style = styleOf(cell);
                String ref = PpExportTemplateTrim.columnName(col1) + row1;
                row.cells.put(col1, "<c r=\"" + ref + "\"" + style + "><v>" + plain + "</v></c>");
                return;
            }
            setNumber(row1, col1, value);
        }

        void clearDash(int row1, int col1) {
            RowEdit row = rows.get(row1);
            if (row == null) {
                return;
            }
            String cell = row.cells.get(col1);
            if (cell != null && cell.contains("<v>-</v>")) {
                row.cells.remove(col1);
            }
        }

        void addMerge(int col1, int rowStart1, int rowEnd1) {
            if (rowEnd1 <= rowStart1) {
                return;
            }
            String a = PpExportTemplateTrim.columnName(col1);
            String ref = a + rowStart1 + ":" + a + rowEnd1;
            Matcher old = Pattern.compile("<mergeCell ref=\"" + a + "(\\d+):" + a + "(\\d+)\"/>").matcher(after);
            StringBuilder kept = new StringBuilder();
            while (old.find()) {
                int r1 = Integer.parseInt(old.group(1));
                int r2 = Integer.parseInt(old.group(2));
                if (r1 <= rowEnd1 && r2 >= rowStart1) {
                    old.appendReplacement(kept, "");
                } else {
                    old.appendReplacement(kept, Matcher.quoteReplacement(old.group(0)));
                }
            }
            old.appendTail(kept);
            after = kept.toString();
            String tag = "<mergeCell ref=\"" + ref + "\"/>";
            int close = after.indexOf("</mergeCells>");
            if (close >= 0) {
                after = after.substring(0, close) + tag + after.substring(close);
            } else {
                String block = "<mergeCells count=\"1\">" + tag + "</mergeCells>";
                int insAt = mergeCellsInsertPos();
                if (insAt >= 0) {
                    after = after.substring(0, insAt) + block + after.substring(insAt);
                } else {
                    int sheetClose = after.lastIndexOf("</worksheet>");
                    after = sheetClose >= 0
                            ? after.substring(0, sheetClose) + block + after.substring(sheetClose)
                            : after + block;
                }
            }
            Matcher count = Pattern.compile("(<mergeCells[^>]*count=\")\\d+(\")").matcher(after);
            int n = countTags(after, "<mergeCell ");
            if (count.find()) {
                after = count.replaceFirst("$1" + n + "$2");
            }
        }

        /**
         * mergeCells 在 OOXML 里必须位于 autoFilter 之后、phoneticPr/pageMargins/drawing 之前。
         * 放在 </worksheet> 前会让 Excel 报「XML 错误 sheetN.xml」并丢弃整张表。
         */
        private int mergeCellsInsertPos() {
            return indexOfFirstTag(after, "phoneticPr", "conditionalFormatting", "dataValidations",
                    "hyperlinks", "printOptions", "pageMargins", "pageSetup", "headerFooter",
                    "rowBreaks", "colBreaks", "customProperties", "cellWatches", "ignoredErrors",
                    "smartTags", "drawing", "legacyDrawing", "legacyDrawingHF", "picture",
                    "oleObjects", "controls", "webPublishItems", "tableParts", "extLst");
        }

        void addMergeRect(int colStart1, int rowStart1, int colEnd1, int rowEnd1) {
            if (colEnd1 < colStart1) {
                int t = colStart1;
                colStart1 = colEnd1;
                colEnd1 = t;
            }
            if (rowEnd1 < rowStart1) {
                int t = rowStart1;
                rowStart1 = rowEnd1;
                rowEnd1 = t;
            }
            for (int r = rowStart1; r <= rowEnd1; r++) {
                for (int c = colStart1; c <= colEnd1; c++) {
                    if (r == rowStart1 && c == colStart1) {
                        continue;
                    }
                    RowEdit row = rows.get(r);
                    if (row != null) {
                        row.cells.remove(c);
                    }
                }
            }
            String ref = PpExportTemplateTrim.columnName(colStart1) + rowStart1 + ":"
                    + PpExportTemplateTrim.columnName(colEnd1) + rowEnd1;
            String tag = "<mergeCell ref=\"" + ref + "\"/>";
            int close = after.indexOf("</mergeCells>");
            if (close >= 0) {
                after = after.substring(0, close) + tag + after.substring(close);
            } else {
                String block = "<mergeCells count=\"1\">" + tag + "</mergeCells>";
                int insAt = mergeCellsInsertPos();
                if (insAt >= 0) {
                    after = after.substring(0, insAt) + block + after.substring(insAt);
                } else {
                    int sheetClose = after.lastIndexOf("</worksheet>");
                    after = sheetClose >= 0
                            ? after.substring(0, sheetClose) + block + after.substring(sheetClose)
                            : after + block;
                }
            }
            Matcher count = Pattern.compile("(<mergeCells[^>]*count=\")\\d+(\")").matcher(after);
            int n = countTags(after, "<mergeCell ");
            if (count.find()) {
                after = count.replaceFirst("$1" + n + "$2");
            }
        }

        void dropDataVerticalMerges(int dataStart) {
            Matcher m = Pattern.compile("<mergeCell ref=\"([A-Z]+)(\\d+):([A-Z]+)(\\d+)\"/>").matcher(after);
            StringBuilder sb = new StringBuilder();
            int kept = 0;
            while (m.find()) {
                int r1 = Integer.parseInt(m.group(2));
                int r2 = Integer.parseInt(m.group(4));
                boolean drop = m.group(1).equals(m.group(3)) && r2 > r1 && r2 >= dataStart;
                if (drop) {
                    m.appendReplacement(sb, "");
                } else {
                    kept++;
                    m.appendReplacement(sb, Matcher.quoteReplacement(m.group(0)));
                }
            }
            m.appendTail(sb);
            after = sb.toString();
            Matcher count = Pattern.compile("(<mergeCells[^>]*count=\")\\d+(\")").matcher(after);
            if (count.find()) {
                after = count.replaceFirst("$1" + kept + "$2");
            }
            if (kept == 0) {
                after = after.replaceAll("<mergeCells[^>]*>\\s*</mergeCells>", "");
            }
        }

        void clearMerges() {
            after = after.replaceAll("<mergeCells\\b[^>]*>[\\s\\S]*?</mergeCells>", "");
        }

        void showAllRows() {
            for (RowEdit row : rows.values()) {
                row.open = row.open.replace(" hidden=\"1\"", "")
                        .replace(" collapsed=\"1\"", "")
                        .replaceAll(" outlineLevel=\"\\d+\"", "");
            }
            before = before.replace(" filterMode=\"1\"", "");
        }

        /** 去掉模版自带的行分组、隐藏行和已生效的筛选，避免导出打开就是折叠。 */
        void unfold() {
            showAllRows();
            before = before.replaceAll(" outlineLevel=\"\\d+\"", "")
                    .replace(" hidden=\"1\"", "")
                    .replace(" collapsed=\"1\"", "")
                    .replace(" filterMode=\"1\"", "");
        }

        void dropRowsAfter(int lastRow1) {
            rows.entrySet().removeIf(e -> e.getKey() > lastRow1);
        }

        void showGrid() {
            before = before.replace(" showGridLines=\"0\"", "");
            before = before.replaceAll("topLeftCell=\"[A-Z]+\\d+\"", "topLeftCell=\"A1\"");
        }

        /**
         * 旧模版第 1 行是「填写规则」横合并 E:N；改造后第 1 行已是真正表头
         * （PC/产品组/PM/项目名称/项目代码/厂区/线别/制程/制程周期/Item/AVG），
         * 再合并会把 F~N 表头整段盖掉，所以这里不再补合并。
         */
        void ensureYieldHeaderLayout() {
            // 表头已固定，无需任何合并补偿
        }

        private void ensureMergeRect(int colStart1, int rowStart1, int colEnd1, int rowEnd1) {
            String ref = PpExportTemplateTrim.columnName(colStart1) + rowStart1 + ":"
                    + PpExportTemplateTrim.columnName(colEnd1) + rowEnd1;
            if (after.contains("ref=\"" + ref + "\"")) {
                return;
            }
            addMergeRect(colStart1, rowStart1, colEnd1, rowEnd1);
        }

        void prepareFilter(int headerRow) {
            showAllRows();
            RowEdit header = rows.get(headerRow);
            int c0 = 1;
            int c1 = 1;
            if (header != null && !header.cells.isEmpty()) {
                c0 = header.cells.firstKey();
                c1 = header.cells.lastKey();
            }
            setAutoFilter(headerRow, c0, c1, lastRow());
        }

        void prepareFilter(int headerRow, int firstCol1, int lastCol1) {
            showAllRows();
            int c0 = Math.max(1, firstCol1);
            int c1 = Math.max(c0, lastCol1);
            setAutoFilter(headerRow, c0, c1, lastRow());
        }

        void setAutoFilter(int headerRow, int firstCol, int lastCol, int lastRow) {
            if (lastCol < firstCol) {
                lastCol = firstCol;
            }
            if (lastRow < headerRow) {
                lastRow = headerRow;
            }
            after = after.replaceAll("<autoFilter\\b[^>]*>[\\s\\S]*?</autoFilter>", "");
            after = after.replaceAll("<autoFilter\\b[^>]*/>", "");
            after = after.replace("autoFilter=\"0\"", "autoFilter=\"1\"");
            String ref = PpExportTemplateTrim.columnName(firstCol) + headerRow + ":"
                    + PpExportTemplateTrim.columnName(lastCol) + lastRow;
            String tag = "<autoFilter ref=\"" + ref + "\"/>";
            int ins = indexOfFirstTag(after, "sortState", "dataConsolidate", "customSheetViews", "mergeCells",
                    "phoneticPr", "conditionalFormatting", "dataValidations", "hyperlinks", "printOptions",
                    "pageMargins", "pageSetup", "headerFooter", "rowBreaks", "colBreaks", "customProperties",
                    "cellWatches", "ignoredErrors", "smartTags", "drawing", "legacyDrawing", "legacyDrawingHF",
                    "picture", "oleObjects", "controls", "webPublishItems", "tableParts", "extLst");
            if (ins < 0) {
                ins = after.lastIndexOf("</worksheet>");
            }
            if (ins < 0) {
                after = after + tag;
            } else {
                after = after.substring(0, ins) + tag + after.substring(ins);
            }
        }

        void stripColStyles() {
            before = before.replaceAll("(<col\\b[^>]*?) style=\"\\d+\"", "$1");
        }

        void stripDrawings() {
            after = after.replaceAll("<drawing\\b[^>]*/>", "");
            after = after.replaceAll("<legacyDrawing\\b[^>]*/>", "");
        }

        private static int indexOfFirstTag(String xml, String... names) {
            int best = -1;
            for (String name : names) {
                for (String prefix : new String[]{"<" + name + " ", "<" + name + ">", "<" + name + "/"}) {
                    int at = xml.indexOf(prefix);
                    if (at >= 0 && (best < 0 || at < best)) {
                        best = at;
                    }
                }
            }
            return best;
        }

        void unifyGrid(int headerRow, int fromRow) {
            RowEdit header = rows.get(headerRow);
            if (header == null || header.cells.isEmpty()) {
                return;
            }
            int c0 = header.cells.firstKey();
            int c1 = header.cells.lastKey();
            int toRow = lastRow();
            for (int r = fromRow; r <= toRow; r++) {
                RowEdit row = rows.get(r);
                if (row == null) {
                    continue;
                }
                for (int c = c0; c <= c1; c++) {
                    String cell = row.cells.get(c);
                    String style = columnStyle(c);
                    if (style.isEmpty()) {
                        continue;
                    }
                    if (cell == null) {
                        String ref = PpExportTemplateTrim.columnName(c) + r;
                        row.cells.put(c, "<c r=\"" + ref + "\"" + style + "/>");
                    } else if (styleOf(cell).isEmpty()) {
                        row.cells.put(c, withStyle(cell, style));
                    }
                }
            }
        }

        void forceStyleFrom(int row1, int col1) {
            RowEdit row = rows.get(row1);
            if (row == null) {
                return;
            }
            String style = styleOf(row.cells.get(col1));
            if (!style.isEmpty()) {
                forceStyle = style;
            }
        }

        void clearFrom(int row1) {
            rows.tailMap(row1).clear();
        }

        void clearRow(int row1) {
            RowEdit row = rows.get(row1);
            if (row != null) {
                row.cells.clear();
            }
        }

        int lastRow() {
            return rows.isEmpty() ? 1 : rows.lastKey();
        }

        String toXml() {
            StringBuilder sb = new StringBuilder(before.length() + after.length() + 1024);
            sb.append(before);
            for (RowEdit row : rows.values()) {
                sb.append(row.open);
                for (String cell : row.cells.values()) {
                    sb.append(cell);
                }
                sb.append("</row>");
            }
            sb.append(after);
            return sb.toString();
        }

        private RowEdit ensure(int row1) {
            RowEdit row = rows.get(row1);
            if (row == null) {
                row = new RowEdit("<row r=\"" + row1 + "\">");
                rows.put(row1, row);
            }
            return row;
        }

        private String cellText(String cellXml) {
            if (cellXml == null) {
                return "";
            }
            if (cellXml.contains("t=\"inlineStr\"") || cellXml.contains("<is>")) {
                return textContent(cellXml);
            }
            String v = valueOf(cellXml);
            if (cellXml.contains("t=\"s\"")) {
                try {
                    int idx = Integer.parseInt(v.trim());
                    return idx >= 0 && idx < shared.length && shared[idx] != null ? shared[idx] : "";
                } catch (NumberFormatException e) {
                    return "";
                }
            }
            if (DATE_TEXT.matcher(v).matches()) {
                return v;
            }
            try {
                double serial = Double.parseDouble(v);
                if (serial > 20000 && serial < 80000) {
                    LocalDate d = LocalDate.of(1899, 12, 30).plusDays((long) serial);
                    return d.getYear() + "/" + d.getMonthValue() + "/" + d.getDayOfMonth();
                }
            } catch (NumberFormatException ignored) {
                // not a date serial
            }
            return v.trim();
        }

        private String pickStyle(String existingCell, int col1, boolean text) {
            if (forceStyle != null && !forceStyle.isEmpty()) {
                return forceStyle;
            }
            if (text && !exportTextAttr.isEmpty()) {
                return exportTextAttr;
            }
            if (!text && !exportNumAttr.isEmpty()) {
                return exportNumAttr;
            }
            String style = styleOf(existingCell);
            return style.isEmpty() ? columnStyle(col1) : style;
        }

        private String columnStyle(int col1) {
            String cached = columnStyles.get(col1);
            if (cached != null) {
                return cached;
            }
            String headerStyle = "";
            String found = "";
            for (Map.Entry<Integer, RowEdit> e : rows.entrySet()) {
                String style = styleOf(e.getValue().cells.get(col1));
                if (style.isEmpty()) {
                    continue;
                }
                if (e.getKey() <= 3) {
                    if (headerStyle.isEmpty()) {
                        headerStyle = style;
                    }
                } else {
                    found = style;
                    break;
                }
            }
            if (found.isEmpty()) {
                found = headerStyle;
            }
            if (found.isEmpty()) {
                found = forceStyle == null ? "" : forceStyle;
            }
            columnStyles.put(col1, found);
            return found;
        }

        private static String styleOf(String cellXml) {
            if (cellXml == null) {
                return "";
            }
            Matcher m = Pattern.compile(" s=\"(\\d+)\"").matcher(cellXml);
            return m.find() ? " s=\"" + m.group(1) + "\"" : "";
        }

        private static String withStyle(String cell, String styleAttr) {
            if (cell == null || styleAttr == null || styleAttr.isEmpty()) {
                return cell;
            }
            if (cell.contains(" s=\"")) {
                return cell.replaceFirst(" s=\"\\d+\"", styleAttr);
            }
            return cell.replaceFirst("<c ", "<c" + styleAttr + " ");
        }

        private static String valueOf(String cellXml) {
            int v = cellXml.indexOf("<v>");
            if (v < 0) {
                return "";
            }
            int end = cellXml.indexOf("</v>", v);
            return end < 0 ? "" : cellXml.substring(v + 3, end);
        }

        private static String textContent(String cellXml) {
            StringBuilder sb = new StringBuilder();
            int i = 0;
            while (i < cellXml.length()) {
                int t = cellXml.indexOf("<t", i);
                if (t < 0) {
                    break;
                }
                int gt = cellXml.indexOf('>', t);
                int end = cellXml.indexOf("</t>", gt);
                if (gt < 0 || end < 0) {
                    break;
                }
                sb.append(unescape(cellXml.substring(gt + 1, end)));
                i = end + 4;
            }
            return sb.toString().trim();
        }
    }

    private static final class RowEdit {
        String open;
        final TreeMap<Integer, String> cells = new TreeMap<>();

        RowEdit(String open) {
            this.open = open;
        }

        void readCells(String inner) {
            int i = 0;
            while (i < inner.length()) {
                int at = inner.indexOf("<c ", i);
                if (at < 0) {
                    break;
                }
                int tagEnd = inner.indexOf('>', at);
                if (tagEnd < 0) {
                    break;
                }
                int end;
                if (inner.charAt(tagEnd - 1) == '/') {
                    end = tagEnd + 1;
                } else {
                    int close = inner.indexOf("</c>", tagEnd);
                    if (close < 0) {
                        break;
                    }
                    end = close + 4;
                }
                String cell = inner.substring(at, end);
                int col = cellColumn(cell);
                if (col > 0) {
                    cells.put(col, cell);
                }
                i = end;
            }
        }
    }

    private static int cellColumn(String cell) {
        int at = cell.indexOf(" r=\"");
        if (at < 0) {
            return 0;
        }
        int start = at + 4;
        int end = start;
        while (end < cell.length()) {
            char ch = cell.charAt(end);
            if (ch < 'A' || ch > 'Z') {
                break;
            }
            end++;
        }
        return end == start ? 0 : PpExportTemplateTrim.columnIndex(cell.substring(start, end));
    }

    private static int attrInt(String open, String name) {
        Matcher m = Pattern.compile(name + "=\"(\\d+)\"").matcher(open);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    private static int countTags(String xml, String tag) {
        int n = 0;
        int i = 0;
        while ((i = xml.indexOf(tag, i)) >= 0) {
            n++;
            i += tag.length();
        }
        return n;
    }

    private static String stripFormulaEquals(String formula) {
        String f = formula == null ? "" : formula.trim();
        return f.startsWith("=") ? f.substring(1) : f;
    }

    private static String xmlEscape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static String unescape(String text) {
        return text.replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&");
    }

    private static String[] sharedStrings(byte[] xmlBytes) {
        if (xmlBytes == null || xmlBytes.length == 0) {
            return new String[0];
        }
        String xml = new String(xmlBytes, StandardCharsets.UTF_8);
        List<String> list = new ArrayList<>();
        int i = 0;
        while (i < xml.length()) {
            int at = xml.indexOf("<si", i);
            if (at < 0) {
                break;
            }
            int tagEnd = xml.indexOf('>', at);
            int close = xml.indexOf("</si>", tagEnd);
            if (tagEnd < 0 || close < 0) {
                break;
            }
            list.add(SheetXml.textContent(xml.substring(at, close)));
            i = close + 5;
        }
        return list.toArray(new String[0]);
    }

    private static List<SheetRef> listSheets(Map<String, byte[]> zip) {
        List<SheetRef> out = new ArrayList<>();
        byte[] wb = zip.get("xl/workbook.xml");
        byte[] rels = zip.get("xl/_rels/workbook.xml.rels");
        if (wb == null || rels == null) {
            return out;
        }
        String wbXml = new String(wb, StandardCharsets.UTF_8);
        String relXml = new String(rels, StandardCharsets.UTF_8);
        Map<String, String> idToTarget = new LinkedHashMap<>();
        Matcher rel = Pattern.compile("<Relationship\\b([^>]*)/?>").matcher(relXml);
        while (rel.find()) {
            String id = attr(rel.group(1), "Id");
            String target = attr(rel.group(1), "Target");
            if (!id.isEmpty()) {
                idToTarget.put(id, target);
            }
        }
        Matcher sheets = Pattern.compile("<sheet\\b([^>]*)/?>").matcher(wbXml);
        while (sheets.find()) {
            String attrs = sheets.group(1);
            String name = attr(attrs, "name");
            String id = attr(attrs, "r:id");
            String target = idToTarget.get(id);
            if (name.isEmpty() || target == null || !target.contains("sheet")) {
                continue;
            }
            String path = target.startsWith("/") ? target.substring(1) : (target.startsWith("xl/") ? target : "xl/" + target);
            out.add(new SheetRef(name, path));
        }
        return out;
    }

    private static String attr(String attrs, String key) {
        Matcher m = Pattern.compile(key + "=\"([^\"]*)\"").matcher(attrs);
        return m.find() ? m.group(1) : "";
    }

    private static Map<String, byte[]> readZip(byte[] xlsx) throws IOException {
        Map<String, byte[]> zip = new LinkedHashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(xlsx))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                zip.put(entry.getName(), zis.readAllBytes());
            }
        }
        return zip;
    }

    private static byte[] writeZip(Map<String, byte[]> zip) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(bos)) {
            zos.setLevel(Deflater.BEST_SPEED);
            for (Map.Entry<String, byte[]> e : zip.entrySet()) {
                zos.putNextEntry(new ZipEntry(e.getKey()));
                zos.write(e.getValue());
                zos.closeEntry();
            }
        }
        return bos.toByteArray();
    }

    private static final class SheetRef {
        final String name;
        final String path;

        SheetRef(String name, String path) {
            this.name = name;
            this.path = path;
        }
    }

    private static final class Grouped {
        final Map<Integer, Map<String, Object>> meta = new LinkedHashMap<>();
        final Map<Integer, Map<Integer, BigDecimal>> byCol = new LinkedHashMap<>();
        final Map<Integer, Map<Integer, String>> notesByRowCol = new LinkedHashMap<>();
        final Map<Integer, Map<LocalDate, String>> notesByDate = new LinkedHashMap<>();
        final Map<Integer, Map<LocalDate, BigDecimal>> weeks = new LinkedHashMap<>();
    }
}
