package com.pva.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PvaWorkbookCdRollupTest {

  @Test
  void monthsAndFeesSplitCdPortionOnly() {
    List<Map<String, Object>> consume = new ArrayList<>();
    // 同项目：4 月 CD 生产类、10 月普通生产类
    consume.add(row("0.8T OSFP112 DR4 Siph", "202610", 4, "CD", "生产类", "生产类",
            new BigDecimal("100")));
    consume.add(row("0.8T OSFP112 DR4 Siph", "202610", 10, "", "生产类", "生产类",
            new BigDecimal("500")));
    // 另一项目整段 CD
    consume.add(row("400G QSFP-DD SR8 C1-TH", "202610", 10, "CD", "生产类", "入库",
            new BigDecimal("30")));

    Map<String, Map<Integer, BigDecimal>> nonCdMonths =
            PvaWorkbookLogic.rdConsumeMonthsForTest(consume, false);
    Map<String, Map<Integer, BigDecimal>> cdMonths =
            PvaWorkbookLogic.rdConsumeMonthsForTest(consume, true);
    Map<String, Map<String, BigDecimal>> nonCdFees =
            PvaWorkbookLogic.rdConsumeFeesForTest(consume, false);
    Map<String, Map<String, BigDecimal>> cdFees =
            PvaWorkbookLogic.rdConsumeFeesForTest(consume, true);

    assertNull(nonCdMonths.get("0.8T OSFP112 DR4 Siph").get(4));
    assertEquals(500, nonCdMonths.get("0.8T OSFP112 DR4 Siph").get(10).intValue());
    assertEquals(100, cdMonths.get("0.8T OSFP112 DR4 Siph").get(4).intValue());
    assertNull(cdMonths.get("0.8T OSFP112 DR4 Siph").get(10));

    assertEquals(500, nonCdFees.get("0.8T OSFP112 DR4 Siph")
            .get("生产交付类（EO/CR/CO/RO）").intValue());
    assertEquals(100, cdFees.get("0.8T OSFP112 DR4 Siph")
            .get("生产交付类（EO/CR/CO/RO）").intValue());
    assertEquals(100, cdFees.get("0.8T OSFP112 DR4 Siph").get("生产类-发料").intValue());

    assertNull(nonCdMonths.get("400G QSFP-DD SR8 C1-TH"));
    assertEquals(30, cdMonths.get("400G QSFP-DD SR8 C1-TH").get(10).intValue());
    assertEquals(30, cdFees.get("400G QSFP-DD SR8 C1-TH").get("生产类-待入库").intValue());
  }

  @Test
  void productionIssueAndInboundMatchSqlByProject() {
    List<Map<String, Object>> consume = new ArrayList<>();
    String p = "8x200G OSFP224 2xDR4 Gen2,Sipho";
    consume.add(row(p, "202610", 6, "", "生产类", "生产类", new BigDecimal("200")));
    consume.add(row(p, "202610", 7, "", "生产类", "入库", new BigDecimal("50")));
    consume.add(row(p, "202610", 8, "", "生产类", "生产类", new BigDecimal("10")));
    // SpecialAdj=Y 一律不取（发料/待入库/月份/生产交付类）
    consume.add(row(p, "202610", 9, "Y", "生产类", "生产类", new BigDecimal("1000")));
    consume.add(row(p, "202610", 9, "Y", "生产类", "入库", new BigDecimal("800")));
    consume.add(row("其他项目", "202610", 6, "", "生产类", "生产类", new BigDecimal("999")));

    Map<String, Map<String, BigDecimal>> fees =
            PvaWorkbookLogic.rdConsumeFeesForTest(consume, false);
    Map<String, Map<Integer, BigDecimal>> months =
            PvaWorkbookLogic.rdConsumeMonthsForTest(consume, false);
    Map<String, BigDecimal> f = fees.get(p);

    // FeeType3=生产类 → 生产交付类；detail=生产类 → 发料；detail=入库 → 待入库；Y 不计
    assertEquals(260, f.get("生产交付类（EO/CR/CO/RO）").intValue());
    assertEquals(210, f.get("生产类-发料").intValue());
    assertEquals(50, f.get("生产类-待入库").intValue());
    assertNull(months.get(p).get(9));
    assertEquals(999, fees.get("其他项目").get("生产类-发料").intValue());
  }

  private static Map<String, Object> row(String project, String ver, int month, String special,
                                         String feeType3, String feeTypeDetail, BigDecimal amt) {
    Map<String, Object> m = new java.util.HashMap<>();
    m.put("MaintProjectName", project);
    m.put("VersionNo", ver);
    m.put("PeriodMonth", month);
    m.put("SpecialAdj", special.isEmpty() ? "(空白)" : special);
    m.put("FeeType3", feeType3);
    m.put("FeeTypeDetail", feeTypeDetail);
    m.put("FeeTypeInboundSplit", "(空白)");
    m.put("ReportCnyAmt", amt);
    m.put("WoYear2025", "(blank)");
    return m;
  }
}
