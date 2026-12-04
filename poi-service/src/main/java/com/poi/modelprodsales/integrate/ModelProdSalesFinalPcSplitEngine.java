package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import com.poi.modelprodsales.ModelProdSalesHeaderNames;
import com.poi.modelprodsales.ModelProdSalesProdSalesDataSupport;
import com.poi.modelprodsales.ModelProdSalesWorkbookFinish;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 终表按「RD/智禾 PC」拆分（全新实现）。
 * <p>
 * 流程：数 PC → 每 PC 独立字节副本（可并行）→ 有「集团汇总」整页删除 →
 * 相关表（项目 + 当前配置厂别）先解合并 → 先删分厂非本 PC 套 → 再删项目非本 PC 套
 * （仍被分厂公式引用的项目套保留）→ 分厂上部 Total 强塞公式 → 一次项目信息绑定/样式 →
 * 落盘 xlsx。非相关 sheet（汇总、5001 等）跳过、原封不动。
 * <p>
 * 不做：重建集团汇总、对账、返修。多 PC 各自执行：一份失败不取消其它；成功与失败分开回报。
 */
public final class ModelProdSalesFinalPcSplitEngine {

    private static final Logger LOG = LoggerFactory.getLogger(ModelProdSalesFinalPcSplitEngine.class);

    public static final String PC_HEADER = "RD/智禾 PC";
    public static final String UNASSIGNED = "未填写PC";

    private static final Pattern SINGLE_CELL_REF = Pattern.compile(
            "^=?(?:'((?:[^']|'')*)'|([^'!]+))!\\$?([A-Za-z]{1,3})\\$?(\\d+)$");

    private ModelProdSalesFinalPcSplitEngine() {
    }

    /** 一份成功拆出的结果。 */
    public static final class Piece {
        public final String pc;
        public final int blocks;
        public final byte[] bytes;
        /** 非空表示数据已出、样式步骤有告警（仍算成功）。 */
        public final String styleNote;

        public Piece(String pc, int blocks, byte[] bytes, String styleNote) {
            this.pc = pc;
            this.blocks = blocks;
            this.bytes = bytes;
            this.styleNote = styleNote;
        }
    }

    /** 某一 PC 失败明细。 */
    public static final class Failure {
        public final String pc;
        public final String reason;

        public Failure(String pc, String reason) {
            this.pc = pc;
            this.reason = reason == null ? "" : reason;
        }
    }

    /** 整次拆分：成功与失败互不连带。 */
    public static final class Outcome {
        public final List<Piece> ok;
        public final List<Failure> fail;

        public Outcome(List<Piece> ok, List<Failure> fail) {
            this.ok = ok == null ? new ArrayList<Piece>() : ok;
            this.fail = fail == null ? new ArrayList<Failure>() : fail;
        }
    }

    public static Outcome split(byte[] source) throws Exception {
        if (source == null || source.length == 0) {
            throw new IllegalArgumentException("终表内容为空");
        }
        Map<String, Integer> counts = countPcBlocks(source);
        List<Map.Entry<String, Integer>> jobs = new ArrayList<Map.Entry<String, Integer>>();
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            if (UNASSIGNED.equals(entry.getKey())) {
                continue;
            }
            jobs.add(entry);
        }
        if (jobs.isEmpty()) {
            return new Outcome(new ArrayList<Piece>(), new ArrayList<Failure>());
        }
        if (jobs.size() == 1) {
            Map.Entry<String, Integer> only = jobs.get(0);
            List<Piece> ok = new ArrayList<Piece>();
            List<Failure> fail = new ArrayList<Failure>();
            try {
                ok.add(runOne(source, only.getKey(), only.getValue().intValue()));
            } catch (Exception ex) {
                fail.add(new Failure(only.getKey(), messageOf(ex)));
            }
            return new Outcome(ok, fail);
        }
        return splitParallel(source, jobs);
    }

    private static Outcome splitParallel(byte[] source, List<Map.Entry<String, Integer>> jobs)
            throws Exception {
        final YearMonth anchor = ModelProdSalesLayout.periodAnchor();
        int threads = Math.min(jobs.size(), Math.max(2, Runtime.getRuntime().availableProcessors()));
        LOG.info("终表拆分 {} 个 PC，{} 线程各自执行（失败不取消其它）",
                Integer.valueOf(jobs.size()), Integer.valueOf(threads));
        final AtomicInteger seq = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(threads, new java.util.concurrent.ThreadFactory() {
            @Override
            public Thread newThread(Runnable runnable) {
                Thread thread = new Thread(runnable, "mps-final-split-" + seq.incrementAndGet());
                thread.setDaemon(false);
                return thread;
            }
        });
        try {
            List<Future<Piece>> futures = new ArrayList<Future<Piece>>();
            List<String> pcs = new ArrayList<String>();
            for (int i = 0; i < jobs.size(); i++) {
                final Map.Entry<String, Integer> job = jobs.get(i);
                final byte[] copy = Arrays.copyOf(source, source.length);
                pcs.add(job.getKey());
                futures.add(pool.submit(new Callable<Piece>() {
                    @Override
                    public Piece call() throws Exception {
                        if (anchor != null) {
                            ModelProdSalesLayout.setPeriodAnchor(anchor);
                        }
                        try {
                            return runOne(copy, job.getKey(), job.getValue().intValue());
                        } finally {
                            clearThreadLocals();
                        }
                    }
                }));
            }
            List<Piece> ok = new ArrayList<Piece>();
            List<Failure> fail = new ArrayList<Failure>();
            for (int i = 0; i < futures.size(); i++) {
                String pc = pcs.get(i);
                try {
                    ok.add(futures.get(i).get());
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    fail.add(new Failure(pc, messageOf(cause)));
                    LOG.warn("拆分 PC「{}」失败（其它 PC 继续）: {}", pc, messageOf(cause));
                }
            }
            return new Outcome(ok, fail);
        } finally {
            pool.shutdownNow();
        }
    }

    private static Piece runOne(byte[] source, String pc, int blocks) throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(source));
        String styleNote = null;
        try {
            com.poi.bottleneck.BottleneckExcelUtils.removeXssfCalculationChainSafely(wb);
            dropGroupSummarySheets(wb);
            unmergeRelatedSheets(wb);
            deleteForeignPlantSuites(wb, pc);
            deleteForeignProjectSuites(wb, pc);
            rewritePlantTopTotals(wb);
            try {
                YearMonth targetYm = ModelProdSalesLayout.periodAnchor();
                if (targetYm == null) {
                    targetYm = YearMonth.now();
                }
                ModelProdSalesProjectInfoLinkSupport.applyWorkbook(wb, targetYm, true);
                ModelProdSalesProjectInfoLinkSupport.refreshProjectYieldAndThirdGroup(wb, targetYm);
            } catch (RuntimeException styleEx) {
                styleNote = "样式/项目信息绑定告警：" + messageOf(styleEx);
                LOG.warn("PC「{}」样式步骤失败，仍落盘：{}", pc, styleNote);
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            ModelProdSalesWorkbookFinish.writeValues(wb, bos);
            return new Piece(pc, blocks, bos.toByteArray(), styleNote);
        } finally {
            wb.close();
        }
    }

    /** 凡是「集团汇总」页一律删除；不重建。 */
    private static void dropGroupSummarySheets(XSSFWorkbook wb) {
        if (wb == null) {
            return;
        }
        for (int i = wb.getNumberOfSheets() - 1; i >= 0; i--) {
            String name = wb.getSheetName(i);
            if (ModelProdSalesConstants.isGroupSummarySheetName(name)) {
                wb.removeSheetAt(i);
            }
        }
    }

    /** 只解合并项目 + 配置厂别；其它 sheet 不动。 */
    private static void unmergeRelatedSheets(XSSFWorkbook wb) {
        if (wb == null) {
            return;
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null || !isRelatedSheet(sheet.getSheetName())) {
                continue;
            }
            for (int m = sheet.getNumMergedRegions() - 1; m >= 0; m--) {
                sheet.removeMergedRegion(m);
            }
        }
    }

    private static boolean isRelatedSheet(String name) {
        return ModelProdSalesConstants.isProjectSummarySheetName(name)
                || ModelProdSalesConstants.isActivePlantSheetName(name);
    }

    private static void deleteForeignPlantSuites(XSSFWorkbook wb, String pc) {
        if (wb == null || pc == null) {
            return;
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null || !ModelProdSalesConstants.isActivePlantSheetName(sheet.getSheetName())) {
                continue;
            }
            List<int[]> cuts = cutsDroppingOtherPc(sheet, pc, null);
            if (!cuts.isEmpty()) {
                ModelProdSalesSheetRowDelete.deleteRanges(wb, sheet, cuts,
                        ModelProdSalesFinalPcSplitEngine::isRelatedSheet);
            }
        }
    }

    /**
     * 分厂删完后：项目表删既非本 PC、又未被余下分厂公式引用的套。
     */
    private static void deleteForeignProjectSuites(XSSFWorkbook wb, String pc) {
        Sheet project = ModelProdSalesConstants.findProjectSummarySheet(wb);
        if (project == null) {
            return;
        }
        Set<Integer> referenced = ModelProdSalesFormulaRowShift.collectRowsPointingAt(
                wb, project.getSheetName(), new java.util.function.Predicate<String>() {
                    @Override
                    public boolean test(String sheetName) {
                        return ModelProdSalesConstants.isActivePlantSheetName(sheetName);
                    }
                });
        List<int[]> cuts = cutsDroppingOtherPc(project, pc, referenced);
        if (!cuts.isEmpty()) {
            ModelProdSalesSheetRowDelete.deleteRanges(wb, project, cuts,
                    ModelProdSalesFinalPcSplitEngine::isRelatedSheet);
        }
    }

    private static List<int[]> cutsDroppingOtherPc(Sheet sheet, String pc, Set<Integer> protectRows) {
        List<int[]> cuts = new ArrayList<int[]>();
        List<Suite> suites = scanSuites(sheet);
        if (suites.isEmpty()) {
            return cuts;
        }
        boolean useProtect = protectRows != null && !protectRows.isEmpty();
        List<Integer> kept = new ArrayList<Integer>();
        for (int s = 0; s < suites.size(); s++) {
            Suite suite = suites.get(s);
            boolean keep = pc.equals(suite.pc);
            if (!keep && useProtect && suiteTouches(suite, protectRows)) {
                keep = true;
            }
            if (keep) {
                kept.add(Integer.valueOf(s));
                continue;
            }
            int to = s + 1 < suites.size()
                    ? suites.get(s + 1).start - 1
                    : suite.end;
            addCutSkipping(cuts, suite.start, to, protectRows);
        }
        for (int k = 0; k + 1 < kept.size(); k++) {
            Suite left = suites.get(kept.get(k).intValue());
            Suite right = suites.get(kept.get(k + 1).intValue());
            addCutSkipping(cuts, left.end + 1, right.start - 1, protectRows);
        }
        return cuts;
    }

    private static void addCutSkipping(List<int[]> cuts, int from, int to, Set<Integer> protect) {
        if (cuts == null || to < from) {
            return;
        }
        if (protect == null || protect.isEmpty()) {
            cuts.add(new int[] { from, to });
            return;
        }
        int start = from;
        while (start <= to) {
            while (start <= to && protect.contains(Integer.valueOf(start))) {
                start++;
            }
            if (start > to) {
                break;
            }
            int end = start;
            while (end + 1 <= to && !protect.contains(Integer.valueOf(end + 1))) {
                end++;
            }
            cuts.add(new int[] { start, end });
            start = end + 1;
        }
    }

    private static boolean suiteTouches(Suite suite, Set<Integer> rows) {
        if (suite == null || rows == null || rows.isEmpty()) {
            return false;
        }
        for (int r = suite.start; r <= suite.end; r++) {
            if (rows.contains(Integer.valueOf(r))) {
                return true;
            }
        }
        return false;
    }

    private static void rewritePlantTopTotals(XSSFWorkbook wb) {
        if (wb == null) {
            return;
        }
        YearMonth anchor = ModelProdSalesLayout.periodAnchor();
        if (anchor == null) {
            anchor = YearMonth.now();
        }
        List<Integer> years = ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(anchor);
        ModelProdSalesColumnMap cols = new ModelProdSalesColumnMap(years, anchor);
        ModelProdSalesStyles styles = new ModelProdSalesStyles(wb);
        int dataStart0 = ModelProdSalesLayout.rowDataStart() - 1;
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null || !ModelProdSalesConstants.isActivePlantSheetName(sheet.getSheetName())) {
                continue;
            }
            try {
                List<Suite> left = scanSuites(sheet);
                if (!left.isEmpty() && left.get(0).start < dataStart0) {
                    continue;
                }
                int lastData0 = left.isEmpty()
                        ? dataStart0 - 1
                        : left.get(left.size() - 1).end;
                ModelProdSalesSheetTopTotalSupport.writeTopTotal(
                        sheet, cols, styles, lastData0, sheet.getSheetName());
            } catch (RuntimeException ignored) {
                // 单表 Total 失败不让整份 PC 失败
            }
        }
    }

    private static Map<String, Integer> countPcBlocks(byte[] source) throws Exception {
        Map<String, Integer> counts = new LinkedHashMap<String, Integer>();
        XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(source));
        try {
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                Sheet sheet = wb.getSheetAt(i);
                if (sheet == null || !ModelProdSalesConstants.isActivePlantSheetName(sheet.getSheetName())) {
                    continue;
                }
                for (Suite suite : scanSuites(sheet)) {
                    if (UNASSIGNED.equals(suite.pc)) {
                        continue;
                    }
                    Integer n = counts.get(suite.pc);
                    counts.put(suite.pc, Integer.valueOf(n == null ? 1 : n.intValue() + 1));
                }
            }
            return counts;
        } finally {
            wb.close();
        }
    }

    // ——— 套扫描（本引擎自有，不调用旧拆分类） ———

    private static final class Suite {
        final int start;
        final int end;
        final String pc;

        Suite(int start, int end, String pc) {
            this.start = start;
            this.end = end;
            this.pc = pc;
        }
    }

    private static List<Suite> scanSuites(Sheet sheet) {
        List<Suite> out = new ArrayList<Suite>();
        if (sheet == null) {
            return out;
        }
        try {
            int header = findHeaderRow(sheet);
            if (header < 0) {
                return out;
            }
            int catCol = categoryColumn(sheet, header);
            int pcCol = columnOf(sheet, header, PC_HEADER);
            int scanFrom = header;
            if (catCol < 0 || pcCol < 0) {
                int[] found = findColumns(sheet);
                if (catCol < 0) {
                    catCol = found[0];
                    scanFrom = Math.max(scanFrom, found[2]);
                }
                if (pcCol < 0) {
                    pcCol = found[1];
                    scanFrom = Math.max(scanFrom, found[3]);
                }
            }
            if (pcCol < 0 || catCol < 0) {
                return out;
            }
            int last = sheet.getLastRowNum();
            List<Integer> starts = new ArrayList<Integer>();
            for (int r = scanFrom + 1; r <= last; r++) {
                if (isSuiteStart(sheet, catCol, r)) {
                    starts.add(Integer.valueOf(r));
                }
            }
            for (int i = 0; i < starts.size(); i++) {
                int start = starts.get(i).intValue();
                int end = suiteEnd(sheet, start, catCol, last,
                        i + 1 < starts.size() ? starts.get(i + 1) : null);
                if (end < start) {
                    continue;
                }
                out.add(new Suite(start, end, resolvePc(sheet, start, end, pcCol)));
            }
        } catch (RuntimeException ignored) {
            return out;
        }
        return out;
    }

    private static int findHeaderRow(Sheet sheet) {
        int last = Math.min(sheet.getLastRowNum(), 200);
        int found = -1;
        for (int r = 0; r <= last; r++) {
            if (isHeaderRow(sheet, r)) {
                found = r;
            }
        }
        int preferred = preferredHeader0(sheet);
        if (preferred >= 0 && preferred <= last && isHeaderRow(sheet, preferred)
                && columnOf(sheet, preferred, PC_HEADER) >= 0
                && categoryColumn(sheet, preferred) >= 0) {
            return preferred;
        }
        return found;
    }

    private static int preferredHeader0(Sheet sheet) {
        if (ModelProdSalesConstants.isProjectSummarySheetName(sheet.getSheetName())) {
            return ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        }
        return ModelProdSalesLayout.rowHeader() - 1;
    }

    private static boolean isHeaderRow(Sheet sheet, int row0) {
        if (categoryColumn(sheet, row0) < 0) {
            return false;
        }
        return columnOf(sheet, row0, "部门") >= 0
                || columnOf(sheet, row0, "项目号") >= 0
                || columnOf(sheet, row0, PC_HEADER) >= 0;
    }

    private static int[] findColumns(Sheet sheet) {
        int[] out = new int[] { -1, -1, -1, -1 };
        int last = Math.min(sheet.getLastRowNum(), 200);
        for (int r = 0; r <= last; r++) {
            if (out[0] < 0) {
                int cat = categoryColumn(sheet, r);
                if (cat >= 0) {
                    out[0] = cat;
                    out[2] = r;
                }
            }
            if (out[1] < 0) {
                int pc = columnOf(sheet, r, PC_HEADER);
                if (pc >= 0) {
                    out[1] = pc;
                    out[3] = r;
                }
            }
        }
        return out;
    }

    private static int categoryColumn(Sheet sheet, int row0) {
        int cat = columnOf(sheet, row0, ModelProdSalesLayout.HEADER_CATEGORY);
        if (cat >= 0) {
            return cat;
        }
        return columnOf(sheet, row0, "业务分类");
    }

    private static int suiteEnd(Sheet sheet, int start, int catCol, int last, Integer nextStart) {
        int end;
        if (nextStart != null) {
            end = Math.min(last, nextStart.intValue() - 1);
        } else {
            int len = ModelProdSalesBizSuiteWalkSupport.suiteLengthAt(sheet, start, catCol, last);
            if (len <= 0) {
                return start;
            }
            end = Math.min(last, start + len - 1);
        }
        return trimTail(sheet, start, end, catCol);
    }

    private static int trimTail(Sheet sheet, int start, int end, int catCol) {
        Set<String> seen = new HashSet<String>();
        int cut = end;
        for (int r = start; r <= end; r++) {
            String text = categoryText(sheet, r, catCol);
            if (text.isEmpty()) {
                continue;
            }
            if (ModelProdSalesSheetBalanceSupport.ROW_RD_REPAIR.equals(text)
                    || ModelProdSalesSheetBalanceSupport.ROW_RECONCILE.equals(text)) {
                cut = r - 1;
                break;
            }
            if (seen.contains(text)
                    && (text.contains("瓶颈投产-物料") || text.contains("瓶颈投产-产能"))) {
                cut = r - 1;
                break;
            }
            seen.add(text);
        }
        return Math.max(start, Math.min(end, cut));
    }

    private static boolean isSuiteStart(Sheet sheet, int catCol, int row0) {
        String text = categoryText(sheet, row0, catCol);
        if (text.isEmpty()) {
            return false;
        }
        if (ModelProdSalesSheetBalanceSupport.ROW_RD_REPAIR.equals(text)
                || ModelProdSalesSheetBalanceSupport.ROW_RECONCILE.equals(text)) {
            return false;
        }
        return ModelProdSalesConstants.isSalesForecastBizCategory(text);
    }

    private static String categoryText(Sheet sheet, int row0, int col0) {
        try {
            String cat = ModelProdSalesCellReader.read(sheet, row0, col0);
            return cat == null ? "" : cat.trim();
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    private static String resolvePc(Sheet sheet, int start, int end, int pcCol) {
        for (int r = start; r <= end; r++) {
            String direct = pcText(sheet, r, pcCol);
            if (!direct.isEmpty()) {
                return direct;
            }
        }
        int merged = mergedFirstRow(sheet, start, pcCol);
        if (merged >= 0) {
            String text = pcText(sheet, merged, pcCol);
            if (!text.isEmpty()) {
                return text;
            }
        }
        return UNASSIGNED;
    }

    private static String pcText(Sheet sheet, int row0, int col0) {
        String followed = followProjectCell(sheet == null ? null : sheet.getWorkbook(),
                rawFormula(sheet, row0, col0));
        if (followed != null && !followed.trim().isEmpty()) {
            return followed.trim();
        }
        String shown = ModelProdSalesCellReader.read(sheet, row0, col0);
        return shown == null ? "" : shown.trim();
    }

    private static String rawFormula(Sheet sheet, int row0, int col0) {
        if (sheet == null || row0 < 0 || col0 < 0) {
            return "";
        }
        Row row = sheet.getRow(row0);
        if (row == null) {
            return "";
        }
        Cell cell = row.getCell(col0);
        if (cell == null || cell.getCellType() != CellType.FORMULA) {
            return "";
        }
        String formula = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(cell);
        return formula == null ? "" : formula.trim();
    }

    private static String followProjectCell(Workbook workbook, String formula) {
        if (workbook == null || formula == null) {
            return "";
        }
        Matcher matcher = SINGLE_CELL_REF.matcher(formula.trim());
        if (!matcher.matches()) {
            return "";
        }
        String quoted = matcher.group(1);
        String sheetName = quoted != null ? quoted.replace("''", "'") : matcher.group(2);
        Sheet target = workbook.getSheet(sheetName);
        if (target == null && ModelProdSalesConstants.isProjectSummarySheetName(sheetName)) {
            target = ModelProdSalesConstants.findProjectSummarySheet(workbook);
        }
        if (target == null) {
            return "";
        }
        int col;
        int row0;
        try {
            col = CellReference.convertColStringToIndex(matcher.group(3));
            row0 = Integer.parseInt(matcher.group(4)) - 1;
        } catch (RuntimeException ignored) {
            return "";
        }
        if (row0 < 0 || col < 0 || row0 > target.getLastRowNum()) {
            return "";
        }
        try {
            String value = ModelProdSalesCellReader.read(target, row0, col);
            return value == null ? "" : value;
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    private static int mergedFirstRow(Sheet sheet, int row, int col) {
        int n = sheet.getNumMergedRegions();
        for (int i = 0; i < n; i++) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (region != null && region.isInRange(row, col)) {
                return region.getFirstRow();
            }
        }
        return -1;
    }

    private static int columnOf(Sheet sheet, int row0, String header) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            return -1;
        }
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            if (ModelProdSalesHeaderNames.same(header, ModelProdSalesCellReader.read(sheet, row0, c))) {
                return c;
            }
        }
        return -1;
    }

    private static void clearThreadLocals() {
        ModelProdSalesCellReader.clearCaches();
        ModelProdSalesExcelFormula.clearRemembered();
        ModelProdSalesPlantColBind.clear();
        ModelProdSalesHeaderCatalog.useOutputScope(null);
        ModelProdSalesSheetBuilder.endDownwardMerges();
        ModelProdSalesLayout.clearPeriodAnchor();
    }

    private static String messageOf(Throwable ex) {
        if (ex == null) {
            return "未知错误";
        }
        String msg = ex.getMessage();
        return msg == null || msg.trim().isEmpty() ? ex.getClass().getSimpleName() : msg.trim();
    }
}
