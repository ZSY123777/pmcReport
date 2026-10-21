package com.pva.proddemand;

import com.pva.PvaUploadAccess;
import com.pva.service.PvaViewAllService;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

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
            return "PC · " + restrictPc + " · 计划输入 / 良率";
        }
        return viewer == null ? "" : viewer.trim();
    }

    /** 计划输入（投产明细）行上 PC 列关联的项目名（trim 后原样，大小写按 equalsIgnoreCase 匹配）。 */
    public static Set<String> detailProjectNamesForPc(JdbcTemplate jdbc, String uploadUser, String versionNo,
                                                     String restrictPc) {
        Set<String> out = new HashSet<>();
        if (jdbc == null || uploadUser == null || versionNo == null || restrictPc == null
                || restrictPc.trim().isEmpty()) {
            return out;
        }
        List<String> names = jdbc.queryForList(
                "SELECT DISTINCT LTRIM(RTRIM(ProjectName)) FROM dbo.PP_ProdDetail "
                        + "WHERE UploadUser=? AND VersionNo=? "
                        + "AND LOWER(LTRIM(RTRIM(ISNULL(PC, N'')))) = ? "
                        + "AND LTRIM(RTRIM(ISNULL(ProjectName, N''))) <> N''",
                String.class, uploadUser, versionNo.trim(), restrictPc.trim().toLowerCase(Locale.ROOT));
        for (String n : names) {
            if (n != null && !n.trim().isEmpty()) {
                out.add(n.trim());
            }
        }
        return out;
    }

    public static boolean projectNameLinked(String projectName, Set<String> detailProjects) {
        if (detailProjects == null || detailProjects.isEmpty()) {
            return false;
        }
        String pn = projectName == null ? "" : projectName.trim();
        if (pn.isEmpty()) {
            return false;
        }
        for (String d : detailProjects) {
            if (pn.equalsIgnoreCase(d) || normalizeName(pn).equals(normalizeName(d))) {
                return true;
            }
        }
        return false;
    }

    /** 良率行：PC 匹配，或 PC 为空且项目属于本人计划输入中的项目。 */
    public static boolean yieldRowVisible(String restrictPc, Object rowPc, Object projectName,
                                          Set<String> detailProjects) {
        if (restrictPc == null) {
            return true;
        }
        if (restrictPc.isEmpty()) {
            return false;
        }
        if (pcMatches(restrictPc, rowPc)) {
            return true;
        }
        String pc = rowPc == null ? "" : String.valueOf(rowPc).trim();
        if (!pc.isEmpty()) {
            return false;
        }
        return projectNameLinked(projectName == null ? "" : String.valueOf(projectName), detailProjects);
    }

    public static void appendYieldPcScope(StringBuilder sql, List<Object> args, String uploadUser, String versionNo,
                                            String restrictPc) {
        if (restrictPc == null) {
            return;
        }
        if (restrictPc.isEmpty()) {
            sql.append(" AND 1=0");
            return;
        }
        String pcNorm = restrictPc.trim().toLowerCase(Locale.ROOT);
        sql.append(" AND (LOWER(LTRIM(RTRIM(ISNULL(PC, N'')))) = ? OR (LTRIM(RTRIM(ISNULL(PC, N''))) = N'' "
                + "AND LTRIM(RTRIM(ISNULL(ProjectName, N''))) IN ("
                + "SELECT DISTINCT LTRIM(RTRIM(ProjectName)) FROM dbo.PP_ProdDetail "
                + "WHERE UploadUser=? AND VersionNo=? AND LOWER(LTRIM(RTRIM(ISNULL(PC, N'')))) = ? "
                + "AND LTRIM(RTRIM(ISNULL(ProjectName, N''))) <> N'')))");
        args.add(pcNorm);
        args.add(uploadUser);
        args.add(versionNo);
        args.add(pcNorm);
    }

    public static boolean canPcEditRow(String kind, String restrictPc, String rowPc, String projectName,
                                       Set<String> detailProjects) {
        if (restrictPc == null || restrictPc.isEmpty()) {
            return false;
        }
        if ("detail".equals(kind)) {
            return pcMatches(restrictPc, rowPc);
        }
        if ("yield".equals(kind)) {
            return yieldRowVisible(restrictPc, rowPc, projectName, detailProjects);
        }
        return false;
    }
}
