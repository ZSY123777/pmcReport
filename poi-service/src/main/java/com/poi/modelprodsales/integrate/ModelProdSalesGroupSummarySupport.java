package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesExcelUtils;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import com.poi.modelprodsales.ModelProdSalesProdSalesDataSupport;
import com.poi.modelprodsales.ModelProdSalesBorderSupport;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.poi.modelprodsales.ModelProdSalesProdSalesDataSupport;

/**
 * 「集团汇总」：按项目套独立生成（不克隆「汇总」），再插入两行差异、删周、月列 SUM(厂别)。
 * <p>样式不再靠 clone「汇总」带走，而是复用同一套 {@link ModelProdSalesStyles} /
 * {@link #restyleGroupLikeSummary} / {@link #repaintBordersLikeSummary} 刷回。</p>
 * <ul>
 *   <li>投产-光学差异 = 瓶颈投产-光学产能 − 瓶颈投产-物料</li>
 *   <li>投产-模块差异 = 模块-产能 − 模块投入</li>
 * </ul>
 * 差异公式为相对引用（无 {@code $}），便于横向复制。
 */
public final class ModelProdSalesGroupSummarySupport {

    private ModelProdSalesGroupSummarySupport() {
    }

    /**
     * 由厂别表 + 项目套直接生成「集团汇总」，不依赖「汇总」Sheet。
     */
    public static void buildFromPlants(XSSFWorkbook wb, List<Integer> years,
                                       List<ModelProdSalesRecord> projectRecords,
                                       List<String> plantIds,
                                       ModelProdSalesStyles styles,
                                       ModelProdSalesIntegrateLog log) {
        if (wb == null || projectRecords == null || projectRecords.isEmpty()) {
            return;
        }
        removeSheetIfPresent(wb, ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
        // 终表不再保留「汇总」
        removeSheetIfPresent(wb, ModelProdSalesConstants.SUMMARY_SHEET_NAME);
        removeSheetIfPresent(wb, ModelProdSalesConstants.SUMMARY_SHEET_NAME_LEGACY);

        List<Integer> yearList = years;
        if (yearList == null || yearList.isEmpty()) {
            YearMonth anchor = ModelProdSalesLayout.periodAnchor();
            if (anchor == null) {
                anchor = YearMonth.now();
            }
            yearList = ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(anchor);
        }
        ModelProdSalesStyles shared = styles != null ? styles : new ModelProdSalesStyles(wb);
        ModelProdSalesSheetBuilder.buildOutputSheet(
                wb, ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME, yearList, false, true,
                projectRecords,
                null, null, null,
                null, null, null,
                null, null, null, null,
                null, null, null, shared);

        Sheet dest = wb.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
        if (!(dest instanceof XSSFSheet)) {
            return;
        }
        expandAndFinalizeGroup((XSSFSheet) dest, yearList, projectRecords, plantIds, log);
    }

    /** @deprecated 请用 {@link #buildFromPlants}；保留仅兼容旧调用。 */
    public static void buildFromSummary(XSSFWorkbook wb, ModelProdSalesIntegrateLog log) {
        if (wb == null) {
            return;
        }
        YearMonth anchor = ModelProdSalesLayout.periodAnchor();
        if (anchor == null) {
            anchor = YearMonth.now();
        }
        List<Integer> years = ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(anchor);
        List<ModelProdSalesRecord> projectRecords = scanProjectRecordsFromAnyPlant(wb);
        List<String> plantIds = scanPlantIds(wb);
        if (projectRecords.isEmpty()) {
            // 兜底：若仍有旧「汇总」，先按其套数建骨架再整理（不再 clone）
            String summaryName = ModelProdSalesConstants.findSummarySheetName(wb);
            if (summaryName == null) {
                if (log != null) {
                    log.info("「集团汇总」跳过：无项目套、无汇总可参考");
                }
                return;
            }
            projectRecords = scanProjectRecordsFromSheet(wb.getSheet(summaryName));
        }
        if (projectRecords.isEmpty()) {
            return;
        }
        buildFromPlants(wb, years, projectRecords, plantIds, null, log);
    }

    private static void expandAndFinalizeGroup(XSSFSheet dest, List<Integer> years,
                                               List<ModelProdSalesRecord> projectRecords,
                                               List<String> plantIds,
                                               ModelProdSalesIntegrateLog log) {
        int dataStart0 = ModelProdSalesLayout.ROW_DATA_START - 1;
        int lastRow = dest.getLastRowNum();
        if (lastRow < dataStart0) {
            if (log != null) {
                log.info("「集团汇总」无数据行，已跳过扩项");
            }
            return;
        }
        int nBlocks = (lastRow - dataStart0 + 1) / ModelProdSalesLayout.ROWS_PER_BLOCK;
        if (nBlocks <= 0) {
            return;
        }

        int catCol = ModelProdSalesHeaderCatalog.plantCategoryColIndex();
        if (catCol < 0) {
            catCol = ModelProdSalesLayout.colItem();
        }
        int lastCol = Math.max(catCol, lastDataCol(dest));

        YearMonth anchor = ModelProdSalesLayout.periodAnchor();
        if (anchor == null) {
            anchor = YearMonth.now();
        }
        ModelProdSalesColumnMap cols = new ModelProdSalesColumnMap(years, anchor);
        // 插差异行前去掉骨架上全部公式（含周区 LET/DP）。否则 shiftRows 会逐格解析
        // _xlfn.LET/_xlpm.*，POI 刷屏甚至拖垮生成/单测。月 SUM 在 finalize 重写。
        clearWeekColumnCells(dest, cols);
        stripAllFormulas(dest);

        for (int b = nBlocks - 1; b >= 0; b--) {
            int blockStart = dataStart0 + b * ModelProdSalesLayout.ROWS_PER_BLOCK;
            expandOneBlock(dest, blockStart, catCol, lastCol);
        }
        expandTopTotal(dest, catCol, lastCol);
        // 插行不走 shiftRows，公式行号不会自动下移。顶部再插 2 行、多套从下往上插，
        // 都会把已写好的差异公式留在旧行。全部插完后按最终 10 行重写。
        rewriteGroupDiffFormulas(dest, nBlocks, catCol, lastCol);

        int newHeader0 = ModelProdSalesLayout.groupSummaryHeaderRow0();
        int newLast = dest.getLastRowNum();
        remMergeAfterExpand(dest, nBlocks, catCol);
        dest.setAutoFilter(new CellRangeAddress(
                newHeader0, Math.max(newHeader0, newLast), 0, cols.bridgeEnd()));
        finalizeAfterExpand(dest, cols, catCol, nBlocks);

        if (log != null) {
            log.info("已生成「" + ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME + "」：套数 "
                    + nBlocks + "（独立生成，非克隆汇总；每套 +"
                    + ModelProdSalesLayout.ITEM_LABEL_OPTICAL_DIFF
                    + " / " + ModelProdSalesLayout.ITEM_LABEL_MODULE_DIFF
                    + "；仅月度；厂别数 "
                    + (plantIds == null ? 0 : plantIds.size()) + "）");
        }
    }

    private static void removeSheetIfPresent(XSSFWorkbook wb, String name) {
        if (wb == null || name == null) {
            return;
        }
        int idx = wb.getSheetIndex(name);
        if (idx >= 0) {
            wb.removeSheetAt(idx);
        }
    }

    private static List<String> scanPlantIds(XSSFWorkbook wb) {
        List<String> out = new ArrayList<String>();
        if (wb == null) {
            return out;
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null || !ModelProdSalesSummaryModuleRollupSupport.countsAsPlantResultSheet(sheet)) {
                continue;
            }
            String id = sheet.getSheetName().trim();
            if (!out.contains(id)) {
                out.add(id);
            }
        }
        return out;
    }

    private static List<ModelProdSalesRecord> scanProjectRecordsFromAnyPlant(XSSFWorkbook wb) {
        if (wb == null) {
            return new ArrayList<ModelProdSalesRecord>();
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet != null && ModelProdSalesSummaryModuleRollupSupport.countsAsPlantResultSheet(sheet)) {
                List<ModelProdSalesRecord> fromPlant = scanProjectRecordsFromSheet(sheet);
                if (!fromPlant.isEmpty()) {
                    return fromPlant;
                }
            }
        }
        Sheet summary = ModelProdSalesConstants.findSummarySheet(wb);
        if (summary != null) {
            return scanProjectRecordsFromSheet(summary);
        }
        return new ArrayList<ModelProdSalesRecord>();
    }

    private static List<ModelProdSalesRecord> scanProjectRecordsFromSheet(Sheet sheet) {
        List<ModelProdSalesRecord> out = new ArrayList<ModelProdSalesRecord>();
        if (sheet == null) {
            return out;
        }
        java.util.List<ModelProdSalesSummaryModuleRollupSupport.SuiteBlock> blocks =
                ModelProdSalesSummaryModuleRollupSupport.listSuiteBlocks(sheet);
        String[] fixedHeaders = ModelProdSalesHeaderCatalog.plantFixedHeaders();
        for (ModelProdSalesSummaryModuleRollupSupport.SuiteBlock block : blocks) {
            int blockStart = block.row0;
            Map<String, String> fixed = new LinkedHashMap<String, String>();
            for (int c = 0; c < fixedHeaders.length; c++) {
                String h = fixedHeaders[c];
                if (h == null || h.isEmpty() || ModelProdSalesLayout.isCategoryHeader(h)) {
                    continue;
                }
                String v = ModelProdSalesCellReader.read(sheet, blockStart, c);
                if (v != null && !v.isEmpty()) {
                    fixed.put(h, v);
                }
            }
            String major = fixed.get("大机种");
            String model = fixed.get("机种-DP/MRP");
            String customer = fixed.get("客户");
            String config = fixed.get("配置");
            out.add(new ModelProdSalesRecord(
                    major == null ? "" : major,
                    model == null ? "" : model,
                    customer == null ? "" : customer,
                    config == null ? "" : config,
                    null, null, null, null, false, fixed));
        }
        return out;
    }

    /**
     * 叠表/生成后整理「集团汇总」：只要月度、重写 Total 行范围、月视图（库存列暂不 SUM）。
     * 公式版与数据版均保留活公式。
     */
    public static void finalizeExisting(Sheet sheet) {
        if (!(sheet instanceof XSSFSheet)) {
            return;
        }
        YearMonth anchor = ModelProdSalesLayout.periodAnchor();
        if (anchor == null) {
            anchor = YearMonth.now();
        }
        List<Integer> years = ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(anchor);
        ModelProdSalesColumnMap cols = new ModelProdSalesColumnMap(years, anchor);
        int catCol = ModelProdSalesHeaderCatalog.plantCategoryColIndex();
        if (catCol < 0) {
            catCol = ModelProdSalesLayout.colItem();
        }
        int dataStart = ModelProdSalesLayout.groupSummaryDataStartRow0();
        int groupRows = ModelProdSalesLayout.GROUP_ROWS_PER_BLOCK;
        int lastRow = sheet.getLastRowNum();
        int nBlocks = lastRow < dataStart ? 0 : (lastRow - dataStart + 1) / groupRows;
        if (nBlocks < 0) {
            nBlocks = 0;
        }
        finalizeAfterExpand((XSSFSheet) sheet, cols, catCol, nBlocks);
    }

    private static void finalizeAfterExpand(XSSFSheet dest, ModelProdSalesColumnMap cols,
                                            int catCol, int nBlocks) {
        // Total → 清空周格 → 月视图大纲（含历史 +/-）并压制周列大纲
        rewriteTopTotalAfterExpand(dest, cols, catCol, nBlocks);
        clearWeekColumnCells(dest, cols);
        ModelProdSalesColumnGrouping.applyForGroupSummary(dest, cols);
        // 大纲建好后再缩 dimension / 强制藏周列残余，避免冲掉月/历史 CTCol
        forceHideWeekAndTrailing(dest, cols);
        rebuildGroupSummaryRowOutline(dest);
        expandTopTotalRows(dest);
        // 先改公式并套上与「汇总」同款填充/字体，再刷边框（边框须最后，避免被公式写入冲掉）
        rewriteAllItemMonthsFromPlants(dest, cols);
        restyleGroupLikeSummary(dest, cols, catCol, nBlocks);
        repaintBordersLikeSummary(dest, cols, nBlocks, catCol);
        dest.setDisplayGuts(true);
    }

    /**
     * 原先「集团汇总」靠 clone「汇总」带走整表样式；独立生成后须显式套同一套 ModelProdSalesStyles。
     * 覆盖：行高、类别标签、固定列、月列底色、桥接 Total/备注。
     */
    private static void restyleGroupLikeSummary(XSSFSheet sheet, ModelProdSalesColumnMap cols,
                                               int catCol, int nBlocks) {
        if (sheet == null || cols == null) {
            return;
        }
        ModelProdSalesStyles styles = new ModelProdSalesStyles(sheet.getWorkbook());
        int groupRows = ModelProdSalesLayout.GROUP_ROWS_PER_BLOCK;
        // 顶部 Total（与 rewriteTopTotalAfterExpand 同范围）
        String[] topLabels = groupTopTotalLabels();
        for (int i = 0; i < topLabels.length; i++) {
            int row0 = 1 + i;
            boolean diff = ModelProdSalesLayout.ITEM_LABEL_MODULE_DIFF.equals(topLabels[i])
                    || ModelProdSalesLayout.ITEM_LABEL_OPTICAL_DIFF.equals(topLabels[i]);
            boolean accent = diff || i >= ModelProdSalesLayout.ITEM_MODULE_INPUT;
            applyRowBaseStyles(sheet, cols, styles, row0, catCol, accent, diff);
        }
        int dataStart = ModelProdSalesLayout.groupSummaryDataStartRow0();
        for (int b = 0; b < nBlocks; b++) {
            int start = dataStart + b * groupRows;
            for (int r = 0; r < groupRows; r++) {
                int row0 = start + r;
                String cat = ModelProdSalesCellReader.read(sheet, row0, catCol);
                boolean diff = cat != null
                        && (ModelProdSalesLayout.ITEM_LABEL_MODULE_DIFF.equals(cat.trim())
                        || ModelProdSalesLayout.ITEM_LABEL_OPTICAL_DIFF.equals(cat.trim()));
                boolean accent = diff || r >= ModelProdSalesLayout.ITEM_MODULE_INPUT;
                applyRowBaseStyles(sheet, cols, styles, row0, catCol, accent, diff);
            }
        }
    }

    private static void applyRowBaseStyles(XSSFSheet sheet, ModelProdSalesColumnMap cols,
                                           ModelProdSalesStyles styles, int row0, int catCol,
                                           boolean accent, boolean diff) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            row = sheet.createRow(row0);
        }
        row.setHeightInPoints(18f);
        for (int c = 0; c < catCol; c++) {
            Cell cell = getOrCreate(row, c);
            cell.setCellStyle(styles.blockData(accent));
        }
        Cell catCell = getOrCreate(row, catCol);
        // 差异行类别列与其它项同一套左对齐白底样式，不用桃底表头样式
        catCell.setCellStyle(styles.itemLabel(accent));
        for (int c = cols.monthStart(); c <= cols.monthEnd(); c++) {
            Cell cell = getOrCreate(row, c);
            cell.setCellStyle(styles.periodNumeric(accent));
        }
        Cell total = getOrCreate(row, cols.bridgeTotalCol());
        total.setCellStyle(styles.blockNumeric(accent));
        if (cols.bridgeEnd() != cols.bridgeTotalCol()) {
            for (int c = cols.bridgeStart(); c <= cols.bridgeEnd(); c++) {
                if (c == cols.bridgeTotalCol()) {
                    continue;
                }
                getOrCreate(row, c).setCellStyle(styles.blockPlain());
            }
        }
        if (cols.spacerLeft() >= 0) {
            getOrCreate(row, cols.spacerLeft()).setCellStyle(styles.blockPlain());
        }
        if (cols.spacerRight() >= 0) {
            getOrCreate(row, cols.spacerRight()).setCellStyle(styles.blockPlain());
        }
    }

    /** 去掉 Sheet 上全部公式格（插行前用；避免 POI shiftRows 解析 LET）。 */
    private static void stripAllFormulas(XSSFSheet sheet) {
        if (sheet == null) {
            return;
        }
        for (int r = 0; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = 0; c < row.getLastCellNum(); c++) {
                Cell cell = row.getCell(c);
                if (cell != null && cell.getCellType() == CellType.FORMULA) {
                    row.removeCell(cell);
                }
            }
        }
    }

    /** 只清周区单元格与合并，不动列大纲（大纲随后由 applyForGroupSummary 重建）。 */
    private static void clearWeekColumnCells(XSSFSheet sheet, ModelProdSalesColumnMap cols) {
        if (sheet == null || cols == null || cols.weekCount() <= 0) {
            return;
        }
        int from = cols.weekStart();
        int lastCell = cols.weekEnd();
        int lastRow = Math.max(sheet.getLastRowNum(), ModelProdSalesLayout.groupSummaryHeaderRow0());
        for (int r = 0; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            lastCell = Math.max(lastCell, (int) row.getLastCellNum() - 1);
        }
        int to = Math.max(cols.weekEnd(), lastCell);
        for (int i = sheet.getNumMergedRegions() - 1; i >= 0; i--) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (region.getLastColumn() < from || region.getFirstColumn() > to) {
                continue;
            }
            if (region.getFirstColumn() >= from) {
                sheet.removeMergedRegion(i);
            } else if (region.getLastColumn() >= from) {
                region.setLastColumn(from - 1);
            }
        }
        for (int r = 0; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = from; c <= to; c++) {
                Cell cell = row.getCell(c);
                if (cell != null) {
                    row.removeCell(cell);
                }
            }
        }
    }

    private static void forceHideWeekAndTrailing(XSSFSheet sheet, ModelProdSalesColumnMap cols) {
        if (sheet == null || cols == null || cols.weekCount() <= 0) {
            return;
        }
        int from = cols.weekStart();
        int to = cols.weekEnd() + 64;
        for (int c = from; c <= to; c++) {
            sheet.setColumnWidth(c, 0);
            sheet.setColumnHidden(c, true);
        }
        shrinkSheetDimension(sheet, cols.bridgeEnd(),
                Math.max(sheet.getLastRowNum(), ModelProdSalesLayout.groupSummaryHeaderRow0()));
    }

    private static void shrinkSheetDimension(XSSFSheet sheet, int lastCol0, int lastRow0) {
        org.openxmlformats.schemas.spreadsheetml.x2006.main.CTWorksheet ct = sheet.getCTWorksheet();
        if (ct == null) {
            return;
        }
        String ref = "A1:" + ModelProdSalesExcelUtils.colLetterFromIndex(Math.max(0, lastCol0))
                + (Math.max(0, lastRow0) + 1);
        if (ct.isSetDimension()) {
            ct.getDimension().setRef(ref);
        } else {
            ct.addNewDimension().setRef(ref);
        }
    }

    private static void expandTopTotalRows(XSSFSheet sheet) {
        int lastBlank0 = ModelProdSalesLayout.groupSummaryWeekGroupRow0() - 1;
        for (int r = 0; r <= lastBlank0; r++) {
            org.apache.poi.xssf.usermodel.XSSFRow row = sheet.getRow(r);
            if (row == null) {
                row = sheet.createRow(r);
            }
            row.setZeroHeight(false);
            org.openxmlformats.schemas.spreadsheetml.x2006.main.CTRow ct = row.getCTRow();
            if (ct.isSetHidden()) {
                ct.unsetHidden();
            }
        }
    }

    /**
     * 扩套后顶部 Total 的 SUMIF 仍指向旧「汇总」行范围 → 按集团汇总数据区重写。
     * 类别行含两行差异；月列 SUMIF；周列清空（只看月）。
     */
    private static void rewriteTopTotalAfterExpand(XSSFSheet sheet, ModelProdSalesColumnMap cols,
                                                    int catCol, int nBlocks) {
        if (sheet == null || cols == null) {
            return;
        }
        ModelProdSalesStyles styles = new ModelProdSalesStyles(sheet.getWorkbook());
        int groupRows = ModelProdSalesLayout.GROUP_ROWS_PER_BLOCK;
        int dataStartExcel = ModelProdSalesLayout.groupSummaryDataStartRow0() + 1;
        int dataEndExcel = Math.max(dataStartExcel,
                ModelProdSalesLayout.groupSummaryDataStartRow0() + Math.max(nBlocks, 1) * groupRows);
        String catLetter = ModelProdSalesExcelUtils.colLetterFromIndex(catCol);
        CellStyle itemStyle = styles.itemLabel(false);
        CellStyle numStyle = styles.blockNumeric(false);

        String[] topLabels = groupTopTotalLabels();
        for (int i = 0; i < topLabels.length; i++) {
            int row0 = 1 + i;
            Row row = sheet.getRow(row0);
            if (row == null) {
                row = sheet.createRow(row0);
            }
            row.setHeightInPoints(18f);
            Cell catCell = getOrCreate(row, catCol);
            catCell.setCellValue(topLabels[i]);
            catCell.setCellStyle(itemStyle);

            int excelRow = row0 + 1;
            // 月列：SUMIF 本表同类别（不写周列，周列由 deleteWeekColumns 物理清掉）
            for (int c = cols.monthStart(); c <= cols.monthEnd(); c++) {
                Cell cell = getOrCreate(row, c);
                cell.setCellStyle(styles.periodNumeric(false));
                String colLetter = ModelProdSalesExcelUtils.colLetterFromIndex(c);
                String formula = ModelProdSalesExcelFormula.joinLines(
                        "SUMIF(",
                        "  $" + catLetter + "$" + dataStartExcel
                                + ":$" + catLetter + "$" + dataEndExcel + ",",
                        "  " + catLetter + excelRow + ",",
                        "  " + colLetter + "$" + dataStartExcel
                                + ":" + colLetter + "$" + dataEndExcel,
                        ")"
                );
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, formula);
            }
            // Total 桥接列：SUM 本行月列
            Cell total = getOrCreate(row, cols.bridgeTotalCol());
            total.setCellStyle(numStyle);
            String first = ModelProdSalesExcelUtils.colLetterFromIndex(cols.monthStart());
            String last = ModelProdSalesExcelUtils.colLetterFromIndex(cols.monthEnd());
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                    total, ModelProdSalesExcelFormula.sumMonthRangeCoerced(first, last, excelRow));
            // 顶部备注留空
            if (cols.bridgeEnd() != cols.bridgeTotalCol()) {
                Cell remark = getOrCreate(row, cols.bridgeEnd());
                remark.setBlank();
            }
        }
    }

    /** 顶部 Total 类别（含两行差异），顺序与数据套一致。 */
    private static String[] groupTopTotalLabels() {
        return new String[]{
                ModelProdSalesLayout.ITEM_LABELS[0],
                ModelProdSalesLayout.ITEM_LABELS[1],
                ModelProdSalesLayout.ITEM_LABELS[2],
                ModelProdSalesLayout.ITEM_LABELS[3],
                ModelProdSalesLayout.ITEM_LABELS[4],
                ModelProdSalesLayout.ITEM_LABEL_OPTICAL_DIFF,
                ModelProdSalesLayout.ITEM_LABELS[5],
                ModelProdSalesLayout.ITEM_LABELS[6],
                ModelProdSalesLayout.ITEM_LABEL_MODULE_DIFF,
                ModelProdSalesLayout.ITEM_LABELS[7]
        };
    }

    private static void rebuildGroupSummaryRowOutline(XSSFSheet sheet) {
        int weekGroup0 = ModelProdSalesLayout.groupSummaryWeekGroupRow0();
        int header0 = ModelProdSalesLayout.groupSummaryHeaderRow0();
        ModelProdSalesColumnGrouping.rebuildTopBlankRowOutline(
                sheet, true, weekGroup0 - 1, weekGroup0, header0);
    }

    /**
     * 叠表/生成后按「汇总」同一套规则重刷「集团汇总」边框：固定列/类别/桥接四边细黑，月周区内灰外黑。
     * 套数由当前数据区行数推算。
     */
    public static void repaintBordersAfterLayout(Sheet sheet, ModelProdSalesColumnMap cols) {
        if (!(sheet instanceof XSSFSheet) || cols == null) {
            return;
        }
        int catCol = ModelProdSalesHeaderCatalog.plantCategoryColIndex();
        if (catCol < 0) {
            catCol = ModelProdSalesLayout.colItem();
        }
        int dataStart = ModelProdSalesLayout.groupSummaryDataStartRow0();
        int groupRows = ModelProdSalesLayout.GROUP_ROWS_PER_BLOCK;
        int lastRow = sheet.getLastRowNum();
        int nBlocks = lastRow < dataStart ? 0 : (lastRow - dataStart + 1) / groupRows;
        if (nBlocks < 0) {
            nBlocks = 0;
        }
        repaintBordersLikeSummary((XSSFSheet) sheet, cols, nBlocks, catCol);
    }

    /**
     * 插行会打乱套缘边框。按「汇总」同一套规则重刷：固定列/类别/桥接四边细黑，月周区内灰外黑。
     */
    private static void repaintBordersLikeSummary(XSSFSheet sheet, ModelProdSalesColumnMap cols,
                                                  int nBlocks, int catCol) {
        if (sheet == null || cols == null) {
            return;
        }
        ModelProdSalesStyles styles = new ModelProdSalesStyles(sheet.getWorkbook());
        int groupRows = ModelProdSalesLayout.GROUP_ROWS_PER_BLOCK;
        paintOneBlockBorders(sheet, styles, cols, 1, groupRows, catCol);
        int dataStart = ModelProdSalesLayout.groupSummaryDataStartRow0();
        for (int b = 0; b < nBlocks; b++) {
            int start = dataStart + b * groupRows;
            paintOneBlockBorders(sheet, styles, cols, start, start + groupRows - 1, catCol);
        }
    }

    private static void paintOneBlockBorders(XSSFSheet sheet, ModelProdSalesStyles styles,
                                             ModelProdSalesColumnMap cols,
                                             int blockStart, int blockEnd, int catCol) {
        Map<Short, CellStyle> blackBySrc = new HashMap<Short, CellStyle>();
        // 集团汇总已删周列：边框只刷到桥接末，避免再创建周区单元格
        int lastCol = Math.max(catCol, cols.bridgeEnd());
        for (int r = blockStart; r <= blockEnd; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = 0; c <= lastCol; c++) {
                boolean period = c >= cols.monthStart() && c <= cols.monthEnd();
                if (period) {
                    continue;
                }
                Cell cell = row.getCell(c);
                if (cell == null) {
                    cell = row.createCell(c);
                }
                CellStyle src = cell.getCellStyle();
                short key = src == null ? -1 : src.getIndex();
                CellStyle black = blackBySrc.get(Short.valueOf(key));
                if (black == null) {
                    XSSFCellStyle copy = sheet.getWorkbook().createCellStyle();
                    if (src != null) {
                        copy.cloneStyleFrom(src);
                    }
                    ModelProdSalesBorderSupport.applyAllBlack(copy);
                    black = copy;
                    blackBySrc.put(Short.valueOf(key), black);
                }
                cell.setCellStyle(black);
            }
        }
        if (cols.monthCount() > 0) {
            ModelProdSalesPeriodBorderPainter.paint(sheet, styles, blockStart, blockEnd,
                    cols.monthStart(), cols.monthEnd());
        }
        // 集团汇总已清掉周列：切勿再 PeriodBorderPainter 刷周区（会重建周格，与「无周」冲突）
    }

    /**
     * 全部插行结束后重写差异公式。最终每套 10 行：
     * +3 物料、+4 光学产能、+5 光学差异、+6 模块投入、+7 模块-产能、+8 模块差异、+9 模块产出。
     * 光学差异 = 光学产能 − 物料；模块差异 = 模块-产能 − 模块投入。
     */
    private static void rewriteGroupDiffFormulas(XSSFSheet sheet, int nBlocks, int catCol, int lastCol) {
        if (sheet == null || nBlocks <= 0) {
            return;
        }
        int dataStart = ModelProdSalesLayout.groupSummaryDataStartRow0();
        int groupRows = ModelProdSalesLayout.GROUP_ROWS_PER_BLOCK;
        for (int b = 0; b < nBlocks; b++) {
            int start = dataStart + b * groupRows;
            writeDiffRow(sheet, start + 5, start,
                    ModelProdSalesLayout.ITEM_LABEL_OPTICAL_DIFF,
                    start + 4, start + 3, catCol, lastCol);
            writeDiffRow(sheet, start + 8, start,
                    ModelProdSalesLayout.ITEM_LABEL_MODULE_DIFF,
                    start + 7, start + 6, catCol, lastCol);
        }
    }

    /**
     * 在 8 行套内插入两行差异：
     * …光学产能 | 光学差异 | 投入 | 模块产能 | 模块差异 | 产出
     */
    private static void expandOneBlock(XSSFSheet sheet, int blockStart, int catCol, int lastCol) {
        // 先在「模块产出」前插入「投产-模块差异」
        int moduleOutputRow = blockStart + ModelProdSalesLayout.ITEM_MODULE_OUTPUT;
        insertBlankRowsNoFormulaUpdate(sheet, moduleOutputRow, 1);
        int moduleDiffRow = moduleOutputRow;
        int moduleInputRow = blockStart + ModelProdSalesLayout.ITEM_MODULE_INPUT;
        int moduleCapRow = blockStart + ModelProdSalesLayout.ITEM_MODULE_CAPACITY;
        writeDiffRow(sheet, moduleDiffRow, blockStart,
                ModelProdSalesLayout.ITEM_LABEL_MODULE_DIFF,
                moduleCapRow, moduleInputRow, catCol, lastCol);

        // 再在「模块投入」前插入「投产-光学差异」
        int moduleInputNow = blockStart + ModelProdSalesLayout.ITEM_MODULE_INPUT;
        insertBlankRowsNoFormulaUpdate(sheet, moduleInputNow, 1);
        int opticalDiffRow = moduleInputNow;
        int materialRow = blockStart + ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL;
        int opticalCapRow = blockStart + ModelProdSalesLayout.ITEM_BOTTLENECK_OPTICAL_CAPACITY;
        writeDiffRow(sheet, opticalDiffRow, blockStart,
                ModelProdSalesLayout.ITEM_LABEL_OPTICAL_DIFF,
                opticalCapRow, materialRow, catCol, lastCol);
    }

    /**
     * 向下插入空行，不走 {@link XSSFSheet#shiftRows}（其会全簿重解析公式，
     * 碰上厂别表中文 LET/{@code _xlpm.*} 时 POI 刷屏甚至拖垮进程）。
     */
    private static void insertBlankRowsNoFormulaUpdate(XSSFSheet sheet, int insertAt, int n) {
        if (sheet == null || n <= 0 || insertAt < 0) {
            return;
        }
        int last = sheet.getLastRowNum();
        for (int r = last; r >= insertAt; r--) {
            Row src = sheet.getRow(r);
            int destIdx = r + n;
            Row existing = sheet.getRow(destIdx);
            if (existing != null) {
                sheet.removeRow(existing);
            }
            Row dest = sheet.createRow(destIdx);
            if (src == null) {
                continue;
            }
            dest.setHeight(src.getHeight());
            short lastCell = src.getLastCellNum();
            for (int c = 0; c < lastCell; c++) {
                Cell old = src.getCell(c);
                if (old == null) {
                    continue;
                }
                copyCellShallow(old, dest.createCell(c));
            }
            sheet.removeRow(src);
        }
        for (int i = 0; i < n; i++) {
            if (sheet.getRow(insertAt + i) == null) {
                sheet.createRow(insertAt + i);
            }
        }
    }

    private static void copyCellShallow(Cell from, Cell to) {
        if (from == null || to == null) {
            return;
        }
        to.setCellStyle(from.getCellStyle());
        CellType type = from.getCellType();
        if (type == CellType.STRING) {
            to.setCellValue(from.getStringCellValue());
        } else if (type == CellType.NUMERIC) {
            to.setCellValue(from.getNumericCellValue());
        } else if (type == CellType.BOOLEAN) {
            to.setCellValue(from.getBooleanCellValue());
        } else if (type == CellType.FORMULA) {
            try {
                to.setCellFormula(from.getCellFormula());
            } catch (RuntimeException ex) {
                to.setBlank();
            }
        } else if (type == CellType.ERROR) {
            to.setBlank();
        }
    }

    /**
     * 插行后按 10 行一套，把项目信息列首行值填进空单元格（不 Merge Cells），
     * 并让顶部 Total 区的部门 / Total 文案逐行保留。
     */
    private static void remMergeAfterExpand(XSSFSheet sheet, int nBlocks, int catCol) {
        ModelProdSalesStyles styles = new ModelProdSalesStyles(sheet.getWorkbook());
        int groupRows = ModelProdSalesLayout.GROUP_ROWS_PER_BLOCK;
        int dataStart = ModelProdSalesLayout.groupSummaryDataStartRow0();
        for (int b = 0; b < nBlocks; b++) {
            int start = dataStart + b * groupRows;
            int end = start + groupRows - 1;
            ModelProdSalesSheetBuilder.mergeBlockFixedColumnsByConfig(sheet, start, end, styles);
            remMergeRemark(sheet, start, end, styles);
        }
        remMergeTopTotalIdentity(sheet, catCol);
    }

    private static void remMergeRemark(XSSFSheet sheet, int blockStart, int blockEnd,
                                       ModelProdSalesStyles styles) {
        int header0 = ModelProdSalesLayout.groupSummaryHeaderRow0();
        int remarkCol = findHeaderCol(sheet, header0, "备注");
        if (remarkCol < 0 || blockEnd <= blockStart) {
            return;
        }
        CellStyle style = styles != null ? styles.blockPlain() : null;
        String top = ModelProdSalesCellReader.read(sheet, blockStart, remarkCol);
        for (int r = blockStart; r <= blockEnd; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                row = sheet.createRow(r);
            }
            Cell cell = getOrCreate(row, remarkCol);
            if (style != null) {
                cell.setCellStyle(style);
            }
            if (r > blockStart && top != null && !top.isEmpty()) {
                String cur = ModelProdSalesCellReader.read(sheet, r, remarkCol);
                if (cur == null || cur.isEmpty()) {
                    cell.setCellValue(top);
                }
            }
        }
        ModelProdSalesSheetBuilder.removeOverlappingMerges(
                sheet, blockStart, blockEnd, remarkCol, remarkCol);
        ModelProdSalesSheetBuilder.addMergeQuietly(sheet, blockStart, blockEnd, remarkCol, remarkCol);
    }

    private static void remMergeTopTotalIdentity(XSSFSheet sheet, int catCol) {
        int first = 1;
        int last = ModelProdSalesLayout.GROUP_ROWS_PER_BLOCK;
        int deptCol = ModelProdSalesLayout.colDept();
        int fixedEnd = Math.max(0, catCol - 1);
        int totalMergeStart = Math.min(deptCol + 1, fixedEnd);
        ModelProdSalesSheetBuilder.removeOverlappingMerges(sheet, first, last, 0, fixedEnd);
        if (deptCol >= 0 && deptCol < totalMergeStart) {
            String dept = ModelProdSalesCellReader.read(sheet, first, deptCol);
            for (int r = first; r <= last; r++) {
                if (dept == null || dept.isEmpty()) {
                    break;
                }
                Row row = sheet.getRow(r);
                if (row == null) {
                    row = sheet.createRow(r);
                }
                Cell cell = getOrCreate(row, deptCol);
                String cur = ModelProdSalesCellReader.read(sheet, r, deptCol);
                if (cur == null || cur.isEmpty()) {
                    cell.setCellValue(dept);
                }
            }
        }
        if (totalMergeStart <= fixedEnd) {
            String total = ModelProdSalesCellReader.read(sheet, first, totalMergeStart);
            for (int r = first; r <= last; r++) {
                if (total == null || total.isEmpty()) {
                    break;
                }
                Row row = sheet.getRow(r);
                if (row == null) {
                    row = sheet.createRow(r);
                }
                Cell cell = getOrCreate(row, totalMergeStart);
                String cur = ModelProdSalesCellReader.read(sheet, r, totalMergeStart);
                if (cur == null || cur.isEmpty()) {
                    cell.setCellValue(total);
                }
            }
        }
        if (deptCol >= 0 && deptCol < totalMergeStart) {
            ModelProdSalesSheetBuilder.addMergeQuietly(sheet, first, last, deptCol, deptCol);
        }
        if (totalMergeStart <= fixedEnd) {
            ModelProdSalesSheetBuilder.addMergeQuietly(sheet, first, last, totalMergeStart, fixedEnd);
        }
    }

    private static int findHeaderCol(Sheet sheet, int header0, String name) {
        if (sheet == null || name == null) {
            return -1;
        }
        Row row = sheet.getRow(header0);
        if (row == null) {
            return -1;
        }
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            Cell cell = row.getCell(c);
            if (cell != null && name.equals(cell.getStringCellValue())) {
                return c;
            }
        }
        return -1;
    }

    /** 顶部 Total 区同样插入模块差异 */
    private static void expandTopTotal(XSSFSheet sheet, int catCol, int lastCol) {
        int topModuleOutput = 1 + ModelProdSalesLayout.ITEM_MODULE_OUTPUT;
        insertBlankRowsNoFormulaUpdate(sheet, topModuleOutput, 1);
        writeDiffRow(sheet, topModuleOutput, 1,
                ModelProdSalesLayout.ITEM_LABEL_MODULE_DIFF,
                1 + ModelProdSalesLayout.ITEM_MODULE_CAPACITY,
                1 + ModelProdSalesLayout.ITEM_MODULE_INPUT,
                catCol, lastCol);

        int topModuleInput = 1 + ModelProdSalesLayout.ITEM_MODULE_INPUT;
        insertBlankRowsNoFormulaUpdate(sheet, topModuleInput, 1);
        writeDiffRow(sheet, topModuleInput, 1,
                ModelProdSalesLayout.ITEM_LABEL_OPTICAL_DIFF,
                1 + ModelProdSalesLayout.ITEM_BOTTLENECK_OPTICAL_CAPACITY,
                1 + ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL,
                catCol, lastCol);
    }

    private static void writeDiffRow(Sheet sheet, int row0, int blockStartForFixed,
                                     String label, int minuendRow0, int subtrahendRow0,
                                     int catCol, int lastCol) {
        ModelProdSalesStyles styles = sheet.getWorkbook() instanceof XSSFWorkbook
                ? new ModelProdSalesStyles((XSSFWorkbook) sheet.getWorkbook()) : null;
        Row template = sheet.getRow(Math.max(blockStartForFixed, minuendRow0));
        Row row = sheet.getRow(row0);
        if (row == null) {
            row = sheet.createRow(row0);
        }
        row.setHeightInPoints(18f);

        Row fixedSrc = sheet.getRow(blockStartForFixed);
        if (fixedSrc == null) {
            fixedSrc = template;
        }
        for (int c = 0; c < catCol; c++) {
            Cell src = fixedSrc != null ? fixedSrc.getCell(c) : null;
            Cell dest = getOrCreate(row, c);
            if (styles != null) {
                dest.setCellStyle(styles.blockData(true));
            } else if (src != null && src.getCellStyle() != null) {
                dest.setCellStyle(src.getCellStyle());
            }
            if (src != null) {
                copyCellValue(src, dest);
            }
        }

        Cell cat = getOrCreate(row, catCol);
        cat.setCellValue(label);
        if (styles != null) {
            // 与其它类别行一致（左对齐），勿用 bridgeDiffHeader 桃底居中
            cat.setCellStyle(styles.itemLabel(true));
        } else {
            Cell styleSrc = template != null ? template.getCell(catCol) : null;
            if (styleSrc != null && styleSrc.getCellStyle() != null) {
                cat.setCellStyle(styleSrc.getCellStyle());
            }
        }

        CellStyle numStyle = styles != null ? styles.blockNumeric(true) : null;
        if (numStyle == null && template != null) {
            Cell tc = template.getCell(Math.min(catCol + 1, lastCol));
            if (tc != null) {
                numStyle = tc.getCellStyle();
            }
        }
        int remarkCol = findRemarkCol(sheet);
        for (int c = catCol + 1; c <= lastCol; c++) {
            Cell cell = getOrCreate(row, c);
            // 备注列留空，不写差异减法
            if (c == remarkCol) {
                if (styles != null) {
                    cell.setCellStyle(styles.blockPlain());
                }
                cell.setBlank();
                continue;
            }
            if (styles != null) {
                cell.setCellStyle(styles.periodNumeric(true));
            } else if (numStyle != null) {
                cell.setCellStyle(numStyle);
            }
            String a = ModelProdSalesExcelUtils.cellRef(c, minuendRow0 + 1);
            String b = ModelProdSalesExcelUtils.cellRef(c, subtrahendRow0 + 1);
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, ModelProdSalesExcelFormula.subtractRefsCoerced(a, b));
        }
    }

    /** 第 1 行或主表头上的「备注」列；找不到返回 -1。 */
    private static int findRemarkCol(Sheet sheet) {
        int col = findHeaderCol(sheet, 0, "备注");
        if (col >= 0) {
            return col;
        }
        col = findHeaderCol(sheet, ModelProdSalesLayout.ROW_HEADER - 1, "备注");
        if (col >= 0) {
            return col;
        }
        return findHeaderCol(sheet, ModelProdSalesLayout.groupSummaryHeaderRow0(), "备注");
    }

    private static void copyCellValue(Cell src, Cell dest) {
        if (src == null || dest == null) {
            return;
        }
        CellType t = src.getCellType();
        if (t == CellType.FORMULA) {
            t = src.getCachedFormulaResultType();
        }
        switch (t) {
            case STRING:
                dest.setCellValue(src.getStringCellValue());
                break;
            case NUMERIC:
                dest.setCellValue(src.getNumericCellValue());
                break;
            case BOOLEAN:
                dest.setCellValue(src.getBooleanCellValue());
                break;
            case BLANK:
                dest.setBlank();
                break;
            default:
                break;
        }
    }

    private static int lastDataCol(Sheet sheet) {
        int max = 0;
        int header0 = ModelProdSalesLayout.ROW_HEADER - 1;
        Row header = sheet.getRow(header0);
        if (header != null && header.getLastCellNum() > 0) {
            max = Math.max(max, header.getLastCellNum() - 1);
        }
        Row top = sheet.getRow(0);
        if (top != null && top.getLastCellNum() > 0) {
            max = Math.max(max, top.getLastCellNum() - 1);
        }
        return max;
    }

    /**
     * 集团汇总硬原则：无周；标准八项（含光学产能、模块-产能）月列一律 SUM(各厂别同套同月)；
     * 差异行保留本表减法；Total = SUM(本行各月)。厂别空格由 SUM 自然处理，不做特殊分支。
     * <p>匹配键为 {@code pk:} + 项目信息唯一键。同键多套按从上到下的第几套配对，不把两套都加到最后一套上。</p>
     */
    private static void rewriteAllItemMonthsFromPlants(XSSFSheet group, ModelProdSalesColumnMap cols) {
        if (group == null || cols == null) {
            return;
        }
        XSSFWorkbook wb = group.getWorkbook();
        ModelProdSalesStyles styles = new ModelProdSalesStyles(wb);
        // 同键多套按出现顺序分开，禁止两套都去加最后一套厂别行
        Map<String, List<Map<Integer, List<SheetRowRef>>>> plantsByKeyOcc =
                new LinkedHashMap<String, List<Map<Integer, List<SheetRowRef>>>>();
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null || !ModelProdSalesSummaryModuleRollupSupport.countsAsPlantResultSheet(sheet)) {
                continue;
            }
            Map<String, Integer> seenOnPlant = new LinkedHashMap<String, Integer>();
            for (ModelProdSalesSummaryModuleRollupSupport.SuiteBlock block
                    : ModelProdSalesSummaryModuleRollupSupport.listSuiteBlocks(sheet)) {
                int occ = seenOnPlant.containsKey(block.key) ? seenOnPlant.get(block.key).intValue() : 0;
                seenOnPlant.put(block.key, Integer.valueOf(occ + 1));
                List<Map<Integer, List<SheetRowRef>>> occList = plantsByKeyOcc.get(block.key);
                if (occList == null) {
                    occList = new ArrayList<Map<Integer, List<SheetRowRef>>>();
                    plantsByKeyOcc.put(block.key, occList);
                }
                while (occList.size() <= occ) {
                    occList.add(new LinkedHashMap<Integer, List<SheetRowRef>>());
                }
                Map<Integer, List<SheetRowRef>> byItem = occList.get(occ);
                for (int itemIdx = 0; itemIdx < ModelProdSalesLayout.ITEM_LABELS.length; itemIdx++) {
                    List<SheetRowRef> list = byItem.get(Integer.valueOf(itemIdx));
                    if (list == null) {
                        list = new ArrayList<SheetRowRef>();
                        byItem.put(Integer.valueOf(itemIdx), list);
                    }
                    list.add(new SheetRowRef(sheet.getSheetName(), block.row0 + itemIdx));
                }
            }
        }
        int dataStart = ModelProdSalesLayout.groupSummaryDataStartRow0();
        int groupRows = ModelProdSalesLayout.GROUP_ROWS_PER_BLOCK;
        int last = group.getLastRowNum();
        int nBlocks = last < dataStart ? 0 : (last - dataStart + 1) / groupRows;
        int catCol = ModelProdSalesHeaderCatalog.plantCategoryColIndex();
        if (catCol < 0) {
            catCol = ModelProdSalesLayout.colItem();
        }
        List<Integer> years = cols.getYears();
        String first = ModelProdSalesExcelUtils.colLetterFromIndex(cols.monthStart());
        String lastMonth = ModelProdSalesExcelUtils.colLetterFromIndex(cols.monthEnd());
        Map<String, Integer> seenOnGroup = new LinkedHashMap<String, Integer>();
        for (int b = 0; b < nBlocks; b++) {
            int blockStart = dataStart + b * groupRows;
            String key = "pk:" + productKeyOfRow(group, blockStart);
            int occ = seenOnGroup.containsKey(key) ? seenOnGroup.get(key).intValue() : 0;
            seenOnGroup.put(key, Integer.valueOf(occ + 1));
            List<Map<Integer, List<SheetRowRef>>> occList = plantsByKeyOcc.get(key);
            Map<Integer, List<SheetRowRef>> byItem =
                    occList != null && occ < occList.size() ? occList.get(occ) : null;
            for (int r = 0; r < groupRows; r++) {
                int row0 = blockStart + r;
                String cat = ModelProdSalesCellReader.read(group, row0, catCol);
                if (cat == null) {
                    continue;
                }
                cat = cat.trim();
                int itemIdx = -1;
                for (int i = 0; i < ModelProdSalesLayout.ITEM_LABELS.length; i++) {
                    if (ModelProdSalesLayout.ITEM_LABELS[i].equals(cat)) {
                        itemIdx = i;
                        break;
                    }
                }
                boolean diff = ModelProdSalesLayout.ITEM_LABEL_MODULE_DIFF.equals(cat)
                        || ModelProdSalesLayout.ITEM_LABEL_OPTICAL_DIFF.equals(cat);
                boolean accent = diff || itemIdx >= ModelProdSalesLayout.ITEM_MODULE_INPUT
                        || r >= ModelProdSalesLayout.ITEM_MODULE_INPUT;
                if (itemIdx >= 0 && byItem != null) {
                    List<SheetRowRef> refs = byItem.get(Integer.valueOf(itemIdx));
                    for (int yearIdx = 0; yearIdx < years.size(); yearIdx++) {
                        for (int month = 1; month <= ModelProdSalesLayout.MONTHS_PER_YEAR; month++) {
                            int monthCol = cols.monthCol(yearIdx, month);
                            setPlantMonthSum(group, row0, monthCol, refs, styles, accent);
                        }
                    }
                }
                Row row = group.getRow(row0);
                if (row == null) {
                    row = group.createRow(row0);
                }
                Cell total = getOrCreate(row, cols.bridgeTotalCol());
                total.setCellStyle(styles.blockNumeric(accent));
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                        total, ModelProdSalesExcelFormula.sumMonthRangeCoerced(first, lastMonth, row0 + 1));
            }
        }
    }

    private static void setPlantMonthSum(Sheet group, int row0, int col0, List<SheetRowRef> plantRows,
                                         ModelProdSalesStyles styles, boolean accent) {
        Row row = group.getRow(row0);
        if (row == null) {
            row = group.createRow(row0);
        }
        Cell cell = getOrCreate(row, col0);
        if (styles != null) {
            cell.setCellStyle(styles.periodNumeric(accent));
        }
        if (plantRows == null || plantRows.isEmpty()) {
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, "0");
            return;
        }
        List<String> refs = new ArrayList<String>();
        String col = ModelProdSalesExcelUtils.colLetterFromIndex(col0);
        for (SheetRowRef ref : plantRows) {
            refs.add(quotedSheet(ref.sheetName) + "!" + col + (ref.row0 + 1));
        }
        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                cell, ModelProdSalesExcelFormula.sumRefsCoerced(refs.toArray(new String[0])));
    }

    private static String productKeyOfRow(Sheet sheet, int row0) {
        String[] fixedHeaders = ModelProdSalesHeaderCatalog.plantFixedHeaders();
        Map<String, String> fixed = new LinkedHashMap<String, String>();
        for (int c = 0; c < fixedHeaders.length; c++) {
            String h = fixedHeaders[c];
            if (h == null || h.isEmpty() || ModelProdSalesLayout.isCategoryHeader(h)) {
                continue;
            }
            String v = ModelProdSalesCellReader.read(sheet, row0, c);
            if (v != null && !v.isEmpty()) {
                fixed.put(h, v);
            }
        }
        return ModelProdSalesProductKey.of(fixed);
    }

    private static void addPlantRef(Map<String, List<SheetRowRef>> map, String key,
                                    String sheetName, int row0) {
        List<SheetRowRef> list = map.get(key);
        if (list == null) {
            list = new ArrayList<SheetRowRef>();
            map.put(key, list);
        }
        list.add(new SheetRowRef(sheetName, row0));
    }

    private static String quotedSheet(String name) {
        String n = name == null ? "" : name.replace("'", "''");
        return "'" + n + "'";
    }

    private static final class SheetRowRef {
        final String sheetName;
        final int row0;

        SheetRowRef(String sheetName, int row0) {
            this.sheetName = sheetName;
            this.row0 = row0;
        }
    }

    private static Cell getOrCreate(Row row, int col) {
        Cell cell = row.getCell(col);
        if (cell == null) {
            cell = row.createCell(col);
        }
        return cell;
    }
}
