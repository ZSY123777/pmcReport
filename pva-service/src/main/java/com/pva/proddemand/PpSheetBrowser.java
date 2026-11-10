package com.pva.proddemand;

import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** 网页按 Excel Sheet 浏览：Beta/良率全版本可见；投产明细按 PC 过滤。 */
public class PpSheetBrowser {

    private static final String KIND_BETA = "beta";
    private static final String KIND_YIELD = "yield";
    private static final String KIND_DETAIL = "detail";
    private static final String KIND_ACHIEVEMENT = "achievement";
    private static final String KIND_DIFF = "diff";

    private final JdbcTemplate jdbc;

    public PpSheetBrowser(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Map<String, Object>> listTabs(String uploadUser, String versionNo, String restrictPc) {
        return listTabs(uploadUser, versionNo, restrictPc, restrictPc != null);
    }

    /** 个人页与汇总页同一套 Tab；个人只按本人 PC 过滤，并可编辑计划输入/良率。 */
    public List<Map<String, Object>> listTabs(String uploadUser, String versionNo, String restrictPc,
                                              boolean personal) {
        List<Map<String, Object>> tabs = new ArrayList<>();
        if (hasRows(KIND_DETAIL, uploadUser, versionNo, restrictPc, null)) {
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("key", KIND_DETAIL);
            d.put("name", "计划输入");
            d.put("kind", KIND_DETAIL);
            tabs.add(d);
        }
        boolean yieldTab = hasRows(KIND_YIELD, uploadUser, versionNo, restrictPc, null);
        // 个人页有投产明细即可填良率，不要求库里已有 PP_Yield 行
        if (personal && !yieldTab && hasRows(KIND_DETAIL, uploadUser, versionNo, restrictPc, null)) {
            yieldTab = true;
        }
        if (yieldTab) {
            Map<String, Object> y = new LinkedHashMap<>();
            y.put("key", KIND_YIELD);
            y.put("name", "良率");
            y.put("kind", KIND_YIELD);
            tabs.add(y);
        }
        if (!personal && hasRows(KIND_DETAIL, uploadUser, versionNo, restrictPc, null)) {
            Map<String, Object> ach = new LinkedHashMap<>();
            ach.put("key", KIND_ACHIEVEMENT);
            ach.put("name", "达成率");
            ach.put("kind", KIND_ACHIEVEMENT);
            tabs.add(ach);
            Map<String, Object> diff = new LinkedHashMap<>();
            diff.put("key", KIND_DIFF);
            diff.put("name", "较上一版变动差异");
            diff.put("kind", KIND_DIFF);
            tabs.add(diff);
        }
        List<String> types = distinctProjectTypes(uploadUser, versionNo, restrictPc);
        for (String pt : types) {
            if (isBetaRampName(pt)) {
                continue;
            }
            Map<String, Object> t = new LinkedHashMap<>();
            t.put("key", tabKey(KIND_BETA, pt));
            t.put("name", displayProjectSheetName(pt));
            t.put("kind", KIND_BETA);
            tabs.add(t);
        }
        return tabs;
    }

    public Map<String, Object> loadSheet(String uploadUser, String versionNo, String sheetKey, String restrictPc) {
        return loadSheet(uploadUser, versionNo, sheetKey, restrictPc, null, null, null, null);
    }

    public Map<String, Object> loadSheet(String uploadUser, String versionNo, String sheetKey, String restrictPc,
                                         Integer rowOffset, Integer rowLimit, String keyword,
                                         java.time.LocalDate openFrom) {
        return loadSheet(uploadUser, versionNo, sheetKey, restrictPc, rowOffset, rowLimit, keyword, openFrom, null);
    }

    public Map<String, Object> loadSheet(String uploadUser, String versionNo, String sheetKey, String restrictPc,
                                         Integer rowOffset, Integer rowLimit, String keyword,
                                         java.time.LocalDate openFrom, String compareVersionNo) {
        ParsedKey key = parseKey(sheetKey);
        Map<String, Object> grid;
        if (key.kind.equals(KIND_BETA)) {
            grid = loadBeta(uploadUser, versionNo, key.projectType, restrictPc, keyword);
        } else if (key.kind.equals(KIND_YIELD)) {
            grid = loadYield(uploadUser, versionNo, restrictPc, rowOffset, rowLimit, keyword);
        } else if (key.kind.equals(KIND_DETAIL)) {
            grid = loadDetail(uploadUser, versionNo, restrictPc, rowOffset, rowLimit, keyword);
        } else if (key.kind.equals(KIND_ACHIEVEMENT)) {
            grid = loadAchievement(uploadUser, versionNo, restrictPc);
        } else if (key.kind.equals(KIND_DIFF)) {
            grid = loadDiffSheet(uploadUser, versionNo, restrictPc, compareVersionNo);
        } else {
            throw new IllegalArgumentException("未知 Sheet：" + sheetKey);
        }
        if (openFrom != null) {
            grid.put("editableFrom", openFrom.toString());
        }
        return grid;
    }

    @SuppressWarnings("unchecked")
    private static void keepWeeksOnOrAfter(Map<String, Object> grid, java.time.LocalDate from) {
        Object raw = grid.get("periodColumns");
        if (!(raw instanceof List) || from == null) {
            return;
        }
        List<Map<String, Object>> kept = new ArrayList<>();
        for (Map<String, Object> col : (List<Map<String, Object>>) raw) {
            String kind = col.get("kind") == null ? "" : String.valueOf(col.get("kind"));
            if (!"WEEK".equalsIgnoreCase(kind)) {
                kept.add(col);
                continue;
            }
            java.time.LocalDate d = toLocalDate(col.get("periodDate"));
            if (d != null && !d.isBefore(from)) {
                kept.add(col);
            }
        }
        grid.put("periodColumns", kept);
        grid.put("editableFrom", from.toString());
    }

    private Map<String, Object> loadBeta(String uploadUser, String versionNo, String projectType, String restrictPc,
                                         String keyword) {
        List<Map<String, Object>> raw = queryKind(KIND_BETA, uploadUser, versionNo, restrictPc, projectType, null,
                keyword);
        return buildGrid(raw, betaFixedColumns(), "beta", null, versionNo);
    }

    private Map<String, Object> loadYield(String uploadUser, String versionNo, String restrictPc,
                                          Integer rowOffset, Integer rowLimit, String keyword) {
        Map<String, Object> grid = loadPaged(KIND_YIELD, uploadUser, versionNo, restrictPc, null, yieldFixedColumns(),
                "yield", rowOffset, rowLimit, keyword);
        if (restrictPc != null && !restrictPc.trim().isEmpty()) {
            supplementPersonalYieldFromDetail(grid, uploadUser, versionNo, restrictPc);
        }
        mergeYieldWeekCellsOntoRows(grid, uploadUser, versionNo, restrictPc);
        return grid;
    }

    private Map<String, Object> loadDetail(String uploadUser, String versionNo, String restrictPc,
                                           Integer rowOffset, Integer rowLimit, String keyword) {
        Map<String, Object> grid = loadPaged(KIND_DETAIL, uploadUser, versionNo, restrictPc, null,
                detailFixedColumns(), "detail", rowOffset, rowLimit, keyword);
        attachDetailYields(grid, uploadUser, versionNo, restrictPc);
        finalizeDetailDisplay(grid, versionNo);
        return grid;
    }

    /** 逻辑明细联动后再写月/年 Total（手填 + 公式显示值）。 */
    @SuppressWarnings("unchecked")
    private void finalizeDetailDisplay(Map<String, Object> grid, String versionNo) {
        if (grid == null || !KIND_DETAIL.equals(str(grid.get("sheetKind")))) {
            return;
        }
        PpDetailDisplayLink.apply(grid, versionNo);
        List<Map<String, Object>> rows = (List<Map<String, Object>>) grid.get("rows");
        List<Map<String, Object>> periodColumns = (List<Map<String, Object>>) grid.get("periodColumns");
        if (rows != null && periodColumns != null) {
            applyDetailPeriodRollups(rows, periodColumns, List.of());
        }
    }

    private Map<String, Object> loadPaged(String kind, String uploadUser, String versionNo, String restrictPc,
                                          String projectType, List<Map<String, Object>> fixedCols, String sheetKind,
                                          Integer rowOffset, Integer rowLimit, String keyword) {
        List<Map<String, Object>> periodCols = queryPeriodColumnDefs(kind, uploadUser, versionNo, restrictPc,
                projectType);
        if (rowLimit == null || rowLimit <= 0) {
            List<Map<String, Object>> raw = queryKind(kind, uploadUser, versionNo, restrictPc, projectType, null,
                    keyword);
            Map<String, Object> grid = buildGrid(raw, fixedCols, sheetKind, periodCols, versionNo);
            int total = countDistinctLines(kind, uploadUser, versionNo, restrictPc, projectType, keyword);
            grid.put("totalRowCount", total);
            grid.put("hasMoreRows", Boolean.FALSE);
            PpVersionPeriodLayout.attachGridMeta(grid, versionNo);
            return grid;
        }
        int total = countDistinctLines(kind, uploadUser, versionNo, restrictPc, projectType, keyword);
        int offset = rowOffset == null ? 0 : Math.max(0, rowOffset);
        List<LineKey> lines = pageDistinctLines(kind, uploadUser, versionNo, restrictPc, projectType, offset,
                rowLimit, keyword);
        List<Map<String, Object>> raw = queryKind(kind, uploadUser, versionNo, restrictPc, projectType, lines,
                keyword);
        Map<String, Object> grid = buildGrid(raw, fixedCols, sheetKind, periodCols, versionNo);
        grid.put("totalRowCount", total);
        grid.put("rowOffset", offset);
        grid.put("rowLimit", rowLimit);
        grid.put("hasMoreRows", Boolean.valueOf(offset + lines.size() < total));
        PpVersionPeriodLayout.attachGridMeta(grid, versionNo);
        return grid;
    }

    /** 汇总页「达成率」：只看本版本、版本周的上一周。计划有数且低于 98% 才列出。 */
    private Map<String, Object> loadAchievement(String uploadUser, String versionNo, String restrictPc) {
        LocalDate versionDay = PpUploadVersion.weekPeriodStart(versionNo);
        if (versionDay == null) {
            versionDay = PpWeekWindow.today();
        }
        LocalDate target = PpWeekWindow.editableFrom(versionDay);
        List<Map<String, Object>> cols = new ArrayList<>();
        addCol(cols, "PC", "PC", 88);
        addCol(cols, "ProjectName", "项目名称", 180);
        addCol(cols, "BatchQty", "厂区", 72);
        addCol(cols, "LineType", "线别", 80);
        addCol(cols, "ProcessStage", "制程", 80);
        addCol(cols, "WeekLabel", "周次", 110);
        addCol(cols, "PlanInput", "理论Plan Input", 120);
        addCol(cols, "RealInput", "实投Real Input", 120);
        addCol(cols, "Rate", "达成率", 90);
        Map<String, Object> grid = new LinkedHashMap<>();
        grid.put("fixedColumns", cols);
        grid.put("periodColumns", Collections.emptyList());
        grid.put("sheetKind", KIND_ACHIEVEMENT);
        grid.put("sheetHint", "只看本版本 " + versionNo + " 的上一周"
                + (target == null ? "" : " " + target));
        List<Map<String, Object>> rows = new ArrayList<>();
        for (PpAchievementQuery.Line line : PpAchievementQuery.load(jdbc, uploadUser, versionNo, restrictPc)) {
            rows.add(line.toGridRow());
        }
        grid.put("rows", rows);
        grid.put("rowCount", rows.size());
        grid.put("totalRowCount", rows.size());
        grid.put("hasMoreRows", Boolean.FALSE);
        return grid;
    }

      /** 汇总页「较上一版变动差异」：只比 Plan Input，版本日所在月和下一月。 */
    @SuppressWarnings("unchecked")
    private Map<String, Object> loadDiffSheet(String uploadUser, String versionNo, String restrictPc,
                                              String compareVersionNo) {
        String prev = PpVersionCompare.resolve(jdbc, uploadUser, versionNo, compareVersionNo);
        LocalDate from = PpWeekWindow.diffWeekWindowStart();
        LocalDate to = PpWeekWindow.diffWeekWindowEnd();
        Map<String, Object> diff = new PpProdDetailDiff(jdbc).compute(uploadUser, versionNo, prev, restrictPc,
                PpProdDetailDiff.WeekColumns.ROW_WEEKS, from, to);
        List<String> weekKeys = diff.get("weekKeys") instanceof List ? (List<String>) diff.get("weekKeys") : List.of();
        List<String> weekLabels = diff.get("weeks") instanceof List ? (List<String>) diff.get("weeks") : List.of();
        String prevName = prev == null ? "上版" : prev;
        List<Map<String, Object>> fixedCols = new ArrayList<>();
        for (PpProdDetailDiffMeta.Field field : PpProdDetailDiffMeta.FIELDS) {
            addCol(fixedCols, field.key(), field.label(), diffMetaColWidth(field.key()));
        }
        List<Map<String, Object>> periodCols = new ArrayList<>();
        for (int i = 0; i < weekKeys.size(); i++) {
            String label = i < weekLabels.size() ? weekLabels.get(i) : weekKeys.get(i);
            addCol(periodCols, "p_" + i, label + "·" + prevName, 76);
            addCol(periodCols, "c_" + i, label + "·" + versionNo, 76);
            addCol(periodCols, "d_" + i, label + "差", 58);
        }
        addCol(periodCols, "netDiff", "净差", 64);
        List<Map<String, Object>> srcRows = diff.get("rows") instanceof List
                ? (List<Map<String, Object>>) diff.get("rows") : List.of();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> src : srcRows) {
            Map<String, Object> meta = src.get("meta") instanceof Map
                    ? (Map<String, Object>) src.get("meta") : Map.of();
            Map<String, Object> row = new LinkedHashMap<>();
            for (PpProdDetailDiffMeta.Field field : PpProdDetailDiffMeta.FIELDS) {
                row.put(field.key(), meta.get(field.key()) == null ? "" : String.valueOf(meta.get(field.key())));
            }
            Map<String, Map<String, BigDecimal>> weeks = src.get("weekCells") instanceof Map
                    ? (Map<String, Map<String, BigDecimal>>) src.get("weekCells") : Map.of();
            for (int i = 0; i < weekKeys.size(); i++) {
                Map<String, BigDecimal> cell = weeks.get(weekKeys.get(i));
                row.put("p_" + i, cell == null ? "" : plain(cell.get("prev")));
                row.put("c_" + i, cell == null ? "" : plain(cell.get("cur")));
                row.put("d_" + i, cell == null ? "" : plain(cell.get("diff")));
            }
            row.put("netDiff", plain(src.get("netDiff") instanceof BigDecimal
                    ? (BigDecimal) src.get("netDiff") : null));
            rows.add(row);
        }
        Map<String, Object> grid = new LinkedHashMap<>();
        grid.put("fixedColumns", fixedCols);
        grid.put("periodColumns", periodCols);
        grid.put("rows", rows);
        grid.put("rowCount", rows.size());
        grid.put("totalRowCount", rows.size());
        grid.put("hasMoreRows", Boolean.FALSE);
        grid.put("sheetKind", KIND_DIFF);
        grid.put("periodFoldEnabled", Boolean.FALSE);
        grid.put("sheetHint", "只比 Plan Input。周列 " + from + "～" + to + "（与导出一致），对比上一版 " + prevName);
        if (diff.get("message") != null) {
            grid.put("sheetHint", String.valueOf(diff.get("message")));
        }
        return grid;
    }

    private static String plain(BigDecimal v) {
        if (v == null) {
            return "";
        }
        return v.stripTrailingZeros().toPlainString();
    }

    private List<Map<String, Object>> queryKind(String kind, String uploadUser, String versionNo,
                                                String restrictPc, String projectType, List<LineKey> linePage,
                                                String keyword) {
        String table;
        String valueCol;
        switch (kind) {
            case KIND_BETA:
                table = "PP_BetaRamp";
                valueCol = "QtyValue";
                break;
            case KIND_YIELD:
                table = "PP_Yield";
                valueCol = "YieldValue";
                break;
            case KIND_DETAIL:
                table = "PP_ProdDetail";
                valueCol = "QtyValue";
                break;
            default:
                throw new IllegalArgumentException(kind);
        }
        boolean betaProject = KIND_BETA.equals(kind) && projectType != null;
        String selectCols;
        if (KIND_BETA.equals(kind)) {
            selectCols = "RowNo, Item, ItemSort, PC, ProductFamily, PM, ProjectName, ProjectCode, BatchQty, "
                    + "LineType, ProcessStage, ProcessSub, PeriodColNo, PeriodKind, PeriodLabel, PeriodDate, "
                    + valueCol + " AS CellValue";
        } else if (KIND_YIELD.equals(kind)) {
            selectCols = "RowNo, JoinColB, Item, PC, ProductFamily, PM, ProjectName, ProjectCode, BatchQty, LineType, "
                    + "ProcessStage, ProcessSub, PeriodColNo, PeriodKind, PeriodLabel, PeriodDate, " + valueCol
                    + " AS CellValue";
        } else {
            selectCols = "RowNo, JoinColB, Item, PC, ProductFamily, PM, ProjectName, ProjectCode, BatchQty, "
                    + "LineType, ProcessStage, ProcessSub, PriorityLevel, PeriodColNo, PeriodKind, PeriodLabel, "
                    + "PeriodDate, " + valueCol + " AS CellValue, NoteText";
        }
        StringBuilder sql = new StringBuilder("SELECT " + selectCols + " FROM dbo." + table
                + " WHERE UploadUser=? AND VersionNo=?");
        List<Object> args = new ArrayList<>();
        args.add(uploadUser);
        args.add(versionNo);
        appendPcFilterForKind(sql, args, kind, restrictPc, uploadUser, versionNo, jdbc);
        if (KIND_BETA.equals(kind) && projectType != null) {
            sql.append(" AND ProjectType=?");
            args.add(projectType);
        }
        appendTextSearch(sql, args, keyword);
        appendLinePageFilter(sql, args, linePage);
        if (KIND_BETA.equals(kind)) {
            sql.append(" ORDER BY RowNo, ItemSort, PeriodColNo");
        } else {
            sql.append(" ORDER BY RowNo, Item, PeriodColNo");
        }
        return jdbc.queryForList(sql.toString(), args.toArray());
    }

    private Map<String, Object> buildGrid(List<Map<String, Object>> raw, List<Map<String, Object>> fixedCols,
                                          String sheetKind, List<Map<String, Object>> periodColumnsPreset,
                                          String versionNo) {
        Map<Integer, PeriodCol> periodMap = new TreeMap<>();
        Map<String, Map<String, Object>> rowMap = new LinkedHashMap<>();
        PpVersionPeriodLayout.Context layout = PpVersionPeriodLayout.fromVersion(versionNo);
        for (Map<String, Object> r : raw) {
            int colNo = resolvePeriodColNo(r, sheetKind, layout);
            periodMap.putIfAbsent(colNo, periodOf(r));
            String rk = rowKey(r);
            Map<String, Object> row = rowMap.computeIfAbsent(rk, k -> metaRow(r, sheetKind));
            String periodKind = str(r.get("PeriodKind"));
            boolean weekCell = "WEEK".equalsIgnoreCase(periodKind);
            if (KIND_DETAIL.equals(sheetKind) && !weekCell) {
                continue;
            }
            Object val = r.get("CellValue");
            if (val != null) {
                row.put(periodField(colNo),
                        KIND_YIELD.equals(sheetKind) ? formatPercent(val) : formatNum(val));
            }
            String note = str(r.get("NoteText"));
            if (!note.isEmpty()) {
                @SuppressWarnings("unchecked")
                Map<String, String> notes = (Map<String, String>) row.computeIfAbsent("notes",
                        k -> new LinkedHashMap<String, String>());
                notes.put(periodField(colNo), note);
            }
        }
        List<Map<String, Object>> periodColumns;
        if (periodColumnsPreset != null && !periodColumnsPreset.isEmpty()) {
            periodColumns = periodColumnsPreset;
        } else {
            periodColumns = new ArrayList<>();
            for (PeriodCol pc : periodMap.values()) {
                periodColumns.add(periodColToMap(pc));
            }
        }
        List<Map<String, Object>> rows = new ArrayList<>(rowMap.values());
        rows.sort(Comparator.comparingInt(r -> intVal(r.get("rowNo"))));
        if (KIND_DETAIL.equals(sheetKind)) {
            carryDetailIdentity(rows);
            PpDetailProcessSub.clearOnNonPlanOutputRows(rows);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("fixedColumns", fixedCols);
        out.put("periodColumns", periodColumns);
        out.put("rows", rows);
        out.put("rowCount", rows.size());
        out.put("sheetKind", sheetKind);
        if (KIND_YIELD.equals(sheetKind)) {
            out.put("valueFormat", "percent");
        }
        return out;
    }

    /** 个人良率 Tab：库内无行时，按本人投产明细补项目+制程占位行（与 Excel 模板一致，可网页填数）。 */
    @SuppressWarnings("unchecked")
    private void supplementPersonalYieldFromDetail(Map<String, Object> grid, String uploadUser, String versionNo,
                                                   String restrictPc) {
        Object offObj = grid.get("rowOffset");
        int offset = offObj instanceof Number ? ((Number) offObj).intValue() : 0;
        if (offset > 0) {
            return;
        }
        List<Map<String, Object>> rows = (List<Map<String, Object>>) grid.get("rows");
        if (rows == null) {
            rows = new ArrayList<>();
            grid.put("rows", rows);
        }
        java.util.Set<String> haveKeys = new java.util.LinkedHashSet<>();
        for (Map<String, Object> r : rows) {
            haveKeys.add(PpProjectLineCanon.projectProcessKey(r));
        }
        StringBuilder sql = new StringBuilder(
                "SELECT DISTINCT RowNo, JoinColB, Item, PC, ProductFamily, PM, ProjectName, ProjectCode, BatchQty, "
                        + "LineType, ProcessStage, ProcessSub FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=?");
        List<Object> args = new ArrayList<>();
        args.add(uploadUser);
        args.add(versionNo);
        appendPcFilter(sql, args, restrictPc);
        sql.append(" ORDER BY RowNo");
        List<Map<String, Object>> detailMeta = jdbc.queryForList(sql.toString(), args.toArray());
        if (detailMeta.isEmpty()) {
            return;
        }
        Map<String, Map<String, Object>> canon = PpProjectLineCanon.index(detailMeta);
        int added = 0;
        for (Map<String, Object> line : canon.values()) {
            String key = PpProjectLineCanon.projectProcessKey(line);
            if (haveKeys.contains(key)) {
                continue;
            }
            rows.add(metaRow(line, KIND_YIELD));
            haveKeys.add(key);
            added++;
        }
        if (added <= 0) {
            return;
        }
        rows.sort(Comparator.comparingInt(r -> intVal(r.get("rowNo"))));
        Object totalObj = grid.get("totalRowCount");
        int total = totalObj instanceof Number ? ((Number) totalObj).intValue() : rows.size() - added;
        grid.put("totalRowCount", total + added);
        grid.put("hasMoreRows", Boolean.FALSE);
    }

    /** 按项目+制程把库内良率周格合并到网格行（个人占位行也能显示已导入的良率）。 */
    @SuppressWarnings("unchecked")
    private void mergeYieldWeekCellsOntoRows(Map<String, Object> grid, String uploadUser, String versionNo,
                                             String restrictPc) {
        if (grid == null || !KIND_YIELD.equals(str(grid.get("sheetKind")))) {
            return;
        }
        List<Map<String, Object>> rows = (List<Map<String, Object>>) grid.get("rows");
        if (rows == null || rows.isEmpty()) {
            return;
        }
        Map<String, Map<String, Object>> byProject = new LinkedHashMap<>();
        Map<String, Map<String, Object>> byNameCode = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            byProject.putIfAbsent(PpProjectLineCanon.projectProcessKey(row), row);
            byNameCode.putIfAbsent(projectNameCodeKey(row), row);
        }
        java.util.Set<String> detailNames = null;
        java.util.Set<String> detailCodes = null;
        if (restrictPc != null && !restrictPc.trim().isEmpty()) {
            detailNames = PpPlanScope.detailProjectNamesForPc(jdbc, uploadUser, versionNo, restrictPc);
            detailCodes = PpPlanScope.detailProjectCodesForPc(jdbc, uploadUser, versionNo, restrictPc);
        }
        String sql = "SELECT PC, ProjectName, ProjectCode, ProcessStage, LineType, PeriodColNo, PeriodKind, "
                + "PeriodDate, YieldValue FROM dbo.PP_Yield WHERE UploadUser=? AND VersionNo=? "
                + "AND PeriodKind='WEEK' AND YieldValue IS NOT NULL";
        List<Map<String, Object>> hits = jdbc.queryForList(sql, uploadUser, versionNo);
        if (hits.isEmpty()) {
            return;
        }
        PpVersionPeriodLayout.Context layout = PpVersionPeriodLayout.fromVersion(versionNo);
        Map<String, Integer> lineRank = new java.util.HashMap<>();
        for (Map<String, Object> hit : hits) {
            if (restrictPc != null && !restrictPc.trim().isEmpty()
                    && !PpPlanScope.yieldRowVisible(restrictPc, hit.get("PC"), hit.get("ProjectName"),
                    hit.get("ProjectCode"), detailNames, detailCodes)) {
                continue;
            }
            java.time.LocalDate d = toLocalDate(hit.get("PeriodDate"));
            BigDecimal y = toDecimal(hit.get("YieldValue"));
            if (y == null) {
                continue;
            }
            int colNo = resolvePeriodColNo(hit, KIND_YIELD, layout);
            if (colNo <= 0) {
                continue;
            }
            String field = periodField(colNo);
            int score = yieldLineRank(str(hit.get("LineType")));
            Map<String, Object> target = byProject.get(PpProjectLineCanon.projectProcessKey(hit));
            if (target == null) {
                target = byNameCode.get(projectNameCodeKey(hit));
            }
            if (target == null) {
                continue;
            }
            String rk = PpProjectLineCanon.projectProcessKey(target) + "|" + field;
            Integer prev = lineRank.get(rk);
            if (prev != null && score < prev) {
                continue;
            }
            lineRank.put(rk, score);
            target.put(field, formatPercent(y));
        }
    }

    /** 当前页项目的良率，供网页按制程周期把 Plan Input 联动到 Plan Output。 */
    @SuppressWarnings("unchecked")
    private void attachDetailYields(Map<String, Object> grid, String uploadUser, String versionNo,
                                    String restrictPc) {
        Map<String, String> rates = new LinkedHashMap<>();
        grid.put("yieldRates", rates);
        java.util.Set<String> names = new java.util.LinkedHashSet<>();
        java.util.Set<String> codes = new java.util.LinkedHashSet<>();
        if (restrictPc != null && !restrictPc.trim().isEmpty()) {
            names.addAll(PpPlanScope.detailProjectNamesForPc(jdbc, uploadUser, versionNo, restrictPc));
            codes.addAll(PpPlanScope.detailProjectCodesForPc(jdbc, uploadUser, versionNo, restrictPc));
        }
        Object rowsObj = grid.get("rows");
        if (rowsObj instanceof List) {
            for (Object o : (List<?>) rowsObj) {
                if (!(o instanceof Map)) {
                    continue;
                }
                Map<String, Object> row = (Map<String, Object>) o;
                String name = str(row.get("ProjectName"));
                if (!name.isEmpty()) {
                    names.add(name);
                }
                String code = str(row.get("ProjectCode"));
                if (!code.isEmpty()) {
                    codes.add(code);
                }
            }
        }
        String sql = "SELECT PC, ProjectName, ProjectCode, BatchQty, ProcessStage, LineType, PeriodDate, "
                + "YieldValue FROM dbo.PP_Yield WHERE UploadUser=? AND VersionNo=? AND PeriodKind='WEEK'";
        List<Map<String, Object>> hits = jdbc.queryForList(sql, uploadUser, versionNo);
        Map<String, Integer> rank = new java.util.HashMap<>();
        for (Map<String, Object> row : hits) {
            if (restrictPc != null && !restrictPc.trim().isEmpty()) {
                if (!PpPlanScope.yieldRowVisible(restrictPc, row.get("PC"), row.get("ProjectName"),
                        row.get("ProjectCode"), names, codes)) {
                    continue;
                }
            } else if (!yieldHitOnPage(row, names, codes)) {
                continue;
            }
            java.time.LocalDate d = toLocalDate(row.get("PeriodDate"));
            BigDecimal y = toDecimal(row.get("YieldValue"));
            if (d == null || y == null) {
                continue;
            }
            putYieldRate(rates, rank, PpYieldMatch.rateKey(row, d), y, str(row.get("LineType")));
            String pn = str(row.get("ProjectName"));
            if (!pn.isEmpty()) {
                putYieldRate(rates, rank, "B:" + pn + "|" + d, y, str(row.get("LineType")));
            }
        }
    }

    private static boolean yieldHitOnPage(Map<String, Object> row, java.util.Set<String> names,
                                          java.util.Set<String> codes) {
        if (names.isEmpty() && codes.isEmpty()) {
            return false;
        }
        String pn = str(row.get("ProjectName"));
        if (!pn.isEmpty() && names.contains(pn)) {
            return true;
        }
        String code = str(row.get("ProjectCode"));
        if (!code.isEmpty()) {
            for (String c : codes) {
                if (code.equalsIgnoreCase(c)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void putYieldRate(Map<String, String> rates, Map<String, Integer> rank, String key,
                                     BigDecimal y, String lineType) {
        if (key.isEmpty()) {
            return;
        }
        int score = yieldLineRank(lineType);
        Integer prev = rank.get(key);
        if (prev == null || score >= prev) {
            rank.put(key, score);
            rates.put(key, y.stripTrailingZeros().toPlainString());
        }
    }

    private static String projectNameCodeKey(Map<String, Object> row) {
        return PpPlanScope.normalizeName(str(row.get("ProjectName"))) + "|"
                + PpPlanScope.normalizeName(str(row.get("ProjectCode")));
    }

    private static void appendInList(StringBuilder sql, List<Object> args, java.util.Collection<String> values) {
        int n = 0;
        for (String v : values) {
            if (n++ > 0) {
                sql.append(',');
            }
            sql.append('?');
            args.add(v);
        }
    }

    private static int yieldLineRank(String lineType) {
        String s = lineType == null ? "" : lineType.toLowerCase(Locale.ROOT);
        if (s.contains("mfg")) {
            return 2;
        }
        if (s.contains("lab")) {
            return 1;
        }
        return 0;
    }

    private static Map<String, Object> metaRow(Map<String, Object> r, String sheetKind) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("rowNo", intVal(r.get("RowNo")));
        m.put("PC", str(r.get("PC")));
        m.put("ProductFamily", str(r.get("ProductFamily")));
        m.put("PM", str(r.get("PM")));
        m.put("ProjectName", str(r.get("ProjectName")));
        m.put("ProjectCode", str(r.get("ProjectCode")));
        m.put("JoinColB", str(r.get("JoinColB")));
        m.put("BatchQty", PpFactoryField.excelText(r.get("BatchQty")));
        m.put("LineType", str(r.get("LineType")));
        m.put("ProcessStage", str(r.get("ProcessStage")));
        m.put("ProcessSub", str(r.get("ProcessSub")));
        if (KIND_DETAIL.equals(sheetKind)) {
            m.put("PriorityLevel", str(r.get("PriorityLevel")));
        }
        m.put("Item", str(r.get("Item")));
        return m;
    }

    private static List<Map<String, Object>> betaFixedColumns() {
        return fixedColumns(false, false);
    }

    private static List<Map<String, Object>> yieldFixedColumns() {
        return fixedColumns(false, true);
    }

    private static List<Map<String, Object>> detailFixedColumns() {
        return fixedColumns(false, false);
    }

    /** 网页不展示 A~D「联结列」（Excel 内公式/索引用，导出仍保留）。 */
    private static List<Map<String, Object>> fixedColumns(boolean join, boolean hidePriority) {
        List<Map<String, Object>> cols = new ArrayList<>();
        if (join) {
            addCol(cols, "joinA", "联结A", 80);
            addCol(cols, "joinB", "联结B", 80);
            addCol(cols, "joinC", "联结C", 80);
            addCol(cols, "joinD", "联结D", 80);
        }
        addCol(cols, "PC", "PC", 56);
        addCol(cols, "ProductFamily", "产品组", 64);
        addCol(cols, "PM", "PM", 80);
        addCol(cols, "ProjectName", "项目名称", 160);
        addCol(cols, "ProjectCode", "项目代码", 72);
        addCol(cols, "BatchQty", "厂区", 72);
        addCol(cols, "LineType", "线别", 80);
        addCol(cols, "ProcessStage", "制程", 80);
        addCol(cols, "ProcessSub", "制程周期", 56);
        if (!hidePriority) {
            addCol(cols, "PriorityLevel", "优先级", 56);
        }
        addCol(cols, "Item", "Item", 100);
        return cols;
    }

    private static int diffMetaColWidth(String key) {
        if ("ProjectName".equals(key)) {
            return 112;
        }
        if ("ProjectCode".equals(key)) {
            return 72;
        }
        if ("ProductFamily".equals(key)) {
            return 72;
        }
        if ("ProcessStage".equals(key) || "LineType".equals(key)) {
            return 64;
        }
        if ("Item".equals(key)) {
            return 80;
        }
        if ("PC".equals(key)) {
            return 56;
        }
        return 52;
    }

    private static void addCol(List<Map<String, Object>> cols, String key, String label, int width) {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("key", key);
        c.put("label", label);
        c.put("width", width);
        cols.add(c);
    }

    private List<String> distinctProjectTypes(String uploadUser, String versionNo, String restrictPc) {
        StringBuilder sql = new StringBuilder(
                "SELECT DISTINCT ProjectType FROM dbo.PP_BetaRamp WHERE UploadUser=? AND VersionNo=?");
        List<Object> args = new ArrayList<>();
        args.add(uploadUser);
        args.add(versionNo);
        appendPcFilter(sql, args, restrictPc);
        sql.append(" ORDER BY ProjectType");
        List<Map<String, Object>> rows = jdbc.queryForList(sql.toString(), args.toArray());
        List<String> out = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            String pt = str(r.get("ProjectType"));
            if (!pt.isEmpty()) {
                out.add(pt);
            }
        }
        return out;
    }

    private boolean hasRows(String kind, String uploadUser, String versionNo, String restrictPc, String projectType) {
        String table = KIND_BETA.equals(kind) ? "PP_BetaRamp" : (KIND_YIELD.equals(kind) ? "PP_Yield" : "PP_ProdDetail");
        StringBuilder sql = new StringBuilder(
                "SELECT COUNT(1) FROM dbo." + table + " WHERE UploadUser=? AND VersionNo=?");
        List<Object> args = new ArrayList<>();
        args.add(uploadUser);
        args.add(versionNo);
        appendPcFilterForKind(sql, args, kind, restrictPc, uploadUser, versionNo, jdbc);
        if (KIND_BETA.equals(kind) && projectType != null) {
            sql.append(" AND ProjectType=?");
            args.add(projectType);
        }
        Integer n = jdbc.queryForObject(sql.toString(), Integer.class, args.toArray());
        return n != null && n > 0;
    }

    private int countDistinctLines(String kind, String uploadUser, String versionNo, String restrictPc,
                                   String projectType, String keyword) {
        String table = tableForKind(kind);
        StringBuilder sql = new StringBuilder("SELECT COUNT(1) FROM (SELECT DISTINCT RowNo, Item FROM dbo.")
                .append(table).append(" WHERE UploadUser=? AND VersionNo=?");
        List<Object> args = new ArrayList<>();
        args.add(uploadUser);
        args.add(versionNo);
        appendScopeFilters(kind, sql, args, uploadUser, versionNo, restrictPc, projectType, jdbc);
        appendTextSearch(sql, args, keyword);
        sql.append(") d");
        Integer n = jdbc.queryForObject(sql.toString(), Integer.class, args.toArray());
        return n == null ? 0 : n;
    }

    private List<LineKey> pageDistinctLines(String kind, String uploadUser, String versionNo, String restrictPc,
                                             String projectType, int offset, int limit, String keyword) {
        if (limit <= 0) {
            return Collections.emptyList();
        }
        String table = tableForKind(kind);
        StringBuilder sql = new StringBuilder("SELECT RowNo, Item FROM (SELECT DISTINCT RowNo, Item FROM dbo.")
                .append(table).append(" WHERE UploadUser=? AND VersionNo=?");
        List<Object> args = new ArrayList<>();
        args.add(uploadUser);
        args.add(versionNo);
        appendScopeFilters(kind, sql, args, uploadUser, versionNo, restrictPc, projectType, jdbc);
        appendTextSearch(sql, args, keyword);
        sql.append(") d ORDER BY RowNo, Item OFFSET ? ROWS FETCH NEXT ? ROWS ONLY");
        args.add(offset);
        args.add(limit);
        List<Map<String, Object>> rows = jdbc.queryForList(sql.toString(), args.toArray());
        List<LineKey> out = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            out.add(new LineKey(intVal(r.get("RowNo")), str(r.get("Item"))));
        }
        return out;
    }

    private List<Map<String, Object>> queryPeriodColumnDefs(String kind, String uploadUser, String versionNo,
                                                            String restrictPc, String projectType) {
        String table = tableForKind(kind);
        StringBuilder sql = new StringBuilder(
                "SELECT DISTINCT PeriodColNo, PeriodKind, PeriodLabel, PeriodDate FROM dbo." + table
                        + " WHERE UploadUser=? AND VersionNo=?");
        List<Object> args = new ArrayList<>();
        args.add(uploadUser);
        args.add(versionNo);
        appendScopeFilters(kind, sql, args, uploadUser, versionNo, restrictPc, projectType, jdbc);
        sql.append(" ORDER BY PeriodColNo");
        List<Map<String, Object>> rows = jdbc.queryForList(sql.toString(), args.toArray());
        Map<Integer, Map<String, Object>> byCol = new TreeMap<>();
        for (Map<String, Object> r : rows) {
            int colNo = intVal(r.get("PeriodColNo"));
            Map<String, Object> prev = byCol.get(colNo);
            if (prev == null || betterPeriodMeta(r, prev)) {
                byCol.put(colNo, r);
            }
        }
        if (KIND_DETAIL.equals(kind)) {
            return PpVersionPeriodLayout.fromVersion(versionNo).detailPeriodColumns();
        }
        if (KIND_YIELD.equals(kind)) {
            return PpVersionPeriodLayout.fromVersion(versionNo).yieldPeriodColumns();
        }
        List<Map<String, Object>> cols = new ArrayList<>();
        for (Map<String, Object> r : byCol.values()) {
            cols.add(periodColToMap(periodOf(r)));
        }
        return cols;
    }

    private static int resolvePeriodColNo(Map<String, Object> r, String sheetKind,
                                          PpVersionPeriodLayout.Context layout) {
        if (!KIND_DETAIL.equals(sheetKind) && !KIND_YIELD.equals(sheetKind)) {
            return intVal(r.get("PeriodColNo"));
        }
        String kind = str(r.get("PeriodKind")).toUpperCase(Locale.ROOT);
        String label = str(r.get("PeriodLabel"));
        LocalDate week = weekDateOfRawPeriod(r);
        if (week != null) {
            int canon = layout.resolveWeekColNo(week);
            if (canon > 0) {
                return canon;
            }
        }
        if (KIND_DETAIL.equals(sheetKind)) {
            if (isYearTotalLabel(kind, label)) {
                int y = yearOfTotalLabel(label);
                int canon = PpFixedPeriodLayout.colNoForYearTotal(y, layout.baseYear);
                if (canon > 0) {
                    return canon;
                }
            }
            if (isMonthBandLabel(kind, label)) {
                int canon = PpFixedPeriodLayout.colNoForMonthBand(label, layout.baseYear, layout.prependPriorDec22);
                if (canon > 0) {
                    return canon;
                }
            }
        }
        return intVal(r.get("PeriodColNo"));
    }

    /** 同一 PeriodColNo 多条时，优先带 yyyy/m/d 表头的周列定义。 */
    private static boolean betterPeriodMeta(Map<String, Object> row, Map<String, Object> prev) {
        LocalDate d = parseLabelWeekDate(str(row.get("PeriodLabel")));
        if (d != null) {
            return parseLabelWeekDate(str(prev.get("PeriodLabel"))) == null;
        }
        return false;
    }

    private static Map<String, Object> periodColToMap(PeriodCol pc) {
        Map<String, Object> col = new LinkedHashMap<>();
        col.put("key", periodField(pc.colNo));
        col.put("label", pc.label);
        col.put("kind", pc.kind);
        if (pc.periodDate != null) {
            col.put("periodDate", pc.periodDate.toString());
        }
        return col;
    }

    /** 项目、代码、厂区、PC 等列包含关键字即命中。厂区转成文字再比，避免数字列参与 LIKE。 */
    private static void appendTextSearch(StringBuilder sql, List<Object> args, String keyword) {
        if (keyword == null || keyword.trim().isEmpty()) {
            return;
        }
        String q = keyword.trim();
        if (q.length() > 80) {
            q = q.substring(0, 80);
        }
        String[] cols = {"PC", "ProductFamily", "PM", "ProjectName", "ProjectCode", "BatchQty", "LineType",
                "ProcessStage", "ProcessSub", "Item"};
        sql.append(" AND (CHARINDEX(?, CONCAT(");
        for (int i = 0; i < cols.length; i++) {
            if (i > 0) {
                sql.append(", N'|', ");
            }
            sql.append("ISNULL(CONVERT(NVARCHAR(300), ").append(cols[i]).append("), N'')");
        }
        sql.append(")) > 0 OR (LEN(LTRIM(RTRIM(ISNULL(PC, N'')))) >= 2 AND LOWER(?) LIKE N'%' + ");
        sql.append("REPLACE(REPLACE(REPLACE(LOWER(LTRIM(RTRIM(PC))), N'[', N'[[]'), N'%', N'[%]'), N'_', N'[_]')))");
        args.add(q);
        args.add(q);
    }

    private static void appendScopeFilters(String kind, StringBuilder sql, List<Object> args, String uploadUser,
                                           String versionNo, String restrictPc, String projectType,
                                           org.springframework.jdbc.core.JdbcTemplate jdbc) {
        appendPcFilterForKind(sql, args, kind, restrictPc, uploadUser, versionNo, jdbc);
        if (KIND_BETA.equals(kind) && projectType != null) {
            sql.append(" AND ProjectType=?");
            args.add(projectType);
        }
    }

    private static void appendLinePageFilter(StringBuilder sql, List<Object> args, List<LineKey> linePage) {
        if (linePage == null || linePage.isEmpty()) {
            if (linePage != null) {
                sql.append(" AND 1=0");
            }
            return;
        }
        sql.append(" AND (");
        for (int i = 0; i < linePage.size(); i++) {
            if (i > 0) {
                sql.append(" OR ");
            }
            sql.append("(RowNo=? AND Item=?)");
            LineKey lk = linePage.get(i);
            args.add(lk.rowNo);
            args.add(lk.item);
        }
        sql.append(")");
    }

    private static String tableForKind(String kind) {
        if (KIND_BETA.equals(kind)) {
            return "PP_BetaRamp";
        }
        if (KIND_YIELD.equals(kind)) {
            return "PP_Yield";
        }
        return "PP_ProdDetail";
    }

    private static void appendPcFilterForKind(StringBuilder sql, List<Object> args, String kind, String restrictPc,
                                              String uploadUser, String versionNo,
                                              org.springframework.jdbc.core.JdbcTemplate jdbc) {
        if (KIND_DETAIL.equals(kind)) {
            appendPcFilter(sql, args, restrictPc);
            return;
        }
        if (KIND_YIELD.equals(kind)) {
            PpPlanScope.appendYieldPcScope(sql, args, jdbc, uploadUser, versionNo, restrictPc);
            return;
        }
        if (KIND_BETA.equals(kind)) {
            appendPcFilter(sql, args, restrictPc);
        }
    }

    private static void appendPcFilter(StringBuilder sql, List<Object> args, String restrictPc) {
        if (restrictPc == null) {
            return;
        }
        if (restrictPc.isEmpty()) {
            sql.append(" AND 1=0");
            return;
        }
        sql.append(" AND ").append(PpPlanScope.PC_MATCH_SQL);
        PpPlanScope.addPcMatchArgs(args, restrictPc);
    }

    private static String tabKey(String kind, String projectType) {
        if (KIND_BETA.equals(kind)) {
            return KIND_BETA + ":" + projectType;
        }
        return kind;
    }

    private static boolean isBetaRampName(String name) {
        if (name == null) {
            return false;
        }
        String s = name.toLowerCase(java.util.Locale.ROOT);
        return s.contains("beta") && s.contains("ramp");
    }

    private static String displayProjectSheetName(String projectType) {
        if (projectType == null || projectType.isEmpty()) {
            return "项目类型";
        }
        if (projectType.contains("项目")) {
            return projectType;
        }
        return projectType + "项目";
    }

    private static ParsedKey parseKey(String sheetKey) {
        if (sheetKey == null || sheetKey.trim().isEmpty()) {
            throw new IllegalArgumentException("缺少 sheetKey");
        }
        String k = sheetKey.trim();
        if (KIND_YIELD.equals(k) || KIND_DETAIL.equals(k) || KIND_ACHIEVEMENT.equals(k) || KIND_DIFF.equals(k)) {
            ParsedKey p = new ParsedKey();
            p.kind = k;
            return p;
        }
        if (k.startsWith(KIND_BETA + ":")) {
            ParsedKey p = new ParsedKey();
            p.kind = KIND_BETA;
            p.projectType = k.substring((KIND_BETA + ":").length());
            return p;
        }
        throw new IllegalArgumentException("无效 sheetKey：" + sheetKey);
    }

    private static String rowKey(Map<String, Object> r) {
        return intVal(r.get("RowNo")) + "|" + str(r.get("Item"));
    }

    private static String periodField(int colNo) {
        return "p" + colNo;
    }

    /** 合并行在库里常只有首行有 PC/项目等，向下补齐后再展示/联动。 */
    private static void carryDetailIdentity(List<Map<String, Object>> rows) {
        PpDetailMetaCarry.fillList(rows);
    }

    private static PeriodCol periodOf(Map<String, Object> r) {
        PeriodCol pc = new PeriodCol();
        pc.colNo = intVal(r.get("PeriodColNo"));
        pc.kind = str(r.get("PeriodKind"));
        String label = str(r.get("PeriodLabel"));
        if (label.isEmpty()) {
            LocalDate d = toLocalDate(r.get("PeriodDate"));
            if (d != null) {
                label = PpPeriodHeader.formatWeekLabel(d);
            } else {
                label = "列" + pc.colNo;
            }
        }
        pc.label = label;
        LocalDate fromLabel = parseLabelWeekDate(label);
        LocalDate stored = toLocalDate(r.get("PeriodDate"));
        if (fromLabel != null) {
            pc.periodDate = fromLabel;
        } else {
            pc.periodDate = stored;
        }
        return pc;
    }

    private static LocalDate parseLabelWeekDate(String label) {
        return PpPeriodHeader.parseWeekLabel(label);
    }

    /**
     * 2026 Total 等：对该自然年全部周列求和（与折叠/可见列无关），与导出 SUM 周段一致。
     */
    private static void applyDetailPeriodRollups(List<Map<String, Object>> rows,
                                                 List<Map<String, Object>> periodCols,
                                                 List<Map<String, Object>> raw) {
        if (rows.isEmpty()) {
            return;
        }
        Map<Integer, LocalDate> weekByCol = new TreeMap<>();
        List<int[]> yearTotals = new ArrayList<>();
        List<int[]> monthTargets = new ArrayList<>();
        for (Map<String, Object> col : periodCols) {
            int colNo = colNoFromPeriodKey(str(col.get("key")));
            if (colNo < 0) {
                continue;
            }
            String kind = str(col.get("kind")).toUpperCase(Locale.ROOT);
            String label = str(col.get("label"));
            LocalDate weekDate = weekDateOfPeriodCol(col);
            if (isDetailWeekColumn(kind, label, weekDate)) {
                if (weekDate != null) {
                    weekByCol.put(colNo, weekDate);
                }
                continue;
            }
            if (isYearTotalLabel(kind, label)) {
                yearTotals.add(new int[] { colNo, yearOfTotalLabel(label) });
            } else if (isMonthBandLabel(kind, label)) {
                int month = monthFromLabel(label);
                int bandYear = yearFromMonthBandLabel(label);
                monthTargets.add(new int[] { colNo, month, bandYear });
            }
        }
        for (Map<String, Object> r : raw) {
            if (!"WEEK".equalsIgnoreCase(str(r.get("PeriodKind")))) {
                continue;
            }
            int colNo = intVal(r.get("PeriodColNo"));
            LocalDate d = weekDateOfRawPeriod(r);
            if (d != null) {
                weekByCol.put(colNo, d);
            }
        }
        for (Map<String, Object> row : rows) {
            for (int[] yt : yearTotals) {
                int year = yt[1];
                if (year <= 0) {
                    continue;
                }
                BigDecimal sum = sumWeekValues(row, weekByCol, year, 0);
                row.put(periodField(yt[0]), sum != null ? formatNum(sum) : "-");
            }
            for (int[] mt : monthTargets) {
                int month = mt[1];
                int bandYear = mt.length > 2 ? mt[2] : 0;
                if (month <= 0) {
                    continue;
                }
                BigDecimal sum = sumWeekValues(row, weekByCol, bandYear, month);
                row.put(periodField(mt[0]), sum != null ? formatNum(sum) : "-");
            }
        }
    }

    private static LocalDate weekDateOfPeriodCol(Map<String, Object> col) {
        LocalDate fromLabel = parseLabelWeekDate(str(col.get("label")));
        LocalDate stored = toLocalDate(col.get("periodDate"));
        if (fromLabel != null) {
            return fromLabel;
        }
        return stored;
    }

    private static LocalDate weekDateOfRawPeriod(Map<String, Object> r) {
        LocalDate fromLabel = parseLabelWeekDate(str(r.get("PeriodLabel")));
        if (fromLabel != null) {
            return fromLabel;
        }
        return toLocalDate(r.get("PeriodDate"));
    }

    private static boolean isDetailWeekColumn(String kind, String label, LocalDate weekDate) {
        if (isYearTotalLabel(kind, label) || isMonthBandLabel(kind, label)) {
            return false;
        }
        if ("WEEK".equals(kind)) {
            return true;
        }
        return weekDate != null || parseLabelWeekDate(label) != null;
    }

    private static boolean isYearTotalLabel(String kind, String label) {
        if ("YEAR_TOTAL".equals(kind)) {
            return true;
        }
        return java.util.regex.Pattern.compile(".*total.*", java.util.regex.Pattern.CASE_INSENSITIVE)
                .matcher(label).matches();
    }

    private static boolean isMonthBandLabel(String kind, String label) {
        if ("MONTH".equals(kind)) {
            return true;
        }
        if (label == null) {
            return false;
        }
        String t = label.trim();
        if (java.util.regex.Pattern.compile("^\\s*(\\d{1,2})\\s*月\\s*$").matcher(t).matches()) {
            return true;
        }
        return java.util.regex.Pattern.compile("(?i)^(JAN|FEB|MAR|APR|MAY|JUN|JUL|AUG|SEP|OCT|NOV|DEC)-\\d{2}\\s*$")
                .matcher(t).matches();
    }

    private static int yearOfTotalLabel(String label) {
        if (label == null) {
            return 0;
        }
        java.util.regex.Matcher full = java.util.regex.Pattern.compile("(20\\d{2})").matcher(label);
        if (full.find()) {
            return Integer.parseInt(full.group(1));
        }
        java.util.regex.Matcher y = java.util.regex.Pattern.compile("(?i)y(\\d{2})").matcher(label);
        if (y.find()) {
            return 2000 + Integer.parseInt(y.group(1));
        }
        return 0;
    }

    private static int monthFromLabel(String label) {
        return PpFixedPeriodLayout.monthIndexFromBandLabel(label == null ? "" : label.trim());
    }

    private static int yearFromMonthBandLabel(String label) {
        return PpFixedPeriodLayout.yearFromBandLabel(label == null ? "" : label.trim());
    }

    private static int colNoFromPeriodKey(String key) {
        if (key == null || !key.startsWith("p")) {
            return -1;
        }
        try {
            return Integer.parseInt(key.substring(1));
        } catch (NumberFormatException ex) {
            return -1;
        }
    }

    private static BigDecimal sumWeekValues(Map<String, Object> row, Map<Integer, LocalDate> weekByCol,
                                            int year, int month) {
        BigDecimal sum = BigDecimal.ZERO;
        boolean any = false;
        for (Map.Entry<Integer, LocalDate> e : weekByCol.entrySet()) {
            LocalDate d = e.getValue();
            if (year > 0 && d.getYear() != year) {
                continue;
            }
            if (month > 0 && d.getMonthValue() != month) {
                continue;
            }
            BigDecimal v = parseQty(row.get(periodField(e.getKey())));
            if (v != null) {
                sum = sum.add(v);
                any = true;
            }
        }
        return any ? sum : null;
    }

    private static BigDecimal parseQty(Object raw) {
        if (raw == null) {
            return null;
        }
        String t = String.valueOf(raw).trim().replace(",", "");
        if (t.isEmpty() || "-".equals(t)) {
            return null;
        }
        try {
            return new BigDecimal(t);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static int intVal(Object o) {
        if (o instanceof Number) {
            return ((Number) o).intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(o));
        } catch (Exception e) {
            return 0;
        }
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static String formatNum(Object o) {
        BigDecimal b = toDecimal(o);
        if (b == null) {
            return o == null ? "" : String.valueOf(o);
        }
        if (b.compareTo(BigDecimal.ZERO) == 0) {
            return "-";
        }
        b = b.stripTrailingZeros();
        boolean neg = b.signum() < 0;
        String plain = b.abs().toPlainString();
        int dot = plain.indexOf('.');
        String intPart = dot < 0 ? plain : plain.substring(0, dot);
        String frac = dot < 0 ? "" : plain.substring(dot);
        StringBuilder grouped = new StringBuilder();
        for (int i = 0; i < intPart.length(); i++) {
            if (i > 0 && (intPart.length() - i) % 3 == 0) {
                grouped.append(',');
            }
            grouped.append(intPart.charAt(i));
        }
        return (neg ? "-" : "") + grouped + frac;
    }

    /** Excel 良率多为 0~1 小数；已是 95 这类则直接加 %。 */
    private static String formatPercent(Object o) {
        BigDecimal b = toDecimal(o);
        if (b == null) {
            return "";
        }
        if (b.compareTo(BigDecimal.ZERO) == 0) {
            return "0%";
        }
        BigDecimal display = b.abs().compareTo(BigDecimal.ONE) <= 0 ? b.multiply(BigDecimal.valueOf(100)) : b;
        return display.stripTrailingZeros().toPlainString() + "%";
    }

    private static BigDecimal toDecimal(Object o) {
        if (o == null) {
            return null;
        }
        if (o instanceof BigDecimal) {
            return (BigDecimal) o;
        }
        if (o instanceof Number) {
            return BigDecimal.valueOf(((Number) o).doubleValue());
        }
        String t = String.valueOf(o).trim().replace("%", "").replace(",", "");
        if (t.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(t);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static LocalDate toLocalDate(Object o) {
        if (o instanceof LocalDate) {
            return (LocalDate) o;
        }
        if (o instanceof Date) {
            return ((Date) o).toLocalDate();
        }
        if (o instanceof String) {
            String s = ((String) o).trim();
            if (s.length() >= 10) {
                try {
                    return LocalDate.parse(s.substring(0, 10));
                } catch (RuntimeException ignored) {
                    return null;
                }
            }
        }
        return null;
    }

    private static final class ParsedKey {
        String kind;
        String projectType;
    }

    private static final class PeriodCol {
        int colNo;
        String kind;
        String label;
        LocalDate periodDate;
    }

    private static final class LineKey {
        final int rowNo;
        final String item;

        LineKey(int rowNo, String item) {
            this.rowNo = rowNo;
            this.item = item == null ? "" : item;
        }
    }
}
