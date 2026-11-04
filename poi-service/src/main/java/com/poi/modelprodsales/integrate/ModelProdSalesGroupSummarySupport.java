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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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

        dest.setAutoFilter(new CellRangeAddress(newHeader0, Math.max(newHeader0, newLast), 0, lastCol));

        remMergeAfterExpand((XSSFSheet) dest, nBlocks, catCol);

        // clone + 插行后列大纲会丢/脏：按当前锚点重建组合（近窗周随月版本折叠）
        YearMonth anchor = ModelProdSalesLayout.periodAnchor();
        List<Integer> years = ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(anchor);
        ModelProdSalesColumnMap cols = new ModelProdSalesColumnMap(years, anchor);
        ModelProdSalesColumnGrouping.applyForGroupSummary(dest, cols);
        repaintBordersLikeSummary((XSSFSheet) dest, cols, nBlocks, catCol);

        if (log != null) {
            log.info("已生成「" + ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME + "」：套数 "
                    + nBlocks + "（每套 +" + ModelProdSalesLayout.ITEM_LABEL_OPTICAL_DIFF
                    + " / " + ModelProdSalesLayout.ITEM_LABEL_MODULE_DIFF + "）");
        }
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
        int lastCol = Math.max(catCol, cols.totalCols() - 1);
        for (int r = blockStart; r <= blockEnd; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = 0; c <= lastCol; c++) {
                boolean period = (c >= cols.monthStart() && c <= cols.monthEnd())
                        || (c >= cols.weekStart() && c <= cols.weekEnd());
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

    private static Cell getOrCreate(Row row, int col) {
        Cell cell = row.getCell(col);
        if (cell == null) {
            cell = row.createCell(col);
        }
        return cell;
    }
}
