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
 * 「集团汇总」：完整复制「汇总」后，每套插入两行差异类别。
 * <ul>
 *   <li>投产-光学差异 = 瓶颈投产-光学产能 − 瓶颈投产-物料</li>
 *   <li>投产-模块差异 = 模块-产能 − 模块投入</li>
 * </ul>
 * 差异公式为相对引用（无 {@code $}），便于横向复制。
 */
public final class ModelProdSalesGroupSummarySupport {

    private ModelProdSalesGroupSummarySupport() {
    }

    public static void buildFromSummary(XSSFWorkbook wb, ModelProdSalesIntegrateLog log) {
        if (wb == null) {
            return;
        }
        String summaryName = ModelProdSalesConstants.findSummarySheetName(wb);
        if (summaryName == null) {
            return;
        }
        int srcIdx = wb.getSheetIndex(summaryName);
        if (srcIdx < 0) {
            return;
        }
        int existing = wb.getSheetIndex(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
        if (existing >= 0) {
            wb.removeSheetAt(existing);
            srcIdx = wb.getSheetIndex(summaryName);
            if (srcIdx < 0) {
                return;
            }
        }
        Sheet dest = wb.cloneSheet(srcIdx);
        int destIdx = wb.getSheetIndex(dest);
        wb.setSheetName(destIdx, ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);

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

        // 自下而上扩套，避免前面块起点漂移
        for (int b = nBlocks - 1; b >= 0; b--) {
            int blockStart = dataStart0 + b * ModelProdSalesLayout.ROWS_PER_BLOCK;
            expandOneBlock((XSSFSheet) dest, blockStart, catCol, lastCol);
        }

        // 顶部 Total：同样插入两行差异类别（会把周分组/表头/数据整体下移 2 行）
        expandTopTotal((XSSFSheet) dest, catCol, lastCol);

        int newWeekGroup0 = ModelProdSalesLayout.groupSummaryWeekGroupRow0();
        int newHeader0 = ModelProdSalesLayout.groupSummaryHeaderRow0();
        int newLast = dest.getLastRowNum();

        remMergeAfterExpand((XSSFSheet) dest, nBlocks, catCol);

        // clone + 插行后列大纲会丢/脏：按当前锚点重建组合（历史月可折叠 +/-）
        YearMonth anchor = ModelProdSalesLayout.periodAnchor();
        if (anchor == null) {
            anchor = YearMonth.now();
        }
        List<Integer> years = ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(anchor);
        ModelProdSalesColumnMap cols = new ModelProdSalesColumnMap(years, anchor);
        // 筛选只到备注列（桥接末），不含周列
        dest.setAutoFilter(new CellRangeAddress(
                newHeader0, Math.max(newHeader0, newLast), 0, cols.bridgeEnd()));
        finalizeAfterExpand((XSSFSheet) dest, cols, catCol, nBlocks);

        if (log != null) {
            log.info("已生成「" + ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME + "」：套数 "
                    + nBlocks + "（每套 +" + ModelProdSalesLayout.ITEM_LABEL_OPTICAL_DIFF
                    + " / " + ModelProdSalesLayout.ITEM_LABEL_MODULE_DIFF
                    + "；仅月度表头；Total 已按扩套后范围重写）");
        }
    }

    /**
     * 叠表/生成后整理「集团汇总」：只要月度、重写 Total 行范围、库存列 SUM、月视图。
     * 公式版与数据版均保留活公式（与「汇总」一致）。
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
        repaintBordersLikeSummary(dest, cols, nBlocks, catCol);
        // 销售预测月列：克隆自「汇总」时是本行周相加；周列清掉后月会变成 0。改为 SUM(各厂别同套的月)。
        rewriteSalesForecastMonthsFromPlants(dest, cols);
        dest.setDisplayGuts(true);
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
        }
    }

    /** 顶部 Total 10 行类别（含两行差异），顺序与数据套一致。 */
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
        if (cols.weekCount() > 0) {
            ModelProdSalesPeriodBorderPainter.paint(sheet, styles, blockStart, blockEnd,
                    cols.weekStart(), cols.weekEnd());
        }
    }

    /**
     * 在 8 行套内插入两行（自下而上）：
     * …产能 | 光学差异 | 投入 | 模块产能 | 模块差异 | 产出
     */
    private static void expandOneBlock(XSSFSheet sheet, int blockStart, int catCol, int lastCol) {
        int last = sheet.getLastRowNum();
        // 先在「模块产出」前插入「投产-模块差异」
        int moduleOutputRow = blockStart + ModelProdSalesLayout.ITEM_MODULE_OUTPUT;
        sheet.shiftRows(moduleOutputRow, last, 1, true, false);
        int moduleDiffRow = moduleOutputRow;
        int moduleInputRow = blockStart + ModelProdSalesLayout.ITEM_MODULE_INPUT;
        int moduleCapRow = blockStart + ModelProdSalesLayout.ITEM_MODULE_CAPACITY;
        writeDiffRow(sheet, moduleDiffRow, blockStart,
                ModelProdSalesLayout.ITEM_LABEL_MODULE_DIFF,
                moduleCapRow, moduleInputRow, catCol, lastCol);

        last = sheet.getLastRowNum();
        // 再在「模块投入」前插入「投产-光学差异」
        int moduleInputNow = blockStart + ModelProdSalesLayout.ITEM_MODULE_INPUT;
        sheet.shiftRows(moduleInputNow, last, 1, true, false);
        int opticalDiffRow = moduleInputNow;
        int materialRow = blockStart + ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL;
        int opticalCapRow = blockStart + ModelProdSalesLayout.ITEM_BOTTLENECK_OPTICAL_CAPACITY;
        writeDiffRow(sheet, opticalDiffRow, blockStart,
                ModelProdSalesLayout.ITEM_LABEL_OPTICAL_DIFF,
                opticalCapRow, materialRow, catCol, lastCol);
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

    /** 顶部 Total 区（原 Excel 2～9）同样插入两行差异 */
    private static void expandTopTotal(XSSFSheet sheet, int catCol, int lastCol) {
        int last = sheet.getLastRowNum();
        int topModuleOutput = 1 + ModelProdSalesLayout.ITEM_MODULE_OUTPUT;
        sheet.shiftRows(topModuleOutput, last, 1, true, false);
        writeDiffRow(sheet, topModuleOutput, 1,
                ModelProdSalesLayout.ITEM_LABEL_MODULE_DIFF,
                1 + ModelProdSalesLayout.ITEM_MODULE_CAPACITY,
                1 + ModelProdSalesLayout.ITEM_MODULE_INPUT,
                catCol, lastCol);

        last = sheet.getLastRowNum();
        int topModuleInput = 1 + ModelProdSalesLayout.ITEM_MODULE_INPUT;
        sheet.shiftRows(topModuleInput, last, 1, true, false);
        writeDiffRow(sheet, topModuleInput, 1,
                ModelProdSalesLayout.ITEM_LABEL_OPTICAL_DIFF,
                1 + ModelProdSalesLayout.ITEM_BOTTLENECK_OPTICAL_CAPACITY,
                1 + ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL,
                catCol, lastCol);
    }

    private static void writeDiffRow(Sheet sheet, int row0, int blockStartForFixed,
                                     String label, int minuendRow0, int subtrahendRow0,
                                     int catCol, int lastCol) {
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
            if (src != null) {
                if (src.getCellStyle() != null) {
                    dest.setCellStyle(src.getCellStyle());
                }
                copyCellValue(src, dest);
            }
        }

        Cell cat = getOrCreate(row, catCol);
        cat.setCellValue(label);
        Cell styleSrc = template != null ? template.getCell(catCol) : null;
        if (styleSrc != null && styleSrc.getCellStyle() != null) {
            cat.setCellStyle(styleSrc.getCellStyle());
        }

        CellStyle numStyle = null;
        if (template != null) {
            Cell tc = template.getCell(Math.min(catCol + 1, lastCol));
            if (tc != null) {
                numStyle = tc.getCellStyle();
            }
        }
        for (int c = catCol + 1; c <= lastCol; c++) {
            Cell cell = getOrCreate(row, c);
            if (numStyle != null) {
                cell.setCellStyle(numStyle);
            }
            String a = ModelProdSalesExcelUtils.cellRef(c, minuendRow0 + 1);
            String b = ModelProdSalesExcelUtils.cellRef(c, subtrahendRow0 + 1);
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, ModelProdSalesExcelFormula.subtractRefsCoerced(a, b));
        }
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
     * 集团汇总「销售预测」月列 = SUM(各厂别同套的月)。
     * Total 仍是本行月列之和，这样顶部 SUMIF 和 Total 都跟厂别月走，不再跟已删除的周列。
     */
    private static void rewriteSalesForecastMonthsFromPlants(XSSFSheet group, ModelProdSalesColumnMap cols) {
        if (group == null || cols == null) {
            return;
        }
        XSSFWorkbook wb = group.getWorkbook();
        Map<String, List<SheetRowRef>> plantsByKey = new LinkedHashMap<String, List<SheetRowRef>>();
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null || !ModelProdSalesConstants.isPlantOutputSheetName(sheet.getSheetName())) {
                continue;
            }
            Map<String, Integer> blocks = ModelProdSalesSummaryModuleRollupSupport.scanSuiteBlockStarts(sheet);
            for (Map.Entry<String, Integer> e : blocks.entrySet()) {
                addPlantRef(plantsByKey, e.getKey(), sheet.getSheetName(),
                        e.getValue().intValue() + ModelProdSalesLayout.ITEM_SALES_FORECAST);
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
        for (int b = 0; b < nBlocks; b++) {
            int salesRow = dataStart + b * groupRows;
            String cat = ModelProdSalesCellReader.read(group, salesRow, catCol);
            if (cat == null || !ModelProdSalesLayout.ITEM_LABELS[0].equals(cat.trim())) {
                continue;
            }
            String key = "pk:" + productKeyOfRow(group, salesRow);
            List<SheetRowRef> refs = plantsByKey.get(key);
            for (int yearIdx = 0; yearIdx < years.size(); yearIdx++) {
                for (int month = 1; month <= ModelProdSalesLayout.MONTHS_PER_YEAR; month++) {
                    int monthCol = cols.monthCol(yearIdx, month);
                    setPlantMonthSum(group, salesRow, monthCol, refs);
                }
            }
            Row row = group.getRow(salesRow);
            if (row == null) {
                row = group.createRow(salesRow);
            }
            Cell total = getOrCreate(row, cols.bridgeTotalCol());
            String first = ModelProdSalesExcelUtils.colLetterFromIndex(cols.monthStart());
            String lastMonth = ModelProdSalesExcelUtils.colLetterFromIndex(cols.monthEnd());
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                    total, ModelProdSalesExcelFormula.sumMonthRangeCoerced(first, lastMonth, salesRow + 1));
        }
    }

    private static void setPlantMonthSum(Sheet group, int row0, int col0, List<SheetRowRef> plantRows) {
        Row row = group.getRow(row0);
        if (row == null) {
            row = group.createRow(row0);
        }
        Cell cell = getOrCreate(row, col0);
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
