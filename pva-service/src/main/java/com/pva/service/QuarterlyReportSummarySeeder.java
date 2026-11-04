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

    /** Q3 模板样例行数（仅用于测试断言）。 */
    public static final int MIN_ROWS_COMPLETE = 150;

    private final JdbcTemplate jdbcTemplate;
    private final QuarterlyReportService quarterlyReportService;

    public QuarterlyReportSummarySeeder(
            @org.springframework.beans.factory.annotation.Qualifier("jdbcTemplate") JdbcTemplate jdbcTemplate,
            QuarterlyReportService quarterlyReportService) {
        this.jdbcTemplate = jdbcTemplate;
        this.quarterlyReportService = quarterlyReportService;
    }

    /** 版本无任何行时写入 Q3 参考样例（绝不覆盖已有数据，避免冲掉 Q1/Q2 专版）。 */
    public int seedIfEmpty(String versionNo) {
        if (versionNo == null || versionNo.length() != 6) {
            return 0;
        }
        if (countVersion(versionNo) > 0) {
            return 0;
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
        return insertSampleRows(versionNo, rowsForPptSample(versionNo));
    }

    private int insertSampleRows(String versionNo, List<SeedRow> sample) {
        quarterlyReportService.ensureSummaryTable();
        boolean hasPg = columnExists("ProductGroup");
        boolean hasValueAmt = columnExists("ValueAmt");
        String sql;
        if (hasPg && hasValueAmt) {
            sql = "INSERT INTO dbo.PVA_QuarterlyReportSummary "
                    + "(VersionNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup, SortNo) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
        } else if (hasPg) {
            sql = "INSERT INTO dbo.PVA_QuarterlyReportSummary "
                    + "(VersionNo, PageTitle, Title, ValueText, Reason, ProjectName, ProductGroup, SortNo) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
        } else {
            sql = "INSERT INTO dbo.PVA_QuarterlyReportSummary "
                    + "(VersionNo, PageTitle, Title, ValueText, Reason, ProjectName, SortNo) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?)";
        }
        List<Object[]> batch = new ArrayList<>();
        for (SeedRow r : sample) {
            if (hasPg && hasValueAmt) {
                batch.add(new Object[] {
                    versionNo,
                    r.pageTitle,
                    r.title,
                    r.valueText,
                    r.valueAmt,
                    r.reason,
                    r.projectName,
                    r.productGroup,
                    r.sortNo
                });
            } else if (hasPg) {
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
        seedQ1IfEmpty("202603");
        seedQ2IfEmpty("202606");
        seedIfEmpty("202609");
        seedIfEmpty("202612");
    }

    /** Q1 专版：仅当 202603 无行时写入 Q1PPT 解析稿。 */
    public int seedQ1IfEmpty(String versionNo) {
        if (versionNo == null || versionNo.length() != 6) {
            versionNo = "202603";
        }
        if (countVersion(versionNo) > 0) {
            return 0;
        }
        return insertSampleRows(versionNo, linesToSeedRows(QuarterlyReportSummaryQ1Rows.lines()));
    }

    /** Q2 专版：仅当 202606 无行时写入 Q2PPT 解析稿。 */
    public int seedQ2IfEmpty(String versionNo) {
        if (versionNo == null || versionNo.length() != 6) {
            versionNo = "202606";
        }
        if (countVersion(versionNo) > 0) {
            return 0;
        }
        return insertSampleRows(versionNo, linesToSeedRows(QuarterlyReportSummaryQ2Rows.lines()));
    }

    private static final class SeedRow {
        final String pageTitle;
        final String title;
        final String valueText;
        final String reason;
        final String projectName;
        final String productGroup;
        final int sortNo;
        final Long valueAmt;

        SeedRow(
                String pageTitle,
                String title,
                String valueText,
                String reason,
                String projectName,
                String productGroup,
                int sortNo) {
            this(pageTitle, title, valueText, reason, projectName, productGroup, sortNo, null);
        }

        SeedRow(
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

    /** Q1PPT → 版本 202603（删旧后写入）。 */
    public int reseedQ1Ppt(String versionNo) {
        if (versionNo == null || versionNo.length() != 6) {
            versionNo = "202603";
        }
        quarterlyReportService.ensureSummaryTable();
        jdbcTemplate.update("DELETE FROM dbo.PVA_QuarterlyReportSummary WHERE VersionNo = ?", versionNo);
        return insertSampleRows(versionNo, linesToSeedRows(QuarterlyReportSummaryQ1Rows.lines()));
    }

    /** Q2PPT → 版本 202606（删旧后写入）。 */
    public int reseedQ2Ppt(String versionNo) {
        if (versionNo == null || versionNo.length() != 6) {
            versionNo = "202606";
        }
        quarterlyReportService.ensureSummaryTable();
        jdbcTemplate.update("DELETE FROM dbo.PVA_QuarterlyReportSummary WHERE VersionNo = ?", versionNo);
        return insertSampleRows(versionNo, linesToSeedRows(QuarterlyReportSummaryQ2Rows.lines()));
    }

    /** 8月PPT（Downloads）→ 版本 202608：删旧后写入六页样例（1~8 月财务 + 全页）。 */
    public int reseedAug8Ppt(String versionNo) {
        if (versionNo == null || versionNo.length() != 6) {
            versionNo = "202608";
        }
        quarterlyReportService.ensureSummaryTable();
        jdbcTemplate.update("DELETE FROM dbo.PVA_QuarterlyReportSummary WHERE VersionNo = ?", versionNo);
        return insertSampleRows(versionNo, rowsForPptSample(versionNo));
    }

    private static List<SeedRow> linesToSeedRows(List<?> lines) {
        List<SeedRow> rows = new ArrayList<>();
        for (Object o : lines) {
            if (o instanceof QuarterlyReportSummaryQ1Rows.Line) {
                QuarterlyReportSummaryQ1Rows.Line line = (QuarterlyReportSummaryQ1Rows.Line) o;
                rows.add(new SeedRow(
                        line.pageTitle,
                        line.title,
                        line.valueText,
                        line.reason,
                        line.projectName,
                        line.productGroup,
                        line.sortNo,
                        line.valueAmt));
            } else if (o instanceof QuarterlyReportSummaryQ2Rows.Line) {
                QuarterlyReportSummaryQ2Rows.Line line = (QuarterlyReportSummaryQ2Rows.Line) o;
                rows.add(new SeedRow(
                        line.pageTitle,
                        line.title,
                        line.valueText,
                        line.reason,
                        line.projectName,
                        line.productGroup,
                        line.sortNo,
                        line.valueAmt));
            }
        }
        return rows;
    }

    private static void feeSlide(List<SeedRow> rows) {
        final String page = "研发费用-财务";
        rows.add(new SeedRow(page, "总预算", "26846", null, null, null, 110));
        rows.add(new SeedRow(page, "1~8月实际物耗", "18037", null, null, null, 120));
        rows.add(new SeedRow(page, "使用率", "68%", null, null, null, 130));
        rows.add(new SeedRow(page, "标准值", "67%", null, null, null, 140));
        addBudgetPg(rows, page, "1.6T&0.8T", "75%", 11073L, 210);
        addBudgetPg(rows, page, "800G&AOC", "143%", 2248L, 220);
        addBudgetPg(rows, page, "400G&200G", "149%", 1984L, 230);
        addBudgetPg(rows, page, "预研&其他", "30%", 2732L, 240);
        addDistTotal(rows, page, "1.6T&0.8T", 90, 11073L, 301);
        addDistItem(rows, page, "1.6T&0.8T", "1.6T OSFP224 2xFR4", 3433L, 11073L, 302);
        addDistItem(rows, page, "1.6T&0.8T", "0.8T OSFP112 DR4", 1883L, 11073L, 303);
        addDistItem(rows, page, "1.6T&0.8T", "1.6T OSFP224 VM8", 1661L, 11073L, 304);
        addDistItem(rows, page, "1.6T&0.8T", "1.6T OSFP224 2xDR4", 1440L, 11073L, 305);
        addDistItem(rows, page, "1.6T&0.8T", "其他", 2657L, 11073L, 306);
        addDistTotal(rows, page, "800G&AOC", 90, 2248L, 311);
        addDistItem(rows, page, "800G&AOC", "800G OSFP 2xFR4", 720L, 2248L, 312);
        addDistItem(rows, page, "800G&AOC", "800G QSFP-DD DR8", 517L, 2248L, 313);
        addDistItem(rows, page, "800G&AOC", "AOC", 405L, 2248L, 314);
        addDistItem(rows, page, "800G&AOC", "800G 其他机种", 337L, 2248L, 315);
        addDistItem(rows, page, "800G&AOC", "其他", 269L, 2248L, 316);
        addDistTotal(rows, page, "400G&200G", 90, 1984L, 321);
        addDistItem(rows, page, "400G&200G", "400G QSFP112 DR4", 635L, 1984L, 322);
        addDistItem(rows, page, "400G&200G", "200G OSFP", 437L, 1984L, 323);
        addDistItem(rows, page, "400G&200G", "400G SR4.2", 357L, 1984L, 324);
        addDistItem(rows, page, "400G&200G", "200G 其他", 298L, 1984L, 325);
        addDistItem(rows, page, "400G&200G", "其他", 257L, 1984L, 326);
        addDistTotal(rows, page, "预研&其他", 74, 2732L, 331);
        addDistItem(rows, page, "预研&其他", "预研", 874L, 2732L, 332);
        addDistItem(rows, page, "预研&其他", "成研", 601L, 2732L, 333);
        addDistItem(rows, page, "预研&其他", "公用", 492L, 2732L, 334);
        addDistItem(rows, page, "预研&其他", "验证", 410L, 2732L, 335);
        addDistItem(rows, page, "预研&其他", "其他", 355L, 2732L, 336);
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
        rows.add(new SeedRow(page, "占比", "77%", null, "DSP套片", null, 2000));
        rows.add(new SeedRow(page, "占比", "12%", null, "CHIP set", null, 2001));
        rows.add(new SeedRow(page, "占比", "9%", null, "电子", null, 2002));
        rows.add(new SeedRow(page, "占比", "1%", null, "光无源", null, 2003));
        rows.add(new SeedRow(page, "占比", "1%", null, "机构", null, 2004));
        rows.add(new SeedRow(page, "总金额", "6%", "Q2", null, "下跌", 2010, 4762392L));
        rows.add(new SeedRow(page, "总金额", null, null, "策略金额", null, 2011, 4675844L));
        rows.add(new SeedRow(page, "总金额", null, null, "非策略金额", null, 2012, 86548L));
        rows.add(new SeedRow(
                page,
                "备注",
                null,
                "策略备料：DSP套片覆盖率77%，保障供应，降低风险；长周期备料：电子&CHIP set 按DP备料；国产替代：新项目电子料，在陆续验证导入中。",
                null,
                null,
                2013));
        addOpoDist(rows, page, "策略", "98%", "DSP套片", 3679349L, 2020);
        addOpoDist(rows, page, "策略", null, "CHIP set", 561970L, 2021);
        addOpoDist(rows, page, "策略", null, "电子", 434526L, 2022);
        addOpoDist(rows, page, "非策略", "2%", "光无源-MT FA", 10556L, 2030);
        addOpoDist(rows, page, "非策略", null, "光无源-OB", 6438L, 2031);
        addOpoDist(rows, page, "非策略", null, "光无源-其他", 49160L, 2032);
        addOpoDist(rows, page, "非策略", null, "机构-Housing", 1506L, 2033);
        addOpoDist(rows, page, "非策略", null, "机构-其他", 18888L, 2034);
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
        int sn = 2040;
        for (int i = 0; i < topProjects.length; i += 2) {
            addOpoTop(rows, page, topProjects[i], Long.parseLong(topProjects[i + 1]), sn++);
        }
    }

    private static void rawSlide(List<SeedRow> rows) {
        final String page = "研发价值-原材料";
        addRawSummary(rows, page, "TOTAL", null, 324017L, 3000);
        addRawSummary(rows, page, "<1年占比", "99%", null, 3001);
        addRawSummary(rows, page, "无法消耗", "2%", 5755L, 3002);
        addRawSummary(rows, page, "缓慢消耗", "3%", 8591L, 3003);
        addRawSummary(rows, page, "正常消耗", "95%", 309671L, 3004);
        addInvDetail(rows, page, "无法消耗", "1.6T OSFP224 VM8,EML", 2879L, "Ara风险DSP影响的PCBA；决议：Y27待良品DSP重工", 3011);
        addInvDetail(rows, page, "无法消耗", "8x200G OSFP224 ZFR8-1&-2", 2459L, "Ara风险DSP影响的PCBA；决议：Y27待良品DSP重工", 3012);
        addInvDetail(rows, page, "无法消耗", "800G QSFP-DD DR8 Gen2 Spica5n Sipho-TH", 103L, "项目计划EOL", 3013);
        addInvDetail(rows, page, "无法消耗", "400G QSFP112 DR4 Sipho LPO", 85L, "Ali配置取消订单", 3014);
        addInvDetail(rows, page, "无法消耗", "800G QSFP-DD 2xFR4 Gen2 Spica5n Sipho-TH", 54L, "项目计划EOL", 3015);
        addInvDetail(rows, page, "无法消耗", "400G QSFP112 DR4 Sipho LPO Gen1.1", 46L, "客户需求取消", 3016);
        addInvDetail(rows, page, "无法消耗", "0.8T OSFP112 FR2.2,Siph", 32L, "项目EOL", 3017);
        addInvDetail(rows, page, "无法消耗", "其他", 97L, "验证取消，不再有需求", 3018);
        addInvDetail(rows, page, "缓慢消耗", "1.6T OSFP224 2xFR4 Gen2,Siph", 682L, "验证/EVB物料", 3021);
        addInvDetail(rows, page, "缓慢消耗", "200G OSFP BSM8+ Gen2", 488L, "客户需求减缓", 3022);
        addInvDetail(rows, page, "缓慢消耗", "研发公用项目", 407L, "EVB/辅耗材", 3023);
        addInvDetail(rows, page, "缓慢消耗", "800G OSFP 2xFR4 Sipho LPO", 379L, "项目暂停投产", 3024);
        addInvDetail(rows, page, "缓慢消耗", "I-TS预研", 330L, "EVB/辅材", 3025);
        addInvDetail(rows, page, "缓慢消耗", "800G OSFP 2xFR4 Gen2.1,Sipho", 115L, "验证物料", 3026);
        addInvDetail(rows, page, "缓慢消耗", "其他", 1330L, "多为验证物料，需求减缓影响", 3027);
        addInvDetail(rows, page, "缓慢消耗", "相干", 4860L, "1.项目需求少按MOQ备料；2.备料全年，需求减少", 3028);
    }

    private static void fgSlide(List<SeedRow> rows) {
        final String page = "研发价值-成品&半成品";
        addFgSummary(rows, page, "总库存金额", null, 8871L, 4000);
        addFgSummary(rows, page, "库龄<1年占比", "96%", null, 4001);
        addFgSummary(rows, page, "无法消耗", "4%", 337L, 4002);
        addFgSummary(rows, page, "缓慢消耗", "14%", 1283L, 4003);
        addFgSummary(rows, page, "正常消耗", "82%", 7251L, 4004);
        addFgDetail(rows, page, "无法消耗", "400G QSFP-DD SR4.2 Gen3", "40", "102", "142", "PCBA虚焊问题；决议：商务在谈SMT赔偿", 4011);
        addFgDetail(rows, page, "无法消耗", "8x200G OSFP224 DR8 TRO", "82", "-", "82", "晶振问题异常；决议：待确认重工", 4012);
        addFgDetail(rows, page, "无法消耗", "800G OSFP DR8 Gen2.1 w/ST,Sipho", "60", "16", "76", "验证配置取消送样", 4013);
        addFgDetail(rows, page, "无法消耗", "400G QSFP112 DR4 Sipho LPO", "10", "11", "20", "客户验证配置取消", 4014);
        addFgDetail(rows, page, "无法消耗", "其他", "0", "17", "17", "前期验证入库，现无出货需求", 4015);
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
        addWipSummary(rows, page, "iCord WIP总金额", 12700L, 5000);
        addWipSummary(rows, page, "DO WIP总金额", 78200L, 5001);
        addWipBar(rows, page, "iCord WIP", "相干", 6602L, 5011);
        addWipBar(rows, page, "iCord WIP", "8x200G OSFP224 2xDR4 Gen2, Sipho", 1281L, 5012);
        addWipBar(rows, page, "iCord WIP", "0.8T OSFP112 FR2.2 BiDi, Sipho", 1062L, 5013);
        addWipBar(rows, page, "iCord WIP", "1.6T OSFP224 2xGR4", 865L, 5014);
        addWipBar(rows, page, "iCord WIP", "0.8T OSFP112 DR4 Siph", 533L, 5015);
        addWipBar(rows, page, "iCord WIP", "8x200G OSFP224 DR8 TRO", 343L, 5016);
        addWipBar(rows, page, "iCord WIP", "8x200G OSFP224 ZFR8-1&-2", 224L, 5017);
        addWipBar(rows, page, "iCord WIP", "其他", 1811L, 5018);
        addWipBar(rows, page, "DO WIP", "8x200G OSFP224 2xDR4 Gen2, Sipho", 28884L, 5021);
        addWipBar(rows, page, "DO WIP", "8x200G OSFP224 ZFR8-1&-2", 15349L, 5022);
        addWipBar(rows, page, "DO WIP", "8x200G OSFP224 DR8 TRO", 14216L, 5023);
        addWipBar(rows, page, "DO WIP", "1.6T OSFP224 2xFR4 Gen2, Siph", 13849L, 5024);
        addWipBar(rows, page, "DO WIP", "1.6T OSFP224 VM8, EML", 2687L, 5025);
        addWipBar(rows, page, "DO WIP", "400G QSFP112 DR4 Sipho LPO Gen1.1", 1433L, 5026);
        addWipBar(rows, page, "DO WIP", "800G QSFP-DD800 2xFR4, EML", 815L, 5027);
        addWipBar(rows, page, "DO WIP", "其他", 997L, 5028);
    }

    private static void addBudgetPg(
            List<SeedRow> rows, String page, String productGroup, String ratePct, long amountWan, int sortNo) {
        rows.add(new SeedRow(page, "预算使用率", ratePct, null, productGroup, null, sortNo, amountWan));
    }

    private static void addDistTotal(
            List<SeedRow> rows, String page, String pg, int top4Pct, long totalWan, int sortNo) {
        rows.add(new SeedRow(page, "项目分布", top4Pct + "%", null, "合计", pg, sortNo, totalWan));
    }

    private static void addDistItem(
            List<SeedRow> rows, String page, String pg, String project, long wan, long groupTotal, int sortNo) {
        int pct = groupTotal <= 0 ? 0 : Math.round(wan * 100f / groupTotal);
        rows.add(new SeedRow(page, "项目分布", pct + "%", null, project, pg, sortNo, wan));
    }

    private static void addOpoDist(
            List<SeedRow> rows, String page, String strategy, String pct, String category, long amount, int sortNo) {
        rows.add(new SeedRow(page, "主要分布", pct, null, strategy, category, sortNo, amount));
    }

    private static void addOpoTop(List<SeedRow> rows, String page, String project, long amount, int sortNo) {
        rows.add(new SeedRow(page, "OPOTOP10", null, null, project, null, sortNo, amount));
    }

    private static void addRawSummary(
            List<SeedRow> rows, String page, String projectName, String valueText, Long valueAmt, int sortNo) {
        rows.add(new SeedRow(page, "汇总", valueText, null, projectName, null, sortNo, valueAmt));
    }

    private static void addFgSummary(
            List<SeedRow> rows, String page, String projectName, String valueText, Long valueAmt, int sortNo) {
        rows.add(new SeedRow(page, "汇总", valueText, null, projectName, null, sortNo, valueAmt));
    }

    private static void addWipSummary(List<SeedRow> rows, String page, String label, long wan, int sortNo) {
        rows.add(new SeedRow(page, "汇总", null, null, label, null, sortNo, wan));
    }

    private static void addInvDetail(
            List<SeedRow> rows, String page, String block, String project, long valueAmt, String reason, int sortNo) {
        rows.add(new SeedRow(page, block, null, reason, project, null, sortNo, valueAmt));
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
        String valueText = "半成品:" + semi + ";成品:" + fin + ";合计:" + total;
        long totalAmt = 0L;
        try {
            totalAmt = Math.round(Double.parseDouble(total.replace(",", "").trim()));
        } catch (NumberFormatException ignored) {
            // keep 0
        }
        rows.add(new SeedRow(page, block, valueText, reason, project, null, sortNo, totalAmt));
    }

    private static void addWipBar(List<SeedRow> rows, String page, String block, String project, long valueAmt, int sortNo) {
        rows.add(new SeedRow(page, block, null, null, project, null, sortNo, valueAmt));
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
