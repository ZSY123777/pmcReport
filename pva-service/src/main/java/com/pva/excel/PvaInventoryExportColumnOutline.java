package com.pva.excel;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCol;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCols;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTOutlinePr;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTSheetFormatPr;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTSheetPr;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTWorksheet;

import java.util.List;

/**
 * 库存明细导出列折叠。按钮在分组右侧那一列上，分组自身默认隐藏。
 * 不用 POI {@code setColumnGroupCollapsed}：它会把右侧汇总列一并隐藏。
 */
public final class PvaInventoryExportColumnOutline {

    /**
     * 每组含首尾：前面的列隐藏，最后一列保持可见并放折叠按钮。
     * 第二处「物料分类」导出表头为「物料分类2」。
     * 「数量」是核对库存的主列，必须常显，所以账龄段从「30天内」才开始折。
     */
    private static final String[][] COLLAPSED_GROUPS = {
            {"工厂", "类"},
            {"物料描述", "仓库"},
            {"30天内", "价值-本月"},
            {"单价", "项目组"},
            {"物料分类2", "物料组描述"},
    };

    private PvaInventoryExportColumnOutline() {
    }

    public static void apply(Sheet sheet, List<String> headers) {
        applyGroups(sheet, headers, COLLAPSED_GROUPS);
    }

    public static void applyGroups(Sheet sheet, List<String> headers, String[][] groups) {
        XSSFSheet xssf = toXssfSheet(sheet);
        if (xssf == null || headers == null || headers.isEmpty()) {
            return;
        }
        int n = headers.size();
        boolean[] hidden = new boolean[n];
        boolean[] collapsed = new boolean[n];
        int[] level = new int[n];
        for (String[] range : groups) {
            if (range == null || range.length < 2) {
                continue;
            }
            int start = resolveGroupStart(headers, range[0]);
            int end = headerIndex(headers, range[1]);
            if (start < 0 || end < 0 || end <= start) {
                continue;
            }
            for (int c = start; c < end; c++) {
                hidden[c] = true;
                level[c] = 1;
                collapsed[c] = false;
            }
            hidden[end] = false;
            level[end] = 0;
            collapsed[end] = true;
        }
        xssf.setDisplayGuts(true);
        ensureOutlinePr(xssf);
        writeCols(xssf, n, hidden, collapsed, level);
    }

    /** 冻结列：数量及其左侧全部固定（split 列为数量右侧第一列）。 */
    public static int freezeColSplit(List<String> headers) {
        int qty = headerIndex(headers, "数量");
        return qty >= 0 ? qty + 1 : 0;
    }

    private static int resolveGroupStart(List<String> headers, String name) {
        if ("物料分类2".equals(name)) {
            int byPair = sapMaterialCategoryStart(headers);
            if (byPair >= 0) {
                return byPair;
            }
        }
        return headerIndex(headers, name);
    }

    /** 「物料分类」紧挨「物料分类描述」的一列（第二处物料分类）。 */
    private static int sapMaterialCategoryStart(List<String> headers) {
        for (int i = 0; i + 1 < headers.size(); i++) {
            if ("物料分类描述".equals(headers.get(i + 1))
                    && ("物料分类2".equals(headers.get(i)) || "物料分类".equals(headers.get(i)))) {
                return i;
            }
        }
        return -1;
    }

    private static int headerIndex(List<String> headers, String name) {
        if (name == null || name.isEmpty()) {
            return -1;
        }
        for (int i = 0; i < headers.size(); i++) {
            if (name.equals(headers.get(i))) {
                return i;
            }
        }
        return -1;
    }

    private static void ensureOutlinePr(XSSFSheet sheet) {
        CTWorksheet ct = sheet.getCTWorksheet();
        CTSheetFormatPr fmt = ct.isSetSheetFormatPr() ? ct.getSheetFormatPr() : ct.addNewSheetFormatPr();
        fmt.setOutlineLevelCol((short) 1);
        CTSheetPr pr = ct.isSetSheetPr() ? ct.getSheetPr() : ct.addNewSheetPr();
        CTOutlinePr outline = pr.isSetOutlinePr() ? pr.getOutlinePr() : pr.addNewOutlinePr();
        outline.setSummaryBelow(false);
        outline.setSummaryRight(true);
    }

    private static void writeCols(XSSFSheet sheet, int n, boolean[] hidden, boolean[] collapsed, int[] level) {
        CTWorksheet ct = sheet.getCTWorksheet();
        CTCols cols = ct.sizeOfColsArray() > 0 ? ct.getColsArray(0) : ct.addNewCols();
        Double[] width = new Double[n + 1];
        Boolean[] customWidth = new Boolean[n + 1];
        long[] style = new long[n + 1];
        boolean[] hasStyle = new boolean[n + 1];
        for (CTCol col : cols.getColList()) {
            int min = (int) col.getMin();
            int max = (int) col.getMax();
            for (int c = min; c <= max && c <= n; c++) {
                if (c < 1) {
                    continue;
                }
                if (col.isSetWidth()) {
                    width[c] = col.getWidth();
                }
                if (col.isSetCustomWidth()) {
                    customWidth[c] = col.getCustomWidth();
                }
                if (col.isSetStyle()) {
                    style[c] = col.getStyle();
                    hasStyle[c] = true;
                }
            }
        }
        for (int i = cols.sizeOfColArray() - 1; i >= 0; i--) {
            cols.removeCol(i);
        }
        int c = 1;
        while (c <= n) {
            int start = c;
            while (c <= n && same(c, start, hidden, collapsed, level, width, customWidth, style, hasStyle)) {
                c++;
            }
            int end = c - 1;
            int idx = start - 1;
            CTCol col = cols.addNewCol();
            col.setMin(start);
            col.setMax(end);
            if (width[start] != null) {
                col.setWidth(width[start]);
            }
            if (Boolean.TRUE.equals(customWidth[start])) {
                col.setCustomWidth(true);
            }
            if (hasStyle[start]) {
                col.setStyle(style[start]);
            }
            if (hidden[idx]) {
                col.setHidden(true);
            }
            if (level[idx] > 0) {
                col.setOutlineLevel((short) level[idx]);
            }
            if (collapsed[idx]) {
                col.setCollapsed(true);
            }
        }
    }

    private static boolean same(int col1, int start1, boolean[] hidden, boolean[] collapsed, int[] level,
                                Double[] width, Boolean[] customWidth, long[] style, boolean[] hasStyle) {
        int a = col1 - 1;
        int b = start1 - 1;
        return hidden[a] == hidden[b]
                && collapsed[a] == collapsed[b]
                && level[a] == level[b]
                && eq(width[col1], width[start1])
                && eq(customWidth[col1], customWidth[start1])
                && hasStyle[col1] == hasStyle[start1]
                && (!hasStyle[col1] || style[col1] == style[start1]);
    }

    private static boolean eq(Object x, Object y) {
        return x == null ? y == null : x.equals(y);
    }

    private static XSSFSheet toXssfSheet(Sheet sheet) {
        if (sheet instanceof XSSFSheet) {
            return (XSSFSheet) sheet;
        }
        if (sheet instanceof SXSSFSheet) {
            SXSSFSheet sx = (SXSSFSheet) sheet;
            return sx.getWorkbook().getXSSFWorkbook().getSheet(sx.getSheetName());
        }
        return null;
    }
}
