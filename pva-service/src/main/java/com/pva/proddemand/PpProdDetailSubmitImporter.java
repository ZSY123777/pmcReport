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
    private static final int DATA_START_ROW = PpPlanSheetRows.DATA_START_ROW_0;
    /** 与模版/合并规则一致：每组项目三行 Item（无单独 Real Output 行）。 */
    private static final String[] DETAIL_ITEM_BLOCK = {
            "Plan Input", "Real Input", "Plan Output"
    };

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
            Row header = detail.getRow(PpPlanSheetRows.HEADER_ROW_0);
            if (header == null) {
                throw new IllegalArgumentException("投产明细：第 " + PpPlanSheetRows.HEADER_ROW_1 + " 行表头为空");
            }
            int itemCol = importer.findColumnPublic(header, "Item", COL_ITEM_DETAIL);
            PpSheetLayout layoutEarly = PpSheetLayout.forYieldOrDetailHeader(header);
            List<PpPeriodHeader> periods = weekPeriodsOnly(
                    importer.readPeriodsPublic(detail, PpPlanSheetRows.HEADER_ROW_1, layoutEarly.itemCol + 1));
            if (periods.isEmpty()) {
                throw new IllegalArgumentException("投产明细：未识别到日期列");
            }
            int hiddenBase = findHiddenBaseCol(detail, header, periods);

            PpDetailNotes.ensureColumn(jdbc);
            Map<String, LineHit> lines = loadDetailLines(uploadUser, fileVersion, restrictPc);
            Map<String, BigDecimal> dbQty = new HashMap<>();
            Map<String, String> dbNotes = new HashMap<>();
            loadDbCells(uploadUser, fileVersion, dbQty, dbNotes);

            int matched = 0;
            int updated = 0;
            int skipped = 0;
            int unchanged = 0;
            int inserted = 0;
            int skippedClosed = 0;
            List<String> errors = new ArrayList<>();
            List<Object[]> pending = new ArrayList<>();
            List<NewDetailRow> fresh = new ArrayList<>();
            List<Object[]> metaUpdates = new ArrayList<>();

            PpSheetLayout layout = PpSheetLayout.forYieldOrDetailHeader(header);
            PpVersionPeriodLayout.Context periodLayout = PpVersionPeriodLayout.fromVersion(fileVersion);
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
                String rowPc = importer.textPublic(row, layout.pcCol, ev);
                if (!rowPc.isEmpty() && !PpPlanScope.pcMatches(restrictPc, rowPc)) {
                    errors.add("第 " + (r + 1) + " 行：不属于 PC「" + restrictPc + "」");
                    continue;
                }
                String lineKey = detailLineKey(importer, ev, layout, row, item, restrictPc);
                LineHit hit = lines.get(lineKey);
                if (hit == null) {
                    if (item.isEmpty() || importer.textPublic(row, layout.projectNameCol, ev).isEmpty()) {
                        skipped++;
                        continue;
                    }
                    NewDetailRow neu = readNewRow(importer, ev, layout, row, item, restrictPc, periods,
                            periodLayout, errors, r);
                    if (neu != null) {
                        fresh.add(neu);
                    }
                    continue;
                }
                int rowNo = hit.rowNo;
                String sub = importer.textPublic(row, layout.processSubCol, ev);
                String priority = layout.priorityCol >= 0 ? importer.textPublic(row, layout.priorityCol, ev) : hit.priority;
                if (!sameName(hit.processSub, sub) || !sameName(hit.priority, priority)) {
                    metaUpdates.add(new Object[] {sub, priority, uploadUser, fileVersion, rowNo});
                    hit.processSub = sub;
                    hit.priority = priority;
                }
                matched++;
                boolean rowChanged = false;
                java.time.LocalDate today = PpWeekWindow.today();
                for (PpPeriodHeader ph : periods) {
                    int storedCol = storedWeekColNo(ph, periodLayout);
                    if (storedCol <= 0) {
                        continue;
                    }
                    boolean formula = importer.isFormulaCellPublic(row, ph.colNo - 1);
                    String key = qtyKey(rowNo, storedCol);
                    String excelNote = PpDetailNotes.normalize(PpDetailImportWeekCells.readNote(row, ph.colNo));
                    String dbNote = dbNotes.getOrDefault(key, "");
                    boolean noteChanged = !excelNote.equals(dbNote);
                    boolean past = PpWeekWindow.isHistoricalWeek(ph.periodDate);
                    // 历史：公式缓存也读；未来：仅手填数，公式格仅在有批注时读缓存实际值
                    BigDecimal excelQty;
                    if (past || (formula && !excelNote.isEmpty())) {
                        excelQty = PpDetailImportWeekCells.readPastWeekQty(row, ph.colNo);
                    } else {
                        excelQty = PpDetailImportWeekCells.readFutureWeekQty(row, ph.colNo, formula, importer, ev);
                    }
                    if (excelQty != null && excelQty.signum() < 0) {
                        errors.add("第 " + (r + 1) + " 行 · " + PpPeriodHeader.weekLabel(ph) + " · "
                                + hit.item + "：数量不能为负（" + excelQty.stripTrailingZeros().toPlainString()
                                + "），请改后再提交");
                        continue;
                    }
                    WeekPatchOutcome outcome = weekQtyPatchOutcome(ph, today, formula, noteChanged, excelQty,
                            dbQty.get(key));
                    if (outcome == WeekPatchOutcome.UNCHANGED) {
                        continue;
                    }
                    if (outcome == WeekPatchOutcome.SKIP_CLOSED) {
                        skippedClosed++;
                        continue;
                    }
                    pending.add(new Object[]{excelQty, PpDetailNotes.dbValue(excelNote), uploadUser, fileVersion,
                            rowNo, storedCol, hit.item});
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
            java.sql.Date openFrom = java.sql.Date.valueOf(PpWeekWindow.editableFrom(PpWeekWindow.today()));
            for (Object[] u : pending) {
                int n = jdbc.update(
                        "UPDATE dbo.PP_ProdDetail SET QtyValue=?, NoteText=?, UploadTime=?, SubmitBy=?, SubmitTime=? "
                                + "WHERE UploadUser=? AND VersionNo=? AND RowNo=? AND PeriodColNo=? AND Item=? "
                                + "AND PeriodKind='WEEK' AND (PeriodDate IS NULL OR PeriodDate >= ?)",
                        u[0], u[1], touch, submitBy, touch, u[2], u[3], u[4], u[5], u[6], openFrom);
                if (n == 0 && (u[0] != null || u[1] != null)) {
                    insertWeekQty(uploadUser, fileVersion, touch, batchId,
                            rowMeta(uploadUser, fileVersion, (Integer) u[4]),
                            (Integer) u[4], (Integer) u[5], (String) u[6], periods, (BigDecimal) u[0], (String) u[1]);
                }
            }

            int yieldCells = applyYieldPending(uploadUser, fileVersion, submitBy, touch, yieldPending);
            for (Object[] meta : metaUpdates) {
                jdbc.update(
                        "UPDATE dbo.PP_ProdDetail SET ProcessSub=?, PriorityLevel=?, SubmitBy=?, SubmitTime=? "
                                + "WHERE UploadUser=? AND VersionNo=? AND RowNo=?",
                        meta[0], meta[1], submitBy, touch, meta[2], meta[3], meta[4]);
            }
            int nextRowNo = nextRowNo(uploadUser, fileVersion);
            java.util.Map<String, java.util.Map<String, NewDetailRow>> insertGroups = groupFreshRows(fresh);
            for (java.util.Map<String, NewDetailRow> items : insertGroups.values()) {
                NewDetailRow sample = items.values().iterator().next();
                String metaPc = str(sample.meta.get("PC"));
                if (!PpPlanScope.pcMatches(restrictPc, metaPc)) {
                    throw new IllegalArgumentException(
                            "新增行 PC 只能为本人「" + restrictPc + "」，不能写入「" + metaPc + "」");
                }
                sample.meta.put("PC", restrictPc);
                PpPeriodHeader anchor = firstOpenWeek(periods);
                for (String stdItem : DETAIL_ITEM_BLOCK) {
                    NewDetailRow neu = items.get(itemKey(stdItem));
                    int rowNo = nextRowNo++;
                    boolean any = false;
                    if (neu != null) {
                        neu.meta.put("PC", restrictPc);
                        for (Object[] cell : neu.cells) {
                            insertWeekQty(uploadUser, fileVersion, touch, batchId, neu.meta, rowNo,
                                    (Integer) cell[0], stdItem, periods, (BigDecimal) cell[1], (String) cell[2]);
                            any = true;
                        }
                    }
                    if (!any && anchor != null) {
                        insertWeekQty(uploadUser, fileVersion, touch, batchId, sample.meta, rowNo,
                                storedWeekColNo(anchor, periodLayout), stdItem, periods, null, null);
                    }
                }
                inserted++;
            }
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("versionNo", fileVersion);
            out.put("uploadUser", uploadUser);
            out.put("matched", matched);
            out.put("updated", updated);
            out.put("unchanged", unchanged);
            out.put("skipped", skipped);
            out.put("cellsPatched", pending.size());
            out.put("inserted", inserted);
            out.put("yieldMatched", yieldStats[0]);
            out.put("yieldUpdated", yieldStats[1]);
            out.put("yieldCells", yieldCells);
            out.put("submitter", submitBy);
            out.put("skippedClosed", skippedClosed);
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
        Row header = yield.getRow(PpPlanSheetRows.HEADER_ROW_0);
        if (header == null) {
            return new int[] {0, 0};
        }
        importer.bindMergeResolver(yield);
        PpSheetLayout layout = PpSheetLayout.forYieldOrDetailHeader(header);
        List<PpPeriodHeader> periods = weekPeriodsOnly(
                importer.readPeriodsPublic(yield, PpPlanSheetRows.HEADER_ROW_1, layout.itemCol + 2));
        if (periods.isEmpty()) {
            return new int[] {0, 0};
        }
        java.util.Set<String> detailProjects = PpPlanScope.detailProjectNamesForPc(jdbc, uploadUser, versionNo,
                restrictPc);
        Map<String, LineHit> index = loadYieldLines(uploadUser, versionNo, restrictPc);
        Map<String, BigDecimal> dbQty = loadYieldQty(uploadUser, versionNo);
        PpVersionPeriodLayout.Context periodLayout = PpVersionPeriodLayout.fromVersion(versionNo);
        int matched = 0;
        int changedRows = 0;
        java.time.LocalDate today = PpWeekWindow.today();
        java.time.LocalDate openFrom = PpWeekWindow.editableFrom(today);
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
            String pc = importer.textPublic(row, layout.pcCol, ev);
            if (pc.isEmpty()) {
                pc = restrictPc;
            }
            if (!pc.isEmpty() && !PpPlanScope.pcMatches(restrictPc, pc)) {
                continue;
            }
            String key = lineKey(pc,
                    importer.textPublic(row, layout.productFamilyCol, ev),
                    importer.textPublic(row, layout.pmCol, ev),
                    project,
                    importer.textPublic(row, layout.projectCodeCol, ev),
                    importer.textPublic(row, layout.batchQtyCol, ev),
                    importer.textPublic(row, layout.lineTypeCol, ev),
                    importer.textPublic(row, layout.processStageCol, ev),
                    item);
            LineHit hit = index.get(key);
            if (hit == null) {
                continue;
            }
            String sub = importer.textPublic(row, layout.processSubCol, ev);
            if (!sameName(hit.processSub, sub)) {
                jdbc.update(
                        "UPDATE dbo.PP_Yield SET ProcessSub=? WHERE UploadUser=? AND VersionNo=? AND RowNo=?",
                        sub, uploadUser, versionNo, hit.rowNo);
                hit.processSub = sub;
            }
            if (!PpPlanScope.canPcEditRow(PpSheetRowIdentity.KIND_YIELD, restrictPc, hit.pc, project,
                    detailProjects)) {
                continue;
            }
            matched++;
            boolean rowChanged = false;
            for (PpPeriodHeader ph : periods) {
                int storedCol = storedWeekColNo(ph, periodLayout, true);
                if (storedCol <= 0) {
                    continue;
                }
                int col0 = ph.colNo - 1;
                if (importer.isFormulaCellPublic(row, col0)) {
                    continue;
                }
                BigDecimal excel = normalizeYield(importer.decimalPublic(row, col0, ev));
                String qtyKey = hit.rowNo + ":" + storedCol;
                if (sameQty(excel, dbQty.get(qtyKey))) {
                    continue;
                }
                if (weekQtyPatchOutcome(ph, today, false, false, excel, dbQty.get(qtyKey))
                        != WeekPatchOutcome.PATCH) {
                    continue;
                }
                pending.add(new Object[] {excel, hit.rowNo, storedCol, hit.item});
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
        java.sql.Date openFrom = java.sql.Date.valueOf(PpWeekWindow.editableFrom(PpWeekWindow.today()));
        for (Object[] u : pending) {
            int n = jdbc.update(
                    "UPDATE dbo.PP_Yield SET YieldValue=?, SubmitBy=?, SubmitTime=?, UploadTime=? "
                            + "WHERE UploadUser=? AND VersionNo=? AND RowNo=? AND PeriodColNo=? AND Item=? "
                            + "AND PeriodKind='WEEK' AND (PeriodDate IS NULL OR PeriodDate >= ?)",
                    u[0], submitBy, touch, touch, uploadUser, versionNo, u[1], u[2], u[3], openFrom);
            if (n > 0) {
                cells++;
            }
        }
        return cells;
    }

    private Map<String, LineHit> loadYieldLines(String uploadUser, String versionNo, String restrictPc) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT DISTINCT RowNo, PC, ProductFamily, PM, ProjectName, ProjectCode, BatchQty, LineType, "
                        + "ProcessStage, ProcessSub, Item FROM dbo.PP_Yield WHERE UploadUser=? AND VersionNo=?",
                uploadUser, versionNo);
        Map<String, LineHit> out = new LinkedHashMap<>();
        for (Map<String, Object> r : rows) {
            if (!PpPlanScope.pcMatches(restrictPc, r.get("PC")) && !str(r.get("PC")).isEmpty()) {
                continue;
            }
            String key = lineKey(str(r.get("PC")).isEmpty() ? restrictPc : str(r.get("PC")),
                    str(r.get("ProductFamily")), str(r.get("PM")), str(r.get("ProjectName")),
                    str(r.get("ProjectCode")), str(r.get("BatchQty")), str(r.get("LineType")),
                    str(r.get("ProcessStage")), str(r.get("Item")));
            out.putIfAbsent(key, new LineHit(intVal(r.get("RowNo")), str(r.get("PC")), str(r.get("Item")),
                    str(r.get("ProcessSub")), ""));
        }
        return out;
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

    /**
     * Excel 物理列号可能与库内 PeriodColNo 不一致；按周日期落到固定布局列号，与页面展示一致。
     */
    static int storedWeekColNo(PpPeriodHeader ph, PpVersionPeriodLayout.Context layout) {
        return storedWeekColNo(ph, layout, false);
    }

    static int storedWeekColNo(PpPeriodHeader ph, PpVersionPeriodLayout.Context layout, boolean yieldSheet) {
        if (ph == null || layout == null) {
            return ph == null ? -1 : ph.colNo;
        }
        if (yieldSheet && ph.periodDate != null && PpPeriodHeader.KIND_WEEK.equals(ph.kind)) {
            int yieldCanon = layout.resolveWeekColNoYield(ph.periodDate);
            if (yieldCanon > 0) {
                return yieldCanon;
            }
        }
        int canon = layout.resolveStoredCol(ph);
        return canon > 0 ? canon : ph.colNo;
    }

    enum WeekPatchOutcome {
        UNCHANGED, SKIP_CLOSED, PATCH
    }

    /**
     * 个人 Excel 回导：仅相对库里有变化的格；已关闭周（{@link PpWeekWindow#editableFrom} 之前）一律不落库。
     */
    static WeekPatchOutcome weekQtyPatchOutcome(PpPeriodHeader ph, java.time.LocalDate today, boolean formula,
                                                boolean noteChanged, BigDecimal excelQty, BigDecimal dbQty) {
        if (ph == null || !PpPeriodHeader.KIND_WEEK.equals(ph.kind)) {
            return WeekPatchOutcome.UNCHANGED;
        }
        if (formula && !noteChanged) {
            return WeekPatchOutcome.UNCHANGED;
        }
        if (!formula && sameQty(excelQty, dbQty) && !noteChanged) {
            return WeekPatchOutcome.UNCHANGED;
        }
        if (!PpWeekWindow.openForEdit(ph.periodDate, today)) {
            return WeekPatchOutcome.SKIP_CLOSED;
        }
        return WeekPatchOutcome.PATCH;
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

    private Map<String, LineHit> loadDetailLines(String uploadUser, String versionNo, String restrictPc) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT DISTINCT RowNo, PC, ProductFamily, PM, ProjectName, ProjectCode, BatchQty, LineType, "
                        + "ProcessStage, ProcessSub, PriorityLevel, Item FROM dbo.PP_ProdDetail "
                        + "WHERE UploadUser=? AND VersionNo=?",
                uploadUser, versionNo);
        Map<String, LineHit> out = new LinkedHashMap<>();
        for (Map<String, Object> r : rows) {
            if (!PpPlanScope.pcMatches(restrictPc, r.get("PC"))) {
                continue;
            }
            String key = lineKey(str(r.get("PC")), str(r.get("ProductFamily")), str(r.get("PM")),
                    str(r.get("ProjectName")), str(r.get("ProjectCode")), str(r.get("BatchQty")),
                    str(r.get("LineType")), str(r.get("ProcessStage")), str(r.get("Item")));
            out.putIfAbsent(key, new LineHit(intVal(r.get("RowNo")), str(r.get("PC")), str(r.get("Item")),
                    str(r.get("ProcessSub")), str(r.get("PriorityLevel"))));
        }
        return out;
    }

    private String detailLineKey(PpProdDemandImporter importer, FormulaEvaluator ev, PpSheetLayout layout,
                                 Row row, String item, String restrictPc) {
        String pc = importer.textPublic(row, layout.pcCol, ev);
        if (pc.isEmpty()) {
            pc = restrictPc;
        }
        return lineKey(pc,
                importer.textPublic(row, layout.productFamilyCol, ev),
                importer.textPublic(row, layout.pmCol, ev),
                importer.textPublic(row, layout.projectNameCol, ev),
                importer.textPublic(row, layout.projectCodeCol, ev),
                importer.textPublic(row, layout.batchQtyCol, ev),
                importer.textPublic(row, layout.lineTypeCol, ev),
                importer.textPublic(row, layout.processStageCol, ev),
                item);
    }

    private static String lineKey(String pc, String family, String pm, String project, String code,
                                  String factory, String line, String stage, String item) {
        return norm(pc) + "\u0001" + norm(family) + "\u0001" + norm(pm) + "\u0001" + norm(project) + "\u0001"
                + norm(code) + "\u0001" + norm(factory) + "\u0001" + norm(line) + "\u0001" + norm(stage)
                + "\u0001" + norm(item);
    }

    private static String norm(String s) {
        return s == null ? "" : s.trim().toLowerCase(java.util.Locale.ROOT).replaceAll("\\s+", " ");
    }

    private Map<Integer, DbRowScope> loadAllowedRows(String uploadUser, String versionNo, String restrictPc) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT DISTINCT RowNo, PC, Item, ProjectName FROM dbo.PP_ProdDetail "
                        + "WHERE UploadUser=? AND VersionNo=?",
                uploadUser, versionNo);
        Map<Integer, DbRowScope> out = new LinkedHashMap<>();
        for (Map<String, Object> r : rows) {
            if (!PpPlanScope.pcMatches(restrictPc, r.get("PC"))) {
                continue;
            }
            int rowNo = intVal(r.get("RowNo"));
            out.put(rowNo, new DbRowScope(str(r.get("PC")), str(r.get("Item")), str(r.get("ProjectName"))));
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
        PpVersionPeriodLayout.Context layout = PpVersionPeriodLayout.fromVersion(versionNo);
        PpPeriodHeader ph = null;
        for (PpPeriodHeader p : periods) {
            if (storedWeekColNo(p, layout) == periodColNo) {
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

    private static java.util.Map<String, java.util.Map<String, NewDetailRow>> groupFreshRows(
            List<NewDetailRow> fresh) {
        java.util.Map<String, java.util.Map<String, NewDetailRow>> groups = new java.util.LinkedHashMap<>();
        if (fresh == null) {
            return groups;
        }
        for (NewDetailRow neu : fresh) {
            if (neu == null || neu.meta == null) {
                continue;
            }
            String gk = PpDetailMerges.processKey(neu.meta) + "\u0001" + norm(str(neu.meta.get("ProcessSub")));
            java.util.Map<String, NewDetailRow> items = groups.computeIfAbsent(gk, k -> new java.util.LinkedHashMap<>());
            String ik = itemKey(neu.item);
            NewDetailRow prev = items.get(ik);
            if (prev == null || neu.cells.size() > prev.cells.size()) {
                items.put(ik, neu);
            }
        }
        return groups;
    }

    private static String itemKey(String item) {
        return norm(item);
    }

    private NewDetailRow readNewRow(PpProdDemandImporter importer, FormulaEvaluator ev, PpSheetLayout layout,
                                    Row row, String item, String restrictPc, List<PpPeriodHeader> periods,
                                    PpVersionPeriodLayout.Context periodLayout, List<String> errors, int rowIdx) {
        String excelPc = importer.textPublic(row, layout.pcCol, ev);
        String pcViolation = PpPlanScope.insertPcViolation(restrictPc, excelPc);
        if (pcViolation != null) {
            errors.add("第 " + (rowIdx + 1) + " 行：" + pcViolation);
            return null;
        }
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("JoinColA", importer.textPublic(row, layout.joinColStart, ev));
        meta.put("JoinColB", importer.textPublic(row, layout.joinColStart + 1, ev));
        meta.put("JoinColC", importer.textPublic(row, Math.min(layout.joinColStart + 2, layout.joinColEnd), ev));
        meta.put("JoinColD", importer.textPublic(row, layout.joinColEnd, ev));
        meta.put("PC", restrictPc);
        meta.put("ProductFamily", importer.textPublic(row, layout.productFamilyCol, ev));
        meta.put("PM", importer.textPublic(row, layout.pmCol, ev));
        meta.put("ProjectName", importer.textPublic(row, layout.projectNameCol, ev));
        meta.put("ProjectCode", importer.textPublic(row, layout.projectCodeCol, ev));
        meta.put("BatchQty", importer.textPublic(row, layout.batchQtyCol, ev));
        meta.put("LineType", importer.textPublic(row, layout.lineTypeCol, ev));
        meta.put("ProcessStage", importer.textPublic(row, layout.processStageCol, ev));
        meta.put("ProcessSub", importer.textPublic(row, layout.processSubCol, ev));
        meta.put("PriorityLevel", layout.priorityCol >= 0 ? importer.textPublic(row, layout.priorityCol, ev) : "");
        List<Object[]> cells = new ArrayList<>();
        java.time.LocalDate today = PpWeekWindow.today();
        for (PpPeriodHeader ph : periods) {
            if (!PpPeriodHeader.KIND_WEEK.equals(ph.kind)) {
                continue;
            }
            boolean formula = importer.isFormulaCellPublic(row, ph.colNo - 1);
            String note = PpDetailImportWeekCells.readNote(row, ph.colNo);
            boolean past = PpWeekWindow.isHistoricalWeek(ph.periodDate);
            boolean hasNote = note != null && !note.isBlank();
            BigDecimal qty;
            if (past || (formula && hasNote)) {
                qty = PpDetailImportWeekCells.readPastWeekQty(row, ph.colNo);
            } else {
                qty = PpDetailImportWeekCells.readFutureWeekQty(row, ph.colNo, formula, importer, ev);
            }
            if (formula && !past && !hasNote) {
                continue;
            }
            if (qty == null && !hasNote) {
                continue;
            }
            if (!PpWeekWindow.openForEdit(ph.periodDate, today)) {
                continue;
            }
            int storedCol = storedWeekColNo(ph, periodLayout);
            if (storedCol <= 0) {
                continue;
            }
            cells.add(new Object[] {storedCol, qty, note});
        }
        return new NewDetailRow(item, meta, cells);
    }

    private int nextRowNo(String uploadUser, String versionNo) {
        Integer max = jdbc.queryForObject(
                "SELECT MAX(RowNo) FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=?",
                Integer.class, uploadUser, versionNo);
        return (max == null ? 0 : max) + 1;
    }

    private static PpPeriodHeader firstOpenWeek(List<PpPeriodHeader> periods) {
        java.time.LocalDate today = PpWeekWindow.today();
        for (PpPeriodHeader ph : periods) {
            if (PpPeriodHeader.KIND_WEEK.equals(ph.kind) && PpWeekWindow.openForEdit(ph.periodDate, today)) {
                return ph;
            }
        }
        return periods.isEmpty() ? null : periods.get(0);
    }

    private static Integer hiddenRowNoOrNull(Row row, int hiddenBase) {
        if (hiddenBase < 0) {
            return null;
        }
        String t = cellText(row, hiddenBase);
        if (t == null || t.isEmpty()) {
            return null;
        }
        try {
            return Integer.parseInt(t.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static boolean sameName(String db, String excel) {
        String a = db == null ? "" : db.trim().toLowerCase(java.util.Locale.ROOT);
        String b = excel == null ? "" : excel.trim().toLowerCase(java.util.Locale.ROOT);
        return a.equals(b);
    }

    private static final class LineHit {
        final int rowNo;
        final String pc;
        final String item;
        String processSub;
        String priority;

        LineHit(int rowNo, String pc, String item, String processSub, String priority) {
            this.rowNo = rowNo;
            this.pc = pc;
            this.item = item;
            this.processSub = processSub;
            this.priority = priority;
        }
    }

    private static final class NewDetailRow {
        final String item;
        final Map<String, Object> meta;
        final List<Object[]> cells;

        NewDetailRow(String item, Map<String, Object> meta, List<Object[]> cells) {
            this.item = item;
            this.meta = meta;
            this.cells = cells;
        }
    }

    static final class DbRowScope {
        final String pc;
        final String item;
        final String project;

        DbRowScope(String pc, String item) {
            this(pc, item, "");
        }

        DbRowScope(String pc, String item, String project) {
            this.pc = pc;
            this.item = item;
            this.project = project == null ? "" : project;
        }
    }
}
