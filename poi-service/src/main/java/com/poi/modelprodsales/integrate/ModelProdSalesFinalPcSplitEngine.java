package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import com.poi.modelprodsales.ModelProdSalesHeaderNames;
import com.poi.modelprodsales.ModelProdSalesProdSalesDataSupport;
import com.poi.modelprodsales.ModelProdSalesWorkbookFinish;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Name;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFTable;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTWorksheet;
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

    /** 一个人拆出来的文件，或这个人失败的原因。 */
    public static final class SplitOutcome {
        public final String pc;
        public final byte[] bytes;
        public final String error;

        public SplitOutcome(String pc, byte[] bytes, String error) {
            this.pc = pc;
            this.bytes = bytes;
            this.error = error;
        }
    }

    /**
     * 页面「拆分」走宏①：只留项目和分厂，清空上部合计和返修，删掉别人的套，重写项目瓶颈合计。
     * 不入库，不改原文件。
     */
    public static byte[] splitLikeMacro(byte[] source, String person) throws Exception {
        String pc = person == null ? "" : person.trim();
        if (pc.isEmpty()) {
            throw new IllegalArgumentException("请选择一个人");
        }
        if (source == null || source.length == 0) {
            throw new IllegalArgumentException("终表内容为空");
        }
        SplitClock clock = new SplitClock();
        XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(source));
        clock.step("打开");
        try {
            prepareSplitWorkbook(wb, clock);
            byte[] bytes = applyPerson(wb, pc, clock);
            clock.log(pc);
            return bytes;
        } catch (RuntimeException ex) {
            clock.step("失败");
            clock.log(pc);
            throw ex;
        } finally {
            wb.close();
        }
    }

    /**
     * 全部的人各拆一份。终表只打开一次，丢掉不进副本的表并去掉筛选后做成快照，
     * 再按人各写一份。一个人失败不取消其他人。
     */
    public static List<SplitOutcome> splitAllLikeMacro(byte[] source) throws Exception {
        if (source == null || source.length == 0) {
            throw new IllegalArgumentException("终表内容为空");
        }
        SplitClock prepare = new SplitClock();
        byte[] snapshot;
        List<String> people;
        XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(source));
        prepare.step("打开");
        try {
            prepareSplitWorkbook(wb, prepare);
            people = peopleOn(wb);
            if (people.isEmpty()) {
                throw new IllegalArgumentException("终表里没有可拆的「RD/智禾 PC」");
            }
            ByteArrayOutputStream snap = new ByteArrayOutputStream();
            wb.write(snap);
            snapshot = snap.toByteArray();
            prepare.step("快照");
        } finally {
            wb.close();
        }
        prepare.log("准备 人数=" + people.size());
        List<SplitOutcome> out = new ArrayList<SplitOutcome>();
        for (int i = 0; i < people.size(); i++) {
            String pc = people.get(i);
            SplitClock clock = new SplitClock();
            XSSFWorkbook one = new XSSFWorkbook(new ByteArrayInputStream(snapshot));
            clock.step("打开快照");
            try {
                byte[] bytes = applyPerson(one, pc, clock);
                clock.log(pc);
                out.add(new SplitOutcome(pc, bytes, null));
            } catch (Exception ex) {
                clock.step("失败");
                clock.log(pc);
                String reason = ex.getMessage() == null ? "拆分失败" : ex.getMessage();
                out.add(new SplitOutcome(pc, null, reason));
            } finally {
                one.close();
            }
        }
        return out;
    }

    private static void prepareSplitWorkbook(XSSFWorkbook wb, SplitClock clock) {
        com.poi.bottleneck.BottleneckExcelUtils.removeXssfCalculationChainSafely(wb);
        for (int i = wb.getNumberOfSheets() - 1; i >= 0; i--) {
            if (!macroKeepsSheet(wb.getSheetName(i))) {
                wb.removeSheetAt(i);
            }
        }
        clock.step("去表");
        clearFilters(wb);
        clock.step("去筛选");
    }

    private static byte[] applyPerson(XSSFWorkbook wb, String pc, SplitClock clock) throws Exception {
        Sheet project = ModelProdSalesConstants.findProjectSummarySheet(wb);
        if (project == null) {
            throw new IllegalArgumentException("副本里没有项目表。");
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet != null && macroPlantSheet(sheet.getSheetName())) {
                clearPlantUpper(sheet);
            }
        }
        clock.step("清上部");
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet != null && macroPlantSheet(sheet.getSheetName())) {
                clearPlantRepair(sheet);
            }
        }
        clock.step("清返修");
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null || !macroPlantSheet(sheet.getSheetName())) {
                continue;
            }
            requirePcColumn(sheet);
            List<int[]> cuts = cutsDroppingOtherPc(sheet, pc, null);
            if (!cuts.isEmpty()) {
                ModelProdSalesSheetRowDelete.deleteRanges(wb, sheet, cuts,
                        ModelProdSalesFinalPcSplitEngine::macroKeepsSheet);
            }
        }
        clock.step("删分厂套");
        requirePcColumn(project);
        int kept = 0;
        for (Suite suite : scanSuites(project)) {
            if (pc.equals(suite.pc)) {
                kept++;
            }
        }
        List<int[]> projectCuts = cutsDroppingOtherPc(project, pc, null);
        if (!projectCuts.isEmpty()) {
            ModelProdSalesSheetRowDelete.deleteRanges(wb, project, projectCuts,
                    ModelProdSalesFinalPcSplitEngine::macroKeepsSheet);
        }
        clock.step("删项目套");
        if (kept < 1) {
            throw new IllegalArgumentException("没有留下这个人的套。");
        }
        refreshProjectBottleneck(wb);
        clock.step("瓶颈");
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        ModelProdSalesWorkbookFinish.write(wb, bos);
        clock.step("写出");
        return bos.toByteArray();
    }

    private static List<String> peopleOn(XSSFWorkbook wb) {
        LinkedHashMap<String, Boolean> names = new LinkedHashMap<String, Boolean>();
        List<Sheet> projects = new ArrayList<Sheet>();
        List<Sheet> plants = new ArrayList<Sheet>();
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null) {
                continue;
            }
            String name = sheet.getSheetName();
            if (ModelProdSalesConstants.isProjectSummarySheetName(name)) {
                projects.add(sheet);
            } else if (macroPlantSheet(name)) {
                plants.add(sheet);
            }
        }
        collectPeople(projects, names);
        collectPeople(plants, names);
        return new ArrayList<String>(names.keySet());
    }

    private static final class SplitClock {
        private final long origin = System.nanoTime();
        private long mark = origin;
        private final StringBuilder text = new StringBuilder();

        void step(String name) {
            long now = System.nanoTime();
            if (text.length() > 0) {
                text.append(' ');
            }
            text.append(name).append('=').append((now - mark) / 1000000L).append("ms");
            mark = now;
        }

        void log(String who) {
            long total = (System.nanoTime() - origin) / 1000000L;
            LOG.warn("拆分耗时 {} {} 合计={}ms", who, text, Long.valueOf(total));
        }
    }

    /** 项目表和分厂表上出现过的「RD/智禾 PC」，顺序与宏问人一致。 */
    public static List<String> listPeople(byte[] source) throws Exception {
        if (source == null || source.length == 0) {
            throw new IllegalArgumentException("终表内容为空");
        }
        XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(source));
        SplitClock clock = new SplitClock();
        clock.step("打开");
        try {
            LinkedHashMap<String, Boolean> names = new LinkedHashMap<String, Boolean>();
            List<Sheet> projects = new ArrayList<Sheet>();
            List<Sheet> plants = new ArrayList<Sheet>();
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                Sheet sheet = wb.getSheetAt(i);
                if (sheet == null) {
                    continue;
                }
                String name = sheet.getSheetName();
                if (ModelProdSalesConstants.isProjectSummarySheetName(name)) {
                    projects.add(sheet);
                } else if (macroPlantSheet(name)) {
                    plants.add(sheet);
                }
            }
            collectPeople(projects, names);
            collectPeople(plants, names);
            clock.step("列人");
            List<String> people = new ArrayList<String>(names.keySet());
            clock.log("列人 人数=" + people.size());
            return people;
        } finally {
            wb.close();
        }
    }

    private static void collectPeople(List<Sheet> sheets, LinkedHashMap<String, Boolean> names) {
        if (sheets == null || names == null) {
            return;
        }
        for (int i = 0; i < sheets.size(); i++) {
            Sheet sheet = sheets.get(i);
            for (Suite suite : scanSuites(sheet)) {
                if (suite.pc == null || suite.pc.isEmpty() || UNASSIGNED.equals(suite.pc)) {
                    continue;
                }
                names.put(suite.pc, Boolean.TRUE);
            }
        }
    }

    private static void requirePcColumn(Sheet sheet) {
        int header = findHeaderRow(sheet);
        if (header < 0 || columnOf(sheet, header, PC_HEADER) < 0) {
            String name = sheet == null ? "" : sheet.getSheetName();
            throw new IllegalArgumentException("「" + name + "」找不到「RD/智禾 PC」列。");
        }
    }

    /** 项目表，或分厂表（含 1000_2，不含 1000_旧、集团汇总、5001）。 */
    private static boolean macroKeepsSheet(String name) {
        return ModelProdSalesConstants.isProjectSummarySheetName(name) || macroPlantSheet(name);
    }

    private static boolean macroPlantSheet(String name) {
        if (name == null) {
            return false;
        }
        String trimmed = name.trim();
        if (trimmed.endsWith("_旧")) {
            return false;
        }
        if (ModelProdSalesConstants.isActivePlantSheetName(trimmed)) {
            return true;
        }
        int p = trimmed.lastIndexOf('_');
        if (p < 1 || p >= trimmed.length() - 1) {
            return false;
        }
        String tail = trimmed.substring(p + 1);
        if (!tail.matches("\\d+")) {
            return false;
        }
        return ModelProdSalesConstants.isActivePlantSheetName(trimmed.substring(0, p));
    }

    /** 去掉项目表和分厂表上的筛选，并把筛选藏起来的行显示出来。 */
    private static void clearFilters(XSSFWorkbook wb) {
        if (wb == null) {
            return;
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet instanceof XSSFSheet && macroKeepsSheet(sheet.getSheetName())) {
                clearOneSheetFilter(wb, (XSSFSheet) sheet);
            }
        }
    }

    private static void clearOneSheetFilter(XSSFWorkbook wb, XSSFSheet sheet) {
        CTWorksheet ct = sheet.getCTWorksheet();
        List<CellRangeAddress> ranges = new ArrayList<CellRangeAddress>();
        if (ct.isSetAutoFilter()) {
            addFilterRange(ranges, ct.getAutoFilter().getRef());
            ct.unsetAutoFilter();
        }
        List<XSSFTable> tables = sheet.getTables();
        for (int i = 0; i < tables.size(); i++) {
            XSSFTable table = tables.get(i);
            if (table == null || table.getCTTable() == null || !table.getCTTable().isSetAutoFilter()) {
                continue;
            }
            String ref = table.getCTTable().getAutoFilter().getRef();
            if (ref == null || ref.isEmpty()) {
                ref = table.getCTTable().getRef();
            }
            addFilterRange(ranges, ref);
            table.getCTTable().unsetAutoFilter();
        }
        int sheetIndex = wb.getSheetIndex(sheet);
        List<Name> names = new ArrayList<Name>(wb.getAllNames());
        for (int i = names.size() - 1; i >= 0; i--) {
            Name name = names.get(i);
            if (name == null || name.getSheetIndex() != sheetIndex) {
                continue;
            }
            String title = name.getNameName();
            if (title != null && title.endsWith("FilterDatabase")) {
                wb.removeName(name);
            }
        }
        for (int i = 0; i < ranges.size(); i++) {
            CellRangeAddress range = ranges.get(i);
            int last = sheet.getLastRowNum();
            int from = Math.max(0, range.getFirstRow());
            int to = Math.min(last, range.getLastRow());
            for (int r = from; r <= to; r++) {
                Row row = sheet.getRow(r);
                if (row instanceof XSSFRow && row.getZeroHeight()) {
                    row.setZeroHeight(false);
                }
            }
        }
    }

    private static void addFilterRange(List<CellRangeAddress> ranges, String ref) {
        if (ranges == null || ref == null || ref.trim().isEmpty()) {
            return;
        }
        try {
            ranges.add(CellRangeAddress.valueOf(ref.trim()));
        } catch (RuntimeException ignored) {
            // 筛选区域写坏时只去掉筛选，不挡这次拆分
        }
    }

    private static void clearPlantUpper(Sheet sheet) {
        int header = findHeaderRow(sheet);
        if (header < 3) {
            return;
        }
        int lastCol = headerLastCol(sheet, header);
        if (lastCol < 0) {
            return;
        }
        clearContents(sheet, 0, header - 3, 0, lastCol);
    }

    private static void clearPlantRepair(Sheet sheet) {
        int header = findHeaderRow(sheet);
        if (header < 1) {
            return;
        }
        int catCol = categoryColumn(sheet, header);
        if (catCol < 0) {
            catCol = columnOf(sheet, header, "业务分类");
        }
        int deptCol = columnOf(sheet, header, "部门");
        int dataStart = header + 1;
        int configured = ModelProdSalesLayout.rowDataStart() - 1;
        if (configured > dataStart) {
            dataStart = configured;
        }
        int lastCol = headerLastCol(sheet, header);
        int lastRow = sheet.getLastRowNum();
        if (lastRow > dataStart + 30000) {
            lastRow = dataStart + 30000;
        }
        if (lastRow < dataStart) {
            return;
        }
        int start = -1;
        for (int r = dataStart; r <= lastRow; r++) {
            if (rowHasRepairMark(sheet, r, catCol, deptCol, lastCol)) {
                start = r;
                break;
            }
        }
        if (start < 0) {
            return;
        }
        clearContents(sheet, start, lastRow, 0, Math.max(lastCol, 0));
    }

    private static boolean rowHasRepairMark(Sheet sheet, int row0, int catCol, int deptCol, int lastCol) {
        if (textHasRepair(pcText(sheet, row0, 7))) {
            return true;
        }
        if (deptCol >= 0 && textHasRepair(pcText(sheet, row0, deptCol))) {
            return true;
        }
        if (catCol >= 0 && textHasRepair(pcText(sheet, row0, catCol))) {
            return true;
        }
        int end = Math.max(lastCol, Math.max(deptCol, catCol));
        for (int c = 0; c <= end; c++) {
            if (textHasRepair(pcText(sheet, row0, c))) {
                return true;
            }
        }
        return false;
    }

    private static boolean textHasRepair(String text) {
        return text != null && text.contains("返修");
    }

    private static void clearContents(Sheet sheet, int r1, int r2, int c1, int c2) {
        for (int r = r1; r <= r2; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = c1; c <= c2; c++) {
                if (!mergeOrigin(sheet, r, c)) {
                    continue;
                }
                Cell cell = row.getCell(c);
                if (cell == null) {
                    continue;
                }
                try {
                    cell.setBlank();
                } catch (RuntimeException ignored) {
                    // 合并格非左上角清不掉，跳过
                }
            }
        }
    }

    private static boolean mergeOrigin(Sheet sheet, int row, int col) {
        int n = sheet.getNumMergedRegions();
        for (int i = 0; i < n; i++) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (region != null && region.isInRange(row, col)) {
                return region.getFirstRow() == row && region.getFirstColumn() == col;
            }
        }
        return true;
    }

    private static int headerLastCol(Sheet sheet, int header) {
        Row row = sheet == null ? null : sheet.getRow(header);
        if (row == null || row.getLastCellNum() <= 0) {
            return -1;
        }
        return row.getLastCellNum() - 1;
    }

    /** 项目「瓶颈物料」周、月改成 SUM(各分厂最新表的「瓶颈投产-物料」)。 */
    private static void refreshProjectBottleneck(XSSFWorkbook wb) {
        Sheet project = ModelProdSalesConstants.findProjectSummarySheet(wb);
        if (project == null) {
            return;
        }
        int header = findHeaderRow(project);
        int catCol = categoryColumn(project, header);
        if (header < 0 || catCol < 0) {
            return;
        }
        Map<Integer, Integer> projectOcc = occurrenceByStart(project, header);
        Map<String, List<PlantBn>> plantRows = new LinkedHashMap<String, List<PlantBn>>();
        List<Sheet> plants = latestPlantSheets(wb);
        for (int i = 0; i < plants.size(); i++) {
            Sheet plant = plants.get(i);
            int plantHeader = findHeaderRow(plant);
            int plantCat = categoryColumn(plant, plantHeader);
            if (plantHeader < 0 || plantCat < 0) {
                continue;
            }
            Map<Integer, Integer> occ = occurrenceByStart(plant, plantHeader);
            for (Suite suite : scanSuites(plant)) {
                Integer n = occ.get(Integer.valueOf(suite.start));
                if (n == null) {
                    continue;
                }
                int bnRow = -1;
                for (int r = suite.start; r <= suite.end; r++) {
                    if ("瓶颈投产-物料".equals(categoryText(plant, r, plantCat))) {
                        bnRow = r;
                        break;
                    }
                }
                if (bnRow < 0) {
                    continue;
                }
                String id = suiteKey(plant, plantHeader, suite.start) + "\u0001" + n.intValue();
                List<PlantBn> list = plantRows.get(id);
                if (list == null) {
                    list = new ArrayList<PlantBn>();
                    plantRows.put(id, list);
                }
                list.add(new PlantBn(plant, bnRow));
            }
        }
        int lastCol = headerLastCol(project, header);
        int lastRow = project.getLastRowNum();
        for (int r = header + 1; r <= lastRow; r++) {
            if (!isProjectBottleneck(categoryText(project, r, catCol))) {
                continue;
            }
            int suiteRow = salesStartAbove(project, r, catCol);
            if (suiteRow < 0) {
                continue;
            }
            Integer occ = projectOcc.get(Integer.valueOf(suiteRow));
            if (occ == null) {
                continue;
            }
            String id = suiteKey(project, header, suiteRow) + "\u0001" + occ.intValue();
            List<PlantBn> hits = plantRows.get(id);
            if (hits == null || hits.isEmpty()) {
                continue;
            }
            for (int c = 0; c <= lastCol; c++) {
                String label = headerLabel(project, header, c);
                if (!isWeekOrMonth(label)) {
                    continue;
                }
                StringBuilder parts = new StringBuilder();
                for (int h = 0; h < hits.size(); h++) {
                    PlantBn hit = hits.get(h);
                    int plantHeader = findHeaderRow(hit.sheet);
                    int plantCol = columnOf(hit.sheet, plantHeader, label);
                    if (plantCol < 0) {
                        continue;
                    }
                    if (parts.length() > 0) {
                        parts.append(',');
                    }
                    parts.append("IFERROR('")
                            .append(hit.sheet.getSheetName().replace("'", "''"))
                            .append("'!")
                            .append(CellReference.convertNumToColString(plantCol))
                            .append(hit.row0 + 1)
                            .append(",0)");
                }
                if (parts.length() == 0) {
                    continue;
                }
                Row row = project.getRow(r);
                if (row == null) {
                    row = project.createRow(r);
                }
                Cell cell = row.getCell(c);
                if (cell == null) {
                    cell = row.createCell(c);
                }
                cell.setCellFormula("SUM(" + parts + ")");
            }
        }
    }

    private static boolean isProjectBottleneck(String text) {
        if (text == null) {
            return false;
        }
        String trimmed = text.trim();
        return trimmed.contains("瓶颈物料") && !trimmed.contains("投产");
    }

    private static boolean isWeekOrMonth(String label) {
        if (label == null || label.isEmpty()) {
            return false;
        }
        if (ModelProdSalesProjectBottleneckRollupSupport.isWeekLabel(label)) {
            return true;
        }
        return label.matches("\\d{4}-\\d{2}");
    }

    private static String headerLabel(Sheet sheet, int header, int col) {
        String text = ModelProdSalesCellReader.read(sheet, header, col);
        return text == null ? "" : text.trim();
    }

    private static int salesStartAbove(Sheet sheet, int row0, int catCol) {
        for (int r = row0; r >= 0; r--) {
            if (isSuiteStart(sheet, catCol, r)) {
                return r;
            }
        }
        return -1;
    }

    private static Map<Integer, Integer> occurrenceByStart(Sheet sheet, int header) {
        Map<Integer, Integer> out = new LinkedHashMap<Integer, Integer>();
        Map<String, Integer> seen = new LinkedHashMap<String, Integer>();
        for (Suite suite : scanSuites(sheet)) {
            String key = suiteKey(sheet, header, suite.start);
            Integer n = seen.get(key);
            int next = n == null ? 1 : n.intValue() + 1;
            seen.put(key, Integer.valueOf(next));
            out.put(Integer.valueOf(suite.start), Integer.valueOf(next));
        }
        return out;
    }

    private static String suiteKey(Sheet sheet, int header, int row0) {
        String[] titles = new String[] { "项目号", "机种-DP/MRP", "客户", "配置" };
        StringBuilder parts = new StringBuilder();
        boolean any = false;
        for (int i = 0; i < titles.length; i++) {
            int col = columnOf(sheet, header, titles[i]);
            String text = col < 0 ? "" : pcText(sheet, row0, col);
            parts.append('|').append(text);
            if (!text.isEmpty()) {
                any = true;
            }
        }
        if (!any) {
            return "|row" + (row0 + 1);
        }
        return parts.toString();
    }

    private static List<Sheet> latestPlantSheets(XSSFWorkbook wb) {
        LinkedHashMap<String, Sheet> best = new LinkedHashMap<String, Sheet>();
        LinkedHashMap<String, Integer> rank = new LinkedHashMap<String, Integer>();
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null || !macroPlantSheet(sheet.getSheetName())) {
                continue;
            }
            String base = plantBase(sheet.getSheetName());
            if (base.isEmpty()) {
                continue;
            }
            int n = plantRank(sheet.getSheetName(), base);
            Integer prev = rank.get(base);
            if (prev == null || n > prev.intValue()) {
                best.put(base, sheet);
                rank.put(base, Integer.valueOf(n));
            }
        }
        return new ArrayList<Sheet>(best.values());
    }

    private static String plantBase(String name) {
        if (name == null) {
            return "";
        }
        String trimmed = name.trim();
        if (ModelProdSalesConstants.isActivePlantSheetName(trimmed)) {
            return trimmed;
        }
        int p = trimmed.lastIndexOf('_');
        if (p < 1) {
            return "";
        }
        String head = trimmed.substring(0, p);
        String tail = trimmed.substring(p + 1);
        if (ModelProdSalesConstants.isActivePlantSheetName(head)
                && (tail.matches("\\d+") || "旧".equals(tail))) {
            return head;
        }
        return "";
    }

    private static int plantRank(String name, String base) {
        if (name == null || base == null) {
            return 0;
        }
        if (name.trim().equalsIgnoreCase(base)) {
            return 0;
        }
        int p = name.lastIndexOf('_');
        if (p < 1) {
            return 0;
        }
        String tail = name.substring(p + 1);
        if ("旧".equals(tail)) {
            return -1;
        }
        try {
            return Integer.parseInt(tail);
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    private static final class PlantBn {
        final Sheet sheet;
        final int row0;

        PlantBn(Sheet sheet, int row0) {
            this.sheet = sheet;
            this.row0 = row0;
        }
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
