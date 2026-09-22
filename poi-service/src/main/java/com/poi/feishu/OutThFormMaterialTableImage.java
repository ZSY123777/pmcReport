package com.poi.feishu;

import org.springframework.util.StringUtils;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;

/**
 * 外发泰国建单推送 PNG：
 * 表一 = 物料明细（与「新增物料」MATERIAL_FILL_COLUMNS 一致）
 * 表二 = 表单信息（与前端 FORM_TABLE_COLUMNS 一致）
 */
public final class OutThFormMaterialTableImage {

    private static final int MAX_ROWS = 40;
    private static final int PAD = 16;
    private static final int TITLE_H = 40;
    private static final int SECTION_H = 22;
    private static final int ROW_H = 26;
    private static final int HEADER_H = 42;
    private static final int GAP = 14;

    /** 与 OutTH.vue MATERIAL_FILL_COLUMNS 同源 */
    private static final String[][] MATERIAL_COLUMNS = {
            {"urgencyLevel", "紧急程度", "56"},
            {"warehouseLocation", "仓位", "88"},
            {"actualSuzhouDate", "出苏州日期", "96"},
            {"arriveThailandDate", "到泰国厂区日期", "108"},
            {"project", "项目（可自动获取）", "120"},
            {"projectNo", "项目号（可自动获取）", "120"},
            {"poSample", "PO&样品", "80"},
            {"model", "料号", "100"},
            {"version", "版本", "52"},
            {"description", "描述（可自动获取）", "140"},
            {"quantityPc", "数量（PC）", "72"},
            {"pmc", "PMC", "64"},
            {"remark", "备注", "100"}
    };

    /** 与 formUtils.js FORM_TABLE_COLUMNS 同源 */
    private static final String[][] FORM_COLUMNS = {
            {"formNo", "单号", "100"},
            {"status", "状态", "72"},
            {"urgencyLevel", "紧急程度", "72"},
            {"inTodo", "重点待办", "72"},
            {"actualSuzhouDate", "出苏州日期", "96"},
            {"arriveThailandDate", "到泰国厂区日期", "108"},
            {"customsSummary", "报关资料", "72"},
            {"lineCount", "明细行数", "72"},
            {"lastStatusAt", "最近状态变更", "120"},
            {"remark", "备注", "100"},
            {"createdBy", "创建人", "72"},
            {"createdAt", "创建时间", "130"}
    };

    private OutThFormMaterialTableImage() {}

    public static byte[] renderPng(String formNo, String operator, List<Map<String, Object>> materialRows) {
        return renderPng(formNo, operator, null, materialRows);
    }

    public static byte[] renderPng(String formNo, String operator,
                                   Map<String, Object> formRow,
                                   List<Map<String, Object>> materialRows) {
        List<Map<String, Object>> materials = materialRows == null ? List.of() : materialRows;
        int total = materials.size();
        int show = Math.min(total, MAX_ROWS);
        boolean truncated = total > MAX_ROWS;

        int[] matColW = colWidths(MATERIAL_COLUMNS);
        int matTableW = sum(matColW);
        int[] formColW = colWidths(FORM_COLUMNS);
        int formTableW = sum(formColW);
        int tableW = Math.max(matTableW, formTableW);
        int width = PAD * 2 + tableW;

        boolean hasForm = formRow != null && !formRow.isEmpty();
        int matBlockH = SECTION_H + HEADER_H + show * ROW_H + (truncated ? ROW_H : 0);
        int formBlockH = hasForm ? (GAP + SECTION_H + HEADER_H + ROW_H) : 0;
        int height = PAD * 2 + TITLE_H + 6 + matBlockH + formBlockH + 6;

        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, width, height);

            Font titleFont = resolveFont(Font.BOLD, 15);
            Font sectionFont = resolveFont(Font.BOLD, 12);
            Font cellFont = resolveFont(Font.PLAIN, 11);
            Font headerFont = resolveFont(Font.BOLD, 11);

            g.setFont(titleFont);
            g.setColor(new Color(30, 41, 59));
            g.drawString("外发泰国 · 新建单据 " + nz(formNo), PAD, PAD + 18);
            g.setFont(cellFont);
            g.setColor(new Color(100, 116, 139));
            g.drawString("操作人：" + nz(operator) + "    明细：" + total + " 行", PAD, PAD + 36);

            int y = PAD + TITLE_H + 6;
            int x0 = PAD;

            // 表一：物料明细
            g.setFont(sectionFont);
            g.setColor(new Color(30, 41, 59));
            g.drawString("物料明细", x0, y + 14);
            y += SECTION_H;
            drawTable(g, x0, y, MATERIAL_COLUMNS, matColW, matTableW, materials, show, truncated, total,
                    headerFont, cellFont, false);
            y += HEADER_H + show * ROW_H + (truncated ? ROW_H : 0);

            // 表二：表单信息（与台账「表单」页表头一致）
            if (hasForm) {
                y += GAP;
                g.setFont(sectionFont);
                g.setColor(new Color(30, 41, 59));
                g.drawString("表单信息", x0, y + 14);
                y += SECTION_H;
                drawTable(g, x0, y, FORM_COLUMNS, formColW, formTableW, List.of(formRow), 1, false, 1,
                        headerFont, cellFont, true);
            }
        } finally {
            g.dispose();
        }

        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", baos);
            return baos.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("生成物料表格图片失败", e);
        }
    }

    private static void drawTable(Graphics2D g, int x0, int tableTop,
                                  String[][] columns, int[] colW, int tableW,
                                  List<Map<String, Object>> rows, int show,
                                  boolean truncated, int total,
                                  Font headerFont, Font cellFont, boolean formMode) {
        g.setColor(new Color(47, 111, 237));
        g.fillRect(x0, tableTop, tableW, HEADER_H);
        g.setFont(headerFont);
        g.setColor(Color.WHITE);
        FontMetrics hfm = g.getFontMetrics();
        int cx = x0;
        for (int i = 0; i < columns.length; i++) {
            drawWrappedHeader(g, hfm, columns[i][1], cx, tableTop, colW[i], HEADER_H);
            cx += colW[i];
        }

        g.setFont(cellFont);
        FontMetrics cfm = g.getFontMetrics();
        Font alertFont = resolveFont(Font.BOLD, 11);
        Color normalColor = new Color(30, 41, 59);
        Color alertColor = new Color(220, 38, 38);
        for (int r = 0; r < show; r++) {
            int y = tableTop + HEADER_H + r * ROW_H;
            g.setColor(r % 2 == 0 ? new Color(248, 250, 252) : Color.WHITE);
            g.fillRect(x0, y, tableW, ROW_H);
            Map<String, Object> row = rows.get(r);
            int xx = x0;
            for (int i = 0; i < columns.length; i++) {
                String prop = columns[i][0];
                String raw = formatCell(row, prop, formMode);
                boolean alertWh = !formMode && "warehouseLocation".equals(prop) && isAlertWarehouse(raw);
                g.setFont(alertWh ? alertFont : cellFont);
                FontMetrics fm = alertWh ? g.getFontMetrics() : cfm;
                g.setColor(alertWh ? alertColor : normalColor);
                String text = ellipsize(raw, fm, colW[i] - 8);
                int ty = y + (ROW_H + fm.getAscent() - fm.getDescent()) / 2;
                g.drawString(text, xx + 4, ty);
                xx += colW[i];
            }
            g.setFont(cellFont);
            g.setColor(normalColor);
        }

        if (truncated) {
            int y = tableTop + HEADER_H + show * ROW_H;
            g.setColor(new Color(241, 245, 249));
            g.fillRect(x0, y, tableW, ROW_H);
            g.setColor(new Color(100, 116, 139));
            g.drawString("… 仅展示前 " + MAX_ROWS + " 行，共 " + total + " 行", x0 + 8,
                    y + (ROW_H + cfm.getAscent() - cfm.getDescent()) / 2);
        }

        g.setColor(new Color(226, 232, 240));
        g.setStroke(new BasicStroke(1f));
        int tableH = HEADER_H + show * ROW_H + (truncated ? ROW_H : 0);
        g.drawRect(x0, tableTop, tableW, tableH);
        int gx = x0;
        for (int i = 0; i < colW.length - 1; i++) {
            gx += colW[i];
            g.drawLine(gx, tableTop, gx, tableTop + tableH);
        }
        g.drawLine(x0, tableTop + HEADER_H, x0 + tableW, tableTop + HEADER_H);
        for (int r = 1; r <= show + (truncated ? 1 : 0); r++) {
            int y = tableTop + HEADER_H + r * ROW_H;
            g.drawLine(x0, y, x0 + tableW, y);
        }
    }

    private static String formatCell(Map<String, Object> row, String prop, boolean formMode) {
        if (row == null) return "";
        if (formMode && "inTodo".equals(prop)) {
            Object v = row.get(prop);
            if (v instanceof Boolean) return Boolean.TRUE.equals(v) ? "是" : "—";
            String s = String.valueOf(v == null ? "" : v).trim();
            if ("true".equalsIgnoreCase(s) || "1".equals(s) || "是".equals(s)) return "是";
            return "—";
        }
        Object v = row.get(prop);
        if (v == null) return "";
        return String.valueOf(v).trim();
    }

    private static int[] colWidths(String[][] columns) {
        int[] w = new int[columns.length];
        for (int i = 0; i < columns.length; i++) {
            w[i] = Integer.parseInt(columns[i][2]);
        }
        return w;
    }

    private static int sum(int[] arr) {
        int s = 0;
        for (int v : arr) s += v;
        return s;
    }

    private static void drawWrappedHeader(Graphics2D g, FontMetrics fm, String text, int x, int y, int w, int h) {
        String t = text == null ? "" : text;
        if (fm.stringWidth(t) <= w - 6) {
            int tx = x + Math.max(3, (w - fm.stringWidth(t)) / 2);
            int ty = y + (h + fm.getAscent() - fm.getDescent()) / 2;
            g.drawString(t, tx, ty);
            return;
        }
        int split = t.indexOf('（');
        if (split <= 0) split = t.indexOf('(');
        if (split > 0) {
            String a = t.substring(0, split);
            String b = t.substring(split);
            g.drawString(ellipsize(a, fm, w - 6), x + 3, y + 14);
            g.drawString(ellipsize(b, fm, w - 6), x + 3, y + 30);
            return;
        }
        g.drawString(ellipsize(t, fm, w - 6), x + 3, y + (h + fm.getAscent() - fm.getDescent()) / 2);
    }

    private static String ellipsize(String text, FontMetrics fm, int maxW) {
        if (text == null) return "";
        if (maxW <= 0) return "";
        if (fm.stringWidth(text) <= maxW) return text;
        String ell = "…";
        int ew = fm.stringWidth(ell);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            sb.append(text.charAt(i));
            if (fm.stringWidth(sb.toString()) + ew > maxW) {
                sb.setLength(Math.max(0, sb.length() - 1));
                sb.append(ell);
                break;
            }
        }
        return sb.toString();
    }

    private static boolean isAlertWarehouse(String raw) {
        if (!StringUtils.hasText(raw)) return false;
        String t = raw.trim();
        // 纯 SAP 或「9036 (名称)」等形式
        if ("9036".equals(t)) return true;
        return t.startsWith("9036") && (t.length() == 4 || !Character.isDigit(t.charAt(4)));
    }

    private static Font resolveFont(int style, int size) {
        String[] names = {
                "Microsoft YaHei",
                "微软雅黑",
                "PingFang SC",
                "Noto Sans CJK SC",
                "SimHei",
                "SansSerif"
        };
        for (String name : names) {
            Font f = new Font(name, style, size);
            if (f.canDisplay('外') && f.canDisplay('发')) {
                return f;
            }
        }
        return new Font(Font.SANS_SERIF, style, size);
    }

    private static String nz(String v) {
        return StringUtils.hasText(v) ? v.trim() : "";
    }
}
