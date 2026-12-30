package com.poi.modelprodsales.rollup;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesMacroSupport;
import com.poi.modelprodsales.ModelProdSalesPercentSupport;
import com.poi.modelprodsales.ModelProdSalesPoiBootstrap;
import com.poi.modelprodsales.ModelProdSalesProdSalesDataSupport;
import com.poi.modelprodsales.integrate.ModelProdSalesColumnMap;
import com.poi.modelprodsales.integrate.ModelProdSalesFinalWorkbookTrimSupport;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import com.poi.modelprodsales.integrate.ModelProdSalesProjectSheetViewSupport;
import com.poi.modelprodsales.integrate.ModelProdSalesSheetBalanceSupport;
import com.poi.modelprodsales.integrate.ModelProdSalesSheetBuilder;
import com.poi.modelprodsales.integrate.ModelProdSalesSheetTabColors;
import com.poi.modelprodsales.integrate.ModelProdSalesSheetTopTotalSupport;
import com.poi.modelprodsales.integrate.ModelProdSalesStyles;
import com.poi.modelprodsales.integrate.ModelProdSalesSummaryModuleRollupSupport;
import com.poi.modelprodsales.integrate.ModelProdSalesUserSuiteSheetSupport;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.poi.modelprodsales.integrate.ModelProdSalesExcelFormula;
import com.poi.modelprodsales.integrate.ModelProdSalesProjectInfoLinkSupport;

/**
 * 已生成产销表的纵向叠加器；只搬运既有套与公式，不重新执行 IntegrateEngine。
 * 叠完后把项目汇总的良率显示收成整数百分比，底层小数保持原值。
 * <p>唯一键 = 全部主数据列，仅作身份标识；叠表时同键也各叠各的，不合并。
 * <p>{@code keepFormulas=true}：保留公式并按行偏移重写；{@code false}：公式格落成数值/文本。
 */
public final class ModelProdSalesRollupEngine {
    private ModelProdSalesRollupEngine() {
    }

    public static final class NamedBytes {
        private final String fileLabel;
        private final byte[] bytes;

        public NamedBytes(String fileLabel, byte[] bytes) {
            this.fileLabel = fileLabel == null || fileLabel.trim().isEmpty() ? "未命名文件" : fileLabel;
            this.bytes = bytes;
        }

        public String getFileLabel() {
            return fileLabel;
        }

        public byte[] getBytes() {
            return bytes;
        }
    }

    /**
     * @param keepFormulas true=汇总（带公式）：保留并按行偏移重写公式；
     *                     false=汇总（纯数据）：全部落成数值/文本，不写活公式
     */
    public static ModelProdSalesRollupResult rollup(
            List<NamedBytes> sources, YearMonth period, byte[] publicMergedWorkbookOrNull) throws Exception {
        return rollup(sources, period, publicMergedWorkbookOrNull, true);
    }

    public static ModelProdSalesRollupResult rollup(
            List<NamedBytes> sources, YearMonth period, byte[] publicMergedWorkbookOrNull,
            boolean keepFormulas) throws Exception {
        List<OpenSource> opened = openSources(sources);
        try {
            List<org.apache.poi.ss.usermodel.Workbook> books = new ArrayList<org.apache.poi.ss.usermodel.Workbook>();
            for (OpenSource source : opened) {
                if (source != null && source.workbook != null) {
                    books.add(source.workbook);
                }
            }
            // 周/月表头不齐不拦；先收成同一套标准列再叠。
            com.poi.modelprodsales.integrate.ModelProdSalesPeriodHeaderStandardizeSupport.alignSources(books);
            try (XSSFWorkbook output = new XSSFWorkbook();
                 ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                List<String> names = targetSheetNames(opened);
                List<String> warnings = new ArrayList<String>();
                Map<Integer, Map<String, Map<Integer, Integer>>> rowMaps = allocateRows(output, opened, names);
                copySources(output, opened, names, rowMaps, warnings, keepFormulas);
                copyPublicSheets(output, publicMergedWorkbookOrNull);
                keepUnstackedSheets(output, opened, keepFormulas);
                // 不叠来源「集团汇总」，也不按宏②补建。生成产销同样不建这张表。
                dropGroupSummarySheet(output);
                dropLegacySummaryAndPcsDetail(output);
                orderSheets(output);
                // 表头按本次汇总月份，不用当天日期，避免列对错
                java.time.YearMonth savedAnchor = ModelProdSalesLayout.periodAnchor();
                ModelProdSalesLayout.setPeriodAnchor(period);
                try {
                    applyStandardHeaderAndViews(output, period);
                    // 列大纲之后再冻表头，否则 1–39 会被展开
                    ModelProdSalesRollupPlantFinishSupport.applyFreeze(output, period);
                } finally {
                    if (savedAnchor != null) {
                        ModelProdSalesLayout.setPeriodAnchor(savedAnchor);
                    } else {
                        ModelProdSalesLayout.clearPeriodAnchor();
                    }
                }
                ModelProdSalesFinalWorkbookTrimSupport.hideSummarySheet(output);
                ModelProdSalesSheetTabColors.applyProjectAndSummary(output);
                ModelProdSalesProjectSheetViewSupport.applyHideAndFreeze(output);
                ModelProdSalesPercentSupport.applyYieldIntegerDisplay(output);
                ModelProdSalesProjectInfoLinkSupport.applyWorkbook(output, period);
                ModelProdSalesProjectInfoLinkSupport.refreshProjectYieldAndThirdGroup(output, period);
                // 最终汇总不写「对账」行 / 底部返修；来源若已有（含黄底）则清掉
                ModelProdSalesSheetBalanceSupport.stripReconcileAndRepair(output);
                // 不再标「公式丢失」黄底（2026-12-04）
                // 汇总结果不再嵌排序/生成汇总宏，按普通 xlsx 包写出。
                output.write(bytes);
                byte[] packed = ModelProdSalesMacroSupport.stripProject(bytes.toByteArray());
                List<String> sheetNames = sheetNames(output);
                List<String> countNames = new ArrayList<String>(names);
                if (output.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME) != null
                        && !countNames.contains(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME)) {
                    countNames.add(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
                }
                return new ModelProdSalesRollupResult(packed, warnings,
                        sheetNames, countSets(output, countNames));
            }
        } finally {
            for (OpenSource source : opened) {
                source.workbook.close();
            }
        }
    }

    private static List<OpenSource> openSources(List<NamedBytes> sources) throws Exception {
        List<OpenSource> opened = new ArrayList<OpenSource>();
        if (sources == null) {
            return opened;
        }
        for (int i = 0; i < sources.size(); i++) {
            NamedBytes source = sources.get(i);
            if (source == null || source.getBytes() == null || source.getBytes().length == 0) {
                continue;
            }
            opened.add(new OpenSource(i, source.getFileLabel(),
                    ModelProdSalesPoiBootstrap.openWorkbook(source.getBytes(), source.getFileLabel())));
        }
        return opened;
    }

    private static List<ModelProdSalesRollupHeaderIssues> validateSourcesAligned(List<OpenSource> sources) {
        if (sources == null || sources.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> labels = new ArrayList<String>();
        List<Workbook> books = new ArrayList<Workbook>();
        for (OpenSource source : sources) {
            if (source == null || source.workbook == null) {
                continue;
            }
            labels.add(source.fileLabel);
            books.add(source.workbook);
        }
        return ModelProdSalesRollupHeaderValidator.validateSourcesAligned(labels, books);
    }

    private static List<String> targetSheetNames(List<OpenSource> sources) {
        Set<String> plants = new LinkedHashSet<String>();
        boolean project = false;
        for (OpenSource source : sources) {
            for (int i = 0; i < source.workbook.getNumberOfSheets(); i++) {
                Sheet sheet = source.workbook.getSheetAt(i);
                String name = sheet.getSheetName();
                project |= ModelProdSalesConstants.isProjectSummarySheetName(name);
                if (ModelProdSalesSummaryModuleRollupSupport.countsAsPlantResultSheet(sheet)) {
                    plants.add(name);
                }
            }
        }
        List<String> result = new ArrayList<String>();
        if (project) {
            result.add(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
        }
        boolean summary = false;
        for (OpenSource source : sources) {
            if (ModelProdSalesConstants.findSummarySheetName(source.workbook) != null) {
                summary = true;
                break;
            }
        }
        if (summary) {
            result.add(ModelProdSalesConstants.SUMMARY_SHEET_NAME);
        }
        // 「集团汇总」不叠进来，也不补建
        List<String> sortedPlants = new ArrayList<String>(plants);
        Collections.sort(sortedPlants);
        result.addAll(sortedPlants);
        return result;
    }

    /** 去掉来源或透传进来的「集团汇总」页。 */
    private static void dropGroupSummarySheet(XSSFWorkbook output) {
        if (output == null) {
            return;
        }
        for (int i = output.getNumberOfSheets() - 1; i >= 0; i--) {
            if (ModelProdSalesConstants.isGroupSummarySheetName(output.getSheetName(i))) {
                output.removeSheetAt(i);
            }
        }
    }

    /** 终表去掉 PCS_DP_DETAIL。「汇总」留下，后面再隐藏。 */
    private static void dropLegacySummaryAndPcsDetail(XSSFWorkbook output) {
        if (output == null) {
            return;
        }
        for (int i = output.getNumberOfSheets() - 1; i >= 0; i--) {
            String name = output.getSheetName(i);
            if (ModelProdSalesConstants.sheetNameMatchesSlot(
                    name, ModelProdSalesConstants.SHEET_PCS_DP_DETAIL)) {
                output.removeSheetAt(i);
            }
        }
        ModelProdSalesFinalWorkbookTrimSupport.dropEmpty5001(output);
    }

    /** 先为全部来源分配行，保证公式可引用同一来源中任意结果 Sheet。 */
    private static Map<Integer, Map<String, Map<Integer, Integer>>> allocateRows(
            XSSFWorkbook output, List<OpenSource> sources, List<String> names) {
        Map<Integer, Map<String, Map<Integer, Integer>>> all = new HashMap<Integer, Map<String, Map<Integer, Integer>>>();
        for (String name : names) {
            Sheet first = firstSheet(sources, name);
            Sheet target = output.createSheet(name);
            copySheetSettings(first, target);
            copyRows(first, target, 0, dataStart(name) - 2, 0,
                    Collections.<String, Map<Integer, Integer>>emptyMap(), name, new HashMap<CellStyle, CellStyle>());
            copyMergedRegions(first, target, 0, dataStart(name) - 2, 0, false);
            int next = dataStart(name) - 1;
            for (OpenSource source : sources) {
                Sheet from = resolveSourceSheet(source.workbook, name);
                if (from == null) {
                    continue;
                }
                int last = lastNonEmptyDataRow0(from, name);
                if (last < dataStart(name) - 1) {
                    continue;
                }
                Map<String, Map<Integer, Integer>> sourceMaps = all.get(source.sourceIndex);
                if (sourceMaps == null) {
                    sourceMaps = new HashMap<String, Map<Integer, Integer>>();
                    all.put(source.sourceIndex, sourceMaps);
                }
                Map<Integer, Integer> map = new HashMap<Integer, Integer>();
                sourceMaps.put(name, map);
                for (int oldRow0 = dataStart(name) - 1; oldRow0 <= last; oldRow0++) {
                    map.put(oldRow0 + 1, next + 1);
                    next++;
                }
            }
        }
        return all;
    }

    private static void copySources(XSSFWorkbook output, List<OpenSource> sources, List<String> names,
                                    Map<Integer, Map<String, Map<Integer, Integer>>> rowMaps,
                                    List<String> warnings, boolean keepFormulas) {
        Map<Workbook, Map<CellStyle, CellStyle>> styleMaps = new HashMap<Workbook, Map<CellStyle, CellStyle>>();
        Map<Workbook, org.apache.poi.ss.usermodel.FormulaEvaluator> evaluators =
                keepFormulas ? null : new java.util.IdentityHashMap<Workbook, org.apache.poi.ss.usermodel.FormulaEvaluator>();
        for (String name : names) {
            Sheet target = output.getSheet(name);
            for (OpenSource source : sources) {
                Sheet from = resolveSourceSheet(source.workbook, name);
                Map<String, Map<Integer, Integer>> sourceMaps = rowMaps.get(source.sourceIndex);
                if (from == null || sourceMaps == null || sourceMaps.get(name) == null) {
                    continue;
                }
                Map<Integer, Integer> rows = sourceMaps.get(name);
                int last = lastNonEmptyDataRow0(from, name);
                if (last < dataStart(name) - 1) {
                    continue;
                }
                int delta = rows.get(dataStart(name)) - dataStart(name);
                Map<CellStyle, CellStyle> styles = styleMaps.get(source.workbook);
                if (styles == null) {
                    styles = new HashMap<CellStyle, CellStyle>();
                    styleMaps.put(source.workbook, styles);
                }
                org.apache.poi.ss.usermodel.FormulaEvaluator evaluator = null;
                if (evaluators != null) {
                    evaluator = evaluators.get(source.workbook);
                    if (evaluator == null) {
                        evaluator = source.workbook.getCreationHelper().createFormulaEvaluator();
                        evaluators.put(source.workbook, evaluator);
                    }
                }
                copyRows(from, target, dataStart(name) - 1, last, delta, sourceMaps, name,
                        styles, source.fileLabel, warnings, keepFormulas, evaluator);
                copyMergedDataRegions(from, target, dataStart(name) - 1, rows, sourceMaps, name, delta);
            }
        }
    }

    /**
     * 数据区最后一行（0-based）：忽略末尾空行，避免 Excel 虚高 lastRowNum 把后续来源的套挤歪。
     */
    private static int lastNonEmptyDataRow0(Sheet sheet, String name) {
        int start = dataStart(name) - 1;
        int last = sheet.getLastRowNum();
        for (int r = last; r >= start; r--) {
            if (!isEmptyRow(sheet.getRow(r))) {
                return r;
            }
        }
        return start - 1;
    }

    private static boolean isEmptyRow(Row row) {
        if (row == null) {
            return true;
        }
        short last = row.getLastCellNum();
        if (last < 0) {
            return true;
        }
        for (int c = 0; c < last; c++) {
            Cell cell = row.getCell(c);
            if (cell == null) {
                continue;
            }
            CellType type = cell.getCellType();
            if (type == CellType.BLANK) {
                continue;
            }
            if (type == CellType.STRING) {
                String v = cell.getStringCellValue();
                if (v != null && !v.trim().isEmpty()) {
                    return false;
                }
                continue;
            }
            return false;
        }
        return true;
    }

    private static void copyRows(Sheet from, Sheet target, int firstRow0, int lastRow0, int rowDelta,
                                 Map<String, Map<Integer, Integer>> sourceMaps, String currentSheet,
                                 Map<CellStyle, CellStyle> styleMap) {
        copyRows(from, target, firstRow0, lastRow0, rowDelta, sourceMaps, currentSheet, styleMap,
                null, null, true, null);
    }

    private static void copyRows(Sheet from, Sheet target, int firstRow0, int lastRow0, int rowDelta,
                                 Map<String, Map<Integer, Integer>> sourceMaps, String currentSheet,
                                 Map<CellStyle, CellStyle> styleMap, String fileLabel, List<String> warnings,
                                 boolean keepFormulas,
                                 org.apache.poi.ss.usermodel.FormulaEvaluator evaluator) {
        for (int oldRow0 = Math.max(0, firstRow0); oldRow0 <= lastRow0; oldRow0++) {
            Row oldRow = from.getRow(oldRow0);
            int targetRow0 = oldRow0 + rowDelta;
            if (sourceMaps != null && sourceMaps.get(currentSheet) != null
                    && sourceMaps.get(currentSheet).get(oldRow0 + 1) != null) {
                targetRow0 = sourceMaps.get(currentSheet).get(oldRow0 + 1) - 1;
            }
            Row newRow = target.getRow(targetRow0);
            if (newRow == null) {
                newRow = target.createRow(targetRow0);
            }
            if (oldRow == null) {
                continue;
            }
            newRow.setHeight(oldRow.getHeight());
            if (oldRow.getRowStyle() != null) {
                newRow.setRowStyle(cloneStyle(oldRow.getRowStyle(), target.getWorkbook(), styleMap));
            }
            for (int col = 0; col < oldRow.getLastCellNum(); col++) {
                Cell oldCell = oldRow.getCell(col);
                if (oldCell == null) {
                    continue;
                }
                Cell newCell = newRow.createCell(col);
                copyCell(oldCell, newCell, currentSheet, rowDelta, sourceMaps, fileLabel, warnings,
                        targetRow0 + 1, keepFormulas, evaluator);
                if (oldCell.getCellStyle() != null) {
                    newCell.setCellStyle(cloneStyle(oldCell.getCellStyle(), target.getWorkbook(), styleMap));
                }
            }
        }
    }

    private static void copyCell(Cell from, Cell to, String currentSheet, int rowDelta,
                                 Map<String, Map<Integer, Integer>> sourceMaps,
                                 String fileLabel, List<String> warnings, int targetRow1,
                                 boolean keepFormulas,
                                 org.apache.poi.ss.usermodel.FormulaEvaluator evaluator) {
        CellType type = from.getCellType();
        switch (type) {
            case STRING:
                to.setCellValue(from.getRichStringCellValue());
                break;
            case NUMERIC:
                to.setCellValue(from.getNumericCellValue());
                break;
            case BOOLEAN:
                to.setCellValue(from.getBooleanCellValue());
                break;
            case FORMULA:
                // 纯数据模式：月格 / Total 仍保留 SUM 公式（=SUM(四周) / =SUM(各月)），其它格落成数值
                if (keepFormulas || isMonthOrTotalHeaderCol(from.getSheet(), from.getColumnIndex())) {
                    writeFormulaPreferringRewrite(from, to, currentSheet, rowDelta, sourceMaps,
                            fileLabel, warnings, targetRow1);
                } else {
                    writeFormulaAsValue(from, to, fileLabel, warnings, currentSheet, targetRow1, evaluator);
                }
                break;
            case ERROR:
                to.setCellErrorValue(from.getErrorCellValue());
                break;
            default:
                to.setBlank();
                break;
        }
    }

    /** 带公式模式：按行偏移重写后仍写公式，不因映射不全而抹成缓存值。 */
    private static void writeFormulaPreferringRewrite(Cell from, Cell to, String currentSheet, int rowDelta,
                                                      Map<String, Map<Integer, Integer>> sourceMaps,
                                                      String fileLabel, List<String> warnings, int targetRow1) {
        String original = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(from);
        ModelProdSalesRollupFormulaRewriter.RewriteResult rewritten =
                ModelProdSalesRollupFormulaRewriter.rewrite(original, currentSheet, rowDelta, sourceMaps);
        try {
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(to, rewritten.getFormula());
        } catch (Exception ex) {
            if (tryWriteCachedValue(from, to)) {
                if (warnings != null) {
                    warnings.add((fileLabel == null ? "来源" : fileLabel) + " / " + currentSheet
                            + " 第" + targetRow1 + "行：公式写入失败，已改为缓存值。原式：" + original);
                }
                return;
            }
            to.setBlank();
            if (warnings != null) {
                warnings.add((fileLabel == null ? "来源" : fileLabel) + " / " + currentSheet
                        + " 第" + targetRow1 + "行：公式写入失败且无缓存值。原式：" + original);
            }
            return;
        }
        if (rewritten.isIncomplete() && warnings != null) {
            warnings.add((fileLabel == null ? "来源" : fileLabel) + " / " + currentSheet
                    + " 第" + targetRow1 + "行：部分行引用未能完整映射，已按最佳努力重写："
                    + rewritten.getFormula());
        }
    }

    /** 纯数据模式：公式格只落缓存/求值结果，不写活公式。evaluator 按源簿复用。 */
    private static void writeFormulaAsValue(Cell from, Cell to, String fileLabel, List<String> warnings,
                                            String currentSheet, int targetRow1,
                                            org.apache.poi.ss.usermodel.FormulaEvaluator evaluator) {
        if (tryWriteCachedValue(from, to)) {
            return;
        }
        try {
            org.apache.poi.ss.usermodel.FormulaEvaluator ev = evaluator;
            if (ev == null) {
                ev = from.getSheet().getWorkbook().getCreationHelper().createFormulaEvaluator();
            }
            org.apache.poi.ss.usermodel.CellValue cv = ev.evaluate(from);
            if (cv == null) {
                to.setBlank();
                return;
            }
            switch (cv.getCellType()) {
                case NUMERIC:
                    to.setCellValue(cv.getNumberValue());
                    return;
                case STRING:
                    to.setCellValue(cv.getStringValue());
                    return;
                case BOOLEAN:
                    to.setCellValue(cv.getBooleanValue());
                    return;
                default:
                    to.setBlank();
            }
        } catch (Exception ex) {
            to.setBlank();
            if (warnings != null) {
                warnings.add((fileLabel == null ? "来源" : fileLabel) + " / " + currentSheet
                        + " 第" + targetRow1 + "行：纯数据模式无法取公式值，已留空。原式："
                        + ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(from));
            }
        }
    }

    private static boolean tryWriteCachedValue(Cell from, Cell to) {
        try {
            switch (from.getCachedFormulaResultType()) {
                case NUMERIC:
                    to.setCellValue(from.getNumericCellValue());
                    return true;
                case STRING:
                    to.setCellValue(from.getRichStringCellValue());
                    return true;
                case BOOLEAN:
                    to.setCellValue(from.getBooleanCellValue());
                    return true;
                default:
                    return false;
            }
        } catch (Exception ignored) {
            return false;
        }
    }

    /** 表头为 YYYY-MM / Jan-26 / Total 的列：纯数据模式也保留公式。 */
    private static boolean isMonthOrTotalHeaderCol(Sheet sheet, int col0) {
        if (sheet == null || col0 < 0) {
            return false;
        }
        int header0 = ModelProdSalesLayout.rowHeader() - 1;
        Row header = sheet.getRow(header0);
        if (header == null) {
            header0 = ModelProdSalesLayout.groupSummaryHeaderRow0();
            header = sheet.getRow(header0);
        }
        if (header == null) {
            return false;
        }
        Cell h = header.getCell(col0);
        if (h == null || h.getCellType() != CellType.STRING) {
            return false;
        }
        String text = h.getStringCellValue();
        if (text == null) {
            return false;
        }
        text = text.trim();
        return "Total".equalsIgnoreCase(text)
                || text.matches("\\d{4}-\\d{2}")
                || text.matches("[A-Za-z]{3}-\\d{2}");
    }

    private static CellStyle cloneStyle(CellStyle from, Workbook output, Map<CellStyle, CellStyle> styles) {
        CellStyle result = styles.get(from);
        if (result == null) {
            result = output.createCellStyle();
            result.cloneStyleFrom(from);
            styles.put(from, result);
        }
        return result;
    }

    private static void copyMergedDataRegions(Sheet from, Sheet target, int dataStart0,
                                              Map<Integer, Integer> rowMap,
                                              Map<String, Map<Integer, Integer>> sourceMaps,
                                              String name, int delta) {
        for (int i = 0; i < from.getNumMergedRegions(); i++) {
            CellRangeAddress region = from.getMergedRegion(i);
            if (region.getFirstRow() < dataStart0 || region.getLastRow() < dataStart0) {
                continue;
            }
            Integer start = rowMap.get(region.getFirstRow() + 1);
            Integer end = rowMap.get(region.getLastRow() + 1);
            if (start != null && end != null) {
                target.addMergedRegion(new CellRangeAddress(start - 1, end - 1,
                        region.getFirstColumn(), region.getLastColumn()));
            }
        }
    }

    private static void copyMergedRegions(Sheet from, Sheet target, int firstRow0, int lastRow0, int delta,
                                          boolean keepMerges) {
        for (int i = 0; i < from.getNumMergedRegions(); i++) {
            CellRangeAddress region = from.getMergedRegion(i);
            if (region.getFirstRow() >= firstRow0 && region.getLastRow() <= lastRow0) {
                int r1 = region.getFirstRow() + delta;
                int r2 = region.getLastRow() + delta;
                target.addMergedRegion(new CellRangeAddress(r1, r2,
                        region.getFirstColumn(), region.getLastColumn()));
            }
        }
    }

    private static void copySheetSettings(Sheet from, Sheet target) {
        target.setDefaultColumnWidth(from.getDefaultColumnWidth());
        target.setDefaultRowHeight(from.getDefaultRowHeight());
        target.setDefaultRowHeightInPoints(from.getDefaultRowHeightInPoints());
        target.setDisplayGridlines(from.isDisplayGridlines());
        target.createFreezePane(from.getPaneInformation() != null && from.getPaneInformation().isFreezePane()
                ? from.getPaneInformation().getVerticalSplitPosition() : 0,
                from.getPaneInformation() != null && from.getPaneInformation().isFreezePane()
                        ? from.getPaneInformation().getHorizontalSplitPosition() : 0);
        Row header = from.getRow(dataStart(from.getSheetName()) - 2);
        int maxCol = header == null ? 0 : header.getLastCellNum();
        for (int c = 0; c < maxCol; c++) {
            target.setColumnWidth(c, from.getColumnWidth(c));
            target.setColumnHidden(c, from.isColumnHidden(c));
        }
    }

    /**
     * 名字对不上当前厂别配置、也不是厂别结果表的页签：不叠套，只从第一份来源原样留下。
     */
    private static void keepUnstackedSheets(XSSFWorkbook output, List<OpenSource> sources, boolean keepFormulas) {
        if (output == null || sources == null) {
            return;
        }
        Map<Workbook, Map<CellStyle, CellStyle>> styleMaps = new HashMap<Workbook, Map<CellStyle, CellStyle>>();
        Map<Workbook, org.apache.poi.ss.usermodel.FormulaEvaluator> evaluators = keepFormulas
                ? null
                : new java.util.IdentityHashMap<Workbook, org.apache.poi.ss.usermodel.FormulaEvaluator>();
        for (OpenSource source : sources) {
            if (source == null || source.workbook == null) {
                continue;
            }
            for (int i = 0; i < source.workbook.getNumberOfSheets(); i++) {
                Sheet from = source.workbook.getSheetAt(i);
                if (from == null) {
                    continue;
                }
                String name = from.getSheetName();
                if (name == null || output.getSheet(name) != null) {
                    continue;
                }
                if (ModelProdSalesConstants.isSummarySheetName(name)
                        || ModelProdSalesConstants.isGroupSummarySheetName(name)
                        || ModelProdSalesUserSuiteSheetSupport.KEY_SHEET.equals(name)
                        || ModelProdSalesConstants.SHEET_SORT_MAP.equals(name)
                        || ModelProdSalesConstants.sheetNameMatchesSlot(
                        name, ModelProdSalesConstants.SHEET_PCS_DP_DETAIL)) {
                    // 最终汇总不透传「集团汇总」；「_套键」「排序映射」是对套内部表，叠后行号失效，直接丢弃
                    continue;
                }
                Sheet target = output.createSheet(name);
                copySheetSettings(from, target);
                int last = Math.max(0, from.getLastRowNum());
                Map<CellStyle, CellStyle> styles = styleMaps.get(source.workbook);
                if (styles == null) {
                    styles = new HashMap<CellStyle, CellStyle>();
                    styleMaps.put(source.workbook, styles);
                }
                // 5001 等公共透传：合并终表原样拷贝，不落成值、不改公式
                boolean keepSheetFormulas = keepFormulas
                        || ModelProdSalesConstants.isPublicTailSheet(name)
                        || ModelProdSalesConstants.isPublicSheetSlot(name);
                org.apache.poi.ss.usermodel.FormulaEvaluator evaluator = null;
                if (evaluators != null && !keepSheetFormulas) {
                    evaluator = evaluators.get(source.workbook);
                    if (evaluator == null) {
                        evaluator = source.workbook.getCreationHelper().createFormulaEvaluator();
                        evaluators.put(source.workbook, evaluator);
                    }
                }
                copyRows(from, target, 0, last, 0,
                        Collections.<String, Map<Integer, Integer>>emptyMap(), name, styles,
                        source.fileLabel, null, keepSheetFormulas, evaluator);
                copyMergedRegions(from, target, 0, last, 0, true);
            }
        }
    }

    private static void copyPublicSheets(XSSFWorkbook output, byte[] publicBytes) throws Exception {
        if (publicBytes == null || publicBytes.length == 0) {
            return;
        }
        try (Workbook publicWorkbook = ModelProdSalesPoiBootstrap.openWorkbook(publicBytes, "产销表公共文件")) {
            Map<CellStyle, CellStyle> styles = new HashMap<CellStyle, CellStyle>();
            for (int i = 0; i < publicWorkbook.getNumberOfSheets(); i++) {
                Sheet from = publicWorkbook.getSheetAt(i);
                if (output.getSheet(from.getSheetName()) != null) {
                    continue;
                }
                Sheet target = output.createSheet(from.getSheetName());
                copySheetSettings(from, target);
                copyRows(from, target, 0, from.getLastRowNum(), 0,
                        Collections.<String, Map<Integer, Integer>>emptyMap(), from.getSheetName(), styles);
                copyMergedRegions(from, target, 0, from.getLastRowNum(), 0, true);
            }
        }
    }

    private static Map<String, Integer> countSets(Workbook workbook, List<String> names) {
        Map<String, Integer> result = new LinkedHashMap<String, Integer>();
        for (String name : names) {
            Sheet sheet = resolveSourceSheet(workbook, name);
            if (sheet == null) {
                result.put(name, 0);
                continue;
            }
            int last = lastNonEmptyDataRow0(sheet, name);
            int rows = Math.max(0, last - (dataStart(name) - 1) + 1);
            int blockSize = ModelProdSalesRollupSuiteSupport.rowsPerSuite(name);
            result.put(name, blockSize <= 0 ? Integer.valueOf(0) : Integer.valueOf(rows / blockSize));
        }
        return result;
    }

    private static int dataStart(String name) {
        return ModelProdSalesRollupSuiteSupport.dataStartRow1(name);
    }

    private static Sheet firstSheet(List<OpenSource> sources, String name) {
        for (OpenSource source : sources) {
            Sheet sheet = resolveSourceSheet(source.workbook, name);
            if (sheet != null) {
                return sheet;
            }
        }
        throw new IllegalStateException("未找到待叠加 Sheet：" + name);
    }

    /** 目标名「项目」时兼容源簿「项目汇总」。 */
    private static Sheet resolveSourceSheet(Workbook workbook, String name) {
        if (workbook == null || name == null) {
            return null;
        }
        Sheet sheet = workbook.getSheet(name);
        if (sheet != null) {
            return sheet;
        }
        if (ModelProdSalesConstants.isProjectSummarySheetName(name)) {
            return ModelProdSalesConstants.findProjectSummarySheet(workbook);
        }
        if (ModelProdSalesConstants.SUMMARY_SHEET_NAME.equals(name)) {
            return ModelProdSalesConstants.findSummarySheet(workbook);
        }
        return null;
    }

    private static List<String> sheetNames(Workbook workbook) {
        List<String> names = new ArrayList<String>();
        for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
            names.add(workbook.getSheetName(i));
        }
        return names;
    }

    private static void orderSheets(Workbook workbook) {
        List<String> publicFront = new ArrayList<String>();
        List<String> publicTail = new ArrayList<String>();
        List<String> plants = new ArrayList<String>();
        for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
            String name = workbook.getSheetName(i);
            if (ModelProdSalesSummaryModuleRollupSupport.countsAsPlantResultSheet(
                    workbook.getSheet(name))) {
                plants.add(name);
            } else if (ModelProdSalesConstants.isPublicTailSheet(name)) {
                publicTail.add(name);
            } else if (!ModelProdSalesConstants.isProjectSummarySheetName(name)
                    && !ModelProdSalesConstants.isSummarySheetName(name)
                    && !ModelProdSalesConstants.isGroupSummarySheetName(name)) {
                publicFront.add(name);
            }
        }
        plants.sort(java.util.Comparator
                .comparingInt(ModelProdSalesFinalWorkbookTrimSupport::plantSheetSortKey)
                .thenComparing(n -> n == null ? "" : n));
        int position = 0;
        for (String name : publicFront) {
            workbook.setSheetOrder(name, position++);
        }
        int projectIdx = ModelProdSalesConstants.findProjectSummarySheetIndex(workbook);
        if (projectIdx >= 0) {
            workbook.setSheetOrder(workbook.getSheetName(projectIdx), position++);
        }
        if (workbook.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME) != null) {
            workbook.setSheetOrder(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME, position++);
        }
        String summaryName = ModelProdSalesConstants.findSummarySheetName(workbook);
        if (summaryName != null) {
            workbook.setSheetOrder(summaryName, position++);
        }
        for (String name : plants) {
            workbook.setSheetOrder(name, position++);
        }
        for (String name : publicTail) {
            workbook.setSheetOrder(name, position++);
        }
    }

    /**
     * 叠表后重刷上部 Total 范围，分厂和汇总的行列组合与生成产销同一套。
     * 不按所选月重写表头/周标签，避免源表年窗被盖掉、周格对不上。
     * 项目表仍按生成产销的填写模板组合，在后面的 refreshProjectYieldAndThirdGroup 里做。
     */
    private static void applyStandardHeaderAndViews(XSSFWorkbook output, YearMonth period) {
        if (output == null || period == null) {
            return;
        }
        YearMonth previous = ModelProdSalesLayout.periodAnchor();
        ModelProdSalesLayout.setPeriodAnchor(period);
        try {
            ModelProdSalesStyles sharedStyles = new ModelProdSalesStyles(output);
            for (int i = 0; i < output.getNumberOfSheets(); i++) {
                String name = output.getSheetName(i);
                Sheet sheet = output.getSheetAt(i);
                if (ModelProdSalesConstants.isSummarySheetName(name)
                        || ModelProdSalesSummaryModuleRollupSupport.countsAsPlantResultSheet(sheet)) {
                    List<Integer> years = yearsFromSheetOrPeriod(sheet, period);
                    ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(years);
                    int lastDataRow0 = Math.max(sheet.getLastRowNum(), ModelProdSalesLayout.rowDataStart() - 1);
                    // 最新生成的分厂上部是空的。只有来源已经写了上部公式时才按叠完的数据区重刷范围。
                    if (topBandHasFormula(sheet)) {
                        ModelProdSalesSheetTopTotalSupport.writeTopTotal(
                                sheet, cols, sharedStyles, lastDataRow0, name);
                    }
                    // 与生成产销相同：分厂折到本月前一周，汇总表按月版本折历史周，并带上部行组合
                    java.time.YearMonth weekFold = ModelProdSalesConstants.isSummarySheetName(name)
                            ? null : java.time.YearMonth.now();
                    ModelProdSalesSheetBuilder.applyGeneratedProdGrouping(sheet, cols, weekFold);
                }
                // 项目表 Total良率 + 第三组合：落盘前 refreshProjectYieldAndThirdGroup(目标月)
            }
        } finally {
            if (previous != null) {
                ModelProdSalesLayout.setPeriodAnchor(previous);
            } else {
                ModelProdSalesLayout.clearPeriodAnchor();
            }
        }
    }

    /** 表头以上已经有公式时，才重刷上部 Total。空着的上部保持空。 */
    private static boolean topBandHasFormula(Sheet sheet) {
        if (sheet == null) {
            return false;
        }
        int topLast0 = ModelProdSalesLayout.rowReconcile() - 2;
        for (int r = 1; r <= topLast0; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            short last = row.getLastCellNum();
            for (int c = 0; c < last; c++) {
                Cell cell = row.getCell(c);
                if (cell != null && cell.getCellType() == CellType.FORMULA) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 从分厂/汇总实际月列表头扫年份；扫不到再回退所选月窗口。 */
    private static List<Integer> yearsFromSheetOrPeriod(Sheet sheet, YearMonth period) {
        List<Integer> years = new ArrayList<Integer>();
        if (sheet != null) {
            Row header = sheet.getRow(ModelProdSalesLayout.rowHeader() - 1);
            if (header != null) {
                short last = header.getLastCellNum();
                for (int c = 0; c < last; c++) {
                    Cell hc = header.getCell(c);
                    if (hc == null || hc.getCellType() != CellType.STRING) {
                        continue;
                    }
                    String t = hc.getStringCellValue();
                    if (t == null) {
                        continue;
                    }
                    t = t.trim();
                    if (t.matches("\\d{4}-\\d{2}")) {
                        int y = Integer.parseInt(t.substring(0, 4));
                        if (!years.contains(Integer.valueOf(y))) {
                            years.add(Integer.valueOf(y));
                        }
                    }
                }
            }
        }
        if (!years.isEmpty()) {
            Collections.sort(years);
            return years;
        }
        return ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(period);
    }

    private static final class OpenSource {
        private final int sourceIndex;
        private final String fileLabel;
        private final Workbook workbook;

        private OpenSource(int sourceIndex, String fileLabel, Workbook workbook) {
            this.sourceIndex = sourceIndex;
            this.fileLabel = fileLabel;
            this.workbook = workbook;
        }
    }
}
