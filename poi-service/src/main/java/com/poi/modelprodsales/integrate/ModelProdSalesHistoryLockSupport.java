package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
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
 * 其它格子解锁。类别、业务分类锁定但不置灰。工作表保护后，灰格和这两列不能编辑。
 * 保护只禁止编辑锁定格的内容，选定、格式、插入、删除、排序都允许。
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

    /**
     * 落盘前再锁一次。不改已经放开的格子，只把灰格重新锁定，并打开工作表保护。
     * 保护只禁止编辑锁定格的内容。选定、格式、插入、删除、排序都允许。
     * 「汇总」不保护。集团汇总不把未置灰的格子放开。
     */
    public static void sealContentProtection(Workbook wb) {
        if (wb == null) {
            return;
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (!(sheet instanceof XSSFSheet) || sheet == null) {
                continue;
            }
            String name = sheet.getSheetName();
            boolean group = ModelProdSalesConstants.isGroupSummarySheetName(name);
            if (!isQuantitySheet(name) && !group) {
                continue;
            }
            relockGray(sheet);
            lockCategoryAndProjectFormulas(sheet);
            protectContentOnly(sheet);
        }
    }

    /** 只禁止改锁定格的内容。选定、设格式、插删行列、排序都不额外禁止。 */
    public static void protectContentOnly(Sheet sheet) {
        if (!(sheet instanceof XSSFSheet)) {
            return;
        }
        XSSFSheet xssf = (XSSFSheet) sheet;
        xssf.protectSheet("");
        // true 表示不允许该操作。这里全部放开，只留工作表保护挡住 locked 的格子。
        xssf.lockSelectLockedCells(false);
        xssf.lockSelectUnlockedCells(false);
        xssf.lockFormatCells(false);
        xssf.lockFormatColumns(false);
        xssf.lockFormatRows(false);
        xssf.lockInsertColumns(false);
        xssf.lockInsertRows(false);
        xssf.lockInsertHyperlinks(false);
        xssf.lockDeleteColumns(false);
        xssf.lockDeleteRows(false);
        xssf.lockSort(false);
        xssf.lockAutoFilter(false);
        xssf.lockPivotTables(false);
        xssf.lockObjects(false);
        xssf.lockScenarios(false);
        xssf.getCTWorksheet().getSheetProtection().setSheet(true);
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

    /** 有类别或业务分类的表头行。没有年月列时也认，避免这两列漏锁。 */
    private static int categoryHeader(Sheet sheet) {
        int found = findHeader(sheet);
        if (found >= 0) {
            return found;
        }
        int last = Math.min(sheet.getLastRowNum(), 40);
        for (int r = 0; r <= last; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            short n = row.getLastCellNum();
            for (int c = 0; c < n; c++) {
                String text = ModelProdSalesCellReader.read(sheet, r, c);
                if (text == null) {
                    continue;
                }
                String t = text.trim();
                if (ModelProdSalesLayout.isCategoryHeader(t) || "业务分类".equals(t)) {
                    return r;
                }
            }
        }
        return -1;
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
        relockGray(sheet);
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
        lockCategoryAndProjectFormulas(sheet);
        protectContentOnly(sheet);
    }

    private static void relockGray(Sheet sheet) {
        Workbook wb = sheet.getWorkbook();
        Map<Short, CellStyle> locked = new HashMap<Short, CellStyle>();
        int lastRow = sheet.getLastRowNum();
        for (int r = 0; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            short last = row.getLastCellNum();
            for (int c = 0; c < last; c++) {
                Cell cell = row.getCell(c);
                if (cell == null || !isGrayFill(cell.getCellStyle())) {
                    continue;
                }
                try {
                    cell.setCellStyle(lockKeep(wb, cell.getCellStyle(), locked));
                } catch (RuntimeException ignored) {
                    // 个别坏样式不挡住整张表保护
                }
            }
        }
    }

    /**
     * 类别、业务分类整列锁定，不改底色，也不重刷其它格子。
     * 已经保护的表立刻不能改这两列。项目表里的项目信息公式格同样锁定。
     */
    public static void lockCategoryColumns(Workbook wb) {
        if (wb == null) {
            return;
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null) {
                continue;
            }
            String name = sheet.getSheetName();
            if (!isQuantitySheet(name) && !ModelProdSalesConstants.isGroupSummarySheetName(name)) {
                continue;
            }
            lockCategoryAndProjectFormulas(sheet);
        }
    }

    /**
     * 类别、业务分类整列锁定，不改底色。
     * 项目表里已经写成公式的项目信息格也锁定，套首行的文字仍可改。
     */
    private static void lockCategoryAndProjectFormulas(Sheet sheet) {
        int header0 = categoryHeader(sheet);
        if (header0 < 0) {
            return;
        }
        Row header = sheet.getRow(header0);
        if (header == null) {
            return;
        }
        boolean project = ModelProdSalesConstants.isProjectSummarySheetName(sheet.getSheetName());
        Workbook wb = sheet.getWorkbook();
        Map<Short, CellStyle> cache = new HashMap<Short, CellStyle>();
        short last = header.getLastCellNum();
        int lastRow = sheet.getLastRowNum();
        for (int c = 0; c < last; c++) {
            String text = ModelProdSalesCellReader.read(sheet, header0, c);
            if (text == null) {
                continue;
            }
            String name = text.trim();
            boolean category = ModelProdSalesLayout.isCategoryHeader(name) || "业务分类".equals(name);
            boolean info = project && ModelProdSalesProjectInfoLinkSupport.isProjectInfoHeader(name);
            if (!category && !info) {
                continue;
            }
            for (int r = 0; r <= lastRow; r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                Cell cell = row.getCell(c);
                if (cell == null) {
                    continue;
                }
                if (info && !category && cell.getCellType() != CellType.FORMULA) {
                    continue;
                }
                cell.setCellStyle(lockKeep(wb, cell.getCellStyle(), cache));
            }
        }
    }

    private static CellStyle lockKeep(Workbook wb, CellStyle src, Map<Short, CellStyle> cache) {
        short key = src == null ? -1 : src.getIndex();
        CellStyle hit = cache.get(Short.valueOf(key));
        if (hit != null) {
            return hit;
        }
        XSSFCellStyle copy = (XSSFCellStyle) wb.createCellStyle();
        if (src != null) {
            copy.cloneStyleFrom(src);
        }
        copy.setLocked(true);
        copy.getCoreXf().setApplyProtection(true);
        cache.put(Short.valueOf(key), copy);
        return copy;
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
