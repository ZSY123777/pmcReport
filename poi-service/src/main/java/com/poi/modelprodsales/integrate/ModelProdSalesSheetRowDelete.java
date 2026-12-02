package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCell;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTRow;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTSheetData;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * 一次删掉若干行，并改公式原文。
 * 不调用 {@link Sheet#shiftRows}，那个方法会用 FormulaParser 把整本里的 LET 公式逐格解析。
 */
final class ModelProdSalesSheetRowDelete {

    private ModelProdSalesSheetRowDelete() {
    }

    static void deleteRanges(Workbook wb, Sheet sheet, List<int[]> ranges) {
        deleteRanges(wb, sheet, ranges, null);
    }

    /** formulaSheets 非空时，只改这些表上的公式，其他表不动。 */
    static void deleteRanges(Workbook wb, Sheet sheet, List<int[]> ranges,
                             java.util.function.Predicate<String> formulaSheets) {
        if (wb == null || sheet == null || ranges == null || ranges.isEmpty()) {
            return;
        }
        int last = sheet.getLastRowNum();
        if (last < 0) {
            return;
        }
        boolean[] drop = new boolean[last + 1];
        int deleted = 0;
        for (int[] span : ranges) {
            if (span == null || span.length < 2 || span[1] < span[0]) {
                continue;
            }
            int from = Math.max(0, span[0]);
            int to = Math.min(last, span[1]);
            for (int r = from; r <= to; r++) {
                if (!drop[r]) {
                    drop[r] = true;
                    deleted++;
                }
            }
        }
        if (deleted == 0) {
            return;
        }
        if (!(wb instanceof XSSFWorkbook) || !(sheet instanceof XSSFSheet)) {
            return;
        }
        int[] neu = new int[drop.length];
        int write = 0;
        for (int r = 0; r < drop.length; r++) {
            neu[r] = drop[r] ? -1 : write++;
        }
        XSSFSheet xssf = (XSSFSheet) sheet;
        List<CellRangeAddress> merges = takeMerges(xssf, neu);
        ModelProdSalesFormulaRowShift.rewriteDeletedRows(wb, sheet.getSheetName(), neu, deleted);
        compact(xssf, drop, neu);
        rebuild(xssf);
        for (CellRangeAddress region : merges) {
            ModelProdSalesSheetBuilder.addMergeUnchecked(xssf, region.getFirstRow(), region.getLastRow(),
                    region.getFirstColumn(), region.getLastColumn());
        }
    }

    private static List<CellRangeAddress> takeMerges(XSSFSheet sheet, int[] neu) {
        List<CellRangeAddress> kept = new ArrayList<CellRangeAddress>();
        for (int i = sheet.getNumMergedRegions() - 1; i >= 0; i--) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            sheet.removeMergedRegion(i);
            if (region == null) {
                continue;
            }
            int top = mapMergeEnd(region.getFirstRow(), region.getLastRow(), neu, true);
            int bottom = mapMergeEnd(region.getLastRow(), region.getFirstRow(), neu, false);
            if (top < 0 || bottom < top) {
                continue;
            }
            kept.add(new CellRangeAddress(top, bottom, region.getFirstColumn(), region.getLastColumn()));
        }
        return kept;
    }

    private static int mapMergeEnd(int row0, int other, int[] neu, boolean downward) {
        if (row0 >= 0 && row0 < neu.length && neu[row0] >= 0) {
            return neu[row0];
        }
        int step = downward ? 1 : -1;
        int r = row0;
        int guard = 0;
        while (r != other && guard++ < neu.length + 2) {
            r += step;
            if (r >= 0 && r < neu.length && neu[r] >= 0) {
                return neu[r];
            }
        }
        if (other >= 0 && other < neu.length) {
            return neu[other];
        }
        return -1;
    }

    private static void compact(XSSFSheet sheet, boolean[] drop, int[] neu) {
        CTSheetData data = sheet.getCTWorksheet().getSheetData();
        if (data == null) {
            return;
        }
        List<CTRow> live = data.getRowList();
        for (int i = live.size() - 1; i >= 0; i--) {
            CTRow row = live.get(i);
            int r0 = (int) row.getR() - 1;
            if (r0 < 0 || r0 >= drop.length || drop[r0]) {
                live.remove(i);
                continue;
            }
            int next = neu[r0];
            if (next == r0) {
                continue;
            }
            int excel = next + 1;
            row.setR(excel);
            List<CTCell> cells = row.getCList();
            for (int c = 0; c < cells.size(); c++) {
                CTCell cell = cells.get(c);
                if (cell.isSetR()) {
                    cell.setR(ModelProdSalesFormulaRowShift.replaceRow(cell.getR(), excel));
                }
            }
        }
    }

    private static void rebuild(XSSFSheet sheet) {
        try {
            Method method = XSSFSheet.class.getDeclaredMethod("rebuildRows");
            method.setAccessible(true);
            method.invoke(sheet);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("删行后无法重整工作表", ex);
        }
    }
}
