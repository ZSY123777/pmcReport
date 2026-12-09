package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderNames;
import com.poi.modelprodsales.ModelProdSalesPoiBootstrap;
import com.poi.modelprodsales.ModelProdSalesProdSalesDataSupport;
import com.poi.modelprodsales.ModelProdSalesWorkbookFinish;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * 生成、拆分、汇总、下月读到旧产销表时，把厂别页签、表头、上部 Total 行位改成当前配置。
 * 列字母、页签名、行号跟着改。不覆盖 5001 和其他公共坑位。手填的数字和文字只搬家。
 */
public final class ModelProdSalesLegacyConfigAlignSupport {

    private ModelProdSalesLegacyConfigAlignSupport() {
    }

    /**
     * @param splitScope 为真时表头和上部行位只动项目、集团汇总、当前配置厂别
     * @param refreshTop 为真时按当前上部类别重写数量、对账和返修
     * @return 改过的表张数；上部重写也算
     */
    public static int align(Workbook wb, boolean splitScope, boolean refreshTop) {
        if (wb == null) {
            return 0;
        }
        // 先改页签，拆分范围才能按当前厂别认表。新旧两张都在时只改公式指向。
        String namesBefore = sheetNames(wb);
        boolean bothPresent = bothPlantSheetsPresent(wb);
        ModelProdSalesPlantSheetRenameSupport.apply(wb);
        ModelProdSalesPlantSheetRenameSupport.retargetWhenBothPresent(wb);
        int changed = (!namesBefore.equals(sheetNames(wb)) || bothPresent) ? 1 : 0;
        changed += ModelProdSalesHeaderLayoutMigrator.apply(wb, splitScope);
        changed += shiftTopRows(wb, splitScope);
        if (refreshTop) {
            changed += refreshTop(wb, splitScope);
        }
        return changed;
    }

    /** 写出对齐后的字节。没有改动时仍返回原字节，避免无故重打包。 */
    public static byte[] alignBytes(byte[] source, boolean splitScope, boolean refreshTop, YearMonth period)
            throws Exception {
        if (source == null || source.length == 0) {
            return source;
        }
        YearMonth previous = ModelProdSalesLayout.periodAnchor();
        if (period != null) {
            ModelProdSalesLayout.setPeriodAnchor(period);
        }
        try (Workbook workbook = ModelProdSalesPoiBootstrap.openWorkbook(source, "旧配置对齐")) {
            if (align(workbook, splitScope, refreshTop) == 0) {
                return source;
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            ModelProdSalesWorkbookFinish.writeValues(workbook, bos);
            return bos.toByteArray();
        } finally {
            if (previous != null) {
                ModelProdSalesLayout.setPeriodAnchor(previous);
            } else if (period != null) {
                ModelProdSalesLayout.clearPeriodAnchor();
            }
        }
    }

    /**
     * 上部块变高则把表头和数据区下移，变矮则删掉多出的上部行。
     * 插删都不走 shiftRows，公式行号按原文改，避免 LET 被解析成 #REF!。
     */
    static int shiftTopRows(Workbook wb, boolean splitScope) {
        if (wb == null) {
            return 0;
        }
        int changed = 0;
        int target = ModelProdSalesLayout.rowHeader() - 1;
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null || !shiftsTop(sheet, splitScope)) {
                continue;
            }
            int found = findRealHeader(sheet);
            if (found < 0 || found == target) {
                continue;
            }
            if (found < target) {
                insertRows(sheet, found, target - found);
            } else {
                List<int[]> cut = new ArrayList<int[]>();
                cut.add(new int[] { target, found - 1 });
                ModelProdSalesSheetRowDelete.deleteRanges(wb, sheet, cut);
            }
            changed++;
        }
        return changed;
    }

    /** 行位已经对上当前表头时，重写上部数量、对账和返修。对不上的表跳过，避免盖住数据套。 */
    public static int refreshTop(Workbook wb, boolean splitScope) {
        if (!(wb instanceof XSSFWorkbook)) {
            return 0;
        }
        XSSFWorkbook xssf = (XSSFWorkbook) wb;
        YearMonth anchor = ModelProdSalesLayout.periodAnchor();
        if (anchor == null) {
            anchor = YearMonth.now();
        }
        List<Integer> years = yearsOnSheets(xssf);
        if (years.isEmpty()) {
            years = ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(anchor);
        }
        ModelProdSalesColumnMap cols = new ModelProdSalesColumnMap(years, anchor);
        ModelProdSalesStyles styles = new ModelProdSalesStyles(xssf);
        int target = ModelProdSalesLayout.rowHeader() - 1;
        int dataStart0 = ModelProdSalesLayout.rowDataStart() - 1;
        int changed = 0;
        for (int i = 0; i < xssf.getNumberOfSheets(); i++) {
            Sheet sheet = xssf.getSheetAt(i);
            if (sheet == null || !shiftsTop(sheet, splitScope)) {
                continue;
            }
            int found = findRealHeader(sheet);
            if (found != target) {
                continue;
            }
            int lastData0 = sheet.getLastRowNum();
            if (lastData0 < dataStart0) {
                lastData0 = dataStart0 - 1;
            }
            try {
                ModelProdSalesSheetTopTotalSupport.writeTopTotal(
                        sheet, cols, styles, lastData0, sheet.getSheetName());
                changed++;
            } catch (RuntimeException ignored) {
                // 单表上部写失败不挡其余表
            }
        }
        if (changed > 0) {
            try {
                ModelProdSalesSheetBalanceSupport.applyWorkbook(wb, splitScope);
            } catch (RuntimeException ignored) {
                // 对账失败时上部数量已经按当前类别写过
            }
        }
        return changed;
    }

    private static String sheetNames(Workbook wb) {
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            if (i > 0) {
                names.append('\n');
            }
            names.append(wb.getSheetName(i));
        }
        return names.toString();
    }

    /** 旧页签和新页签同时在时，公式还要改指向，不能因为页签名没变就当成没改。 */
    private static boolean bothPlantSheetsPresent(Workbook wb) {
        java.util.Map<String, String> former = com.poi.modelprodsales.ModelProdSalesPlantConfigSupport.formerToCurrent();
        if (former == null || former.isEmpty()) {
            return false;
        }
        for (java.util.Map.Entry<String, String> entry : former.entrySet()) {
            String oldName = entry.getKey() == null ? "" : entry.getKey().trim();
            String newName = entry.getValue() == null ? "" : entry.getValue().trim();
            if (oldName.isEmpty() || newName.isEmpty() || oldName.equals(newName)) {
                continue;
            }
            if (wb.getSheet(oldName) != null && wb.getSheet(newName) != null) {
                return true;
            }
        }
        return false;
    }

    /** 分厂、汇总、集团汇总才有上部 Total。项目表不挪行。拆分范围不含「汇总」。 */
    private static boolean shiftsTop(Sheet sheet, boolean splitScope) {
        String name = sheet.getSheetName();
        if (name == null) {
            return false;
        }
        if (ModelProdSalesConstants.isPublicTailSheet(name)
                || ModelProdSalesConstants.isPublicSheetSlot(name)
                || ModelProdSalesConstants.isProjectSummarySheetName(name)) {
            return false;
        }
        if (splitScope) {
            return ModelProdSalesConstants.isGroupSummarySheetName(name)
                    || ModelProdSalesConstants.isActivePlantSheetName(name);
        }
        return ModelProdSalesConstants.isSummarySheetName(name)
                || ModelProdSalesConstants.isGroupSummarySheetName(name)
                || ModelProdSalesConstants.isPlantOutputSheetName(name)
                || ModelProdSalesSummaryModuleRollupSupport.countsAsPlantResultSheet(sheet);
    }

    /** 按表头上的月份列决定年份窗口，避免下月锚点换年后写到不存在的列。 */
    private static List<Integer> yearsOnSheets(Workbook wb) {
        LinkedHashSet<Integer> years = new LinkedHashSet<Integer>();
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null || !shiftsTop(sheet, false)) {
                continue;
            }
            int header = findRealHeader(sheet);
            if (header < 0) {
                continue;
            }
            Row row = sheet.getRow(header);
            if (row == null) {
                continue;
            }
            short last = row.getLastCellNum();
            for (int c = 0; c < last; c++) {
                String text = ModelProdSalesCellReader.read(sheet, header, c);
                if (text != null && text.matches("\\d{4}-\\d{2}")) {
                    years.add(Integer.valueOf(Integer.parseInt(text.substring(0, 4))));
                }
            }
            if (!years.isEmpty()) {
                break;
            }
        }
        return new ArrayList<Integer>(years);
    }

    /** 最后一行同时有「部门」和「类别」的才是表头。第 1 行副本更靠上，不拿它当表头。 */
    static int findRealHeader(Sheet sheet) {
        if (sheet == null) {
            return -1;
        }
        int last = Math.min(sheet.getLastRowNum(), 400);
        int found = -1;
        for (int r = 0; r <= last; r++) {
            if (isHeaderRow(sheet, r)) {
                found = r;
            }
        }
        return found;
    }

    private static boolean isHeaderRow(Sheet sheet, int row) {
        return hasHeader(sheet, row, "部门") && hasHeader(sheet, row, "类别");
    }

    private static boolean hasHeader(Sheet sheet, int row, String name) {
        Row line = sheet.getRow(row);
        if (line == null) {
            return false;
        }
        short last = line.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String text = ModelProdSalesCellReader.read(sheet, row, c);
            if (ModelProdSalesHeaderNames.same(name, text)) {
                return true;
            }
        }
        return false;
    }

    private static void insertRows(Sheet sheet, int insertAt, int count) {
        if (count <= 0 || insertAt < 0) {
            return;
        }
        ModelProdSalesFormulaRowShift.rewriteInsertedRows(
                sheet.getWorkbook(), sheet.getSheetName(), insertAt, count);
        int last = sheet.getLastRowNum();
        for (int r = last; r >= insertAt; r--) {
            Row src = sheet.getRow(r);
            Row existing = sheet.getRow(r + count);
            if (existing != null) {
                sheet.removeRow(existing);
            }
            if (src == null) {
                continue;
            }
            Row dest = sheet.createRow(r + count);
            dest.setHeight(src.getHeight());
            short lastCell = src.getLastCellNum();
            for (int c = 0; c < lastCell; c++) {
                Cell old = src.getCell(c);
                if (old == null) {
                    continue;
                }
                copyCell(old, dest.createCell(c));
            }
            sheet.removeRow(src);
        }
        shiftMergesDown(sheet, insertAt, count);
    }

    private static void copyCell(Cell from, Cell to) {
        to.setCellStyle(from.getCellStyle());
        CellType type = from.getCellType();
        if (type == CellType.FORMULA) {
            try {
                String formula = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(from);
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(to, formula);
            } catch (RuntimeException ex) {
                to.setBlank();
            }
        } else if (type == CellType.NUMERIC) {
            to.setCellValue(from.getNumericCellValue());
        } else if (type == CellType.BOOLEAN) {
            to.setCellValue(from.getBooleanCellValue());
        } else if (type == CellType.STRING) {
            to.setCellValue(from.getStringCellValue());
        } else if (type == CellType.BLANK) {
            to.setBlank();
        }
    }

    private static void shiftMergesDown(Sheet sheet, int insertAt, int count) {
        List<CellRangeAddress> next = new ArrayList<CellRangeAddress>();
        for (int i = sheet.getNumMergedRegions() - 1; i >= 0; i--) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            sheet.removeMergedRegion(i);
            if (region == null) {
                continue;
            }
            int first = region.getFirstRow();
            int end = region.getLastRow();
            if (end < insertAt) {
                next.add(region);
            } else if (first >= insertAt) {
                next.add(new CellRangeAddress(
                        first + count, end + count, region.getFirstColumn(), region.getLastColumn()));
            } else {
                next.add(new CellRangeAddress(
                        first, end + count, region.getFirstColumn(), region.getLastColumn()));
            }
        }
        for (int i = 0; i < next.size(); i++) {
            CellRangeAddress region = next.get(i);
            ModelProdSalesSheetBuilder.addMergeUnchecked(sheet, region.getFirstRow(), region.getLastRow(),
                    region.getFirstColumn(), region.getLastColumn());
        }
    }
}
