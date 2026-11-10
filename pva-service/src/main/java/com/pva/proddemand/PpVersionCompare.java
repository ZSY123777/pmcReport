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
                if (versionExists(jdbc, user, p)) {
                    return p;
                }
                if (versionExists(jdbc, null, p)) {
                    return p;
                }
                // 前端曾选的对比版已删库：退回默认上一版，避免导出/差异卡死或空转
            }
        }
        // 固定规则：202609W4 只对比 202609W3（同月 W-1，W1 对比上月 W4），不混用同版本重复上传批次
        String prevWeek = PpUploadVersion.previous(currentVersion);
        if (prevWeek != null && versionExists(jdbc, user, prevWeek)) {
            return prevWeek;
        }
        if (prevWeek != null && versionExists(jdbc, null, prevWeek)) {
            return prevWeek;
        }
        String scoped = latestExistingBefore(jdbc, user, currentVersion);
        if (scoped != null) {
            return scoped;
        }
        return latestExistingBefore(jdbc, null, currentVersion);
    }

    /** 库内无「推算上一周」时：取当前版之前、已上传数据中周次最新的一版（如 202610W3 对 202609W4）。 */
    private static String latestExistingBefore(JdbcTemplate jdbc, String uploadUser, String currentVersion) {
        if (currentVersion == null || currentVersion.isEmpty()) {
            return null;
        }
        long curKey = PpUploadVersion.sortKey(currentVersion);
        java.util.List<String> versions;
        try {
            if (uploadUser != null && !uploadUser.trim().isEmpty()) {
                versions = jdbc.queryForList(
                        "SELECT DISTINCT VersionNo FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo<>?",
                        String.class, uploadUser.trim(), currentVersion);
            } else {
                versions = jdbc.queryForList(
                        "SELECT DISTINCT VersionNo FROM dbo.PP_ProdDetail WHERE VersionNo<>?",
                        String.class, currentVersion);
            }
        } catch (Exception e) {
            return null;
        }
        String best = null;
        long bestKey = Long.MIN_VALUE;
        for (String v : versions) {
            if (v == null || v.trim().isEmpty()) {
                continue;
            }
            long k = PpUploadVersion.sortKey(v.trim());
            if (k < curKey && k > bestKey) {
                bestKey = k;
                best = v.trim();
            }
        }
        return best;
    }

    /** 按周次规则推算的上一版（不要求库内已有数据）。 */
    public static String expectedPrevious(String currentVersion) {
        return PpUploadVersion.previous(currentVersion);
    }

    private static boolean versionExists(JdbcTemplate jdbc, String uploadUser, String versionNo) {
        if (versionNo == null || versionNo.isEmpty()) {
            return false;
        }
        try {
            Integer n;
            if (uploadUser != null && !uploadUser.trim().isEmpty()) {
                n = jdbc.queryForObject(
                        "SELECT COUNT(1) FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=?",
                        Integer.class, uploadUser.trim(), versionNo);
            } else {
                n = jdbc.queryForObject(
                        "SELECT COUNT(1) FROM dbo.PP_ProdDetail WHERE VersionNo=?",
                        Integer.class, versionNo);
            }
            return n != null && n > 0;
        } catch (Exception e) {
            return false;
        }
    }
}
