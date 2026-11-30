package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 分厂表保护和置灰。
 * 上部 Total（Excel 第 2～9 行）全部置灰锁定。
 * 套内月格：除「PMC回复出货」外都置灰锁定。
 * 套内周格：只有「PMC回复出货」置灰锁定。
 * 套内 Total 列：全部分类置灰锁定。
 * 不改公式。随后由历史锁定那一步按灰底保护工作表。
 */
public final class ModelProdSalesPlantEditLockSupport {

    private static final byte[] GRAY = new byte[]{(byte) 0xD9, (byte) 0xD9, (byte) 0xD9};
    private static final byte[] WHITE = new byte[]{(byte) 255, (byte) 255, (byte) 255};
    private static final byte[] ACCENT = new byte[]{(byte) 255, (byte) 250, (byte) 245};
    private static final String PMC = "PMC回复出货";

    private ModelProdSalesPlantEditLockSupport() {
    }

    /** @return 置灰的格子数 */
    public static int apply(Sheet sheet) {
        if (sheet == null) {
            return 0;
        }
        int header0 = findHeader(sheet);
        if (header0 < 0) {
            header0 = ModelProdSalesLayout.rowHeader() - 1;
        }
        int catCol = columnOf(sheet, header0, ModelProdSalesLayout.HEADER_CATEGORY);
        List<Integer> months = columns(sheet, header0, true, false);
        List<Integer> weeks = columns(sheet, header0, false, true);
        int totalCol = columnOf(sheet, header0, "Total");
        if (months.isEmpty() && weeks.isEmpty() && totalCol < 0) {
            return 0;
        }
        int lastCol = lastQuantityCol(months, weeks, totalCol);
        Map<Integer, CellStyle> gray = new HashMap<Integer, CellStyle>();
        Map<Integer, CellStyle> open = new HashMap<Integer, CellStyle>();
        int painted = 0;
        int topLast = ModelProdSalesLayout.rowReconcile() - 2;
        for (int r = 1; r <= topLast; r++) {
            painted += grayRow(sheet, r, 0, lastCol, gray);
        }
        int row0 = ModelProdSalesLayout.rowDataStart() - 1;
        int lastRow = sheet.getLastRowNum();
        while (row0 + ModelProdSalesLayout.ROWS_PER_BLOCK - 1 <= lastRow) {
            String first = ModelProdSalesCellReader.read(sheet, row0, catCol);
            if (first == null || !ModelProdSalesLayout.ITEM_LABELS[0].equals(first.trim())) {
                break;
            }
            for (int item = 0; item < ModelProdSalesLayout.ROWS_PER_BLOCK; item++) {
                int r = row0 + item;
                boolean pmc = item == ModelProdSalesLayout.ITEM_PMC_REPLY
                        || PMC.equals(text(sheet, r, catCol));
                boolean diff = ModelProdSalesLayout.isSuiteDiffItem(item);
                boolean accent = ModelProdSalesLayout.suiteRowAccent(item);
                for (int i = 0; i < months.size(); i++) {
                    painted += paint(sheet, r, months.get(i).intValue(), diff || !pmc, accent, gray, open);
                }
                for (int i = 0; i < weeks.size(); i++) {
                    painted += paint(sheet, r, weeks.get(i).intValue(), diff || pmc, accent, gray, open);
                }
                if (totalCol >= 0) {
                    painted += paint(sheet, r, totalCol, true, accent, gray, open);
                }
            }
            row0 += ModelProdSalesLayout.ROWS_PER_BLOCK;
        }
        painted += grayDiffQuantity(sheet, months, weeks, gray);
        return painted;
    }

    /**
     * 凡是「投产-光学差异」「投产-模块差异」，周列和月列全部置灰锁定。
     * 不靠套内下标，上部 Total 和数据区都扫到。
     */
    public static int grayDiffQuantity(Sheet sheet) {
        if (sheet == null) {
            return 0;
        }
        int header0 = findHeader(sheet);
        if (header0 < 0) {
            header0 = ModelProdSalesLayout.rowHeader() - 1;
        }
        List<Integer> months = columns(sheet, header0, true, false);
        List<Integer> weeks = columns(sheet, header0, false, true);
        if (months.isEmpty() && weeks.isEmpty()) {
            return 0;
        }
        return grayDiffQuantity(sheet, months, weeks, new HashMap<Integer, CellStyle>());
    }

    private static int grayDiffQuantity(Sheet sheet, List<Integer> months, List<Integer> weeks,
                                        Map<Integer, CellStyle> gray) {
        int catCol = ModelProdSalesLayout.colItem();
        int last = sheet.getLastRowNum();
        int painted = 0;
        for (int r = 0; r <= last; r++) {
            if (!ModelProdSalesLayout.isSuiteDiffLabel(text(sheet, r, catCol))) {
                continue;
            }
            for (int i = 0; i < months.size(); i++) {
                painted += paint(sheet, r, months.get(i).intValue(), true, true, gray, null);
            }
            for (int i = 0; i < weeks.size(); i++) {
                painted += paint(sheet, r, weeks.get(i).intValue(), true, true, gray, null);
            }
        }
        return painted;
    }

    private static int grayRow(Sheet sheet, int row0, int fromCol, int toCol,
                               Map<Integer, CellStyle> gray) {
        int painted = 0;
        for (int c = fromCol; c <= toCol; c++) {
            painted += paint(sheet, row0, c, true, false, gray, null);
        }
        return painted;
    }

    /** lock 为真时置灰锁定；否则若已是灰底就改回可填底色。 */
    private static int paint(Sheet sheet, int row0, int col, boolean lock, boolean accent,
                             Map<Integer, CellStyle> gray, Map<Integer, CellStyle> open) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            if (!lock) {
                return 0;
            }
            row = sheet.createRow(row0);
        }
        Cell cell = row.getCell(col);
        if (cell == null) {
            if (!lock) {
                return 0;
            }
            cell = row.createCell(col);
        }
        if (lock) {
            cell.setCellStyle(grayStyle(sheet.getWorkbook(), cell.getCellStyle(), gray));
            return 1;
        }
        if (open != null && isGray(cell.getCellStyle())) {
            cell.setCellStyle(openStyle(sheet.getWorkbook(), cell.getCellStyle(), accent, open));
        }
        return 0;
    }

    private static String text(Sheet sheet, int row0, int col) {
        if (col < 0) {
            return "";
        }
        String value = ModelProdSalesCellReader.read(sheet, row0, col);
        return value == null ? "" : value.trim();
    }

    private static int lastQuantityCol(List<Integer> months, List<Integer> weeks, int totalCol) {
        int last = totalCol;
        for (int i = 0; i < months.size(); i++) {
            last = Math.max(last, months.get(i).intValue());
        }
        for (int i = 0; i < weeks.size(); i++) {
            last = Math.max(last, weeks.get(i).intValue());
        }
        return Math.max(last, 0);
    }

    private static List<Integer> columns(Sheet sheet, int header0, boolean month, boolean week) {
        List<Integer> out = new ArrayList<Integer>();
        Row header = sheet.getRow(header0);
        if (header == null) {
            return out;
        }
        short last = header.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String text = ModelProdSalesCellReader.read(sheet, header0, c);
            if (text == null) {
                continue;
            }
            String t = text.trim();
            if (month && t.matches("\\d{4}-\\d{2}")) {
                out.add(Integer.valueOf(c));
            } else if (week && ModelProdSalesHistoryLockSupport.parseWeek(t) != null) {
                out.add(Integer.valueOf(c));
            }
        }
        return out;
    }

    private static int columnOf(Sheet sheet, int header0, String name) {
        Row header = sheet.getRow(header0);
        if (header == null || name == null) {
            return -1;
        }
        short last = header.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String text = ModelProdSalesCellReader.read(sheet, header0, c);
            if (text != null && name.equals(text.trim())) {
                return c;
            }
        }
        return -1;
    }

    private static int findHeader(Sheet sheet) {
        int found = -1;
        int last = Math.min(sheet.getLastRowNum(), 40);
        for (int r = 0; r <= last; r++) {
            if (columnOf(sheet, r, ModelProdSalesLayout.HEADER_CATEGORY) >= 0
                    && !columns(sheet, r, true, false).isEmpty()) {
                found = r;
            }
        }
        return found;
    }

    private static CellStyle grayStyle(Workbook wb, CellStyle src, Map<Integer, CellStyle> cache) {
        Integer key = Integer.valueOf(src == null ? -1 : src.getIndex());
        CellStyle hit = cache.get(key);
        if (hit != null) {
            return hit;
        }
        XSSFCellStyle copy = (XSSFCellStyle) wb.createCellStyle();
        if (src != null) {
            copy.cloneStyleFrom(src);
        }
        copy.setFillForegroundColor(new XSSFColor(GRAY, null));
        copy.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        copy.setLocked(true);
        copy.getCoreXf().setApplyProtection(true);
        cache.put(key, copy);
        return copy;
    }

    private static CellStyle openStyle(Workbook wb, CellStyle src, boolean accent, Map<Integer, CellStyle> cache) {
        int index = src == null ? -1 : src.getIndex();
        Integer key = Integer.valueOf((accent ? 1 : 2) * 100000 + index);
        CellStyle hit = cache.get(key);
        if (hit != null) {
            return hit;
        }
        XSSFCellStyle copy = (XSSFCellStyle) wb.createCellStyle();
        if (src != null) {
            copy.cloneStyleFrom(src);
        }
        copy.setFillForegroundColor(new XSSFColor(accent ? ACCENT : WHITE, null));
        copy.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        copy.setLocked(false);
        copy.getCoreXf().setApplyProtection(true);
        cache.put(key, copy);
        return copy;
    }

    private static boolean isGray(CellStyle style) {
        if (!(style instanceof XSSFCellStyle)) {
            return false;
        }
        if (style.getFillPattern() != FillPatternType.SOLID_FOREGROUND) {
            return false;
        }
        XSSFColor color = ((XSSFCellStyle) style).getFillForegroundColorColor();
        if (color == null || color.getRGB() == null || color.getRGB().length < 3) {
            return false;
        }
        byte[] rgb = color.getRGB();
        int o = rgb.length >= 4 ? rgb.length - 3 : 0;
        return rgb[o] == GRAY[0] && rgb[o + 1] == GRAY[1] && rgb[o + 2] == GRAY[2];
    }
}
