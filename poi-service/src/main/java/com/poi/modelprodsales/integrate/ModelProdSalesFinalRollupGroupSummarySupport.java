package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesExcelUtils;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import com.poi.modelprodsales.ModelProdSalesHeaderNames;
import com.poi.modelprodsales.ModelProdSalesProdSalesDataSupport;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

/**
 * 最终汇总专用「集团汇总」：按「项目」套数与顺序整本新建。
 * <p>不对账、不返修；不叠来源集团汇总；项目信息套内每一行都引用项目对应套（不分首行/其他行）。</p>
 */
public final class ModelProdSalesFinalRollupGroupSummarySupport {

    private ModelProdSalesFinalRollupGroupSummarySupport() {
    }

    /**
     * 丢掉已有「集团汇总」后，按当前「项目」表重建一页。
     *
     * @return 生成的套数；无项目套则 0
     */
    public static int build(XSSFWorkbook wb, YearMonth period) {
        if (wb == null) {
            return 0;
        }
        removeGroupSheet(wb);
        Sheet project = ModelProdSalesConstants.findProjectSummarySheet(wb);
        if (project == null) {
            return 0;
        }
        int projectHeader = findHeaderRow(project, "业务分类");
        if (projectHeader < 0) {
            projectHeader = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        }
        List<int[]> projectSuites = listProjectSuites(project, projectHeader);
        if (projectSuites.isEmpty()) {
            return 0;
        }

        YearMonth ym = period != null ? period : ModelProdSalesLayout.periodAnchor();
        if (ym == null) {
            ym = YearMonth.now();
        }
        List<Integer> years = ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(ym);
        ModelProdSalesColumnMap cols = new ModelProdSalesColumnMap(years, ym);

        YearMonth previous = ModelProdSalesLayout.periodAnchor();
        ModelProdSalesLayout.setPeriodAnchor(ym);
        ModelProdSalesHeaderCatalog.useOutputScope("group");
        try {
            XSSFSheet group = wb.createSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
            ModelProdSalesStyles styles = new ModelProdSalesStyles(wb);
            writeFrame(group, years, cols, styles);
            String[] groupHeaders = ModelProdSalesHeaderCatalog.groupFixedHeaders();
            int catCol = categoryCol(groupHeaders);
            String projectQuoted = quoteSheet(project.getSheetName());

            int dataStart = ModelProdSalesLayout.groupSummaryDataStartRow0();
            int suiteRows = ModelProdSalesLayout.GROUP_ROWS_PER_BLOCK;
            String[] labels = ModelProdSalesLayout.GROUP_SUITE_LABELS;
            List<PlantSuiteIndex> plants = indexPlantSuites(wb);

            for (int s = 0; s < projectSuites.size(); s++) {
                int[] suite = projectSuites.get(s);
                int projectStart = suite[0];
                int blockStart = dataStart + s * suiteRows;
                for (int r = 0; r < suiteRows; r++) {
                    int row0 = blockStart + r;
                    Row row = group.getRow(row0);
                    if (row == null) {
                        row = group.createRow(row0);
                    }
                    row.setHeightInPoints(18f);
                    writeProjectInfoFormulas(row, groupHeaders, project, projectHeader,
                            projectQuoted, projectStart, styles);
                    Cell cat = row.getCell(catCol);
                    if (cat == null) {
                        cat = row.createCell(catCol);
                    }
                    cat.setCellValue(labels[r]);
                    cat.setCellStyle(styles.itemLabel(r >= ModelProdSalesLayout.ITEM_MODULE_INPUT
                            || ModelProdSalesLayout.isSuiteDiffItem(r)));
                }
                writeMonthAndDiffFormulas(group, blockStart, cols, styles, plants, s, labels);
            }

            int lastData = dataStart + projectSuites.size() * suiteRows - 1;
            ModelProdSalesSheetTopTotalSupport.writeTopTotal(
                    group, cols, styles, lastData, ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
            ModelProdSalesColumnGrouping.applyForGroupSummary(group, cols);
            hideWeekColumns(group, cols);
            return projectSuites.size();
        } finally {
            ModelProdSalesHeaderCatalog.useOutputScope(null);
            if (previous != null) {
                ModelProdSalesLayout.setPeriodAnchor(previous);
            } else {
                ModelProdSalesLayout.clearPeriodAnchor();
            }
        }
    }

    private static void writeFrame(XSSFSheet group, List<Integer> years, ModelProdSalesColumnMap cols,
                                   ModelProdSalesStyles styles) {
        int weekGroup0 = ModelProdSalesLayout.groupSummaryWeekGroupRow0();
        int header0 = ModelProdSalesLayout.groupSummaryHeaderRow0();
        for (int r = 0; r <= header0; r++) {
            if (group.getRow(r) == null) {
                group.createRow(r);
            }
        }
        Row groupRow = group.getRow(weekGroup0);
        groupRow.setHeightInPoints(18f);
        Row headerRow = group.getRow(header0);
        headerRow.setHeightInPoints(28f);

        String[] fixed = ModelProdSalesHeaderCatalog.groupFixedHeaders();
        for (int c = 0; c < fixed.length; c++) {
            Cell cell = headerRow.getCell(c);
            if (cell == null) {
                cell = headerRow.createCell(c);
            }
            cell.setCellValue(fixed[c]);
            cell.setCellStyle(styles.fixedHeader());
        }
        int col = cols.monthStart();
        for (int year : years) {
            int yearIdx = ModelProdSalesLayout.yearIndex(years, year);
            for (int month = 1; month <= ModelProdSalesLayout.MONTHS_PER_YEAR; month++) {
                Cell monthCell = headerRow.getCell(col);
                if (monthCell == null) {
                    monthCell = headerRow.createCell(col);
                }
                monthCell.setCellValue(ModelProdSalesLayout.monthHeaderText(year, month));
                monthCell.setCellStyle(styles.monthHeader(yearIdx));
                col++;
            }
        }
        String[] bridge = ModelProdSalesHeaderCatalog.plantBridgeHeaders();
        for (int b = 0; b < bridge.length; b++) {
            int bridgeCol = cols.bridgeStart() + b;
            Cell bridgeCell = headerRow.getCell(bridgeCol);
            if (bridgeCell == null) {
                bridgeCell = headerRow.createCell(bridgeCol);
            }
            bridgeCell.setCellValue(bridge[b]);
            bridgeCell.setCellStyle(styles.bridgeHeader());
        }
    }

    /**
     * 套内每一行项目信息列都写成指向「项目」该套起始行的公式，不分首行/其他行。
     */
    private static void writeProjectInfoFormulas(Row row, String[] groupHeaders, Sheet project,
                                                 int projectHeader, String projectQuoted,
                                                 int projectStart, ModelProdSalesStyles styles) {
        if (row == null || groupHeaders == null || project == null) {
            return;
        }
        int excelRow = projectStart + 1;
        for (int c = 0; c < groupHeaders.length; c++) {
            String header = groupHeaders[c];
            if (!isProjectInfoHeader(header)) {
                continue;
            }
            int projectCol = findHeaderCol(project, projectHeader, header);
            if (projectCol < 0) {
                continue;
            }
            Cell cell = row.getCell(c);
            if (cell == null) {
                cell = row.createCell(c);
            }
            cell.setCellStyle(styles.blockData(true));
            String formula = ModelProdSalesExcelUtils.sheetCellRef(projectQuoted, projectCol, excelRow);
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, formula);
        }
    }

    private static void writeMonthAndDiffFormulas(XSSFSheet group, int blockStart,
                                                  ModelProdSalesColumnMap cols, ModelProdSalesStyles styles,
                                                  List<PlantSuiteIndex> plants, int suiteIndex,
                                                  String[] labels) {
        List<Integer> years = cols.getYears();
        String firstMonth = ModelProdSalesExcelUtils.colLetterFromIndex(cols.monthStart());
        String lastMonth = ModelProdSalesExcelUtils.colLetterFromIndex(cols.monthEnd());
        int remarkCol = cols.bridgeEnd();
        int totalCol = cols.bridgeTotalCol();

        for (int r = 0; r < labels.length; r++) {
            int row0 = blockStart + r;
            boolean accent = r >= ModelProdSalesLayout.ITEM_MODULE_INPUT
                    || ModelProdSalesLayout.isSuiteDiffItem(r);
            boolean diff = ModelProdSalesLayout.isSuiteDiffItem(r);
            Row row = group.getRow(row0);
            if (row == null) {
                row = group.createRow(row0);
            }

            if (diff) {
                int minuend = blockStart + ModelProdSalesLayout.suiteDiffMinuend(r);
                int subtrahend = blockStart + ModelProdSalesLayout.suiteDiffSubtrahend(r);
                for (int yearIdx = 0; yearIdx < years.size(); yearIdx++) {
                    for (int month = 1; month <= ModelProdSalesLayout.MONTHS_PER_YEAR; month++) {
                        int monthCol = cols.monthCol(yearIdx, month);
                        writeDiffCell(row, monthCol, minuend, subtrahend, styles, accent);
                    }
                }
                writeDiffCell(row, totalCol, minuend, subtrahend, styles, accent);
                Cell remark = row.getCell(remarkCol);
                if (remark == null) {
                    remark = row.createCell(remarkCol);
                }
                remark.setBlank();
                remark.setCellStyle(styles.blockPlain());
                continue;
            }

            for (int yearIdx = 0; yearIdx < years.size(); yearIdx++) {
                for (int month = 1; month <= ModelProdSalesLayout.MONTHS_PER_YEAR; month++) {
                    int monthCol = cols.monthCol(yearIdx, month);
                    Cell cell = row.getCell(monthCol);
                    if (cell == null) {
                        cell = row.createCell(monthCol);
                    }
                    cell.setCellStyle(styles.periodNumeric(accent));
                    String[] refs = plantCellRefs(plants, suiteIndex, r, monthCol);
                    if (refs.length == 0) {
                        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, "0");
                    } else {
                        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                                cell, ModelProdSalesExcelFormula.sumRefsCoerced(refs));
                    }
                }
            }
            Cell total = row.getCell(totalCol);
            if (total == null) {
                total = row.createCell(totalCol);
            }
            total.setCellStyle(styles.blockNumeric(accent));
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                    total, ModelProdSalesExcelFormula.sumMonthRangeCoerced(firstMonth, lastMonth, row0 + 1));
            Cell remark = row.getCell(remarkCol);
            if (remark == null) {
                remark = row.createCell(remarkCol);
            }
            remark.setCellStyle(styles.blockPlain());
        }
    }

    private static void writeDiffCell(Row row, int col, int minuendRow0, int subtrahendRow0,
                                      ModelProdSalesStyles styles, boolean accent) {
        Cell cell = row.getCell(col);
        if (cell == null) {
            cell = row.createCell(col);
        }
        cell.setCellStyle(styles.periodNumeric(accent));
        String a = ModelProdSalesExcelUtils.cellRef(col, minuendRow0 + 1);
        String b = ModelProdSalesExcelUtils.cellRef(col, subtrahendRow0 + 1);
        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                cell, ModelProdSalesExcelFormula.subtractRefsCoerced(a, b));
    }

    private static String[] plantCellRefs(List<PlantSuiteIndex> plants, int suiteIndex,
                                          int itemIndex, int col) {
        List<String> refs = new ArrayList<String>();
        String colLetter = ModelProdSalesExcelUtils.colLetterFromIndex(col);
        for (PlantSuiteIndex plant : plants) {
            if (suiteIndex < 0 || suiteIndex >= plant.suiteStarts.size()) {
                continue;
            }
            int plantRow0 = plant.suiteStarts.get(suiteIndex).intValue() + itemIndex;
            refs.add(quoteSheet(plant.sheetName) + "!" + colLetter + (plantRow0 + 1));
        }
        return refs.toArray(new String[0]);
    }

    private static List<PlantSuiteIndex> indexPlantSuites(XSSFWorkbook wb) {
        List<PlantSuiteIndex> out = new ArrayList<PlantSuiteIndex>();
        if (wb == null) {
            return out;
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null || !ModelProdSalesSummaryModuleRollupSupport.countsAsPlantResultSheet(sheet)) {
                continue;
            }
            PlantSuiteIndex idx = new PlantSuiteIndex();
            idx.sheetName = sheet.getSheetName();
            for (ModelProdSalesSummaryModuleRollupSupport.SuiteBlock block
                    : ModelProdSalesSummaryModuleRollupSupport.listSuiteBlocks(sheet)) {
                idx.suiteStarts.add(Integer.valueOf(block.row0));
            }
            if (!idx.suiteStarts.isEmpty()) {
                out.add(idx);
            }
        }
        return out;
    }

    private static List<int[]> listProjectSuites(Sheet project, int header0) {
        List<int[]> out = new ArrayList<int[]>();
        if (project == null || header0 < 0) {
            return out;
        }
        int bizCol = findHeaderCol(project, header0, "业务分类");
        if (bizCol < 0) {
            bizCol = findHeaderCol(project, header0, "类别");
        }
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
            int end = Math.min(last, r + len - 1);
            out.add(new int[]{r, end});
            r = end + 1;
        }
        return out;
    }

    private static void hideWeekColumns(Sheet group, ModelProdSalesColumnMap cols) {
        if (group == null || cols == null) {
            return;
        }
        for (int c = cols.weekStart(); c <= cols.weekEnd(); c++) {
            group.setColumnHidden(c, true);
            group.setColumnWidth(c, 0);
        }
    }

    private static void removeGroupSheet(XSSFWorkbook wb) {
        for (int i = wb.getNumberOfSheets() - 1; i >= 0; i--) {
            if (ModelProdSalesConstants.isGroupSummarySheetName(wb.getSheetName(i))) {
                wb.removeSheetAt(i);
            }
        }
    }

    private static boolean isProjectInfoHeader(String header) {
        if (header == null || header.trim().isEmpty()) {
            return false;
        }
        String h = header.trim();
        if (ModelProdSalesLayout.isCategoryHeader(h) || "业务分类".equals(h) || "倍数".equals(h)) {
            return false;
        }
        return true;
    }

    private static int categoryCol(String[] headers) {
        if (headers == null) {
            return ModelProdSalesLayout.colItem();
        }
        for (int i = 0; i < headers.length; i++) {
            if (ModelProdSalesLayout.isCategoryHeader(headers[i])
                    || ModelProdSalesHeaderNames.same(headers[i], "业务分类")) {
                return i;
            }
        }
        return Math.max(0, headers.length - 1);
    }

    private static int findHeaderRow(Sheet sheet, String name) {
        if (sheet == null || name == null) {
            return -1;
        }
        int last = Math.min(sheet.getLastRowNum(), 80);
        for (int r = 0; r <= last; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            short n = row.getLastCellNum();
            for (int c = 0; c < n; c++) {
                String v = ModelProdSalesCellReader.read(sheet, r, c);
                if (ModelProdSalesHeaderNames.same(name, v)
                        || ModelProdSalesHeaderNames.same("类别", v) && "业务分类".equals(name)) {
                    return r;
                }
            }
        }
        return -1;
    }

    private static int findHeaderCol(Sheet sheet, int header0, String name) {
        if (sheet == null || header0 < 0 || name == null) {
            return -1;
        }
        Row row = sheet.getRow(header0);
        if (row == null) {
            return -1;
        }
        short n = row.getLastCellNum();
        for (int c = 0; c < n; c++) {
            String v = ModelProdSalesCellReader.read(sheet, header0, c);
            if (ModelProdSalesHeaderNames.same(name, v)) {
                return c;
            }
        }
        return -1;
    }

    private static String quoteSheet(String name) {
        if (name == null || name.isEmpty()) {
            return "''";
        }
        return "'" + name.replace("'", "''") + "'";
    }

    private static final class PlantSuiteIndex {
        private String sheetName;
        private final List<Integer> suiteStarts = new ArrayList<Integer>();
    }
}
