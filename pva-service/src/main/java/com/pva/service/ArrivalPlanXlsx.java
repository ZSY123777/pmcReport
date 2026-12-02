package com.pva.service;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

/**
 * 导出「到料计划」xlsx，样式与页面（Univer 网格）逐项对齐：
 * <ul>
 *   <li>表头：蓝底 #0070C0 + 白字加粗 + 居中，四周细边框</li>
 *   <li>数据：微软雅黑 10；深灰 #262626 细边框</li>
 *   <li>左侧 A~备注区：组内不画横线，只在组首/组尾画线（页面即是这个观感）；项目..制程同组合并</li>
 *   <li>机种列及向右：保留完整网格横线</li>
 *   <li>备注列：紧急/停线 → 红底白字；高风险/预警 → 黄底 #C00000 字</li>
 *   <li>总需求灰底、总缺口浅黄、订单缺口浅绿；时间列负数浅红字</li>
 * </ul>
 * 导出的文件可原样导入：列序、行序、空单元格都与页面/snapshot 一致。
 */
public final class ArrivalPlanXlsx {

    /** M 列「备注」(0-based) */
    static final int RISK_COL = 12;
    /** 机种列：自此列向右才是「值区」，底色与完整网格从这里开始 */
    static final int MODEL_COL_FALLBACK = 14;
    /** 时间列起点：A~T 是 20 个固定列，U 起是周/时间列 */
    static final int TIME_COL_START = 20;

    static final String FONT_NAME = "微软雅黑";
    static final String HDR_BG = "0070C0";
    static final String HDR_FG = "FFFFFF";
    static final String BORDER_RGB = "262626";
    static final String BG_TOTAL_DEMAND = "EDEDED";
    static final String BG_TOTAL_GAP = "FFFF99";
    static final String BG_ORDER_GAP = "C6E0B4";
    static final String BG_RISK_HIGH = "FFFF00";
    static final String FG_RISK_HIGH = "C00000";
    static final String BG_RISK_EMERGENCY = "FF0000";
    static final String FG_RISK_EMERGENCY = "FFFFFF";
    static final String BG_NUM_NEG = "FFC7CE";
    static final String FG_NUM_NEG = "9C0006";

    /**
     * 导出时追加的隐藏列：记录该行在飞书里的真实行号。
     * 导入时按它精确回写，不再靠「A~N 内容逐行滑窗比对」，
     * 避免用户改了一个数字就整段错位、把几百行误判成新增。
     */
    static final String ROWNO_HEADER = "飞书行号（勿删勿改）";

    private ArrivalPlanXlsx() {
    }

    /**
     * @param sheetName 工作表名
     * @param headers   第 1 行表头（页面第 8 行）
     * @param rows      数据行，第 2 行起（已按登录人过滤）
     * @param rowNos    每行对应的飞书 Excel 行号，与 rows 一一对应；为 null 则不写隐藏列
     */
    public static byte[] build(String sheetName, List<String> headers, List<List<Object>> rows,
                               List<Integer> rowNos) {
        List<String> hs = headers == null ? new ArrayList<>() : new ArrayList<>(headers);
        List<List<Object>> rs = rows == null ? new ArrayList<>() : rows;
        boolean track = rowNos != null && !rowNos.isEmpty();
        int colCount = Math.max(1, hs.size());
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet(safeSheetName(sheetName));
            Styles styles = new Styles(wb);

            int projectCol = findCol(hs, h -> h.contains("项目"), 0);
            int typeCol = findCol(hs, h -> h.equals("类型"), 1);
            int ownerCol = findCol(hs, h -> h.equals("采购"), 2);
            int processCol = findCol(hs, h -> h.equals("制程"), 3);
            int remarkCol = findCol(hs, h -> h.contains("备注"), RISK_COL);
            int modelTypeCol = findCol(hs, h -> h.contains("机种类型"), 13);
            int modelCol = findCol(hs, h -> h.equals("机种"), MODEL_COL_FALLBACK);
            int gapTypeCol = lastCol(hs, h -> h.equals("类型"), Math.min(19, colCount - 1));
            int colorFrom = clamp(modelCol >= 0 ? modelCol : MODEL_COL_FALLBACK, 0, colCount - 1);
            int throughCol = Math.max(Math.max(remarkCol, modelTypeCol), colorFrom - 1);

            // ---- 表头 ----
            Row hdr = sheet.createRow(0);
            hdr.setHeightInPoints(27f);
            XSSFCellStyle hdrStyle = styles.header();
            for (int c = 0; c < colCount; c++) {
                Cell cell = hdr.createCell(c);
                cell.setCellValue(formatHeaderText(raw(hs, c)));
                cell.setCellStyle(hdrStyle);
            }
            if (track) {
                // 隐藏列：飞书行号，导入时按它精确回写
                Cell rnCell = hdr.createCell(colCount);
                rnCell.setCellValue(ROWNO_HEADER);
                rnCell.setCellStyle(hdrStyle);
            }

            // ---- 分组：项目+类型+采购+制程 四元组定界；四列皆空视为续行 ----
            int n = rs.size();
            int[] gStart = new int[n];
            int[] gEnd = new int[n];
            buildGroups(rs, new int[]{projectCol, typeCol, ownerCol, processCol}, gStart, gEnd);

            // ---- 数据 ----
            for (int i = 0; i < n; i++) {
                List<Object> line = rs.get(i);
                Row row = sheet.createRow(i + 1);
                row.setHeightInPoints(19.5f);
                boolean first = i == gStart[i];
                boolean last = i == gEnd[i];
                String kind = rowKind(line, typeCol, gapTypeCol, modelCol);
                String risk = cellText(line, RISK_COL);

                for (int c = 0; c < colCount; c++) {
                    Cell cell = row.createCell(c);
                    String text = cellText(line, c);
                    writeValue(cell, text);

                    // 横线：左侧组内不画，机种列向右画满
                    boolean bt;
                    boolean bb;
                    if (c >= colorFrom) {
                        bt = i > 0;
                        bb = true;
                    } else if (c <= throughCol) {
                        bt = first;
                        bb = last;
                    } else {
                        bt = false;
                        bb = false;
                    }

                    String bg = null;
                    String fg = null;
                    boolean bold = false;
                    if (c == RISK_COL) {
                        if (risk.contains("紧急") || risk.contains("停线")) {
                            bg = BG_RISK_EMERGENCY;
                            fg = FG_RISK_EMERGENCY;
                            bold = true;
                        } else if (risk.contains("高风险") || risk.contains("预警")) {
                            bg = BG_RISK_HIGH;
                            fg = FG_RISK_HIGH;
                            bold = true;
                        }
                    }
                    if (bg == null && c >= colorFrom) {
                        if ("total_demand".equals(kind)) {
                            bg = BG_TOTAL_DEMAND;
                        } else if ("order_gap".equals(kind)) {
                            bg = BG_ORDER_GAP;
                        } else if ("total_gap".equals(kind)) {
                            bg = BG_TOTAL_GAP;
                        }
                    }
                    if (bg == null && c >= TIME_COL_START) {
                        Double v = tryNum(text);
                        if (v != null && v.doubleValue() < 0) {
                            bg = BG_NUM_NEG;
                            fg = FG_NUM_NEG;
                        }
                    }

                    int size = c == projectCol ? 12 : 10;
                    String align = c == projectCol ? "center" : (c >= TIME_COL_START ? "right" : "left");
                    cell.setCellStyle(styles.cell(bg, fg, bold, size, align, bt, bb, true, true));
                }
                if (track) {
                    Integer rn = i < rowNos.size() ? rowNos.get(i) : null;
                    Cell rnCell = row.createCell(colCount);
                    if (rn != null && rn.intValue() > 0) {
                        rnCell.setCellValue(rn.intValue());
                    }
                    rnCell.setCellStyle(styles.cell("#F2F2F2", "808080", false, 9, "center",
                            false, false, false, false));
                }
            }

            // 不做真实合并：页面也是靠「组内不画横线 + 续行留空」呈现分组，合并会让导入回写错位。

            // ---- 列宽 / 冻结首行 ----
            for (int c = 0; c < colCount; c++) {
                String h = raw(hs, c).replace("\n", "");
                int px = Math.min(160, Math.max(72, h.length() * 12 + 24));
                sheet.setColumnWidth(c, Math.min(255 * 256, Math.max(8 * 256, Math.round(px / 7.0f * 256))));
            }
            sheet.setDefaultRowHeightInPoints(19.5f);
            sheet.createFreezePane(0, 1);
            if (track) {
                // 行号列默认隐藏：用户看不到也改不了，但导入仍能读到
                sheet.setColumnHidden(colCount, true);
            }

            ByteArrayOutputStream bos = new ByteArrayOutputStream(256 * 1024);
            wb.write(bos);
            return bos.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("生成 xlsx 失败: " + ex.getMessage(), ex);
        }
    }

    /** 只把「纯数字且回写后完全一致」的值写成数值，其余写文本（保住 160-2336 / 600,201 / 前导零） */
    private static void writeValue(Cell cell, String text) {
        if (text.isEmpty()) {
            return;
        }
        if (text.matches("-?\\d{1,15}(\\.\\d+)?")) {
            boolean leadingZero = text.length() > 1 && text.charAt(0) == '0'
                    || text.startsWith("-0") && text.length() > 2 && text.charAt(1) == '0';
            if (!leadingZero) {
                try {
                    cell.setCellValue(Double.parseDouble(text));
                    return;
                } catch (NumberFormatException ignored) {
                    // 落到文本
                }
            }
        }
        cell.setCellValue(text);
    }

    /** 分组边界（与页面 buildProjectGroups 一致）：页面不真合并，靠组内无横线 + 续行留空呈现 */
    private static void buildGroups(List<List<Object>> rows, int[] leaderCols,
                                    int[] gStart, int[] gEnd) {
        int n = rows.size();
        if (n == 0) {
            return;
        }
        String[] cur = new String[]{"", "", "", ""};
        int start = 0;
        for (int i = 0; i < n; i++) {
            List<Object> line = rows.get(i);
            boolean breaks = false;
            for (int k = 0; k < leaderCols.length; k++) {
                String v = cellText(line, leaderCols[k]);
                if (v.isEmpty()) {
                    continue;
                }
                if (!cur[k].isEmpty() && !cur[k].equals(v)) {
                    breaks = true;
                }
            }
            if (i > start && breaks) {
                for (int t = start; t < i; t++) {
                    gStart[t] = start;
                    gEnd[t] = i - 1;
                }
                start = i;
            }
            for (int k = 0; k < leaderCols.length; k++) {
                String v = cellText(line, leaderCols[k]);
                if (!v.isEmpty()) {
                    cur[k] = v;
                }
            }
        }
        for (int t = start; t < n; t++) {
            gStart[t] = start;
            gEnd[t] = n - 1;
        }
    }

    /** 行类型：到料计划行恒为普通数据；缺口/总需求看 B 列、右侧类型列与机种列 */
    private static String rowKind(List<Object> line, int typeCol, int gapTypeCol, int modelCol) {
        String model = cellText(line, modelCol);
        if (ArrivalPlanSheetService.isArrivalPlanModel(model)) {
            return "data";
        }
        String blob = cellText(line, typeCol) + "\n" + cellText(line, gapTypeCol) + "\n" + model;
        if (blob.contains("订单缺口")) {
            return "order_gap";
        }
        if (blob.contains("总缺口")) {
            return "total_gap";
        }
        if (blob.contains("总需求") || blob.contains("净需求")) {
            return "total_demand";
        }
        return "data";
    }

    private static String raw(List<String> list, int i) {
        if (list == null || i < 0 || i >= list.size() || list.get(i) == null) {
            return "";
        }
        return String.valueOf(list.get(i));
    }

    /**
     * 飞书日期列表头是「每月 1 号」的序列号（46447 = 2027-03-01）。
     * 导出统一显示「月-年」英文月份，如 Mar-27，与页面一致。
     */
    private static final String[] MONTH_ABBR = {
            "Jan", "Feb", "Mar", "Apr", "May", "Jun",
            "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"};

    static String formatHeaderText(String h) {
        String s = h == null ? "" : h.trim();
        if (!s.matches("^\\d{4,5}(\\.0+)?$")) {
            return h == null ? "" : h;
        }
        double n = Double.parseDouble(s);
        if (n < 30000 || n > 80000) {
            return h;
        }
        java.time.LocalDate d = java.time.LocalDate.of(1899, 12, 30)
                .plusDays((long) n);
        return MONTH_ABBR[d.getMonthValue() - 1] + "-"
                + String.format(Locale.ROOT, "%02d", d.getYear() % 100);
    }

    private static int findCol(List<String> headers, Predicate<String> pred, int fallback) {
        for (int i = 0; i < headers.size(); i++) {
            String h = headers.get(i) == null ? "" : headers.get(i).replaceAll("\\s+", "");
            if (pred.test(h)) {
                return i;
            }
        }
        return fallback;
    }

    private static int lastCol(List<String> headers, Predicate<String> pred, int fallback) {
        for (int i = headers.size() - 1; i >= 0; i--) {
            String h = headers.get(i) == null ? "" : headers.get(i).replaceAll("\\s+", "");
            if (pred.test(h)) {
                return i;
            }
        }
        return fallback;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static String cellText(List<?> line, int ci) {
        if (line == null || ci < 0 || ci >= line.size() || line.get(ci) == null) {
            return "";
        }
        return String.valueOf(line.get(ci)).trim();
    }

    static String safeSheetName(String name) {
        String s = name == null ? "" : name.trim().replaceAll("[\\\\/*\\[\\]:?]", " ");
        if (s.isEmpty()) {
            s = "到料计划";
        }
        return s.length() > 31 ? s.substring(0, 31) : s;
    }

    /** 样式池：按视觉组合缓存，避免逐格新建字体/Style 触发 xlsx 上限 */
    private static final class Styles {
        private final XSSFWorkbook wb;
        private final Map<String, XSSFCellStyle> cache = new LinkedHashMap<>();
        private final XSSFColor borderColor;
        private final short numFmt;

        Styles(XSSFWorkbook wb) {
            this.wb = wb;
            this.borderColor = color(BORDER_RGB);
            this.numFmt = wb.createDataFormat().getFormat("#,##0;[Red]-#,##0");
        }

        XSSFCellStyle header() {
            return cell(HDR_BG, HDR_FG, true, 11, "center", true, true, true, true);
        }

        XSSFCellStyle cell(String bg, String fg, boolean bold, int size, String align,
                           boolean bt, boolean bb, boolean bl, boolean br) {
            String key = String.valueOf(bg) + '|' + fg + '|' + bold + '|' + size + '|' + align
                    + '|' + (bt ? 1 : 0) + (bb ? 1 : 0) + (bl ? 1 : 0) + (br ? 1 : 0);
            XSSFCellStyle hit = cache.get(key);
            if (hit != null) {
                return hit;
            }
            XSSFCellStyle cs = wb.createCellStyle();
            XSSFFont font = wb.createFont();
            font.setFontName(FONT_NAME);
            font.setFontHeightInPoints((short) size);
            font.setBold(bold);
            if (fg != null) {
                font.setColor(color(fg));
            }
            cs.setFont(font);
            if (bg != null) {
                cs.setFillForegroundColor(color(bg));
                cs.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            }
            if ("center".equals(align)) {
                cs.setAlignment(HorizontalAlignment.CENTER);
            } else if ("right".equals(align)) {
                cs.setAlignment(HorizontalAlignment.RIGHT);
            } else {
                cs.setAlignment(HorizontalAlignment.LEFT);
            }
            cs.setVerticalAlignment(VerticalAlignment.CENTER);
            cs.setDataFormat(numFmt);
            if (bt) {
                cs.setBorderTop(BorderStyle.THIN);
                cs.setTopBorderColor(borderColor);
            }
            if (bb) {
                cs.setBorderBottom(BorderStyle.THIN);
                cs.setBottomBorderColor(borderColor);
            }
            if (bl) {
                cs.setBorderLeft(BorderStyle.THIN);
                cs.setLeftBorderColor(borderColor);
            }
            if (br) {
                cs.setBorderRight(BorderStyle.THIN);
                cs.setRightBorderColor(borderColor);
            }
            cache.put(key, cs);
            return cs;
        }

        private XSSFColor color(String hex) {
            String h = (hex == null ? "000000" : hex).replace("#", "").trim().toUpperCase(Locale.ROOT);
            if (h.length() == 8) {
                h = h.substring(2);
            }
            byte[] rgb = new byte[]{
                    (byte) Integer.parseInt(h.substring(0, 2), 16),
                    (byte) Integer.parseInt(h.substring(2, 4), 16),
                    (byte) Integer.parseInt(h.substring(4, 6), 16)
            };
            return new XSSFColor(rgb, null);
        }
    }

    static Double tryNum(String raw) {
        String s = String.valueOf(raw).replace(",", "").trim();
        if (s.isEmpty() || s.startsWith("=")) {
            return null;
        }
        try {
            return Double.valueOf(s);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    static String numText(double d) {
        if (d == Math.rint(d) && Math.abs(d) < 1e15) {
            return String.valueOf((long) d);
        }
        return String.valueOf(d);
    }
}
