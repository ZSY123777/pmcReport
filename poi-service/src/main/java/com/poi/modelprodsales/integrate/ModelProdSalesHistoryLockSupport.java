package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFSheet;

import java.time.YearMonth;
import java.util.HashMap;
import java.util.Map;

/**
 * 锚点月之前的周、月不改公式。这些列上已有的格子只刷纯灰底并锁定。
 * 其它格子解锁。工作表保护后，只有灰格不能编辑。
 * 集团汇总不在这一步刷历史列。
 */
public final class ModelProdSalesHistoryLockSupport {

    private static final byte[] GRAY_RGB = new byte[]{(byte) 0xD9, (byte) 0xD9, (byte) 0xD9};

    private ModelProdSalesHistoryLockSupport() {
    }

    /** 去掉分厂、项目、汇总上残留的整表保护，不改格子。集团汇总保留校验列那一步的保护。 */
    public static void clearSheetProtection(Workbook wb) {
        if (wb == null) {
            return;
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (!(sheet instanceof XSSFSheet)) {
                continue;
            }
            if (ModelProdSalesConstants.isGroupSummarySheetName(sheet.getSheetName())) {
                continue;
            }
            XSSFSheet xssf = (XSSFSheet) sheet;
            if (xssf.getCTWorksheet().isSetSheetProtection()) {
                xssf.protectSheet(null);
            }
        }
    }

    /**
     * 按表头定位锚点月之前的周列、月列，只给这些列上已有的格子刷灰。
     * @return 刷灰的格子数
     */
    public static int lockBeforeAnchor(Workbook wb, YearMonth anchor) {
        clearSheetProtection(wb);
        if (wb == null) {
            return 0;
        }
        int painted = 0;
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null || !isQuantitySheet(sheet.getSheetName())) {
                continue;
            }
            // 锚点只决定哪些历史列刷灰。没有锚点也要保护，否则分厂和项目表会整表可改。
            if (anchor != null) {
                painted += paintBeforeAnchor(sheet, anchor);
            }
            if (ModelProdSalesConstants.isPlantOutputSheetName(sheet.getSheetName())) {
                painted += ModelProdSalesPlantEditLockSupport.apply(sheet);
            }
            protectExceptGray(sheet);
            ModelProdSalesProjectInfoGuard.lockDerived(sheet);
        }
        return painted;
    }

    /** 表头是周或月，并且早于锚点月。 */
    public static boolean isBeforeAnchor(String header, YearMonth anchor) {
        if (header == null || anchor == null) {
            return false;
        }
        String text = header.trim();
        if (text.length() == 7 && text.charAt(4) == '-') {
            try {
                YearMonth ym = YearMonth.parse(text);
                return ym.isBefore(anchor);
            } catch (Exception ex) {
                return false;
            }
        }
        int[] ymd = parseWeek(text);
        if (ymd == null) {
            return false;
        }
        int year = ymd[0] < 100 ? 2000 + ymd[0] : ymd[0];
        if (year < 1990 || year > 2100) {
            return false;
        }
        YearMonth ym = YearMonth.of(year, ymd[1]);
        return ym.isBefore(anchor);
    }

    private static boolean isQuantitySheet(String name) {
        if (name == null) {
            return false;
        }
        if (ModelProdSalesConstants.isProjectSummarySheetName(name)
                || ModelProdSalesConstants.SHEET_PROD_SALES_DATA.equals(name.trim())) {
            return true;
        }
        return ModelProdSalesConstants.isPlantOutputSheetName(name);
    }

    private static int paintBeforeAnchor(Sheet sheet, YearMonth anchor) {
        int header0 = findHeader(sheet);
        if (header0 < 0) {
            return 0;
        }
        Row header = sheet.getRow(header0);
        if (header == null) {
            return 0;
        }
        int lastCol = Math.max(0, header.getLastCellNum());
        int[] cols = new int[lastCol];
        int colCount = 0;
        for (int c = 0; c < lastCol; c++) {
            if (isBeforeAnchor(ModelProdSalesCellReader.read(sheet, header0, c), anchor)) {
                cols[colCount++] = c;
            }
        }
        if (colCount == 0) {
            return 0;
        }
        Map<Short, CellStyle> grayByStyle = new HashMap<Short, CellStyle>();
        int painted = 0;
        int lastRow = sheet.getLastRowNum();
        for (int r = header0 + 1; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (int i = 0; i < colCount; i++) {
                Cell cell = row.getCell(cols[i]);
                if (cell == null) {
                    continue;
                }
                cell.setCellStyle(grayFill(sheet.getWorkbook(), cell.getCellStyle(), grayByStyle));
                painted++;
            }
        }
        return painted;
    }

    private static int findHeader(Sheet sheet) {
        int found = -1;
        int last = Math.min(sheet.getLastRowNum(), 40);
        for (int r = 0; r <= last; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            short n = row.getLastCellNum();
            boolean marker = false;
            boolean period = false;
            for (int c = 0; c < n; c++) {
                String text = ModelProdSalesCellReader.read(sheet, r, c);
                if (text == null) {
                    continue;
                }
                String t = text.trim();
                if ("类别".equals(t) || "业务分类".equals(t)) {
                    marker = true;
                }
                if (t.length() == 7 && t.charAt(4) == '-') {
                    period = true;
                }
            }
            if (marker && period) {
                found = r;
            }
        }
        return found;
    }

    /** 同一种原样式只复制一次。底色只留纯灰，并锁定。 */
    private static CellStyle grayFill(Workbook wb, CellStyle src, Map<Short, CellStyle> cache) {
        short key = src == null ? -1 : src.getIndex();
        CellStyle hit = cache.get(Short.valueOf(key));
        if (hit != null) {
            return hit;
        }
        XSSFCellStyle copy = (XSSFCellStyle) wb.createCellStyle();
        if (src != null) {
            copy.cloneStyleFrom(src);
        }
        copy.setFillForegroundColor(new XSSFColor(GRAY_RGB, null));
        copy.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        copy.setLocked(true);
        copy.getCoreXf().setApplyProtection(true);
        cache.put(Short.valueOf(key), copy);
        return copy;
    }

    /** 灰格保持锁定。其余已有格子解锁，再保护工作表，这样只有灰格不能编辑。 */
    private static void protectExceptGray(Sheet sheet) {
        if (!(sheet instanceof XSSFSheet)) {
            return;
        }
        Workbook wb = sheet.getWorkbook();
        Map<Short, CellStyle> open = new HashMap<Short, CellStyle>();
        int lastRow = sheet.getLastRowNum();
        for (int r = 0; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            short last = row.getLastCellNum();
            for (int c = 0; c < last; c++) {
                Cell cell = row.getCell(c);
                if (cell == null || isGrayFill(cell.getCellStyle())) {
                    continue;
                }
                try {
                    cell.setCellStyle(unlock(wb, cell.getCellStyle(), open));
                } catch (RuntimeException ignored) {
                    // 个别坏样式不挡住整张表保护
                }
            }
        }
        XSSFSheet xssf = (XSSFSheet) sheet;
        xssf.protectSheet("");
        xssf.lockSelectLockedCells(false);
        xssf.lockSelectUnlockedCells(false);
    }

    private static boolean isGrayFill(CellStyle style) {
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
        return rgb[o] == GRAY_RGB[0] && rgb[o + 1] == GRAY_RGB[1] && rgb[o + 2] == GRAY_RGB[2];
    }

    private static CellStyle unlock(Workbook wb, CellStyle src, Map<Short, CellStyle> cache) {
        short key = src == null ? -1 : src.getIndex();
        CellStyle hit = cache.get(Short.valueOf(key));
        if (hit != null) {
            return hit;
        }
        XSSFCellStyle copy = (XSSFCellStyle) wb.createCellStyle();
        if (src != null) {
            copy.cloneStyleFrom(src);
        }
        copy.setLocked(false);
        copy.getCoreXf().setApplyProtection(true);
        cache.put(Short.valueOf(key), copy);
        return copy;
    }

    static int[] parseWeek(String label) {
        if (label == null) {
            return null;
        }
        String[] p = label.trim().split("/");
        if (p.length != 3) {
            return null;
        }
        try {
            int year = Integer.parseInt(p[0].trim());
            int month = Integer.parseInt(p[1].trim());
            int day = Integer.parseInt(p[2].trim());
            if (month < 1 || month > 12) {
                return null;
            }
            if (day != 1 && day != 8 && day != 15 && day != 22) {
                return null;
            }
            return new int[]{year, month, day};
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
