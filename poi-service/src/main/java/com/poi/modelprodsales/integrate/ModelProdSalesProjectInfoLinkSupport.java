package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesBorderSupport;
import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import com.poi.modelprodsales.ModelProdSalesHeaderNames;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 写表硬规则（与 {@code .cursor/rules/model-prod-sales-sheet.mdc}、开发手册一致，禁止另写）：
 * 整页公式相对引用，禁止 {@code $}。
 * 项目表一套是一个项目。项目信息只有套首行是实际值，其余行等于套首行；
 * 样式从套首格格式刷（{@link StyleKit#projectInfo} / {@link StyleKit#yieldLocked}），再纵向合并。
 * 业务分类每行一个，不进这次合并。
 * 分厂、汇总、集团汇总：套首行指向项目表，其余行清空后纵向合并。
 * Total良率置灰锁定，公式是当月四周平均光学良率乘当月四周平均模块良率。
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

    /** 填写模板 / 项目表：套首行是实际值，其余行等于套首行（相对引用），格式刷后纵向合并。 */
    public static void applyFillTemplate(Sheet sheet, YearMonth anchor) {
        if (sheet == null) {
            return;
        }
        YearMonth ym = anchor != null ? anchor : ModelProdSalesLayout.periodAnchor();
        com.poi.mtrpart.MtrProjectMirrorService.rewriteSheet(sheet);
        ModelProdSalesProjectSuiteOutputSupport.apply(sheet);
        int header0 = findHeader(sheet, "业务分类");
        if (header0 < 0) {
            header0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        }
        StyleKit kit = new StyleKit(sheet.getWorkbook());
        List<int[]> suites = fillSuites(sheet, header0);
        for (int[] suite : suites) {
            linkBlock(sheet, header0, suite[0], suite[1], null, -1, null, ym, kit);
        }
    }

    /**
     * 终表：项目表套内公式；厂别 / 汇总 / 集团汇总的项目信息等于「项目」套首行。
     */
    public static void applyWorkbook(Workbook wb, YearMonth anchor) {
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
        Map<String, ArrayDeque<Integer>> sources = new LinkedHashMap<String, ArrayDeque<Integer>>();
        int projectHeader = -1;
        if (project != null) {
            ModelProdSalesProjectSuiteOutputSupport.apply(project);
            projectHeader = findHeader(project, "业务分类");
            if (projectHeader < 0) {
                projectHeader = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            }
            String[] fixed = ModelProdSalesHeaderCatalog.plantFixedHeaders();
            for (int[] suite : fillSuites(project, projectHeader)) {
                String key = blockKey(project, suite[0], fixed);
                ArrayDeque<Integer> q = sources.get(key);
                if (q == null) {
                    q = new ArrayDeque<Integer>();
                    sources.put(key, q);
                }
                q.add(Integer.valueOf(suite[0]));
                linkBlock(project, projectHeader, suite[0], suite[1], null, -1, null, ym, kit);
            }
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null || sheet == project) {
                continue;
            }
            String name = sheet.getSheetName();
            if (ModelProdSalesConstants.isGroupSummarySheetName(name)) {
                linkOutputBlocks(sheet, project, projectHeader, sources, ym, kit, true);
            } else if (ModelProdSalesConstants.isSummarySheetName(name)
                    || ModelProdSalesConstants.isPlantOutputSheetName(name)) {
                linkOutputBlocks(sheet, project, projectHeader, sources, ym, kit, false);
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
            Map<String, ArrayDeque<Integer>> sources, YearMonth anchor, StyleKit kit, boolean group) {
        int header0 = findHeader(sheet, ModelProdSalesLayout.HEADER_CATEGORY);
        if (header0 < 0) {
            header0 = group
                    ? ModelProdSalesLayout.groupSummaryHeaderRow0()
                    : ModelProdSalesLayout.rowHeader() - 1;
        }
        String[] fixed = ModelProdSalesHeaderCatalog.plantFixedHeaders();
        if (group) {
            int start = ModelProdSalesLayout.groupSummaryDataStartRow0();
            int step = ModelProdSalesLayout.GROUP_ROWS_PER_BLOCK;
            int last = sheet.getLastRowNum();
            for (int block = start; block <= last; block += step) {
                if (!looksLikeDataBlock(sheet, block, header0)) {
                    break;
                }
                int end = Math.min(last, block + step - 1);
                Integer src = pollSource(sources, blockKey(sheet, block, fixed));
                linkBlock(sheet, header0, block, end, project, projectHeader, src, anchor, kit);
            }
        } else {
            for (ModelProdSalesSummaryModuleRollupSupport.SuiteBlock block
                    : ModelProdSalesSummaryModuleRollupSupport.listSuiteBlocks(sheet)) {
                int end = Math.min(sheet.getLastRowNum(),
                        block.row0 + ModelProdSalesLayout.ROWS_PER_BLOCK - 1);
                Integer src = pollSource(sources, block.key);
                linkBlock(sheet, header0, block.row0, end, project, projectHeader, src, anchor, kit);
            }
        }
    }

    private static void linkBlock(Sheet sheet, int header0, int start, int end,
            Sheet project, int projectHeader, Integer projectRow0, YearMonth anchor, StyleKit kit) {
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
            if (!isProjectInfoHeader(name)) {
                continue;
            }
            unmergeColumn(sheet, c, start, end);
            boolean totalYield = HEADER_TOTAL_YIELD.equals(name.trim());
            int srcCol = -1;
            if (project != null && projectRow0 != null && projectHeader >= 0) {
                srcCol = columnOf(project, projectHeader, name.trim());
            }
            Cell first = cell(sheet, start, c);
            if (project != null && projectRow0 != null && srcCol >= 0) {
                first.setCellFormula(crossRef(project.getSheetName(), srcCol, projectRow0.intValue()));
            } else if (totalYield && yieldFormula != null) {
                first.setCellFormula(yieldFormula);
            }
            boolean onProjectSheet = project == null;
            if (onProjectSheet) {
                fakeMergeDown(sheet, c, start, end, first, totalYield, kit);
            } else {
                CellStyle look = totalYield
                        ? kit.yieldLocked(first.getCellStyle())
                        : kit.projectInfo(first.getCellStyle());
                first.setCellStyle(look);
                for (int r = start + 1; r <= end; r++) {
                    Cell below = cell(sheet, r, c);
                    below.setBlank();
                    below.setCellStyle(look);
                }
                if (end > start && mergeRangeFree(sheet, c, start, end)) {
                    sheet.addMergedRegion(new CellRangeAddress(start, end, c, c));
                }
            }
        }
    }

    /**
     * 套首行是实际值。下面每格等于套首行，相对引用，不写 $。
     * 样式从套首格格式刷下去，再按填写模板同样纵向合并。
     */
    private static void fakeMergeDown(Sheet sheet, int col, int start, int end,
            Cell first, boolean totalYield, StyleKit kit) {
        CellStyle look = totalYield
                ? kit.yieldLocked(first.getCellStyle())
                : kit.projectInfo(first.getCellStyle());
        first.setCellStyle(look);
        String ref = CellReference.convertNumToColString(col) + (start + 1);
        for (int r = start + 1; r <= end; r++) {
            Cell below = cell(sheet, r, col);
            below.setCellFormula(ref);
            below.setCellStyle(look);
        }
        if (end > start && mergeRangeFree(sheet, col, start, end)) {
            sheet.addMergedRegion(new CellRangeAddress(start, end, col, col));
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

    private static Integer pollSource(Map<String, ArrayDeque<Integer>> sources, String key) {
        if (sources == null || key == null) {
            return null;
        }
        ArrayDeque<Integer> q = sources.get(key);
        if (q == null || q.isEmpty()) {
            return null;
        }
        return q.poll();
    }

    private static String blockKey(Sheet sheet, int row0, String[] fixedHeaders) {
        Map<String, String> fixed = new LinkedHashMap<String, String>();
        if (fixedHeaders != null) {
            for (int c = 0; c < fixedHeaders.length; c++) {
                String h = fixedHeaders[c];
                if (h == null || h.isEmpty() || !isProjectInfoHeader(h)) {
                    continue;
                }
                String v = ModelProdSalesCellReader.read(sheet, row0, c);
                if (v != null && !v.isEmpty()) {
                    fixed.put(h, v);
                }
            }
        }
        return ModelProdSalesProductKey.of(fixed);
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

    /** 当月四周平均光学良率 × 当月四周平均模块良率。相对引用，不写 $。 */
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
        return "AVERAGE(" + weekRefs(weeks, optics) + ")*AVERAGE(" + weekRefs(weeks, module) + ")";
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

    private static String weekRefs(List<Integer> weeks, int row0) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < weeks.size(); i++) {
            if (i > 0) {
                sb.append(",");
            }
            sb.append(localRef(weeks.get(i).intValue(), row0));
        }
        return sb.toString();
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

    private static boolean mergeRangeFree(Sheet sheet, int col, int start, int end) {
        for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (region == null) {
                continue;
            }
            if (region.getFirstColumn() <= col && region.getLastColumn() >= col
                    && region.getLastRow() >= start && region.getFirstRow() <= end) {
                return false;
            }
        }
        return true;
    }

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
        private final Workbook wb;
        private final Map<Integer, CellStyle> locked = new HashMap<Integer, CellStyle>();
        private final Map<Integer, CellStyle> centered = new HashMap<Integer, CellStyle>();

        private StyleKit(Workbook wb) {
            this.wb = wb;
        }

        private CellStyle yieldLocked(CellStyle src) {
            int key = src == null ? -1 : src.getIndex();
            CellStyle cached = locked.get(Integer.valueOf(key));
            if (cached != null) {
                return cached;
            }
            XSSFCellStyle st = (XSSFCellStyle) wb.createCellStyle();
            if (src != null) {
                st.cloneStyleFrom(src);
            }
            st.setLocked(true);
            st.setFillForegroundColor(new XSSFColor(GRAY_RGB, null));
            st.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            st.setDataFormat(wb.createDataFormat().getFormat("0%"));
            st.setAlignment(HorizontalAlignment.CENTER);
            st.setVerticalAlignment(VerticalAlignment.CENTER);
            ModelProdSalesBorderSupport.applyAllBlack(st);
            locked.put(Integer.valueOf(key), st);
            return st;
        }

        /** 保留原字体、底色、数字格式，补上固定列的细黑边和居中。 */
        private CellStyle projectInfo(CellStyle src) {
            int key = src == null ? -1 : src.getIndex();
            CellStyle cached = centered.get(Integer.valueOf(key));
            if (cached != null) {
                return cached;
            }
            XSSFCellStyle st = (XSSFCellStyle) wb.createCellStyle();
            if (src != null) {
                st.cloneStyleFrom(src);
            }
            st.setAlignment(HorizontalAlignment.CENTER);
            st.setVerticalAlignment(VerticalAlignment.CENTER);
            st.setLocked(false);
            ModelProdSalesBorderSupport.applyAllBlack(st);
            centered.put(Integer.valueOf(key), st);
            return st;
        }
    }
}
