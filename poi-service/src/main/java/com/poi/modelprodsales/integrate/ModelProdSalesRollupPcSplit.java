package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import com.poi.modelprodsales.ModelProdSalesHeaderNames;
import com.poi.modelprodsales.ModelProdSalesProdSalesDataSupport;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 按「RD/智禾 PC」把最终汇总拆开。先数出有哪些 PC，再为每个 PC 复制一份终表字节，多份同时删行，互不影响。
 * 顺序：去掉集团汇总 → 删分厂/汇总非本 PC 套 → 按仍被分厂引用的行保留项目套并删其余 →
 * 重写分厂 Total → 重建集团汇总 → 再绑项目信息（每一行都写公式）→ 对账/返修。
 * 项目表不能只按 PC 列删，否则 PC 空时会把整表项目行删光，分厂 LET 全变 #REF!。
 * 只处理「项目」、集团汇总、当前配置厂别。汇总、5001 和其他表不扫描、不删行、不改公式。
 * 表头、列、套对不上当前配置时跳过这一行或这一张表，不让整份拆分失败。
 * 各表用自己的列位置。「销售预测」之间的实际间隔就是一套，行数和配置不一致也认。
 */
public final class ModelProdSalesRollupPcSplit {

    private static final Logger LOG = LoggerFactory.getLogger(ModelProdSalesRollupPcSplit.class);

    public static final String PC_HEADER = "RD/智禾 PC";
    public static final String UNASSIGNED = "未填写PC";
    /** 项目信息格经常是 `'项目'!E15`，打开 Excel 之前没有缓存。只认这种单格引用。 */
    private static final Pattern SINGLE_CELL_REF = Pattern.compile(
            "^=?(?:'((?:[^']|'')*)'|([^'!]+))!\\$?([A-Za-z]{1,3})\\$?(\\d+)$");

    private ModelProdSalesRollupPcSplit() {
    }

    public static final class Piece {
        public final String pc;
        public final int blocks;
        public final byte[] bytes;

        public Piece(String pc, int blocks, byte[] bytes) {
            this.pc = pc;
            this.blocks = blocks;
            this.bytes = bytes;
        }
    }

    public static List<Piece> split(byte[] source) throws Exception {
        Map<String, Integer> counts = countBlocks(source);
        List<Map.Entry<String, Integer>> jobs = new ArrayList<Map.Entry<String, Integer>>();
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            if (UNASSIGNED.equals(entry.getKey())) {
                continue;
            }
            jobs.add(entry);
        }
        if (jobs.size() <= 1) {
            List<Piece> out = new ArrayList<Piece>();
            for (int i = 0; i < jobs.size(); i++) {
                Map.Entry<String, Integer> entry = jobs.get(i);
                out.add(new Piece(entry.getKey(), entry.getValue().intValue(),
                        keepOnlyPc(source, entry.getKey())));
            }
            return out;
        }
        return splitCopiesInParallel(source, jobs);
    }

    /**
     * 先为每个 PC 复制一份终表字节，再按 CPU 核数同时拆。工作簿不能共用，所以每条线程只打开自己的副本。
     * 结果顺序与数套时的 PC 顺序一致。有一份失败就停掉还没开始的，已经在跑的那几份跑完自己的收尾。
     */
    private static List<Piece> splitCopiesInParallel(byte[] source,
                                                     List<Map.Entry<String, Integer>> jobs) throws Exception {
        final YearMonth anchor = ModelProdSalesLayout.periodAnchor();
        int threads = Math.min(jobs.size(), Math.max(2, Runtime.getRuntime().availableProcessors()));
        LOG.info("拆分 {} 个 PC，先复制 {} 份终表，{} 线程同时执行",
                Integer.valueOf(jobs.size()), Integer.valueOf(jobs.size()), Integer.valueOf(threads));
        final AtomicInteger seq = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(threads, new java.util.concurrent.ThreadFactory() {
            @Override
            public Thread newThread(Runnable runnable) {
                Thread thread = new Thread(runnable, "mps-split-" + seq.incrementAndGet());
                thread.setDaemon(false);
                return thread;
            }
        });
        try {
            List<Future<Piece>> futures = new ArrayList<Future<Piece>>();
            for (int i = 0; i < jobs.size(); i++) {
                final Map.Entry<String, Integer> job = jobs.get(i);
                final byte[] copy = Arrays.copyOf(source, source.length);
                futures.add(pool.submit(new Callable<Piece>() {
                    @Override
                    public Piece call() throws Exception {
                        if (anchor != null) {
                            ModelProdSalesLayout.setPeriodAnchor(anchor);
                        }
                        try {
                            return new Piece(job.getKey(), job.getValue().intValue(),
                                    keepOnlyPc(copy, job.getKey()));
                        } finally {
                            ModelProdSalesCellReader.clearCaches();
                            ModelProdSalesExcelFormula.clearRemembered();
                            ModelProdSalesPlantColBind.clear();
                            ModelProdSalesHeaderCatalog.useOutputScope(null);
                            ModelProdSalesSheetBuilder.endDownwardMerges();
                            ModelProdSalesLayout.clearPeriodAnchor();
                        }
                    }
                }));
            }
            List<Piece> out = new ArrayList<Piece>();
            for (int i = 0; i < futures.size(); i++) {
                try {
                    out.add(futures.get(i).get());
                } catch (ExecutionException ex) {
                    for (int j = i + 1; j < futures.size(); j++) {
                        futures.get(j).cancel(true);
                    }
                    Throwable cause = ex.getCause();
                    if (cause instanceof Exception) {
                        throw (Exception) cause;
                    }
                    throw new Exception(cause);
                }
            }
            return out;
        } finally {
            pool.shutdownNow();
        }
    }

    private static Map<String, Integer> countBlocks(byte[] source) throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(source));
        try {
            Map<String, Integer> counts = new LinkedHashMap<String, Integer>();
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                Sheet sheet = wb.getSheetAt(i);
                if (sheet == null || !ModelProdSalesConstants.isActivePlantSheetName(sheet.getSheetName())) {
                    continue;
                }
                for (Suite suite : suitesOf(sheet)) {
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

    private static byte[] keepOnlyPc(byte[] source, String pc) throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(source));
        try {
            com.poi.bottleneck.BottleneckExcelUtils.removeXssfCalculationChainSafely(wb);
            // 1) 先整表去掉集团汇总，避免删分厂/项目时连带改它的公式，最后再重建
            removeGroupSummarySheet(wb);
            // 2) 分厂 + 汇总：只删非本 PC 套
            deleteNonPcSuites(wb, pc, true, false);
            // 3) 项目表：保留「仍被分厂公式引用」或 PC 匹配的套，其余删除（避免项目 PC 空时整表删光）
            deleteProjectSuitesKeepReferenced(wb, pc);
            // 4) Total → 按余下分厂重建集团汇总 → 对账/返修
            rewriteAfterKeep(wb);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            com.poi.modelprodsales.ModelProdSalesWorkbookFinish.writeValues(wb, bos);
            return bos.toByteArray();
        } finally {
            wb.close();
        }
    }

    private static void removeGroupSummarySheet(XSSFWorkbook wb) {
        if (wb == null) {
            return;
        }
        int idx = wb.getSheetIndex(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
        if (idx >= 0) {
            wb.removeSheetAt(idx);
        }
    }

    /**
     * @param plants 是否处理分厂/汇总
     * @param project 是否处理项目表
     */
    private static void deleteNonPcSuites(XSSFWorkbook wb, String pc, boolean plants, boolean project) {
        if (wb == null || pc == null) {
            return;
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null) {
                continue;
            }
            String name = sheet.getSheetName();
            if (!ModelProdSalesConstants.isSplitScopeSheet(name)
                    || ModelProdSalesConstants.isGroupSummarySheetName(name)) {
                continue;
            }
            boolean isProject = ModelProdSalesConstants.isProjectSummarySheetName(name);
            if (plants && !ModelProdSalesConstants.isActivePlantSheetName(name)) {
                continue;
            }
            if (project && !isProject) {
                continue;
            }
            if (!plants && !project) {
                continue;
            }
            List<int[]> cuts = cutsForNonPc(sheet, pc);
            if (!cuts.isEmpty()) {
                ModelProdSalesSheetRowDelete.deleteRanges(
                        wb, sheet, cuts, ModelProdSalesConstants::isSplitScopeSheet);
            }
        }
    }

    private static List<int[]> cutsForNonPc(Sheet sheet, String pc) {
        return cutsKeeping(sheet, suitesOf(sheet), pc, null);
    }

    /**
     * 分厂删完后，扫剩余公式里的「项目!行」，只删既无引用、PC 又不匹配的项目套。
     */
    private static void deleteProjectSuitesKeepReferenced(XSSFWorkbook wb, String pc) {
        if (wb == null) {
            return;
        }
        Sheet project = ModelProdSalesConstants.findProjectSummarySheet(wb);
        if (project == null) {
            return;
        }
        String projectName = project.getSheetName();
        Set<Integer> referenced = ModelProdSalesFormulaRowShift.collectRowsPointingAt(
                wb, projectName, new java.util.function.Predicate<String>() {
                    @Override
                    public boolean test(String sheetName) {
                        return ModelProdSalesConstants.isActivePlantSheetName(sheetName);
                    }
                });
        List<int[]> cuts = cutsKeeping(project, suitesOf(project), pc, referenced);
        if (!cuts.isEmpty()) {
            ModelProdSalesSheetRowDelete.deleteRanges(
                    wb, project, cuts, ModelProdSalesConstants::isSplitScopeSheet);
        }
    }

    /**
     * @param referenced 非 null 时：PC 匹配或碰到引用行的套都保留；引用集为空则退回只按 PC。
     *                   删套间夹行/别人套时，引用行一律跳过，避免 trimTail 剔出套外的行被误删成 #REF!。
     */
    private static List<int[]> cutsKeeping(Sheet sheet, List<Suite> suites, String pc,
                                           Set<Integer> referenced) {
        List<int[]> cuts = new ArrayList<int[]>();
        if (suites == null || suites.isEmpty()) {
            return cuts;
        }
        boolean useRefs = referenced != null && !referenced.isEmpty();
        List<Integer> kept = new ArrayList<Integer>();
        for (int s = 0; s < suites.size(); s++) {
            Suite suite = suites.get(s);
            boolean keep = pc.equals(suite.pc);
            if (!keep && useRefs && suiteTouches(suite, referenced)) {
                keep = true;
            }
            if (keep) {
                kept.add(Integer.valueOf(s));
                continue;
            }
            int to = s + 1 < suites.size()
                    ? suites.get(s + 1).start - 1
                    : suite.end;
            addCutExcluding(cuts, suite.start, to, referenced);
        }
        for (int k = 0; k + 1 < kept.size(); k++) {
            Suite left = suites.get(kept.get(k).intValue());
            Suite right = suites.get(kept.get(k + 1).intValue());
            addCutExcluding(cuts, left.end + 1, right.start - 1, referenced);
        }
        return cuts;
    }

    /** 把 [from,to] 拆成不含 protect 行的若干段再删。 */
    private static void addCutExcluding(List<int[]> cuts, int from, int to, Set<Integer> protect) {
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

    /**
     * 删行后有序重修：分厂 Total → 重建集团汇总 → 再绑项目信息（每一行都写公式）→ 对账/返修。
     * 单步失败不中断整份拆分。5001 不进 Total / 对账重修。
     */
    private static void rewriteAfterKeep(XSSFWorkbook wb) {
        if (wb == null) {
            return;
        }
        YearMonth anchor = ModelProdSalesLayout.periodAnchor();
        if (anchor == null) {
            anchor = YearMonth.now();
        }
        try {
            // 项目行挪位后，先重绑分厂/汇总项目信息（此时还没有集团汇总）
            ModelProdSalesProjectInfoLinkSupport.applyWorkbook(wb, anchor, true);
        } catch (RuntimeException ignored) {
            // 重绑失败不阻断后续 Total / 集团汇总
        }
        List<Integer> years = ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(anchor);
        ModelProdSalesColumnMap cols = new ModelProdSalesColumnMap(years, anchor);
        ModelProdSalesStyles styles = new ModelProdSalesStyles(wb);

        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null) {
                continue;
            }
            String name = sheet.getSheetName();
            if (!ModelProdSalesConstants.isActivePlantSheetName(name)) {
                continue;
            }
            try {
                // 数据区必须在标准表头之下，才重写上部 Total；测试/畸表头把套写在 Total 区时跳过，避免盖住套数据。
                int dataStart0 = ModelProdSalesLayout.rowDataStart() - 1;
                List<Suite> left = suitesOf(sheet);
                if (!left.isEmpty() && left.get(0).start < dataStart0) {
                    continue;
                }
                int lastData0 = left.isEmpty()
                        ? dataStart0 - 1
                        : left.get(left.size() - 1).end;
                ModelProdSalesSheetTopTotalSupport.writeTopTotal(sheet, cols, styles, lastData0, name);
            } catch (RuntimeException ignored) {
                // 上部 Total 重修失败不让整份拆分失败
            }
        }

        try {
            // 按余下分厂套重新生成「集团汇总」，不在旧表上 finalize（避免 #REF!/错行）
            ModelProdSalesGroupSummarySupport.buildFromSummary(wb, null, true);
        } catch (RuntimeException ignored) {
            // 重建失败不让整份拆分失败
        }

        try {
            // 集团汇总是新建的：必须再绑一次项目信息公式 + 套内合并，否则会留下扫描缓存的 0、也不合并
            ModelProdSalesProjectInfoLinkSupport.applyWorkbook(wb, anchor, true);
        } catch (RuntimeException ignored) {
            // 集团项目信息失败不阻断对账
        }

        try {
            ModelProdSalesSheetBalanceSupport.applyWorkbook(wb, true);
        } catch (RuntimeException ignored) {
            // 对账/返修/校验列失败时尽量逐表补
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                Sheet sheet = wb.getSheetAt(i);
                if (sheet == null) {
                    continue;
                }
                try {
                    String name = sheet.getSheetName();
                    if (ModelProdSalesConstants.isActivePlantSheetName(name)
                            || ModelProdSalesConstants.isGroupSummarySheetName(name)) {
                        ModelProdSalesSheetBalanceSupport.writeReconcile(sheet);
                    }
                    if (ModelProdSalesConstants.isActivePlantSheetName(name)) {
                        ModelProdSalesSheetBalanceSupport.writeRdRepair(sheet, null);
                    }
                } catch (RuntimeException ignoredOne) {
                    // 单表失败继续
                }
            }
        }
    }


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

    /** 配置行能对上就用它。对不上就用最后一行能认的表头，第 1 行副本让位。整行对不上则跳过。 */
    private static int findHeader(Sheet sheet) {
        if (sheet == null) {
            return -1;
        }
        int last = Math.min(sheet.getLastRowNum(), 200);
        int found = -1;
        for (int r = 0; r <= last; r++) {
            if (isHeaderRow(sheet, r)) {
                found = r;
            }
        }
        int configured = preferredHeader0(sheet);
        if (configured >= 0 && configured <= last && isHeaderRow(sheet, configured)
                && columnOf(sheet, configured, PC_HEADER) >= 0
                && categoryColumn(sheet, configured) >= 0) {
            return configured;
        }
        return found;
    }

    private static int preferredHeader0(Sheet sheet) {
        String name = sheet.getSheetName();
        if (ModelProdSalesConstants.isProjectSummarySheetName(name)) {
            return ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        }
        if (ModelProdSalesConstants.isGroupSummarySheetName(name)) {
            return ModelProdSalesLayout.groupSummaryHeaderRow0();
        }
        return ModelProdSalesLayout.rowHeader() - 1;
    }

    /** 有类别，并且能认出部门、项目号或 PC 里的一个，就当表头。缺列的行跳过。 */
    private static boolean isHeaderRow(Sheet sheet, int row0) {
        if (categoryColumn(sheet, row0) < 0) {
            return false;
        }
        return columnOf(sheet, row0, "部门") >= 0
                || columnOf(sheet, row0, "项目号") >= 0
                || columnOf(sheet, row0, PC_HEADER) >= 0;
    }

    private static List<Suite> suitesOf(Sheet sheet) {
        List<Suite> out = new ArrayList<Suite>();
        if (sheet == null) {
            return out;
        }
        try {
            int header = findHeader(sheet);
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
                if (start > last) {
                    continue;
                }
                int end = suiteEnd(sheet, start, catCol, last,
                        i + 1 < starts.size() ? starts.get(i + 1) : null);
                if (end < start) {
                    continue;
                }
                out.add(new Suite(start, end, pcOf(sheet, start, end, pcCol)));
            }
        } catch (RuntimeException ignored) {
            return out;
        }
        return out;
    }

    /** 类别列、PC 列，以及它们各自所在的行。某一列对不上时是 -1。 */
    private static int[] findColumns(Sheet sheet) {
        int[] out = new int[] {-1, -1, -1, -1};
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

    /** 下一套「销售预测」之前都算这一套。行数和配置不同时按实际间隔，不按固定步长裁。 */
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

    /** 套尾多出来的对账、返修，或重复的瓶颈行，不并进这一套。 */
    private static int trimTail(Sheet sheet, int start, int end, int catCol) {
        java.util.Set<String> seen = new java.util.HashSet<String>();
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
            if (seen.contains(text) && (text.contains("瓶颈投产-物料") || text.contains("瓶颈投产-产能"))) {
                cut = r - 1;
                break;
            }
            seen.add(text);
        }
        return Math.max(start, Math.min(end, cut));
    }

    private static String categoryText(Sheet sheet, int row0, int col0) {
        try {
            String cat = ModelProdSalesCellReader.read(sheet, row0, col0);
            return cat == null ? "" : cat.trim();
        } catch (RuntimeException ignored) {
            return "";
        }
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

    private static String pcOf(Sheet sheet, int block, int end, int pcCol) {
        for (int r = block; r <= end; r++) {
            String direct = pcText(sheet, r, pcCol);
            if (!direct.isEmpty()) {
                return direct;
            }
        }
        int merged = readMerged(sheet, block, pcCol);
        if (merged >= 0) {
            String text = pcText(sheet, merged, pcCol);
            if (!text.isEmpty()) {
                return text;
            }
        }
        return UNASSIGNED;
    }

    /**
     * 项目信息公式在 Excel 打开前，缓存经常是 0。先看是不是 `'项目'!E15` 这种单格引用，
     * 是的话去读项目表上的字，不要把缓存 0 当成 PC。
     */
    private static String pcText(Sheet sheet, int row0, int col0) {
        String followed = followSingleCell(sheet == null ? null : sheet.getWorkbook(),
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

    private static String followSingleCell(Workbook workbook, String formula) {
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
        String value;
        try {
            value = ModelProdSalesCellReader.read(target, row0, col);
        } catch (RuntimeException ignored) {
            return "";
        }
        return value == null ? "" : value;
    }

    private static int readMerged(Sheet sheet, int row, int col) {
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
}
