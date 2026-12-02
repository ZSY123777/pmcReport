package com.pva.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.pva.feishu.FeishuSheetClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 到料计划（RD瓶颈汇总）= 飞书在线表格。
 *
 * <p>规则：
 * <ul>
 *   <li>第 8 行标题，第 9 行起数据；A~T 固定列，U 起时间列。</li>
 *   <li>C 列 = 采购。普通登录人只能看到并修改自己名下的行。</li>
 *   <li>管理员（{@link #ADMINS}）可看全部、可改任何格。</li>
 *   <li>筛选在后端完成，前端拿不到别人的行。</li>
 * </ul>
 */
@Service
public class ArrivalPlanSheetService {

    private static final Logger log = LoggerFactory.getLogger(ArrivalPlanSheetService.class);

    /** 可看全部 / 可编辑任意行的管理员。 */
    static final List<String> ADMINS = List.of("赵永晓", "王月娟", "孙静", "admin");

    /** 固定列表头（A~T）。 */
    static final List<String> FIXED_HEADERS = List.of(
            "项目", "类型", "采购", "制程", "料号", "版本", "描述", "供应商", "L/T",
            "量产+RD库存", "量产+RD审核中PRPO", "量产+RD执行中PO", "备注\n（风险等级，原因）",
            "机种类型（量产/RD/智禾）", "机种", "用量", "超领", "外协品料号", "外协品库存", "类型");

    static final int HEADER_ROW = 8;
    static final int DATA_START_ROW = 9;
    static final int PROJECT_COL_INDEX = 0; // A 项目
    static final int TYPE_COL_INDEX = 1;  // B 类型
    static final int OWNER_COL_INDEX = 2;   // C 列（0-based）
    static final int PROCESS_COL_INDEX = 3; // D 制程
    /** O 列机种：仅「到料计划*」行允许回写，避免盖公式行 */
    static final int MODEL_COL_INDEX = 14;
    /** N 列「机种类型」：新增行边框左区（仅竖线）截止于此列之前 */
    static final int MODEL_TYPE_COL_INDEX = 13;
    /** 与飞书 RD瓶颈（汇总）格线色一致（深灰，非默认浅灰 #7F7F7F） */
    static final String ARRIVAL_BORDER_COLOR = "#262626";
    /** U 列起为周/时间，插行边框至少铺到此处 */
    static final int INSERT_STYLE_MIN_COL_1 = 21;
    /** 右侧「类型」列（总缺口 / 订单缺口识别） */
    static final int GAP_TYPE_COL_INDEX = 19;
    static final int COL_B_TYPE_INDEX = 1;

    private final FeishuSheetClient client;

    @Value("${pva.arrival-plan-feishu.enabled:true}")
    private boolean enabled;

    @Value("${pva.arrival-plan-feishu.spreadsheet-token:}")
    private String spreadsheetToken;

    @Value("${pva.arrival-plan-feishu.sheet-id:}")
    private String sheetId;

  /** 浏览器打开在线表用的域名，与飞书企业域一致（如 zj-innolight.feishu.cn） */
  @Value("${pva.arrival-plan-feishu.sheet-web-base:https://zj-innolight.feishu.cn}")
  private String sheetWebBase;

    /** 默认关：用 {@link ArrivalPlanSheetStyleBuilder} 固定配色，不走飞书 xlsx 导出（避免加载等 1～2 分钟）。 */
    @Value("${pva.arrival-plan-feishu.style-export-enabled:false}")
    private boolean styleExportEnabled;

    private volatile long styleCacheAt;
    private volatile byte[] styleCacheXlsx;

    public ArrivalPlanSheetService(FeishuSheetClient client) {
        this.client = client;
    }

    public static String norm(String s) {
        return s == null ? "" : s.trim();
    }

    public static boolean isAdmin(String viewer) {
        String v = norm(viewer);
        if (v.isEmpty()) {
            return false;
        }
        for (String a : ADMINS) {
            if (a.equalsIgnoreCase(v)) {
                return true;
            }
        }
        return false;
    }

    /** 权限摘要。 */
    public Map<String, Object> scope(String viewer) {
        boolean admin = isAdmin(viewer);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("mc", norm(viewer));
        m.put("viewAll", admin);
        m.put("canEdit", true);
        m.put("enabled", enabled);
        m.put("label", admin
                ? norm(viewer) + " · 管理员（全部行可编辑）"
                : norm(viewer) + " · 仅本人（" + norm(viewer) + "）行");
        return m;
    }

    /**
     * 表数据：管理员全表；普通人只返回 C 列采购 = 本人的行（与飞书「采购-姓名」视图一致）。
     */
    public Map<String, Object> sheet(String viewer) throws Exception {
        requireConfigured();
        boolean admin = isAdmin(viewer);

        // 1) Sheet 元信息：合并 / 冻结 / 行列数
        JsonNode meta = client.sheetMeta(spreadsheetToken, sheetId);
        int rowCount = meta.path("grid_properties").path("row_count").asInt(1000);
        int colCount = meta.path("grid_properties").path("column_count").asInt(100);
        int frozenRow = meta.path("grid_properties").path("frozen_row_count").asInt(0);
        int frozenCol = meta.path("grid_properties").path("frozen_column_count").asInt(0);
        List<Map<String, Integer>> allMerges = parseMerges(meta.path("merges"));

        // 2) 完整表头（第 8 行整行）
        int maxCol = Math.min(colCount, 500);
        List<String> headers = readHeaderRow(maxCol);

        // 3) 全部数据行（第 9 行起，到最后一个非空行），同时取公式原文
        int lastRow = lastDataRow(rowCount);
        List<List<Object>> rows = new ArrayList<>();
        List<List<Object>> formulas = new ArrayList<>();
        List<Integer> rowNos = new ArrayList<>();
        if (lastRow >= DATA_START_ROW) {
            String range = sheetId + "!A" + DATA_START_ROW + ":" + colLetter(maxCol) + lastRow;
            FeishuSheetClient.SheetRange sr = client.readRangeWithFormula(spreadsheetToken, range);
            List<List<Object>> raw = sr.values;
            List<List<Object>> rawF = sr.formulas;
            for (int i = 0; i < raw.size(); i++) {
                List<Object> line = raw.get(i);
                if (isBlankRow(line)) {
                    continue;
                }
                List<Object> padded = new ArrayList<>(line);
                while (padded.size() < headers.size()) {
                    padded.add(null);
                }
                List<Object> fLine = i < rawF.size() ? rawF.get(i) : List.of();
                List<Object> fPadded = new ArrayList<>(fLine);
                while (fPadded.size() < headers.size()) {
                    fPadded.add(null);
                }
                rows.add(padded);
                formulas.add(fPadded);
                rowNos.add(DATA_START_ROW + i);
            }
        }

        Map<String, Object> myView = resolveMyView(viewer);
        int rowCountBeforeFilter = rows.size();
        if (!admin) {
            filterRowsByProcurementView(viewer, myView, rows, formulas, rowNos);
        }
        int rowCountAfterFilter = rows.size();

        int visibleLastRow = rowNos.isEmpty() ? lastRow : rowNos.get(rowNos.size() - 1);
        StylePayload styles = resolveStyles(sheetTitle(), visibleLastRow, headers.size(), rows, rowNos);

        Set<Integer> visibleRows0 = new HashSet<>();
        Set<Integer> visibleRows1 = new HashSet<>();
        visibleRows1.add(HEADER_ROW);
        visibleRows0.add(HEADER_ROW - 1);
        for (Integer rn : rowNos) {
            visibleRows0.add(rn - 1);
            visibleRows1.add(rn);
        }
        List<Map<String, Object>> cellStyles = admin
                ? styles.cells
                : ArrivalPlanSheetExcelStyleReader.filterCellsForRows(styles.cells, visibleRows1);
        List<Map<String, Integer>> merges = admin
                ? allMerges
                : filterMergesForRows(allMerges, visibleRows0);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("sheetName", sheetTitle());
        out.put("headerRow", HEADER_ROW);
        out.put("dataStartRow", DATA_START_ROW);
        out.put("fixedColCount", FIXED_HEADERS.size());
        out.put("headers", headers);
        out.put("rowNos", rowNos);
        out.put("rows", rows);
        out.put("formulas", formulas);
        out.put("merges", merges);
        out.put("frozenRowCount", frozenRow);
        out.put("frozenColCount", frozenCol);
        out.put("ownerColIndex", OWNER_COL_INDEX);
        out.put("myView", myView);
        out.put("viewAll", admin);
        out.put("mc", norm(viewer));
        out.put("filtered", !admin);
        out.put("rowCountBeforeFilter", rowCountBeforeFilter);
        out.put("rowCountAfterFilter", rowCountAfterFilter);
        out.put("styleCatalog", styles.catalog);
        out.put("cellStyles", cellStyles);
        out.put("styleSource", styles.source);
        // 保存对比快照：同一用户导入 Excel 时以此作基准
        ArrivalPlanSheetPatchStore.put(viewer, ArrivalPlanSheetPatchStore.take(viewer, headers, rows, rowNos));
        if (styles.warn != null && !styles.warn.isEmpty()) {
            out.put("styleWarn", styles.warn);
        }
        out.put("feishuSheetUrl", feishuSheetUrl());
        if (myView != null) {
            String fid = norm(String.valueOf(myView.get("id")));
            if (!fid.isEmpty()) {
                out.put("filterViewId", fid);
                out.put("feishuViewUrl", feishuSheetUrl() + "&filter_view_id=" + fid);
            }
        }
        return out;
    }

    private String feishuSheetUrl() {
        String base = norm(sheetWebBase);
        if (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        if (base.isEmpty()) {
            base = "https://zj-innolight.feishu.cn";
        }
        return base + "/sheets/" + spreadsheetToken + "?sheet=" + sheetId;
    }

    private static final class StylePayload {
        Map<String, Object> catalog = new LinkedHashMap<>();
        List<Map<String, Object>> cells = new ArrayList<>();
        String source = "heuristic";
        String warn;
    }

    private StylePayload resolveStyles(
            String sheetTitle,
            int lastRow1,
            int colCount,
            List<List<Object>> rows,
            List<Integer> rowNos) {
        StylePayload fallback = new StylePayload();
        fallback.catalog = ArrivalPlanSheetStyleBuilder.styleCatalog();
        // 不在接口里按「每格一条」下发样式（数据量大时会把浏览器卡死）；配色由前端按行规则写死。
        fallback.cells = List.of();
        fallback.source = "builtin";

        if (!styleExportEnabled) {
            return fallback;
        }
        try {
            byte[] xlsx = loadExportXlsx();
            ArrivalPlanSheetExcelStyleReader.StylePack pack = ArrivalPlanSheetExcelStyleReader.read(
                    xlsx, sheetTitle, HEADER_ROW, lastRow1, colCount);
            if (!"export".equals(pack.source) || pack.cells.isEmpty()) {
                fallback.warn = pack.warn != null ? pack.warn : "xlsx 样式解析为空，已用近似配色";
                return fallback;
            }
            StylePayload ok = new StylePayload();
            ok.catalog = pack.catalog;
            ok.cells = pack.cells;
            ok.source = "export";
            return ok;
        } catch (Exception ex) {
            log.warn("飞书导出样式失败，使用近似配色：{}", ex.getMessage());
            fallback.warn = "导出 xlsx 读样式失败（需飞书应用开通 drive:export:readonly）：" + ex.getMessage();
            return fallback;
        }
    }

    private byte[] loadExportXlsx() throws Exception {
        long now = System.currentTimeMillis();
        byte[] cached = styleCacheXlsx;
        if (cached != null && cached.length > 0 && now - styleCacheAt < 180_000L) {
            return cached;
        }
        byte[] fresh = client.exportSheetAsXlsx(spreadsheetToken, sheetId);
        styleCacheXlsx = fresh;
        styleCacheAt = now;
        return fresh;
    }

    /**
     * 在飞书插入新行（页面新增行 → 同步到飞书）。
     *
     * @param beforeRowNo 插在这一行之前（Excel 行号）；<=0 表示追加到末尾
     * @param count       插入行数
     * @return inserted、firstRowNo、lastRowNo（Excel 行号）
     */
    public Map<String, Object> insertRows(String viewer, int beforeRowNo, int count, Integer seedRowNo) throws Exception {
        requireConfigured();
        if (count <= 0) {
            return Map.of("inserted", 0);
        }
        boolean admin = isAdmin(viewer);
        String me = norm(viewer);
        int startIndex;
        int seedFromRow1;
        if (beforeRowNo >= DATA_START_ROW) {
            // 0-based：在 beforeRowNo 这一行「之前」插入（beforeRowNo 为 Excel 行号）
            startIndex = beforeRowNo - 1;
            seedFromRow1 = Math.max(DATA_START_ROW, beforeRowNo - 1);
        } else {
            JsonNode meta = client.sheetMeta(spreadsheetToken, sheetId);
            int rowCount = meta.path("grid_properties").path("row_count").asInt(1000);
            int last1 = lastDataRow(rowCount);
            // 插在最后有数据行的下一行（last1 为 Excel 行号 = 0-based 插入点）
            startIndex = Math.max(DATA_START_ROW - 1, last1);
            seedFromRow1 = Math.max(DATA_START_ROW, last1);
        }
        if (seedRowNo != null && seedRowNo >= DATA_START_ROW) {
            seedFromRow1 = seedRowNo;
        }
        GroupSeed seed = resolveGroupSeed(seedFromRow1);
        // 先继承上一行样式（含框线），再 values + styles_batch_update 覆盖到 RD瓶颈 标准
        client.insertRows(spreadsheetToken, sheetId, startIndex, count, "BEFORE");
        styleCacheXlsx = null;
        styleCacheAt = 0L;

        int firstRow1 = startIndex + 1;
        int lastRow1 = startIndex + count;

        JsonNode metaAfterInsert = client.sheetMeta(spreadsheetToken, sheetId);
        int colCount = metaAfterInsert.path("grid_properties").path("column_count").asInt(100);
        int maxCol1 = insertRowStyleMaxCol(colCount);

        List<Map<String, Object>> bootstrap = new ArrayList<>();
        // A~D：项目/类型/采购/制程与插入位置上一行（本组）一致；非管理员 C=本人
        List<List<Object>> leftCols = new ArrayList<>();
        for (int r = firstRow1; r <= lastRow1; r++) {
            String owner = pickInsertOwner(admin, me, seed.owner);
            leftCols.add(List.of(
                    insertCell(seed.project),
                    insertCell(seed.type),
                    insertCell(owner),
                    insertCell(seed.process)));
        }
        Map<String, Object> vrLeft = new LinkedHashMap<>();
        vrLeft.put("range", sheetId + "!A" + firstRow1 + ":D" + lastRow1);
        vrLeft.put("values", leftCols);
        bootstrap.add(vrLeft);
        // 机种列默认「到料计划」，新行才能编辑/保存（与到料计划行规则一致）
        String colModel = colLetter(MODEL_COL_INDEX + 1);
        // 新机种格只写「到料计划」，不复制上行公式算出的「到料计划xxxx」；老行公式不动
        String defaultModel = "到料计划";
        List<List<Object>> colModelVals = new ArrayList<>();
        for (int r = firstRow1; r <= lastRow1; r++) {
            colModelVals.add(List.of(defaultModel));
        }
        Map<String, Object> vrModel = new LinkedHashMap<>();
        vrModel.put("range", sheetId + "!" + colModel + firstRow1 + ":" + colModel + lastRow1);
        vrModel.put("values", colModelVals);
        bootstrap.add(vrModel);
        if (!bootstrap.isEmpty()) {
            client.writeValuesBatch(spreadsheetToken, bootstrap);
        }
        try {
            clearInsertedRowInheritedContent(firstRow1, lastRow1, maxCol1);
        } catch (Exception ex) {
            log.warn("插行后清除继承公式失败（可忽略）row {}-{}: {}", firstRow1, lastRow1, ex.getMessage());
        }
        String styleWarn = applyInsertedRowFeishuStyles(firstRow1, lastRow1, maxCol1);

        int rowCount = metaAfterInsert.path("grid_properties").path("row_count").asInt(1000);
        int lastRow = lastDataRow(rowCount);
        syncProcurementFilterViewRange(viewer, lastRow, maxCol1);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("inserted", count);
        out.put("firstRowNo", firstRow1);
        out.put("lastRowNo", lastRow1);
        if (!styleWarn.isEmpty()) {
            out.put("styleWarning", styleWarn);
        }
        return out;
    }

    /** 找登录人对应的筛选视图「采购-XXX」；管理员返回 null（看全部）。找不到就自动建。 */
    private Map<String, Object> resolveMyView(String viewer) throws Exception {
        String me = norm(viewer);
        if (me.isEmpty() || isAdmin(me)) {
            return null;
        }
        String plain = plainName(me);
        List<JsonNode> views = client.filterViews(spreadsheetToken, sheetId);
        for (JsonNode v : views) {
            String name = norm(v.path("filter_view_name").asText(""));
            if (!name.startsWith("采购-")) {
                continue;
            }
            String owner = norm(name.substring("采购-".length()));
            if (owner.equalsIgnoreCase(me) || (!plain.isEmpty() && plainName(owner).equalsIgnoreCase(plain))) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", v.path("filter_view_id").asText(""));
                m.put("name", name);
                m.put("range", v.path("range").asText(""));
                return m;
            }
        }
        if (plain.isEmpty()) {
            return null;
        }
        return createMyView(plain, views);
    }

    /** 登录名可能是「Eva 战思宇」，视图名只写「战思宇」，取中文姓名做比对。 */
    static String plainName(String raw) {
        String s = norm(raw);
        if (s.isEmpty()) {
            return "";
        }
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("([\\u4e00-\\u9fa5]{2,4})$").matcher(s);
        if (m.find()) {
            return m.group(1);
        }
        return s.replaceAll("\\s+", "");
    }

    /** 没有「采购-本人」视图时自动建一个，条件 C 列 = 本人。 */
    private Map<String, Object> createMyView(String plain, List<JsonNode> views) {
        String name = "采购-" + plain;
        try {
            Map<String, Object> meta = client.sheetMetaMap(spreadsheetToken, sheetId);
            int rowCount = ((Number) meta.getOrDefault("rowCount", 1000)).intValue();
            int colCount = ((Number) meta.getOrDefault("colCount", 100)).intValue();
            int lastRow = Math.max(HEADER_ROW, lastDataRow(rowCount));
            int maxCol = Math.min(colCount, 500);
            String range = sheetId + "!" + "A" + HEADER_ROW + ":" + colLetter(maxCol) + lastRow;
            String viewId = client.createFilterView(spreadsheetToken, sheetId, name, range);
            client.addFilterViewCondition(spreadsheetToken, sheetId, viewId, colLetter(OWNER_COL_INDEX + 1),
                    List.of(plain));
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", viewId);
            m.put("name", name);
            m.put("range", range);
            m.put("created", true);
            log.info("已自动创建采购筛选视图：{} range={}", name, range);
            return m;
        } catch (Exception ex) {
            log.warn("自动创建筛选视图失败：{}", ex.getMessage());
            return null;
        }
    }

    private List<String> readHeaderRow(int maxCol) throws Exception {
        String range = sheetId + "!A" + HEADER_ROW + ":" + colLetter(maxCol) + HEADER_ROW;
        List<List<Object>> v = client.readValues(spreadsheetToken, range);
        List<String> out = new ArrayList<>();
        if (!v.isEmpty()) {
            for (Object c : v.get(0)) {
                out.add(norm(c == null ? "" : String.valueOf(c)));
            }
        }
        // 去掉尾部空列，但至少保留 A~T
        while (out.size() > FIXED_HEADERS.size() && out.get(out.size() - 1).isEmpty()) {
            out.remove(out.size() - 1);
        }
        if (out.isEmpty()) {
            out = new ArrayList<>(FIXED_HEADERS);
        }
        return out;
    }

    private String sheetTitle() {
        try {
            for (JsonNode s : client.sheets(spreadsheetToken)) {
                if (sheetId.equals(s.path("sheet_id").asText(""))) {
                    return s.path("title").asText("");
                }
            }
        } catch (Exception ignored) {
            // 标题取不到不影响主流程
        }
        return "到料计划";
    }

    /** 用 A~E 列探测最后一个非空行，避免拉整表 400+ 列 × 1000 行。 */
    private int lastDataRow(int rowCount) throws Exception {
        int end = Math.min(rowCount, 3000);
        String range = sheetId + "!A" + DATA_START_ROW + ":E" + end;
        List<List<Object>> v = client.readValues(spreadsheetToken, range);
        int last = DATA_START_ROW - 1;
        for (int i = 0; i < v.size(); i++) {
            if (!isBlankRow(v.get(i))) {
                last = DATA_START_ROW + i;
            }
        }
        return last;
    }

    private static boolean isBlankRow(List<Object> line) {
        if (line == null) {
            return true;
        }
        for (Object o : line) {
            if (o != null && !String.valueOf(o).trim().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    static String cellAt(List<Object> line, int idx) {
        if (line == null || idx < 0 || idx >= line.size()) {
            return "";
        }
        Object o = line.get(idx);
        return o == null ? "" : String.valueOf(o).trim();
    }

    /** 与前端 rowStyleCatalogKey 一致：总缺口 / 订单缺口行禁止回写。 */
    private static Object emptyToNull(String s) {
        String t = norm(s);
        return t.isEmpty() ? null : t;
    }

    /** 飞书写入：用空字符串显式落格，避免 null 不落值。 */
    private static String insertCell(String s) {
        return norm(s);
    }

    private static String pickInsertOwner(boolean admin, String me, String seedOwner) {
        if (!admin && !me.isEmpty()) {
            return me;
        }
        if (!norm(seedOwner).isEmpty()) {
            return norm(seedOwner);
        }
        return me;
    }

    /** 插行边框/清公式列上限：不得超过飞书 grid_properties.column_count（超出会 90202） */
    static int insertRowStyleMaxCol(int sheetColCount) {
        int n = Math.max(1, sheetColCount);
        return Math.min(n, 200);
    }

    private static final class GroupSeed {
        final String project;
        final String type;
        final String owner;
        final String process;
        /** 同组到料行机种模板（如 到料计划120-xxxx） */
        final String templateModel;

        GroupSeed(String project, String type, String owner, String process, String templateModel) {
            this.project = project;
            this.type = type;
            this.owner = owner;
            this.process = process;
            this.templateModel = templateModel;
        }
    }

    /**
     * 机种列「到料计划」判定（用于放行编辑/保存）。
     *
     * <p>必须宽松：用户会把默认的「到料计划」改成「到料计划XXXX」、
     * 「到料计划 120-2336」、甚至带全角空格或前后空白。判定规则：
     * <ol>
     *   <li>去掉所有空白（含全角空格 \u3000）后包含「到料计划」→ 放行</li>
     *   <li>去掉空白后以「到料」开头 → 放行（用户可能只写「到料」）</li>
     *   <li>包含「到料」且包含「计划」→ 放行</li>
     * </ol>
     */
    static boolean isArrivalPlanModel(String model) {
        String raw = norm(model);
        if (raw.isEmpty()) {
            return false;
        }
        String compact = raw.replaceAll("[\\s\\u3000]+", "");
        if (compact.contains("到料计划")) {
            return true;
        }
        if (compact.startsWith("到料")) {
            return true;
        }
        return compact.contains("到料") && compact.contains("计划");
    }

    /** 与前端一致：项目 + 类型 + 采购 + 制程 四元组定界；四列皆空视为续行 */
    private static boolean leaderCellsAllEmpty(String a, String b, String c, String d) {
        return norm(a).isEmpty() && norm(b).isEmpty() && norm(c).isEmpty() && norm(d).isEmpty();
    }

    private static boolean rowBreaksGroupKey(
            String projCell,
            String typeCell,
            String ownerCell,
            String processCell,
            String groupProject,
            String groupType,
            String groupOwner,
            String groupProcess) {
        String pj = norm(projCell);
        String tj = norm(typeCell);
        String oj = norm(ownerCell);
        String prj = norm(processCell);
        String gp = norm(groupProject);
        String gt = norm(groupType);
        String go = norm(groupOwner);
        String gpr = norm(groupProcess);
        if (!pj.isEmpty() && !gp.isEmpty() && !pj.equals(gp)) {
            return true;
        }
        if (!tj.isEmpty() && !gt.isEmpty() && !tj.equals(gt)) {
            return true;
        }
        if (!oj.isEmpty() && !go.isEmpty() && !oj.equals(go)) {
            return true;
        }
        if (!prj.isEmpty() && !gpr.isEmpty() && !prj.equals(gpr)) {
            return true;
        }
        return false;
    }

    /**
     * 从选中行 / 插入锚点向上定位「本组」（项目 + 类型 + 采购 + 制程）。
     */
    private GroupSeed resolveGroupSeed(int fromRow1) throws Exception {
        String colO = colLetter(MODEL_COL_INDEX + 1);
        int from = Math.max(DATA_START_ROW, fromRow1);

        int scanTop = Math.max(DATA_START_ROW, from - 200);
        String range = sheetId + "!A" + scanTop + ":" + colO + from;
        List<List<Object>> block = client.readValues(spreadsheetToken, range);
        if (block == null) {
            block = List.of();
        }
        if (block.isEmpty()) {
            return new GroupSeed("", "", "", "", "");
        }

        int seedIdx = block.size() - 1;
        String groupProject = "";
        String groupType = "";
        String groupOwner = "";
        String groupProcess = "";
        for (int k = seedIdx; k >= 0; k--) {
            List<Object> line = block.get(k);
            if (groupProject.isEmpty()) {
                groupProject = cellAt(line, PROJECT_COL_INDEX);
            }
            if (groupType.isEmpty()) {
                groupType = cellAt(line, TYPE_COL_INDEX);
            }
            if (groupOwner.isEmpty()) {
                groupOwner = cellAt(line, OWNER_COL_INDEX);
            }
            if (groupProcess.isEmpty()) {
                groupProcess = cellAt(line, PROCESS_COL_INDEX);
            }
            if (!groupProject.isEmpty() && !groupType.isEmpty() && !groupOwner.isEmpty() && !groupProcess.isEmpty()) {
                break;
            }
        }

        int groupStart = seedIdx;
        for (int k = seedIdx - 1; k >= 0; k--) {
            List<Object> line = block.get(k);
            String pj = cellAt(line, PROJECT_COL_INDEX);
            String tj = cellAt(line, TYPE_COL_INDEX);
            String oj = cellAt(line, OWNER_COL_INDEX);
            String prj = cellAt(line, PROCESS_COL_INDEX);
            if (leaderCellsAllEmpty(pj, tj, oj, prj)) {
                groupStart = k;
                continue;
            }
            if (rowBreaksGroupKey(pj, tj, oj, prj, groupProject, groupType, groupOwner, groupProcess)) {
                break;
            }
            groupStart = k;
        }

        String project = groupProject;
        String type = groupType;
        String owner = "";
        String process = "";
        String templateModel = "";
        for (int i = groupStart; i <= seedIdx; i++) {
            List<Object> line = block.get(i);
            if (project.isEmpty()) {
                project = cellAt(line, PROJECT_COL_INDEX);
            }
            if (type.isEmpty()) {
                type = cellAt(line, TYPE_COL_INDEX);
            }
            if (owner.isEmpty()) {
                owner = cellAt(line, OWNER_COL_INDEX);
            }
            if (process.isEmpty()) {
                process = cellAt(line, PROCESS_COL_INDEX);
            }
            if (templateModel.isEmpty()) {
                String m = cellAt(line, MODEL_COL_INDEX);
                if (isArrivalPlanModel(m)) {
                    templateModel = m;
                }
            }
        }
        return new GroupSeed(project, type, owner, process, templateModel);
    }

    /**
     * 插行后飞书可能带上/下移公式：只清新行 E~M、P~末列内容，保留 A~D 与即将写入的 O 机种。
     */
    private void clearInsertedRowInheritedContent(int firstRow1, int lastRow1, int maxCol1) throws Exception {
        if (firstRow1 > lastRow1) {
            return;
        }
        int rowCount = lastRow1 - firstRow1 + 1;
        String colE = colLetter(5);
        String colM = colLetter(MODEL_TYPE_COL_INDEX);
        List<Map<String, Object>> clears = new ArrayList<>();
        int w1 = columnIndex1(colM) - columnIndex1(colE) + 1;
        if (w1 > 0) {
            clears.add(clearValuesRange(
                    sheetId + "!" + colE + firstRow1 + ":" + colM + lastRow1, w1, rowCount));
        }
        if (maxCol1 > MODEL_COL_INDEX + 1) {
            String colP = colLetter(MODEL_COL_INDEX + 2);
            String colEnd = colLetter(maxCol1);
            int w2 = columnIndex1(colEnd) - columnIndex1(colP) + 1;
            if (w2 > 0) {
                clears.add(clearValuesRange(
                        sheetId + "!" + colP + firstRow1 + ":" + colEnd + lastRow1, w2, rowCount));
            }
        }
        if (!clears.isEmpty()) {
            client.writeValuesBatch(spreadsheetToken, clears);
        }
    }

    private static Map<String, Object> clearValuesRange(String range, int width, int height) {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("invalid clear block " + range);
        }
        List<List<Object>> rows = new ArrayList<>(height);
        for (int r = 0; r < height; r++) {
            List<Object> line = new ArrayList<>(width);
            for (int c = 0; c < width; c++) {
                line.add("");
            }
            rows.add(line);
        }
        Map<String, Object> vr = new LinkedHashMap<>();
        vr.put("range", range);
        vr.put("values", rows);
        return vr;
    }

    /** A1 列字母 → 1-based 列号 */
    static int columnIndex1(String letters) {
        int n = 0;
        for (int i = 0; i < letters.length(); i++) {
            n = n * 26 + (letters.charAt(i) - 'A' + 1);
        }
        return n;
    }

    /**
     * 飞书新行：B 列起整行四边框（含时间列），A 列单独刷 12 号居中，
     * 并先把 A 列继承来的上下边框清掉再只留左边框。
     * 分多次 HTTP：飞书 styles_batch_update 同一区域重复设置时，后一条生效，顺序不能乱。
     *
     * @return 非空时为样式 API 告警（插行本身已成功）
     */
    private String applyInsertedRowFeishuStyles(int firstRow1, int lastRow1, int maxCol1) {
        List<Map<String, Object>> batch = buildInsertedRowBorderStyles(sheetId, firstRow1, lastRow1, maxCol1);
        if (batch.isEmpty()) {
            return "";
        }
        String[] labels = {"整行边框", "A 列清边框", "A 列左边框"};
        StringBuilder warn = new StringBuilder();
        for (int i = 0; i < batch.size(); i++) {
            try {
                client.stylesBatchUpdate(spreadsheetToken, List.of(batch.get(i)));
            } catch (Exception ex) {
                String label = i < labels.length ? labels[i] : ("第 " + (i + 1) + " 段");
                log.warn("插行样式（{}）失败 row {}-{}: {}", label, firstRow1, lastRow1, ex.getMessage());
                if (warn.length() > 0) {
                    warn.append("；");
                }
                warn.append(ex.getMessage());
            }
        }
        return warn.toString();
    }

    static List<Map<String, Object>> buildInsertedRowBorderStyles(
            String sheetId, int firstRow1, int lastRow1, int maxCol1) {
        if (firstRow1 > lastRow1) {
            return List.of();
        }
        String colEnd = colLetter(maxCol1);
        // 除 A 列外的整行：四周全边框（B 列左边框就是 A｜B 之间的竖线）
        Map<String, Object> rowBody = styleWithBorder(arrivalRowTypographyStyle(), "FULL_BORDER");
        fillFeishuStyleDefaults(rowBody);

        List<String> bodyRanges = new ArrayList<>();
        List<String> projectRanges = new ArrayList<>();
        for (int r = firstRow1; r <= lastRow1; r++) {
            bodyRanges.add(sheetId + "!B" + r + ":" + colEnd + r);
            projectRanges.add(sheetId + "!A" + r + ":A" + r);
        }

        // A 列项目：先 NO_BORDER 清掉继承来的上下（insert_dimension_range 带 inheritStyle=BEFORE，
        // 新行会继承上一行的 FULL_BORDER），再单独画左边框。
        // 只发 LEFT_BORDER 是不够的：飞书 borderType 是「设置」不是「只保留」，原有上下边框不会被清掉。
        Map<String, Object> projectClear = projectTypographyStyle();
        projectClear.put("borderType", "NO_BORDER");
        projectClear.put("borderColor", ARRIVAL_BORDER_COLOR);

        Map<String, Object> projectStyle = projectTypographyStyle();
        projectStyle.put("borderType", "LEFT_BORDER");
        projectStyle.put("borderColor", ARRIVAL_BORDER_COLOR);

        List<Map<String, Object>> data = new ArrayList<>();
        data.add(styleBatchEntry(bodyRanges, rowBody));
        data.add(styleBatchEntry(projectRanges, projectClear));
        data.add(styleBatchEntry(projectRanges, projectStyle));
        return data;
    }

    /** A 列项目：12 号字、居中、黑字（不含边框） */
    private static Map<String, Object> projectTypographyStyle() {
        Map<String, Object> style = new LinkedHashMap<>();
        Map<String, Object> font = new LinkedHashMap<>();
        font.put("fontSize", "12pt/1.5");
        font.put("clean", false);
        style.put("font", font);
        style.put("hAlign", 1);
        style.put("vAlign", 1);
        style.put("foreColor", "#000000");
        style.put("clean", false);
        fillFeishuStyleDefaults(style);
        return style;
    }

    /** 与飞书文档示例保持一致，避免部分字段缺失导致样式不落格 */
    private static void fillFeishuStyleDefaults(Map<String, Object> style) {
        style.putIfAbsent("textDecoration", 0);
        style.putIfAbsent("formatter", "");
    }

    /** 新行默认 10 号字；A 列项目单独 12 号居中 */
    private static Map<String, Object> arrivalRowTypographyStyle() {
        Map<String, Object> font = new LinkedHashMap<>();
        font.put("fontSize", "10pt/1.5");
        font.put("clean", false);
        Map<String, Object> style = new LinkedHashMap<>();
        style.put("font", font);
        style.put("hAlign", 0);
        style.put("vAlign", 1);
        style.put("foreColor", "#000000");
        style.put("clean", false);
        return style;
    }

    private static Map<String, Object> styleWithBorder(Map<String, Object> base, String borderType) {
        Map<String, Object> style = new LinkedHashMap<>(base);
        style.put("borderType", borderType);
        style.put("borderColor", ARRIVAL_BORDER_COLOR);
        return style;
    }

    private static Map<String, Object> styleBatchEntry(List<String> ranges, Map<String, Object> style) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("ranges", ranges);
        entry.put("style", style);
        return entry;
    }

    static boolean isGapSummaryRow(List<Object> bThroughT, String modelCell) {
        if (bThroughT == null) {
            bThroughT = List.of();
        }
        String bType = cellAt(bThroughT, 0);
        int tIdx = GAP_TYPE_COL_INDEX - COL_B_TYPE_INDEX;
        String tailType = cellAt(bThroughT, tIdx);
        String blob = bType + "\n" + tailType + "\n" + norm(modelCell);
        return blob.contains("总缺口") || blob.contains("订单缺口");
    }

    static String colLetter(int col1) {
        StringBuilder sb = new StringBuilder();
        int n = col1;
        while (n > 0) {
            int rem = (n - 1) % 26;
            sb.insert(0, (char) ('A' + rem));
            n = (n - 1) / 26;
        }
        return sb.toString();
    }

    private void requireConfigured() {
        if (!enabled) {
            throw new IllegalStateException("到料计划飞书同步未启用");
        }
        if (!client.isConfigured()) {
            throw new IllegalStateException("飞书应用凭证未配置");
        }
        if (norm(spreadsheetToken).isEmpty() || norm(sheetId).isEmpty()) {
            throw new IllegalStateException("飞书表格 token / sheetId 未配置");
        }
    }

    /**
     * 保存若干格到飞书。
     *
     * @param viewer 操作人；非管理员只能改自己名下的行
     * @param edits  每个元素形如 {@code {rowNo: 12, colKey: "M", value: "高风险预警"}}
     * @return 实际写入的格数
     */
    public int saveCells(String viewer, List<Map<String, Object>> edits) throws Exception {
        requireConfigured();
        if (edits == null || edits.isEmpty()) {
            return 0;
        }
        boolean admin = isAdmin(viewer);
        String me = norm(viewer);

        int minRow = Integer.MAX_VALUE;
        int maxRow = 0;
        for (Map<String, Object> e : edits) {
            int r = toInt(e.get("rowNo"));
            if (r > 0) {
                minRow = Math.min(minRow, r);
                maxRow = Math.max(maxRow, r);
            }
        }

        Map<Integer, String> ownerByRow = new LinkedHashMap<>();
        Map<Integer, String> modelByRow = new LinkedHashMap<>();
        Map<Integer, Boolean> gapRowByNo = new LinkedHashMap<>();
        if (maxRow > 0) {
            String colO = colLetter(MODEL_COL_INDEX + 1);
            String range = sheetId + "!C" + minRow + ":C" + maxRow;
            if (!admin) {
                List<List<Object>> v = client.readValues(spreadsheetToken, range);
                for (int i = 0; i < v.size(); i++) {
                    ownerByRow.put(minRow + i, cellAt(v.get(i), 0));
                }
            }
            String modelRange = sheetId + "!" + colO + minRow + ":" + colO + maxRow;
            List<List<Object>> mv = client.readValues(spreadsheetToken, modelRange);
            for (int i = 0; i < mv.size(); i++) {
                modelByRow.put(minRow + i, cellAt(mv.get(i), 0));
            }
            String gapRange = sheetId + "!B" + minRow + ":T" + maxRow;
            List<List<Object>> gv = client.readValues(spreadsheetToken, gapRange);
            for (int i = 0; i < gv.size(); i++) {
                int rowNo = minRow + i;
                gapRowByNo.put(rowNo, isGapSummaryRow(gv.get(i), modelByRow.getOrDefault(rowNo, "")));
            }
        }
        // 本次若改了 O 列机种，用「待保存值」判断（改名后飞书上仍是旧值/公式，重读会误判）
        String colModelKey = colLetter(MODEL_COL_INDEX + 1);
        for (Map<String, Object> e : edits) {
            int rowNo = toInt(e.get("rowNo"));
            String colKey = norm(String.valueOf(e.get("colKey"))).toUpperCase(Locale.ROOT);
            if (rowNo < DATA_START_ROW || !colModelKey.equals(colKey)) {
                continue;
            }
            Object val = e.get("value");
            modelByRow.put(rowNo, val == null ? "" : norm(String.valueOf(val)));
        }
        // 反过来的兜底：飞书读数可能为空（新行公式未算），此时不要因此拦掉其它列的保存
        for (Map<String, Object> e : edits) {
            int rowNo = toInt(e.get("rowNo"));
            String colKey = norm(String.valueOf(e.get("colKey"))).toUpperCase(Locale.ROOT);
            if (rowNo < DATA_START_ROW || colKey.isEmpty() || colModelKey.equals(colKey)) {
                continue;
            }
            if (!modelByRow.containsKey(rowNo)) {
                modelByRow.put(rowNo, "");
            }
        }

        List<Map<String, Object>> batches = new ArrayList<>();
        int written = 0;
        int skippedModel = 0;
        int skippedGap = 0;
        for (Map<String, Object> e : edits) {
            int rowNo = toInt(e.get("rowNo"));
            String colKey = norm(String.valueOf(e.get("colKey"))).toUpperCase(Locale.ROOT);
            if (rowNo < DATA_START_ROW || colKey.isEmpty()) {
                continue;
            }
            if (!admin && !me.equalsIgnoreCase(ownerByRow.getOrDefault(rowNo, ""))) {
                throw new IllegalStateException("第 " + rowNo + " 行不属于你，禁止修改");
            }
            String modelCell = modelByRow.getOrDefault(rowNo, "");
            if (!isArrivalPlanModel(modelCell)) {
                skippedModel++;
                continue;
            }
            if (Boolean.TRUE.equals(gapRowByNo.get(rowNo))) {
                skippedGap++;
                continue;
            }
            Object val = e.get("value");
            String range = sheetId + "!" + colKey + rowNo + ":" + colKey + rowNo;
            List<List<Object>> payload = new ArrayList<>();
            List<Object> one = new ArrayList<>();
            String s = val == null ? "" : String.valueOf(val);
            if (s.isEmpty()) {
                one.add(null);
            } else if (s.startsWith("=")) {
                one.add(s.substring(1));
            } else {
                Double d = tryNum(s);
                one.add(d == null ? s : d);
            }
            payload.add(one);
            Map<String, Object> vr = new LinkedHashMap<>();
            vr.put("range", range);
            vr.put("values", payload);
            batches.add(vr);
            written++;
        }
        if (written == 0 && (skippedModel > 0 || skippedGap > 0)) {
            StringBuilder sb = new StringBuilder("没有可保存的格：");
            if (skippedModel > 0) {
                sb.append(skippedModel).append(" 格因「机种列不是到料计划」被跳过");
                // 附上第一处被跳过的实际值，便于定位
                for (Map<String, Object> e : edits) {
                    int rowNo = toInt(e.get("rowNo"));
                    String colKey = norm(String.valueOf(e.get("colKey"))).toUpperCase(Locale.ROOT);
                    if (rowNo < DATA_START_ROW || colKey.isEmpty()) {
                        continue;
                    }
                    if (!isArrivalPlanModel(modelByRow.getOrDefault(rowNo, ""))) {
                        String got = modelByRow.getOrDefault(rowNo, "");
                        sb.append("（例：第 ").append(rowNo).append(" 行机种=")
                                .append(got.isEmpty() ? "空" : got).append("）");
                        break;
                    }
                }
            }
            if (skippedGap > 0) {
                if (skippedModel > 0) {
                    sb.append("；");
                }
                sb.append(skippedGap).append(" 格属于总缺口/订单缺口公式行");
            }
            throw new IllegalStateException(sb.toString());
        }
        if (!batches.isEmpty()) {
            client.writeValuesBatch(spreadsheetToken, batches);
        }
        styleCacheXlsx = null;
        styleCacheAt = 0L;
        // 把本次提交值合入对比快照，避免导入对比时误判为「改回」
        ArrivalPlanSheetPatchStore.mergeEdits(viewer, edits);
        return written;
    }

    private static int toInt(Object o) {
        if (o instanceof Number) {
            return ((Number) o).intValue();
        }
        try {
            return Integer.parseInt(norm(String.valueOf(o)));
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    /** 飞书 meta.merges：0-based 含首含尾的索引或 rowCount/columnCount 写法。 */
    static List<Map<String, Integer>> parseMerges(JsonNode mergesNode) {
        List<Map<String, Integer>> out = new ArrayList<>();
        if (mergesNode == null || !mergesNode.isArray()) {
            return out;
        }
        for (JsonNode m : mergesNode) {
            if (m == null || !m.isObject()) {
                continue;
            }
            int sr = m.path("start_row_index").asInt(-1);
            int sc = m.path("start_column_index").asInt(-1);
            int er = m.path("end_row_index").asInt(-1);
            int ec = m.path("end_column_index").asInt(-1);
            if (er < 0 && sr >= 0) {
                int rc = m.path("row_count").asInt(1);
                int cc = m.path("column_count").asInt(1);
                er = sr + Math.max(1, rc) - 1;
                ec = sc + Math.max(1, cc) - 1;
            }
            if (sr < 0 || sc < 0 || er < sr || ec < sc) {
                continue;
            }
            Map<String, Integer> one = new LinkedHashMap<>();
            one.put("startRow", sr);
            one.put("endRow", er);
            one.put("startColumn", sc);
            one.put("endColumn", ec);
            out.add(one);
        }
        return out;
    }

    static List<Map<String, Integer>> filterMergesForRows(
            List<Map<String, Integer>> all, Set<Integer> visibleRows0) {
        if (all == null || all.isEmpty() || visibleRows0 == null || visibleRows0.isEmpty()) {
            return List.of();
        }
        List<Map<String, Integer>> out = new ArrayList<>();
        for (Map<String, Integer> m : all) {
            int sr = m.getOrDefault("startRow", 0);
            int er = m.getOrDefault("endRow", sr);
            boolean hit = false;
            for (int r = sr; r <= er; r++) {
                if (visibleRows0.contains(r)) {
                    hit = true;
                    break;
                }
            }
            if (hit) {
                out.add(m);
            }
        }
        return out;
    }

    /**
     * 与飞书「采购-XXX」筛选视图一致：优先按视图条件（多为 C 列 multiValue），否则退回 C=登录人。
     */
    private void filterRowsByProcurementView(
            String viewer,
            Map<String, Object> myView,
            List<List<Object>> rows,
            List<List<Object>> formulas,
            List<Integer> rowNos) throws Exception {
        String viewId = myView == null ? "" : norm(String.valueOf(myView.get("id")));
        List<JsonNode> conds = viewId.isEmpty()
                ? List.of()
                : client.filterViewConditions(spreadsheetToken, sheetId, viewId);
        Set<String> allowed = procurementAllowedNames(viewer, myView, conds);
        if (!conds.isEmpty()) {
            List<List<Object>> fRows = new ArrayList<>();
            List<List<Object>> fFormulas = new ArrayList<>();
            List<Integer> fNos = new ArrayList<>();
            for (int i = 0; i < rows.size(); i++) {
                List<Object> line = rows.get(i);
                if (rowMatchesFilterView(line, conds)) {
                    fRows.add(line);
                    fFormulas.add(i < formulas.size() ? formulas.get(i) : List.of());
                    fNos.add(rowNos.get(i));
                }
            }
            rows.clear();
            rows.addAll(fRows);
            formulas.clear();
            formulas.addAll(fFormulas);
            rowNos.clear();
            rowNos.addAll(fNos);
        }
        // 兜底：必须落在 C 列采购 = 本人（或与视图条件一致的名单），避免 OpenAPI 条件缺 expected 时放出全表
        filterRowsByOwnerAllowlist(allowed, rows, formulas, rowNos);
    }

    private static Set<String> procurementAllowedNames(
            String viewer, Map<String, Object> myView, List<JsonNode> conds) {
        Set<String> allowed = new HashSet<>();
        String me = norm(viewer);
        if (!me.isEmpty()) {
            allowed.add(me);
        }
        if (myView != null) {
            String viewName = norm(String.valueOf(myView.get("name")));
            if (viewName.startsWith("采购-")) {
                allowed.add(norm(viewName.substring("采购-".length())));
            }
        }
        if (conds != null) {
            for (JsonNode c : conds) {
                for (String v : expectedValues(c)) {
                    if (!v.isEmpty()) {
                        allowed.add(v);
                    }
                }
            }
        }
        return allowed;
    }

    private static List<String> expectedValues(JsonNode c) {
        List<String> out = new ArrayList<>();
        JsonNode exp = c.path("expected");
        if (exp.isMissingNode() || exp.isNull()) {
            exp = c.path("filter_value");
        }
        if (exp.isArray()) {
            for (JsonNode e : exp) {
                if (e.isTextual()) {
                    out.add(norm(e.asText("")));
                } else if (e.isObject()) {
                    String t = norm(e.path("text").asText(""));
                    if (t.isEmpty()) {
                        t = norm(e.path("value").asText(""));
                    }
                    out.add(t);
                }
            }
        } else if (exp.isTextual()) {
            out.add(norm(exp.asText("")));
        }
        return out;
    }

    private static boolean rowMatchesFilterView(List<Object> line, List<JsonNode> conds) {
        for (JsonNode c : conds) {
            if (!rowMatchesOneCondition(line, c)) {
                return false;
            }
        }
        return true;
    }

    private static boolean rowMatchesOneCondition(List<Object> line, JsonNode c) {
        String colLetters = norm(c.path("condition_id").asText(""));
        int col0 = colLetters.isEmpty() ? OWNER_COL_INDEX : colLetterToIndex(colLetters);
        String type = norm(c.path("filter_type").asText("multiValue"));
        if ("multiValue".equalsIgnoreCase(type)) {
            String cell = cellAt(line, col0);
            List<String> expected = expectedValues(c);
            if (expected.isEmpty()) {
                return false;
            }
            for (String want : expected) {
                if (procurementCellEquals(cell, want)) {
                    return true;
                }
            }
            return false;
        }
        String expected = c.path("expected").isArray() && c.path("expected").size() > 0
                ? norm(c.path("expected").get(0).asText(""))
                : "";
        String cell = cellAt(line, col0);
        if ("text".equalsIgnoreCase(type)) {
            return matchText(cell, norm(c.path("compare_type").asText("")), expected);
        }
        return cell.equalsIgnoreCase(expected);
    }

    private static boolean matchText(String cell, String compare, String expected) {
        if (expected.isEmpty()) {
            return true;
        }
        if ("contains".equals(compare)) {
            return cell.contains(expected);
        }
        if ("notContains".equals(compare)) {
            return !cell.contains(expected);
        }
        if ("beginsWith".equals(compare)) {
            return cell.startsWith(expected);
        }
        if ("endsWith".equals(compare)) {
            return cell.endsWith(expected);
        }
        return cell.equalsIgnoreCase(expected);
    }

    private static int colLetterToIndex(String letters) {
        String id = norm(letters);
        if (id.matches("^\\d+$")) {
            return Math.max(0, Integer.parseInt(id) - 1);
        }
        int n = 0;
        for (int i = 0; i < id.length(); i++) {
            n = n * 26 + (Character.toUpperCase(id.charAt(i)) - 'A' + 1);
        }
        return Math.max(0, n - 1);
    }

    private static boolean procurementCellEquals(String cell, String want) {
        String c = norm(cell);
        String w = norm(want);
        if (w.isEmpty()) {
            return false;
        }
        if (c.equalsIgnoreCase(w)) {
            return true;
        }
        for (String part : c.split("[,，、/]")) {
            if (w.equalsIgnoreCase(norm(part))) {
                return true;
            }
        }
        return false;
    }

    private static void filterRowsByOwnerAllowlist(
            Set<String> allowed,
            List<List<Object>> rows,
            List<List<Object>> formulas,
            List<Integer> rowNos) {
        if (allowed == null || allowed.isEmpty()) {
            rows.clear();
            formulas.clear();
            rowNos.clear();
            return;
        }
        List<List<Object>> fRows = new ArrayList<>();
        List<List<Object>> fFormulas = new ArrayList<>();
        List<Integer> fNos = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            String owner = cellAt(rows.get(i), OWNER_COL_INDEX);
            boolean ok = false;
            for (String want : allowed) {
                if (procurementCellEquals(owner, want)) {
                    ok = true;
                    break;
                }
            }
            if (ok) {
                fRows.add(rows.get(i));
                fFormulas.add(i < formulas.size() ? formulas.get(i) : List.of());
                fNos.add(rowNos.get(i));
            }
        }
        rows.clear();
        rows.addAll(fRows);
        formulas.clear();
        formulas.addAll(fFormulas);
        rowNos.clear();
        rowNos.addAll(fNos);
    }

    private void syncProcurementFilterViewRange(String viewer, int lastDataRow1, int maxCol) {
        if (isAdmin(viewer) || lastDataRow1 < HEADER_ROW) {
            return;
        }
        try {
            Map<String, Object> myView = resolveMyView(viewer);
            if (myView == null) {
                return;
            }
            String viewId = norm(String.valueOf(myView.get("id")));
            String oldRange = norm(String.valueOf(myView.get("range")));
            String endCol = colLetter(maxCol);
            int endRow = Math.max(lastDataRow1, HEADER_ROW);
            String newRange;
            if (!oldRange.isEmpty()) {
                Matcher rm = Pattern.compile("^([^!]+)!([A-Za-z]+)(\\d+):([A-Za-z]+)(\\d+)$").matcher(oldRange);
                if (rm.matches()) {
                    String startCol = rm.group(2);
                    String startRow = rm.group(3);
                    newRange = rm.group(1) + "!" + startCol + startRow + ":" + rm.group(4) + endRow;
                } else {
                    newRange = sheetId + "!A" + HEADER_ROW + ":" + endCol + endRow;
                }
            } else {
                newRange = sheetId + "!A" + HEADER_ROW + ":" + endCol + endRow;
            }
            client.patchFilterView(spreadsheetToken, sheetId, viewId, newRange);
        } catch (Exception ex) {
            log.warn("更新采购筛选视图范围失败：{}", ex.getMessage());
        }
    }

    private static Double tryNum(String s) {
        String t = s.replace(",", "").trim();
        if (t.isEmpty()) {
            return null;
        }
        try {
            return Double.valueOf(t);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /**
     * 导出当前可见表格（表头 + 过滤后的行）为 xlsx，供用户改好后导入。同时保存对比快照。
     */
    public byte[] exportSnapshotXlsx(String viewer) throws Exception {
        Map<String, Object> data = sheet(viewer);
        return exportSnapshotXlsxFromData(viewer, data);
    }

    /** 使用上一次 sheet 数据导出（避免重复拉取） */
    byte[] exportSnapshotXlsxFromData(String viewer, Map<String, Object> data) {
        List<String> headers = stringList(data.get("headers"));
        List<List<Object>> rows = rowList(data.get("rows"));
        List<Integer> rowNos = intList(data.get("rowNos"));
        ArrivalPlanSheetPatchStore.put(viewer,
                ArrivalPlanSheetPatchStore.take(viewer, headers, rows, rowNos));
        return ArrivalPlanXlsx.build(String.valueOf(data.get("sheetName")), headers, rows, rowNos);
    }

    /**
     * 导入 xlsx：与快照对比。识别：
     * 1) 新增到料计划行（机种列含「到料计划」）
     * 2) 时间列（第 20 列之后）数值变化
     * 其余列变化一律忽略；缺口公式行忽略。有变化的格子写入飞书，新行先插行再写数。
     */
    public Map<String, Object> importSnapshotXlsx(String viewer, byte[] bytes, String fileName) throws Exception {
        requireConfigured();
        String me = norm(viewer);
        ArrivalPlanSheetPatchStore.Snapshot snap = ArrivalPlanSheetPatchStore.get(me);
        if (snap == null || snap.rows == null || snap.rows.isEmpty()) {
            throw new IllegalStateException("还没有页面数据快照：请先在页面点刷新过一次");
        }
        boolean admin = isAdmin(me);
        ArrivalPlanXlsxReader.Parsed parsed = ArrivalPlanXlsxReader.parse(bytes);
        if (parsed.rows.isEmpty()) {
            throw new IllegalArgumentException("Excel 里没有读到任何行，请确认文件未加密、且表头在第 1 行");
        }
        List<String> upHeaders = parsed.rows.get(0);
        int hdrCols = upHeaders == null ? 0 : upHeaders.size();
        if (hdrCols == 0) {
            throw new IllegalArgumentException("Excel 第 1 行没有表头，请用本页「导出到Excel」生成的文件填写后再导入");
        }
        // 表头必须能对上前 5 列（项目/类型/采购/制程/料号），防止把别的表当成到料计划导入
        String[] mustHave = {"项目", "类型", "采购", "制程", "料号"};
        for (int c = 0; c < mustHave.length; c++) {
            String h = c < hdrCols ? norm(upHeaders.get(c)) : "";
            if (!h.contains(mustHave[c])) {
                throw new IllegalArgumentException("Excel 表头不对：第 " + (c + 1) + " 列应为「"
                        + mustHave[c] + "」，实际是「" + h + "」。请用本页「导出到Excel」的文件填写。");
            }
        }
        List<List<String>> upRows = new ArrayList<>();
        // 隐藏列「飞书行号」的列号；-1 表示上传文件不是本次导出的模板
        int trackCol = -1;
        for (int c = 0; c < hdrCols; c++) {
            String h = norm(upHeaders.get(c));
            if (h.contains("飞书行号")) {
                trackCol = c;
                break;
            }
        }
        // 时间列表头归一化校验：页面/导出显示 Mar-27，但飞书原值是每月 1 号的序列号（46447）。
        // Excel 另存可能把 Mar-27 转成真日期（2027-03-01 / 2027/3/1），
        // 所以同一列用「归一化后的月份」比对，任一等价写法都能对上。
        String timeHeaderMismatch = firstTimeHeaderMismatch(upHeaders, hdrCols, snap);
        if (timeHeaderMismatch != null) {
            throw new IllegalArgumentException(timeHeaderMismatch);
        }
        for (int i = 1; i < parsed.rows.size(); i++) {
            List<String> line = parsed.rows.get(i);
            if (line == null) {
                continue;
            }
            // 去掉尾部全空行（Excel 常在末尾留格式空行）
            boolean blank = true;
            for (int c = 0; c < line.size(); c++) {
                if (c == trackCol) {
                    continue;
                }
                String v = line.get(c);
                if (v != null && !v.trim().isEmpty()) {
                    blank = false;
                    break;
                }
            }
            if (blank) {
                continue;
            }
            upRows.add(line);
        }
        if (upRows.isEmpty()) {
            throw new IllegalArgumentException("Excel 里没有数据行（第 2 行起为空）");
        }

        log.info("导入解析：表头 {} 列，数据 {} 行，行号列={}（{}）",
                hdrCols, upRows.size(), trackCol,
                trackCol >= 0 ? "按行号精确回写" : "老模板，走内容比对");
        return buildImportPlan(me, admin, snap, upRows, fileName, trackCol);
    }
    /** 对比快照与上传文件，生成要写回飞书的编辑清单（新增行 + 时间列数量变化）。 */
    private Map<String, Object> buildImportPlan(
            String me, boolean admin,
            ArrivalPlanSheetPatchStore.Snapshot snap,
            List<List<String>> upRows, String fileName, int trackCol) throws Exception {
        int snapN = snap.rows.size();
        int upN = upRows.size();
        int fixedCols = FIXED_HEADERS.size(); // A~T 固定列，之后的列才是时间列

        // ===== 第一阶段：只做对齐分析，绝不写飞书 =====
        // 快照行号 -> 该行时间列的待改值
        Map<Integer, List<Map<String, Object>>> cellEdits = new LinkedHashMap<>();
        int changedCells = 0;
        int skippedRows = 0;

        // 快照里是否有某个飞书行号
        Map<Integer, Integer> idxByRowNo = new LinkedHashMap<>();
        for (int k = 0; k < snapN && k < snap.rowNos.size(); k++) {
            Integer rn = snap.rowNos.get(k);
            if (rn != null) {
                idxByRowNo.put(rn, Integer.valueOf(k));
            }
        }

        // ===== 按隐藏列「飞书行号」精确回写（推荐路径）=====
        // 判定只看行号，不猜内容：
        //   行号在快照里且首次出现  → 更新那一行
        //   行号重复（复制整行时隐藏列被一起复制）→ 第 1 个更新原行，其余按新增
        //   行号为空/不在快照里      → 新增
        // 新增行的落位：插在「它所复制的那一行」后面，而不是一律追加到表尾。
        List<Object[]> pendingInserts = new ArrayList<>();
        if (trackCol >= 0) {
            Set<Integer> seenRowNo = new HashSet<>();
            int prevRowNo = -1;
            for (int j = 0; j < upN; j++) {
                List<String> uLine = upRows.get(j);
                int rowNo = intOf(cellOf(uLine, trackCol), -1);
                String uModel = cellOf(uLine, MODEL_COL_INDEX);
                boolean dup = rowNo > 0 && !seenRowNo.add(Integer.valueOf(rowNo));
                boolean known = rowNo > 0 && idxByRowNo.containsKey(Integer.valueOf(rowNo));
                if (known && !dup) {
                    List<Object> sLine = snap.rows.get(idxByRowNo.get(Integer.valueOf(rowNo)).intValue());
                    if (!isArrivalPlanModel(uModel) || Boolean.TRUE.equals(gapRowOf(sLine))) {
                        skippedRows++;
                    } else {
                        List<Map<String, Object>> list = new ArrayList<>();
                        // 只回写「机种列(O) + 时间列(U 起)」：
                        // 机种改名要能提交；A~N 是分组/料号等只读信息，改了也不该回写。
                        int cMax = Math.min(Math.min(snap.headers.length, uLine.size()), trackCol);
                        for (int c = 0; c < cMax; c++) {
                            if (c != MODEL_COL_INDEX && c < fixedCols) {
                                continue;
                            }
                            String sv = normNum(cellOf(sLine, c));
                            String uv = normNum(cellOf(uLine, c));
                            if (!sv.equals(uv)) {
                                list.add(editOf(rowNo, colLetter(c + 1), uv));
                                changedCells++;
                            }
                        }
                        if (!list.isEmpty()) {
                            cellEdits.put(Integer.valueOf(rowNo), list);
                        }
                    }
                } else if (isArrivalPlanModel(uModel)) {
                    // 新增行：锚在「本行复制的原行」之后，其次是「Excel 里上一行」之后
                    int anchor;
                    if (dup && known) {
                        anchor = idxByRowNo.get(Integer.valueOf(rowNo)).intValue() + 1;
                    } else if (prevRowNo > 0 && idxByRowNo.containsKey(Integer.valueOf(prevRowNo))) {
                        anchor = idxByRowNo.get(Integer.valueOf(prevRowNo)).intValue() + 1;
                    } else {
                        anchor = snapN;
                    }
                    pendingInserts.add(new Object[]{Integer.valueOf(anchor), uLine});
                } else {
                    skippedRows++;
                }
                if (rowNo > 0) {
                    prevRowNo = rowNo;
                }
            }
            return commitImportPlan(me, admin, snap, cellEdits, pendingInserts,
                    changedCells, skippedRows, fileName);
        }

        // ===== 兜底：老文件（没有行号列）才做内容比对 =====
        // 顺序对齐：上传文件若在任意位置插入了新「到料计划」行，则快照行指针不动，只消费上传指针。
        // 快照指针 i 必须钳在 [0, snapN]，否则快照走完后 i 会一直自增溢出成负数，
        // 导致 snap.rows.get(i+1) 抛 Index -2147483648 out of bounds。
        int i = 0;
        int j = 0;
        /** 快照里连跳这么多行仍对不上，就认为该上传行是快照外的新行，避免 O(n²) 空转 */
        final int maxSkip = 200;
        int skippedSinceMatch = 0;
        while (j < upN) {
            if (i >= snapN) {
                break; // 快照已走完，剩余上传行交给尾部新增逻辑
            }
            List<String> uLine = upRows.get(j);
            String uModel = cellOf(uLine, MODEL_COL_INDEX);
            List<Object> sLine = i < snapN ? snap.rows.get(i) : null;
            List<Object> sNextLine = i + 1 < snapN ? snap.rows.get(i + 1) : null;

            boolean curSame = sLine != null && sameArrivalRow(sLine, uLine, snap, fixedCols);
            boolean nextSame = !curSame && sNextLine != null
                    && sameArrivalRow(sNextLine, uLine, snap, fixedCols);

            if (curSame) {
                skippedSinceMatch = 0;
                int rowNo = i < snap.rowNos.size() && snap.rowNos.get(i) != null ? snap.rowNos.get(i) : -1;
                if (rowNo >= DATA_START_ROW && isArrivalPlanModel(uModel)
                        && !Boolean.TRUE.equals(gapRowOf(sLine))) {
                    List<Map<String, Object>> list = new ArrayList<>();
                    int cMax = Math.min(snap.headers.length, uLine.size());
                    for (int c = fixedCols; c < cMax; c++) {
                        String sv = normNum(cellOf(sLine, c));
                        String uv = normNum(cellOf(uLine, c));
                        if (!sv.equals(uv)) {
                            list.add(editOf(rowNo, colLetter(c + 1), uv));
                            changedCells++;
                        }
                    }
                    if (!list.isEmpty()) {
                        cellEdits.put(rowNo, list);
                    }
                }
                i++;
                j++;
                continue;
            }
            if (nextSame) {
                // 上传这一行在快照 i 与 i+1 之间：是新增行
                if (isArrivalPlanModel(uModel)) {
                    pendingInserts.add(new Object[]{Integer.valueOf(i), uLine});
                } else {
                    skippedRows++;
                }
                skippedSinceMatch = 0;
                j++;
                continue;
            }
            // 快照当前行不在上传里（被删或整组错位）：跳过快照行重新对齐。
            // 跳过太多仍对不上，就说明这一上传行不属于快照，按新增处理，避免无限空转。
            i++;
            skippedSinceMatch++;
            if (skippedSinceMatch >= maxSkip) {
                if (isArrivalPlanModel(uModel)) {
                    pendingInserts.add(new Object[]{Integer.valueOf(Math.max(0, i - 1)), uLine});
                } else {
                    skippedRows++;
                }
                skippedSinceMatch = 0;
                j++;
            }
        }

        // 尾部新增行：快照已走完，上传还有剩余
        while (j < upN) {
            List<String> uLine = upRows.get(j);
            String uModel = cellOf(uLine, MODEL_COL_INDEX);
            if (isArrivalPlanModel(uModel)) {
                pendingInserts.add(new Object[]{Integer.valueOf(snapN), uLine});
            } else {
                skippedRows++;
            }
            j++;
        }

        return commitImportPlan(me, admin, snap, cellEdits, pendingInserts,
                changedCells, skippedRows, fileName);
    }

    /** 写入阶段：安全阀通过后统一插行 + 批量写单元格，返回结果摘要 */
    private Map<String, Object> commitImportPlan(
            String me, boolean admin,
            ArrivalPlanSheetPatchStore.Snapshot snap,
            Map<Integer, List<Map<String, Object>>> cellEdits,
            List<Object[]> pendingInserts,
            int changedCells, int skippedRows, String fileName) throws Exception {
        int snapN = snap.rows.size();
        // ===== 安全阀（写库前）：正常只会补几行到料行 =====
        // 一次要插这么多，几乎必然是文件与快照对不上（列错位 / 表头不同 / 打开了别的表），
        // 直接拒绝，绝不往飞书灌数据。
        int maxInsert = Math.max(5, Math.max(1, snapN / 4));
        if (pendingInserts.size() > maxInsert) {
            throw new IllegalArgumentException("识别到 " + pendingInserts.size()
                    + " 行新增，远超合理范围（当前快照 " + snapN
                    + " 行）。请确认用本页「导出到Excel」生成的文件，且先点过「刷新」再导入。");
        }

        List<Map<String, Object>> newRowInfos = new ArrayList<>();
        List<Map<String, Object>> newRowEdits = new ArrayList<>();
        int newRows = 0;
        for (Object[] item : pendingInserts) {
            int anchorIdx = ((Integer) item[0]).intValue();
            @SuppressWarnings("unchecked")
            List<String> uLine = (List<String>) item[1];
            int rowNo = appendSnapshotRow(me, admin, uLine, snap, anchorIdx);
            List<Map<String, Object>> list = new ArrayList<>();
            collectNewRowEdits(uLine, snap, rowNo, list, newRowInfos);
            newRowEdits.addAll(list);
            newRows++;
        }
        if (!newRowEdits.isEmpty()) {
            // 新增行走独立写入：此刻飞书上该行的机种可能还没写进去，
            // 不能过 saveCells 的「机种含到料计划」校验，否则新行内容会被整体丢弃。
            writeNewRowCells(newRowEdits);
        }
        List<Map<String, Object>> edits = new ArrayList<>();
        for (List<Map<String, Object>> list : cellEdits.values()) {
            edits.addAll(list);
        }
        if (!edits.isEmpty()) {
            saveCells(me, edits);
        }
        styleCacheXlsx = null;
        styleCacheAt = 0L;

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("fileName", fileName);
        out.put("changedCells", changedCells);
        out.put("newRows", newRows);
        out.put("skippedRows", skippedRows);
        out.put("newRowInfos", newRowInfos);
        return out;
    }

    /** 新增行写回：先保证机种列有值，再批量写其余格（绕过 saveCells 的行校验） */
    private void writeNewRowCells(List<Map<String, Object>> edits) throws Exception {
        if (edits == null || edits.isEmpty()) {
            return;
        }
        // 按行号分组，先写 O 列机种，确保后续校验/公式能识别为到料行
        Map<Integer, List<Map<String, Object>>> byRow = new LinkedHashMap<>();
        for (Map<String, Object> e : edits) {
            int rowNo = toInt(e.get("rowNo"));
            if (rowNo < DATA_START_ROW) {
                continue;
            }
            byRow.computeIfAbsent(Integer.valueOf(rowNo), k -> new ArrayList<>()).add(e);
        }
        String colModel = colLetter(MODEL_COL_INDEX + 1);
        List<Map<String, Object>> batches = new ArrayList<>();
        // 先写机种
        for (Map.Entry<Integer, List<Map<String, Object>>> en : byRow.entrySet()) {
            for (Map<String, Object> e : en.getValue()) {
                String colKey = norm(String.valueOf(e.get("colKey"))).toUpperCase(Locale.ROOT);
                if (!colModel.equals(colKey)) {
                    continue;
                }
                String s = e.get("value") == null ? "" : String.valueOf(e.get("value"));
                if (s.isEmpty()) {
                    s = "到料计划";
                }
                batches.add(valueRange(en.getKey().intValue(), colKey, s));
            }
        }
        if (!batches.isEmpty()) {
            client.writeValuesBatch(spreadsheetToken, batches);
            batches.clear();
        }
        // 再写其余列
        for (Map.Entry<Integer, List<Map<String, Object>>> en : byRow.entrySet()) {
            for (Map<String, Object> e : en.getValue()) {
                String colKey = norm(String.valueOf(e.get("colKey"))).toUpperCase(Locale.ROOT);
                if (colModel.equals(colKey)) {
                    continue;
                }
                String s = e.get("value") == null ? "" : String.valueOf(e.get("value"));
                batches.add(valueRange(en.getKey().intValue(), colKey, s));
                if (batches.size() >= 100) {
                    client.writeValuesBatch(spreadsheetToken, batches);
                    batches.clear();
                }
            }
        }
        if (!batches.isEmpty()) {
            client.writeValuesBatch(spreadsheetToken, batches);
        }
    }

    /** 构造单个单元格的 values_batch_update 项 */
    private Map<String, Object> valueRange(int rowNo, String colKey, String value) {
        List<List<Object>> payload = new ArrayList<>();
        List<Object> one = new ArrayList<>();
        if (value == null || value.isEmpty()) {
            one.add(null);
        } else if (value.startsWith("=")) {
            one.add(value.substring(1));
        } else {
            Double d = tryNum(value);
            one.add(d == null ? value : d);
        }
        payload.add(one);
        Map<String, Object> vr = new LinkedHashMap<>();
        vr.put("range", sheetId + "!" + colKey + rowNo + ":" + colKey + rowNo);
        vr.put("values", payload);
        return vr;
    }

    /** 快照行与上传行是否同一行：A~N（不含机种列，机种列单独判断）完全一致。 */
    private static boolean sameRow(List<Object> sLine, List<String> uLine,
                                   ArrivalPlanSheetPatchStore.Snapshot snap, int fixedCols) {
        if (sLine == null || uLine == null) {
            return false;
        }
        for (int c = 0; c < MODEL_COL_INDEX; c++) {
            String sv = normNum(cellOf(sLine, c));
            String uv = normNum(cellOf(uLine, c));
            if (!sv.equals(uv)) {
                return false;
            }
        }
        return true;
    }

    /** A~N 相同且机种列（含「到料计划」变更）不同 → 视为新增行，而不是改原行 */
    private static boolean sameArrivalRow(List<Object> sLine, List<String> uLine,
                                          ArrivalPlanSheetPatchStore.Snapshot snap, int fixedCols) {
        if (!sameRow(sLine, uLine, snap, fixedCols)) {
            return false;
        }
        String sm = cellOf(sLine, MODEL_COL_INDEX);
        String um = norm(cellOf(uLine, MODEL_COL_INDEX));
        return normNum(sm).equals(normNum(um));
    }

    /** 新增行时收集该行全部非空格（A~T 与时间列一起提交） */
    private void collectNewRowEdits(List<String> uLine, ArrivalPlanSheetPatchStore.Snapshot snap,
                                    int rowNo, List<Map<String, Object>> edits,
                                    List<Map<String, Object>> newRowInfos) {
        int cMax = Math.min(snap.headers.length, uLine.size());
        for (int c = 0; c < cMax; c++) {
            String uv = norm(cellOf(uLine, c));
            if (uv.isEmpty()) {
                continue;
            }
            edits.add(editOf(rowNo, colLetter(c + 1), uv));
        }
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("rowNo", rowNo);
        info.put("model", cellOf(uLine, MODEL_COL_INDEX));
        newRowInfos.add(info);
    }

    private static int countNonEmpty(List<String> uLine, int maxCols) {
        int n = 0;
        int cMax = Math.min(maxCols, uLine.size());
        for (int c = 0; c < cMax; c++) {
            if (!norm(uLine.get(c)).isEmpty()) {
                n++;
            }
        }
        return n;
    }

    /** 数字统一文本化："100.0" → "100"，避免飞书 Number 与 Excel 文本误判 */
    private static String normNum(String v) {
        if (v == null || v.isEmpty()) {
            return "";
        }
        Double d = tryNum(v);
        return d == null ? v : ArrivalPlanXlsx.numText(d);
    }

    /** 新增到料行：同步插入飞书。优先插在快照里 anchorIdx 之前最近一条到料计划行的下一行（本组内），否则追加表尾。 */
    private int appendSnapshotRow(String viewer, boolean admin, List<String> uLine,
                                  ArrivalPlanSheetPatchStore.Snapshot snap, int anchorIdx) throws Exception {
        int beforeRowNo = 0;
        for (int k = anchorIdx - 1; k >= 0; k--) {
            List<Object> line = k < snap.rows.size() ? snap.rows.get(k) : null;
            if (line == null) {
                continue;
            }
            int rn = k < snap.rowNos.size() && snap.rowNos.get(k) != null ? snap.rowNos.get(k) : -1;
            if (rn >= DATA_START_ROW && isArrivalPlanModel(cellOf(line, MODEL_COL_INDEX))) {
                beforeRowNo = rn + 1;
                break;
            }
        }
        if (beforeRowNo < DATA_START_ROW) {
            JsonNode meta = client.sheetMeta(spreadsheetToken, sheetId);
            int rowCount = meta.path("grid_properties").path("row_count").asInt(1000);
            beforeRowNo = Math.max(DATA_START_ROW, lastDataRow(rowCount)) + 1;
        }
        return insertRowAt(viewer, admin, beforeRowNo);
    }

    /** 在 beforeRowNo 前插一行并带上本组 A~D、O 机种默认值，返回新行号 */
    private int insertRowAt(String viewer, boolean admin, int beforeRowNo) throws Exception {
        int startIndex;
        int seedFromRow1;
        if (beforeRowNo >= DATA_START_ROW) {
            startIndex = beforeRowNo - 1;
            seedFromRow1 = Math.max(DATA_START_ROW, beforeRowNo - 1);
        } else {
            JsonNode meta = client.sheetMeta(spreadsheetToken, sheetId);
            int rowCount = meta.path("grid_properties").path("row_count").asInt(1000);
            int last1 = lastDataRow(rowCount);
            startIndex = Math.max(DATA_START_ROW - 1, last1);
            seedFromRow1 = Math.max(DATA_START_ROW, last1);
        }
        GroupSeed seed = resolveGroupSeed(seedFromRow1);
        client.insertRows(spreadsheetToken, sheetId, startIndex, 1, "BEFORE");
        int firstRow1 = startIndex + 1;

        List<Map<String, Object>> bootstrap = new ArrayList<>();
        List<List<Object>> leftCols = new ArrayList<>();
        String owner = pickInsertOwner(admin, viewer, seed.owner);
        leftCols.add(List.of(
                insertCell(seed.project),
                insertCell(seed.type),
                insertCell(owner),
                insertCell(seed.process)));
        Map<String, Object> vrLeft = new LinkedHashMap<>();
        vrLeft.put("range", sheetId + "!A" + firstRow1 + ":D" + firstRow1);
        vrLeft.put("values", leftCols);
        bootstrap.add(vrLeft);
        String colModel = colLetter(MODEL_COL_INDEX + 1);
        List<List<Object>> colModelVals = new ArrayList<>();
        colModelVals.add(List.of("到料计划"));
        Map<String, Object> vrModel = new LinkedHashMap<>();
        vrModel.put("range", sheetId + "!" + colModel + firstRow1 + ":" + colModel + firstRow1);
        vrModel.put("values", colModelVals);
        bootstrap.add(vrModel);
        client.writeValuesBatch(spreadsheetToken, bootstrap);
        try {
            JsonNode m2 = client.sheetMeta(spreadsheetToken, sheetId);
            int colCount = m2.path("grid_properties").path("column_count").asInt(100);
            clearInsertedRowInheritedContent(firstRow1, firstRow1, insertRowStyleMaxCol(colCount));
        } catch (Exception ex) {
            log.warn("插行后清除继承公式失败（可忽略）row {}: {}", firstRow1, ex.getMessage());
        }
        try {
            applyInsertedRowFeishuStyles(firstRow1, firstRow1, insertRowStyleMaxCol(200));
        } catch (Exception ex) {
            log.warn("插行样式失败（可忽略）row {}: {}", firstRow1, ex.getMessage());
        }
        return firstRow1;
    }

    private boolean gapRowOf(List<Object> line) {
        java.util.List<Object> b = new java.util.ArrayList<>();
        for (int i = 1; i <= GAP_TYPE_COL_INDEX && i < line.size(); i++) {
            b.add(cellOf(line, i));
        }
        return isGapSummaryRow(b, cellOf(line, MODEL_COL_INDEX));
    }

    private static Map<String, Object> editOf(int rowNo, String colKey, String value) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("rowNo", rowNo);
        m.put("colKey", colKey);
        m.put("value", value);
        return m;
    }

    @SuppressWarnings("unchecked")
    private static List<String> stringList(Object o) {
        return o instanceof List ? (List<String>) o : new ArrayList<>();
    }

    private static List<List<Object>> rowList(Object o) {
        List<List<Object>> out = new ArrayList<>();
        if (o instanceof List) {
            for (Object line : (List<Object>) o) {
                if (line instanceof List) {
                    out.add(new ArrayList<>((List<Object>) line));
                }
            }
        }
        return out;
    }

    private static List<Integer> intList(Object o) {
        List<Integer> out = new ArrayList<>();
        if (o instanceof List) {
            for (Object v : (List<Object>) o) {
                try {
                    out.add(v instanceof Number ? ((Number) v).intValue() : Integer.parseInt(String.valueOf(v)));
                } catch (Exception ignored) {
                    out.add(-1);
                }
            }
        }
        return out;
    }

    private static String cellOf(List<?> line, int ci) {
        if (line == null || ci < 0 || ci >= line.size() || line.get(ci) == null) {
            return "";
        }
        return String.valueOf(line.get(ci)).trim();
    }

    /** 单元格转 int，取不到返回 fallback（"23.0" 也能取到 23） */
    private static int intOf(String v, int fallback) {
        String s = norm(v).replace(",", "");
        if (s.isEmpty()) {
            return fallback;
        }
        Double d = tryNum(s);
        return d == null ? fallback : (int) Math.round(d.doubleValue());
    }

    /**
     * 时间列表头归一化：把各种写法统一成「yyyy-MM」再比。
     * 支持 46447（飞书序列号）、Mar-27 / FEB-27（页面显示）、2027-03、2027/3/1、2027-03-01。
     * 认不出的一律返回 null（不参与比对）。
     */
    static String normTimeHeader(String raw) {
        String s = norm(raw).replace("`", "").trim();
        if (s.isEmpty()) {
            return null;
        }
        // 1) 飞书序列号（每月 1 号）
        Double serial = tryNum(s);
        if (serial != null) {
            double n = serial.doubleValue();
            if (n >= 30000 && n <= 80000) {
                java.time.LocalDate d = java.time.LocalDate.of(1899, 12, 30).plusDays((long) n);
                return String.format(java.util.Locale.ROOT, "%04d-%02d", d.getYear(), d.getMonthValue());
            }
            return null;
        }
        // 2) Mar-27 / March-27 / FEB-27
        java.util.regex.Matcher en = java.util.regex.Pattern
                .compile("^([A-Za-z]{3,9})\\s*[-/]\\s*(\\d{2,4})$").matcher(s);
        if (en.matches()) {
            int mon = monthFromAbbr(en.group(1));
            if (mon > 0) {
                int y = Integer.parseInt(en.group(2));
                if (y < 100) {
                    y += 2000;
                }
                return String.format(java.util.Locale.ROOT, "%04d-%02d", y, mon);
            }
        }
        // 3) 2027-03 / 2027/3 / 2027-03-01 / 2027/3/1
        java.util.regex.Matcher iso = java.util.regex.Pattern
                .compile("^(\\d{4})\\s*[-/]\\s*(\\d{1,2})(?:\\s*[-/]\\s*\\d{1,2})?$").matcher(s);
        if (iso.matches()) {
            int y = Integer.parseInt(iso.group(1));
            int m = Integer.parseInt(iso.group(2));
            if (m >= 1 && m <= 12 && y >= 1990 && y <= 2100) {
                return String.format(java.util.Locale.ROOT, "%04d-%02d", y, m);
            }
        }
        return null;
    }

    private static int monthFromAbbr(String name) {
        String n = norm(name).toLowerCase(Locale.ROOT);
        String[] full = {"january", "february", "march", "april", "may", "june",
                "july", "august", "september", "october", "november", "december"};
        for (int i = 0; i < full.length; i++) {
            if (full[i].equals(n) || full[i].startsWith(n.substring(0, Math.min(3, n.length())))) {
                return i + 1;
            }
        }
        return 0;
    }

    /**
     * 时间列表头比对：上传文件里的时间列，必须能归一化成与快照同一周期相同的月份。
     * 列数不符或月份对不上都返回错误文案；全部正常返回 null。
     */
    private String firstTimeHeaderMismatch(List<String> upHeaders, int hdrCols,
                                           ArrivalPlanSheetPatchStore.Snapshot snap) {
        List<String> snapHeaders = snap == null || snap.headers == null
                ? null : java.util.Arrays.asList(snap.headers);
        if (snapHeaders == null || snapHeaders.size() <= FIXED_HEADERS.size()) {
            return null;
        }
        List<String> snapTimes = new ArrayList<>();
        for (int c = FIXED_HEADERS.size(); c < snapHeaders.size(); c++) {
            String k = normTimeHeader(snapHeaders.get(c));
            if (k != null) {
                snapTimes.add(k);
            }
        }
        if (snapTimes.isEmpty()) {
            return null;
        }
        List<String> upTimes = new ArrayList<>();
        for (int c = FIXED_HEADERS.size(); c < hdrCols && c < upHeaders.size(); c++) {
            String k = normTimeHeader(upHeaders.get(c));
            if (k != null) {
                upTimes.add(k);
            }
        }
        if (upTimes.isEmpty()) {
            return null;
        }
        // 允许用户在中间插入新周期列，但原有周期必须都在，且顺序一致
        int k = 0;
        for (String up : upTimes) {
            if (k < snapTimes.size() && up.equals(snapTimes.get(k))) {
                k++;
            }
        }
        if (k < snapTimes.size()) {
            return "Excel 的时间列表头与当前页面不一致（页面 " + snapTimes.size()
                    + " 个周期，文件里能对上 " + k + " 个）。请重新点「导出到Excel」再填写；"
                    + "不要改动表头行，也不要插入/删除周期列。";
        }
        return null;
    }
}