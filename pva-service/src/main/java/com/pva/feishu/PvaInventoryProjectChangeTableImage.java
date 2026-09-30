package com.pva.feishu;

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

/**
 * 库存项目变更飞书推送 PNG（样式参考外发泰国物料明细表）。
 */
public final class PvaInventoryProjectChangeTableImage {

    /** 飞书内缩略图较糊，按 2 倍像素绘制再缩小观感更清晰。 */
    private static final int RENDER_SCALE = 2;
    private static final int MAX_ROWS = 40;
    private static final int PAD = 20;
    private static final int TITLE_H = 48;
    private static final int SECTION_H = 28;
    private static final int ROW_H = 32;
    private static final int HEADER_H = 48;

    private static final String[][] COLUMNS = {
            {"materialNo", "物料号", "140"},
            {"projectName", "变更后项目", "220"},
            {"newMc", "MC", "100"},
            {"pc", "PC", "100"},
    };

    private PvaInventoryProjectChangeTableImage() {
    }

    public static byte[] renderPng(String submitter, List<PvaInventoryProjectNotifyService.McTransferItem> items) {
        List<PvaInventoryProjectNotifyService.McTransferItem> rows = items == null ? List.of() : items;
        int total = rows.size();
        int show = Math.min(total, MAX_ROWS);
        boolean truncated = total > MAX_ROWS;

        int[] colW = colWidths(COLUMNS);
        int tableW = sum(colW);
        int logicalW = PAD * 2 + tableW;
        int matBlockH = SECTION_H + HEADER_H + show * ROW_H + (truncated ? ROW_H : 0);
        int logicalH = PAD * 2 + TITLE_H + 8 + matBlockH + 8;

        int width = logicalW * RENDER_SCALE;
        int height = logicalH * RENDER_SCALE;
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g.scale(RENDER_SCALE, RENDER_SCALE);
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, logicalW, logicalH);

            Font titleFont = resolveFont(Font.BOLD, 17);
            Font sectionFont = resolveFont(Font.BOLD, 14);
            Font cellFont = resolveFont(Font.PLAIN, 13);
            Font headerFont = resolveFont(Font.BOLD, 13);

            g.setFont(titleFont);
            g.setColor(new Color(30, 41, 59));
            g.drawString("库存项目变更", PAD, PAD + 20);
            g.setFont(cellFont);
            g.setColor(new Color(100, 116, 139));
            g.drawString("提交人：" + nz(submitter) + "    明细：" + total + " 行", PAD, PAD + 42);

            int y = PAD + TITLE_H + 8;
            int x0 = PAD;
            g.setFont(sectionFont);
            g.setColor(new Color(30, 41, 59));
            g.drawString("变更明细", x0, y + 16);
            y += SECTION_H;
            drawTable(g, x0, y, colW, tableW, rows, show, truncated, total, headerFont, cellFont);
        } finally {
            g.dispose();
        }

        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", baos);
            return baos.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("生成库存项目变更表格图片失败", e);
        }
    }

    private static void drawTable(Graphics2D g, int x0, int tableTop, int[] colW, int tableW,
                                  List<PvaInventoryProjectNotifyService.McTransferItem> rows, int show,
                                  boolean truncated, int total, Font headerFont, Font cellFont) {
        g.setColor(new Color(47, 111, 237));
        g.fillRect(x0, tableTop, tableW, HEADER_H);
        g.setFont(headerFont);
        g.setColor(Color.WHITE);
        FontMetrics hfm = g.getFontMetrics();
        int cx = x0;
        for (int i = 0; i < COLUMNS.length; i++) {
            drawCenteredHeader(g, hfm, COLUMNS[i][1], cx, tableTop, colW[i], HEADER_H);
            cx += colW[i];
        }

        g.setFont(cellFont);
        FontMetrics cfm = g.getFontMetrics();
        Color normalColor = new Color(30, 41, 59);
        for (int r = 0; r < show; r++) {
            int y = tableTop + HEADER_H + r * ROW_H;
            g.setColor(r % 2 == 0 ? new Color(248, 250, 252) : Color.WHITE);
            g.fillRect(x0, y, tableW, ROW_H);
            PvaInventoryProjectNotifyService.McTransferItem row = rows.get(r);
            int xx = x0;
            for (int i = 0; i < COLUMNS.length; i++) {
                String text = ellipsize(cellValue(row, COLUMNS[i][0]), cfm, colW[i] - 10);
                int ty = y + (ROW_H + cfm.getAscent() - cfm.getDescent()) / 2;
                g.setColor(normalColor);
                g.drawString(text, xx + 6, ty);
                xx += colW[i];
            }
        }

        if (truncated) {
            int y = tableTop + HEADER_H + show * ROW_H;
            g.setColor(new Color(241, 245, 249));
            g.fillRect(x0, y, tableW, ROW_H);
            g.setColor(new Color(100, 116, 139));
            g.drawString("… 仅展示前 " + MAX_ROWS + " 行，共 " + total + " 行", x0 + 10,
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

    private static String cellValue(PvaInventoryProjectNotifyService.McTransferItem row, String prop) {
        if (row == null) {
            return "";
        }
        String v;
        switch (prop) {
            case "materialNo":
                v = row.materialNo;
                break;
            case "projectName":
                v = row.projectName;
                break;
            case "newMc":
                v = row.newMc;
                break;
            case "pc":
                v = row.pc;
                break;
            default:
                v = "";
        }
        return nz(v);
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
        for (int v : arr) {
            s += v;
        }
        return s;
    }

    private static void drawCenteredHeader(Graphics2D g, FontMetrics fm, String text, int x, int y, int w, int h) {
        String t = text == null ? "" : text;
        int tx = x + Math.max(4, (w - fm.stringWidth(t)) / 2);
        int ty = y + (h + fm.getAscent() - fm.getDescent()) / 2;
        g.drawString(ellipsize(t, fm, w - 8), tx, ty);
    }

    private static String ellipsize(String text, FontMetrics fm, int maxW) {
        if (text == null || maxW <= 0) {
            return "";
        }
        if (fm.stringWidth(text) <= maxW) {
            return text;
        }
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
            if (f.canDisplay('库') && f.canDisplay('存')) {
                return f;
            }
        }
        return new Font(Font.SANS_SERIF, style, size);
    }

    private static String nz(String v) {
        if (v == null || v.trim().isEmpty()) {
            return "—";
        }
        return v.trim();
    }
}
