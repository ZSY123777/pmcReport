package com.pva.proddemand;

import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 网页直接提交良率 / 投产明细：主键=固定列，只改 WEEK 周期格。 */
public class PpGridSubmit {

    private final JdbcTemplate jdbc;

    public PpGridSubmit(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> submit(String submitter, String restrictPc, String versionNo, String sheetKind,
                                      List<Map<String, Object>> changes) {
        if (restrictPc == null || restrictPc.isEmpty()) {
            throw new IllegalArgumentException("看全部/上传账号请用全量上传，不能网页提交");
        }
        if (versionNo == null || versionNo.trim().isEmpty()) {
            throw new IllegalArgumentException("缺少版本号");
        }
        String kind = sheetKind == null ? "" : sheetKind.trim().toLowerCase(Locale.ROOT);
        if (!PpSheetRowIdentity.KIND_YIELD.equals(kind) && !PpSheetRowIdentity.KIND_DETAIL.equals(kind)) {
            throw new IllegalArgumentException("仅支持提交良率或投产明细");
        }
        if (changes == null || changes.isEmpty()) {
            throw new IllegalArgumentException("没有可提交的修改");
        }
        String ver = versionNo.trim();
        String uploadUser = PpPlanScope.uploadUserForVersion(jdbc, ver);
        if (uploadUser == null || uploadUser.isEmpty()) {
            throw new IllegalArgumentException("库内尚无版本 " + ver);
        }

        Map<String, RowHit> rowIndex = loadRowIndex(uploadUser, ver, kind);
        java.util.Set<String> detailProjects = PpPlanScope.detailProjectNamesForPc(jdbc, uploadUser, ver, restrictPc);
        java.util.Set<String> detailCodes = PpPlanScope.detailProjectCodesForPc(jdbc, uploadUser, ver, restrictPc);
        List<String> errors = new ArrayList<>();
        List<Map<String, Object>> accepted = new ArrayList<>();

        for (Map<String, Object> ch : changes) {
            Map<String, Object> rowKeyRaw = (Map<String, Object>) ch.get("rowKey");
            if (rowKeyRaw == null) {
                continue;
            }
            Map<String, String> rowKey = toStringMap(rowKeyRaw, kind);
            String canon = PpSheetRowIdentity.canonicalKey(rowKey, kind);
            RowHit hit = rowIndex.get(canon);
            if (hit == null) {
                hit = matchRowLoose(rowIndex, rowKey);
            }
            if (hit == null) {
                errors.add("未找到行：" + rowKey.get("ProjectName") + " / " + rowKey.get("Item"));
                continue;
            }
            String proj = hit.meta == null ? "" : String.valueOf(hit.meta.getOrDefault("ProjectName", "")).trim();
            String projCode = hit.meta == null ? "" : String.valueOf(hit.meta.getOrDefault("ProjectCode", "")).trim();
            String joinB = hit.meta == null ? "" : String.valueOf(hit.meta.getOrDefault("JoinColB", "")).trim();
            if (!PpPlanScope.canPcEditRow(kind, restrictPc, hit.pc, proj, projCode, joinB, detailProjects,
                    detailCodes)) {
                errors.add("无权修改行：" + proj + " / PC「" + hit.pc + "」");
                continue;
            }
            int colNo = periodColNo(ch);
            if (colNo <= 0) {
                errors.add("无效周期列");
                continue;
            }
            String table = PpSheetRowIdentity.KIND_YIELD.equals(kind) ? "PP_Yield" : "PP_ProdDetail";
            PeriodCol ph = periodHeader(table, uploadUser, ver, colNo);
            if (ph == null || !"WEEK".equalsIgnoreCase(ph.kind)
                    || !PpWeekWindow.openForEdit(ph.periodDate, PpWeekWindow.today())) {
                errors.add("只能修改 " + PpWeekWindow.editableFrom(PpWeekWindow.today()) + " 及之后的周");
                continue;
            }
            boolean formula = PpQtyTexts.formulaFlag(ch.get("formula"));
            if (!PpSheetRowIdentity.KIND_YIELD.equals(kind) && !formula) {
                BigDecimal probe = parseQtyValue(ch.get("value"));
                if (probe != null && probe.signum() < 0) {
                    errors.add(proj + " / " + hit.item + " 数量不能为负（" + probe + "），请改后再提交");
                    continue;
                }
            }
            Map<String, Object> ok = new LinkedHashMap<>();
            ok.put("hit", hit);
            ok.put("colNo", colNo);
            ok.put("value", ch.get("value"));
            ok.put("formula", formula);
            ok.put("touchNote", ch.containsKey("note"));
            ok.put("note", ch.containsKey("note") ? PpDetailNotes.dbValue(str(ch.get("note"))) : null);
            accepted.add(ok);
        }

        if (accepted.isEmpty()) {
            String msg = errors.isEmpty() ? "没有可提交的修改" : String.join("；", errors.subList(0, Math.min(6, errors.size())));
            throw new IllegalArgumentException(msg);
        }

        Timestamp touch = Timestamp.from(Instant.now());
        int cells = 0;
        int rowsTouched = 0;
        for (Map<String, Object> ok : accepted) {
            RowHit hit = (RowHit) ok.get("hit");
            int colNo = (Integer) ok.get("colNo");
            Object rawVal = ok.get("value");
            if (PpSheetRowIdentity.KIND_YIELD.equals(kind)) {
                BigDecimal y = parseYieldValue(rawVal);
                int n = updateYield(uploadUser, ver, hit.rowNo, hit.item, colNo, y, submitter, touch);
                if (n == 0 && y != null) {
                    insertYieldCell(uploadUser, ver, hit.rowNo, colNo, y, submitter, touch);
                }
            } else {
                boolean formula = Boolean.TRUE.equals(ok.get("formula"));
                boolean touchNote = Boolean.TRUE.equals(ok.get("touchNote"));
                BigDecimal q = formula ? null : parseQtyValue(rawVal);
                String note = (String) ok.get("note");
                PpDetailNotes.ensureColumn(jdbc);
                int n = updateDetail(uploadUser, ver, hit.rowNo, hit.item, colNo, q, note, touchNote,
                        submitter, touch);
                if (n == 0 && (q != null || note != null)) {
                    insertDetailCell(uploadUser, ver, hit, colNo, q, note, submitter, touch);
                }
            }
            cells++;
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("versionNo", ver);
        out.put("sheetKind", kind);
        out.put("submitter", submitter);
        out.put("cellsPatched", cells);
        out.put("rowsTouched", rowsTouched);
        if (!errors.isEmpty()) {
            out.put("skipped", errors.subList(0, Math.min(6, errors.size())));
        }
        return out;
    }

    /** 制程周期、优先级经常只有一行有字，精确主键对不上时按项目和 Item 再认一次。 */
    private static RowHit matchRowLoose(Map<String, RowHit> index, Map<String, String> key) {
        String item = loose(key.get("Item"));
        String project = loose(key.get("ProjectName"));
        String code = loose(key.get("ProjectCode"));
        String line = loose(key.get("LineType"));
        String stage = loose(key.get("ProcessStage"));
        String factory = loose(key.get("BatchQty"));
        String pc = loose(key.get("PC"));
        if (item.isEmpty() || (project.isEmpty() && code.isEmpty())) {
            return null;
        }
        RowHit found = null;
        for (RowHit hit : index.values()) {
            Map<String, Object> meta = hit.meta;
            if (meta == null || !loose(meta.get("Item")).equals(item)) {
                continue;
            }
            if (!project.isEmpty() && !loose(meta.get("ProjectName")).equals(project)) {
                continue;
            }
            if (!code.isEmpty() && !loose(meta.get("ProjectCode")).equals(code)) {
                continue;
            }
            if (!line.isEmpty() && !loose(meta.get("LineType")).equals(line)) {
                continue;
            }
            if (!stage.isEmpty() && !loose(meta.get("ProcessStage")).equals(stage)) {
                continue;
            }
            if (!factory.isEmpty() && !loose(meta.get("BatchQty")).equals(factory)) {
                continue;
            }
            if (!pc.isEmpty() && !samePc(pc, loose(meta.get("PC")))) {
                continue;
            }
            if (found != null) {
                return null;
            }
            found = hit;
        }
        return found;
    }

    private static boolean samePc(String pagePc, String dbPc) {
        if (pagePc.equals(dbPc)) {
            return true;
        }
        return dbPc.length() >= 2 && pagePc.endsWith(dbPc);
    }

    private static String loose(Object v) {
        return v == null ? "" : String.valueOf(v).trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private Map<String, RowHit> loadRowIndex(String uploadUser, String versionNo, String kind) {
        String table = PpSheetRowIdentity.KIND_YIELD.equals(kind) ? "PP_Yield" : "PP_ProdDetail";
        String extra = PpSheetRowIdentity.KIND_DETAIL.equals(kind) ? ", PriorityLevel" : "";
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT DISTINCT RowNo, PC, ProductFamily, PM, ProjectName, ProjectCode, BatchQty, LineType, "
                        + "ProcessStage, ProcessSub, Item" + extra + " FROM dbo." + table
                        + " WHERE UploadUser=? AND VersionNo=?",
                uploadUser, versionNo);
        Map<String, RowHit> out = new HashMap<>();
        for (Map<String, Object> r : rows) {
            String key = PpSheetRowIdentity.keyOfRow(r, kind);
            out.putIfAbsent(key, new RowHit(intVal(r.get("RowNo")), str(r.get("PC")), str(r.get("Item")), r));
        }
        return out;
    }

    private static int periodColNo(Map<String, Object> ch) {
        Object pk = ch.get("periodKey");
        if (pk != null) {
            return PpSheetRowIdentity.periodColNoFromKey(String.valueOf(pk));
        }
        Object cn = ch.get("periodColNo");
        if (cn instanceof Number) {
            return ((Number) cn).intValue();
        }
        return -1;
    }

    private static Map<String, String> toStringMap(Map<String, Object> raw, String kind) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String k : PpSheetRowIdentity.fixedKeys(kind)) {
            Object v = raw.get(k);
            out.put(k, v == null ? "" : String.valueOf(v).trim());
        }
        return out;
    }

    private int updateYield(String uploadUser, String versionNo, int rowNo, String item, int colNo, BigDecimal y,
                            String submitter, Timestamp touch) {
        return jdbc.update(
                "UPDATE dbo.PP_Yield SET YieldValue=?, SubmitBy=?, SubmitTime=?, UploadTime=? "
                        + "WHERE UploadUser=? AND VersionNo=? AND RowNo=? AND Item=? AND PeriodColNo=? "
                        + "AND PeriodKind='WEEK'",
                y, submitter, touch, touch, uploadUser, versionNo, rowNo, item, colNo);
    }

    private int updateDetail(String uploadUser, String versionNo, int rowNo, String item, int colNo, BigDecimal q,
                             String note, boolean touchNote, String submitter, Timestamp touch) {
        if (touchNote) {
            return jdbc.update(
                    "UPDATE dbo.PP_ProdDetail SET QtyValue=?, NoteText=?, SubmitBy=?, SubmitTime=?, UploadTime=? "
                            + "WHERE UploadUser=? AND VersionNo=? AND RowNo=? AND Item=? AND PeriodColNo=? "
                            + "AND PeriodKind='WEEK'",
                    q, note, submitter, touch, touch, uploadUser, versionNo, rowNo, item, colNo);
        }
        return jdbc.update(
                "UPDATE dbo.PP_ProdDetail SET QtyValue=?, SubmitBy=?, SubmitTime=?, UploadTime=? "
                        + "WHERE UploadUser=? AND VersionNo=? AND RowNo=? AND Item=? AND PeriodColNo=? "
                        + "AND PeriodKind='WEEK'",
                q, submitter, touch, touch, uploadUser, versionNo, rowNo, item, colNo);
    }

    private void insertYieldCell(String uploadUser, String versionNo, int rowNo, int colNo, BigDecimal y,
                                 String submitter, Timestamp touch) {
        Map<String, Object> meta = rowMeta("PP_Yield", uploadUser, versionNo, rowNo);
        if (meta.isEmpty()) {
            return;
        }
        PeriodCol ph = periodHeader("PP_Yield", uploadUser, versionNo, colNo);
        if (ph == null) {
            return;
        }
        long batchId = lastBatchId("PP_Yield", uploadUser, versionNo);
        jdbc.update(
                "INSERT INTO dbo.PP_Yield (VersionNo, UploadUser, UploadTime, ImportBatchId, RowNo, "
                        + "JoinColA, JoinColB, JoinColC, JoinColD, PC, ProductFamily, PM, ProjectName, ProjectCode, "
                        + "BatchQty, LineType, ProcessStage, ProcessSub, Item, PeriodColNo, PeriodKind, "
                        + "PeriodLabel, PeriodDate, YieldValue, SubmitBy, SubmitTime) "
                        + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                versionNo, uploadUser, touch, batchId, rowNo,
                meta.get("JoinColA"), meta.get("JoinColB"), meta.get("JoinColC"), meta.get("JoinColD"),
                meta.get("PC"), meta.get("ProductFamily"), meta.get("PM"), meta.get("ProjectName"),
                meta.get("ProjectCode"), meta.get("BatchQty"), meta.get("LineType"), meta.get("ProcessStage"),
                meta.get("ProcessSub"), meta.get("Item"), colNo, ph.kind, ph.label,
                ph.periodDate == null ? null : java.sql.Date.valueOf(ph.periodDate), y, submitter, touch);
    }

    private void insertDetailCell(String uploadUser, String versionNo, RowHit hit, int colNo, BigDecimal q,
                                  String note, String submitter, Timestamp touch) {
        Map<String, Object> meta = hit.meta;
        if (meta == null || meta.isEmpty()) {
            meta = rowMeta("PP_ProdDetail", uploadUser, versionNo, hit.rowNo);
        }
        PeriodCol ph = periodHeader("PP_ProdDetail", uploadUser, versionNo, colNo);
        if (ph == null || meta.isEmpty()) {
            return;
        }
        long batchId = lastBatchId("PP_ProdDetail", uploadUser, versionNo);
        jdbc.update(
                "INSERT INTO dbo.PP_ProdDetail (VersionNo, UploadUser, UploadTime, ImportBatchId, RowNo, "
                        + "JoinColA, JoinColB, JoinColC, JoinColD, PC, ProductFamily, PM, ProjectName, ProjectCode, "
                        + "BatchQty, LineType, ProcessStage, ProcessSub, PriorityLevel, Item, PeriodColNo, PeriodKind, "
                        + "PeriodLabel, PeriodDate, QtyValue, NoteText, SubmitBy, SubmitTime) "
                        + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                versionNo, uploadUser, touch, batchId, hit.rowNo,
                meta.get("JoinColA"), meta.get("JoinColB"), meta.get("JoinColC"), meta.get("JoinColD"),
                meta.get("PC"), meta.get("ProductFamily"), meta.get("PM"), meta.get("ProjectName"),
                meta.get("ProjectCode"), meta.get("BatchQty"), meta.get("LineType"), meta.get("ProcessStage"),
                meta.get("ProcessSub"), meta.get("PriorityLevel"), hit.item, colNo, ph.kind, ph.label,
                ph.periodDate == null ? null : java.sql.Date.valueOf(ph.periodDate), q, note, submitter, touch);
    }

    private Map<String, Object> rowMeta(String table, String uploadUser, String versionNo, int rowNo) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT TOP 1 * FROM dbo." + table + " WHERE UploadUser=? AND VersionNo=? AND RowNo=?",
                uploadUser, versionNo, rowNo);
        return rows.isEmpty() ? Map.of() : rows.get(0);
    }

    private PeriodCol periodHeader(String table, String uploadUser, String versionNo, int colNo) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT TOP 1 PeriodColNo, PeriodKind, PeriodLabel, PeriodDate FROM dbo." + table
                        + " WHERE UploadUser=? AND VersionNo=? AND PeriodColNo=?",
                uploadUser, versionNo, colNo);
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, Object> r = rows.get(0);
        PeriodCol pc = new PeriodCol();
        pc.colNo = intVal(r.get("PeriodColNo"));
        pc.kind = str(r.get("PeriodKind"));
        pc.label = str(r.get("PeriodLabel"));
        Object pd = r.get("PeriodDate");
        if (pd instanceof java.sql.Date) {
            pc.periodDate = ((java.sql.Date) pd).toLocalDate();
        } else if (pd instanceof java.sql.Timestamp) {
            pc.periodDate = ((java.sql.Timestamp) pd).toLocalDateTime().toLocalDate();
        }
        return pc;
    }

    private long lastBatchId(String table, String uploadUser, String versionNo) {
        Long id = jdbc.queryForObject(
                "SELECT TOP 1 ImportBatchId FROM dbo." + table + " WHERE UploadUser=? AND VersionNo=? "
                        + "ORDER BY UploadTime DESC",
                Long.class, uploadUser, versionNo);
        return id == null ? 0L : id.longValue();
    }

    static BigDecimal parseYieldValue(Object raw) {
        if (raw == null) {
            return null;
        }
        String s = String.valueOf(raw).trim();
        if (s.isEmpty()) {
            return null;
        }
        s = s.replace("%", "").replace(",", "").trim();
        BigDecimal v;
        try {
            v = new BigDecimal(s);
        } catch (Exception e) {
            throw new IllegalArgumentException("良率格式无效：" + raw);
        }
        if (v.compareTo(BigDecimal.ONE) > 0 && v.compareTo(new BigDecimal("100")) <= 0) {
            v = v.divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP);
        }
        return v.setScale(6, RoundingMode.HALF_UP);
    }

    static BigDecimal parseQtyValue(Object raw) {
        if (raw == null) {
            return null;
        }
        if (PpQtyTexts.isBlankToken(String.valueOf(raw))) {
            return null;
        }
        return PpQtyTexts.parseQty(raw).setScale(4, RoundingMode.HALF_UP);
    }

    private static int intVal(Object o) {
        if (o instanceof Number) {
            return ((Number) o).intValue();
        }
        return 0;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static final class RowHit {
        final int rowNo;
        final String pc;
        final String item;
        final Map<String, Object> meta;

        RowHit(int rowNo, String pc, String item, Map<String, Object> meta) {
            this.rowNo = rowNo;
            this.pc = pc;
            this.item = item;
            this.meta = meta;
        }
    }

    private static final class PeriodCol {
        int colNo;
        String kind;
        String label;
        java.time.LocalDate periodDate;
    }
}
