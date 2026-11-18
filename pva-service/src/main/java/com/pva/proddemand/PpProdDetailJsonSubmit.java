package com.pva.proddemand;

import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Excel 宏 JSON 提交：只改本人 PC 的投产明细 WEEK 数量格。 */
public class PpProdDetailJsonSubmit {

    private final JdbcTemplate jdbc;

    public PpProdDetailJsonSubmit(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> submit(String submitter, String restrictPc, String versionNo,
                                      List<Map<String, Object>> changes) {
        if (submitter == null || submitter.trim().isEmpty()) {
            throw new IllegalArgumentException("未登录，无法提交");
        }
        if (restrictPc == null || restrictPc.isEmpty()) {
            throw new IllegalArgumentException("当前账号无法 PC 提交");
        }
        if (versionNo == null || versionNo.trim().isEmpty()) {
            throw new IllegalArgumentException("缺少版本号");
        }
        if (changes == null || changes.isEmpty()) {
            throw new IllegalArgumentException("没有可提交的修改");
        }
        String submitBy = submitter.trim();
        String ver = versionNo.trim();
        String uploadUser = PpPlanScope.uploadUserForVersion(jdbc, ver);
        if (uploadUser == null || uploadUser.isEmpty()) {
            throw new IllegalArgumentException("库内尚无版本 " + ver);
        }

        Map<Integer, PpProdDetailSubmitImporter.DbRowScope> allowed =
                loadAllowedRows(uploadUser, ver, restrictPc);
        Map<String, BigDecimal> dbQty = loadDbQuantities(uploadUser, ver);
        Map<Integer, java.time.LocalDate> weekDates = loadWeekDates(uploadUser, ver);
        java.time.LocalDate today = PpWeekWindow.today();
        java.time.LocalDate openFrom = PpWeekWindow.editableFrom(today);

        List<Object[]> pending = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        int matched = 0;
        int updated = 0;
        int unchanged = 0;
        int skippedClosed = 0;

        for (Map<String, Object> ch : changes) {
            int rowNo = intVal(ch.get("rowNo"));
            int periodColNo = intVal(ch.get("periodColNo"));
            if (rowNo <= 0 || periodColNo <= 0) {
                continue;
            }
            PpProdDetailSubmitImporter.DbRowScope scope = allowed.get(rowNo);
            if (scope == null) {
                errors.add("行 RowNo=" + rowNo + " 不在您的 PC 范围");
                continue;
            }
            matched++;
            boolean formula = PpQtyTexts.formulaFlag(ch.get("formula"));
            boolean touchNote = ch.containsKey("note");
            String note = touchNote ? PpDetailNotes.dbValue(str(ch.get("note"))) : null;
            BigDecimal excelQty = formula ? null : PpQtyTexts.parseQty(ch.get("value"));
            if (excelQty != null && excelQty.signum() < 0) {
                java.time.LocalDate wd = weekDates.get(periodColNo);
                String week = wd != null ? PpPeriodHeader.formatWeekLabel(wd) : ("周列" + periodColNo);
                errors.add("第 " + rowNo + " 行 · " + week + " · " + scope.item + "：数量不能为负（"
                        + excelQty.stripTrailingZeros().toPlainString() + "），请改后再提交");
                continue;
            }
            if (formula && !touchNote) {
                unchanged++;
                continue;
            }
            String key = qtyKey(rowNo, periodColNo);
            BigDecimal dbVal = dbQty.get(key);
            if (sameQty(excelQty, dbVal) && !touchNote) {
                unchanged++;
                continue;
            }
            java.time.LocalDate week = weekDates.get(periodColNo);
            if (!PpWeekWindow.openForEdit(week, today)) {
                skippedClosed++;
                continue;
            }
            pending.add(new Object[]{excelQty, note, touchNote, uploadUser, ver, rowNo, periodColNo, scope.item});
            updated++;
        }

        if (!errors.isEmpty()) {
            throw new IllegalArgumentException(String.join("；", errors.subList(0, Math.min(6, errors.size()))));
        }
        if (pending.isEmpty()) {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("versionNo", ver);
            out.put("matched", matched);
            out.put("updated", 0);
            out.put("unchanged", unchanged);
            out.put("cellsPatched", 0);
            out.put("submitter", submitBy);
            out.put("skippedClosed", skippedClosed);
            out.put("message", skippedClosed > 0
                    ? "无相对数据库的改动（已跳过 " + skippedClosed + " 个已关闭周，只能改 " + openFrom + " 及之后）"
                    : "无相对数据库的改动");
            return out;
        }

        Timestamp touch = Timestamp.from(Instant.now());
        long batchId = lastImportBatchId(uploadUser, ver);
        PpDetailNotes.ensureColumn(jdbc);
        for (Object[] u : pending) {
            BigDecimal qty = (BigDecimal) u[0];
            String note = (String) u[1];
            boolean touchNote = Boolean.TRUE.equals(u[2]);
            int n;
            if (touchNote) {
                n = jdbc.update(
                        "UPDATE dbo.PP_ProdDetail SET QtyValue=?, NoteText=?, UploadTime=?, SubmitBy=?, SubmitTime=? "
                                + "WHERE UploadUser=? AND VersionNo=? AND RowNo=? AND PeriodColNo=? AND Item=? "
                                + "AND PeriodKind='WEEK'",
                        qty, note, touch, submitBy, touch, u[3], u[4], u[5], u[6], u[7]);
            } else {
                n = jdbc.update(
                        "UPDATE dbo.PP_ProdDetail SET QtyValue=?, UploadTime=?, SubmitBy=?, SubmitTime=? "
                                + "WHERE UploadUser=? AND VersionNo=? AND RowNo=? AND PeriodColNo=? AND Item=? "
                                + "AND PeriodKind='WEEK'",
                        qty, touch, submitBy, touch, u[3], u[4], u[5], u[6], u[7]);
            }
            if (n == 0 && (qty != null || note != null)) {
                insertWeekQty(uploadUser, ver, touch, batchId, submitBy, rowMeta(uploadUser, ver, (Integer) u[5]),
                        (Integer) u[5], (Integer) u[6], (String) u[7], qty, note);
            }
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("versionNo", ver);
        out.put("uploadUser", uploadUser);
        out.put("matched", matched);
        out.put("updated", updated);
        out.put("unchanged", unchanged);
        out.put("cellsPatched", pending.size());
        out.put("skippedClosed", skippedClosed);
        out.put("submitter", submitBy);
        if (skippedClosed > 0) {
            out.put("message", "已提交可改周次；跳过 " + skippedClosed + " 个已关闭周（" + openFrom + " 之前）");
        }
        return out;
    }

    private static boolean sameQty(BigDecimal a, BigDecimal b) {
        if (a == null && b == null) {
            return true;
        }
        if (a == null || b == null) {
            return false;
        }
        return a.compareTo(b) == 0;
    }

    private static String qtyKey(int rowNo, int periodColNo) {
        return rowNo + ":" + periodColNo;
    }

    private static BigDecimal parseQty(Object raw) {
        return PpQtyTexts.parseQty(raw);
    }

    private Map<Integer, java.time.LocalDate> loadWeekDates(String uploadUser, String versionNo) {
        Map<Integer, java.time.LocalDate> out = new HashMap<>();
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT DISTINCT PeriodColNo, PeriodDate FROM dbo.PP_ProdDetail "
                        + "WHERE UploadUser=? AND VersionNo=? AND PeriodKind='WEEK'",
                uploadUser, versionNo);
        for (Map<String, Object> r : rows) {
            Object pd = r.get("PeriodDate");
            java.time.LocalDate d = null;
            if (pd instanceof java.sql.Date) {
                d = ((java.sql.Date) pd).toLocalDate();
            } else if (pd instanceof java.sql.Timestamp) {
                d = ((java.sql.Timestamp) pd).toLocalDateTime().toLocalDate();
            }
            if (d != null) {
                out.put(intVal(r.get("PeriodColNo")), d);
            }
        }
        return out;
    }

    private Map<String, BigDecimal> loadDbQuantities(String uploadUser, String versionNo) {
        Map<String, BigDecimal> out = new HashMap<>();
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT RowNo, PeriodColNo, QtyValue FROM dbo.PP_ProdDetail "
                        + "WHERE UploadUser=? AND VersionNo=? AND PeriodKind='WEEK'",
                uploadUser, versionNo);
        for (Map<String, Object> r : rows) {
            int rowNo = intVal(r.get("RowNo"));
            int col = intVal(r.get("PeriodColNo"));
            out.put(qtyKey(rowNo, col), dec(r.get("QtyValue")));
        }
        return out;
    }

    private Map<Integer, PpProdDetailSubmitImporter.DbRowScope> loadAllowedRows(String uploadUser,
                                                                                  String versionNo,
                                                                                  String restrictPc) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT DISTINCT RowNo, PC, Item FROM dbo.PP_ProdDetail "
                        + "WHERE UploadUser=? AND VersionNo=?",
                uploadUser, versionNo);
        Map<Integer, PpProdDetailSubmitImporter.DbRowScope> out = new LinkedHashMap<>();
        for (Map<String, Object> r : rows) {
            if (!PpPlanScope.pcMatches(restrictPc, r.get("PC"))) {
                continue;
            }
            int rowNo = intVal(r.get("RowNo"));
            out.put(rowNo, new PpProdDetailSubmitImporter.DbRowScope(str(r.get("PC")), str(r.get("Item"))));
        }
        return out;
    }

    private Map<String, Object> rowMeta(String uploadUser, String versionNo, int rowNo) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT TOP 1 * FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=? AND RowNo=?",
                uploadUser, versionNo, rowNo);
        return rows.isEmpty() ? Map.of() : rows.get(0);
    }

    private void insertWeekQty(String uploadUser, String versionNo, Timestamp touch, long batchId, String submitBy,
                               Map<String, Object> meta, int rowNo, int periodColNo, String item,
                               BigDecimal qty, String note) {
        if (meta == null || meta.isEmpty()) {
            return;
        }
        List<Map<String, Object>> phRows = jdbc.queryForList(
                "SELECT TOP 1 PeriodKind, PeriodLabel, PeriodDate FROM dbo.PP_ProdDetail "
                        + "WHERE UploadUser=? AND VersionNo=? AND PeriodColNo=?",
                uploadUser, versionNo, periodColNo);
        if (phRows.isEmpty()) {
            return;
        }
        Map<String, Object> ph = phRows.get(0);
        jdbc.update(
                "INSERT INTO dbo.PP_ProdDetail (VersionNo, UploadUser, UploadTime, ImportBatchId, RowNo, "
                        + "JoinColA, JoinColB, JoinColC, JoinColD, PC, ProductFamily, PM, ProjectName, ProjectCode, "
                        + "BatchQty, LineType, ProcessStage, ProcessSub, PriorityLevel, Item, PeriodColNo, PeriodKind, "
                        + "PeriodLabel, PeriodDate, QtyValue, NoteText, SubmitBy, SubmitTime) "
                        + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                versionNo, uploadUser, touch, batchId, rowNo,
                meta.get("JoinColA"), meta.get("JoinColB"), meta.get("JoinColC"), meta.get("JoinColD"),
                meta.get("PC"), meta.get("ProductFamily"), meta.get("PM"), meta.get("ProjectName"),
                meta.get("ProjectCode"), meta.get("BatchQty"), meta.get("LineType"), meta.get("ProcessStage"),
                meta.get("ProcessSub"), meta.get("PriorityLevel"), item, periodColNo, ph.get("PeriodKind"),
                ph.get("PeriodLabel"), ph.get("PeriodDate"), qty, note, submitBy, touch);
    }

    private long lastImportBatchId(String uploadUser, String versionNo) {
        Long id = jdbc.queryForObject(
                "SELECT TOP 1 ImportBatchId FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=? "
                        + "ORDER BY UploadTime DESC",
                Long.class, uploadUser, versionNo);
        return id == null ? 0L : id.longValue();
    }

    private static int intVal(Object o) {
        if (o instanceof Number) {
            return ((Number) o).intValue();
        }
        if (o == null) {
            return 0;
        }
        try {
            return Integer.parseInt(String.valueOf(o).trim());
        } catch (Exception e) {
            return 0;
        }
    }

    private static BigDecimal dec(Object o) {
        if (o == null) {
            return null;
        }
        if (o instanceof BigDecimal) {
            return (BigDecimal) o;
        }
        try {
            return new BigDecimal(String.valueOf(o).trim());
        } catch (Exception e) {
            return null;
        }
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }
}
