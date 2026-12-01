package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.DefaultIndexedColorMap;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 生成下月、最终汇总：本应是公式、实际写成纯数值的格子铺黄底。
 * <p>
 * 月格和 Total 无论公式版还是数据版都该是 SUM。公式版周格也该是公式，
 * 厂别数据行的「瓶颈投产-物料」周格按规则落成数值，不标黄。
 * 整张表的周格都已是数值时，视为数据版固化，周格不标黄。
 * 已是瓶颈超限浅红的格子保持红色。
 * </p>
 */
public final class ModelProdSalesFormulaLostHighlight {

    /** 页面图例用同一黄色。 */
    static final byte[] YELLOW_FILL = {(byte) 255, (byte) 255, (byte) 153};

    /** 与 {@link ModelProdSalesPlantBottleneckDpValidateSupport} 浅红一致，黄底不覆盖它。 */
    private static final int RED_R = 255;
    private static final int RED_G = 199;
    private static final int RED_B = 206;

    private static final String BOTTLENECK_MATERIAL = "瓶颈投产-物料";
    private static final Pattern WEEK_HEADER = Pattern.compile("\\d{1,2}/\\d{1,2}/\\d{1,2}");
    private static final Pattern MONTH_HEADER = Pattern.compile("\\d{4}-\\d{2}");
    private static final Pattern MONTH_HEADER_SHORT = Pattern.compile("[A-Za-z]{3}-\\d{2}");

    private ModelProdSalesFormulaLostHighlight() {
    }

    /** @return 标黄的格子数 */
    public static int mark(Workbook wb) {
        if (wb == null) {
            return 0;
        }
        Map<CellStyle, CellStyle> yellowByBase = new IdentityHashMap<CellStyle, CellStyle>();
        int marked = 0;
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null) {
                continue;
            }
            String name = sheet.getSheetName();
            boolean plant = ModelProdSalesSummaryModuleRollupSupport.countsAsPlantResultSheet(sheet);
            boolean summary = ModelProdSalesConstants.isSummarySheetName(name)
                    || ModelProdSalesConstants.isGroupSummarySheetName(name);
            if (!plant && !summary) {
                continue;
            }
            marked += markSheet(sheet, plant, yellowByBase);
        }
        return marked;
    }

    private static int markSheet(Sheet sheet, boolean plantSheet, Map<CellStyle, CellStyle> yellowByBase) {
        int header0 = findQuantityHeaderRow(sheet);
        if (header0 < 0) {
            return 0;
        }
        Row header = sheet.getRow(header0);
        int lastCol = header.getLastCellNum();
        if (lastCol <= 0) {
            return 0;
        }
        boolean[] weekCol = new boolean[lastCol];
        boolean[] monthOrTotalCol = new boolean[lastCol];
        boolean any = false;
        for (int c = 0; c < lastCol; c++) {
            String text = headerText(header.getCell(c));
            if (text == null) {
                continue;
            }
            if ("Total".equalsIgnoreCase(text) || MONTH_HEADER.matcher(text).matches()
                    || MONTH_HEADER_SHORT.matcher(text).matches()) {
                monthOrTotalCol[c] = true;
                any = true;
            } else if (WEEK_HEADER.matcher(text).matches()) {
                weekCol[c] = true;
                any = true;
            }
        }
        if (!any) {
            return 0;
        }
        boolean formulaEdition = countFormulaWeeks(sheet, header0, weekCol) > 0;
        int catCol = ModelProdSalesHeaderCatalog.plantCategoryColIndex();
        int marked = 0;
        int lastRow = sheet.getLastRowNum();
        for (int r = 0; r <= lastRow; r++) {
            if (r == header0) {
                continue;
            }
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            boolean bottleneckDataRow = plantSheet && r > header0 && isBottleneckMaterial(readText(row.getCell(catCol)));
            for (int c = 0; c < lastCol; c++) {
                boolean monthOrTotal = monthOrTotalCol[c];
                boolean week = weekCol[c];
                if (!monthOrTotal && !week) {
                    continue;
                }
                if (week && (!formulaEdition || bottleneckDataRow)) {
                    continue;
                }
                Cell cell = row.getCell(c);
                if (!isPureNumber(cell) || isBnDpRed(cell)) {
                    continue;
                }
                paintYellow(cell, yellowByBase);
                marked++;
            }
        }
        return marked;
    }

    private static int countFormulaWeeks(Sheet sheet, int header0, boolean[] weekCol) {
        int count = 0;
        int lastRow = sheet.getLastRowNum();
        for (int r = 0; r <= lastRow; r++) {
            if (r == header0) {
                continue;
            }
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = 0; c < weekCol.length; c++) {
                if (!weekCol[c]) {
                    continue;
                }
                Cell cell = row.getCell(c);
                if (cell != null && cell.getCellType() == CellType.FORMULA) {
                    count++;
                }
            }
        }
        return count;
    }

    private static int findQuantityHeaderRow(Sheet sheet) {
        int last = Math.min(sheet.getLastRowNum(), 24);
        int bestRow = -1;
        int bestScore = 0;
        for (int r = 0; r <= last; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            int score = 0;
            short lastCol = row.getLastCellNum();
            for (int c = 0; c < lastCol; c++) {
                String text = headerText(row.getCell(c));
                if (text == null) {
                    continue;
                }
                if (WEEK_HEADER.matcher(text).matches() || "Total".equalsIgnoreCase(text)) {
                    score += 2;
                } else if (MONTH_HEADER.matcher(text).matches() || MONTH_HEADER_SHORT.matcher(text).matches()) {
                    score += 1;
                }
            }
            if (score > bestScore) {
                bestScore = score;
                bestRow = r;
            }
        }
        return bestScore >= 2 ? bestRow : -1;
    }

    private static boolean isPureNumber(Cell cell) {
        if (cell == null) {
            return false;
        }
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA || type == CellType.BLANK || type == CellType.BOOLEAN) {
            return false;
        }
        if (type == CellType.NUMERIC) {
            return true;
        }
        if (type == CellType.STRING) {
            String t = cell.getStringCellValue();
            if (t == null) {
                return false;
            }
            t = t.trim();
            if (t.isEmpty() || "-".equals(t) || "—".equals(t)) {
                return false;
            }
            try {
                Double.parseDouble(t.replace(",", ""));
                return true;
            } catch (NumberFormatException ignored) {
                return false;
            }
        }
        return false;
    }

    private static boolean isBottleneckMaterial(String text) {
        if (text == null) {
            return false;
        }
        String t = text.replace(" ", "").replace("\u3000", "").trim();
        return BOTTLENECK_MATERIAL.equals(t);
    }

    private static boolean isBnDpRed(Cell cell) {
        CellStyle style = cell.getCellStyle();
        if (!(style instanceof XSSFCellStyle)) {
            return false;
        }
        XSSFCellStyle xs = (XSSFCellStyle) style;
        if (xs.getFillPattern() != FillPatternType.SOLID_FOREGROUND) {
            return false;
        }
        XSSFColor color = xs.getFillForegroundColorColor();
        if (color == null) {
            return false;
        }
        byte[] rgb = color.getRGB();
        if (rgb == null || rgb.length < 3) {
            return false;
        }
        int n = rgb.length;
        return (rgb[n - 3] & 0xFF) == RED_R
                && (rgb[n - 2] & 0xFF) == RED_G
                && (rgb[n - 1] & 0xFF) == RED_B;
    }

    private static void paintYellow(Cell cell, Map<CellStyle, CellStyle> yellowByBase) {
        CellStyle base = cell.getCellStyle();
        CellStyle yellow = yellowByBase.get(base);
        if (yellow == null) {
            Workbook wb = cell.getSheet().getWorkbook();
            yellow = wb.createCellStyle();
            if (base != null) {
                yellow.cloneStyleFrom(base);
            }
            if (yellow instanceof XSSFCellStyle) {
                ((XSSFCellStyle) yellow).setFillForegroundColor(
                        new XSSFColor(YELLOW_FILL, new DefaultIndexedColorMap()));
            } else {
                yellow.setFillForegroundColor(org.apache.poi.ss.usermodel.IndexedColors.YELLOW.getIndex());
            }
            yellow.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            yellowByBase.put(base, yellow);
        }
        cell.setCellStyle(yellow);
    }

    private static String headerText(Cell cell) {
        String text = readText(cell);
        return text == null ? null : text.trim();
    }

    private static String readText(Cell cell) {
        if (cell == null || cell.getCellType() != CellType.STRING) {
            return null;
        }
        String text = cell.getStringCellValue();
        if (text == null) {
            return null;
        }
        text = text.trim();
        return text.isEmpty() ? null : text;
    }
}
