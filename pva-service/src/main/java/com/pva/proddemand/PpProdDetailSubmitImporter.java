package com.pva.proddemand;

import com.pva.excel.PvaExcelBytes;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * PC 本地导出后回导：只更新本人行、且仅变更过的周数量格（不动全量上传批次）。
 */
public class PpProdDetailSubmitImporter {

    private static final int COL_JOIN_A = 0;
    private static final int COL_PC = 5;
    private static final int COL_PRIORITY_DETAIL = 15;
    private static final int COL_ITEM_DETAIL = 16;
    private static final int DATA_START_ROW = 3;

    private final JdbcTemplate jdbc;

    public PpProdDetailSubmitImporter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Map<String, Object> importWorkbook(String submitter, String restrictPc, String versionNo, InputStream in,
                                              boolean requireExportStamp) throws Exception {
        if (submitter == null || submitter.trim().isEmpty()) {
            throw new IllegalArgumentException("未登录，无法提交");
        }
        if (restrictPc == null || restrictPc.trim().isEmpty()) {
            throw new IllegalArgumentException("当前账号无法 PC 提交");
        }
        String submitBy = submitter.trim();
        restrictPc = restrictPc.trim();
        byte[] raw = PpExportTemplateTrim.stripEmptyCells(in.readAllBytes());
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(raw))) {
            Sheet detail = findDetailSheet(wb);
            if (detail == null) {
                throw new IllegalArgumentException("未找到 Sheet「投产明细（填写）」");
            }
            Sheet cfg = wb.getSheet(PpPlanScope.META_SHEET);
            String fileVersion = versionNo;
            String stamp = null;
            if (cfg != null) {
                String v = cellText(cfg, 0, 0);
                if (v != null && !v.isEmpty()) {
                    fileVersion = v;
                }
                stamp = cellText(cfg, 1, 0);
            }
            if (fileVersion == null || fileVersion.trim().isEmpty()) {
                throw new IllegalArgumentException("缺少版本号（_PVA!A1 或参数 versionNo）");
            }
            fileVersion = fileVersion.trim();
            String uploadUser = PpPlanScope.uploadUserForVersion(jdbc, fileVersion);
            if (uploadUser == null || uploadUser.isEmpty()) {
                throw new IllegalArgumentException("库内尚无版本 " + fileVersion);
            }
            if (requireExportStamp && (stamp == null || stamp.isEmpty())) {
                throw new IllegalArgumentException("缺少导出标记，请使用「我的导出」文件后再提交");
            }

            PpProdDemandImporter importer = new PpProdDemandImporter(jdbc);
            importer.bindMergeResolver(detail);
            FormulaEvaluator ev = wb.getCreationHelper().createFormulaEvaluator();
            Row header = detail.getRow(2);
            if (header == null) {
                throw new IllegalArgumentException("投产明细：第 3 行表头为空");
            }
            int itemCol = importer.findColumnPublic(header, "Item", COL_ITEM_DETAIL);
            List<PpPeriodHeader> periods = weekPeriodsOnly(importer.readPeriodsPublic(header, itemCol + 1));
            if (periods.isEmpty()) {
                throw new IllegalArgumentException("投产明细：未识别到日期列");
            }
            int hiddenBase = findHiddenBaseCol(detail, header, periods);

            Map<Integer, DbRowScope> allowed = loadAllowedRows(uploadUser, fileVersion, restrictPc);
            Map<String, BigDecimal> dbQty = loadDbQuantities(uploadUser, fileVersion, allowed.keySet());

            int matched = 0;
            int updated = 0;
            int skipped = 0;
            int unchanged = 0;
            List<String> errors = new ArrayList<>();
            List<Object[]> pending = new ArrayList<>();

            int lastRow = detail.getLastRowNum();
            for (int r = DATA_START_ROW; r <= lastRow; r++) {
                Row row = detail.getRow(r);
                if (row == null) {
                    continue;
                }
                String item = importer.textPublic(row, itemCol, ev);
                if (item.isEmpty() && importer.isRowBlankPublic(row, COL_JOIN_A, COL_PC + 8, ev)) {
                    continue;
                }
                int rowNo = readHiddenRowNo(row, hiddenBase, r);
                DbRowScope scope = allowed.get(rowNo);
                if (scope == null) {
                    skipped++;
                    continue;
                }
                if (!PpPlanScope.pcMatches(restrictPc, scope.pc)) {
                    errors.add("第 " + (r + 1) + " 行：不属于 PC「" + restrictPc + "」");
                    continue;
                }
                matched++;
                boolean rowChanged = false;
                for (PpPeriodHeader ph : periods) {
                    if (!PpPeriodHeader.KIND_WEEK.equals(ph.kind)) {
                        continue;
                    }
                    BigDecimal excelQty = importer.decimalPublic(row, ph.colNo - 1, ev);
                    String key = qtyKey(rowNo, ph.colNo);
                    BigDecimal dbVal = dbQty.get(key);
                    if (sameQty(excelQty, dbVal)) {
                        continue;
                    }
                    pending.add(new Object[]{excelQty, uploadUser, fileVersion, rowNo, ph.colNo, scope.item});
                    rowChanged = true;
                }
                if (rowChanged) {
                    updated++;
                } else {
                    unchanged++;
                }
            }

            if (!errors.isEmpty()) {
                throw new IllegalArgumentException(String.join("；", errors.subList(0, Math.min(8, errors.size()))));
            }
            Timestamp touch = Timestamp.from(Instant.now());
            long batchId = lastImportBatchId(uploadUser, fileVersion);
            for (Object[] u : pending) {
                int n = jdbc.update(
                        "UPDATE dbo.PP_ProdDetail SET QtyValue=?, UploadTime=?, SubmitBy=?, SubmitTime=? "
                                + "WHERE UploadUser=? AND VersionNo=? AND RowNo=? AND PeriodColNo=? AND Item=? "
                                + "AND PeriodKind='WEEK'",
                        u[0], touch, submitBy, touch, u[1], u[2], u[3], u[4], u[5]);
                if (n == 0 && u[0] != null) {
                    insertWeekQty(uploadUser, fileVersion, touch, batchId,
                            rowMeta(uploadUser, fileVersion, (Integer) u[3]),
                            (Integer) u[3], (Integer) u[4], (String) u[5], periods, (BigDecimal) u[0]);
                }
            }

            Map<String, Object> out = new LinkedHashMap<>();
            out.put("versionNo", fileVersion);
            out.put("uploadUser", uploadUser);
            out.put("matched", matched);
            out.put("updated", updated);
            out.put("unchanged", unchanged);
            out.put("skipped", skipped);
            out.put("cellsPatched", pending.size());
            out.put("submitter", submitBy);
            return out;
        }
    }

    private static List<PpPeriodHeader> weekPeriodsOnly(List<PpPeriodHeader> periods) {
        List<PpPeriodHeader> weeks = new ArrayList<>();
        if (periods == null) {
            return weeks;
        }
        for (PpPeriodHeader ph : periods) {
            if (ph != null && PpPeriodHeader.KIND_WEEK.equals(ph.kind)) {
                weeks.add(ph);
            }
        }
        return weeks;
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

    private Map<String, BigDecimal> loadDbQuantities(String uploadUser, String versionNo, Iterable<Integer> rowNos) {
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

    private Map<Integer, DbRowScope> loadAllowedRows(String uploadUser, String versionNo, String restrictPc) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT DISTINCT RowNo, PC, Item FROM dbo.PP_ProdDetail "
                        + "WHERE UploadUser=? AND VersionNo=?",
                uploadUser, versionNo);
        Map<Integer, DbRowScope> out = new LinkedHashMap<>();
        for (Map<String, Object> r : rows) {
            if (!PpPlanScope.pcMatches(restrictPc, r.get("PC"))) {
                continue;
            }
            int rowNo = intVal(r.get("RowNo"));
            out.put(rowNo, new DbRowScope(str(r.get("PC")), str(r.get("Item"))));
        }
        return out;
    }

    private Map<String, Object> rowMeta(String uploadUser, String versionNo, int rowNo) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT TOP 1 * FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=? AND RowNo=?",
                uploadUser, versionNo, rowNo);
        return rows.isEmpty() ? Map.of() : rows.get(0);
    }

    private long lastImportBatchId(String uploadUser, String versionNo) {
        Long id = jdbc.queryForObject(
                "SELECT TOP 1 ImportBatchId FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=? "
                        + "ORDER BY UploadTime DESC",
                Long.class, uploadUser, versionNo);
        return id == null ? 0L : id.longValue();
    }

    private void insertWeekQty(String uploadUser, String versionNo, Timestamp touch, long batchId,
                               Map<String, Object> meta, int rowNo, int periodColNo, String item,
                               List<PpPeriodHeader> periods, BigDecimal qty) {
        PpPeriodHeader ph = null;
        for (PpPeriodHeader p : periods) {
            if (p.colNo == periodColNo) {
                ph = p;
                break;
            }
        }
        if (ph == null) {
            return;
        }
        jdbc.update(
                "INSERT INTO dbo.PP_ProdDetail (VersionNo, UploadUser, UploadTime, ImportBatchId, RowNo, "
                        + "JoinColA, JoinColB, JoinColC, JoinColD, PC, ProductFamily, PM, ProjectName, ProjectCode, "
                        + "BatchQty, LineType, ProcessStage, ProcessSub, PriorityLevel, Item, PeriodColNo, PeriodKind, "
                        + "PeriodLabel, PeriodDate, QtyValue) "
                        + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                versionNo, uploadUser, touch, batchId, rowNo,
                meta.get("JoinColA"), meta.get("JoinColB"), meta.get("JoinColC"), meta.get("JoinColD"),
                meta.get("PC"), meta.get("ProductFamily"), meta.get("PM"), meta.get("ProjectName"),
                meta.get("ProjectCode"), meta.get("BatchQty"), meta.get("LineType"), meta.get("ProcessStage"),
                meta.get("ProcessSub"), meta.get("PriorityLevel"), item, periodColNo, ph.kind, ph.label,
                ph.periodDate == null ? null : java.sql.Date.valueOf(ph.periodDate), qty);
    }

    private static int readHiddenRowNo(Row row, int hiddenBase, int excelRowIdx) {
        if (hiddenBase >= 0) {
            String t = cellText(row, hiddenBase);
            if (t != null && !t.isEmpty()) {
                try {
                    return Integer.parseInt(t.trim());
                } catch (NumberFormatException ignored) {
                    // fall through
                }
            }
        }
        return excelRowIdx - DATA_START_ROW + 1;
    }

    private static int findHiddenBaseCol(Sheet detail, Row header, List<PpPeriodHeader> periods) {
        int max = COL_ITEM_DETAIL;
        for (PpPeriodHeader ph : periods) {
            max = Math.max(max, ph.colNo - 1);
        }
        for (int c = max + 1; c <= max + 5; c++) {
            String h = cellText(header, c);
            if (PpPlanScope.HIDDEN_ROW_NO.equals(h)) {
                return c;
            }
        }
        return max + 1;
    }

    private static Sheet findDetailSheet(Workbook wb) {
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            String name = wb.getSheetName(i);
            if (name != null && name.contains("投产明细")) {
                return wb.getSheetAt(i);
            }
        }
        return null;
    }

    private static String cellText(Sheet sheet, int rowIdx, int colIdx) {
        Row row = sheet.getRow(rowIdx);
        return row == null ? null : cellText(row, colIdx);
    }

    private static String cellText(Row row, int colIdx) {
        if (row == null) {
            return null;
        }
        try {
            return new org.apache.poi.ss.usermodel.DataFormatter().formatCellValue(row.getCell(colIdx));
        } catch (Exception e) {
            return null;
        }
    }

    private static int intVal(Object o) {
        if (o instanceof Number) {
            return ((Number) o).intValue();
        }
        return 0;
    }

    private static BigDecimal dec(Object o) {
        if (o == null) {
            return null;
        }
        if (o instanceof BigDecimal) {
            return (BigDecimal) o;
        }
        if (o instanceof Number) {
            return BigDecimal.valueOf(((Number) o).doubleValue());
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

    static final class DbRowScope {
        final String pc;
        final String item;

        DbRowScope(String pc, String item) {
            this.pc = pc;
            this.item = item;
        }
    }
}
