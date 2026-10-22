package com.pva.proddemand;

import com.pva.excel.PvaExcelBytes;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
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
                String v = configValue(cfg, 0, "VersionNo");
                if (v != null && !v.isEmpty()) {
                    fileVersion = v;
                }
                stamp = configValue(cfg, 1, "ExportStamp");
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

            PpDetailNotes.ensureColumn(jdbc);
            Map<Integer, DbRowScope> allowed = loadAllowedRows(uploadUser, fileVersion, restrictPc);
            Map<String, BigDecimal> dbQty = new HashMap<>();
            Map<String, String> dbNotes = new HashMap<>();
            loadDbCells(uploadUser, fileVersion, dbQty, dbNotes);

            int matched = 0;
            int updated = 0;
            int skipped = 0;
            int unchanged = 0;
            List<String> errors = new ArrayList<>();
            List<Object[]> pending = new ArrayList<>();

            PpSheetLayout layout = PpSheetLayout.forYieldOrDetailHeader(header);
            int lastRow = Math.min(detail.getLastRowNum(),
                    PpDetailImportBounds.lastImportableRow0(detail, layout));
            for (int r = DATA_START_ROW; r <= lastRow; r++) {
                Row row = detail.getRow(r);
                if (row == null) {
                    continue;
                }
                if (PpDetailImportBounds.isFooterMarkerRow(row, layout)) {
                    break;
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
                java.time.LocalDate today = PpWeekWindow.today();
                java.time.LocalDate openFrom = PpWeekWindow.weekStart(today);
                for (PpPeriodHeader ph : periods) {
                    if (!PpPeriodHeader.KIND_WEEK.equals(ph.kind)) {
                        continue;
                    }
                    boolean formula = importer.isFormulaCellPublic(row, ph.colNo - 1);
                    String key = qtyKey(rowNo, ph.colNo);
                    String excelNote = PpDetailNotes.normalize(PpDetailNotes.textOf(row.getCell(ph.colNo - 1)));
                    String dbNote = dbNotes.getOrDefault(key, "");
                    boolean noteChanged = !excelNote.equals(dbNote);
                    BigDecimal excelQty = formula ? null : importer.decimalPublic(row, ph.colNo - 1, ev);
                    if (formula && !noteChanged && dbQty.get(key) == null) {
                        continue;
                    }
                    if (!formula && sameQty(excelQty, dbQty.get(key)) && !noteChanged) {
                        continue;
                    }
                    if (!PpWeekWindow.openForEdit(ph.periodDate, today)) {
                        errors.add("第 " + (r + 1) + " 行 " + ph.label + " 已关闭，只能修改 "
                                + openFrom + " 及之后的周");
                        continue;
                    }
                    pending.add(new Object[]{excelQty, PpDetailNotes.dbValue(excelNote), uploadUser, fileVersion,
                            rowNo, ph.colNo, scope.item});
                    rowChanged = true;
                }
                if (rowChanged) {
                    updated++;
                } else {
                    unchanged++;
                }
            }

            List<Object[]> yieldPending = new ArrayList<>();
            int[] yieldStats = importYield(wb, importer, ev, uploadUser, fileVersion, restrictPc, errors,
                    yieldPending);
            if (!errors.isEmpty()) {
                throw new IllegalArgumentException(String.join("；", errors.subList(0, Math.min(8, errors.size()))));
            }
            Timestamp touch = Timestamp.from(Instant.now());
            long batchId = lastImportBatchId(uploadUser, fileVersion);
            for (Object[] u : pending) {
                int n = jdbc.update(
                        "UPDATE dbo.PP_ProdDetail SET QtyValue=?, NoteText=?, UploadTime=?, SubmitBy=?, SubmitTime=? "
                                + "WHERE UploadUser=? AND VersionNo=? AND RowNo=? AND PeriodColNo=? AND Item=? "
                                + "AND PeriodKind='WEEK'",
                        u[0], u[1], touch, submitBy, touch, u[2], u[3], u[4], u[5], u[6]);
                if (n == 0 && (u[0] != null || u[1] != null)) {
                    insertWeekQty(uploadUser, fileVersion, touch, batchId,
                            rowMeta(uploadUser, fileVersion, (Integer) u[4]),
                            (Integer) u[4], (Integer) u[5], (String) u[6], periods, (BigDecimal) u[0], (String) u[1]);
                }
            }

            int yieldCells = applyYieldPending(uploadUser, fileVersion, submitBy, touch, yieldPending);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("versionNo", fileVersion);
            out.put("uploadUser", uploadUser);
            out.put("matched", matched);
            out.put("updated", updated);
            out.put("unchanged", unchanged);
            out.put("skipped", skipped);
            out.put("cellsPatched", pending.size());
            out.put("yieldMatched", yieldStats[0]);
            out.put("yieldUpdated", yieldStats[1]);
            out.put("yieldCells", yieldCells);
            out.put("submitter", submitBy);
            return out;
        }
    }

    /**
     * 良率只改本人、本版本里有变动的周。其他人、其他版本不动。
     * @return [matchedRows, changedRows]
     */
    private int[] importYield(Workbook wb, PpProdDemandImporter importer, FormulaEvaluator ev, String uploadUser,
                              String versionNo, String restrictPc, List<String> errors, List<Object[]> pending) {
        Sheet yield = findSheet(wb, "良率");
        if (yield == null) {
            return new int[] {0, 0};
        }
        Row header = yield.getRow(2);
        if (header == null) {
            return new int[] {0, 0};
        }
        importer.bindMergeResolver(yield);
        PpSheetLayout layout = PpSheetLayout.forYieldOrDetailHeader(header);
        List<PpPeriodHeader> periods = weekPeriodsOnly(importer.readPeriodsPublic(header, layout.itemCol + 1));
        if (periods.isEmpty()) {
            return new int[] {0, 0};
        }
        java.util.Set<String> detailProjects = PpPlanScope.detailProjectNamesForPc(jdbc, uploadUser, versionNo,
                restrictPc);
        Map<String, YieldRow> index = loadYieldIndex(uploadUser, versionNo);
        Map<String, BigDecimal> dbQty = loadYieldQty(uploadUser, versionNo);
        int matched = 0;
        int changedRows = 0;
        java.time.LocalDate today = PpWeekWindow.today();
        java.time.LocalDate openFrom = PpWeekWindow.weekStart(today);
        int lastRow = Math.min(yield.getLastRowNum(), PpDetailImportBounds.lastImportableRow0(yield, layout));
        for (int r = DATA_START_ROW; r <= lastRow; r++) {
            Row row = yield.getRow(r);
            if (row == null) {
                continue;
            }
            if (PpDetailImportBounds.isFooterMarkerRow(row, layout)) {
                break;
            }
            String item = importer.textPublic(row, layout.itemCol, ev);
            String project = importer.textPublic(row, layout.projectNameCol, ev);
            if (item.isEmpty() && project.isEmpty()) {
                continue;
            }
            Map<String, String> parts = new LinkedHashMap<>();
            parts.put("PC", importer.textPublic(row, layout.pcCol, ev));
            parts.put("ProductFamily", importer.textPublic(row, layout.productFamilyCol, ev));
            parts.put("PM", importer.textPublic(row, layout.pmCol, ev));
            parts.put("ProjectName", project);
            parts.put("ProjectCode", importer.textPublic(row, layout.projectCodeCol, ev));
            parts.put("BatchQty", importer.textPublic(row, layout.batchQtyCol, ev));
            parts.put("LineType", importer.textPublic(row, layout.lineTypeCol, ev));
            parts.put("ProcessStage", importer.textPublic(row, layout.processStageCol, ev));
            parts.put("ProcessSub", importer.textPublic(row, layout.processSubCol, ev));
            parts.put("Item", item);
            YieldRow hit = index.get(PpSheetRowIdentity.canonicalKey(parts, PpSheetRowIdentity.KIND_YIELD));
            if (hit == null) {
                continue;
            }
            if (!PpPlanScope.canPcEditRow(PpSheetRowIdentity.KIND_YIELD, restrictPc, hit.pc, hit.project,
                    detailProjects)) {
                continue;
            }
            matched++;
            boolean rowChanged = false;
            for (PpPeriodHeader ph : periods) {
                int col0 = ph.colNo - 1;
                if (importer.isFormulaCellPublic(row, col0)) {
                    continue;
                }
                BigDecimal excel = normalizeYield(importer.decimalPublic(row, col0, ev));
                String key = hit.rowNo + ":" + ph.colNo;
                if (sameQty(excel, dbQty.get(key))) {
                    continue;
                }
                if (!PpWeekWindow.openForEdit(ph.periodDate, today)) {
                    errors.add("良率第 " + (r + 1) + " 行 " + ph.label + " 已关闭，只能修改 " + openFrom + " 及之后的周");
                    continue;
                }
                pending.add(new Object[] {excel, hit.rowNo, ph.colNo, hit.item});
                rowChanged = true;
            }
            if (rowChanged) {
                changedRows++;
            }
        }
        return new int[] {matched, changedRows};
    }

    private int applyYieldPending(String uploadUser, String versionNo, String submitBy, Timestamp touch,
                                  List<Object[]> pending) {
        int cells = 0;
        for (Object[] u : pending) {
            int n = jdbc.update(
                    "UPDATE dbo.PP_Yield SET YieldValue=?, SubmitBy=?, SubmitTime=?, UploadTime=? "
                            + "WHERE UploadUser=? AND VersionNo=? AND RowNo=? AND PeriodColNo=? AND Item=? "
                            + "AND PeriodKind='WEEK'",
                    u[0], submitBy, touch, touch, uploadUser, versionNo, u[1], u[2], u[3]);
            if (n > 0) {
                cells++;
            }
        }
        return cells;
    }

    private Map<String, YieldRow> loadYieldIndex(String uploadUser, String versionNo) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT DISTINCT RowNo, PC, ProductFamily, PM, ProjectName, ProjectCode, BatchQty, LineType, "
                        + "ProcessStage, ProcessSub, Item FROM dbo.PP_Yield WHERE UploadUser=? AND VersionNo=?",
                uploadUser, versionNo);
        Map<String, YieldRow> out = new HashMap<>();
        for (Map<String, Object> r : rows) {
            out.putIfAbsent(PpSheetRowIdentity.keyOfRow(r, PpSheetRowIdentity.KIND_YIELD),
                    new YieldRow(intVal(r.get("RowNo")), str(r.get("PC")), str(r.get("ProjectName")), str(r.get("Item"))));
        }
        return out;
    }

    private Map<String, BigDecimal> loadYieldQty(String uploadUser, String versionNo) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT RowNo, PeriodColNo, YieldValue FROM dbo.PP_Yield "
                        + "WHERE UploadUser=? AND VersionNo=? AND PeriodKind='WEEK'",
                uploadUser, versionNo);
        Map<String, BigDecimal> out = new HashMap<>();
        for (Map<String, Object> r : rows) {
            out.put(intVal(r.get("RowNo")) + ":" + intVal(r.get("PeriodColNo")), dec(r.get("YieldValue")));
        }
        return out;
    }

    private static BigDecimal normalizeYield(BigDecimal raw) {
        if (raw == null) {
            return null;
        }
        return PpGridSubmit.parseYieldValue(raw.stripTrailingZeros().toPlainString());
    }

    private static Sheet findSheet(Workbook wb, String mustContain) {
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            String name = wb.getSheetName(i);
            if (name != null && name.contains(mustContain)) {
                return wb.getSheetAt(i);
            }
        }
        return null;
    }

    private static final class YieldRow {
        final int rowNo;
        final String pc;
        final String project;
        final String item;

        YieldRow(int rowNo, String pc, String project, String item) {
            this.rowNo = rowNo;
            this.pc = pc;
            this.project = project;
            this.item = item;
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

    private void loadDbCells(String uploadUser, String versionNo, Map<String, BigDecimal> qty,
                             Map<String, String> notes) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT RowNo, PeriodColNo, QtyValue, NoteText FROM dbo.PP_ProdDetail "
                        + "WHERE UploadUser=? AND VersionNo=? AND PeriodKind='WEEK'",
                uploadUser, versionNo);
        for (Map<String, Object> r : rows) {
            String key = qtyKey(intVal(r.get("RowNo")), intVal(r.get("PeriodColNo")));
            qty.put(key, dec(r.get("QtyValue")));
            notes.put(key, PpDetailNotes.normalize(r.get("NoteText") == null ? "" : String.valueOf(r.get("NoteText"))));
        }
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
                               List<PpPeriodHeader> periods, BigDecimal qty, String note) {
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
                        + "PeriodLabel, PeriodDate, QtyValue, NoteText) "
                        + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                versionNo, uploadUser, touch, batchId, rowNo,
                meta.get("JoinColA"), meta.get("JoinColB"), meta.get("JoinColC"), meta.get("JoinColD"),
                meta.get("PC"), meta.get("ProductFamily"), meta.get("PM"), meta.get("ProjectName"),
                meta.get("ProjectCode"), meta.get("BatchQty"), meta.get("LineType"), meta.get("ProcessStage"),
                meta.get("ProcessSub"), meta.get("PriorityLevel"), item, periodColNo, ph.kind, ph.label,
                ph.periodDate == null ? null : java.sql.Date.valueOf(ph.periodDate), qty, note);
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

    /** _PVA 第 1 列是字段名，值在第 2 列。 */
    private static String configValue(Sheet cfg, int rowIdx, String label) {
        String left = cellText(cfg, rowIdx, 0);
        if (left != null && left.equalsIgnoreCase(label)) {
            return cellText(cfg, rowIdx, 1);
        }
        return left;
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
