package com.pva.service;

import java.util.ArrayList;
import java.util.List;

/** Q1PPT.pptx（202603）六页内容，从 Downloads/Q1PPT.pptx 解析。 */
public final class QuarterlyReportSummaryQ1Rows {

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

    private QuarterlyReportSummaryQ1Rows() {}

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
        rows.add(new Line(page, "1~3月实际物耗", "5402", null, null, null, 120));
        rows.add(new Line(page, "使用率", "20%", null, null, null, 130));
        rows.add(new Line(page, "标准值", "25%", null, null, null, 140));
        budgetPg(rows, page, "1.6T&0.8T", "23%", 3340L, 210);
        budgetPg(rows, page, "800G", "32%", 500L, 220);
        budgetPg(rows, page, "400G&200G", "41%", 543L, 230);
        budgetPg(rows, page, "预研&其他", "11%", 1019L, 240);
        QuarterlyReportFeeDistRows.addGroupQ1(
                rows,
                page,
                "1.6T&0.8T",
                89,
                3340,
                301,
                new String[][] {
                    { "1.6T ZFR8", "26" },
                    { "1.6T VM8/2XGR4", "31" },
                    { "1.6T DR8 FR0 GN2/TRO", "20" },
                    { "1.6T 2XFR4 GN2", "12" },
                    { "其他", "11" }
                });
        QuarterlyReportFeeDistRows.addGroupQ1(
                rows,
                page,
                "800G",
                126,
                500,
                311,
                new String[][] {
                    { "800G QDD 2xFR4 EML", "100" },
                    { "800G O 2xDR4 LPO/TH", "16" },
                    { "800G QDD SR8/TH", "6" },
                    { "800G O DR8 Gn2.1 w/ST", "5" },
                    { "其他", "-26" }
                });
        QuarterlyReportFeeDistRows.addGroupQ1(
                rows,
                page,
                "400G&200G",
                93,
                543,
                321,
                new String[][] {
                    { "400G QDD ER4", "72" },
                    { "400G Q112 DR4 LPO Gn1.1", "11" },
                    { "400G QDD FR4 Gn4/TH", "7" },
                    { "400G O FR4", "3" },
                    { "其他", "6" }
                });
        QuarterlyReportFeeDistRows.addGroupQ1(
                rows,
                page,
                "预研&其他",
                74,
                1019,
                331,
                new String[][] {
                    { "I-TS 预研", "30" },
                    { "XPO", "26" },
                    { "CPO/NPO", "10" },
                    { "PIC Wafer Qual/TH", "8" },
                    { "其他", "26" }
                });
    }

    private static void value(List<Line> rows) {
        String page = "研发价值分布";
        rows.add(new Line(
                page,
                "页面说明",
                null,
                "不含DO对应材料；策略占~95%(DSP/电子料/CHIP set)；PS：不含AOC由MFG去备端子对应材料",
                null,
                null,
                1000));
        rows.add(new Line(page, "OPO总计", "2023369", null, null, null, 1010));
        rows.add(new Line(page, "库存总计", "165687", null, null, null, 1011));
        rows.add(new Line(
                page,
                "WIP说明",
                null,
                "WIP上涨：EML（ZFR8/VM8)~60%；其次1.6T 2XFR4/DR8 TRO ~13%",
                null,
                null,
                1012));
        rows.add(new Line(page, "折线图-库存", "Y25/Q2:77165;Y25/Q3:62071;Y25/Q4:141868;Y26/Q1:165687", null, null, null, 1020));
        rows.add(new Line(page, "折线图-WIP", "Y25/Q2:6037;Y25/Q3:5893;Y25/Q4:8287;Y26/Q1:21710", null, null, null, 1021));
        rows.add(new Line(page, "折线图-OPO", "Y25/Q2:264485;Y25/Q3:528460;Y25/Q4:1036151;Y26/Q1:2023369", null, null, null, 1022));
        rows.add(new Line(page, "OPO-产品组分布", null, null, null, null, 1030));
        pgVal(rows, page, "1.6T/0.8T", "1849606", 1031);
        pgVal(rows, page, "相干", "129865", 1032);
        pgVal(rows, page, "800G", "17550", 1033);
        pgVal(rows, page, "400G", "10091", 1034);
        pgVal(rows, page, "200G", "9914", 1035);
        pgVal(rows, page, "AOC", "4834", 1036);
        pgVal(rows, page, "其他", "1508", 1037);
        rows.add(new Line(page, "库存-产品组分布", null, null, null, null, 1040));
        pgVal(rows, page, "1.6T/0.8T", "124393", 1041);
        pgVal(rows, page, "相干", "21273", 1042);
        pgVal(rows, page, "800G", "9543", 1043);
        pgVal(rows, page, "400G", "5500", 1044);
        pgVal(rows, page, "200G", "1826", 1045);
        pgVal(rows, page, "AOC", "802", 1046);
        pgVal(rows, page, "其他", "2350", 1047);
        rows.add(new Line(page, "OPO项目TOP", null, null, null, null, 1050));
        topOpo(rows, page, "8x200G OSFP224 2xDR4 Gen2,Sipho", "651612", 1051);
        topOpo(rows, page, "1.6T OSFP224 2xDR4 Gen3,Siph", "451673", 1052);
        topOpo(rows, page, "8x200G OSFP224 ZFR8-1&-2", "310438", 1053);
        topOpo(rows, page, "8x200G OSFP224 DR8 TRO", "207595", 1054);
        topOpo(rows, page, "1.6T OSFP224 2xFR4 Gen2,Siph", "89309", 1055);
        topOpo(rows, page, "1.6T OSFP224 VM8,EML", "38995", 1056);
        topOpo(rows, page, "800G OSFP PSM4 Sipho", "27254", 1057);
        topOpo(rows, page, "0.8T OSFP112 FR4,Siph", "24659", 1058);
        topOpo(rows, page, "其他", "91969", 1059);
        topOpo(rows, page, "相干", "129865", 1060);
    }

    private static void opo(List<Line> rows) {
        String page = "研发价值-OPO";
        rows.add(new Line(page, "占比", "73%", null, "DSP套片", null, 2000));
        rows.add(new Line(page, "占比", "14%", null, "电子", null, 2001));
        rows.add(new Line(page, "占比", "8%", null, "CHIP set", null, 2002));
        rows.add(new Line(page, "占比", "3%", null, "光无源", null, 2003));
        rows.add(new Line(page, "占比", "2%", null, "机构", null, 2004));
        rows.add(new Line(page, "总金额", null, null, null, null, 2010, 2023369L));
        rows.add(new Line(page, "总金额", null, null, "策略金额", null, 2011, 1925177L));
        rows.add(new Line(page, "总金额", null, null, "非策略金额", null, 2012, 98192L));
        opoDist(rows, page, "策略", "95%", "DSP套片", 1475284L, 2020);
        opoDist(rows, page, "策略", null, "电子料", 288008L, 2021);
        opoDist(rows, page, "策略", null, "CHIP set(大批量MFG下单)", 161885L, 2022);
        opoDist(rows, page, "非策略", "5%", "光无源-MT FA", 18302L, 2030);
        opoDist(rows, page, "非策略", null, "光无源-OB", 10031L, 2031);
        opoDist(rows, page, "非策略", null, "光无源-其他", 41484L, 2032);
        opoDist(rows, page, "非策略", null, "机构-Housing", 12881L, 2033);
        opoDist(rows, page, "非策略", null, "机构-其他", 15494L, 2034);
        opoTop(rows, page, "8x200G OSFP224 2xDR4 Gen2,Sipho", 618622L, 2040);
        opoTop(rows, page, "8x200G OSFP224 ZFR8-1&-2", 310000L, 2041);
        opoTop(rows, page, "8x200G OSFP224 DR8 TRO", 280000L, 2042);
        opoTop(rows, page, "1.6T OSFP224 2xFR4 Gen2,Siph", 120000L, 2043);
        opoTop(rows, page, "0.8T OSFP112 DR4 Siph", 111887L, 2044);
        opoTop(rows, page, "800G OSFP PSM4 Sipho", 27254L, 2045);
        opoTop(rows, page, "0.8T OSFP112 FR4,Siph", 24659L, 2046);
        opoTop(rows, page, "其他", 91969L, 2047);
        opoTop(rows, page, "相干", 129865L, 2048);
    }

    private static void raw(List<Line> rows) {
        String page = "研发价值-原材料";
        QuarterlyReportStockRows.rawSummaryQ1(rows, page, "TOTAL", null, 158600L, 3000);
        QuarterlyReportStockRows.rawSummaryQ1(rows, page, "<1年占比", "98%", null, 3001);
        QuarterlyReportStockRows.rawSummaryQ1(rows, page, "无法消耗", "3%", 63L, 3002);
        QuarterlyReportStockRows.rawSummaryQ1(rows, page, "正常消耗", "41%", 967L, 3003);
        QuarterlyReportStockRows.rawSummaryQ1(rows, page, "缓慢消耗", "56%", 1350L, 3004);
        QuarterlyReportStockRows.rawDetailQ1(rows, page, "无法消耗", "100G QSFP28 BiDi SR1.2 Gen4", 16L, "vcsel IIVI配置", 3011);
        QuarterlyReportStockRows.rawDetailQ1(rows, page, "无法消耗", "8x200G OSFP224 DR8,Siph", 15L, "验证物料待处理", 3012);
        QuarterlyReportStockRows.rawDetailQ1(rows, page, "无法消耗", "800G QSFP-DD SR8", 11L, "Sony Vcsel不良", 3013);
        QuarterlyReportStockRows.rawDetailQ1(rows, page, "无法消耗", "其他", 21L, null, 3014);
        QuarterlyReportStockRows.rawDetailQ1(rows, page, "缓慢消耗", "研发公用项目", 124L, "辅材/Cage/EVB", 3036);
        QuarterlyReportStockRows.rawDetailQ1(rows, page, "缓慢消耗", "I-TS预研", 57L, "辅材/验证物料", 3037);
        QuarterlyReportStockRows.rawDetailQ1(rows, page, "缓慢消耗", "8x200G OSFP224 DR8 TRO", 38L, "验证物料/EVB/电源IC", 3038);
        QuarterlyReportStockRows.rawDetailQ1(rows, page, "缓慢消耗", "200G OSFP BSM8+ Gen2", 30L, "需求减少TBD", 3039);
        QuarterlyReportStockRows.rawDetailQ1(rows, page, "缓慢消耗", "8x200G OSFP224 DR8,Siph", 25L, "高频验证对应的EVB/PCB", 3040);
        QuarterlyReportStockRows.rawDetailQ1(rows, page, "缓慢消耗", "400G OFC-EMLITFLN/Sipho", 17L, "验证物料", 3041);
        QuarterlyReportStockRows.rawDetailQ1(rows, page, "缓慢消耗", "桌面型测试系统", 6L, "验证物料", 3042);
        QuarterlyReportStockRows.rawDetailQ1(rows, page, "缓慢消耗", "其他", 41L, null, 3043);
        QuarterlyReportStockRows.rawDetailQ1(rows, page, "缓慢消耗", "相干", 1012L, "验证物料/需求减少等", 3044);
    }

    private static void fg(List<Line> rows) {
        String page = "研发价值-成品&半成品";
        QuarterlyReportStockRows.fgSummaryQ1(rows, page, "总库存金额", null, 7323L, 4000);
        QuarterlyReportStockRows.fgSummaryQ1(rows, page, "正常消耗", "82%", 6020L, 4001);
        QuarterlyReportStockRows.fgSummaryQ1(rows, page, "缓慢消耗", "15%", 1063L, 4002);
        QuarterlyReportStockRows.fgSummaryQ1(rows, page, "无法消耗", "3%", 240L, 4003);
        QuarterlyReportStockRows.fgDetailQ1(rows, page, "缓慢消耗", "8x200G OSFP224 DR8 TRO", "237", "5", "242", "验证物料待确认出货", 4026);
        QuarterlyReportStockRows.fgDetailQ1(rows, page, "缓慢消耗", "1.6T OSFP224 2xFR4 Gen2,Siph", "48", "94", "142", "机构样品/OE工单消耗(RX lens手动耦合品)", 4027);
        QuarterlyReportStockRows.fgDetailQ1(rows, page, "缓慢消耗", "800G OSFP 2xFR4 Gen2.1,Sipho", "43", "21", "65", "验证PIC(各厂区)物料", 4028);
        QuarterlyReportStockRows.fgDetailQ1(rows, page, "缓慢消耗", "800G OSFP 2xFR4 Gen2.1 w/ST,Sipho", "-", "64", "64", "待销售出货", 4029);
        QuarterlyReportStockRows.fgDetailQ1(rows, page, "缓慢消耗", "800G OSFP VM8", "35", "15", "51", "搭配使用物料", 4030);
        QuarterlyReportStockRows.fgDetailQ1(rows, page, "缓慢消耗", "800G OSFP GFR4", "13", "26", "40", "RMA/待重工消耗品", 4031);
        QuarterlyReportStockRows.fgDetailQ1(rows, page, "缓慢消耗", "其他", "48", "106", "154", null, 4032);
        QuarterlyReportStockRows.fgDetailQ1(rows, page, "缓慢消耗", "相干", "62", "245", "307", null, 4033);
        QuarterlyReportStockRows.fgDetailQ1(rows, page, "无法消耗", "400G QSFP-DD SR4.2 Gen3", "45", "97", "142", "PCBA虚焊不能出货", 4041);
        QuarterlyReportStockRows.fgDetailQ1(rows, page, "无法消耗", "800G QSFP-DD SR8-TH", "-", "33", "33", "验证Sony配置取消", 4042);
        QuarterlyReportStockRows.fgDetailQ1(
                rows, page, "无法消耗", "800G OSFP112 to 2x400G QSFP112 Y AOC Sipho LPO", "-", "14", "14", "客户取消6米订单", 4043);
        QuarterlyReportStockRows.fgDetailQ1(rows, page, "无法消耗", "800G OSFP DR8 Gen2 w/ST,Sipho", "11", "-", "11", "验证配置送样取消", 4044);
        QuarterlyReportStockRows.fgDetailQ1(rows, page, "无法消耗", "400G QSFP112 DR4 Sipho LPO", "10", "11", "21", "客户取消6米订单", 4045);
        QuarterlyReportStockRows.fgDetailQ1(rows, page, "无法消耗", "其他", "-", "19", "19", "验证物料", 4046);
    }

    private static void wip(List<Line> rows) {
        String page = "研发价值-WIP";
        QuarterlyReportStockRows.wipSummaryQ1(rows, page, "iCord WIP总金额", 21700L, 5000);
        QuarterlyReportStockRows.wipSummaryQ1(rows, page, "DO WIP总金额", 44300L, 5001);
        QuarterlyReportStockRows.wipBarQ1(rows, page, "iCord WIP", "8x200G OSFP224 ZFR8-1&-2", 6209L, 5011);
        QuarterlyReportStockRows.wipBarQ1(rows, page, "iCord WIP", "1.6T OSFP224 VM8,EML", 3191L, 5012);
        QuarterlyReportStockRows.wipBarQ1(rows, page, "iCord WIP", "8x200G OSFP224 2xDR4 Gen2,Sipho", 1202L, 5013);
        QuarterlyReportStockRows.wipBarQ1(rows, page, "iCord WIP", "400G QSFP-DD ER4 Lite", 978L, 5014);
        QuarterlyReportStockRows.wipBarQ1(rows, page, "iCord WIP", "1.6T OSFP224 2xFR4 Gen2,Siph", 536L, 5015);
        QuarterlyReportStockRows.wipBarQ1(rows, page, "iCord WIP", "8x200G OSFP224 DR8 TRO", 387L, 5016);
        QuarterlyReportStockRows.wipBarQ1(rows, page, "iCord WIP", "400G QSFP112 DR4 Sipho LPO Gen1.1", 233L, 5017);
        QuarterlyReportStockRows.wipBarQ1(rows, page, "iCord WIP", "1.6T OSFP224 2xGR4", 212L, 5018);
        QuarterlyReportStockRows.wipBarQ1(rows, page, "iCord WIP", "其他", 1461L, 5019);
        QuarterlyReportStockRows.wipBarQ1(rows, page, "iCord WIP", "相干", 7301L, 5020);
        QuarterlyReportStockRows.wipBarQ1(rows, page, "DO WIP", "800G OSFP GFR4", 14528L, 5031);
        QuarterlyReportStockRows.wipBarQ1(rows, page, "DO WIP", "8x200G OSFP224 DR8 TRO", 6846L, 5032);
        QuarterlyReportStockRows.wipBarQ1(rows, page, "DO WIP", "1.6T OSFP224 2xFR4 Gen2,Siph", 6471L, 5033);
        QuarterlyReportStockRows.wipBarQ1(rows, page, "DO WIP", "8x200G OSFP224 ZFR8-1&-2", 5813L, 5034);
        QuarterlyReportStockRows.wipBarQ1(rows, page, "DO WIP", "1.6T OSFP224 VM8,EML", 4832L, 5035);
        QuarterlyReportStockRows.wipBarQ1(rows, page, "DO WIP", "800G OSFP 2xFR4 Sipho LPO", 3022L, 5036);
        QuarterlyReportStockRows.wipBarQ1(rows, page, "DO WIP", "8x200G OSFP224 2xDR4 Gen2,Sipho", 1849L, 5037);
        QuarterlyReportStockRows.wipBarQ1(rows, page, "DO WIP", "800G OSFP112 AOC LPO,Sipho", 294L, 5038);
        QuarterlyReportStockRows.wipBarQ1(rows, page, "DO WIP", "800G OSFP112 LPO to 2x400G QSFP112 LPO AOC,Sipho", 187L, 5039);
        QuarterlyReportStockRows.wipBarQ1(rows, page, "DO WIP", "其他", 461L, 5040);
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

    private static void pgVal(List<Line> rows, String page, String pg, String value, int sortNo) {
        rows.add(new Line(page, "产品组金额", value, null, null, pg, sortNo));
    }

    private static void topOpo(List<Line> rows, String page, String project, String value, int sortNo) {
        rows.add(new Line(page, "TOP项目", value, null, project, null, sortNo));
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
}
