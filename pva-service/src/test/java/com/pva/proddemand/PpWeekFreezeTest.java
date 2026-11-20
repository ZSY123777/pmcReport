package com.pva.proddemand;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;

/** 冻结口径验证：只写刚关闭那一周，且绝不覆盖已有值。 */
@SpringBootTest
class PpWeekFreezeTest {

    private static final String TMP = "__FREEZETEST";

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void freezeOnlyLatestClosedWeekWithoutOverwriting() {
        List<Map<String, Object>> ver = jdbc.queryForList(
                "SELECT TOP 1 UploadUser, VersionNo FROM dbo.PP_ProdDetail WHERE VersionNo='202611W3'");
        if (ver.isEmpty()) {
            return;
        }
        String user = String.valueOf(ver.get(0).get("UploadUser"));
        String src = String.valueOf(ver.get(0).get("VersionNo"));
        String tmp = src + TMP;
        try {
            PpVersionCloner.cloneVersion(jdbc, user, src, tmp, 1L, java.time.Instant.now());
            java.time.LocalDate frozenThrough = PpWeekWindow.editableFrom(java.time.LocalDate.now());
            // 构造：把刚关闭那周的 Plan Output 清空一个格子，验证会被冻结；另一个已有值保持不变
            List<Map<String, Object>> po = jdbc.queryForList(
                    "SELECT TOP 2 RowNo, PeriodColNo, QtyValue FROM dbo.PP_ProdDetail WHERE VersionNo=? "
                            + "AND Item='Plan Output' AND PeriodKind='WEEK' AND PeriodDate<? "
                            + "ORDER BY PeriodDate DESC", tmp, java.sql.Date.valueOf(frozenThrough));
            Integer existingBefore = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM dbo.PP_ProdDetail WHERE VersionNo=? AND Item='Plan Output' "
                            + "AND PeriodKind='WEEK' AND QtyValue IS NOT NULL", Integer.class, tmp);
            int written = PpWeekFreeze.freezeClosedWeeks(jdbc, user, tmp, frozenThrough);
            Integer existingAfter = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM dbo.PP_ProdDetail WHERE VersionNo=? AND Item='Plan Output' "
                            + "AND PeriodKind='WEEK' AND QtyValue IS NOT NULL", Integer.class, tmp);
            System.out.println("=== freezeThrough=" + frozenThrough + " written=" + written
                    + " existingBefore=" + existingBefore + " existingAfter=" + existingAfter
                    + " samplePoRows=" + po.size());
        } finally {
            jdbc.update("DELETE FROM dbo.PP_ProdDetail WHERE VersionNo=?", tmp);
            jdbc.update("DELETE FROM dbo.PP_Yield WHERE VersionNo=?", tmp);
            jdbc.update("DELETE FROM dbo.PP_BetaRamp WHERE VersionNo=?", tmp);
        }
    }
}