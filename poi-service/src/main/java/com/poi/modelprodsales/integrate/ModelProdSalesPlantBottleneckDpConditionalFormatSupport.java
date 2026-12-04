package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesExcelUtils;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import org.apache.poi.ss.usermodel.ConditionalFormattingRule;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.PatternFormatting;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.SheetConditionalFormatting;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

/**
 * 新功能：分厂表「投产计划-DP / 瓶颈投产-物料」周列条件格式。
 * Excel 打开后按公式实时标红；与旧的 {@link ModelProdSalesPlantBottleneckDpValidateSupport}
 * （生成时求值刷底色，含 0.51 容差）相互独立，互不调用。
 * <p>规则（无容差）：同列 {@code N(物料) > N(DP)} 时浅红；空按 0。
 * 只覆盖目标月及之后的周列；月列 / Total / 备注不进范围。</p>
 */
public final class ModelProdSalesPlantBottleneckDpConditionalFormatSupport {

    private static final String LABEL_DP = "投产计划-DP";
    private static final String LABEL_BN = "瓶颈投产-物料";

    private ModelProdSalesPlantBottleneckDpConditionalFormatSupport() {
    }

    /** 使用布局锚点月；无锚点则全部周列。 */
    public static int applyWorkbook(Workbook wb, ModelProdSalesIntegrateLog log) {
        return applyWorkbook(wb, log, ModelProdSalesLayout.periodAnchor());
    }

    /**
     * @param periodYm 目标月；该月之前的周列不进条件格式；null 则全部周列
     * @return 写入规则的厂别表张数
     */
    public static int applyWorkbook(Workbook wb, ModelProdSalesIntegrateLog log, YearMonth periodYm) {
        if (wb == null) {
            return 0;
        }
        int sheets = 0;
        int rules = 0;
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (!ModelProdSalesSummaryModuleRollupSupport.countsAsPlantResultSheet(sheet)) {
                continue;
            }
            int added = applySheet(sheet, periodYm);
            if (added > 0) {
                sheets++;
                rules += added;
            }
        }
        if (log != null) {
            if (sheets == 0) {
                log.info("瓶颈>DP 条件格式：无厂别表可写");
            } else {
                log.info("瓶颈>DP 条件格式：已写入 " + sheets + " 张厂别表，规则数 " + rules
                        + "（无容差；仅 "
                        + (periodYm == null ? "全部周" : periodYm + " 及之后周")
                        + "；Excel 打开后实时变）");
                log.stat("bn_dp_cf_sheets", sheets);
                log.stat("bn_dp_cf_rules", rules);
            }
        }
        return sheets;
    }

    static int applySheet(Sheet sheet, YearMonth periodYm) {
        if (sheet == null) {
            return 0;
        }
        int header0 = ModelProdSalesLayout.rowHeader() - 1;
        int dataStart0 = ModelProdSalesLayout.rowDataStart() - 1;
        int lastRow = sheet.getLastRowNum();
        if (lastRow < dataStart0) {
            return 0;
        }
        int catCol = ModelProdSalesHeaderCatalog.plantCategoryColIndex();
        if (catCol < 0) {
            catCol = ModelProdSalesLayout.colItem();
        }
        List<Integer> weekCols = weekColsFrom(sheet, header0, periodYm);
        if (weekCols.isEmpty()) {
            return 0;
        }
        List<CellRangeAddress> regions = contiguousRegions(dataStart0, lastRow, weekCols);
        if (regions.isEmpty()) {
            return 0;
        }
        int firstWeek = weekCols.get(0).intValue();
        String catLetter = ModelProdSalesExcelUtils.colLetterFromIndex(catCol);
        String weekLetter = ModelProdSalesExcelUtils.colLetterFromIndex(firstWeek);
        int excelTop = dataStart0 + 1;
        // 相对左上角：类别锁定列；本格与上下行比数量。空 → N()=0；无容差。
        String formula = "OR("
                + "AND($" + catLetter + excelTop + "=\"" + LABEL_BN + "\","
                + "N(" + weekLetter + excelTop + ")>N(" + weekLetter + (excelTop - 1) + ")),"
                + "AND($" + catLetter + excelTop + "=\"" + LABEL_DP + "\","
                + "N(" + weekLetter + (excelTop + 1) + ")>N(" + weekLetter + excelTop + "))"
                + ")";
        SheetConditionalFormatting formatting = sheet.getSheetConditionalFormatting();
        ConditionalFormattingRule rule = formatting.createConditionalFormattingRule(formula);
        PatternFormatting fill = rule.createPatternFormatting();
        fill.setFillPattern(PatternFormatting.SOLID_FOREGROUND);
        fill.setFillBackgroundColor(IndexedColors.ROSE.getIndex());
        fill.setFillForegroundColor(IndexedColors.ROSE.getIndex());
        formatting.addConditionalFormatting(
                regions.toArray(new CellRangeAddress[0]), rule);
        return 1;
    }

    /** 目标月及之后的周列（表头可解析为周）。 */
    private static List<Integer> weekColsFrom(Sheet sheet, int header0, YearMonth periodYm) {
        List<Integer> out = new ArrayList<Integer>();
        Row header = sheet.getRow(header0);
        if (header == null) {
            return out;
        }
        short last = header.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String label = ModelProdSalesCellReader.read(sheet, header0, c);
            int[] week = ModelProdSalesBundleAlignedLayout.parseWeekLabel(label);
            if (week == null) {
                continue;
            }
            if (periodYm != null) {
                YearMonth weekYm = YearMonth.of(week[0], week[1]);
                if (weekYm.isBefore(periodYm)) {
                    continue;
                }
            }
            out.add(Integer.valueOf(c));
        }
        return out;
    }

    private static List<CellRangeAddress> contiguousRegions(int rowStart0, int rowEnd0,
                                                             List<Integer> cols) {
        List<CellRangeAddress> out = new ArrayList<CellRangeAddress>();
        if (cols == null || cols.isEmpty() || rowEnd0 < rowStart0) {
            return out;
        }
        int runStart = cols.get(0).intValue();
        int prev = runStart;
        for (int i = 1; i < cols.size(); i++) {
            int c = cols.get(i).intValue();
            if (c == prev + 1) {
                prev = c;
                continue;
            }
            out.add(new CellRangeAddress(rowStart0, rowEnd0, runStart, prev));
            runStart = c;
            prev = c;
        }
        out.add(new CellRangeAddress(rowStart0, rowEnd0, runStart, prev));
        return out;
    }
}
