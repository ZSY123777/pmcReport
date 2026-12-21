package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 销售预测 / 瓶颈物料（及分厂「瓶颈投产-物料」）月周格：强制数量格式，并把文本数字收成数值。
 * 供生成产销收尾与填写模板写出后调用；公式格不动。
 */
public final class ModelProdSalesQuantityNumericSupport {

    private static final String QTY_FORMAT = "#,##0;-#,##0;\"-\"";

    private ModelProdSalesQuantityNumericSupport() {
    }

    /** 整本：项目表 + 厂别表。返回收成数值的格数。 */
    public static int applyWorkbook(Workbook wb) {
        if (wb == null) {
            return 0;
        }
        int total = 0;
        Map<String, CellStyle> styleCache = new HashMap<String, CellStyle>();
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            total += applySheet(wb.getSheetAt(i), styleCache);
        }
        return total;
    }

    /** 单表。 */
    public static int applySheet(Sheet sheet) {
        return applySheet(sheet, new HashMap<String, CellStyle>());
    }

    public static boolean isQuantityBiz(String label) {
        if (label == null) {
            return false;
        }
        String t = label.trim();
        if (t.isEmpty()) {
            return false;
        }
        if (ModelProdSalesConstants.isSalesForecastBizCategory(t)) {
            return true;
        }
        if ("瓶颈物料".equals(t) || "瓶颈投产-物料".equals(t)) {
            return true;
        }
        return false;
    }

    private static int applySheet(Sheet sheet, Map<String, CellStyle> styleCache) {
        if (sheet == null) {
            return 0;
        }
        int header0 = findHeaderRow(sheet);
        if (header0 < 0) {
            return 0;
        }
        int catCol = columnOf(sheet, header0, "业务分类");
        if (catCol < 0) {
            catCol = columnOf(sheet, header0, "类别");
        }
        if (catCol < 0) {
            return 0;
        }
        List<Integer> periodCols = periodCols(sheet, header0);
        if (periodCols.isEmpty()) {
            return 0;
        }
        int dataStart0 = header0 + 1;
        int lastRow = sheet.getLastRowNum();
        int fixed = 0;
        for (int r = dataStart0; r <= lastRow; r++) {
            String label = ModelProdSalesCellReader.read(sheet, r, catCol);
            if (!isQuantityBiz(label)) {
                continue;
            }
            for (int i = 0; i < periodCols.size(); i++) {
                int c = periodCols.get(i).intValue();
                if (coerceCell(sheet, r, c, styleCache)) {
                    fixed++;
                }
            }
        }
        return fixed;
    }

    /**
     * @return true 若把文本收成了数值，或补上了数量格式
     */
    private static boolean coerceCell(Sheet sheet, int row0, int col0,
                                      Map<String, CellStyle> styleCache) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            return false;
        }
        Cell cell = row.getCell(col0);
        if (cell == null) {
            return false;
        }
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA) {
            ensureQtyFormat(cell, styleCache);
            return false;
        }
        boolean changed = false;
        if (type == CellType.STRING) {
            Double num = parsePlainNumber(cell.getStringCellValue());
            if (num != null) {
                cell.setCellValue(num.doubleValue());
                changed = true;
            }
        }
        if (ensureQtyFormat(cell, styleCache)) {
            changed = true;
        }
        return changed;
    }

    private static boolean ensureQtyFormat(Cell cell, Map<String, CellStyle> styleCache) {
        if (cell == null) {
            return false;
        }
        CellStyle old = cell.getCellStyle();
        String oldFmt = "";
        if (old != null) {
            try {
                oldFmt = old.getDataFormatString();
            } catch (Exception ignored) {
                oldFmt = "";
            }
        }
        if (QTY_FORMAT.equals(oldFmt)) {
            return false;
        }
        // @ / text → 必须改；其它数量格式若已是数值可保留，但仍统一成约定格式
        boolean wasText = oldFmt != null && (oldFmt.contains("@")
                || oldFmt.toLowerCase(Locale.ROOT).contains("text"));
        CellStyle neu = qtyStyle(cell.getSheet().getWorkbook(), old, styleCache);
        cell.setCellStyle(neu);
        return wasText || !QTY_FORMAT.equals(oldFmt);
    }

    private static CellStyle qtyStyle(Workbook wb, CellStyle base, Map<String, CellStyle> cache) {
        short baseIdx = base == null ? -1 : base.getIndex();
        String key = baseIdx + "|" + QTY_FORMAT;
        CellStyle hit = cache.get(key);
        if (hit != null) {
            return hit;
        }
        CellStyle neu = wb.createCellStyle();
        if (base != null) {
            neu.cloneStyleFrom(base);
        }
        DataFormat df = wb.createDataFormat();
        neu.setDataFormat(df.getFormat(QTY_FORMAT));
        cache.put(key, neu);
        return neu;
    }

    private static Double parsePlainNumber(String text) {
        if (text == null) {
            return null;
        }
        String t = text.trim().replace(",", "").replace("，", "");
        if (t.isEmpty() || "-".equals(t) || t.endsWith("%")) {
            return null;
        }
        try {
            return Double.valueOf(Double.parseDouble(t));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static List<Integer> periodCols(Sheet sheet, int header0) {
        List<Integer> out = new ArrayList<Integer>();
        Row header = sheet.getRow(header0);
        if (header == null) {
            return out;
        }
        short last = header.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String label = ModelProdSalesCellReader.read(sheet, header0, c);
            if (isPeriodHeader(label)) {
                out.add(Integer.valueOf(c));
            }
        }
        return out;
    }

    private static boolean isPeriodHeader(String label) {
        if (label == null || label.trim().isEmpty()) {
            return false;
        }
        String t = label.trim();
        if (ModelProdSalesBundleAlignedLayout.parseWeekLabel(t) != null) {
            return true;
        }
        if (ModelProdSalesBundleAlignedLayout.parseMonthLabel(t) != null) {
            return true;
        }
        // 项目/分厂月列：yyyy-MM
        if (t.length() == 7 && t.charAt(4) == '-') {
            try {
                int y = Integer.parseInt(t.substring(0, 4));
                int m = Integer.parseInt(t.substring(5, 7));
                return y >= 2000 && m >= 1 && m <= 12;
            } catch (NumberFormatException ignored) {
                return false;
            }
        }
        return false;
    }

    private static int findHeaderRow(Sheet sheet) {
        if (sheet == null) {
            return -1;
        }
        int last = Math.min(sheet.getLastRowNum(), 80);
        for (int r = 0; r <= last; r++) {
            if (columnOf(sheet, r, "业务分类") >= 0 || columnOf(sheet, r, "类别") >= 0) {
                return r;
            }
        }
        int fallback = ModelProdSalesLayout.rowHeader() - 1;
        if (fallback >= 0 && fallback <= sheet.getLastRowNum()) {
            return fallback;
        }
        return -1;
    }

    private static int columnOf(Sheet sheet, int header0, String title) {
        if (sheet == null || title == null || title.isEmpty() || header0 < 0) {
            return -1;
        }
        Row header = sheet.getRow(header0);
        if (header == null) {
            return -1;
        }
        short last = header.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String h = ModelProdSalesCellReader.read(sheet, header0, c);
            if (title.equals(h == null ? "" : h.trim())) {
                return c;
            }
        }
        return -1;
    }
}
