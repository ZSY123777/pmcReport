package com.pva.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 将 PPT 样例（mockData / slide 提取稿）写入 PVA_QuarterlyReportSummary。
 */
@Component
public class QuarterlyReportSummarySeeder {

    /** 六页 PPT 样例完整灌入后行数（含四版本之一）；低于此视为未灌完或仅有手工试数。 */
    public static final int MIN_ROWS_COMPLETE = 150;

    private final JdbcTemplate jdbcTemplate;
    private final QuarterlyReportService quarterlyReportService;

    public QuarterlyReportSummarySeeder(
            @org.springframework.beans.factory.annotation.Qualifier("jdbcTemplate") JdbcTemplate jdbcTemplate,
            QuarterlyReportService quarterlyReportService) {
        this.jdbcTemplate = jdbcTemplate;
        this.quarterlyReportService = quarterlyReportService;
    }

    /** 版本无数据或行数不足（如只有手工试数）时写入 PPT 六页内容。 */
    public int seedIfEmpty(String versionNo) {
        if (versionNo == null || versionNo.length() != 6) {
            return 0;
        }
        int cnt = countVersion(versionNo);
        if (cnt >= MIN_ROWS_COMPLETE) {
            return 0;
        }
        if (cnt > 0) {
            return reseed(versionNo);
        }
        return insertSample(versionNo);
    }

    private int countVersion(String versionNo) {
        Integer cnt = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM dbo.PVA_QuarterlyReportSummary WHERE VersionNo = ?",
                Integer.class,
                versionNo);
        return cnt == null ? 0 : cnt;
    }

    private int insertSample(String versionNo) {
        quarterlyReportService.ensureSummaryTable();
        List<SeedRow> sample = rowsForPptSample(versionNo);
        boolean hasPg = columnExists("ProductGroup");
        boolean hasValueAmt = columnExists("ValueAmt");
        String sql = hasPg
                ? "INSERT INTO dbo.PVA_QuarterlyReportSummary "
                        + "(VersionNo, PageTitle, Title, ValueText, Reason, ProjectName, ProductGroup, SortNo) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)"
                : "INSERT INTO dbo.PVA_QuarterlyReportSummary "
                        + "(VersionNo, PageTitle, Title, ValueText, Reason, ProjectName, SortNo) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?)";
        List<Object[]> batch = new ArrayList<>();
        for (SeedRow r : sample) {
            if (hasPg) {
                batch.add(new Object[] {
                    versionNo,
                    r.pageTitle,
                    r.title,
                    r.valueText,
                    r.reason,
                    r.projectName,
                    r.productGroup,
                    r.sortNo
                });
            } else {
                batch.add(new Object[] {
                    versionNo,
                    r.pageTitle,
                    r.title,
                    r.valueText,
                    r.reason,
                    r.projectName,
                    r.sortNo
                });
            }
        }
        jdbcTemplate.batchUpdate(sql, batch);
        if (hasValueAmt) {
            jdbcTemplate.update(
                    "UPDATE dbo.PVA_QuarterlyReportSummary SET ValueAmt = TRY_CONVERT(DECIMAL(18,4), REPLACE(ValueText, ',', '')) "
                            + "WHERE VersionNo = ? AND ValueAmt IS NULL AND ValueText IS NOT NULL "
                            + "AND ValueText NOT LIKE '%[^0-9.,]%' AND LEN(ValueText) < 20",
                    versionNo);
        }
        return sample.size();
    }

    private boolean columnExists(String column) {
        Integer n = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM sys.columns WHERE object_id = OBJECT_ID(N'dbo.PVA_QuarterlyReportSummary') AND name = ?",
                Integer.class,
                column);
        return n != null && n > 0;
    }

    public void seedAllQuarterVersions2026() {
        for (String v : new String[] { "202603", "202606", "202609", "202612" }) {
            seedIfEmpty(v);
        }
    }

    private static final class SeedRow {
        final String pageTitle;
        final String title;
        final String valueText;
        final String reason;
        final String projectName;
        final String productGroup;
        final int sortNo;

        SeedRow(
                String pageTitle,
                String title,
                String valueText,
                String reason,
                String projectName,
                String productGroup,
                int sortNo) {
            this.pageTitle = pageTitle;
            this.title = title;
            this.valueText = valueText;
            this.reason = reason;
            this.projectName = projectName;
            this.productGroup = productGroup;
            this.sortNo = sortNo;
        }
    }

    private static List<SeedRow> rowsForPptSample(String versionNo) {
        List<SeedRow> rows = new ArrayList<>();
        feeSlide(rows);
        valueSlide(rows);
        opoSlide(rows);
        rawSlide(rows);
        fgSlide(rows);
        wipSlide(rows);
        return rows;
    }

    /** 清空指定版本后重新写入 PPT 样例（运维/开发用）。 */
    public int reseed(String versionNo) {
        if (versionNo == null || versionNo.length() != 6) {
            return 0;
        }
        quarterlyReportService.ensureSummaryTable();
        jdbcTemplate.update("DELETE FROM dbo.PVA_QuarterlyReportSummary WHERE VersionNo = ?", versionNo);
        return insertSample(versionNo);
    }

    private static void feeSlide(List<SeedRow> rows) {
        final String page = "研发费用-财务";
        rows.add(new SeedRow(page, "2026年度预算", null, null, null, null, 100));
        rows.add(new SeedRow(page, "总预算", "26846", null, null, null, 110));
        rows.add(new SeedRow(page, "1~8月实际物耗", "18037", null, null, null, 120));
        rows.add(new SeedRow(page, "使用率", "68%", null, null, null, 130));
        rows.add(new SeedRow(page, "标准值", "67%", null, null, null, 140));
        rows.add(new SeedRow(page, "预算使用率", null, null, null, null, 200));
        addPg(rows, page, "1.6T&0.8T", "预算使用率", "75%", null, 210);
        addPg(rows, page, "1.6T&0.8T", "实际物耗", "11073", null, 211);
        addPg(rows, page, "800G&AOC", "预算使用率", "143%", null, 220);
        addPg(rows, page, "800G&AOC", "实际物耗", "2248", null, 221);
        addPg(rows, page, "400G&200G", "预算使用率", "149%", null, 230);
        addPg(rows, page, "400G&200G", "实际物耗", "1984", null, 231);
        addPg(rows, page, "预研&其他", "预算使用率", "30%", null, 240);
        addPg(rows, page, "预研&其他", "实际物耗", "2732", null, 241);
        rows.add(new SeedRow(page, "项目分布", null, null, null, null, 300));
        addProjBar(rows, page, "1.6T&0.8T", "1.6T OSFP224 2xFR4", "3433", 301);
        addProjBar(rows, page, "1.6T&0.8T", "0.8T OSFP112 DR4", "1883", 302);
        addProjBar(rows, page, "1.6T&0.8T", "1.6T OSFP224 VM8", "1661", 303);
        addProjBar(rows, page, "1.6T&0.8T", "1.6T OSFP224 2xDR4", "1440", 304);
        addProjBar(rows, page, "1.6T&0.8T", "其他", "2657", 305);
        addProjBar(rows, page, "800G&AOC", "800G OSFP 2xFR4", "720", 311);
        addProjBar(rows, page, "800G&AOC", "800G QSFP-DD DR8", "517", 312);
        addProjBar(rows, page, "800G&AOC", "AOC", "405", 313);
        addProjBar(rows, page, "800G&AOC", "800G 其他机种", "337", 314);
        addProjBar(rows, page, "800G&AOC", "其他", "269", 315);
        addProjBar(rows, page, "400G&200G", "400G QSFP112 DR4", "635", 321);
        addProjBar(rows, page, "400G&200G", "200G OSFP", "437", 322);
        addProjBar(rows, page, "400G&200G", "400G SR4.2", "357", 323);
        addProjBar(rows, page, "400G&200G", "200G 其他", "298", 324);
        addProjBar(rows, page, "400G&200G", "其他", "257", 325);
        addProjBar(rows, page, "预研&其他", "预研", "874", 331);
        addProjBar(rows, page, "预研&其他", "成研", "601", 332);
        addProjBar(rows, page, "预研&其他", "公用", "492", 333);
        addProjBar(rows, page, "预研&其他", "验证", "410", 334);
        addProjBar(rows, page, "预研&其他", "其他", "355", 335);
    }

    private static void valueSlide(List<SeedRow> rows) {
        final String page = "研发价值分布";
        rows.add(new SeedRow(
                page,
                "页面说明",
                null,
                "Q3 VS Q2 减少原因：1.6T DR8 G2 beta rls PO 转移 MFG~30 亿；Q4 预测：随着项目 Beta rls 会持续降低",
                null,
                null,
                1000));
        rows.add(new SeedRow(page, "折线图-库存", "Y25/Q4:141868;Y26/Q1:165687;Y26/Q2:251324;Y26/Q3:332888", null, null, null, 1010));
        rows.add(new SeedRow(page, "折线图-WIP", "Y25/Q4:11987;Y26/Q1:66011;Y26/Q2:61118;Y26/Q3:90952", null, null, null, 1011));
        rows.add(new SeedRow(page, "折线图-OPO", "Y25/Q4:1036151;Y26/Q1:2023369;Y26/Q2:5089156;Y26/Q3:4762392", null, null, null, 1012));
        rows.add(new SeedRow(page, "合计-库存", "332888", null, null, null, 1020));
        rows.add(new SeedRow(page, "合计-OPO", "4762392", null, null, null, 1021));
        rows.add(new SeedRow(page, "合计-WIP", "90952", null, null, null, 1022));
        addValueProject(rows, page, "8x200G OSFP224 DR8 TRO", "120048", "950834", "14559", "1387466", "411388", "1701800", "PIC瓶颈", 1100);
        addValueProject(rows, page, "8x200G OSFP224 ZFR8-1&-2", "79741", "943055", "15573", "465000", "115451", "560000", "EML/OB瓶颈", 1110);
        addValueProject(rows, page, "8x200G OSFP224 2xDR4 Gen2,Sipho", "18786", "1587924", "30165", "2421830", "624675", "3164808", "PIC瓶颈", 1120);
        addValueProject(rows, page, "1.6T OSFP224 2xFR4 Gen2,Siph", "18628", "131968", "13849", "607600", "71425", "1040000", "PIC瓶颈", 1130);
        addValueProject(rows, page, "0.8T OSFP112 DR4 Siph", "13000", "131430", "507", "25200", "14012", "134600", "项目验证中", 1140);
        addValueProject(rows, page, "1.6T OSFP224 VM8,EML", "9380", "16842", "2688", "134700", "69766", "45000", "OB瓶颈", 1150);
        addValueProject(rows, page, "400G QSFP112 DR4 Sipho LPO Gen1.1", "4113", "7362", "1449", "-", "185", "-", null, 1160);
        addValueProject(rows, page, "100G QSFP28 BiDi SR1.2 Gen4", "3145", "9261", "43", "360400", "150348", "171000", "PCB瓶颈", 1170);
        addValueProject(rows, page, "其他", "32525", "831908", "5516", null, null, null, null, 1180);
        addValueProject(rows, page, "相干", "33523", "151807", "6602", "100019", "54909", "55620", "ITLA交付delay", 1190);
    }

    private static void opoSlide(List<SeedRow> rows) {
        final String page = "研发价值-OPO";
        rows.add(new SeedRow(page, "OPO总金额", "4762392", null, null, null, 2000));
        rows.add(new SeedRow(page, "环比Q2", "↓6%", null, null, null, 2001));
        rows.add(new SeedRow(page, "策略金额", "4675844", null, null, null, 2002));
        rows.add(new SeedRow(page, "非策略金额", "86548", null, null, null, 2003));
        rows.add(new SeedRow(
                page,
                "备注",
                null,
                "策略备料：DSP套片覆盖率77%，保障供应，降低风险；长周期备料：电子&CHIP set 按DP备料；国产替代：新项目电子料，在陆续验证导入中。",
                null,
                null,
                2004));
        rows.add(new SeedRow(page, "主要分布", null, null, null, null, 2010));
        addOpoCat(rows, page, "策略 98%", "DSP套片", "3679349", 2011);
        addOpoCat(rows, page, null, "CHIP set", "561970", 2012);
        addOpoCat(rows, page, null, "电子", "434526", 2013);
        addOpoCat(rows, page, "非策略 2%", "光无源-MT FA", "10556", 2021);
        addOpoCat(rows, page, null, "光无源-OB", "6438", 2022);
        addOpoCat(rows, page, null, "光无源-其他", "49160", 2023);
        addOpoCat(rows, page, null, "机构-Housing", "1506", 2024);
        addOpoCat(rows, page, null, "机构-其他", "18888", 2025);
        rows.add(new SeedRow(page, "OPO TOP10", null, null, null, null, 2030));
        String[] topProjects = {
            "8x200G OSFP224 2xDR4 Gen2,Sipho", "1587924",
            "8x200G OSFP224 DR8 TRO", "950834",
            "8x200G OSFP224 ZFR8-1&-2", "943055",
            "1.6T OSFP224 2xDR4 Gen3", "507200",
            "1.6T OSFP224 2xFR4 Gen2,Siph", "131968",
            "0.8T OSFP112 DR4 Siph", "131430",
            "ELSFP w/JDM", "88167",
            "800G OSFP 2xFR4 Gen2.1", "54131",
            "其他", "215877",
            "相干", "151807"
        };
        int sn = 2031;
        for (int i = 0; i < topProjects.length; i += 2) {
            rows.add(new SeedRow(page, "TOP项目", topProjects[i + 1], null, topProjects[i], null, sn++));
        }
    }

    private static void rawSlide(List<SeedRow> rows) {
        final String page = "研发价值-原材料";
        rows.add(new SeedRow(page, "Total 总金额", "324017", null, null, null, 3000));
        rows.add(new SeedRow(page, "<1年账龄占比", "99%", null, null, null, 3001));
        rows.add(new SeedRow(page, "无法消耗", "5755", "2%", null, null, 3002));
        rows.add(new SeedRow(page, "缓慢消耗", "8591", "3%", null, null, 3003));
        rows.add(new SeedRow(page, "正常消耗", "309671", "95%", null, null, 3004));
        rows.add(new SeedRow(page, "无法消耗明细", null, null, null, null, 3010));
        addInvDetail(rows, page, "无法消耗", "1.6T OSFP224 VM8,EML", "2879", "Ara风险DSP影响的PCBA；决议：Y27待良品DSP重工", 3011);
        addInvDetail(rows, page, "无法消耗", "8x200G OSFP224 ZFR8-1&-2", "2459", "Ara风险DSP影响的PCBA；决议：Y27待良品DSP重工", 3012);
        addInvDetail(rows, page, "无法消耗", "800G QSFP-DD DR8 Gen2 Spica5n Sipho-TH", "103", "项目计划EOL", 3013);
        addInvDetail(rows, page, "无法消耗", "400G QSFP112 DR4 Sipho LPO", "85", "Ali配置取消订单", 3014);
        addInvDetail(rows, page, "无法消耗", "800G QSFP-DD 2xFR4 Gen2 Spica5n Sipho-TH", "54", "项目计划EOL", 3015);
        addInvDetail(rows, page, "无法消耗", "400G QSFP112 DR4 Sipho LPO Gen1.1", "46", "客户需求取消", 3016);
        addInvDetail(rows, page, "无法消耗", "0.8T OSFP112 FR2.2,Siph", "32", "项目EOL", 3017);
        addInvDetail(rows, page, "无法消耗", "其他", "97", "验证取消，不再有需求", 3018);
        rows.add(new SeedRow(page, "缓慢消耗明细", null, null, null, null, 3020));
        addInvDetail(rows, page, "缓慢消耗", "1.6T OSFP224 2xFR4 Gen2,Siph", "682", "验证/EVB物料", 3021);
        addInvDetail(rows, page, "缓慢消耗", "200G OSFP BSM8+ Gen2", "488", "客户需求减缓", 3022);
        addInvDetail(rows, page, "缓慢消耗", "研发公用项目", "407", "EVB/辅耗材", 3023);
        addInvDetail(rows, page, "缓慢消耗", "800G OSFP 2xFR4 Sipho LPO", "379", "项目暂停投产", 3024);
        addInvDetail(rows, page, "缓慢消耗", "I-TS预研", "330", "EVB/辅材", 3025);
        addInvDetail(rows, page, "缓慢消耗", "800G OSFP 2xFR4 Gen2.1,Sipho", "115", "验证物料", 3026);
        addInvDetail(rows, page, "缓慢消耗", "其他", "1330", "多为验证物料，需求减缓影响", 3027);
        addInvDetail(rows, page, "缓慢消耗", "相干", "4860", "1.项目需求少按MOQ备料；2.备料全年，需求减少", 3028);
    }

    private static void fgSlide(List<SeedRow> rows) {
        final String page = "研发价值-成品&半成品";
        rows.add(new SeedRow(page, "总库存金额", "8871", null, null, null, 4000));
        rows.add(new SeedRow(page, "库龄<1年占比", "96%", null, null, null, 4001));
        rows.add(new SeedRow(page, "无法消耗", "337", "4%", null, null, 4002));
        rows.add(new SeedRow(page, "缓慢消耗", "1283", "14%", null, null, 4003));
        rows.add(new SeedRow(page, "正常消耗", "7251", "82%", null, null, 4004));
        rows.add(new SeedRow(page, "无法消耗明细", null, "半成品192·成品146", null, null, 4010));
        addFgDetail(rows, page, "无法消耗", "400G QSFP-DD SR4.2 Gen3", "40", "102", "142", "PCBA虚焊问题；决议：商务在谈SMT赔偿", 4011);
        addFgDetail(rows, page, "无法消耗", "8x200G OSFP224 DR8 TRO", "82", "-", "82", "晶振问题异常；决议：待确认重工", 4012);
        addFgDetail(rows, page, "无法消耗", "800G OSFP DR8 Gen2.1 w/ST,Sipho", "60", "16", "76", "验证配置取消送样", 4013);
        addFgDetail(rows, page, "无法消耗", "400G QSFP112 DR4 Sipho LPO", "10", "11", "20", "客户验证配置取消", 4014);
        addFgDetail(rows, page, "无法消耗", "其他", "0", "17", "17", "前期验证入库，现无出货需求", 4015);
        rows.add(new SeedRow(page, "缓慢消耗明细", null, "半成品371·成品912", null, null, 4020));
        addFgDetail(rows, page, "缓慢消耗", "400G QSFP-DD ER4 Lite-TH", "-", "183", "183", "客户不提货", 4021);
        addFgDetail(rows, page, "缓慢消耗", "8x200G OSFP224 DR8 TRO", "95", "8", "103", "验证配置待出货", 4022);
        addFgDetail(rows, page, "缓慢消耗", "1.6T OSFP224 2xFR4 Gen2,Siph", "75", "10", "85", "验证配置待消耗", 4023);
        addFgDetail(rows, page, "缓慢消耗", "8x200G OSFP224 2xDR4 Gen2,Sipho", "63", "-", "63", "验证配置待消耗", 4024);
        addFgDetail(rows, page, "缓慢消耗", "1.6T MBOM", "-", "58", "58", "暂停出货", 4025);
        addFgDetail(rows, page, "缓慢消耗", "800G OSFP 2xFR4 Gen2.1,Sipho", "48", "1", "50", "待销售出货", 4026);
        addFgDetail(rows, page, "缓慢消耗", "其他", "39", "234", "273", "-", 4027);
        addFgDetail(rows, page, "缓慢消耗", "相干", "51", "418", "469", "-", 4028);
    }

    private static void wipSlide(List<SeedRow> rows) {
        final String page = "研发价值-WIP";
        rows.add(new SeedRow(page, "iCord WIP总金额", "1.27亿", null, null, null, 5000));
        rows.add(new SeedRow(page, "DO WIP总金额", "7.82亿", null, null, null, 5001));
        rows.add(new SeedRow(page, "iCord WIP分布", null, null, null, null, 5010));
        addWipBar(rows, page, "iCord", "相干", "6602", 5011);
        addWipBar(rows, page, "iCord", "8x200G OSFP224 2xDR4 Gen2, Sipho", "1281", 5012);
        addWipBar(rows, page, "iCord", "0.8T OSFP112 FR2.2 BiDi, Sipho", "1062", 5013);
        addWipBar(rows, page, "iCord", "1.6T OSFP224 2xGR4", "865", 5014);
        addWipBar(rows, page, "iCord", "0.8T OSFP112 DR4 Siph", "533", 5015);
        addWipBar(rows, page, "iCord", "8x200G OSFP224 DR8 TRO", "343", 5016);
        addWipBar(rows, page, "iCord", "8x200G OSFP224 ZFR8-1&-2", "224", 5017);
        addWipBar(rows, page, "iCord", "其他", "1811", 5018);
        rows.add(new SeedRow(page, "DO WIP分布", null, null, null, null, 5020));
        addWipBar(rows, page, "DO WIP", "8x200G OSFP224 2xDR4 Gen2, Sipho", "28884", 5021);
        addWipBar(rows, page, "DO WIP", "8x200G OSFP224 ZFR8-1&-2", "15349", 5022);
        addWipBar(rows, page, "DO WIP", "8x200G OSFP224 DR8 TRO", "14216", 5023);
        addWipBar(rows, page, "DO WIP", "1.6T OSFP224 2xFR4 Gen2, Siph", "13849", 5024);
        addWipBar(rows, page, "DO WIP", "1.6T OSFP224 VM8, EML", "2687", 5025);
        addWipBar(rows, page, "DO WIP", "400G QSFP112 DR4 Sipho LPO Gen1.1", "1433", 5026);
        addWipBar(rows, page, "DO WIP", "800G QSFP-DD800 2xFR4, EML", "815", 5027);
        addWipBar(rows, page, "DO WIP", "其他", "997", 5028);
    }

    private static void addPg(
            List<SeedRow> rows, String page, String pg, String title, String value, String reason, int sortNo) {
        rows.add(new SeedRow(page, title, value, reason, null, pg, sortNo));
    }

    private static void addProjBar(List<SeedRow> rows, String page, String pg, String project, String value, int sortNo) {
        rows.add(new SeedRow(page, "项目分布", value, null, project, pg, sortNo));
    }

    private static void addOpoCat(List<SeedRow> rows, String page, String strategy, String category, String amount, int sortNo) {
        String title = strategy != null ? strategy + " " + category : category;
        rows.add(new SeedRow(page, title, amount, null, category, null, sortNo));
    }

    private static void addInvDetail(
            List<SeedRow> rows, String page, String block, String project, String value, String reason, int sortNo) {
        rows.add(new SeedRow(page, block, value, reason, project, null, sortNo));
    }

    private static void addFgDetail(
            List<SeedRow> rows,
            String page,
            String block,
            String project,
            String semi,
            String fin,
            String total,
            String reason,
            int sortNo) {
        String value = "半成品:" + semi + ";成品:" + fin + ";合计:" + total;
        rows.add(new SeedRow(page, block, value, reason, project, null, sortNo));
    }

    private static void addWipBar(List<SeedRow> rows, String page, String block, String project, String value, int sortNo) {
        rows.add(new SeedRow(page, block, value, null, project, null, sortNo));
    }

    private static void addValueProject(
            List<SeedRow> rows,
            String page,
            String project,
            String inv,
            String opo,
            String wip,
            String q13Dp,
            String q13Del,
            String q4Dp,
            String reason,
            int baseSort) {
        rows.add(new SeedRow(page, "金额-库存", inv, null, project, null, baseSort));
        rows.add(new SeedRow(page, "金额-OPO", opo, null, project, null, baseSort + 1));
        rows.add(new SeedRow(page, "金额-WIP", wip, null, project, null, baseSort + 2));
        rows.add(new SeedRow(page, "Q1-Q3 DP", q13Dp, null, project, null, baseSort + 3));
        rows.add(new SeedRow(page, "Q1-Q3 交付", q13Del, null, project, null, baseSort + 4));
        rows.add(new SeedRow(page, "Q4 DP", q4Dp, null, project, null, baseSort + 5));
        if (reason != null && !reason.isEmpty()) {
            rows.add(new SeedRow(page, "交付说明", null, reason, project, null, baseSort + 6));
        }
    }
}
