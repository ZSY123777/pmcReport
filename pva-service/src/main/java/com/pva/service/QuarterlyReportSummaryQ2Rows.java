package com.pva.service;

import java.util.ArrayList;
import java.util.List;

/** Q2PPT.pptx（202606）六页内容，从 Downloads/Q2PPT.pptx 解析。 */
public final class QuarterlyReportSummaryQ2Rows {

    public static final class Line {
        final String pageTitle;
        final String title;
        final String valueText;
        final String reason;
        final String projectName;
        final String productGroup;
        final int sortNo;
        final Long valueAmt;

        Line(
                String pageTitle,
                String title,
                String valueText,
                String reason,
                String projectName,
                String productGroup,
                int sortNo) {
            this(pageTitle, title, valueText, reason, projectName, productGroup, sortNo, null);
        }

        Line(
                String pageTitle,
                String title,
                String valueText,
                String reason,
                String projectName,
                String productGroup,
                int sortNo,
                Long valueAmt) {
            this.pageTitle = pageTitle;
            this.title = title;
            this.valueText = valueText;
            this.reason = reason;
            this.projectName = projectName;
            this.productGroup = productGroup;
            this.sortNo = sortNo;
            this.valueAmt = valueAmt;
        }
    }

    private QuarterlyReportSummaryQ2Rows() {}

    public static List<Line> lines() {
        List<Line> rows = new ArrayList<>();
        fee(rows);
        value(rows);
        opo(rows);
        raw(rows);
        fg(rows);
        wip(rows);
        return rows;
    }

    private static void fee(List<Line> rows) {
        String page = "研发费用-财务";
        rows.add(new Line(page, "总预算", "26846", null, null, null, 110));
        rows.add(new Line(page, "1~6月实际物耗", "12078", null, null, null, 120));
        rows.add(new Line(page, "使用率", "45%", null, null, null, 130));
        rows.add(new Line(page, "标准值", "50%", null, null, null, 140));
        budgetPg(rows, page, "1.6T&0.8T", "49%", 7184L, 210);
        budgetPg(rows, page, "800G&AOC", "104%", 1638L, 220);
        budgetPg(rows, page, "400G&200G", "102%", 1362L, 230);
        budgetPg(rows, page, "预研&其他", "20%", 1894L, 240);
        QuarterlyReportFeeDistRows.addGroupQ2(
                rows,
                page,
                "1.6T&0.8T",
                94,
                7184,
                301,
                new String[][] {
                    { "1.6T ZFR8", "37" },
                    { "1.6T VM8/2XGR4", "25" },
                    { "1.6T DR8 FR0 GN2/TRO", "21" },
                    { "1.6T 2XFR4 GN2", "11" },
                    { "其他", "9" }
                });
        QuarterlyReportFeeDistRows.addGroupQ2(
                rows,
                page,
                "800G&AOC",
                96,
                1638,
                311,
                new String[][] {
                    { "800G QDD 2xFR4, EML", "72" },
                    { "800G O 2xDR4/FR4 LPO/TH", "12" },
                    { "800G O DR8/2xFR4 Gn2.1", "7" },
                    { "800G O CDGR4+ Gn2/TH", "4" },
                    { "其他", "4" }
                });
        QuarterlyReportFeeDistRows.addGroupQ2(
                rows,
                page,
                "400G&200G",
                97,
                1362,
                321,
                new String[][] {
                    { "400G QDD ER4", "78" },
                    { "400G Q112 DR4 LPO Gn1.1/OSFP FR4", "11" },
                    { "100G SR1.2 Gen4/SR4.2 Gen3/400G SR8 GN3", "5" },
                    { "100G DR1 Gen4, EML/TH", "3" },
                    { "其他", "3" }
                });
        QuarterlyReportFeeDistRows.addGroupQ2(
                rows,
                page,
                "预研&其他",
                82,
                1894,
                331,
                new String[][] {
                    { "OCS/PIC Wafer Qual/TH", "32" },
                    { "I-TS 预研", "26" },
                    { "CPO/NPO/XPO", "20" },
                    { "ELSFP/TH", "4" },
                    { "其他", "18" }
                });
    }

    private static void value(List<Line> rows) {
        String page = "研发价值分布";
        rows.add(new Line(page, "折线图-库存", "Y25/Q3:62071;Y25/Q4:141868;Y26/Q1:165687;Y26/Q2:251324", null, null, null, 1010));
        rows.add(new Line(page, "折线图-WIP", "Y25/Q3:5893;Y25/Q4:11987;Y26/Q1:66011;Y26/Q2:61118", null, null, null, 1011));
        rows.add(new Line(page, "折线图-OPO", "Y25/Q3:528460;Y25/Q4:1036151;Y26/Q1:2023369;Y26/Q2:5089156", null, null, null, 1012));
        rows.add(new Line(page, "合计-库存", "251324", null, null, null, 1020));
        rows.add(new Line(page, "合计-OPO", "5089156", null, null, null, 1021));
        rows.add(new Line(page, "合计-WIP", "61118", null, null, null, 1022));
        proj(rows, page, "8x200G OSFP224 2xDR4 Gen2,Sipho", "78704", "1958785", "21909", "358944", "61862", "3071966", "PIC瓶颈", 1100);
        proj(rows, page, "8x200G OSFP224 DR8 TRO", "46273", "642765", "12260", "402200", "156227", "2174666", "PIC瓶颈", 1110);
        proj(rows, page, "8x200G OSFP224 ZFR8-1&-2", "38917", "983729", "9520", "115000", "41582", "910000", "EML/OB瓶颈", 1120);
        proj(rows, page, "1.6T OSFP224 VM8,EML", "13054", "27594", "2877", "69700", "31287", "110000", "OB瓶颈", 1130);
        proj(rows, page, "0.8T OSFP112 DR4 Siph", "7861", "111887", "1", "12500", "1738", "141200", "项目验证中", 1140);
        proj(rows, page, "800G OSFP 2xFR4 Sipho LPO", "6029", "12488", "1189", "135000", "71919", "473000", "无订单", 1150);
        proj(rows, page, "1.6T OSFP224 2xFR4 Gen2,Siph", "5805", "194051", "270", "231600", "56071", "1042000", "PIC瓶颈", 1160);
        proj(rows, page, "100G QSFP28 BiDi SR1.2 Gen4", "3650", "8181", "14", "203900", "83845", "319000", "PCB瓶颈", 1170);
        proj(rows, page, "其他", "24502", "1016881", "5883", null, null, null, null, 1180);
        proj(rows, page, "相干", "26528", "132796", "7196", "50918", "28269", "95390", null, 1190);
    }

    private static void opo(List<Line> rows) {
        String page = "研发价值-OPO";
        rows.add(new Line(page, "占比", "77%", null, "DSP套片", null, 2000));
        rows.add(new Line(page, "占比", "11%", null, "CHIP set", null, 2001));
        rows.add(new Line(page, "占比", "8%", null, "电子", null, 2002));
        rows.add(new Line(page, "占比", "3%", null, "光无源", null, 2003));
        rows.add(new Line(page, "占比", "1%", null, "机构", null, 2004));
        rows.add(new Line(page, "总金额", "150%", "Q1", null, "上涨", 2010, 5089156L));
        rows.add(new Line(page, "总金额", null, null, "策略金额", null, 2011, 4900656L));
        rows.add(new Line(page, "总金额", null, null, "非策略金额", null, 2012, 188499L));
        rows.add(new Line(
                page,
                "备注",
                null,
                "策略备料：DSP类关键物料覆盖率77%，保障供应，降低风险；长周期备料：电子&CHIP set 按DP备料；国产替代：新项目电子料(6.4T &12.8T)在陆续验证导入中；",
                null,
                null,
                2013));
        opoDist(rows, page, "策略", "96%", "DSP套片", 3929754L, 2020);
        opoDist(rows, page, "策略", null, "CHIP set", 547896L, 2021);
        opoDist(rows, page, "策略", null, "电子", 423006L, 2022);
        opoDist(rows, page, "非策略", "4%", "光无源-MT FA", 17331L, 2030);
        opoDist(rows, page, "非策略", null, "光无源-OB", 5982L, 2031);
        opoDist(rows, page, "非策略", null, "光无源-其他", 130616L, 2032);
        opoDist(rows, page, "非策略", null, "机构-Housing", 6926L, 2033);
        opoDist(rows, page, "非策略", null, "机构-其他", 27644L, 2034);
        opoTop(rows, page, "8x200G OSFP224 2xDR4 Gen2,Sipho", 1958785L, 2040);
        opoTop(rows, page, "8x200G OSFP224 ZFR8-1&-2", 983729L, 2041);
        opoTop(rows, page, "8x200G OSFP224 DR8 TRO", 642765L, 2042);
        opoTop(rows, page, "1.6T OSFP224 2xDR4 Gen3,Sipho", 531541L, 2043);
        opoTop(rows, page, "1.6T OSFP224 2xFR4 Gen2,Siph", 194051L, 2044);
        opoTop(rows, page, "1.6T OSFP224 2xDR4 TRO Gen2", 183106L, 2045);
        opoTop(rows, page, "0.8T OSFP112 DR4 Siph", 111887L, 2046);
        opoTop(rows, page, "ELSFP", 82942L, 2047);
        opoTop(rows, page, "其他", 267554L, 2048);
        opoTop(rows, page, "相干", 132796L, 2049);
    }

    private static void raw(List<Line> rows) {
        String page = "研发价值-原材料";
        QuarterlyReportStockRows.rawSummaryQ2(rows, page, "TOTAL", null, 241672L, 3000);
        QuarterlyReportStockRows.rawSummaryQ2(rows, page, "<1年占比", "99%", null, 3001);
        QuarterlyReportStockRows.rawSummaryQ2(rows, page, "无法消耗", "0.3%", 655L, 3002);
        QuarterlyReportStockRows.rawSummaryQ2(rows, page, "缓慢消耗", "5%", 11814L, 3003);
        QuarterlyReportStockRows.rawSummaryQ2(rows, page, "正常消耗", "95%", 229202L, 3004);
        QuarterlyReportStockRows.rawDetailQ2(rows, page, "无法消耗", "800G OSFP VM8", 157L, "EOL报废", 3011);
        QuarterlyReportStockRows.rawDetailQ2(rows, page, "无法消耗", "8x200G OSFP224 ZFR8-1&-2", 144L, "长版配置取消", 3012);
        QuarterlyReportStockRows.rawDetailQ2(rows, page, "无法消耗", "400G QSFP112 DR4 Sipho LPO", 106L, "Ali配置取消订单", 3013);
        QuarterlyReportStockRows.rawDetailQ2(rows, page, "无法消耗", "1.6T OSFP224 2xFR4 Gen2,Siph", 53L, "配置切换报废", 3014);
        QuarterlyReportStockRows.rawDetailQ2(rows, page, "无法消耗", "400G QSFP112 DR4 Sipho LPO Gen1.1", 47L, "验证配置取消送样", 3015);
        QuarterlyReportStockRows.rawDetailQ2(rows, page, "无法消耗", "8x200G OSFP224 2xDR4 Gen2,Sipho", 33L, "690 PIC取消配置", 3016);
        QuarterlyReportStockRows.rawDetailQ2(rows, page, "无法消耗", "8x200G OSFP224 DR8,Siph", 29L, "Nova2配置取消", 3017);
        QuarterlyReportStockRows.rawDetailQ2(rows, page, "无法消耗", "其他", 87L, null, 3018);
        QuarterlyReportStockRows.rawDetailQ2(rows, page, "缓慢消耗", "400G QSFP-DD ER4 Lite", 2265L, "辅材/Cage/EVB", 3021);
        QuarterlyReportStockRows.rawDetailQ2(rows, page, "缓慢消耗", "1.6T OSFP224 2xFR4 Gen2,Siph", 689L, "需求减少TBD", 3022);
        QuarterlyReportStockRows.rawDetailQ2(rows, page, "缓慢消耗", "200G OSFP BSM8+ Gen2", 492L, "辅材/验证物料", 3023);
        QuarterlyReportStockRows.rawDetailQ2(rows, page, "缓慢消耗", "800G OSFP 2xFR4 Sipho LPO", 389L, "送样阶段，需求少", 3024);
        QuarterlyReportStockRows.rawDetailQ2(rows, page, "缓慢消耗", "研发公用项目", 351L, "辅材/Cage/EVB", 3025);
        QuarterlyReportStockRows.rawDetailQ2(rows, page, "缓慢消耗", "I-TS预研", 242L, "需求减少TBD", 3026);
        QuarterlyReportStockRows.rawDetailQ2(rows, page, "缓慢消耗", "其他", 1181L, null, 3027);
        QuarterlyReportStockRows.rawDetailQ2(rows, page, "缓慢消耗", "相干", 6203L, null, 3028);
    }

    private static void fg(List<Line> rows) {
        String page = "研发价值-成品&半成品";
        QuarterlyReportStockRows.fgSummaryQ2(rows, page, "总库存金额", null, 9652L, 4000);
        QuarterlyReportStockRows.fgSummaryQ2(rows, page, "正常消耗", "86%", 8343L, 4001);
        QuarterlyReportStockRows.fgSummaryQ2(rows, page, "缓慢消耗", "10%", 941L, 4002);
        QuarterlyReportStockRows.fgSummaryQ2(rows, page, "无法消耗", "4%", 369L, 4003);
        QuarterlyReportStockRows.fgDetailQ2(rows, page, "缓慢消耗", "400G QSFP-DD ER4 Lite", "-", "93", "93", "客户不提货", 4026);
        QuarterlyReportStockRows.fgDetailQ2(rows, page, "缓慢消耗", "8x200G OSFP224 DR8 TRO", "74", "6", "80", "验证配置待出货", 4027);
        QuarterlyReportStockRows.fgDetailQ2(rows, page, "缓慢消耗", "1.6T OSFP224 2xFR4 Gen2,Siph", "61", "11", "72", "验证配置待消耗", 4028);
        QuarterlyReportStockRows.fgDetailQ2(rows, page, "缓慢消耗", "8x200G OSFP224 2xDR4 Gen2,Sipho", "63", "-", "63", "验证配置待消耗", 4029);
        QuarterlyReportStockRows.fgDetailQ2(rows, page, "缓慢消耗", "800G OSFP VM8", "35", "15", "51", "搭配使用物料", 4030);
        QuarterlyReportStockRows.fgDetailQ2(rows, page, "缓慢消耗", "800G OSFP 2xFR4 Gen2.1,Sipho", "41", "6", "47", "待销售出货", 4031);
        QuarterlyReportStockRows.fgDetailQ2(rows, page, "缓慢消耗", "其他", "50", "157", "206", null, 4032);
        QuarterlyReportStockRows.fgDetailQ2(rows, page, "缓慢消耗", "相干", "30", "299", "329", null, 4033);
        QuarterlyReportStockRows.fgDetailQ2(rows, page, "无法消耗", "400G QSFP-DD SR4.2 Gen3", "78", "102", "180", "PCBA虚焊不能出货", 4041);
        QuarterlyReportStockRows.fgDetailQ2(rows, page, "无法消耗", "800G OSFP 2xFR4 Gen2 w/AW,Sipho", "24", "59", "83", "F811 PIC性能不良", 4042);
        QuarterlyReportStockRows.fgDetailQ2(rows, page, "无法消耗", "800G OSFP DR8 Gen2.1 w/ST,Sipho", "59", "10", "70", "验证配置取消送样", 4043);
        QuarterlyReportStockRows.fgDetailQ2(rows, page, "无法消耗", "400G QSFP112 DR4 Sipho LPO Gen1.1", "10", "15", "24", "客户验证配置取消", 4044);
        QuarterlyReportStockRows.fgDetailQ2(rows, page, "无法消耗", "其他", "6", "5", "11", null, 4045);
    }

    private static void wip(List<Line> rows) {
        String page = "研发价值-WIP";
        QuarterlyReportStockRows.wipSummaryQ2(rows, page, "iCord WIP总金额", 11400L, 5000);
        QuarterlyReportStockRows.wipSummaryQ2(rows, page, "DO WIP总金额", 49600L, 5001);
        QuarterlyReportStockRows.wipBarQ2(rows, page, "iCord WIP", "相干", 7196L, 5011);
        QuarterlyReportStockRows.wipBarQ2(rows, page, "iCord WIP", "1.6T OSFP224 2xGR4", 1122L, 5012);
        QuarterlyReportStockRows.wipBarQ2(rows, page, "iCord WIP", "800G OSFP PSM4 Sipho", 807L, 5013);
        QuarterlyReportStockRows.wipBarQ2(rows, page, "iCord WIP", "400G QSFP-DD ER4 Lite", 442L, 5014);
        QuarterlyReportStockRows.wipBarQ2(rows, page, "iCord WIP", "8x200G OSFP224 DR8 TRO", 328L, 5015);
        QuarterlyReportStockRows.wipBarQ2(rows, page, "iCord WIP", "8x200G OSFP224 2xDR4 Gen2,Sipho", 273L, 5016);
        QuarterlyReportStockRows.wipBarQ2(rows, page, "iCord WIP", "800G QSFP-DD800 2xFR4,EML", 206L, 5017);
        QuarterlyReportStockRows.wipBarQ2(rows, page, "iCord WIP", "1.6T MBOM", 130L, 5018);
        QuarterlyReportStockRows.wipBarQ2(rows, page, "iCord WIP", "1.6T OSFP224 2xFR4 Gen2,Siph", 107L, 5019);
        QuarterlyReportStockRows.wipBarQ2(rows, page, "iCord WIP", "其他", 867L, 5020);
        QuarterlyReportStockRows.wipBarQ2(rows, page, "DO WIP", "8x200G OSFP224 2xDR4 Gen2,Sipho", 21636L, 5031);
        QuarterlyReportStockRows.wipBarQ2(rows, page, "DO WIP", "8x200G OSFP224 DR8 TRO", 11932L, 5032);
        QuarterlyReportStockRows.wipBarQ2(rows, page, "DO WIP", "8x200G OSFP224 ZFR8-1&-2", 9494L, 5033);
        QuarterlyReportStockRows.wipBarQ2(rows, page, "DO WIP", "1.6T OSFP224 VM8,EML", 2806L, 5034);
        QuarterlyReportStockRows.wipBarQ2(rows, page, "DO WIP", "800G OSFP 2xFR4 Sipho LPO", 1188L, 5035);
        QuarterlyReportStockRows.wipBarQ2(rows, page, "DO WIP", "800G OSFP DR8 Gen2.1 w/ST,Sipho", 739L, 5036);
        QuarterlyReportStockRows.wipBarQ2(rows, page, "DO WIP", "800G OSFP to 2x400G QSFP-DD AOC,Sipho", 515L, 5037);
        QuarterlyReportStockRows.wipBarQ2(rows, page, "DO WIP", "400G QSFP112 DR4 Sipho LPO Gen1.1", 426L, 5038);
        QuarterlyReportStockRows.wipBarQ2(rows, page, "DO WIP", "400G QSFP-DD DR4 Gen3.1", 326L, 5039);
        QuarterlyReportStockRows.wipBarQ2(rows, page, "DO WIP", "其他", 590L, 5040);
    }

    private static void budgetPg(List<Line> rows, String page, String pg, String ratePct, long amountWan, int sortNo) {
        rows.add(new Line(page, "预算使用率", ratePct, null, pg, null, sortNo, amountWan));
    }

    private static void opoDist(
            List<Line> rows, String page, String strategy, String pct, String category, long amount, int sortNo) {
        rows.add(new Line(page, "主要分布", pct, null, strategy, category, sortNo, amount));
    }

    private static void opoTop(List<Line> rows, String page, String project, long amount, int sortNo) {
        rows.add(new Line(page, "OPOTOP10", null, null, project, null, sortNo, amount));
    }

    private static void cat(List<Line> rows, String page, String strategy, String category, String amount, int sortNo) {
        String title = strategy != null ? strategy + " " + category : category;
        rows.add(new Line(page, title, amount, null, category, null, sortNo));
    }

    private static void inv(List<Line> rows, String page, String block, String project, String value, String reason, int sortNo) {
        rows.add(new Line(page, block, value, reason, project, null, sortNo));
    }

    private static void fgRow(
            List<Line> rows,
            String page,
            String block,
            String project,
            String semi,
            String fin,
            String total,
            String reason,
            int sortNo) {
        String value = "半成品:" + semi + ";成品:" + fin + ";合计:" + total;
        rows.add(new Line(page, block, value, reason, project, null, sortNo));
    }

    private static void wipBar(List<Line> rows, String page, String block, String project, String value, int sortNo) {
        rows.add(new Line(page, block, value, null, project, null, sortNo));
    }

    private static void proj(
            List<Line> rows,
            String page,
            String project,
            String inv,
            String opo,
            String wip,
            String h1Dp,
            String h1Del,
            String h2Dp,
            String reason,
            int baseSort) {
        rows.add(new Line(page, "金额-库存", inv, null, project, null, baseSort));
        rows.add(new Line(page, "金额-OPO", opo, null, project, null, baseSort + 1));
        rows.add(new Line(page, "金额-WIP", wip, null, project, null, baseSort + 2));
        rows.add(new Line(page, "H1 DP", h1Dp, null, project, null, baseSort + 3));
        rows.add(new Line(page, "H1 交付", h1Del, null, project, null, baseSort + 4));
        rows.add(new Line(page, "H2 DP", h2Dp, null, project, null, baseSort + 5));
        if (reason != null && !reason.isEmpty()) {
            rows.add(new Line(page, "交付说明", null, reason, project, null, baseSort + 6));
        }
    }
}
