package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesBorderSupport;
import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import com.poi.modelprodsales.ModelProdSalesHeaderNames;
import com.poi.modelprodsales.ModelProdSalesPercentSupport;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;

import java.time.YearMonth;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 写表硬规则（与 {@code .cursor/rules/model-prod-sales-sheet.mdc}、开发手册一致，禁止另写）：
 * 整页公式相对引用，禁止 {@code $}。
 * 项目表一套是一个项目。项目信息只有套首行是实际值，其余行等于套首行。
 * 分厂、汇总、集团汇总每一行都等于项目表套首行，这一列不合并。
 * 填写模板的项目信息列按套合并显示，下面几行的公式仍留着。
 * 样式已定稿：微软雅黑、字号 10、水平垂直居中、自动换行、四边细黑、黑字。不要改外观。
 * Total良率灰底+0%（可改，不再锁定）。当月每一周：光学、模块只有一个有值就取那个，两个都有就相乘，都空着这一周不进平均。
 * 再把有数的周求平均。没有可平均的周或公式出错显示「0%」。
 * 分厂、汇总的项目信息锁定，只有「项目」套首行可以填写。
 */
public final class ModelProdSalesProjectInfoLinkSupport {

    public static final String HEADER_MULTIPLIER = "倍数";
    public static final String HEADER_TOTAL_YIELD = "Total良率";
    public static final String YIELD_OPTICS = "Optics良率";
    public static final String YIELD_MODULE = "Module 良率";

    private static final byte[] GRAY_RGB = new byte[]{(byte) 0xD9, (byte) 0xD9, (byte) 0xD9};

    private ModelProdSalesProjectInfoLinkSupport() {
    }

    /** 填写模板：套首行是实际值，其余行等于套首行（相对引用），再按套合并显示。 */
    public static void applyFillTemplate(Sheet sheet, YearMonth anchor) {
        if (sheet == null) {
            return;
        }
        YearMonth ym = anchor != null ? anchor : ModelProdSalesLayout.periodAnchor();
        com.poi.mtrpart.MtrProjectMirrorService.rewriteSheet(sheet);
        int header0 = findHeader(sheet, "业务分类");
        if (header0 < 0) {
            header0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        }
        StyleKit kit = new StyleKit(sheet.getWorkbook());
        List<int[]> suites = fillSuites(sheet, header0);
        for (int[] suite : suites) {
            linkBlock(sheet, header0, suite[0], suite[1], null, -1, null, ym, kit, true);
        }
    }

    /**
     * 只改项目表套首行 Total良率，改成目标月四周。
     * 套内其余行仍等于套首行。不刷样式，不动其它公式。
     */
    public static void rewriteTotalYield(Sheet sheet, YearMonth anchor) {
        if (sheet == null) {
            return;
        }
        YearMonth ym = anchor != null ? anchor : ModelProdSalesLayout.periodAnchor();
        int header0 = findHeader(sheet, "业务分类");
        if (header0 < 0) {
            header0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        }
        int yieldCol = columnOf(sheet, header0, HEADER_TOTAL_YIELD);
        if (yieldCol < 0 || ym == null) {
            return;
        }
        List<int[]> suites = fillSuites(sheet, header0);
        for (int[] suite : suites) {
            String formula = yieldAverageFormula(sheet, header0, suite[0], suite[1], ym);
            if (formula == null) {
                continue;
            }
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                    cell(sheet, suite[0], yieldCol), formula);
        }
    }

    /**
     * 按目标月重写项目表 Total良率，并重刷第三个列组合（历史周折叠）。
     * 生成产销 / 生成下月 / 最终汇总 / 拆分落盘前共用。当月=目标月。
     */
    public static void refreshProjectYieldAndThirdGroup(Workbook wb, YearMonth targetMonth) {
        if (wb == null) {
            return;
        }
        YearMonth ym = targetMonth != null ? targetMonth : ModelProdSalesLayout.periodAnchor();
        if (ym == null) {
            return;
        }
        Sheet project = ModelProdSalesConstants.findProjectSummarySheet(wb);
        if (project == null) {
            project = wb.getSheet(ModelProdSalesConstants.SHEET_PROD_SALES_DATA);
        }
        if (project == null) {
            return;
        }
        int header0 = findHeader(project, "业务分类");
        if (header0 < 0) {
            header0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        }
        YearMonth previous = ModelProdSalesLayout.periodAnchor();
        ModelProdSalesLayout.setPeriodAnchor(ym);
        try {
            rewriteTotalYield(project, ym);
            ModelProdSalesHistoryWeekFoldSupport.applyProjectTemplateGroupsForRoll(project, header0);
        } finally {
            if (previous != null) {
                ModelProdSalesLayout.setPeriodAnchor(previous);
            } else {
                ModelProdSalesLayout.clearPeriodAnchor();
            }
        }
    }

    /**
     * 终表 / 生成产销：项目表与填写模板一样——假合并公式 + 样式刷 + 按套合并显示；
     * 厂别 / 汇总 / 集团汇总每一行等于「项目」套首行，不合并。
     */
    public static void applyWorkbook(Workbook wb, YearMonth anchor) {
        applyWorkbook(wb, anchor, false);
    }

    /**
     * @param splitScope 为真时只绑项目、集团汇总、当前配置厂别，不碰汇总和其他表
     */
    public static void applyWorkbook(Workbook wb, YearMonth anchor, boolean splitScope) {
        if (wb == null) {
            return;
        }
        YearMonth ym = anchor != null ? anchor : ModelProdSalesLayout.periodAnchor();
        Sheet project = ModelProdSalesConstants.findProjectSummarySheet(wb);
        if (project != null) {
            com.poi.mtrpart.MtrProjectMirrorService.rewriteSheet(project);
        }
        if (project == null) {
            project = wb.getSheet(ModelProdSalesConstants.SHEET_PROD_SALES_DATA);
            if (project != null) {
                com.poi.mtrpart.MtrProjectMirrorService.rewriteSheet(project);
            }
        }
        StyleKit kit = new StyleKit(wb);
        int projectHeader = -1;
        List<int[]> projectSuites = new ArrayList<int[]>();
        if (project != null) {
            projectHeader = findHeader(project, "业务分类");
            if (projectHeader < 0) {
                projectHeader = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            }
            projectSuites = fillSuites(project, projectHeader);
            for (int i = 0; i < projectSuites.size(); i++) {
                int[] suite = projectSuites.get(i);
                // 与 applyFillTemplate 相同：按套合并显示，下面几行公式仍留着
                linkBlock(project, projectHeader, suite[0], suite[1], null, -1, null, ym, kit, true);
            }
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null || sheet == project) {
                continue;
            }
            String name = sheet.getSheetName();
            if (ModelProdSalesConstants.isGroupSummarySheetName(name)) {
                linkOutputBlocks(sheet, project, projectHeader, projectSuites, ym, kit, true);
            } else if (!splitScope && ModelProdSalesConstants.isSummarySheetName(name)) {
                linkOutputBlocks(sheet, project, projectHeader, projectSuites, ym, kit, false);
            } else if (splitScope
                    ? ModelProdSalesConstants.isActivePlantSheetName(name)
                    : ModelProdSalesConstants.isPlantOutputSheetName(name)) {
                linkOutputBlocks(sheet, project, projectHeader, projectSuites, ym, kit, false);
            }
        }
    }

    /** 上传校验：当月 Optics良率、Module 良率的四个周都必须有值。倍数可空。 */
    public static void requireAnchorMonthYield(Sheet sheet, int header0, YearMonth anchor) {
        if (sheet == null) {
            return;
        }
        YearMonth ym = anchor != null ? anchor : YearMonth.now();
        int header = header0 >= 0 ? header0 : findHeader(sheet, "业务分类");
        if (header < 0) {
            throw new IllegalArgumentException("当月良率必填：找不到表头，无法核对良率行");
        }
        int bizCol = columnOf(sheet, header, "业务分类");
        if (bizCol < 0) {
            throw new IllegalArgumentException("当月良率必填：找不到「业务分类」列");
        }
        List<Integer> weeks = anchorWeekCols(sheet, header, ym);
        if (weeks.isEmpty()) {
            throw new IllegalArgumentException("当月良率必填：表头里没有 "
                    + ym.getYear() + "年" + ym.getMonthValue() + "月的周列");
        }
        List<String> missing = new ArrayList<String>();
        int last = sheet.getLastRowNum();
        int r = header + 1;
        while (r <= last && missing.size() < 12) {
            String biz = ModelProdSalesCellReader.read(sheet, r, bizCol);
            if (!ModelProdSalesConstants.isSalesForecastBizCategory(biz)) {
                r++;
                continue;
            }
            int len = ModelProdSalesBizSuiteWalkSupport.suiteLengthAt(sheet, r, bizCol, last);
            if (len <= 0) {
                break;
            }
            int end = Math.min(last, r + len - 1);
            requireYieldRow(sheet, r, end, bizCol, weeks, YIELD_OPTICS, missing);
            requireYieldRow(sheet, r, end, bizCol, weeks, YIELD_MODULE, missing);
            r = end + 1;
        }
        if (!missing.isEmpty()) {
            StringBuilder sb = new StringBuilder("当月良率必填");
            int n = Math.min(missing.size(), 8);
            for (int i = 0; i < n; i++) {
                sb.append('\n').append(missing.get(i));
            }
            if (missing.size() > n) {
                sb.append("\n等 ").append(missing.size()).append(" 处未填");
            }
            throw new IllegalArgumentException(sb.toString());
        }
    }

    /**
     * 只用于上传：把「销售预测（需填写厂别）」改成当前配置的第一个厂。
     * 生成填写模板不要调用，模板保持「销售预测（需填写厂别）」红字。
     * 当月良率空着就保持空，不补 100%。已经写了厂别的格子不动。
     */
    public static void applyGeneratedDefaults(Sheet sheet, int header0, YearMonth anchor) {
        if (sheet == null) {
            return;
        }
        int header = header0 >= 0 ? header0 : findHeader(sheet, "业务分类");
        if (header < 0) {
            return;
        }
        int bizCol = columnOf(sheet, header, "业务分类");
        if (bizCol < 0) {
            return;
        }
        rewritePlaceholderSalesPlant(sheet, header, bizCol);
    }

    private static void rewritePlaceholderSalesPlant(Sheet sheet, int header, int bizCol) {
        String[] plants = ModelProdSalesConstants.activeSalesForecastPlantIds();
        String plant = "1000";
        if (plants != null) {
            for (String item : plants) {
                if (item != null && !item.trim().isEmpty()) {
                    plant = item.trim();
                    break;
                }
            }
        }
        String replacement = "销售预测（" + plant + "）";
        int last = sheet.getLastRowNum();
        for (int r = header + 1; r <= last; r++) {
            String biz = ModelProdSalesCellReader.read(sheet, r, bizCol);
            if (biz == null || !biz.contains("需填写厂别")) {
                continue;
            }
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            Cell cell = row.getCell(bizCol);
            if (cell == null) {
                cell = row.createCell(bizCol);
            }
            cell.setCellValue(replacement);
        }
    }

    private static void linkOutputBlocks(Sheet sheet, Sheet project, int projectHeader,
            List<int[]> projectSuites, YearMonth anchor, StyleKit kit, boolean group) {
        int header0 = findHeader(sheet, ModelProdSalesLayout.HEADER_CATEGORY);
        if (header0 < 0) {
            header0 = group
                    ? ModelProdSalesLayout.groupSummaryHeaderRow0()
                    : ModelProdSalesLayout.rowHeader() - 1;
        }
        String[] fixed = ModelProdSalesHeaderCatalog.plantFixedHeaders();
        // 每张分厂、集团汇总各自按项目表顺序配对。不能几张表共用一个队列，
        // 否则先写的分厂把项目行用掉，后面的分厂和集团汇总会对错或对不上。
        Map<String, ArrayDeque<Integer>> sources = new LinkedHashMap<String, ArrayDeque<Integer>>();
        Map<String, ArrayDeque<Integer>> byProjectNo = new LinkedHashMap<String, ArrayDeque<Integer>>();
        Map<String, ArrayDeque<Integer>> byModel = new LinkedHashMap<String, ArrayDeque<Integer>>();
        if (project != null && projectSuites != null) {
            for (int i = 0; i < projectSuites.size(); i++) {
                int[] suite = projectSuites.get(i);
                push(sources, blockKey(project, projectHeader, suite[0], fixed), suite[0]);
                push(byProjectNo, identityValue(project, projectHeader, suite[0], "项目号"), suite[0]);
                push(byModel, identityValue(project, projectHeader, suite[0], "机种-DP/MRP"), suite[0]);
            }
        }
        Set<Integer> used = new HashSet<Integer>();
        int start = group
                ? ModelProdSalesLayout.groupSummaryDataStartRow0()
                : ModelProdSalesLayout.rowDataStart() - 1;
        int step = group
                ? ModelProdSalesLayout.GROUP_ROWS_PER_BLOCK
                : ModelProdSalesLayout.ROWS_PER_BLOCK;
        String firstLabel = group
                ? ModelProdSalesLayout.GROUP_SUITE_LABELS[0]
                : ModelProdSalesLayout.PLANT_SUITE_LABELS[0];
        int catCol = columnOf(sheet, header0, ModelProdSalesLayout.HEADER_CATEGORY);
        int last = sheet.getLastRowNum();
        String projectName = project == null ? "" : project.getSheetName();
        for (int block = Math.max(0, start); block <= last; ) {
            String cat = catCol < 0 ? "" : ModelProdSalesCellReader.read(sheet, block, catCol);
            if (cat == null || !firstLabel.equals(cat.trim())) {
                block++;
                continue;
            }
            int end = Math.min(last, block + step - 1);
            Integer src = matchProjectRow(sheet, header0, block, end, fixed, projectSuites, projectName,
                    sources, byProjectNo, byModel, used);
            if (src != null) {
                used.add(src);
            }
            // 分厂项目信息：公式每行都有；样式上按套合并显示（与「项目」一致），下面公式仍留着
            linkBlock(sheet, header0, block, end, project, projectHeader, src, anchor, kit, true);
            block = end + 1;
        }
        // 分厂项目信息列宽对齐「项目」（项目多一列「倍数」，按表头名/同列号对应，不抄倍数列）
        syncPlantInfoWidthsFromProject(sheet, header0, project, projectHeader);
    }

    /**
     * 分厂无倍数：倍数前与项目同列号。该列在项目上是倍数或类别则不能当项目信息源。
     */
    private static int sameIndexProjectCol(Sheet project, int projectHeader, int plantCol) {
        if (project == null || projectHeader < 0 || plantCol < 0) {
            return -1;
        }
        String projectName = ModelProdSalesCellReader.read(project, projectHeader, plantCol);
        if (projectName == null || projectName.trim().isEmpty()) {
            return -1;
        }
        String n = projectName.trim();
        if (HEADER_MULTIPLIER.equals(n) || ModelProdSalesLayout.isCategoryHeader(n) || "业务分类".equals(n)) {
            return -1;
        }
        return plantCol;
    }

    /** 分厂项目信息列宽跟「项目」走；对不上名的用同列号；倍数列不抄到分厂。 */
    private static void syncPlantInfoWidthsFromProject(Sheet plant, int plantHeader,
            Sheet project, int projectHeader) {
        if (plant == null || project == null || plantHeader < 0 || projectHeader < 0) {
            return;
        }
        Row plantRow = plant.getRow(plantHeader);
        if (plantRow == null) {
            return;
        }
        short last = plantRow.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String name = ModelProdSalesCellReader.read(plant, plantHeader, c);
            if (!shouldLinkColumn(name)) {
                continue;
            }
            int srcCol = columnOf(project, projectHeader, name.trim());
            if (srcCol < 0) {
                srcCol = sameIndexProjectCol(project, projectHeader, c);
            }
            if (srcCol < 0) {
                continue;
            }
            plant.setColumnWidth(c, project.getColumnWidth(srcCol));
            plant.setColumnHidden(c, project.isColumnHidden(srcCol));
        }
    }

    /**
     * 一套只对应一个项目行，而且同一张表里不重复占用。
     * 数量公式已经指向某一套时，项目信息跟这一套，避免套内数据指到另一个项目。
     * 整行对不上时，项目号或机种必须只剩一个没用过的套才采用，避免两套抢同一个项目。
     */
    private static Integer matchProjectRow(Sheet sheet, int header0, int row0, int end, String[] fixed,
            List<int[]> projectSuites, String projectName,
            Map<String, ArrayDeque<Integer>> sources,
            Map<String, ArrayDeque<Integer>> byProjectNo,
            Map<String, ArrayDeque<Integer>> byModel,
            Set<Integer> used) {
        Integer fromFormula = formulaSuiteStart(sheet, row0, end, projectSuites, projectName, used);
        if (fromFormula != null) {
            return fromFormula;
        }
        Integer src = pollUnused(sources, blockKey(sheet, header0, row0, fixed), used);
        if (src != null) {
            return src;
        }
        src = onlyUnused(byProjectNo, identityValue(sheet, header0, row0, "项目号"), used);
        if (src != null) {
            return src;
        }
        return onlyUnused(byModel, identityValue(sheet, header0, row0, "机种-DP/MRP"), used);
    }

    /** 数量公式里的项目行落在哪一套，就用那一套的首行。多套同时出现时取出现最多的那套。 */
    private static Integer formulaSuiteStart(Sheet sheet, int start, int end, List<int[]> suites,
            String projectName, Set<Integer> used) {
        if (sheet == null || suites == null || suites.isEmpty() || projectName == null || projectName.isEmpty()) {
            return null;
        }
        String quoted = projectName.replace("'", "''");
        Pattern ref = Pattern.compile("(?:'" + Pattern.quote(quoted) + "'|"
                + Pattern.quote(projectName) + ")!\\$?[A-Z]{1,3}\\$?(\\d+)");
        Map<Integer, Integer> hits = new LinkedHashMap<Integer, Integer>();
        for (int r = start; r <= end; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            short lastCol = row.getLastCellNum();
            for (int c = 0; c < lastCol; c++) {
                Cell cell = row.getCell(c);
                if (cell == null || cell.getCellType() != CellType.FORMULA) {
                    continue;
                }
                String formula = cell.getCellFormula();
                if (formula == null || formula.isEmpty()) {
                    continue;
                }
                Matcher matcher = ref.matcher(formula);
                while (matcher.find()) {
                    int row0;
                    try {
                        row0 = Integer.parseInt(matcher.group(1)) - 1;
                    } catch (NumberFormatException ex) {
                        continue;
                    }
                    Integer suiteStart = suiteStartContaining(suites, row0);
                    if (suiteStart == null || used.contains(suiteStart)) {
                        continue;
                    }
                    Integer n = hits.get(suiteStart);
                    hits.put(suiteStart, n == null ? Integer.valueOf(1) : Integer.valueOf(n.intValue() + 1));
                }
            }
        }
        Integer best = null;
        int bestN = 0;
        for (Map.Entry<Integer, Integer> e : hits.entrySet()) {
            if (e.getValue().intValue() > bestN) {
                bestN = e.getValue().intValue();
                best = e.getKey();
            }
        }
        return best;
    }

    private static Integer suiteStartContaining(List<int[]> suites, int row0) {
        for (int i = 0; i < suites.size(); i++) {
            int[] suite = suites.get(i);
            if (row0 >= suite[0] && row0 <= suite[1]) {
                return Integer.valueOf(suite[0]);
            }
        }
        return null;
    }

    private static Integer pollUnused(Map<String, ArrayDeque<Integer>> sources, String key, Set<Integer> used) {
        if (key == null || key.isEmpty()) {
            return null;
        }
        Integer hit = pollUnusedQueue(sources, key, used);
        if (hit != null) {
            return hit;
        }
        if (key.startsWith("pk:")) {
            return pollUnusedQueue(sources, key.substring(3), used);
        }
        return null;
    }

    private static Integer pollUnusedQueue(Map<String, ArrayDeque<Integer>> sources, String key, Set<Integer> used) {
        ArrayDeque<Integer> q = sources.get(key);
        if (q == null) {
            return null;
        }
        while (!q.isEmpty()) {
            Integer hit = q.poll();
            if (hit != null && (used == null || !used.contains(hit))) {
                return hit;
            }
        }
        return null;
    }

    /** 同名还剩不止一套时不猜，避免两套指向同一个项目。 */
    private static Integer onlyUnused(Map<String, ArrayDeque<Integer>> sources, String key, Set<Integer> used) {
        if (sources == null || key == null || key.isEmpty()) {
            return null;
        }
        ArrayDeque<Integer> q = sources.get(key);
        if (q == null) {
            return null;
        }
        Integer only = null;
        for (Integer row : q) {
            if (row == null || (used != null && used.contains(row))) {
                continue;
            }
            if (only != null) {
                return null;
            }
            only = row;
        }
        if (only != null) {
            q.remove(only);
        }
        return only;
    }

    private static void push(Map<String, ArrayDeque<Integer>> map, String key, int row0) {
        if (map == null || key == null || key.isEmpty()) {
            return;
        }
        ArrayDeque<Integer> q = map.get(key);
        if (q == null) {
            q = new ArrayDeque<Integer>();
            map.put(key, q);
        }
        q.add(Integer.valueOf(row0));
    }

    private static String identityValue(Sheet sheet, int header0, int row0, String header) {
        int col = columnOf(sheet, header0, header);
        if (col < 0) {
            return "";
        }
        String v = ModelProdSalesCellReader.readSuiteField(sheet, row0, col);
        return v == null ? "" : ModelProdSalesKeyNormalizer.norm(v);
    }

    private static void linkBlock(Sheet sheet, int header0, int start, int end,
            Sheet project, int projectHeader, Integer projectRow0, YearMonth anchor, StyleKit kit,
            boolean showMerged) {
        if (sheet == null || start < 0 || end < start) {
            return;
        }
        Row header = sheet.getRow(header0);
        if (header == null) {
            return;
        }
        short lastCol = header.getLastCellNum();
        String yieldFormula = null;
        if (project == null) {
            yieldFormula = yieldAverageFormula(sheet, header0, start, end, anchor);
        }
        for (int c = 0; c < lastCol; c++) {
            String name = ModelProdSalesCellReader.read(sheet, header0, c);
            if (!shouldLinkColumn(name)) {
                continue;
            }
            unmergeColumn(sheet, c, start, end);
            boolean totalYield = HEADER_TOTAL_YIELD.equals(name.trim());
            int srcCol = -1;
            if (project != null && projectRow0 != null && projectHeader >= 0) {
                // 先按表头名；分厂无「倍数」时与项目在倍数前同列号对齐（如大机种↔小机种）
                srcCol = columnOf(project, projectHeader, name.trim());
                if (srcCol < 0) {
                    srcCol = sameIndexProjectCol(project, projectHeader, c);
                }
            }
            Cell first = cell(sheet, start, c);
            boolean onProjectSheet = project == null;
            if (!onProjectSheet && projectRow0 != null && srcCol >= 0) {
                String formula = crossRef(project.getSheetName(), srcCol, projectRow0.intValue());
                for (int r = start; r <= end; r++) {
                    cell(sheet, r, c).setCellFormula(formula);
                }
                // 样式照搬「项目」同列套首格；再按套合并显示（与项目一致）
                brushStyle(sheet, c, start, end, totalYield, kit, project, srcCol, projectRow0);
                if (showMerged && end > start) {
                    ModelProdSalesSheetBuilder.addMergeUnchecked(sheet, start, end, c, c);
                }
                continue;
            }
            if (totalYield && yieldFormula != null) {
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(first, yieldFormula);
            }
            fakeMergeDown(sheet, c, start, end, first, totalYield, kit);
            if (showMerged && end > start) {
                ModelProdSalesSheetBuilder.addMergeUnchecked(sheet, start, end, c, c);
            }
        }
    }

    /**
     * 套首行是实际值。下面每格等于套首行，相对引用，不写 $。
     * 公式写完后，按空白处同样行数的合并格式刷过来。
     */
    private static void fakeMergeDown(Sheet sheet, int col, int start, int end,
            Cell first, boolean totalYield, StyleKit kit) {
        String ref = CellReference.convertNumToColString(col) + (start + 1);
        for (int r = start + 1; r <= end; r++) {
            cell(sheet, r, col).setCellFormula(ref);
        }
        brushStyle(sheet, col, start, end, totalYield, kit, null, -1, null);
    }

    /**
     * 套内刷样式。分厂优先用「项目」同列套首格的现成样式（同簿可直接共用）；
     * 没有则走空白列合并格式刷。公式仍写在每一行，合并只影响显示。
     */
    private static void brushStyle(Sheet sheet, int col, int start, int end, boolean yield, StyleKit kit,
            Sheet project, int projectCol, Integer projectRow0) {
        unmergeColumn(sheet, col, start, end);
        CellStyle style = null;
        if (project != null && projectRow0 != null && projectCol >= 0) {
            Row pr = project.getRow(projectRow0.intValue());
            Cell pc = pr == null ? null : pr.getCell(projectCol);
            if (pc != null && pc.getCellStyle() != null) {
                style = pc.getCellStyle();
            }
        }
        if (style == null) {
            style = kit.brushSource(sheet, end - start + 1, yield);
        }
        for (int r = start; r <= end; r++) {
            cell(sheet, r, col).setCellStyle(style);
        }
    }

    /** 拆掉盖住这一段的合并。真实合并只留左上角，下面的公式会被 Excel 丢掉。 */
    private static void unmergeColumn(Sheet sheet, int col, int start, int end) {
        for (int i = sheet.getNumMergedRegions() - 1; i >= 0; i--) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (region == null || region.getFirstColumn() != col || region.getLastColumn() != col) {
                continue;
            }
            if (region.getLastRow() < start || region.getFirstRow() > end) {
                continue;
            }
            sheet.removeMergedRegion(i);
        }
    }

    private static void requireYieldRow(Sheet sheet, int start, int end, int bizCol,
            List<Integer> weeks, String yieldName, List<String> missing) {
        int row = -1;
        for (int r = start; r <= end; r++) {
            String biz = ModelProdSalesCellReader.read(sheet, r, bizCol);
            if (biz != null && yieldName.equals(biz.trim())) {
                row = r;
                break;
            }
        }
        if (row < 0) {
            missing.add("第 " + (start + 1) + " 行这套缺少「" + yieldName + "」");
            return;
        }
        for (Integer col : weeks) {
            if (blankYield(ModelProdSalesCellReader.read(sheet, row, col.intValue()))) {
                missing.add("第 " + (row + 1) + " 行「" + yieldName + "」当月周次未填");
                return;
            }
        }
    }

    private static boolean blankYield(String text) {
        if (text == null) {
            return true;
        }
        String t = text.trim();
        return t.isEmpty() || "-".equals(t) || "—".equals(t) || "－".equals(t);
    }

    private static List<int[]> fillSuites(Sheet sheet, int header0) {
        List<int[]> out = new ArrayList<int[]>();
        int bizCol = columnOf(sheet, header0, "业务分类");
        if (bizCol < 0 || sheet == null) {
            return out;
        }
        int last = sheet.getLastRowNum();
        int r = header0 + 1;
        while (r <= last) {
            String biz = ModelProdSalesCellReader.read(sheet, r, bizCol);
            if (!ModelProdSalesConstants.isSalesForecastBizCategory(biz)) {
                r++;
                continue;
            }
            int len = ModelProdSalesBizSuiteWalkSupport.suiteLengthAt(sheet, r, bizCol, last);
            if (len <= 0) {
                break;
            }
            int end = Math.min(last, r + len - 1);
            out.add(new int[]{r, end});
            r = end + 1;
        }
        return out;
    }

    /**
     * 按表头名取值。只认到「配置」列（A～K）。Total良率以及配置后面的列不参与配对。
     * 公式指向项目表时读项目表上的字，对上后整列写成 =项目!。
     */
    private static String blockKey(Sheet sheet, int header0, int row0, String[] fixedHeaders) {
        Map<String, String> fixed = new LinkedHashMap<String, String>();
        if (fixedHeaders != null && header0 >= 0) {
            for (int i = 0; i < fixedHeaders.length; i++) {
                String h = fixedHeaders[i];
                if (!ModelProdSalesProductKey.countsInSuiteMatch(fixedHeaders, h)) {
                    continue;
                }
                int col = columnOf(sheet, header0, h);
                if (col < 0) {
                    continue;
                }
                String v = ModelProdSalesCellReader.readSuiteField(sheet, row0, col);
                if (v == null) {
                    continue;
                }
                v = v.trim();
                if (v.isEmpty() || zeroLike(v)) {
                    continue;
                }
                fixed.put(h, v);
            }
        }
        return ModelProdSalesProductKey.of(fixed);
    }

    private static boolean zeroLike(String value) {
        return "0".equals(value) || "0.0".equals(value) || "0%".equals(value)
                || "0.00%".equals(value) || "0.##%".equals(value);
    }

    private static boolean looksLikeDataBlock(Sheet sheet, int block, int header0) {
        int cat = columnOf(sheet, header0, ModelProdSalesLayout.HEADER_CATEGORY);
        if (cat < 0) {
            cat = ModelProdSalesLayout.colItem();
        }
        String value = ModelProdSalesCellReader.read(sheet, block, cat);
        if (value != null) {
            String t = value.trim();
            for (String label : ModelProdSalesLayout.ITEM_LABELS) {
                if (label != null && label.equals(t)) {
                    return true;
                }
            }
        }
        String[] fixed = ModelProdSalesHeaderCatalog.plantFixedHeaders();
        for (int c = 0; c < fixed.length; c++) {
            if (!isProjectInfoHeader(fixed[c])) {
                continue;
            }
            String v = ModelProdSalesCellReader.read(sheet, block, c);
            if (v != null && !v.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /** 分厂表头里的项目信息列都要链到项目表，不因主数据目录漏了一列就留下文字。 */
    private static boolean shouldLinkColumn(String header) {
        if (header == null) {
            return false;
        }
        String h = header.trim();
        if (h.isEmpty() || ModelProdSalesLayout.isCategoryHeader(h) || "业务分类".equals(h)
                || "Total".equalsIgnoreCase(h) || "备注".equals(h)) {
            return false;
        }
        if (isProjectInfoHeader(h)) {
            return true;
        }
        String[] plant = ModelProdSalesHeaderCatalog.plantFixedHeaders();
        for (int i = 0; i < plant.length; i++) {
            if (plant[i] != null && ModelProdSalesHeaderNames.same(plant[i], h)
                    && !ModelProdSalesLayout.isCategoryHeader(plant[i])) {
                return true;
            }
        }
        return false;
    }

    static boolean isProjectInfoHeader(String header) {
        if (header == null) {
            return false;
        }
        String h = header.trim();
        if (h.isEmpty() || ModelProdSalesLayout.isCategoryHeader(h) || "业务分类".equals(h)) {
            return false;
        }
        String canon = ModelProdSalesHeaderNames.canonical(h);
        if (ModelProdSalesLayout.isCategoryHeader(canon) || "业务分类".equals(canon)) {
            return false;
        }
        for (String name : ModelProdSalesHeaderCatalog.masterFixedHeaders()) {
            if (name == null) {
                continue;
            }
            if (name.equals(h) || name.equals(canon)
                    || ModelProdSalesHeaderNames.canonical(name).equals(canon)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 锚点月每一周：只有光学或只有模块就取有值的那个，两个都有就相乘。
     * 空着算没有值，这一周加 0 且不计入个数。屏幕上的横杠是单元格格式，不在公式里比较。
     * 有数的周相加再除以个数。没有可平均的周或出错显示「0%」。
     * 用 LET 按周分行。相对引用，不写 $。
     */
    private static String yieldAverageFormula(Sheet sheet, int header0, int start, int end, YearMonth anchor) {
        if (anchor == null) {
            return null;
        }
        int bizCol = columnOf(sheet, header0, "业务分类");
        if (bizCol < 0) {
            return null;
        }
        int optics = bizRow(sheet, bizCol, start, end, YIELD_OPTICS);
        int module = bizRow(sheet, bizCol, start, end, YIELD_MODULE);
        List<Integer> weeks = anchorWeekCols(sheet, header0, anchor);
        if (optics < 0 || module < 0 || weeks.isEmpty()) {
            return null;
        }
        List<String> parts = new ArrayList<String>();
        StringBuilder valueSum = new StringBuilder();
        StringBuilder countSum = new StringBuilder();
        for (int i = 0; i < weeks.size(); i++) {
            String n = String.valueOf(i + 1);
            int col = weeks.get(i).intValue();
            String opticsRef = localRef(col, optics);
            String moduleRef = localRef(col, module);
            parts.add("值" + n);
            parts.add(weekValue(opticsRef, moduleRef));
            parts.add("有" + n);
            parts.add(weekCount(opticsRef, moduleRef));
            if (i > 0) {
                valueSum.append("+");
                countSum.append("+");
            }
            valueSum.append("值").append(n);
            countSum.append("有").append(n);
        }
        parts.add("IF((" + countSum + ")=0,\"0%\",(" + valueSum + ")/(" + countSum + "))");
        String letBody = ModelProdSalesExcelFormula.let(parts.toArray(new String[0]));
        return "IFERROR(\n" + indentBlock(letBody) + ",\n  \"0%\"\n)";
    }

    private static String indentBlock(String text) {
        String[] lines = text.split("\n", -1);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) {
                sb.append('\n');
            }
            sb.append("  ").append(lines[i]);
        }
        return sb.toString();
    }

    /** 两个都空时这一周加 0，不把空文本送进平均。格子里的 0 仍参加计算。 */
    private static String weekValue(String opticsRef, String moduleRef) {
        String opticsAbsent = absent(opticsRef);
        String moduleAbsent = absent(moduleRef);
        return "IF(AND(" + opticsAbsent + "," + moduleAbsent + "),0,"
                + "IF(" + opticsAbsent + "," + moduleRef + ","
                + "IF(" + moduleAbsent + "," + opticsRef + ","
                + opticsRef + "*" + moduleRef + ")))";
    }

    /** 两个都空时这一周不计入个数。 */
    private static String weekCount(String opticsRef, String moduleRef) {
        return "IF(AND(" + absent(opticsRef) + "," + absent(moduleRef) + "),0,1)";
    }

    /** 只有空格算没有值。格式里显示出来的横杠仍是数字，不在这里比较。 */
    private static String absent(String ref) {
        return ref + "=\"\"";
    }

    private static int bizRow(Sheet sheet, int bizCol, int start, int end, String name) {
        for (int r = start; r <= end; r++) {
            String biz = ModelProdSalesCellReader.read(sheet, r, bizCol);
            if (biz != null && name.equals(biz.trim())) {
                return r;
            }
        }
        return -1;
    }

    private static List<Integer> anchorWeekCols(Sheet sheet, int header0, YearMonth anchor) {
        List<Integer> out = new ArrayList<Integer>();
        Row header = sheet.getRow(header0);
        if (header == null || anchor == null) {
            return out;
        }
        int year2 = anchor.getYear() % 100;
        int month = anchor.getMonthValue();
        short last = header.getLastCellNum();
        List<int[]> found = new ArrayList<int[]>();
        for (int c = 0; c < last; c++) {
            String label = ModelProdSalesCellReader.read(sheet, header0, c);
            int[] ymd = parseWeek(label);
            if (ymd == null || ymd[1] != month) {
                continue;
            }
            int y = ymd[0];
            if (y != year2 && y != anchor.getYear()) {
                continue;
            }
            found.add(new int[]{ymd[2], c});
        }
        found.sort((a, b) -> Integer.compare(a[0], b[0]));
        for (int[] item : found) {
            out.add(Integer.valueOf(item[1]));
        }
        return out;
    }

    private static int[] parseWeek(String label) {
        if (label == null) {
            return null;
        }
        String[] p = label.trim().split("/");
        if (p.length != 3) {
            return null;
        }
        try {
            int year = Integer.parseInt(p[0].trim());
            int month = Integer.parseInt(p[1].trim());
            int day = Integer.parseInt(p[2].trim());
            if (month < 1 || month > 12) {
                return null;
            }
            if (day != 1 && day != 8 && day != 15 && day != 22) {
                return null;
            }
            return new int[]{year, month, day};
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static int findHeader(Sheet sheet, String marker) {
        if (sheet == null || marker == null) {
            return -1;
        }
        int found = -1;
        int last = Math.min(sheet.getLastRowNum(), 40);
        for (int r = 0; r <= last; r++) {
            if (columnOf(sheet, r, marker) >= 0) {
                found = r;
            }
        }
        return found;
    }

    private static int columnOf(Sheet sheet, int row0, String header) {
        if (sheet == null || header == null || row0 < 0) {
            return -1;
        }
        Row row = sheet.getRow(row0);
        if (row == null) {
            return -1;
        }
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String v = ModelProdSalesCellReader.read(sheet, row0, c);
            if (v != null && ModelProdSalesHeaderNames.same(header, v)) {
                return c;
            }
        }
        return -1;
    }

    private static Cell cell(Sheet sheet, int row0, int col) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            row = sheet.createRow(row0);
        }
        Cell cell = row.getCell(col);
        if (cell == null) {
            cell = row.createCell(col);
        }
        return cell;
    }

    /** 同表相对引用。禁止在列名或行号前加 $。 */
    private static String localRef(int col, int row0) {
        return CellReference.convertNumToColString(col) + (row0 + 1);
    }

    private static String crossRef(String sheetName, int col, int row0) {
        String safe = sheetName == null ? "" : sheetName.replace("'", "''");
        return "'" + safe + "'!" + CellReference.convertNumToColString(col) + (row0 + 1);
    }

    private static final class StyleKit {
        private static final int SAMPLE_COL = 300;
        private final Workbook wb;
        private final Map<String, CellStyle> brushed = new HashMap<String, CellStyle>();

        private StyleKit(Workbook wb) {
            this.wb = wb;
        }

        /**
         * 在空白列合并出同样的行数，字号 10、微软雅黑、水平垂直居中、自动换行。
         * 返回这个合并格的样式，调用方再刷到套内。样例合并随即拆掉。
         */
        private CellStyle brushSource(Sheet sheet, int rows, boolean yield) {
            int n = Math.max(1, rows);
            String key = System.identityHashCode(sheet) + ":" + n + ":" + yield;
            CellStyle cached = brushed.get(key);
            if (cached != null) {
                return cached;
            }
            int end = n - 1;
            XSSFCellStyle prepared = baseBrush(yield);
            for (int r = 0; r <= end; r++) {
                Cell sample = cell(sheet, r, SAMPLE_COL);
                sample.setBlank();
                sample.setCellStyle(prepared);
            }
            if (end > 0) {
                unmergeColumn(sheet, SAMPLE_COL, 0, end);
                ModelProdSalesSheetBuilder.addMergeUnchecked(sheet, 0, end, SAMPLE_COL, SAMPLE_COL);
            }
            CellStyle painted = cell(sheet, 0, SAMPLE_COL).getCellStyle();
            if (end > 0) {
                unmergeColumn(sheet, SAMPLE_COL, 0, end);
            }
            for (int r = 0; r <= end; r++) {
                Cell sample = cell(sheet, r, SAMPLE_COL);
                sample.setBlank();
            }
            brushed.put(key, painted);
            return painted;
        }

        private XSSFCellStyle baseBrush(boolean yield) {
            XSSFCellStyle st = (XSSFCellStyle) wb.createCellStyle();
            Font font = wb.createFont();
            font.setFontName("微软雅黑");
            font.setFontHeightInPoints((short) 10);
            font.setColor(IndexedColors.BLACK.getIndex());
            st.setFont(font);
            st.setAlignment(HorizontalAlignment.CENTER);
            st.setVerticalAlignment(VerticalAlignment.CENTER);
            st.setWrapText(true);
            ModelProdSalesBorderSupport.applyAllBlack(st);
            st.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            // 置灰+保护路径已停用：不再 setLocked。Total良率仍灰底+0%（业务样式，非整表刷灰）。
            st.setLocked(false);
            if (yield) {
                st.setFillForegroundColor(new XSSFColor(GRAY_RGB, null));
                st.setDataFormat(wb.createDataFormat().getFormat(
                        ModelProdSalesPercentSupport.YIELD_DISPLAY_FORMAT));
            } else {
                st.setFillForegroundColor(new XSSFColor(new byte[]{(byte) 255, (byte) 255, (byte) 255}, null));
            }
            return st;
        }
    }
}
