package com.pva.proddemand;

import com.pva.PvaUploadAccess;
import com.pva.service.PvaViewAllService;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 投产需求计划：全量上传 vs PC；浏览时 Beta/良率全版本，仅投产明细按 PC。 */
public final class PpPlanScope {

    public static final String META_SHEET = "_PVA";
    public static final String PP_SUBMIT_MACRO_VERSION = "pp-submit-v1";
    public static final String HIDDEN_ROW_NO = "_PpRowNo";
    public static final String HIDDEN_VERSION = "_PpVersion";
    public static final String HIDDEN_STAMP = "_PpExportStamp";

    private PpPlanScope() {
    }

    /** null=看全部；非空=仅匹配 PC 列。 */
    public static String restrictPc(PvaViewAllService viewAll, String viewer) {
        return viewAll.restrictMc(viewer);
    }

    public static boolean canFullUpload(String viewer) {
        return PvaUploadAccess.canUpload(viewer);
    }

    public static boolean canFullExport(PvaViewAllService viewAll, String viewer) {
        return canFullUpload(viewer) || viewAll.isViewAll(viewer);
    }

    public static boolean canPcSubmit(PvaViewAllService viewAll, String viewer) {
        String pc = restrictPc(viewAll, viewer);
        return pc != null && !pc.isEmpty();
    }

    public static boolean pcMatches(String restrictPc, Object pcValue) {
        if (restrictPc == null) {
            return true;
        }
        if (restrictPc.isEmpty()) {
            return false;
        }
        String pc = pcValue == null ? "" : String.valueOf(pcValue).trim();
        if (pc.isEmpty()) {
            return false;
        }
        return restrictPc.equalsIgnoreCase(pc)
                || normalizeName(restrictPc).equals(normalizeName(pc));
    }

    public static String normalizeName(String s) {
        if (s == null) {
            return "";
        }
        return s.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
    }

    /** 该版本最近一次全量上传的 UploadUser（PC 只读/提交仍写回此账号下）。 */
    public static String uploadUserForVersion(JdbcTemplate jdbc, String versionNo) {
        if (versionNo == null || versionNo.trim().isEmpty()) {
            return null;
        }
        String v = versionNo.trim();
        List<String> users = jdbc.queryForList(
                "SELECT TOP 1 UploadUser FROM ("
                        + " SELECT UploadUser FROM dbo.PP_ProdDetail WHERE VersionNo=? "
                        + " UNION SELECT UploadUser FROM dbo.PP_BetaRamp WHERE VersionNo=? "
                        + " UNION SELECT UploadUser FROM dbo.PP_Yield WHERE VersionNo=? "
                        + ") u",
                String.class, v, v, v);
        return users.isEmpty() ? null : users.get(0);
    }

    public static String resolveUploadUser(JdbcTemplate jdbc, String versionNo) {
        String fromVersion = uploadUserForVersion(jdbc, versionNo);
        if (fromVersion != null && !fromVersion.isEmpty()) {
            return fromVersion;
        }
        List<String> users = jdbc.queryForList(
                "SELECT TOP 1 UploadUser FROM dbo.PP_ProdDetail ORDER BY UploadTime DESC",
                String.class);
        return users.isEmpty() ? null : users.get(0);
    }

    public static String exportStamp(String viewer, String versionNo) {
        return (viewer == null ? "" : viewer.trim()) + "|" + (versionNo == null ? "" : versionNo.trim())
                + "|" + System.currentTimeMillis();
    }

    public static void putScopeMeta(Map<String, Object> out, PvaViewAllService viewAll, String viewer) {
        String restrictPc = restrictPc(viewAll, viewer);
        out.put("canFullUpload", Boolean.valueOf(canFullUpload(viewer)));
        out.put("canFullExport", Boolean.valueOf(canFullExport(viewAll, viewer)));
        out.put("canPcSubmit", Boolean.valueOf(canPcSubmit(viewAll, viewer)));
        out.put("restrictPc", restrictPc == null ? "" : restrictPc);
        out.put("viewAll", Boolean.valueOf(viewAll.isViewAll(viewer)));
        out.put("scopeLabel", scopeLabel(viewAll, viewer, restrictPc));
        out.put("submitterName", viewer == null ? "" : viewer.trim());
    }

    private static String scopeLabel(PvaViewAllService viewAll, String viewer, String restrictPc) {
        if (viewAll.isViewAll(viewer)) {
            return "看全部";
        }
        if (canFullUpload(viewer)) {
            return "全量上传 · " + viewer;
        }
        if (restrictPc != null && !restrictPc.isEmpty()) {
            return "PC · " + restrictPc + "（明细）· Beta/良率全版";
        }
        return viewer == null ? "" : viewer.trim();
    }
}
