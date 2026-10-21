package com.pva.proddemand;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCol;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCols;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTRow;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTWorksheet;

import java.awt.Color;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 导出样式：不沿用上传表的底色和条件格式。
 * 投产明细按 PC 铺浅色；良率、Beta 用白底。总结和透视不调用。
 */
final class PpExportSheetStyles {

    /** 浅色系，相邻色相拉开，不用纯白、不用深色。 */
    private static final Color[] PC_FILLS = {
            new Color(220, 236, 252),
            new Color(255, 236, 240),
            new Color(230, 244, 232),
            new Color(242, 232, 252),
            new Color(255, 242, 224),
            new Color(224, 246, 248),
            new Color(255, 248, 224),
            new Color(236, 240, 248)
    };
    private static final Color HEADER_FILL = new Color(198, 218, 236);
    private static final Color PLAIN_FILL = Color.WHITE;

    private PpExportSheetStyles() {
    }

    static void applyDetailSheet(Sheet sheet, PpSheetLayout layout, int headerRow1, int dataStart1, int dataEnd1,
                                 int lastCol1) {
        if (sheet == null || layout == null || dataEnd1 < dataStart1) {
            return;
        }
        clearConditionalFormatting(sheet);
        flattenFormulas(sheet, -1);
        int c0 = Math.max(0, layout.joinColStart);
        int c1 = Math.max(lastCol1, c0 + 1);
        paintByPc(sheet, layout, headerRow1, dataStart1, dataEnd1, c0, c1);
        applyAutoFilter(sheet, headerRow1 - 1, dataEnd1 - 1, c0, c1 - 1);
    }

    static void applyBetaSheet(Sheet sheet, int headerRow1, int dataStart1, int dataEnd1, int lastCol1) {
        if (sheet == null || dataEnd1 < dataStart1) {
            return;
        }
        clearConditionalFormatting(sheet);
        flattenFormulas(sheet, -1);
        int c1 = Math.max(lastCol1, 1);
        paintFlat(sheet, headerRow1, 1, dataEnd1, 0, c1);
        applyAutoFilter(sheet, headerRow1 - 1, dataEnd1 - 1, 0, c1 - 1);
    }

    static void applyYieldSheet(Sheet sheet, int headerRow1, int dataStart1, int dataEnd1, int lastCol1) {
        if (sheet == null || dataEnd1 < dataStart1) {
            return;
        }
        clearConditionalFormatting(sheet);
        expandFully(sheet);
        int avgCol0 = findHeaderCol(sheet, headerRow1, "AVG");
        flattenFormulas(sheet, avgCol0);
        int c1 = Math.max(lastCol1, 1);
        formatYieldMonthSerials(sheet);
        mergeYieldMonthBands(sheet, headerRow1);
        paintFlat(sheet, headerRow1, 1, dataEnd1, 0, c1);
        applyYieldPercentFormat(sheet, headerRow1, dataStart1, dataEnd1, avgCol0);
        widenNarrowColumns(sheet, c1);
        relaxRowHeights(sheet, headerRow1, dataEnd1);
        ensureMerge(sheet, 0, 1, 4, 13);
        applyAutoFilter(sheet, headerRow1 - 1, dataEnd1 - 1, 0, c1 - 1);
    }

    /** 去掉良率第 2 行里残留的 1～9 序号。月份带上的日期序列改回日期格式，避免显示成 46266。 */
    static void scrubYieldRow2IndexCells(Sheet sheet, int fromCol0) {
        formatYieldMonthSerials(sheet);
        Row row = sheet.getRow(1);
        if (row == null) {
            return;
        }
        short last = row.getLastCellNum();
        for (int c = Math.max(0, fromCol0); c < last; c++) {
            Cell cell = row.getCell(c);
            if (cell == null || cell.getCellType() != CellType.STRING) {
                continue;
            }
            String t = cell.getStringCellValue() == null ? "" : cell.getStringCellValue().trim();
            if (t.matches("[1-9]")) {
                cell.setBlank();
            }
        }
    }

    private static void formatYieldMonthSerials(Sheet sheet) {
        Row row = sheet.getRow(1);
        if (row == null) {
            return;
        }
        Workbook wb = sheet.getWorkbook();
        short dateFmt = wb.createDataFormat().getFormat("yyyy/m/d");
        Map<Integer, CellStyle> cache = new HashMap<>();
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            Cell cell = row.getCell(c);
            if (cell == null || cell.getCellType() != CellType.NUMERIC) {
                continue;
            }
            double v = cell.getNumericCellValue();
            if (v < 20000 || v > 80000) {
                continue;
            }
            int idx = cell.getCellStyle() == null ? -1 : cell.getCellStyle().getIndex();
            CellStyle styled = cache.get(idx);
            if (styled == null) {
                XSSFCellStyle neu = (XSSFCellStyle) wb.createCellStyle();
                if (cell.getCellStyle() != null) {
                    neu.cloneStyleFrom(cell.getCellStyle());
                }
                neu.setDataFormat(dateFmt);
                thinBorder(neu);
                styled = neu;
                cache.put(idx, styled);
            }
            cell.setCellStyle(styled);
            int width = sheet.getColumnWidth(c);
            if (width < 12 * 256) {
                sheet.setColumnWidth(c, 12 * 256);
            }
        }
    }

    /** 取消行/列分组与隐藏，打开时不要停在折叠状态。 */
    static void expandFully(Sheet sheet) {
        if (!(sheet instanceof XSSFSheet)) {
            return;
        }
        XSSFSheet xs = (XSSFSheet) sheet;
        CTWorksheet ct = xs.getCTWorksheet();
        int first = sheet.getFirstRowNum();
        int last = sheet.getLastRowNum();
        for (int r = first; r <= last; r++) {
            Row row = sheet.getRow(r);
            if (!(row instanceof XSSFRow)) {
                continue;
            }
            row.setZeroHeight(false);
            CTRow ctr = ((XSSFRow) row).getCTRow();
            if (ctr.isSetHidden()) {
                ctr.unsetHidden();
            }
            if (ctr.isSetCollapsed()) {
                ctr.unsetCollapsed();
            }
            if (ctr.isSetOutlineLevel()) {
                ctr.unsetOutlineLevel();
            }
        }
        if (ct.sizeOfColsArray() > 0) {
            for (CTCols cols : ct.getColsList()) {
                for (CTCol col : cols.getColList()) {
                    if (col.isSetOutlineLevel()) {
                        col.setOutlineLevel((short) 0);
                    }
                    if (col.isSetHidden()) {
                        col.setHidden(false);
                    }
                    if (col.isSetCollapsed()) {
                        col.setCollapsed(false);
                    }
                }
            }
        }
        if (ct.isSetSheetPr() && ct.getSheetPr().isSetOutlinePr()) {
            ct.getSheetPr().unsetOutlinePr();
        }
    }

    private static void widenNarrowColumns(Sheet sheet, int lastCol1) {
        int end = Math.min(lastCol1, 220);
        for (int c = 0; c < end; c++) {
            int width = sheet.getColumnWidth(c);
            if (width > 0 && width < 9 * 256) {
                sheet.setColumnWidth(c, 11 * 256);
            }
        }
    }

    private static void relaxRowHeights(Sheet sheet, int headerRow1, int dataEnd1) {
        for (int r = 1; r <= Math.min(headerRow1, 3); r++) {
            Row row = sheet.getRow(r - 1);
            if (row != null && row.getHeightInPoints() < 18f) {
                row.setHeightInPoints(20f);
            }
        }
        int end = Math.min(dataEnd1, headerRow1 + 4000);
        for (int r = headerRow1 + 1; r <= end; r++) {
            Row row = sheet.getRow(r - 1);
            if (row != null && row.getHeightInPoints() > 0 && row.getHeightInPoints() < 14f) {
                row.setHeightInPoints(16f);
            }
        }
    }

    private static void paintByPc(Sheet sheet, PpSheetLayout layout, int headerRow1, int dataStart1, int dataEnd1,
                                  int colStart0, int colEndExclusive) {
        Workbook wb = sheet.getWorkbook();
        Map<String, CellStyle> cache = new HashMap<>();
        Map<String, Integer> pcBand = new LinkedHashMap<>();
        String currentPc = "";
        int colEnd = Math.min(colEndExclusive, 260);
        for (int r = 1; r <= dataEnd1; r++) {
            Row row = sheet.getRow(r - 1);
            if (row == null) {
                row = sheet.createRow(r - 1);
            }
            boolean header = r <= headerRow1;
            if (!header && r >= dataStart1) {
                String pc = pcText(sheet, row, layout.pcCol);
                if (!pc.isEmpty()) {
                    currentPc = pc;
                }
                pcBand.computeIfAbsent(currentPc, k -> pcBand.size() % PC_FILLS.length);
            }
            int band = header ? -1 : pcBand.getOrDefault(currentPc, 0);
            Color fill = header ? HEADER_FILL : PC_FILLS[band];
            for (int c = colStart0; c < colEnd; c++) {
                Cell cell = row.getCell(c);
                if (cell == null) {
                    cell = row.createCell(c);
                }
                short fmt = cell.getCellStyle() == null ? 0 : cell.getCellStyle().getDataFormat();
                String key = (header ? "H" : ("P" + band)) + ":" + fmt;
                CellStyle styled = cache.get(key);
                if (styled == null) {
                    styled = filledStyle(wb, fill, fmt, header);
                    cache.put(key, styled);
                }
                cell.setCellStyle(styled);
            }
        }
    }

    private static void paintFlat(Sheet sheet, int headerRow1, int rowStart1, int rowEnd1, int colStart0, int colEnd1) {
        Workbook wb = sheet.getWorkbook();
        Map<String, CellStyle> cache = new HashMap<>();
        int colEnd = Math.min(colEnd1, 260);
        for (int r = rowStart1; r <= rowEnd1; r++) {
            Row row = sheet.getRow(r - 1);
            if (row == null) {
                row = sheet.createRow(r - 1);
            }
            boolean header = r <= headerRow1;
            Color fill = header ? HEADER_FILL : PLAIN_FILL;
            for (int c = colStart0; c < colEnd; c++) {
                Cell cell = row.getCell(c);
                if (cell == null) {
                    cell = row.createCell(c);
                }
                short fmt = cell.getCellStyle() == null ? 0 : cell.getCellStyle().getDataFormat();
                String key = (header ? "H" : "W") + ":" + fmt;
                CellStyle styled = cache.get(key);
                if (styled == null) {
                    styled = filledStyle(wb, fill, fmt, header);
                    cache.put(key, styled);
                }
                cell.setCellStyle(styled);
            }
        }
    }

    private static CellStyle filledStyle(Workbook wb, Color fill, short dataFormat, boolean header) {
        XSSFCellStyle s = (XSSFCellStyle) wb.createCellStyle();
        s.setFillForegroundColor(new org.apache.poi.xssf.usermodel.XSSFColor(fill, null));
        s.setFillPattern(org.apache.poi.ss.usermodel.FillPatternType.SOLID_FOREGROUND);
        thinBorder(s);
        s.setDataFormat(dataFormat);
        s.setVerticalAlignment(org.apache.poi.ss.usermodel.VerticalAlignment.CENTER);
        org.apache.poi.ss.usermodel.Font font = wb.createFont();
        font.setFontName("Calibri");
        font.setFontHeightInPoints((short) 9);
        font.setBold(header);
        font.setColor(org.apache.poi.ss.usermodel.IndexedColors.BLACK.getIndex());
        s.setFont(font);
        return s;
    }

    /** 公式改成缓存值，避免打开时报循环引用。良率 AVG 列保留公式。 */
    static void flattenFormulas(Sheet sheet, int keepFormulaCol0) {
        if (sheet == null) {
            return;
        }
        for (Row row : sheet) {
            if (row == null) {
                continue;
            }
            for (Cell cell : row) {
                if (cell == null || cell.getCellType() != CellType.FORMULA) {
                    continue;
                }
                if (keepFormulaCol0 >= 0 && cell.getColumnIndex() == keepFormulaCol0) {
                    continue;
                }
                try {
                    CellType cached = cell.getCachedFormulaResultType();
                    if (cached == CellType.NUMERIC) {
                        cell.setCellValue(cell.getNumericCellValue());
                    } else if (cached == CellType.STRING) {
                        cell.setCellValue(cell.getStringCellValue());
                    } else if (cached == CellType.BOOLEAN) {
                        cell.setCellValue(cell.getBooleanCellValue());
                    } else {
                        cell.setBlank();
                    }
                } catch (RuntimeException e) {
                    cell.setBlank();
                }
            }
        }
    }

    static int findHeaderCol(Sheet sheet, int headerRow1, String name) {
        Row row = sheet.getRow(headerRow1 - 1);
        if (row == null) {
            return -1;
        }
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            if (name.equalsIgnoreCase(cellText(row, c))) {
                return c;
            }
        }
        return -1;
    }

    /** 第 2 行按月份横合并周次列。 */
    static void mergeYieldMonthBands(Sheet sheet, int headerRow1) {
        Row dates = sheet.getRow(1);
        if (dates == null) {
            return;
        }
        int from = Math.max(0, findHeaderCol(sheet, headerRow1, "AVG") + 1);
        if (from <= 0) {
            from = Math.max(0, findHeaderCol(sheet, headerRow1, "Item") + 1);
        }
        int last = dates.getLastCellNum();
        int start = from;
        while (start < last) {
            java.time.LocalDate d0 = dateAt(dates.getCell(start));
            if (d0 == null) {
                start++;
                continue;
            }
            int end = start;
            while (end + 1 < last) {
                java.time.LocalDate d1 = dateAt(dates.getCell(end + 1));
                if (d1 == null || d1.getYear() != d0.getYear() || d1.getMonthValue() != d0.getMonthValue()) {
                    break;
                }
                end++;
            }
            if (end > start) {
                dropMergesOnRow(sheet, 1, start, end);
                sheet.addMergedRegion(new CellRangeAddress(1, 1, start, end));
            }
            start = end + 1;
        }
    }

    private static java.time.LocalDate dateAt(Cell cell) {
        if (cell == null || cell.getCellType() != CellType.NUMERIC) {
            return null;
        }
        double v = cell.getNumericCellValue();
        if (v < 20000 || v > 80000) {
            return null;
        }
        return java.time.LocalDate.of(1899, 12, 30).plusDays((long) v);
    }

    private static void dropMergesOnRow(Sheet sheet, int row0, int colStart0, int colEnd0) {
        for (int i = sheet.getNumMergedRegions() - 1; i >= 0; i--) {
            CellRangeAddress r = sheet.getMergedRegion(i);
            if (r.getFirstRow() > row0 || r.getLastRow() < row0) {
                continue;
            }
            if (r.getLastColumn() < colStart0 || r.getFirstColumn() > colEnd0) {
                continue;
            }
            sheet.removeMergedRegion(i);
        }
    }

    /** 显示百分比，公式栏仍是上传的小数（0.8 显示 80%）。 */
    static void applyYieldPercentFormat(Sheet sheet, int headerRow1, int dataStart1, int dataEnd1, int avgCol0) {
        Workbook wb = sheet.getWorkbook();
        short pct = wb.createDataFormat().getFormat("0.00%");
        Map<Short, CellStyle> cache = new HashMap<>();
        int from = Math.max(0, avgCol0 >= 0 ? avgCol0 : findHeaderCol(sheet, headerRow1, "Item") + 1);
        for (int r = dataStart1; r <= dataEnd1; r++) {
            Row row = sheet.getRow(r - 1);
            if (row == null) {
                continue;
            }
            short last = row.getLastCellNum();
            for (int c = from; c < last; c++) {
                Cell cell = row.getCell(c);
                if (cell == null || cell.getCellType() != CellType.NUMERIC) {
                    continue;
                }
                double v = cell.getNumericCellValue();
                if (v < 0 || v > 1.5) {
                    continue;
                }
                short old = cell.getCellStyle() == null ? 0 : cell.getCellStyle().getIndex();
                CellStyle styled = cache.get(old);
                if (styled == null) {
                    XSSFCellStyle neu = (XSSFCellStyle) wb.createCellStyle();
                    if (cell.getCellStyle() != null) {
                        neu.cloneStyleFrom(cell.getCellStyle());
                    }
                    neu.setDataFormat(pct);
                    styled = neu;
                    cache.put(old, styled);
                }
                cell.setCellStyle(styled);
            }
        }
    }

    private static String pcText(Sheet sheet, Row row, int col0) {
        String direct = cellText(row, col0);
        if (!direct.isEmpty() || sheet == null || row == null) {
            return direct;
        }
        int row0 = row.getRowNum();
        for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (!region.isInRange(row0, col0)) {
                continue;
            }
            Row top = sheet.getRow(region.getFirstRow());
            return cellText(top, region.getFirstColumn());
        }
        return "";
    }

    private static String cellText(Row row, int col0) {
        if (row == null || col0 < 0) {
            return "";
        }
        Cell cell = row.getCell(col0);
        if (cell == null) {
            return "";
        }
        return com.pva.excel.CellValues.rawCellText(cell).trim();
    }

    private static void clearConditionalFormatting(Sheet sheet) {
        if (!(sheet instanceof XSSFSheet)) {
            return;
        }
        CTWorksheet ct = ((XSSFSheet) sheet).getCTWorksheet();
        for (int i = ct.sizeOfConditionalFormattingArray() - 1; i >= 0; i--) {
            ct.removeConditionalFormatting(i);
        }
    }

    static void applyAutoFilter(Sheet sheet, int headerRow0, int lastRow0, int firstCol0, int lastCol0) {
        if (sheet == null || lastRow0 < headerRow0 || lastCol0 < firstCol0) {
            return;
        }
        sheet.setAutoFilter(new CellRangeAddress(headerRow0, lastRow0, firstCol0, Math.min(lastCol0, 260)));
    }

    private static CellStyle blankBorderStyle(Workbook wb) {
        XSSFCellStyle s = (XSSFCellStyle) wb.createCellStyle();
        thinBorder(s);
        org.apache.poi.ss.usermodel.Font font = wb.createFont();
        font.setFontName("Calibri");
        font.setFontHeightInPoints((short) 9);
        s.setFont(font);
        return s;
    }

    private static void thinBorder(XSSFCellStyle s) {
        s.setBorderTop(BorderStyle.THIN);
        s.setBorderBottom(BorderStyle.THIN);
        s.setBorderLeft(BorderStyle.THIN);
        s.setBorderRight(BorderStyle.THIN);
    }

    private static void ensureMerge(Sheet sheet, int r0, int r1, int c0, int c1) {
        for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (region.getFirstColumn() == c0 && region.getLastColumn() == c1
                    && region.getFirstRow() == r0 && region.getLastRow() == r1) {
                return;
            }
        }
        sheet.addMergedRegion(new CellRangeAddress(r0, r1, c0, c1));
    }
}
