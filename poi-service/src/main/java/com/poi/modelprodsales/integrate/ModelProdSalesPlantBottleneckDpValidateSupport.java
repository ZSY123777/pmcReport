package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.DefaultIndexedColorMap;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * 第三步「生成产销表」/ 第四步「上传手改」：厂别表（或无厂别时「汇总」）写出并求值后，
 * 同套同列若「瓶颈投产-物料 &gt; 投产计划-DP」，相关格标红底，并返回提醒文案（不中断）。
 * 瓶颈投产-物料为空或 0 仍参与对比（空按 0）；投产计划-DP 为空亦按 0。
 * 仅周列（表头如 26/9/8）；月列、Total、备注不比。
 * <p>按<strong>已选月版本</strong>限制：只比对该月及之后的周（如 10 月版本不比对 9 月及更早周）。</p>
 * <p>POI 不能求值 Excel 365 {@code LET}：此类公式格<strong>跳过</strong>比对，避免把未求值缓存 0
 * 当成真实 DP=0 而误标红（打开 Excel 后公式仍会正确计算）。</p>
 */
public final class ModelProdSalesPlantBottleneckDpValidateSupport {

    /** 与 ROUND 及浮点误差对齐的容差。 */
    private static final double TOLERANCE = 0.51;

    /** Excel 常见「错误」浅红底 */
    private static final byte[] RED_FILL = {(byte) 255, (byte) 199, (byte) 206};

    private ModelProdSalesPlantBottleneckDpValidateSupport() {
    }

    /**
     * 使用 {@link ModelProdSalesLayout#periodAnchor()} 作为月版本（无锚点则比对全部周列）。
     */
    public static List<String> validateAfterEvaluate(Workbook wb, ModelProdSalesIntegrateLog log) {
        return validateAfterEvaluate(wb, log, ModelProdSalesLayout.periodAnchor());
    }

    /**
     * @param periodYm 已选月版本；该月之前的周列跳过；null 则比对全部周列
     */
    public static List<String> validateAfterEvaluate(Workbook wb, ModelProdSalesIntegrateLog log,
                                                     YearMonth periodYm) {
        if (wb == null) {
            return Collections.emptyList();
        }
        FormulaEvaluator evaluator = wb.getCreationHelper().createFormulaEvaluator();
        ModelProdSalesFormulaValueFlattener.evaluateRelevantSheets(wb, evaluator, log);

        List<Sheet> targets = new ArrayList<Sheet>();
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (ModelProdSalesSummaryModuleRollupSupport.countsAsPlantResultSheet(sheet)) {
                targets.add(sheet);
            }
        }
        if (targets.isEmpty()) {
            Sheet summary = ModelProdSalesConstants.findSummarySheet(wb);
            if (summary != null) {
                targets.add(summary);
            }
        }
        if (targets.isEmpty()) {
            return Collections.emptyList();
        }

        List<String> warnings = new ArrayList<String>();
        Map<CellStyle, CellStyle> redStyleCache = new IdentityHashMap<CellStyle, CellStyle>();
        for (Sheet sheet : targets) {
            collectAndMark(sheet, warnings, redStyleCache, periodYm);
        }
        if (log != null && !warnings.isEmpty()) {
            log.info("瓶颈投产-物料 > 投产计划-DP：共 " + warnings.size()
                    + " 处（仅 " + (periodYm == null ? "全部周" : periodYm + " 及之后周")
                    + "），已在 Excel 标红（不中断）");
            log.stat("bn_gt_dp_warnings", warnings.size());
        }
        return warnings;
    }

    private static void collectAndMark(Sheet sheet, List<String> warnings,
                                       Map<CellStyle, CellStyle> redStyleCache,
                                       YearMonth periodYm) {
        int catCol = ModelProdSalesHeaderCatalog.plantCategoryColIndex();
        if (catCol < 0) {
            catCol = ModelProdSalesLayout.colItem();
        }
        int projectCol = ModelProdSalesLayout.colProjectNo();
        int modelCol = ModelProdSalesLayout.colModel();
        int customerCol = ModelProdSalesLayout.colCustomer();
        int headerRow0 = ModelProdSalesLayout.rowHeader() - 1;
        int dataStart0 = ModelProdSalesLayout.rowDataStart() - 1;
        int lastRow = sheet.getLastRowNum();
        int dynStart = catCol + 1;
        Row header = sheet.getRow(headerRow0);
        int lastCol = header == null ? dynStart : Math.max(dynStart, header.getLastCellNum());

        for (int blockStart = dataStart0; blockStart <= lastRow; blockStart += ModelProdSalesLayout.ROWS_PER_BLOCK) {
            int dpRow = blockStart + ModelProdSalesLayout.ITEM_DP_PLAN;
            int bnRow = blockStart + ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL;
            if (bnRow > lastRow) {
                break;
            }
            String catDp = ModelProdSalesCellReader.read(sheet, dpRow, catCol);
            String catBn = ModelProdSalesCellReader.read(sheet, bnRow, catCol);
            if (!isItem(catDp, ModelProdSalesLayout.ITEM_LABELS[ModelProdSalesLayout.ITEM_DP_PLAN])
                    || !isItem(catBn, ModelProdSalesLayout.ITEM_LABELS[ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL])) {
                continue;
            }
            String hint = projectHint(sheet, blockStart, projectCol, modelCol, customerCol)
                    + "「" + sheet.getSheetName() + "」";
            for (int c = dynStart; c < lastCol; c++) {
                String label = ModelProdSalesCellReader.read(sheet, headerRow0, c);
                int[] week = ModelProdSalesBundleAlignedLayout.parseWeekLabel(label);
                if (week == null) {
                    continue;
                }
                // 已选月之前的周不做比对（如 10 月版本跳过 9 月及更早）
                if (periodYm != null) {
                    YearMonth weekYm = YearMonth.of(week[0], week[1]);
                    if (weekYm.isBefore(periodYm)) {
                        continue;
                    }
                }
                // LET 只认生成时写入的数值缓存。没有这份缓存就跳过，避免把 POI 的空缓存 0 当成真实值。
                if (letWithoutRememberedValue(sheet, bnRow, c) || letWithoutRememberedValue(sheet, dpRow, c)) {
                    continue;
                }
                Double bnRaw = readCompared(sheet, bnRow, c);
                Double dpRaw = readCompared(sheet, dpRow, c);
                double bn = bnRaw == null ? 0.0 : bnRaw.doubleValue();
                double dp = dpRaw == null ? 0.0 : dpRaw.doubleValue();
                if (bn > dp + TOLERANCE) {
                    markRed(sheet, bnRow, c, redStyleCache);
                    markRed(sheet, dpRow, c, redStyleCache);
                    warnings.add(hint + "列「" + label.trim()
                            + "」：瓶颈投产-物料(" + formatNum(bnRaw) + ") > 投产计划-DP("
                            + formatNum(dpRaw) + ")");
                }
            }
        }
    }

    /**
     * LET 且没有生成时写入的数值缓存。POI 不能算 {@code _xlfn.LET}，空缓存常被看成 0。
     */
    private static boolean letWithoutRememberedValue(Sheet sheet, int row0, int col) {
        if (!isUnevaluableLetFormula(sheet, row0, col)) {
            return false;
        }
        Row row = sheet.getRow(row0);
        Cell cell = row == null ? null : row.getCell(col);
        if (ModelProdSalesExcelFormula.rememberedNumeric(cell) != null) {
            return false;
        }
        return !ModelProdSalesExcelFormula.hasRememberedNumeric(cell);
    }

    /** 优先用写公式时记下的数量。SUM 求值可能把 LET 格的缓存改成 0。 */
    private static Double readCompared(Sheet sheet, int row0, int col) {
        Row row = sheet.getRow(row0);
        Cell cell = row == null ? null : row.getCell(col);
        Double remembered = ModelProdSalesExcelFormula.rememberedNumeric(cell);
        if (remembered != null) {
            return remembered;
        }
        return readNumeric(sheet, row0, col);
    }

    /**
     * 落盘后的 {@code _xlfn.LET}/中文 LET：POI FormulaEvaluator 会失败并把缓存当成 0。
     */
    static boolean isUnevaluableLetFormula(Sheet sheet, int row0, int col) {
        Row row = sheet == null ? null : sheet.getRow(row0);
        return isUnevaluableLetFormula(row == null ? null : row.getCell(col));
    }

    static boolean isUnevaluableLetFormula(Cell cell) {
        if (cell == null || cell.getCellType() != CellType.FORMULA) {
            return false;
        }
        String f;
        try {
            f = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(cell);
        } catch (RuntimeException ex) {
            try {
                f = cell.getCellFormula();
            } catch (RuntimeException ignored) {
                return false;
            }
        }
        if (f == null || f.isEmpty()) {
            return false;
        }
        String u = f.toUpperCase(java.util.Locale.ROOT);
        return u.contains("_XLFN.LET") || u.contains("LET(") || u.contains("_XLPM.");
    }

    private static void markRed(Sheet sheet, int row0, int col,
                                Map<CellStyle, CellStyle> redStyleCache) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            row = sheet.createRow(row0);
        }
        Cell cell = row.getCell(col);
        if (cell == null) {
            cell = row.createCell(col);
        }
        CellStyle base = cell.getCellStyle();
        CellStyle red = redStyleCache.get(base);
        if (red == null) {
            Workbook wb = sheet.getWorkbook();
            red = wb.createCellStyle();
            if (base != null) {
                red.cloneStyleFrom(base);
            }
            if (red instanceof XSSFCellStyle) {
                XSSFCellStyle xs = (XSSFCellStyle) red;
                xs.setFillForegroundColor(new XSSFColor(RED_FILL, new DefaultIndexedColorMap()));
            } else {
                red.setFillForegroundColor(org.apache.poi.ss.usermodel.IndexedColors.ROSE.getIndex());
            }
            red.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            redStyleCache.put(base, red);
        }
        cell.setCellStyle(red);
    }

    private static boolean isItem(String actual, String want) {
        if (actual == null || want == null) {
            return false;
        }
        String a = actual.replace(" ", "").replace("\u3000", "").trim();
        String w = want.replace(" ", "").replace("\u3000", "").trim();
        return a.equalsIgnoreCase(w);
    }

    private static String projectHint(Sheet sheet, int blockStart0,
                                      int projectCol, int modelCol, int customerCol) {
        StringBuilder sb = new StringBuilder();
        String project = safeRead(sheet, blockStart0, projectCol);
        String model = safeRead(sheet, blockStart0, modelCol);
        String customer = safeRead(sheet, blockStart0, customerCol);
        if (!project.isEmpty()) {
            sb.append("项目号 ").append(project).append(' ');
        }
        if (!model.isEmpty()) {
            sb.append("机种 ").append(model).append(' ');
        }
        if (!customer.isEmpty()) {
            sb.append("客户 ").append(customer).append(' ');
        }
        if (sb.length() == 0) {
            sb.append("第 ").append(blockStart0 + 1).append(" 行 ");
        }
        return sb.toString();
    }

    private static String safeRead(Sheet sheet, int row0, int col) {
        if (col < 0) {
            return "";
        }
        String v = ModelProdSalesCellReader.read(sheet, row0, col);
        return v == null ? "" : v.trim();
    }

    private static Double readNumeric(Sheet sheet, int row0, int col) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            return null;
        }
        Cell cell = row.getCell(col);
        if (cell == null) {
            return null;
        }
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA) {
            type = cell.getCachedFormulaResultType();
            if (type == CellType.NUMERIC) {
                double v = cell.getNumericCellValue();
                return Double.isNaN(v) ? null : Double.valueOf(v);
            }
            if (type == CellType.STRING) {
                return parseNumberText(cell.getStringCellValue());
            }
            return null;
        }
        if (type == CellType.NUMERIC) {
            double v = cell.getNumericCellValue();
            return Double.isNaN(v) ? null : Double.valueOf(v);
        }
        if (type == CellType.STRING) {
            return parseNumberText(cell.getStringCellValue());
        }
        return null;
    }

    private static Double parseNumberText(String text) {
        if (text == null) {
            return null;
        }
        String t = text.trim();
        if (t.isEmpty() || "-".equals(t) || "—".equals(t) || "－".equals(t)) {
            return null;
        }
        String compact = t.replace("%", "").replace(",", "").trim();
        try {
            double v = Double.parseDouble(compact);
            if (Double.isNaN(v)) {
                return null;
            }
            return Double.valueOf(v);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String formatNum(Double v) {
        if (v == null) {
            return "空→0";
        }
        double d = v.doubleValue();
        if (Math.rint(d) == d) {
            return String.valueOf((long) d);
        }
        return String.format(java.util.Locale.ROOT, "%.4f", d);
    }
}
