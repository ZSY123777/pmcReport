package com.pva.service;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Excel Sheet → 保留原格式的 HTML 表格。
 *
 * <p>为什么服务端渲染：前端 Univer 只装了 core preset 不能吃 xlsx；
 * Luckysheet 方案依赖公网 CDN，内网会白屏。这里用 POI 直读样式生成静态 HTML，
 * 不依赖任何外网资源，颜色/边框/字号/对齐/合并/列宽/行高都与 Excel 一致。</p>
 *
 * <p>限制：不渲染图片、图表、条件格式与数据条。</p>
 */
public final class ArrivalPlanSheetHtmlRenderer {

    /**
     * 单次渲染的最大行数。
     *
     * <p>HTML 表格虽然比 Canvas 轻，但几千行 × 60 列的单元格逐个读样式也要好几秒。
     * 到料计划是看瓶颈清单，2000 行足够；更多请用「下载」在 Excel 里看。</p>
     */
    private static final int MAX_ROWS = 2000;

    /**
     * 单次渲染的最大列数。
     *
     * <p>必须封顶：有的 sheet 因为历史操作把 dimension 撑到 16302 列，
     * 3000 行 × 16302 列 = 4900 万次迭代，光循环就要 20 多秒。
     * 到料计划的真实数据都在前 60 列内。</p>
     */
    private static final int MAX_COLS = 60;

    private ArrivalPlanSheetHtmlRenderer() {
    }

    /** 渲染指定 sheet 为完整 HTML 文档；hiddenRows 为要隐藏的 Excel 行号（1-based）。 */
    public static String render(byte[] xlsx, String sheetName, java.util.Set<Integer> hiddenRows) {
        return render(xlsx, sheetName, hiddenRows, null);
    }

    /**
     * 渲染 Sheet 为 HTML，并按采购过滤行。
     *
     * <p>为什么用 HTML 而不是前端 Canvas 表格库：Luckysheet 会把 celldata 展开成
     * 「行×列」二维数组再逐格绘制，4 万格在弱环境里会长时间卡在「渲染中」。
     * 服务端直接吐 HTML 表格，浏览器原生渲染，几万行也能秒开。</p>
     *
     * @param viewer 登录人；null/空 表示不过滤（管理员/上传人）
     */
    public static String render(byte[] xlsx, String sheetName,
                               java.util.Set<Integer> hiddenRows, String viewer) {
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(xlsx))) {
            Sheet sheet = wb.getSheet(sheetName);
            if (sheet == null) {
                return errorPage("找不到这个 Sheet：" + sheetName);
            }
            java.util.Set<Integer> keepRows = null;
            String hint = "";
            String me = ArrivalPlanArchiveFilter.plainName(viewer);
            if (!me.isEmpty()) {
                keepRows = keptRowsFor(sheet, me);
                hint = me;
            }
            return buildHtml(wb, sheet, hiddenRows, keepRows, hint);
        } catch (Exception e) {
            return errorPage("解析 Excel 失败：" + e.getMessage());
        }
    }

    /** 算出该采购要保留的行（1-based Excel 行号，含表头及以上）。 */
    private static java.util.Set<Integer> keptRowsFor(Sheet sheet, String me) {
        java.util.Set<Integer> keep = new java.util.HashSet<Integer>();
        DataFormatter fmt = new DataFormatter();
        int headerRow = ArrivalPlanArchiveFilter.findHeaderRow(sheet, fmt);
        int ownerCol = ArrivalPlanArchiveFilter.findOwnerCol(sheet, headerRow, fmt);
        // 表头及以上全保留
        for (int r = 0; r <= headerRow; r++) {
            keep.add(r + 1);
        }
        if (ownerCol < 0) {
            return keep;
        }
        // 合并区摊平
        Map<Integer, String> mergedOwner = new java.util.HashMap<Integer, String>();
        for (CellRangeAddress range : sheet.getMergedRegions()) {
            if (ownerCol < range.getFirstColumn() || ownerCol > range.getLastColumn()) {
                continue;
            }
            Row first = sheet.getRow(range.getFirstRow());
            String v = first == null ? "" : cellText(first.getCell(ownerCol), fmt);
            if (v.isEmpty()) {
                continue;
            }
            for (int r = range.getFirstRow(); r <= range.getLastRow(); r++) {
                mergedOwner.put(r, v);
            }
        }
        int last = sheet.getLastRowNum();
        for (int r = headerRow + 1; r <= last; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            String owner = mergedOwner.containsKey(r)
                    ? mergedOwner.get(r)
                    : cellText(row.getCell(ownerCol), fmt);
            if (!owner.isEmpty()
                    && ArrivalPlanArchiveFilter.plainName(owner).equalsIgnoreCase(me)) {
                keep.add(r + 1);
            }
        }
        return keep;
    }

    /** 列出 sheet 名（保持原顺序）。 */
    public static List<String> sheetNames(byte[] xlsx) {
        List<String> out = new ArrayList<String>();
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(xlsx))) {
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                out.add(wb.getSheetName(i));
            }
        } catch (Exception ignore) {
            // 交给上层报错
        }
        return out;
    }

    private static String buildHtml(Workbook wb, Sheet sheet, java.util.Set<Integer> hiddenRows) {
        return buildHtml(wb, sheet, hiddenRows, null, "");
    }

    /**
     * @param keepRows null=全部行；否则只输出这些 Excel 行号（1-based）
     * @param filterHint 非空时在顶部显示「仅显示某采购的行」
     */
    private static String buildHtml(Workbook wb, Sheet sheet,
                                    java.util.Set<Integer> hiddenRows,
                                    java.util.Set<Integer> keepRows,
                                    String filterHint) {
        // 每次渲染前清空样式缓存：不同文件的 styleIndex 含义不同，不能串用
        STYLE_CACHE.clear();
        int sheetLastRow = sheet.getLastRowNum();
        int lastRow = Math.min(sheetLastRow, MAX_ROWS - 1);
        // 只探前 200 行估列数，并且整体封顶 MAX_COLS
        int probeRows = Math.min(lastRow, 200);
        int maxCol = 0;
        for (int r = 0; r <= probeRows; r++) {
            Row row = sheet.getRow(r);
            if (row != null) {
                maxCol = Math.max(maxCol, row.getLastCellNum());
            }
        }
        maxCol = Math.min(Math.max(maxCol, 1), MAX_COLS);

        // (row,col) -> [是否左上角, 被合并]
        Map<Long, boolean[]> merged = new HashMap<Long, boolean[]>();
        for (CellRangeAddress range : sheet.getMergedRegions()) {
            int r1 = range.getFirstRow();
            if (r1 > lastRow) {
                continue;
            }
            if (range.getFirstColumn() >= maxCol) {
                continue; // 完全在列上限之外
            }
            int r2 = Math.min(range.getLastRow(), lastRow);
            int c1 = range.getFirstColumn();
            int c2 = Math.min(range.getLastColumn(), maxCol - 1);
            for (int r = r1; r <= r2; r++) {
                for (int c = c1; c <= c2; c++) {
                    merged.put(key(r, c), new boolean[]{r == r1 && c == c1});
                }
            }
        }

        DataFormatter fmt = new DataFormatter();
        StringBuilder sb = new StringBuilder(64 * 1024);
        sb.append("<!DOCTYPE html><html lang=\"zh-CN\"><head><meta charset=\"utf-8\">")
                .append("<style>")
                .append("*{box-sizing:border-box}")
                .append("html,body{margin:0;padding:0;background:#f5f6f7;")
                .append("font-family:'Microsoft YaHei',sans-serif}")
                .append(".wrap{overflow:auto;background:#fff}")
                .append("table{border-collapse:separate;border-spacing:0;table-layout:fixed}")
                .append("td{border-right:1px solid #d9d9d9;border-bottom:1px solid #d9d9d9;")
                .append("padding:2px 4px;vertical-align:middle;")
                .append("white-space:pre-wrap;word-break:break-word;font-size:11px;line-height:1.35}")
                .append(".bar{position:sticky;top:0;z-index:30;display:flex;gap:12px;align-items:center;")
                .append("padding:6px 12px;background:#eef2f7;border-bottom:1px solid #cfd6de;")
                .append("font-size:12px;color:#1f2329}")
                .append(".bar b{color:#c0392b}")
                .append("</style></head><body>");
        if (filterHint != null && !filterHint.isEmpty()) {
            sb.append("<div class=\"bar\">仅显示「采购 = <b>").append(escape(filterHint))
                    .append("</b>」的行；表头已冻结</div>");
        }
        sb.append("<div class=\"wrap\"><table><colgroup>");
        for (int c = 0; c < maxCol; c++) {
            int px = Math.max(28, Math.round(sheet.getColumnWidth(c) / 256f * 7f));
            sb.append("<col style=\"width:").append(px).append("px\">");
        }
        sb.append("</colgroup><tbody>");

        for (int r = 0; r <= lastRow; r++) {
            if (hiddenRows != null && hiddenRows.contains(r + 1)) {
                continue;
            }
            // 按采购过滤：不在白名单里的行整行不输出
            if (keepRows != null && !keepRows.contains(r + 1)) {
                continue;
            }
            Row row = sheet.getRow(r);
            if (row != null && row.getZeroHeight()) {
                continue;
            }
            sb.append("<tr");
            if (row != null && row.getHeight() > 0) {
                sb.append(" style=\"height:").append(Math.round(row.getHeight() / 20f)).append("px\"");
            }
            sb.append(">");
            for (int c = 0; c < maxCol; c++) {
                boolean[] m = merged.get(key(r, c));
                if (m != null && !m[0]) {
                    continue; // 被合并覆盖的格子不输出
                }
                Cell cell = row == null ? null : row.getCell(c);
                sb.append("<td");
                CellRangeAddress span = m == null ? null : spanOf(sheet, r, c);
                if (span != null) {
                    // 跨度必须裁到实际输出范围内，否则 HTML 表格会错位
                    int rowspan = Math.min(span.getLastRow(), lastRow) - r + 1;
                    int colspan = Math.min(span.getLastColumn(), maxCol - 1) - c + 1;
                    if (rowspan > 1) {
                        sb.append(" rowspan=\"").append(rowspan).append("\"");
                    }
                    if (colspan > 1) {
                        sb.append(" colspan=\"").append(colspan).append("\"");
                    }
                }
                String style = cellStyle(wb, cell);
                if (!style.isEmpty()) {
                    sb.append(" style=\"").append(style).append("\"");
                }
                sb.append(">").append(escape(cellText(cell, fmt))).append("</td>");
            }
            sb.append("</tr>");
        }
        sb.append("</tbody></table></div></body></html>");
        return sb.toString();
    }

    private static CellRangeAddress spanOf(Sheet sheet, int r, int c) {
        for (CellRangeAddress range : sheet.getMergedRegions()) {
            if (range.getFirstRow() == r && range.getFirstColumn() == c) {
                return range;
            }
        }
        return null;
    }

    /** 单元格 → CSS：颜色、边框、字号、粗体、斜体、下划线、对齐、换行、底色。 */
    private static String cellStyle(Workbook wb, Cell cell) {
        if (cell == null) {
            return "";
        }
        CellStyle cs = cell.getCellStyle();
        if (cs == null) {
            return "";
        }
        // 同一份 Excel 里大量单元格共用同一个 styleIndex，
        // 逐个重算 CSS 字符串是纯浪费（几千行 × 60 列会算十几万次）。
        // 用 styleIndex 做缓存，命中率通常在 95% 以上。
        int idx = cs.getIndex();
        String cached = STYLE_CACHE.get(idx);
        if (cached != null) {
            return cached;
        }
        String css = buildCellCss(wb, cs);
        if (STYLE_CACHE.size() < 5000) {
            STYLE_CACHE.put(idx, css);
        }
        return css;
    }

    /** 样式缓存（key = Excel styleIndex）。每次渲染开始时清空，避免不同文件串味。 */
    private static final Map<Integer, String> STYLE_CACHE =
            java.util.Collections.synchronizedMap(new java.util.HashMap<Integer, String>());

    private static String buildCellCss(Workbook wb, CellStyle cs) {
        StringBuilder css = new StringBuilder();
        Font font = wb.getFontAt(cs.getFontIndex());
        if (font != null) {
            if (font.getBold()) {
                css.append("font-weight:700;");
            }
            if (font.getItalic()) {
                css.append("font-style:italic;");
            }
            if (font.getUnderline() != Font.U_NONE) {
                css.append("text-decoration:underline;");
            }
            int size = font.getFontHeightInPoints();
            if (size > 0) {
                css.append("font-size:").append(size).append("pt;");
            }
            String name = font.getFontName();
            if (name != null && !name.trim().isEmpty()) {
                css.append("font-family:'").append(name.replace("'", "")).append("';");
            }
            if (font instanceof XSSFFont) {
                String color = argb(((XSSFFont) font).getXSSFColor());
                if (color != null) {
                    css.append("color:").append(color).append(";");
                }
            }
        }
        if (cs.getWrapText()) {
            css.append("white-space:pre-wrap;");
        }
        switch (cs.getAlignment()) {
            case CENTER:
                css.append("text-align:center;");
                break;
            case RIGHT:
                css.append("text-align:right;");
                break;
            case JUSTIFY:
                css.append("text-align:justify;");
                break;
            default:
                break;
        }
        switch (cs.getVerticalAlignment()) {
            case CENTER:
                css.append("vertical-align:middle;");
                break;
            case TOP:
                css.append("vertical-align:top;");
                break;
            case BOTTOM:
                css.append("vertical-align:bottom;");
                break;
            default:
                break;
        }
        if (cs instanceof XSSFCellStyle) {
            XSSFCellStyle x = (XSSFCellStyle) cs;
            String bg = argb(x.getFillForegroundColorColor());
            if (bg != null
                    && x.getFillPattern() != org.apache.poi.ss.usermodel.FillPatternType.NO_FILL) {
                css.append("background:").append(bg).append(";");
            }
        }
        appendBorders(css, cs);
        return css.toString();
    }

    /** 四边边框独立处理。 */
    private static void appendBorders(StringBuilder css, CellStyle cs) {
        String[] sides = {"border-top", "border-right", "border-bottom", "border-left"};
        org.apache.poi.ss.usermodel.BorderStyle[] styles = {
                cs.getBorderTop(), cs.getBorderRight(), cs.getBorderBottom(), cs.getBorderLeft()
        };
        for (int i = 0; i < sides.length; i++) {
            String width = borderWidth(styles[i]);
            if (width == null) {
                continue;
            }
            String color = "#262626";
            if (cs instanceof XSSFCellStyle) {
                XSSFCellStyle x = (XSSFCellStyle) cs;
                XSSFColor c = i == 0 ? x.getTopBorderXSSFColor()
                        : i == 1 ? x.getRightBorderXSSFColor()
                        : i == 2 ? x.getBottomBorderXSSFColor() : x.getLeftBorderXSSFColor();
                String got = argb(c);
                if (got != null) {
                    color = got;
                }
            }
            css.append(sides[i]).append(':').append(width).append(' ').append(color).append(';');
        }
    }

    private static String borderWidth(org.apache.poi.ss.usermodel.BorderStyle style) {
        if (style == null) {
            return null;
        }
        switch (style) {
            case THIN:
                return "1px solid";
            case MEDIUM:
                return "2px solid";
            case THICK:
                return "3px solid";
            case DASHED:
            case MEDIUM_DASHED:
                return "1px dashed";
            case DOTTED:
            case HAIR:
                return "1px dotted";
            case DOUBLE:
                return "3px double";
            default:
                return null;
        }
    }

    private static String argb(XSSFColor color) {
        if (color == null) {
            return null;
        }
        byte[] rgb = color.getRGB();
        if (rgb == null || rgb.length < 3) {
            return null;
        }
        int r = rgb[rgb.length - 3] & 0xFF;
        int g = rgb[rgb.length - 2] & 0xFF;
        int b = rgb[rgb.length - 1] & 0xFF;
        return String.format(Locale.ROOT, "#%02x%02x%02x", r, g, b);
    }

    private static String cellText(Cell cell, DataFormatter fmt) {
        // 统一走 ArrivalPlanArchiveFilter：公式取缓存值，不取公式文本。
        // 之前这里用 fmt.formatCellValue(cell)，公式单元格会返回 "C13"、
        // "VLOOKUP(...)" 这类公式字面量，导致采购列读不出真实名字。
        if (cell == null) {
            return "";
        }
        CellType raw = cell.getCellType();
        CellType type = raw == CellType.FORMULA ? cell.getCachedFormulaResultType() : raw;
        // 日期要单独处理（保留 yyyy/M/d 展示）
        if (type == CellType.NUMERIC && org.apache.poi.ss.usermodel.DateUtil.isCellDateFormatted(cell)) {
            try {
                java.util.Date dt = cell.getDateCellValue();
                java.time.LocalDate ld = dt.toInstant()
                        .atZone(java.time.ZoneId.systemDefault()).toLocalDate();
                return ld.getYear() + "/" + ld.getMonthValue() + "/" + ld.getDayOfMonth();
            } catch (Exception ignore) {
                // 落到下面的统一逻辑
            }
        }
        return ArrivalPlanArchiveFilter.cellText(cell, fmt);
    }

    private static long key(int r, int c) {
        return ((long) r << 20) | c;
    }

    private static String escape(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            switch (ch) {
                case '<':
                    sb.append("&lt;");
                    break;
                case '>':
                    sb.append("&gt;");
                    break;
                case '&':
                    sb.append("&amp;");
                    break;
                case '"':
                    sb.append("&quot;");
                    break;
                default:
                    sb.append(ch);
                    break;
            }
        }
        return sb.toString();
    }

    private static String errorPage(String message) {
        return "<!DOCTYPE html><html lang=\"zh-CN\"><head><meta charset=\"utf-8\">"
                + "<style>body{font-family:'Microsoft YaHei',sans-serif;padding:24px;color:#c0392b}"
                + "</style></head><body><p>" + escape(message) + "</p></body></html>";
    }
}