package com.pva.proddemand;

import org.springframework.jdbc.core.JdbcTemplate;

/** 投产需求计划：解析「当前版 vs 上一版」对比版本号（如 202609W4 → 202609W3）。 */
public final class PpVersionCompare {

    private PpVersionCompare() {
    }

    public static String resolve(JdbcTemplate jdbc, String user, String currentVersion, String explicitCompare) {
        if (currentVersion == null || currentVersion.isEmpty()) {
            return null;
        }
        if (explicitCompare != null && !explicitCompare.trim().isEmpty()) {
            String p = explicitCompare.trim();
            if (!p.equals(currentVersion)) {
                return p;
            }
        }
        // 固定规则：202609W4 只对比 202609W3（同月 W-1，W1 对比上月 W4），不混用同版本重复上传批次
        String prevWeek = PpUploadVersion.previous(currentVersion);
        if (prevWeek != null && versionExists(jdbc, user, prevWeek)) {
            return prevWeek;
        }
        return null;
    }

    /** 按周次规则推算的上一版（不要求库内已有数据）。 */
    public static String expectedPrevious(String currentVersion) {
        return PpUploadVersion.previous(currentVersion);
    }

    private static boolean versionExists(JdbcTemplate jdbc, String user, String versionNo) {
        if (versionNo == null || versionNo.isEmpty()) {
            return false;
        }
        try {
            Integer n = jdbc.queryForObject(
                    "SELECT COUNT(1) FROM dbo.PP_ProdDetail WHERE VersionNo=?",
                    Integer.class, versionNo);
            return n != null && n > 0;
        } catch (Exception e) {
            return false;
        }
    }
}
