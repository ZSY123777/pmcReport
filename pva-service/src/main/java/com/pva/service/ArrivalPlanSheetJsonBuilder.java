package com.pva.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Excel Sheet 转 Luckysheet 单元格模型（JSON）。
 *
 * <p>把解析放在后端：一份 9MB 的 xlsx 有几万个单元格，浏览器里下载 + JS 解析
 * 要十几秒还会卡住主线程。后端解析一次并缓存成精简 JSON，前端直接渲染。</p>
 *
 * <p>样式字段全部下发：字体/字号/颜色/加粗/斜体/删除线、背景色、四边框线、
 * 对齐、换行、合并单元格、列宽、行高、冻结窗格。</p>
 */
public final class ArrivalPlanSheetJsonBuilder {

    /** 单个 sheet 最多导出的行数（Luckysheet 一次性绘制，太多会卡） */
    private static final int MAX_ROWS = 800;

    /** 单个 sheet 最多导出的列数（有的 sheet 声明了 16302 列，必须封顶） */
    private static final int MAX_COLS = 60;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ArrivalPlanSheetJsonBuilder() {
    }

    /** 所有 sheet 名和规模，供前端建页签。 */
    public static Map<String, Object> index(byte[] xlsx) throws Exception {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        List<Map<String, Object>> sheets = new ArrayList<Map<String, Object>>();
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(xlsx))) {
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                Sheet s = wb.getSheetAt(i);
                if (s == null) {
                    continue;
                }
                Map<String, Object> item = new LinkedHashMap<String, Object>();
                item.put("name", s.getSheetName());
                item.put("rows", s.getLastRowNum() + 1);
                item.put("index", i);
                sheets.add(item);
            }
        }
        out.put("sheets", sheets);
        return out;
    }

    /** 构建单个 sheet 的 JSON。 */
    public static Map<String, Object> build(byte[] xlsx, String sheetName, int maxRows)
            throws Exception {
        return build(xlsx, sheetName, maxRows, null, null);
    }

    /** 构建单个 sheet 的 JSON，可按采购过滤行。 */
    public static Map<String, Object> build(byte[] xlsx, String sheetName, int maxRows,
                                            String viewer, Boolean seeAll) throws Exception {
        int limit = maxRows > 0 ? Math.min(maxRows, MAX_ROWS) : MAX_ROWS;
        boolean all = Boolean.TRUE.equals(seeAll) || viewer == null || viewer.trim().isEmpty();
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(xlsx))) {
            Sheet sheet = wb.getSheet(sheetName);
            if (sheet == null) {
                throw new IllegalArgumentException("找不到这个 Sheet：" + sheetName);
            }
            if (all) {
                return buildSheet(wb, sheet, limit);
            }
            return buildSheetFiltered(wb, sheet, limit, viewer);
        }
    }

    /** 序列化成前端可用的 JSON 字符串。 */
    public static String buildJson(byte[] xlsx, String sheetName, int maxRows) throws Exception {
        return buildJson(xlsx, sheetName, maxRows, null, null);
    }

    /** 序列化（可按采购过滤行）。 */
    public static String buildJson(byte[] xlsx, String sheetName, int maxRows,
                                   String viewer, Boolean seeAll) throws Exception {
        return MAPPER.writeValueAsString(build(xlsx, sheetName, maxRows, viewer, seeAll));
    }

    /** 全量构建（不做行过滤）。 */
    private static Map<String, Object> buildSheet(Workbook wb, Sheet sheet, int limit) {
        int lastRow = Math.min(sheet.getLastRowNum(), limit - 1);
        // 只探前 200 行估列数，并整体封顶
        int probeRows = Math.min(lastRow, 200);
        int maxCol = 0;
        for (int r = 0; r <= probeRows; r++) {
            Row row = sheet.getRow(r);
            if (row != null) {
                maxCol = Math.max(maxCol, row.getLastCellNum());
            }
        }
        maxCol = Math.min(Math.max(maxCol, 1), MAX_COLS);

        // 合并区：(row,col) -> {r,c,rs,cs}
        // 跨度必须限制在导出范围内，否则 Luckysheet 找不到格子会重复计算导致卡死
        Map<Long, int[]> mergedOf = new java.util.HashMap<Long, int[]>();
        Map<String, Object> mergeConfig = new LinkedHashMap<String, Object>();
        for (CellRangeAddress range : sheet.getMergedRegions()) {
            if (range.getFirstRow() > lastRow) {
                continue;
            }
            int mr = range.getFirstRow();
            int mc = range.getFirstColumn();
            if (mc >= maxCol) {
                continue;
            }
            int rs = Math.min(range.getLastRow(), lastRow) - mr + 1;
            int cs = Math.min(range.getLastColumn(), maxCol - 1) - mc + 1;
            if (rs <= 0 || cs <= 0) {
                continue;
            }
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("r", mr);
            m.put("c", mc);
            m.put("rs", rs);
            m.put("cs", cs);
            mergeConfig.put(mr + "_" + mc, m);
            for (int rr = mr; rr < mr + rs; rr++) {
                for (int cc = mc; cc < mc + cs; cc++) {
                    mergedOf.put(key(rr, cc), new int[]{mr, mc, rs, cs});
                }
            }
        }

        DataFormatter fmt = new DataFormatter();
        List<Map<String, Object>> celldata = new ArrayList<Map<String, Object>>();

        for (int r = 0; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            int rowLastCol = Math.min(row.getLastCellNum(), MAX_COLS);
            for (int c = 0; c < rowLastCol; c++) {
                Cell cell = row.getCell(c);
                int[] mg = mergedOf.get(key(r, c));
                boolean isAnchor = mg != null && mg[0] == r && mg[1] == c;
                // 被合并覆盖的非锚点格子由锚点负责渲染
                if (cell == null || (mg != null && !isAnchor)) {
                    continue;
                }
                Map<String, Object> st = styleMap(wb, cell);
                String text = cellText(cell, fmt);
                // 公式必须一起下发：Luckysheet 靠 f 字段展示公式，
                // 没有它，用户在单元格里看到的是「死值」而不是「=C9」。
                String formula = formulaOf(cell);
                if (text.isEmpty() && st.isEmpty() && !isAnchor && formula.isEmpty()) {
                    continue;
                }
                Map<String, Object> v = new LinkedHashMap<String, Object>();
                if (!text.isEmpty()) {
                    v.put("v", text);
                    v.put("m", text);
                }
                if (!formula.isEmpty()) {
                    v.put("f", formula);
                }
                Map<String, Object> ct = cellType(cell);
                if (!ct.isEmpty()) {
                    v.put("ct", ct);
                }
                v.putAll(st);
                if (isAnchor) {
                    Map<String, Object> mc = new LinkedHashMap<String, Object>();
                    mc.put("r", mg[0]);
                    mc.put("c", mg[1]);
                    mc.put("rs", mg[2]);
                    mc.put("cs", mg[3]);
                    v.put("mc", mc);
                }
                Map<String, Object> item = new LinkedHashMap<String, Object>();
                item.put("r", r);
                item.put("c", c);
                item.put("v", v);
                celldata.add(item);
            }
        }

        Map<String, Object> config = new LinkedHashMap<String, Object>();
        config.put("merge", mergeConfig);
        config.put("columnlen", columnWidths(sheet, maxCol));
        config.put("rowlen", rowHeights(sheet, lastRow));
        // Luckysheet 的边框必须放 config.borderInfo（数组），
        // 写在单元格 v.bd 里是内部渲染态，初始化时不会生效。
        List<Map<String, Object>> borderInfo = buildBorderInfo(wb, sheet, lastRow, maxCol);
        if (!borderInfo.isEmpty()) {
            config.put("borderInfo", borderInfo);
        }

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("name", sheet.getSheetName());
        out.put("celldata", celldata);
        out.put("config", config);
        out.put("row", Math.max(lastRow + 1, 100));
        out.put("column", Math.max(maxCol, 26));
        Map<String, Object> frozen = frozenOf(sheet);
        if (frozen != null) {
            out.put("frozen", frozen);
        }
        out.put("status", 1);
        out.put("rowMapOffset", 1); // 行号与 Excel 一致
        return out;
    }

    /** Excel 冻结窗格转 Luckysheet frozen（反射取，兼容不同 POI 版本）。 */
    private static Map<String, Object> frozenOf(Sheet sheet) {
        if (!(sheet instanceof XSSFSheet)) {
            return null;
        }
        try {
            Object pane = XSSFSheet.class.getMethod("getPaneInformation").invoke(sheet);
            if (pane == null) {
                return null;
            }
            int rowPos = (Integer) pane.getClass()
                    .getMethod("getHorizontalSplitPosition").invoke(pane);
            int colPos = (Integer) pane.getClass()
                    .getMethod("getVerticalSplitPosition").invoke(pane);
            if (rowPos <= 0 && colPos <= 0) {
                return null;
            }
            Map<String, Object> range = new LinkedHashMap<String, Object>();
            range.put("row_focus", Math.max(rowPos, 0));
            range.put("column_focus", Math.max(colPos, 0));
            Map<String, Object> f = new LinkedHashMap<String, Object>();
            f.put("type", rowPos > 0 && colPos > 0 ? "both" : rowPos > 0 ? "row" : "column");
            f.put("range", range);
            return f;
        } catch (Throwable ignore) {
            return null;
        }
    }

    private static Map<String, Object> columnWidths(Sheet sheet, int maxCol) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        int limit = Math.min(maxCol, MAX_COLS);
        for (int c = 0; c < limit; c++) {
            int width256 = sheet.getColumnWidth(c);
            if (width256 == sheet.getDefaultColumnWidth() * 256) {
                continue;
            }
            int px = Math.max(20, Math.round(width256 / 256f * 7f));
            out.put(String.valueOf(c), px);
        }
        return out;
    }

    private static Map<String, Object> rowHeights(Sheet sheet, int lastRow) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        float def = sheet.getDefaultRowHeightInPoints();
        for (int r = 0; r <= Math.min(lastRow, 600); r++) {
            Row row = sheet.getRow(r);
            if (row == null || row.getZeroHeight()) {
                continue;
            }
            float pts = row.getHeightInPoints();
            if (pts > 0 && Math.abs(pts - def) > 0.5f) {
                out.put(String.valueOf(r), Math.round(pts / 0.75f));
            }
        }
        return out;
    }

    /** 单元格类型：只写非默认值，减少 JSON 体积。 */
    private static Map<String, Object> cellType(Cell cell) {
        Map<String, Object> ct = new LinkedHashMap<String, Object>();
        CellType t = cell.getCellType();
        if (t == CellType.FORMULA) {
            t = cell.getCachedFormulaResultType();
        }
        if (t == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            ct.put("fa", "yyyy/m/d");
            ct.put("t", "d");
        } else if (t == CellType.NUMERIC) {
            ct.put("t", "n");
        } else if (t == CellType.BOOLEAN) {
            ct.put("t", "b");
        }
        return ct;
    }

    /** 样式转 Luckysheet 字段：字体/颜色/背景/对齐/框线。 */
    private static Map<String, Object> styleMap(Workbook wb, Cell cell) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        CellStyle cs = cell.getCellStyle();
        if (cs == null) {
            return out;
        }
        Font font = wb.getFontAt(cs.getFontIndex());
        if (font != null) {
            if (font.getBold()) {
                out.put("bl", 1);
            }
            if (font.getItalic()) {
                out.put("it", 1);
            }
            if (font.getUnderline() != Font.U_NONE) {
                out.put("un", 1);
            }
            if (font.getStrikeout()) {
                out.put("cl", 1);
            }
            int size = font.getFontHeightInPoints();
            if (size > 0) {
                out.put("fs", size);
            }
            String name = font.getFontName();
            if (name != null && !name.trim().isEmpty()) {
                out.put("ff", name);
            }
            // 字体颜色：先取扩展色，再退回索引色表
            String color = font instanceof XSSFFont
                    ? argb(((XSSFFont) font).getXSSFColor()) : null;
            if (color == null) {
                color = indexedColor(font.getColor());
            }
            if (color != null) {
                out.put("fc", color);
            }
        }
        // 背景色
        if (cs instanceof XSSFCellStyle) {
            XSSFCellStyle x = (XSSFCellStyle) cs;
            FillPatternType fp = x.getFillPattern();
            if (fp != null && fp != FillPatternType.NO_FILL) {
                String bg = argb(x.getFillForegroundColorColor());
                if (bg == null) {
                    bg = indexedColor(x.getFillForegroundColor());
                }
                if (bg != null) {
                    out.put("bg", bg);
                }
            }
        } else if (cs.getFillPattern() != FillPatternType.NO_FILL) {
            String bg = indexedColor(cs.getFillForegroundColor());
            if (bg != null) {
                out.put("bg", bg);
            }
        }
        // 横向对齐：0 居中 1 左 2 右
        switch (cs.getAlignment()) {
            case CENTER:
            case CENTER_SELECTION:
                out.put("ht", 0);
                break;
            case RIGHT:
                out.put("ht", 2);
                break;
            case LEFT:
            case JUSTIFY:
                out.put("ht", 1);
                break;
            default:
                break;
        }
        // 纵向：0 居中 1 上 2 下
        switch (cs.getVerticalAlignment()) {
            case CENTER:
                out.put("vt", 0);
                break;
            case TOP:
                out.put("vt", 1);
                break;
            case BOTTOM:
                out.put("vt", 2);
                break;
            default:
                break;
        }
        if (cs.getWrapText()) {
            out.put("tb", 1);
        }
        // 框线（之前漏了，导致整张表没有格线）
        Map<String, Object> bd = borders(cs);
        if (!bd.isEmpty()) {
            out.put("bd", bd);
        }
        return out;
    }

    /**
     * Excel 四边框线转 Luckysheet bd 结构。
     *
     * <p>字形：{@code {borderLeft:{style:1,color:'#000'}, ...}}；
     * style 取值 0 无 / 1 细实线 / 2 极细 / 3 虚线 / 4 点线 / 5 双线 /
     * 6 中虚线 / 7 粗虚线 / 8 中线 / 9 粗线 等。</p>
     */
    private static Map<String, Object> borders(CellStyle cs) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        String[] keys = {"borderLeft", "borderRight", "borderTop", "borderBottom"};
        BorderStyle[] styles = {
                cs.getBorderLeft(), cs.getBorderRight(), cs.getBorderTop(), cs.getBorderBottom()
        };
        for (int i = 0; i < keys.length; i++) {
            int st = luckysheetBorderStyle(styles[i]);
            if (st <= 0) {
                continue;
            }
            Map<String, Object> one = new LinkedHashMap<String, Object>();
            one.put("style", st);
            one.put("color", borderColor(cs, i));
            out.put(keys[i], one);
        }
        return out;
    }

    /** 取某一边的边框颜色（左/右/上/下）。 */
    private static String borderColor(CellStyle cs, int side) {
        String c = null;
        if (cs instanceof XSSFCellStyle) {
            XSSFCellStyle x = (XSSFCellStyle) cs;
            XSSFColor xc = side == 0 ? x.getLeftBorderXSSFColor()
                    : side == 1 ? x.getRightBorderXSSFColor()
                    : side == 2 ? x.getTopBorderXSSFColor()
                    : x.getBottomBorderXSSFColor();
            c = argb(xc);
        }
        if (c == null) {
            short idx = side == 0 ? cs.getLeftBorderColor()
                    : side == 1 ? cs.getRightBorderColor()
                    : side == 2 ? cs.getTopBorderColor()
                    : cs.getBottomBorderColor();
            c = indexedColor(idx);
        }
        return c == null ? "#000000" : c;
    }

    /** Excel BorderStyle 转 Luckysheet 数字编码。 */
    private static int luckysheetBorderStyle(BorderStyle s) {
        if (s == null) {
            return 0;
        }
        switch (s) {
            case THIN:
                return 1;
            case HAIR:
                return 2;
            case DASHED:
                return 3;
            case DOTTED:
                return 4;
            case DOUBLE:
                return 5;
            case MEDIUM_DASHED:
                return 6;
            case DASH_DOT:
                return 7;
            case MEDIUM:
                return 8;
            case THICK:
                return 9;
            case MEDIUM_DASH_DOT:
                return 10;
            case DASH_DOT_DOT:
                return 11;
            case MEDIUM_DASH_DOT_DOT:
                return 12;
            case NONE:
            default:
                return 0;
        }
    }

    /** Excel 索引色转 #rrggbb。 */
    private static String indexedColor(short idx) {
        if (idx == Font.COLOR_NORMAL || idx < 0) {
            return null;
        }
        String[] palette = {
                "#000000", "#FFFFFF", "#FF0000", "#00FF00", "#0000FF", "#FFFF00", "#FF00FF",
                "#00FFFF", "#000000", "#FFFFFF", "#FF0000", "#00FF00", "#0000FF", "#FFFF00",
                "#FF00FF", "#00FFFF", "#800000", "#008000", "#000080", "#808000", "#800080",
                "#008080", "#C0C0C0", "#808080", "#9999FF", "#993366", "#FFFFCC", "#CCFFFF",
                "#660066", "#FF8080", "#0066CC", "#CCCCFF", "#000080", "#FF00FF", "#FFFF00",
                "#00FFFF", "#800080", "#800000", "#008080", "#0000FF", "#00CCFF", "#CCFFFF",
                "#CCFFCC", "#FFFF99", "#99CCFF", "#FF99CC", "#CC99FF", "#FFCC99", "#3366FF",
                "#33CCCC", "#99CC00", "#FFCC00", "#FF9900", "#FF6600", "#666699", "#969696",
                "#003366", "#339966", "#003300", "#333300", "#993300", "#993366", "#333399",
                "#333333"
        };
        int i = idx & 0xFF;
        return i < palette.length ? palette[i] : null;
    }

    /** 取单元格公式原文（不带前导 =），非公式返回空串。 */
    private static String formulaOf(Cell cell) {
        if (cell == null) {
            return "";
        }
        CellType t = cell.getCellType();
        if (t != CellType.FORMULA) {
            return "";
        }
        try {
            String f = cell.getCellFormula();
            if (f == null || f.trim().isEmpty()) {
                return "";
            }
            f = f.trim();
            return f.startsWith("=") ? f.substring(1) : f;
        } catch (Exception e) {
            return "";
        }
    }

    /**
     * 取某行的采购值，兼容「=C9 这种沿用上一行」的公式。
     *
     * <p>到料计划里很多采购列写的是 {@code =C9}（复制上一行的采购名）。
     * 如果文件保存时没有缓存计算结果，POI 读出来就是空值，
     * 会导致这一行被误判成「别人的行」而隐藏。</p>
     *
     * <p>策略：值为空时，若是「同行上方单元格」的引用公式（如 =C9），
     * 就沿着公式往上找最近一个非空值。</p>
     */
    private static String ownerOfRow(Sheet sheet, int rowIdx, int ownerCol,
                                     DataFormatter fmt, Map<Integer, String> mergedOwner) {
        if (ownerCol < 0) {
            return "";
        }
        if (mergedOwner.containsKey(rowIdx)) {
            return mergedOwner.get(rowIdx);
        }
        String v = ownerValueAt(sheet, rowIdx, ownerCol, fmt, 0);
        return v;
    }

    /** 递归向上追溯「=C9」这类同行引用公式，最多追 50 层防止环。 */
    private static String ownerValueAt(Sheet sheet, int rowIdx, int col,
                                       DataFormatter fmt, int depth) {
        if (depth > 50 || rowIdx < 0) {
            return "";
        }
        Row row = sheet.getRow(rowIdx);
        if (row == null) {
            return "";
        }
        Cell cell = row.getCell(col);
        if (cell == null) {
            return "";
        }
        String f = formulaOf(cell);
        // 关键：公式单元格优先看「是否引用上一行」。
        // 因为 POI 读公式的缓存值经常是 0 或空，直接用会把 "0" 当采购名。
        if (!f.isEmpty()) {
            String ref = f.replace("=", "").replace("$", "").trim().toUpperCase(Locale.ROOT);
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("^([A-Z]+)(\\d+)$").matcher(ref);
            if (m.matches()) {
                int refCol = colOfLetters(m.group(1));
                int refRow = Integer.parseInt(m.group(2)) - 1;
                if (refCol == col && refRow >= 0 && refRow < rowIdx) {
                    // 是「引用同一列上方的单元格」：向上追溯
                    String up = ownerValueAt(sheet, refRow, col, fmt, depth + 1);
                    if (!up.isEmpty()) {
                        return up;
                    }
                }
            }
            // 不是向上引用：退回缓存值（但过滤掉无意义的 0）
            String cache = cellText(cell, fmt);
            return "0".equals(cache) ? "" : cache;
        }
        // 普通单元格
        return cellText(cell, fmt);
    }

    /** A→0, B→1, ... AA→26 */
    private static int colOfLetters(String letters) {
        int n = 0;
        for (int i = 0; i < letters.length(); i++) {
            n = n * 26 + (letters.charAt(i) - 'A' + 1);
        }
        return n - 1;
    }

    /**
     * 构建 Luckysheet 的 config.borderInfo。
     *
     * <p>每个单元格最多拆成 4 条（左/右/上/下），再把「边框属性完全一致且在同一行/
     * 同一列连续」的相邻单元格合并成一个 range，避免几万条记录把 JSON 撑爆。</p>
     *
     * <p>Luckysheet 结构：{@code {rangeType:'range', borderType:'border-all',
     * style:1, color:'#000', range:[{row:[r1,r2], column:[c1,c2]}]}}</p>
     */
    private static List<Map<String, Object>> buildBorderInfo(Workbook wb, Sheet sheet,
                                                             int lastRow, int maxCol) {
        // key = borderType + style + color，value = 该组合覆盖的矩形列表
        // 简化策略：按「行」收集连续同色同线型的列区间，最省事且效果正确
        Map<String, List<int[]>> byStyle = new LinkedHashMap<String, List<int[]>>();
        String[] types = {"border-left", "border-right", "border-top", "border-bottom"};

        for (int r = 0; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            int rowLastCol = Math.min(row.getLastCellNum(), MAX_COLS);
            for (int c = 0; c < rowLastCol; c++) {
                Cell cell = row.getCell(c);
                if (cell == null) {
                    continue;
                }
                CellStyle cs = cell.getCellStyle();
                if (cs == null) {
                    continue;
                }
                BorderStyle[] styles = {
                        cs.getBorderLeft(), cs.getBorderRight(),
                        cs.getBorderTop(), cs.getBorderBottom()
                };
                for (int i = 0; i < 4; i++) {
                    int st = luckysheetBorderStyle(styles[i]);
                    if (st <= 0) {
                        continue;
                    }
                    String color = borderColor(cs, i);
                    String key = types[i] + "|" + st + "|" + color;
                    List<int[]> rects = byStyle.get(key);
                    if (rects == null) {
                        rects = new ArrayList<int[]>();
                        byStyle.put(key, rects);
                    }
                    // 尝试与同类型的最后一个矩形合并（同一行且列相邻）
                    boolean merged = false;
                    for (int j = rects.size() - 1; j >= 0 && j >= rects.size() - 3; j--) {
                        int[] rc = rects.get(j);
                        if (rc[0] == r && rc[1] == r && rc[3] == c - 1) {
                            rc[3] = c;
                            merged = true;
                            break;
                        }
                        if (rc[2] == c && rc[3] == c && rc[1] == r - 1) {
                            rc[1] = r;
                            merged = true;
                            break;
                        }
                    }
                    if (!merged) {
                        rects.add(new int[]{r, r, c, c});
                    }
                }
            }
        }

        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Map.Entry<String, List<int[]>> e : byStyle.entrySet()) {
            String[] parts = e.getKey().split("\\|", 3);
            String type = parts[0];
            int style = Integer.parseInt(parts[1]);
            String color = parts[2];
            for (int[] rc : e.getValue()) {
                Map<String, Object> range = new LinkedHashMap<String, Object>();
                List<Integer> rows = new ArrayList<Integer>();
                rows.add(rc[0]);
                rows.add(rc[1]);
                List<Integer> cols = new ArrayList<Integer>();
                cols.add(rc[2]);
                cols.add(rc[3]);
                range.put("row", rows);
                range.put("column", cols);

                Map<String, Object> item = new LinkedHashMap<String, Object>();
                item.put("rangeType", "range");
                item.put("borderType", type);
                item.put("style", style);
                item.put("color", color);
                List<Map<String, Object>> ranges = new ArrayList<Map<String, Object>>();
                ranges.add(range);
                item.put("range", ranges);
                out.add(item);
            }
        }
        return out;
    }

    /**
     * Excel 颜色转 #rrggbb。
     *
     * <p>关键：必须用 {@code getRGBWithTint()} 而不是 {@code getRGB()}。
     * Excel 里大量颜色是「主题色 + 亮度(tint)」表示，例如深蓝底上的白字
     * 往往写的是 theme=0(白) + tint=-0.5。直接 {@code getRGB()} 对这类颜色
     * 返回 null，字体颜色就丢了 —— 表现就是「字是虚的 / 看不见」。</p>
     */
    private static String argb(XSSFColor color) {
        if (color == null) {
            return null;
        }
        byte[] rgb = null;
        // 先走 tint 计算（能正确处理主题色）
        try {
            rgb = color.getRGBWithTint();
        } catch (Exception ignore) {
            // 老版本 POI 没有该方法
        }
        if (rgb == null || rgb.length < 3) {
            try {
                rgb = color.getRGB();
            } catch (Exception ignore) {
                return null;
            }
        }
        if (rgb == null || rgb.length < 3) {
            return null;
        }
        int r = rgb[rgb.length - 3] & 0xFF;
        int g = rgb[rgb.length - 2] & 0xFF;
        int b = rgb[rgb.length - 1] & 0xFF;
        // 全白/全黑是有效颜色，不能当「未设置」丢掉
        return String.format(Locale.ROOT, "#%02x%02x%02x", r, g, b);
    }

    private static String cellText(Cell cell, DataFormatter fmt) {
        // 统一口径：公式取缓存值，不取公式文本（"C13"/"VLOOKUP(...)"）。
        // 采购列大量用「=上一行」引用，formatCellValue 会读出公式串而不是人名。
        if (cell == null) {
            return "";
        }
        CellType raw = cell.getCellType();
        CellType type = raw == CellType.FORMULA ? cell.getCachedFormulaResultType() : raw;
        // 日期保留 yyyy/M/d 展示
        if (type == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            try {
                java.util.Date dt = cell.getDateCellValue();
                java.time.LocalDate ld = dt.toInstant()
                        .atZone(java.time.ZoneId.systemDefault()).toLocalDate();
                return ld.getYear() + "/" + ld.getMonthValue() + "/" + ld.getDayOfMonth();
            } catch (Exception ignore) {
                // 落到统一逻辑
            }
        }
        if (type == CellType.NUMERIC) {
            double d = cell.getNumericCellValue();
            if (d == Math.rint(d) && !Double.isInfinite(d) && Math.abs(d) < 1e15) {
                return String.valueOf((long) d);
            }
            return trimZeros(d);
        }
        return ArrivalPlanArchiveFilter.cellText(cell, fmt);
    }

    private static String trimZeros(double d) {
        String s = String.valueOf(d);
        if (s.contains(".") && s.length() > 12) {
            s = String.format(Locale.ROOT, "%.4f", d);
            while (s.endsWith("0")) {
                s = s.substring(0, s.length() - 1);
            }
            if (s.endsWith(".")) {
                s = s.substring(0, s.length() - 1);
            }
        }
        return s;
    }

    /** (row, col) 转 long 键。 */
    private static long key(int r, int c) {
        return ((long) r << 20) | c;
    }

    /**
     * 按采购过滤行：<b>保留原行号</b>，只把不属于本人的行隐藏（rowhidden）。
     *
     * <p>这就是 Excel「按采购筛选」的效果：原表第 1、2、100 行在你的视图里
     * 仍然是第 1、2、100 行，中间 3~99 行被隐藏但行号不压缩。
     * 好处：任何人看到的行号与 Excel 完全一致，沟通时说「第 137 行」对得上。</p>
     *
     * <p>隐藏行<b>不可展开</b>：数据本身不下发，前端即使取消隐藏也是空白。</p>
     */
    private static Map<String, Object> buildSheetFiltered(Workbook wb, Sheet sheet,
                                                          int limit, String viewer) {
        int scanLastRow = sheet.getLastRowNum();
        String me = ArrivalPlanArchiveFilter.plainName(viewer);

        DataFormatter probeFmt = new DataFormatter();
        int headerRow = ArrivalPlanArchiveFilter.findHeaderRow(sheet, probeFmt);
        int ownerCol = ArrivalPlanArchiveFilter.findOwnerCol(sheet, headerRow, probeFmt);

        // 合并区摊平：采购列跨行合并时下面几行本身没有值
        Map<Integer, String> mergedOwner = new LinkedHashMap<Integer, String>();
        if (ownerCol >= 0) {
            for (CellRangeAddress range : sheet.getMergedRegions()) {
                if (ownerCol < range.getFirstColumn() || ownerCol > range.getLastColumn()) {
                    continue;
                }
                Row first = sheet.getRow(range.getFirstRow());
                String v = first == null ? "" : cellText(first.getCell(ownerCol), probeFmt);
                if (v.isEmpty()) {
                    continue;
                }
                for (int r = range.getFirstRow(); r <= range.getLastRow(); r++) {
                    mergedOwner.put(r, v);
                }
            }
        }

        // 算出「要隐藏的行」（1-based 行号），行号保持不变
        List<Integer> hidden = new ArrayList<Integer>();
        int mineCount = 0;
        for (int r = headerRow + 1; r <= scanLastRow; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            // 用 ownerOfRow 而不是直接读单元格：
            // 采购列经常写 =C9（沿用上一行），缓存值可能为空
            String owner = ownerOfRow(sheet, r, ownerCol, probeFmt, mergedOwner);
            boolean mine = ownerCol >= 0 && !owner.isEmpty()
                    && ArrivalPlanArchiveFilter.plainName(owner).equalsIgnoreCase(me);
            if (mine) {
                mineCount++;
            } else {
                hidden.add(r + 1);
            }
        }

        // 单元格数据按全量构建（行号与 Excel 一致），但把别人的行整行剔除，
        // 这样即使前端取消隐藏也看不到别人的数据。
        Map<String, Object> out = buildSheet(wb, sheet, limit);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> all = (List<Map<String, Object>>) out.get("celldata");
        List<Map<String, Object>> kept = new ArrayList<Map<String, Object>>();
        java.util.Set<Integer> hiddenSet = new java.util.HashSet<Integer>(hidden);
        for (Map<String, Object> cell : all) {
            int r1 = ((Number) cell.get("r")).intValue();
            if (!hiddenSet.contains(r1 + 1)) {
                kept.add(cell);
            }
        }
        out.put("celldata", kept);

        Map<String, Object> rowHidden = new LinkedHashMap<String, Object>();
        for (Integer h : hidden) {
            if (h <= limit) {
                rowHidden.put(String.valueOf(h - 1), 0);
            }
        }
        out.put("rowhidden", rowHidden);
        out.put("filteredBy", me);
        out.put("keptRows", mineCount);
        out.put("hiddenRows", hidden.size());
        out.put("rowMapMode", "native"); // 行号与原 Excel 完全一致
        return out;
    }
}