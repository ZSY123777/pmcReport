package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 两个校验：项目对分厂看项目信息有没有被改掉；集团汇总对分厂看数量差额。
 */
public final class ModelProdSalesSheetCheckSupport {

    private static final int LIMIT = 4000;
    private static final double QTY_TOLERANCE = 0.51d;
    private static final Pattern PROJECT_REF = Pattern.compile("(?:'项目'|项目)!\\$?[A-Za-z]+\\$?(\\d+)");

    private ModelProdSalesSheetCheckSupport() {
    }

    public static Map<String, Object> compareProjectToPlants(Workbook wb) {
        Map<String, Object> out = base("project");
        Sheet project = ModelProdSalesConstants.findProjectSummarySheet(wb);
        if (project == null) {
            out.put("summary", "这份表里没有「项目」");
            return out;
        }
        int projectHeader = findHeader(project, "业务分类");
        if (projectHeader < 0) {
            projectHeader = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        }
        List<Suite> projectSuites = projectSuites(project, projectHeader);
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        int compared = 0;
        int mismatch = 0;
        boolean truncated = false;
        for (Sheet plant : plantSheets(wb)) {
            int header = findHeader(plant, ModelProdSalesLayout.HEADER_CATEGORY);
            if (header < 0) {
                header = ModelProdSalesLayout.rowHeader() - 1;
            }
            List<Boolean> used = new ArrayList<Boolean>();
            for (int i = 0; i < projectSuites.size(); i++) {
                used.add(Boolean.FALSE);
            }
            for (ModelProdSalesSummaryModuleRollupSupport.SuiteBlock block
                    : ModelProdSalesSummaryModuleRollupSupport.listSuiteBlocks(plant)) {
                int end = Math.min(plant.getLastRowNum(), block.row0 + ModelProdSalesLayout.ROWS_PER_BLOCK - 1);
                Suite src = matchProject(project, projectSuites, used, plant, block.row0, block.key);
                compared++;
                if (src == null) {
                    mismatch++;
                    if (rows.size() < LIMIT) {
                        rows.add(diffRow(plant.getSheetName(), suiteLabel(plant, header, block.row0),
                                "", "", "", "分厂这套对不上项目",
                                plant.getSheetName(), block.row0, -1));
                    } else {
                        truncated = true;
                    }
                    continue;
                }
                int[] counted = compareProjectInfo(project, src, plant, header, block.row0, end, rows,
                        plant.getSheetName());
                mismatch += counted[0];
                if (counted[1] > 0) {
                    truncated = true;
                }
            }
        }
        out.put("checked_count", compared);
        out.put("mismatch_count", mismatch);
        out.put("truncated", truncated);
        out.put("rows", rows);
        if (compared == 0) {
            out.put("summary", "没有可对比的分厂套");
        } else if (mismatch == 0) {
            out.put("summary", "对比 " + compared + " 套，项目信息与分厂一致");
        } else {
            out.put("summary", "对比 " + compared + " 套，" + mismatch + " 处与项目不一致"
                    + (truncated ? "（只列出前 " + LIMIT + " 条）" : ""));
        }
        return out;
    }

    public static Map<String, Object> compareGroupToPlants(Workbook wb) {
        Map<String, Object> out = base("group");
        Sheet group = wb == null ? null : wb.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
        if (group == null) {
            out.put("summary", "这份表里没有「集团汇总」");
            return out;
        }
        int header = findHeader(group, ModelProdSalesLayout.HEADER_CATEGORY);
        if (header < 0) {
            header = ModelProdSalesLayout.groupSummaryHeaderRow0();
        }
        List<Integer> valueCols = monthAndTotalCols(group, header);
        int catCol = columnOf(group, header, ModelProdSalesLayout.HEADER_CATEGORY);
        List<Sheet> plants = plantSheets(wb);
        Map<String, Map<String, ArrayDeque<Integer>>> byPlant =
                new LinkedHashMap<String, Map<String, ArrayDeque<Integer>>>();
        for (Sheet plant : plants) {
            Map<String, ArrayDeque<Integer>> queues = new LinkedHashMap<String, ArrayDeque<Integer>>();
            for (ModelProdSalesSummaryModuleRollupSupport.SuiteBlock block
                    : ModelProdSalesSummaryModuleRollupSupport.listSuiteBlocks(plant)) {
                ArrayDeque<Integer> q = queues.get(block.key);
                if (q == null) {
                    q = new ArrayDeque<Integer>();
                    queues.put(block.key, q);
                }
                q.add(Integer.valueOf(block.row0));
            }
            byPlant.put(plant.getSheetName(), queues);
        }
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        int checked = 0;
        int mismatch = 0;
        boolean truncated = false;
        int start = ModelProdSalesLayout.groupSummaryDataStartRow0();
        int step = ModelProdSalesLayout.GROUP_ROWS_PER_BLOCK;
        int last = group.getLastRowNum();
        for (int block = start; block + 7 <= last; block += step) {
            if (!looksLikeBlock(group, block, catCol)) {
                break;
            }
            int end = Math.min(last, block + step - 1);
            String key = blockKey(group, block);
            String suite = suiteLabel(group, header, block);
            List<PlantRow> hits = new ArrayList<PlantRow>();
            for (Sheet plant : plants) {
                Map<String, ArrayDeque<Integer>> queues = byPlant.get(plant.getSheetName());
                ArrayDeque<Integer> q = queues == null ? null : queues.get(key);
                if (q == null || q.isEmpty()) {
                    continue;
                }
                hits.add(new PlantRow(plant, q.poll().intValue()));
            }
            for (String item : ModelProdSalesLayout.ITEM_LABELS) {
                int grow = findItemRow(group, block, end, catCol, item);
                if (grow < 0) {
                    continue;
                }
                for (Integer colObj : valueCols) {
                    int col = colObj.intValue();
                    String colName = ModelProdSalesCellReader.read(group, header, col);
                    double groupValue = numberAt(group, grow, col);
                    double sum = 0d;
                    for (PlantRow hit : hits) {
                        int plantHeader = findHeader(hit.sheet, ModelProdSalesLayout.HEADER_CATEGORY);
                        if (plantHeader < 0) {
                            plantHeader = ModelProdSalesLayout.rowHeader() - 1;
                        }
                        int plantCol = columnOf(hit.sheet, plantHeader, colName);
                        int plantCat = columnOf(hit.sheet, plantHeader, ModelProdSalesLayout.HEADER_CATEGORY);
                        int plantEnd = Math.min(hit.sheet.getLastRowNum(),
                                hit.row0 + ModelProdSalesLayout.ROWS_PER_BLOCK - 1);
                        int prow = findItemRow(hit.sheet, hit.row0, plantEnd, plantCat, item);
                        if (prow >= 0 && plantCol >= 0) {
                            sum += numberAt(hit.sheet, prow, plantCol);
                        }
                    }
                    checked++;
                    if (Math.abs(groupValue - sum) > QTY_TOLERANCE) {
                        mismatch++;
                        if (rows.size() < LIMIT) {
                            rows.add(valueRow(suite, item, colName, groupValue, sum, groupValue - sum,
                                    group.getSheetName(), grow, col));
                        } else {
                            truncated = true;
                        }
                    }
                }
            }
        }
        out.put("checked_count", checked);
        out.put("mismatch_count", mismatch);
        out.put("truncated", truncated);
        out.put("rows", rows);
        if (checked == 0) {
            out.put("summary", "没有可校验的集团汇总数量格");
        } else if (mismatch == 0) {
            out.put("summary", "校验 " + checked + " 格，集团汇总与分厂合计一致");
        } else {
            out.put("summary", "校验 " + checked + " 格，" + mismatch + " 处差额不为 0"
                    + (truncated ? "（只列出前 " + LIMIT + " 条）" : ""));
        }
        return out;
    }

    /**
     * 最终汇总原始表对第四步里按人拆开、可能又手改过的表。
     * 只比第四步里仍显示的行，隐藏行是别人的套。
     */
    public static Map<String, Object> compareOriginToReviewed(Workbook origin, Map<String, Workbook> reviewedByPerson) {
        Map<String, Object> out = base("review");
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        if (reviewedByPerson == null || reviewedByPerson.isEmpty()) {
            out.put("summary", "这一月还没有定版表，没法对入手动审核");
            out.put("rows", rows);
            return out;
        }
        int checked = 0;
        int mismatch = 0;
        boolean truncated = false;
        for (Map.Entry<String, Workbook> entry : reviewedByPerson.entrySet()) {
            String person = entry.getKey() == null ? "" : entry.getKey();
            Workbook reviewed = entry.getValue();
            if (reviewed == null || origin == null) {
                continue;
            }
            for (int i = 0; i < origin.getNumberOfSheets(); i++) {
                Sheet left = origin.getSheetAt(i);
                Sheet right = reviewed.getSheet(left.getSheetName());
                if (right == null) {
                    continue;
                }
                int header = findHeader(left, ModelProdSalesLayout.HEADER_CATEGORY);
                if (header < 0) {
                    continue;
                }
                int catCol = columnOf(left, header, ModelProdSalesLayout.HEADER_CATEGORY);
                List<Integer> cols = monthAndTotalCols(left, header);
                int last = Math.min(left.getLastRowNum(), right.getLastRowNum());
                for (int r = header + 1; r <= last; r++) {
                    if (isHidden(right, r)) {
                        continue;
                    }
                    String item = catCol < 0 ? "" : ModelProdSalesCellReader.read(left, r, catCol);
                    if (item == null || item.trim().isEmpty()) {
                        continue;
                    }
                    for (int c = 0; c < cols.size(); c++) {
                        int col = cols.get(c).intValue();
                        String colName = ModelProdSalesCellReader.read(left, header, col);
                        double originValue = numberAt(left, r, col);
                        double reviewedValue = numberAt(right, r, col);
                        checked++;
                        if (Math.abs(originValue - reviewedValue) > QTY_TOLERANCE) {
                            mismatch++;
                            if (rows.size() < LIMIT) {
                                rows.add(valueRow(person + " " + item.trim(), item.trim(), colName,
                                        originValue, reviewedValue, originValue - reviewedValue,
                                        left.getSheetName(), r, col));
                            } else {
                                truncated = true;
                            }
                        }
                    }
                }
            }
        }
        out.put("checked_count", checked);
        out.put("mismatch_count", mismatch);
        out.put("truncated", truncated);
        out.put("rows", rows);
        if (checked == 0) {
            out.put("summary", "没有可对的数量格");
        } else if (mismatch == 0) {
            out.put("summary", "校验 " + checked + " 格，最终汇总与定版一致");
        } else {
            out.put("summary", "校验 " + checked + " 格，" + mismatch + " 处和定版不一致"
                    + (truncated ? "（只列出前 " + LIMIT + " 条）" : ""));
        }
        return out;
    }

    private static boolean isHidden(Sheet sheet, int row0) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            return false;
        }
        if (row.getZeroHeight()) {
            return true;
        }
        if (row instanceof org.apache.poi.xssf.usermodel.XSSFRow) {
            return ((org.apache.poi.xssf.usermodel.XSSFRow) row).getCTRow().getHidden();
        }
        return false;
    }

    private static int[] compareProjectInfo(Sheet project, Suite src, Sheet plant, int header,
            int start, int end, List<Map<String, Object>> rows, String sheetName) {
        int mismatch = 0;
        int extra = 0;
        Row head = plant.getRow(header);
        if (head == null) {
            return new int[]{0, 0};
        }
        short last = head.getLastCellNum();
        String suite = suiteLabel(project, src.header0, src.row0);
        for (int c = 0; c < last; c++) {
            String name = ModelProdSalesCellReader.read(plant, header, c);
            if (!ModelProdSalesProjectInfoLinkSupport.isProjectInfoHeader(name)) {
                continue;
            }
            int srcCol = columnOf(project, src.header0, name.trim());
            String left = srcCol < 0 ? "" : ModelProdSalesCellReader.read(project, src.row0, srcCol);
            String first = ModelProdSalesCellReader.read(plant, start, c);
            if (!sameValue(left, first)) {
                mismatch++;
                if (rows.size() < LIMIT) {
                    String note = cellIsFormula(plant, start, c) ? "值不一致" : "分厂已改成数值";
                    rows.add(diffRow(plant.getSheetName(), suite, name.trim(), left, first, note,
                            sheetName, start, c));
                } else {
                    extra++;
                }
            }
            for (int r = start + 1; r <= end; r++) {
                String right = ModelProdSalesCellReader.read(plant, r, c);
                if (right == null || right.trim().isEmpty() || sameValue(first, right)) {
                    continue;
                }
                mismatch++;
                if (rows.size() < LIMIT) {
                    rows.add(diffRow(plant.getSheetName(), suite, name.trim(), first, right, "套内没有跟着第一行",
                            sheetName, r, c));
                } else {
                    extra++;
                }
            }
        }
        return new int[]{mismatch, extra};
    }

    private static Suite matchProject(Sheet project, List<Suite> suites, List<Boolean> used,
            Sheet plant, int plantRow, String plantKey) {
        int linked = linkedProjectRow(plant, plantRow);
        if (linked >= 0) {
            for (int i = 0; i < suites.size(); i++) {
                if (!used.get(i).booleanValue() && suites.get(i).row0 == linked) {
                    used.set(i, Boolean.TRUE);
                    return suites.get(i);
                }
            }
        }
        if (plantKey != null) {
            for (int i = 0; i < suites.size(); i++) {
                if (!used.get(i).booleanValue() && plantKey.equals(suites.get(i).key)) {
                    used.set(i, Boolean.TRUE);
                    return suites.get(i);
                }
            }
        }
        int remain = 0;
        int only = -1;
        for (int i = 0; i < suites.size(); i++) {
            if (!used.get(i).booleanValue()) {
                remain++;
                only = i;
            }
        }
        if (remain == 1 && only >= 0) {
            used.set(only, Boolean.TRUE);
            return suites.get(only);
        }
        return null;
    }

    private static int linkedProjectRow(Sheet plant, int row0) {
        Row row = plant.getRow(row0);
        if (row == null) {
            return -1;
        }
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            Cell cell = row.getCell(c);
            if (cell == null || cell.getCellType() != CellType.FORMULA) {
                continue;
            }
            String formula = cell.getCellFormula();
            Matcher matcher = PROJECT_REF.matcher(formula == null ? "" : formula);
            if (matcher.find()) {
                try {
                    return Integer.parseInt(matcher.group(1)) - 1;
                } catch (NumberFormatException ignored) {
                    return -1;
                }
            }
        }
        return -1;
    }

    private static List<Suite> projectSuites(Sheet project, int header0) {
        List<Suite> out = new ArrayList<Suite>();
        int bizCol = columnOf(project, header0, "业务分类");
        if (bizCol < 0) {
            return out;
        }
        int last = project.getLastRowNum();
        int r = header0 + 1;
        while (r <= last) {
            String biz = ModelProdSalesCellReader.read(project, r, bizCol);
            if (!ModelProdSalesConstants.isSalesForecastBizCategory(biz)) {
                r++;
                continue;
            }
            int len = ModelProdSalesBizSuiteWalkSupport.suiteLengthAt(project, r, bizCol, last);
            if (len <= 0) {
                break;
            }
            Suite suite = new Suite();
            suite.header0 = header0;
            suite.row0 = r;
            suite.key = blockKey(project, r);
            out.add(suite);
            r += len;
        }
        return out;
    }

    private static String blockKey(Sheet sheet, int row0) {
        return ModelProdSalesSummaryModuleRollupSupport.suiteKeyAt(sheet, row0);
    }

    private static boolean looksLikeBlock(Sheet sheet, int block, int catCol) {
        String cat = ModelProdSalesCellReader.read(sheet, block, catCol);
        if (cat != null) {
            for (String label : ModelProdSalesLayout.ITEM_LABELS) {
                if (label.equals(cat.trim())) {
                    return true;
                }
            }
        }
        return !blockKey(sheet, block).isEmpty();
    }

    private static int findItemRow(Sheet sheet, int start, int end, int catCol, String item) {
        if (catCol < 0) {
            return -1;
        }
        for (int r = start; r <= end; r++) {
            String cat = ModelProdSalesCellReader.read(sheet, r, catCol);
            if (cat != null && item.equals(cat.trim())) {
                return r;
            }
        }
        return -1;
    }

    private static List<Integer> monthAndTotalCols(Sheet sheet, int header0) {
        List<Integer> out = new ArrayList<Integer>();
        Row header = sheet.getRow(header0);
        if (header == null) {
            return out;
        }
        short last = header.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String label = ModelProdSalesCellReader.read(sheet, header0, c);
            if (label == null) {
                continue;
            }
            String t = label.trim();
            if ("Total".equals(t) || t.matches("\\d{4}-\\d{2}")) {
                out.add(Integer.valueOf(c));
            }
        }
        return out;
    }

    private static List<Sheet> plantSheets(Workbook wb) {
        List<Sheet> out = new ArrayList<Sheet>();
        if (wb == null) {
            return out;
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet != null && ModelProdSalesConstants.isPlantOutputSheetName(sheet.getSheetName())) {
                out.add(sheet);
            }
        }
        return out;
    }

    private static double numberAt(Sheet sheet, int row0, int col) {
        String text = ModelProdSalesCellReader.read(sheet, row0, col);
        if (text == null) {
            return 0d;
        }
        String t = text.trim().replace(",", "").replace("%", "");
        if (t.isEmpty() || "-".equals(t) || "—".equals(t)) {
            return 0d;
        }
        try {
            return Double.parseDouble(t);
        } catch (NumberFormatException ex) {
            return 0d;
        }
    }

    private static boolean sameValue(String left, String right) {
        String a = left == null ? "" : left.trim();
        String b = right == null ? "" : right.trim();
        if ("-".equals(a) || "—".equals(a)) {
            a = "";
        }
        if ("-".equals(b) || "—".equals(b)) {
            b = "";
        }
        if (a.equals(b)) {
            return true;
        }
        try {
            double da = Double.parseDouble(a.replace(",", "").replace("%", ""));
            double db = Double.parseDouble(b.replace(",", "").replace("%", ""));
            return Math.abs(da - db) < 0.0000001d;
        } catch (NumberFormatException ex) {
            return false;
        }
    }

    private static boolean cellIsFormula(Sheet sheet, int row0, int col) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            return false;
        }
        Cell cell = row.getCell(col);
        return cell != null && cell.getCellType() == CellType.FORMULA;
    }

    private static String suiteLabel(Sheet sheet, int header0, int row0) {
        String projectNo = readHeader(sheet, header0, row0, "项目号");
        String model = readHeader(sheet, header0, row0, "机种-DP/MRP");
        if (!projectNo.isEmpty() && !model.isEmpty()) {
            return projectNo + " / " + model;
        }
        if (!projectNo.isEmpty()) {
            return projectNo;
        }
        if (!model.isEmpty()) {
            return model;
        }
        String dept = readHeader(sheet, header0, row0, "部门");
        return dept.isEmpty() ? ("第 " + (row0 + 1) + " 行") : dept;
    }

    private static String readHeader(Sheet sheet, int header0, int row0, String name) {
        int col = columnOf(sheet, header0, name);
        if (col < 0) {
            return "";
        }
        String v = ModelProdSalesCellReader.read(sheet, row0, col);
        return v == null ? "" : v.trim();
    }

    private static int findHeader(Sheet sheet, String marker) {
        if (sheet == null) {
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
            if (v != null && header.equals(v.trim())) {
                return c;
            }
        }
        return -1;
    }

    private static Map<String, Object> diffRow(String plant, String suite, String column,
            String projectValue, String plantValue, String note,
            String sheetName, int row0, int col) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("plant", plant);
        row.put("suite", suite);
        row.put("column", column);
        row.put("project_value", projectValue);
        row.put("plant_value", plantValue);
        row.put("note", note);
        putLocation(row, sheetName, row0, col);
        return row;
    }

    private static Map<String, Object> valueRow(String suite, String item, String column,
            double groupValue, double plantSum, double delta,
            String sheetName, int row0, int col) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("suite", suite);
        row.put("item", item);
        row.put("column", column);
        row.put("group_value", formatQty(groupValue));
        row.put("plant_sum", formatQty(plantSum));
        row.put("delta", formatQty(delta));
        putLocation(row, sheetName, row0, col);
        return row;
    }

    private static void putLocation(Map<String, Object> row, String sheetName, int row0, int col) {
        if (sheetName != null && !sheetName.isEmpty()) {
            row.put("sheet", sheetName);
        }
        if (row0 >= 0) {
            row.put("excel_row", Integer.valueOf(row0 + 1));
        }
        if (col >= 0) {
            row.put("excel_col", Integer.valueOf(col));
        }
    }

    private static String formatQty(double value) {
        if (Math.abs(value - Math.rint(value)) < 0.0000001d && !Double.isInfinite(value)) {
            return String.valueOf((long) Math.rint(value));
        }
        return String.valueOf(value);
    }

    private static Map<String, Object> base(String kind) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("kind", kind);
        out.put("checked_count", 0);
        out.put("mismatch_count", 0);
        out.put("truncated", Boolean.FALSE);
        out.put("rows", new ArrayList<Map<String, Object>>());
        out.put("summary", "");
        return out;
    }

    private static final class Suite {
        private int header0;
        private int row0;
        private String key;
    }

    private static final class PlantRow {
        private final Sheet sheet;
        private final int row0;

        private PlantRow(Sheet sheet, int row0) {
            this.sheet = sheet;
            this.row0 = row0;
        }
    }
}
