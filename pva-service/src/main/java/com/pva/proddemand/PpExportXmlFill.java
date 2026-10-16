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
import java.util.LinkedHashMap;
import java.util.List;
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

    private static final int HEADER_DETAIL = 3;
    private static final int DATA_DETAIL = 4;
    private static final int HEADER_BETA = 1;
    private static final int DATA_BETA = 2;
    private static final Pattern MONTH = Pattern.compile("^(\\d{1,2})\\s*月\\s*$");
    private static final Pattern DATE_TEXT = Pattern.compile("^(\\d{4})/(\\d{1,2})/(\\d{1,2})$");

    private PpExportXmlFill() {
    }

    static byte[] fill(byte[] xlsx, JdbcTemplate jdbc, String uploadUser, String versionNo, String projectType)
            throws IOException {
        Map<String, byte[]> zip = readZip(xlsx);
        String[] shared = sharedStrings(zip.get("xl/sharedStrings.xml"));
        StyleQuiet quiet = new StyleQuiet(zip.get("xl/styles.xml"));
        boolean full = projectType == null || projectType.isEmpty();
        for (SheetRef sheet : listSheets(zip)) {
            String name = sheet.name;
            if (name.contains("投产明细") && name.contains("填写") && full) {
                patchDetail(zip, sheet, shared, jdbc, uploadUser, versionNo, quiet);
            } else if (name.contains("良率") && full) {
                patchYield(zip, sheet, shared, jdbc, uploadUser, versionNo);
            } else if (!excluded(name) && isProjectSheet(zip, sheet, shared)) {
                String pt = cleanProjectType(name);
                if (!full && !projectType.equals(pt)) {
                    continue;
                }
                patchProject(zip, sheet, shared, jdbc, uploadUser, versionNo, pt);
            } else if (full && (name.contains("较上一版") || name.contains("变动"))) {
                writeDiff(zip, sheet, shared, jdbc, uploadUser, versionNo);
            }
        }
        if (quiet.dirty()) {
            zip.put("xl/styles.xml", quiet.bytes());
        }
        return writeZip(zip);
    }

    private static void patchDetail(Map<String, byte[]> zip, SheetRef sheet, String[] shared, JdbcTemplate jdbc,
                                    String user, String version, StyleQuiet quiet) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT RowNo, JoinColA, JoinColB, JoinColC, JoinColD, PC, ProductFamily, PM, ProjectName, "
                        + "ProjectCode, BatchQty, LineType, ProcessStage, ProcessSub, PriorityLevel, Item, PeriodColNo, "
                        + "PeriodKind, PeriodDate, QtyValue FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=? "
                        + "ORDER BY RowNo, PeriodColNo", user, version);
        if (rows.isEmpty()) {
            return;
        }
        SheetXml xml = SheetXml.parse(new String(zip.get(sheet.path), StandardCharsets.UTF_8), shared);
        PpSheetLayout layout = PpSheetLayout.forNameMap(xml.headerNames(HEADER_DETAIL), true);
        Grouped grouped = group(rows, true);
        List<Integer> weekCols = xml.weekColumns(HEADER_DETAIL, layout.itemCol + 1);
        Map<String, Integer> headers = xml.headerNames(HEADER_DETAIL);
        for (Map.Entry<Integer, Map<String, Object>> e : grouped.meta.entrySet()) {
            int rowNo = e.getKey();
            int excelRow = DATA_DETAIL + rowNo - 1;
            writeMeta(xml, excelRow, layout, e.getValue(), true);
            Map<Integer, BigDecimal> qty = grouped.byCol.getOrDefault(rowNo, Map.of());
            for (int col : weekCols) {
                BigDecimal v = qty.get(col);
                if (v != null) {
                    xml.setNumber(excelRow, col, v);
                } else {
                    xml.clearDash(excelRow, col);
                }
            }
            writeMonthYear(xml, excelRow, grouped.weeks.get(rowNo), headers);
        }
        mergeFront(xml, DATA_DETAIL, layout, ordered(grouped.meta), true, quiet);
        xml.prepareFilter(HEADER_DETAIL);
        zip.put(sheet.path, xml.toXml().getBytes(StandardCharsets.UTF_8));
    }

    private static void patchYield(Map<String, byte[]> zip, SheetRef sheet, String[] shared, JdbcTemplate jdbc,
                                   String user, String version) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT RowNo, JoinColA, JoinColB, JoinColC, JoinColD, PC, ProductFamily, PM, ProjectName, "
                        + "ProjectCode, BatchQty, LineType, ProcessStage, ProcessSub, Item, PeriodColNo, YieldValue "
                        + "FROM dbo.PP_Yield WHERE UploadUser=? AND VersionNo=? ORDER BY RowNo, PeriodColNo",
                user, version);
        if (rows.isEmpty()) {
            return;
        }
        SheetXml xml = SheetXml.parse(new String(zip.get(sheet.path), StandardCharsets.UTF_8), shared);
        PpSheetLayout layout = PpSheetLayout.forNameMap(xml.headerNames(HEADER_DETAIL), false);
        Grouped grouped = group(rows, false);
        for (Map.Entry<Integer, Map<String, Object>> e : grouped.meta.entrySet()) {
            int excelRow = DATA_DETAIL + e.getKey() - 1;
            writeMeta(xml, excelRow, layout, e.getValue(), false);
            for (Map.Entry<Integer, BigDecimal> pe : grouped.byCol.getOrDefault(e.getKey(), Map.of()).entrySet()) {
                if (pe.getValue() != null) {
                    xml.setNumber(excelRow, pe.getKey(), pe.getValue());
                }
            }
        }
        xml.prepareFilter(HEADER_DETAIL);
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
        PpSheetLayout layout = PpSheetLayout.forNameMap(xml.headerNames(HEADER_BETA), false);
        Grouped grouped = group(rows, false);
        Map<String, Integer> headers = xml.headerNames(HEADER_BETA);
        List<Integer> weekCols = xml.weekColumns(HEADER_BETA, layout.itemCol + 1);
        for (Map.Entry<Integer, Map<String, Object>> e : grouped.meta.entrySet()) {
            int excelRow = DATA_BETA + e.getKey() - 1;
            writeMeta(xml, excelRow, layout, e.getValue(), false);
            Map<Integer, BigDecimal> qty = grouped.byCol.getOrDefault(e.getKey(), Map.of());
            for (int col : weekCols) {
                BigDecimal v = qty.get(col);
                if (v != null) {
                    xml.setNumber(excelRow, col, v);
                } else {
                    xml.clearDash(excelRow, col);
                }
            }
            for (Map.Entry<Integer, BigDecimal> pe : qty.entrySet()) {
                if (pe.getValue() != null && !weekCols.contains(pe.getKey())) {
                    xml.setNumber(excelRow, pe.getKey(), pe.getValue());
                }
            }
            writeMonthYear(xml, excelRow, grouped.weeks.get(e.getKey()), headers);
        }
        mergeFront(xml, DATA_BETA, layout, ordered(grouped.meta), false, null);
        xml.unifyGrid(HEADER_BETA, DATA_BETA);
        xml.prepareFilter(HEADER_BETA);
        zip.put(sheet.path, xml.toXml().getBytes(StandardCharsets.UTF_8));
    }

    @SuppressWarnings("unchecked")
    private static void writeDiff(Map<String, byte[]> zip, SheetRef sheet, String[] shared, JdbcTemplate jdbc,
                                  String user, String version) {
        String prev = PpVersionCompare.resolve(jdbc, user, version, null);
        Map<String, Object> diff = new PpProdDetailDiff(jdbc).compute(
                user, version, prev, null, PpProdDetailDiff.WeekColumns.ROW_WEEKS);
        List<Map<String, Object>> diffRows = diff.get("rows") instanceof List
                ? (List<Map<String, Object>>) diff.get("rows") : List.of();
        List<String> allKeys = diff.get("weekKeys") instanceof List
                ? (List<String>) diff.get("weekKeys") : List.of();
        List<String> allLabels = diff.get("weeks") instanceof List
                ? (List<String>) diff.get("weeks") : List.of();
        List<String> weekKeys = new ArrayList<>();
        List<String> weekLabels = new ArrayList<>();
        for (int i = 0; i < allKeys.size(); i++) {
            String key = allKeys.get(i);
            if (!weekHasDiff(diffRows, key)) {
                continue;
            }
            weekKeys.add(key);
            weekLabels.add(i < allLabels.size() ? allLabels.get(i) : key);
        }
        SheetXml xml = SheetXml.parse(new String(zip.get(sheet.path), StandardCharsets.UTF_8), shared);
        xml.clearFrom(1);
        xml.clearMerges();
        xml.showAllRows();
        xml.showGrid();
        xml.stripColStyles();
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
        xml.setText(1, 1, title);
        int col = 1;
        for (PpProdDetailDiffMeta.Field field : PpProdDetailDiffMeta.FIELDS) {
            xml.setText(2, col++, field.label());
        }
        xml.setText(2, col++, "净增减");
        for (String label : weekLabels) {
            xml.setText(2, col++, label);
        }
        int excelRow = 3;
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
                BigDecimal delta = cell == null ? null : cell.get("diff");
                if (delta != null && delta.signum() != 0) {
                    xml.setNumber(excelRow, c, delta);
                }
                c++;
            }
            excelRow++;
        }
        if (diffRows.isEmpty()) {
            xml.setText(3, 1, title);
        }
        zip.put(sheet.path, xml.toXml().getBytes(StandardCharsets.UTF_8));
    }

    @SuppressWarnings("unchecked")
    private static boolean weekHasDiff(List<Map<String, Object>> rows, String weekKey) {
        for (Map<String, Object> row : rows) {
            if (!(row.get("weekCells") instanceof Map)) {
                continue;
            }
            Object cell = ((Map<String, Object>) row.get("weekCells")).get(weekKey);
            if (!(cell instanceof Map)) {
                continue;
            }
            Object delta = ((Map<String, Object>) cell).get("diff");
            if (delta instanceof BigDecimal && ((BigDecimal) delta).signum() != 0) {
                return true;
            }
        }
        return false;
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
        putNumberOrText(xml, excelRow, layout.batchQtyCol + 1, meta.get("BatchQty"));
        putText(xml, excelRow, layout.lineTypeCol + 1, str(meta.get("LineType")));
        putText(xml, excelRow, layout.processStageCol + 1, str(meta.get("ProcessStage")));
        putText(xml, excelRow, layout.processSubCol + 1, str(meta.get("ProcessSub")));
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

    private static void writeMonthYear(SheetXml xml, int excelRow, Map<LocalDate, BigDecimal> weeks,
                                       Map<String, Integer> headers) {
        if (weeks == null || weeks.isEmpty() || headers == null) {
            return;
        }
        for (Map.Entry<String, Integer> h : headers.entrySet()) {
            String label = h.getKey();
            int col = h.getValue() + 1;
            Matcher mm = MONTH.matcher(label);
            if (mm.matches()) {
                BigDecimal sum = sumMonth(weeks, Integer.parseInt(mm.group(1)));
                if (sum != null) {
                    xml.setNumber(excelRow, col, sum);
                }
                continue;
            }
            if (label.toLowerCase().contains("total")) {
                Integer year = yearOf(label);
                if (year != null) {
                    BigDecimal sum = sumYear(weeks, year);
                    if (sum != null) {
                        xml.setNumber(excelRow, col, sum);
                    }
                }
            }
        }
    }

    /**
     * 同一组前面的项目列：Beta 仍合并成一块。
     * 投产明细要能筛选整组，不能合并——Excel 合并后只认第一行，一筛选下面几行就没了。
     * 组内每一行都保留相同的字，从第二行起改成白字，看起来仍是一组一个名称。
     */
    private static void mergeFront(SheetXml xml, int dataStart, PpSheetLayout layout,
                                   List<Map<String, Object>> metas, boolean filterSafe, StyleQuiet quiet) {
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
                for (int c = layout.metaMergeColStart0(); c <= layout.metaMergeColEnd0(); c++) {
                    if (!uniform(metas, i, j, c, layout)) {
                        continue;
                    }
                    if (filterSafe) {
                        for (int k = i + 1; k < j; k++) {
                            int excel = dataStart + intVal(metas.get(k).get("RowNo")) - 1;
                            xml.quietCell(c + 1, excel, r0, quiet);
                        }
                    } else if (r1 > r0) {
                        xml.addMerge(c + 1, r0, r1);
                    }
                }
            }
            i = j;
        }
        if (filterSafe) {
            xml.dropDataVerticalMerges(dataStart);
        }
    }

    private static String groupKey(Map<String, Object> meta) {
        return str(meta.get("PC")) + '\u0001' + str(meta.get("ProductFamily")) + '\u0001' + str(meta.get("PM"))
                + '\u0001' + str(meta.get("ProjectName")) + '\u0001' + str(meta.get("ProjectCode")) + '\u0001'
                + str(meta.get("BatchQty")) + '\u0001' + str(meta.get("LineType")) + '\u0001'
                + str(meta.get("ProcessStage"));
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
            return str(meta.get("ProcessSub"));
        }
        if (layout.priorityCol >= 0 && col0 == layout.priorityCol) {
            return str(meta.get("PriorityLevel"));
        }
        return "";
    }

    private static Grouped group(List<Map<String, Object>> rows, boolean detailQty) {
        Grouped g = new Grouped();
        for (Map<String, Object> r : rows) {
            int rowNo = intVal(r.get("RowNo"));
            g.meta.putIfAbsent(rowNo, r);
            BigDecimal qty = dec(detailQty ? r.get("QtyValue") : firstNonNull(r.get("QtyValue"), r.get("YieldValue")));
            if (qty == null) {
                continue;
            }
            g.byCol.computeIfAbsent(rowNo, k -> new LinkedHashMap<>()).put(intVal(r.get("PeriodColNo")), qty);
            if ("WEEK".equals(str(r.get("PeriodKind")))) {
                LocalDate d = toDate(r.get("PeriodDate"));
                if (d != null) {
                    g.weeks.computeIfAbsent(rowNo, k -> new LinkedHashMap<>()).put(d, qty);
                }
            }
        }
        return g;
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

        List<Integer> weekColumns(int headerRow1, int fromCol1) {
            List<Integer> cols = new ArrayList<>();
            RowEdit row = rows.get(headerRow1);
            if (row == null) {
                return cols;
            }
            for (Map.Entry<Integer, String> e : row.cells.entrySet()) {
                if (e.getKey() < fromCol1) {
                    continue;
                }
                if (DATE_TEXT.matcher(cellText(e.getValue())).matches()) {
                    cols.add(e.getKey());
                }
            }
            return cols;
        }

        void setNumber(int row1, int col1, BigDecimal value) {
            if (value == null) {
                return;
            }
            RowEdit row = ensure(row1);
            String style = pickStyle(row.cells.get(col1), col1);
            String ref = PpExportTemplateTrim.columnName(col1) + row1;
            row.cells.put(col1, "<c r=\"" + ref + "\"" + style + "><v>"
                    + value.stripTrailingZeros().toPlainString() + "</v></c>");
        }

        void setText(int row1, int col1, String text) {
            if (text == null || text.isEmpty()) {
                return;
            }
            RowEdit row = ensure(row1);
            String style = pickStyle(row.cells.get(col1), col1);
            String ref = PpExportTemplateTrim.columnName(col1) + row1;
            row.cells.put(col1, "<c r=\"" + ref + "\" t=\"inlineStr\"" + style + "><is><t>"
                    + xmlEscape(text) + "</t></is></c>");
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
                int sheetClose = after.lastIndexOf("</worksheet>");
                String block = "<mergeCells count=\"1\">" + tag + "</mergeCells>";
                if (sheetClose >= 0) {
                    after = after.substring(0, sheetClose) + block + after.substring(sheetClose);
                } else {
                    after = after + block;
                }
            }
            Matcher count = Pattern.compile("(<mergeCells[^>]*count=\")\\d+(\")").matcher(after);
            int n = countTags(after, "<mergeCell ");
            if (count.find()) {
                after = count.replaceFirst("$1" + n + "$2");
            }
        }

        /** 同组下面几行保留原值，只把字体改成白色，筛选仍能匹配到每一行。 */
        void quietCell(int col1, int row1, int anchorRow, StyleQuiet quiet) {
            if (quiet == null) {
                return;
            }
            RowEdit anchor = rows.get(anchorRow);
            RowEdit row = ensure(row1);
            String cell = row.cells.get(col1);
            if ((cell == null || cell.isEmpty()) && anchor != null) {
                String src = anchor.cells.get(col1);
                if (src == null) {
                    return;
                }
                String from = PpExportTemplateTrim.columnName(col1) + anchorRow;
                String to = PpExportTemplateTrim.columnName(col1) + row1;
                cell = src.replace(" r=\"" + from + "\"", " r=\"" + to + "\"");
            }
            if (cell == null) {
                return;
            }
            int neu = quiet.quiet(styleIndex(cell));
            row.cells.put(col1, withStyle(cell, " s=\"" + neu + "\""));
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

        void showGrid() {
            before = before.replace(" showGridLines=\"0\"", "");
            before = before.replaceAll("topLeftCell=\"[A-Z]+\\d+\"", "topLeftCell=\"A1\"");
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

        private String pickStyle(String existingCell, int col1) {
            if (forceStyle != null && !forceStyle.isEmpty()) {
                return forceStyle;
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

        private static int styleIndex(String cellXml) {
            Matcher m = Pattern.compile(" s=\"(\\d+)\"").matcher(cellXml == null ? "" : cellXml);
            return m.find() ? Integer.parseInt(m.group(1)) : 0;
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
        final Map<Integer, Map<LocalDate, BigDecimal>> weeks = new LinkedHashMap<>();
    }

    /** 复制一份单元格样式，只把字体改成白色，供同组从属行使用。 */
    static final class StyleQuiet {
        private String styles;
        private int whiteFont = -1;
        private boolean dirty;
        private final Map<Integer, Integer> cloned = new LinkedHashMap<>();

        StyleQuiet(byte[] stylesBytes) {
            styles = stylesBytes == null ? "" : new String(stylesBytes, StandardCharsets.UTF_8);
        }

        boolean dirty() {
            return dirty;
        }

        byte[] bytes() {
            return styles.getBytes(StandardCharsets.UTF_8);
        }

        int quiet(int srcXf) {
            if (styles.isEmpty()) {
                return srcXf;
            }
            Integer hit = cloned.get(srcXf);
            if (hit != null) {
                return hit;
            }
            ensureWhiteFont();
            String xf = xfElement(srcXf);
            if (xf == null) {
                xf = "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyFont=\"1\"/>";
            }
            if (xf.contains("fontId=\"")) {
                xf = xf.replaceFirst("fontId=\"\\d+\"", "fontId=\"" + whiteFont + "\"");
            } else {
                xf = xf.replaceFirst("<xf\\b", "<xf fontId=\"" + whiteFont + "\"");
            }
            if (!xf.contains("applyFont=\"")) {
                xf = xf.replaceFirst("<xf\\b", "<xf applyFont=\"1\"");
            }
            int close = styles.lastIndexOf("</cellXfs>");
            int count = countAttr("cellXfs");
            if (close < 0) {
                return srcXf;
            }
            styles = styles.substring(0, close) + xf + styles.substring(close);
            styles = replaceCount("cellXfs", count + 1);
            dirty = true;
            cloned.put(srcXf, count);
            return count;
        }

        private void ensureWhiteFont() {
            if (whiteFont >= 0) {
                return;
            }
            int count = countAttr("fonts");
            int close = styles.indexOf("</fonts>");
            if (close < 0) {
                whiteFont = 0;
                return;
            }
            String font = "<font><sz val=\"10\"/><color rgb=\"FFFFFFFF\"/><name val=\"Calibri\"/><family val=\"2\"/></font>";
            styles = styles.substring(0, close) + font + styles.substring(close);
            styles = replaceCount("fonts", count + 1);
            whiteFont = count;
            dirty = true;
        }

        private String xfElement(int index) {
            int start = styles.indexOf("<cellXfs");
            int end = styles.indexOf("</cellXfs>", start);
            if (start < 0 || end < 0) {
                return null;
            }
            int i = styles.indexOf("<xf", start);
            int n = 0;
            while (i >= 0 && i < end) {
                int close = endOfXf(i);
                if (n == index) {
                    return styles.substring(i, close);
                }
                n++;
                i = styles.indexOf("<xf", close);
            }
            return null;
        }

        private int endOfXf(int i) {
            int gt = styles.indexOf('>', i);
            if (gt < 0) {
                return i;
            }
            if (styles.charAt(gt - 1) == '/') {
                return gt + 1;
            }
            int close = styles.indexOf("</xf>", gt);
            return close < 0 ? gt + 1 : close + "</xf>".length();
        }

        private int countAttr(String tag) {
            Matcher m = Pattern.compile("<" + tag + "\\b[^>]*count=\"(\\d+)\"").matcher(styles);
            return m.find() ? Integer.parseInt(m.group(1)) : 0;
        }

        private String replaceCount(String tag, int count) {
            return styles.replaceFirst("(<" + tag + "\\b[^>]*count=\")\\d+(\")", "$1" + count + "$2");
        }
    }
}
