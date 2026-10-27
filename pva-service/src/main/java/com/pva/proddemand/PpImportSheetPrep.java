package com.pva.proddemand;

import com.pva.excel.CellValues;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFSheet;

/**
 * 全量上传前：取消筛选/隐藏行，并把合并区拆成「每行一格、每格有值」再入库。
 */
final class PpImportSheetPrep {

    private PpImportSheetPrep() {
    }

    /** 整本上传时也只处理要入库的两张表，不动总结/透视等 sheet。 */
    static void prepareImportSheets(Sheet yield, Sheet detail) {
        stripAutoFilter(yield);
        stripAutoFilter(detail);
    }

    static void prepareWorkbook(Workbook wb) {
        if (wb == null) {
            return;
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            stripAutoFilter(wb.getSheetAt(i));
        }
    }

    static void prepareDataSheet(Sheet sheet, int headerRow0, int dataStartRow0, PpSheetLayout layout) {
        if (sheet == null || layout == null) {
            return;
        }
        stripAutoFilter(sheet);
        int lastRow = sheet.getLastRowNum();
        unhideRows(sheet, headerRow0, lastRow);
        int weekFrom = Math.max(0, layout.itemCol + 1);
        PpPeriodHeader.writeWeekDates(sheet.getRow(headerRow0), weekFrom);
        if (headerRow0 >= 2) {
            PpPeriodHeader.writeWeekDates(sheet.getRow(0), weekFrom);
        }
        materializeMergedRegions(sheet, dataStartRow0, lastRow, layout.metaMergeColStart0(),
                layout.metaMergeColEnd0());
    }

    private static void stripAutoFilter(Sheet sheet) {
        if (sheet instanceof XSSFSheet) {
            try {
                ((XSSFSheet) sheet).getCTWorksheet().unsetAutoFilter();
            } catch (RuntimeException ignored) {
                // no filter
            }
        }
    }

    private static void unhideRows(Sheet sheet, int fromRow0, int toRow0) {
        for (int r = fromRow0; r <= toRow0; r++) {
            Row row = sheet.getRow(r);
            if (row != null) {
                row.setZeroHeight(false);
            }
        }
    }

    /**
     * 合并区：保留各行已有值；仅对空格用左上角填充，然后移除合并（每行独立入库）。
     */
    static void materializeMergedRegions(Sheet sheet, int dataStartRow0, int lastRow0, int colStart0, int colEnd0) {
        if (sheet == null || lastRow0 < dataStartRow0) {
            return;
        }
        int n = sheet.getNumMergedRegions();
        if (n == 0) {
            return;
        }
        java.util.List<CellRangeAddress> regions = new java.util.ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            regions.add(sheet.getMergedRegion(i));
        }
        for (CellRangeAddress region : regions) {
            if (region.getLastRow() < dataStartRow0 || region.getFirstRow() > lastRow0) {
                continue;
            }
            if (region.getLastColumn() < colStart0 || region.getFirstColumn() > colEnd0) {
                continue;
            }
            Row anchorRow = sheet.getRow(region.getFirstRow());
            if (anchorRow == null) {
                continue;
            }
            for (int r = region.getFirstRow(); r <= region.getLastRow(); r++) {
                if (r < dataStartRow0 || r > lastRow0) {
                    continue;
                }
                Row row = sheet.getRow(r);
                if (row == null) {
                    row = sheet.createRow(r);
                }
                for (int c = region.getFirstColumn(); c <= region.getLastColumn(); c++) {
                    if (c < colStart0 || c > colEnd0) {
                        continue;
                    }
                    Cell existing = row.getCell(c);
                    if (cellHasValue(existing)) {
                        continue;
                    }
                    Cell anchor = anchorRow.getCell(c);
                    if (anchor == null) {
                        anchor = anchorRow.getCell(region.getFirstColumn());
                    }
                    if (anchor != null && cellHasValue(anchor)) {
                        copyCellValue(anchor, row, c);
                    }
                }
            }
        }
        for (int i = n - 1; i >= 0; i--) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (region.getLastRow() < dataStartRow0 || region.getFirstRow() > lastRow0) {
                continue;
            }
            if (region.getLastColumn() < colStart0 || region.getFirstColumn() > colEnd0) {
                continue;
            }
            sheet.removeMergedRegion(i);
        }
    }

    private static boolean cellHasValue(Cell cell) {
        if (cell == null) {
            return false;
        }
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA) {
            type = cell.getCachedFormulaResultType();
        }
        if (type == CellType.BLANK) {
            return false;
        }
        if (type == CellType.STRING) {
            return !CellValues.rawCellText(cell).trim().isEmpty();
        }
        return true;
    }

    private static void copyCellValue(Cell from, Row toRow, int col0) {
        Cell to = toRow.getCell(col0);
        if (to == null) {
            to = toRow.createCell(col0);
        }
        if (from.getCellStyle() != null) {
            to.setCellStyle(from.getCellStyle());
        }
        CellType type = from.getCellType();
        if (type == CellType.FORMULA) {
            type = from.getCachedFormulaResultType();
        }
        switch (type) {
            case STRING:
                to.setCellValue(from.getStringCellValue());
                break;
            case NUMERIC:
                to.setCellValue(from.getNumericCellValue());
                break;
            case BOOLEAN:
                to.setCellValue(from.getBooleanCellValue());
                break;
            default:
                to.setBlank();
                break;
        }
    }
}
