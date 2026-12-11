package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 再次生成产销：旧分厂表留在原名，这次新写的表改成厂别_2、厂别_3。
 * 新表的「瓶颈投产-物料」周格抄上一张同厂表里的数。项目表合计仍指最新这一张。
 */
public final class ModelProdSalesPlantSheetCarry {

    private ModelProdSalesPlantSheetCarry() {
    }

    public static boolean carry(Workbook fresh, Workbook previous) {
        if (fresh == null || previous == null) {
            return false;
        }
        List<String> freshNames = sheetNames(fresh);
        boolean changed = false;
        for (int i = 0; i < freshNames.size(); i++) {
            String name = freshNames.get(i);
            String base = baseName(name);
            if (base == null || !name.equals(base)) {
                continue;
            }
            String sourceName = latestOf(previous, base);
            if (sourceName == null) {
                continue;
            }
            String next = nextFree(base, fresh, previous);
            if (next == null || next.equals(name)) {
                continue;
            }
            renameAndRetarget(fresh, name, next);
            copyMissingFamily(previous, fresh, base);
            copyBottleneckWeeks(fresh.getSheet(next), previous.getSheet(sourceName));
            int at = fresh.getSheetIndex(next);
            if (fresh.getSheet(base) != null && at >= 0) {
                fresh.setSheetOrder(base, at);
            }
            changed = true;
        }
        return changed;
    }

    static String baseName(String name) {
        if (name == null) {
            return null;
        }
        String trimmed = name.trim();
        if (trimmed.isEmpty() || ModelProdSalesConstants.isPublicSheetSlot(trimmed)) {
            return null;
        }
        int p = trimmed.lastIndexOf('_');
        if (p > 0 && trimmed.substring(p + 1).matches("\\d+")) {
            String head = trimmed.substring(0, p);
            if (isPlantBase(head)) {
                return head;
            }
        }
        if (isPlantBase(trimmed)) {
            return trimmed;
        }
        return null;
    }

    static int copyBottleneckWeeks(Sheet dest, Sheet src) {
        if (dest == null || src == null) {
            return 0;
        }
        Map<String, Integer> srcBlocks = blocksByKey(src);
        Map<String, Integer> seen = new HashMap<String, Integer>();
        int header0 = ModelProdSalesLayout.rowHeader() - 1;
        int[] destWeeks = weekColumns(dest, header0);
        int[] srcWeeks = weekColumns(src, header0);
        int copied = 0;
        int span = ModelProdSalesLayout.blockRows(dest.getSheetName());
        for (ModelProdSalesSummaryModuleRollupSupport.SuiteBlock block
                : ModelProdSalesSummaryModuleRollupSupport.listSuiteBlocks(dest)) {
            int occ = seen.containsKey(block.key) ? seen.get(block.key).intValue() + 1 : 1;
            seen.put(block.key, Integer.valueOf(occ));
            Integer srcStart = srcBlocks.get(block.key + "\0" + occ);
            if (srcStart == null) {
                continue;
            }
            int destBn = bottleneckRow(dest, block.row0, span);
            int srcBn = bottleneckRow(src, srcStart.intValue(), span);
            if (destBn < 0 || srcBn < 0) {
                continue;
            }
            for (int w = 0; w < destWeeks.length; w++) {
                int srcCol = weekColumn(src, header0, srcWeeks, weekKey(read(dest, header0, destWeeks[w])));
                if (srcCol < 0) {
                    continue;
                }
                Double value = numeric(cell(src, srcBn, srcCol));
                if (value == null) {
                    continue;
                }
                putNumber(dest, destBn, destWeeks[w], value.doubleValue());
                copied++;
            }
        }
        return copied;
    }

    private static boolean isPlantBase(String name) {
        return ModelProdSalesConstants.isPlantOutputSheetName(name)
                || ModelProdSalesConstants.isActivePlantSheetName(name);
    }

    private static String latestOf(Workbook wb, String base) {
        String best = null;
        int bestN = -1;
        for (String name : sheetNames(wb)) {
            if (!base.equals(baseName(name))) {
                continue;
            }
            int n = suffix(name, base);
            if (best == null || n > bestN) {
                best = name;
                bestN = n;
            }
        }
        return best;
    }

    private static int suffix(String name, String base) {
        if (name.equals(base)) {
            return 0;
        }
        int p = name.lastIndexOf('_');
        if (p < 0) {
            return 0;
        }
        try {
            return Integer.parseInt(name.substring(p + 1));
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    private static String nextFree(String base, Workbook fresh, Workbook previous) {
        Map<String, Boolean> used = new HashMap<String, Boolean>();
        for (String name : sheetNames(fresh)) {
            used.put(name, Boolean.TRUE);
        }
        for (String name : sheetNames(previous)) {
            used.put(name, Boolean.TRUE);
        }
        for (int n = 2; n <= 50; n++) {
            String candidate = base + "_" + n;
            if (!used.containsKey(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    private static void renameAndRetarget(Workbook wb, String from, String to) {
        int index = wb.getSheetIndex(from);
        if (index < 0) {
            return;
        }
        String fromToken = "'" + from.replace("'", "''") + "'!";
        String toToken = "'" + to.replace("'", "''") + "'!";
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            retarget(wb.getSheetAt(i), fromToken, toToken);
        }
        wb.setSheetName(index, to);
    }

    private static void retarget(Sheet sheet, String fromToken, String toToken) {
        if (sheet == null) {
            return;
        }
        int last = sheet.getLastRowNum();
        for (int r = 0; r <= last; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            short n = row.getLastCellNum();
            for (int c = 0; c < n; c++) {
                Cell cell = row.getCell(c);
                if (cell == null || cell.getCellType() != CellType.FORMULA) {
                    continue;
                }
                String formula = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(cell);
                if (formula == null || !formula.contains(fromToken)) {
                    continue;
                }
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                        cell, formula.replace(fromToken, toToken));
            }
        }
    }

    private static void copyMissingFamily(Workbook srcWb, Workbook destWb, String base) {
        for (String name : sheetNames(srcWb)) {
            if (!base.equals(baseName(name)) || destWb.getSheet(name) != null) {
                continue;
            }
            Sheet src = srcWb.getSheet(name);
            Sheet dest = destWb.createSheet(name);
            copySheet(src, dest);
        }
    }

    private static void copySheet(Sheet src, Sheet dest) {
        int width = 0;
        int lastRow = src.getLastRowNum();
        for (int r = 0; r <= lastRow; r++) {
            Row srcRow = src.getRow(r);
            if (srcRow == null) {
                continue;
            }
            Row destRow = dest.createRow(r);
            destRow.setHeight(srcRow.getHeight());
            short last = srcRow.getLastCellNum();
            if (last > width) {
                width = last;
            }
            for (int c = 0; c < last; c++) {
                Cell srcCell = srcRow.getCell(c);
                if (srcCell == null || srcCell.getCellType() == CellType.BLANK) {
                    continue;
                }
                Cell destCell = destRow.createCell(c);
                CellStyle style = dest.getWorkbook().createCellStyle();
                style.cloneStyleFrom(srcCell.getCellStyle());
                destCell.setCellStyle(style);
                if (srcCell.getCellType() == CellType.FORMULA) {
                    String formula = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(srcCell);
                    if (formula != null && !formula.isEmpty()) {
                        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(destCell, formula);
                    }
                } else if (srcCell.getCellType() == CellType.NUMERIC) {
                    destCell.setCellValue(srcCell.getNumericCellValue());
                } else if (srcCell.getCellType() == CellType.BOOLEAN) {
                    destCell.setCellValue(srcCell.getBooleanCellValue());
                } else if (srcCell.getCellType() == CellType.STRING) {
                    destCell.setCellValue(srcCell.getStringCellValue());
                }
            }
        }
        for (int c = 0; c < width; c++) {
            dest.setColumnWidth(c, src.getColumnWidth(c));
        }
        for (int i = 0; i < src.getNumMergedRegions(); i++) {
            CellRangeAddress region = src.getMergedRegion(i);
            dest.addMergedRegion(new CellRangeAddress(
                    region.getFirstRow(), region.getLastRow(),
                    region.getFirstColumn(), region.getLastColumn()));
        }
    }

    private static Map<String, Integer> blocksByKey(Sheet sheet) {
        Map<String, Integer> out = new LinkedHashMap<String, Integer>();
        Map<String, Integer> seen = new HashMap<String, Integer>();
        for (ModelProdSalesSummaryModuleRollupSupport.SuiteBlock block
                : ModelProdSalesSummaryModuleRollupSupport.listSuiteBlocks(sheet)) {
            int occ = seen.containsKey(block.key) ? seen.get(block.key).intValue() + 1 : 1;
            seen.put(block.key, Integer.valueOf(occ));
            out.put(block.key + "\0" + occ, Integer.valueOf(block.row0));
        }
        return out;
    }

    private static int bottleneckRow(Sheet sheet, int start0, int span) {
        int cat = com.poi.modelprodsales.ModelProdSalesHeaderCatalog.plantCategoryColIndex();
        int end = start0 + Math.max(span, 1) - 1;
        for (int r = start0; r <= end; r++) {
            if ("瓶颈投产-物料".equals(read(sheet, r, cat).trim())) {
                return r;
            }
        }
        return -1;
    }

    private static int[] weekColumns(Sheet sheet, int header0) {
        List<Integer> cols = new ArrayList<Integer>();
        Row header = sheet.getRow(header0);
        if (header == null) {
            return new int[0];
        }
        short last = header.getLastCellNum();
        for (int c = 0; c < last; c++) {
            if (ModelProdSalesProjectBottleneckRollupSupport.isWeekLabel(read(sheet, header0, c))) {
                cols.add(Integer.valueOf(c));
            }
        }
        int[] out = new int[cols.size()];
        for (int i = 0; i < cols.size(); i++) {
            out[i] = cols.get(i).intValue();
        }
        return out;
    }

    private static int weekColumn(Sheet sheet, int header0, int[] weeks, String key) {
        if (key == null || key.isEmpty()) {
            return -1;
        }
        for (int col : weeks) {
            if (key.equals(weekKey(read(sheet, header0, col)))) {
                return col;
            }
        }
        return -1;
    }

    private static String weekKey(String text) {
        return ModelProdSalesMacroSuiteWeekFormula.weekKey(text);
    }

    private static Double numeric(Cell cell) {
        if (cell == null) {
            return null;
        }
        try {
            if (cell.getCellType() == CellType.NUMERIC) {
                return Double.valueOf(cell.getNumericCellValue());
            }
            if (cell.getCellType() == CellType.FORMULA
                    && cell.getCachedFormulaResultType() == CellType.NUMERIC) {
                return Double.valueOf(cell.getNumericCellValue());
            }
        } catch (RuntimeException ex) {
            return null;
        }
        return null;
    }

    private static void putNumber(Sheet sheet, int row0, int col0, double value) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            row = sheet.createRow(row0);
        }
        Cell cell = row.getCell(col0);
        if (cell == null) {
            cell = row.createCell(col0);
        }
        CellStyle style = cell.getCellStyle();
        cell.setBlank();
        cell.setCellValue(value);
        if (style != null) {
            cell.setCellStyle(style);
        }
    }

    private static Cell cell(Sheet sheet, int row0, int col0) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            return null;
        }
        return row.getCell(col0);
    }

    private static String read(Sheet sheet, int row0, int col0) {
        String text = ModelProdSalesCellReader.read(sheet, row0, col0);
        return text == null ? "" : text;
    }

    private static List<String> sheetNames(Workbook wb) {
        List<String> names = new ArrayList<String>();
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            names.add(wb.getSheetName(i));
        }
        return names;
    }
}
