package com.pva.service;

import org.apache.poi.sl.usermodel.TextParagraph;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.apache.poi.xslf.usermodel.XSLFTextBox;
import org.apache.poi.xslf.usermodel.XSLFTextParagraph;
import org.apache.poi.xslf.usermodel.XSLFTextRun;

import java.awt.Color;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 在 PPT 底板上叠加文本（不用 POI Table，避免 PowerPoint 报「内容有问题」）。 */
final class QuarterlyReportPptContentWriter {

    static final double SLIDE_W = 12192000;
    static final double SLIDE_H = 6858000;
    private static final double MX = 457200;
    private static final double TITLE_Y = 180000;
    private static final double BODY_Y = 720000;
    private static final Color TITLE_COLOR = new Color(0x2D, 0x4F, 0x6E);
    private static final Color TEXT_COLOR = new Color(0x2D, 0x4F, 0x6E);

    private QuarterlyReportPptContentWriter() {}

    static void writeFee(XSLFSlide slide, Map<String, Object> fee) {
        if (fee == null) {
            return;
        }
        addTitle(slide, str(fee.get("title")));
        double y = BODY_Y;
        y = addMetricBlock(
                slide,
                y,
                str(fee.get("yearLabel")),
                List.of(
                        metric("总预算", fmtNum(fee.get("totalBudget"))),
                        metric(str(fee.get("monthRange")) + "实际物耗", fmtNum(fee.get("actual"))),
                        metric("使用率", fmtPercent(fee.get("usageRate"))),
                        metric("标准值", fmtPercent(fee.get("standardRate")))));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> groups = (List<Map<String, Object>>) fee.get("groups");
        if (groups != null && !groups.isEmpty()) {
            List<String[]> rows = new ArrayList<>();
            for (Map<String, Object> g : groups) {
                rows.add(
                        new String[] {
                            str(g.get("name")),
                            fmtPercent(g.get("rate")),
                            fmtNum(g.get("amount"))
                        });
            }
            y = addTable(
                    slide,
                    y,
                    "产品组 " + str(fee.get("monthRange")) + " 预算使用率",
                    new String[] {"产品组", "使用率", "实际物耗(万元)"},
                    rows);
        }
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> bars = (List<Map<String, Object>>) fee.get("projectBars");
        if (bars != null && !bars.isEmpty()) {
            List<String[]> rows = new ArrayList<>();
            for (Map<String, Object> b : bars) {
                rows.add(
                        new String[] {
                            str(b.get("group")),
                            "TOP5 " + fmtPercent(b.get("top5") != null ? b.get("top5") : b.get("top4")),
                            fmtNum(b.get("total"))
                        });
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> items = (List<Map<String, Object>>) b.get("items");
                if (items != null) {
                    for (Map<String, Object> it : items) {
                        rows.add(
                                new String[] {
                                    "  · " + str(it.get("name")),
                                    "",
                                    fmtNum(it.get("value"))
                                });
                    }
                }
            }
            addTable(slide, y, "项目分布", new String[] {"项目/产品组", "占比", "金额(万元)"}, rows);
        }
    }

    static void writeValue(XSLFSlide slide, Map<String, Object> value) {
        if (value == null) {
            return;
        }
        addTitle(slide, str(value.get("title")));
        double y = BODY_Y;
        String note = str(value.get("note"));
        if (!note.isEmpty()) {
            y = addParagraph(slide, y, note, 11, false);
        }
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) value.get("rows");
        if (rows != null && !rows.isEmpty()) {
            List<String[]> tableRows = new ArrayList<>();
            for (Map<String, Object> r : rows) {
                tableRows.add(
                        new String[] {
                            str(r.get("project")),
                            fmtNum(r.get("inv")),
                            fmtNum(r.get("opo")),
                            fmtNum(r.get("wip")),
                            dash(str(r.get("q13Dp"))),
                            dash(str(r.get("q13Del"))),
                            dash(str(r.get("q4Dp"))),
                            str(r.get("remark"))
                        });
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> total = (Map<String, Object>) value.get("total");
            if (total != null) {
                tableRows.add(
                        new String[] {
                            "Total",
                            fmtNum(total.get("inv")),
                            fmtNum(total.get("opo")),
                            fmtNum(total.get("wip")),
                            "",
                            "",
                            "",
                            ""
                        });
            }
            addTable(
                    slide,
                    y,
                    str(value.get("unit")),
                    new String[] {
                        "项目",
                        "库存",
                        "OPO",
                        "WIP",
                        "Y26Q1~3DP",
                        "Y26Q1~3下单",
                        "Y26Q4DP",
                        "交付说明"
                    },
                    tableRows);
        }
    }

    static void writeOpo(XSLFSlide slide, Map<String, Object> opo) {
        if (opo == null) {
            return;
        }
        addTitle(slide, str(opo.get("title")));
        double y = BODY_Y;
        y = addMetricBlock(
                slide,
                y,
                "概览",
                List.of(
                        metric("OPO 总计", fmtNum(opo.get("total"))),
                        metric("策略金额", fmtNum(opo.get("strategy"))),
                        metric("非策略金额", fmtNum(opo.get("nonStrategy")))));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> table = (List<Map<String, Object>>) opo.get("table");
        if (table != null && !table.isEmpty()) {
            List<String[]> rows = new ArrayList<>();
            for (Map<String, Object> r : table) {
                rows.add(
                        new String[] {
                            str(r.get("strategy")),
                            str(r.get("category")),
                            fmtNum(r.get("amount")),
                            str(r.get("remark"))
                        });
            }
            y = addTable(
                    slide,
                    y,
                    "主要分布",
                    new String[] {"是否策略", "品类", "金额(万元)", "说明"},
                    rows);
        }
        String reason = str(opo.get("reason"));
        if (!reason.isEmpty()) {
            addParagraph(slide, y, reason, 11, false);
        }
    }

    static void writeRaw(XSLFSlide slide, Map<String, Object> raw) {
        writeInventorySlide(slide, raw, str(raw != null ? raw.get("title") : ""));
    }

    static void writeFg(XSLFSlide slide, Map<String, Object> fg) {
        writeInventorySlide(slide, fg, str(fg != null ? fg.get("title") : ""));
    }

    private static void writeInventorySlide(XSLFSlide slide, Map<String, Object> block, String title) {
        if (block == null) {
            return;
        }
        addTitle(slide, title);
        double y = BODY_Y;
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> kpis = (List<Map<String, Object>>) block.get("kpis");
        if (kpis != null && !kpis.isEmpty()) {
            List<String[]> metricLines = new ArrayList<>();
            for (Map<String, Object> k : kpis) {
                metricLines.add(new String[] {str(k.get("label")), str(k.get("value"))});
            }
            y = addTable(slide, y, "KPI", new String[] {"指标", "数值"}, metricLines);
        }
        y = appendNamedTable(slide, y, str(block.get("cannotTitle")), block.get("cannot"));
        y = appendNamedTable(slide, y, str(block.get("slowTitle")), block.get("slow"));
        String note = str(block.get("note"));
        if (!note.isEmpty()) {
            addParagraph(slide, y, note, 11, false);
        }
    }

    static void writeWip(XSLFSlide slide, Map<String, Object> wip) {
        if (wip == null) {
            return;
        }
        addTitle(slide, str(wip.get("title")));
        double y = BODY_Y;
        y = addBarCatsVals(slide, y, "ICORD " + str(wip.get("icordTotal")), wip.get("icord"));
        y = addBarCatsVals(slide, y, "DO WIP " + str(wip.get("doTotal")), wip.get("dowip"));
        String note = str(wip.get("note"));
        if (!note.isEmpty()) {
            addParagraph(slide, y, note, 11, false);
        }
    }

    private static double appendNamedTable(XSLFSlide slide, double y, String section, Object listObj) {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> list =
                listObj instanceof List ? (List<Map<String, Object>>) listObj : Collections.<Map<String, Object>>emptyList();
        if (list.isEmpty()) {
            return y;
        }
        List<String[]> rows = new ArrayList<>();
        for (Map<String, Object> r : list) {
            rows.add(
                    new String[] {
                        String.valueOf(r.get("no")),
                        str(r.get("project")),
                        fmtNum(r.get("value")),
                        str(r.get("reason"))
                    });
        }
        return addTable(
                slide,
                y,
                section.isEmpty() ? "明细" : section,
                new String[] {"序号", "项目", "金额(万元)", "原因/说明"},
                rows);
    }

    @SuppressWarnings("unchecked")
    private static double addBarCatsVals(XSLFSlide slide, double y, String label, Object chartObj) {
        if (!(chartObj instanceof Map)) {
            return y;
        }
        Map<String, Object> map = (Map<String, Object>) chartObj;
        List<String> cats = (List<String>) map.get("cats");
        List<?> vals = (List<?>) map.get("vals");
        if (cats == null || cats.isEmpty() || vals == null || vals.isEmpty()) {
            return y;
        }
        List<String[]> rows = new ArrayList<>();
        for (int i = 0; i < cats.size(); i++) {
            Object v = i < vals.size() ? vals.get(i) : null;
            rows.add(new String[] {cats.get(i), fmtNum(v)});
        }
        return addTable(slide, y, label, new String[] {"项目", "金额(万元)"}, rows);
    }

    private static String[] metric(String label, String value) {
        return new String[] {label, value};
    }

    private static void addTitle(XSLFSlide slide, String title) {
        if (title.isEmpty()) {
            return;
        }
        XSLFTextBox box = slide.createTextBox();
        box.setAnchor(new Rectangle2D.Double(MX, TITLE_Y, SLIDE_W - 2 * MX, 420000));
        XSLFTextParagraph para = box.addNewTextParagraph();
        para.setTextAlign(TextParagraph.TextAlign.LEFT);
        XSLFTextRun run = para.addNewTextRun();
        run.setText(sanitize(title));
        run.setFontFamily("Microsoft YaHei");
        run.setFontSize(22.0);
        run.setBold(true);
        run.setFontColor(TITLE_COLOR);
    }

    private static double addMetricBlock(
            XSLFSlide slide, double y, String heading, List<String[]> metrics) {
        y = addSectionHeading(slide, y, heading);
        return addTable(slide, y, null, new String[] {"指标", "数值"}, new ArrayList<>(metrics));
    }

    private static double addSectionHeading(XSLFSlide slide, double y, String heading) {
        if (heading == null || heading.isEmpty()) {
            return y;
        }
        XSLFTextBox box = slide.createTextBox();
        box.setAnchor(new Rectangle2D.Double(MX, y, SLIDE_W - 2 * MX, 280000));
        XSLFTextParagraph para = box.addNewTextParagraph();
        XSLFTextRun run = para.addNewTextRun();
        run.setText(sanitize(heading));
        run.setFontFamily("Microsoft YaHei");
        run.setFontSize(13.0);
        run.setBold(true);
        run.setFontColor(TITLE_COLOR);
        return y + 320000;
    }

    private static double addParagraph(XSLFSlide slide, double y, String text, double fontSize, boolean bold) {
        int lines = Math.max(1, text.split("\n", -1).length);
        double boxH = Math.min(2400000, 120000 + lines * 120000L);
        XSLFTextBox box = slide.createTextBox();
        box.setWordWrap(true);
        box.setAnchor(new Rectangle2D.Double(MX, y, SLIDE_W - 2 * MX, boxH));
        XSLFTextParagraph para = box.addNewTextParagraph();
        XSLFTextRun run = para.addNewTextRun();
        run.setText(sanitize(text));
        run.setFontFamily("Microsoft YaHei");
        run.setFontSize(fontSize);
        run.setBold(bold);
        run.setFontColor(TEXT_COLOR);
        return y + boxH + 80000;
    }

    private static double addTable(
            XSLFSlide slide,
            String caption,
            String[] headers,
            List<String[]> rows,
            double y) {
        if (caption != null && !caption.isEmpty()) {
            y = addSectionHeading(slide, y, caption);
        }
        StringBuilder sb = new StringBuilder();
        sb.append(String.join("    ", headers)).append("\n");
        int n = 0;
        for (String[] row : rows) {
            if (n >= 18) {
                break;
            }
            List<String> cells = new ArrayList<>();
            for (int c = 0; c < headers.length; c++) {
                cells.add(c < row.length ? str(row[c]) : "");
            }
            sb.append(String.join("    ", cells)).append("\n");
            n++;
        }
        return addParagraph(slide, y, sb.toString(), 10, false);
    }

    private static double addTable(
            XSLFSlide slide, double y, String caption, String[] headers, List<String[]> rows) {
        return addTable(slide, caption, headers, rows, y);
    }

    private static String sanitize(String s) {
        if (s == null) {
            return "";
        }
        return s.replace('\u0000', ' ').trim();
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static String dash(String s) {
        return s == null || s.isEmpty() || "-".equals(s) ? "-" : s;
    }

    private static String fmtNum(Object n) {
        if (n == null) {
            return "-";
        }
        if (n instanceof Number) {
            return String.format(Locale.US, "%,d", ((Number) n).longValue());
        }
        String s = String.valueOf(n).trim();
        return s.isEmpty() ? "-" : s;
    }

    private static String fmtPercent(Object n) {
        if (n == null) {
            return "-";
        }
        if (n instanceof Number) {
            return ((Number) n).intValue() + "%";
        }
        String s = String.valueOf(n).trim();
        if (s.isEmpty()) {
            return "-";
        }
        return s.endsWith("%") ? s : s + "%";
    }
}
