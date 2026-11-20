package com.pva.proddemand;

import com.pva.bottleneck.BnBulkInserter;
import com.pva.bottleneck.BnImportBatch;
import com.pva.excel.CellValues;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.CellValue;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStream;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class PpProdDemandImporter {

    private static final int NV = Types.NVARCHAR;
    private static final int DEC = Types.DECIMAL;
    private static final int INT = Types.INTEGER;
    private static final int TS = Types.TIMESTAMP;
    private static final int DT = Types.DATE;
    private static final int TINY = Types.TINYINT;

    /** 模版周期列一般不超过 130 列；避免 POI lastCellNum 虚高。 */
    private static final int MAX_PERIOD_SCAN_COL = 140;

    private static final int COL_PC = 4;
    private static final int COL_ITEM_BETA = 13;
    private static final int COL_JOIN_A = 0;
    private static final int COL_PRIORITY_DETAIL = 14;
    private static final int COL_ITEM_DETAIL = 15;
    private static final int COL_ITEM_YIELD = 13;

    private final JdbcTemplate jdbcTemplate;
    private MergeResolver mergeResolver;
    /** 合并回退只用于 PC~优先级元数据列，周期数量列禁止回退（避免读到其它 Item 行公式缓存 0）。 */
    private int mergeMetaColEnd0 = -1;

    public PpProdDemandImporter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Map<String, Object> importWorkbook(InputStream in, String uploadUser) throws Exception {
        return importWorkbook(in, uploadUser, null);
    }

    /**
     * 整本 Excel 可上传（总结/透视/项目类型等 sheet 保留在文件里即可）。
     * 入库只读「良率」「投产明细（填写）」两 sheet，逻辑与原先一致。
     *
     * @param versionNoOverride 非空时写入该 VersionNo（批量导入可指定）
     */
    public Map<String, Object> importWorkbook(InputStream in, String uploadUser, String versionNoOverride)
            throws Exception {
        byte[] raw = PpExportTemplateTrim.stripEmptyCells(in.readAllBytes());
        return importWorkbook(WorkbookFactory.create(new ByteArrayInputStream(raw)), uploadUser, versionNoOverride);
    }

    public Map<String, Object> importWorkbook(File file, String uploadUser) throws Exception {
        return importWorkbook(file, uploadUser, null);
    }

    public Map<String, Object> importWorkbook(File file, String uploadUser, String versionNoOverride)
            throws Exception {
        byte[] raw = PpExportTemplateTrim.stripEmptyCells(com.pva.excel.PvaExcelBytes.loadExcelBytes(file.toPath()));
        return importWorkbook(WorkbookFactory.create(new ByteArrayInputStream(raw)), uploadUser, versionNoOverride);
    }

    private Map<String, Object> importWorkbook(Workbook wb, String uploadUser) throws Exception {
        return importWorkbook(wb, uploadUser, null);
    }

    private Map<String, Object> importWorkbook(Workbook wb, String uploadUser, String versionNoOverride)
            throws Exception {
        long t0 = System.currentTimeMillis();
        try {
            FormulaEvaluator ev = wb.getCreationHelper().createFormulaEvaluator();
            ev.setIgnoreMissingWorkbooks(true);

            Sheet yield = findSheet(wb, "良率", null);
            Sheet detail = findSheet(wb, "投产明细", "填写");
            if (yield == null) {
                throw new IllegalArgumentException("未找到 Sheet「良率」");
            }
            if (detail == null) {
                throw new IllegalArgumentException("未找到 Sheet「投产明细（填写）」");
            }

            PpImportSheetPrep.prepareImportSheets(yield, detail);
            PpFactoryField.ensureTextColumns(jdbcTemplate);

            LocalDateTime now = LocalDateTime.now(java.time.ZoneId.of("Asia/Shanghai"));
            String versionNo = versionNoOverride != null && !versionNoOverride.trim().isEmpty()
                    ? versionNoOverride.trim()
                    : PpUploadVersion.from(now);
            // 截断到秒，避免 SQL Server DATETIME 纳秒精度被 BulkCopy 拒绝
            Timestamp uploadTime = new Timestamp(now.toEpochSecond(
                    java.time.ZoneOffset.ofHours(8)) * 1000L);
            long batchId = BnImportBatch.newBatchId();

            purgeVersion(uploadUser, versionNo);
            long tParseStart = System.currentTimeMillis();

            int yieldRows = importYield(yield, uploadUser, versionNo, uploadTime, batchId, ev);
            int detailRows = importDetail(detail, uploadUser, versionNo, uploadTime, batchId, ev);
            int betaRows = importProjectSheets(wb, uploadUser, versionNo, uploadTime, batchId, ev);

            long elapsedMs = System.currentTimeMillis() - t0;
            long writeMs = System.currentTimeMillis() - tParseStart;

            Map<String, Object> out = new LinkedHashMap<>();
            out.put("versionNo", versionNo);
            out.put("uploadTime", uploadTime.toString());
            out.put("PP_Yield", yieldRows);
            out.put("PP_ProdDetail", detailRows);
            out.put("PP_BetaRamp", betaRows);
            out.put("importedSheets", java.util.Arrays.asList("良率", "投产明细（填写）"));
            out.put("note", "整本可上传；仅良率、投产明细（填写）写入数据库，其它 sheet 不解析");
            out.put("elapsedMs", elapsedMs);
            out.put("writeMs", writeMs);
            return out;
        } finally {
            wb.close();
        }
    }

    /** 全量上传：只替换本上传账号该版本的良率 + 投产明细；其它 sheet 不入库。 */
    private void purgeVersion(String user, String versionNo) {
        if (versionNo == null || versionNo.trim().isEmpty()) {
            return;
        }
        String ver = versionNo.trim();
        String u = user == null ? "" : user.trim();
        if (u.isEmpty()) {
            jdbcTemplate.update("DELETE FROM dbo.PP_Yield WHERE VersionNo=?", ver);
            jdbcTemplate.update("DELETE FROM dbo.PP_ProdDetail WHERE VersionNo=?", ver);
            jdbcTemplate.update("DELETE FROM dbo.PP_BetaRamp WHERE VersionNo=?", ver);
        } else {
            jdbcTemplate.update("DELETE FROM dbo.PP_Yield WHERE UploadUser=? AND VersionNo=?", u, ver);
            jdbcTemplate.update("DELETE FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=?", u, ver);
            jdbcTemplate.update("DELETE FROM dbo.PP_BetaRamp WHERE UploadUser=? AND VersionNo=?", u, ver);
        }
    }

    /** 识别"项目类型" Sheet：第 1 行 N 列(0-based 13)为 Item，且不是良率/投产明细/总结/投产汇总等。 */
    private static List<Sheet> detectProjectSheets(Workbook wb) {
        List<Sheet> list = new ArrayList<>();
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            String name = wb.getSheetName(i);
            if (name == null || isExcludedSheet(name)) {
                continue;
            }
            Sheet sheet = wb.getSheetAt(i);
            Row header = sheet.getRow(0);
            if (header == null) {
                continue;
            }
            int itemCol = findColumn(header, "Item", -1);
            if (itemCol >= 10 && itemCol <= 16) {
                list.add(sheet);
            }
        }
        return list;
    }

    private static boolean isExcludedSheet(String name) {
        String n = name.trim();
        return n.contains("良率")
                || n.contains("投产明细")
                || n.contains("总结")
                || n.contains("投产汇总")
                || n.contains("项目投产汇总")
                || n.contains("参考代码")
                || n.toLowerCase().startsWith("sheet")
                || n.toLowerCase().contains("moduleoutput");
    }

    private static String cleanProjectType(String sheetName) {
        if (sheetName == null) {
            return "Unknown";
        }
        String n = sheetName.trim()
                .replace("项目", "")
                .replace("投产", "投产")
                .replaceAll("\\s+", "");
        return n.isEmpty() ? sheetName.trim() : n;
    }

    /**
     * Beta~Ramp 等项目类型 sheet 全量入库：逐个 sheet 写入 PP_BetaRamp。
     * 没有这类 sheet 时返回 0，不算失败。
     */
    private int importProjectSheets(Workbook wb, String user, String versionNo, Timestamp uploadTime, long batchId,
                                    FormulaEvaluator ev) {
        List<Sheet> sheets = detectProjectSheets(wb);
        int total = 0;
        for (Sheet sheet : sheets) {
            String projectType = cleanProjectType(sheet.getSheetName());
            total += importProjectSheet(sheet, projectType, user, versionNo, uploadTime, batchId, ev);
        }
        return total;
    }

    private int importProjectSheet(Sheet sheet, String projectType, String user, String versionNo,
                                    Timestamp uploadTime, long batchId, FormulaEvaluator ev) {
        Row header = sheet.getRow(0);
        if (header == null) {
            throw new IllegalArgumentException(projectType + "：第 1 行表头为空");
        }
        PpSheetLayout layout = PpSheetLayout.forBetaHeader(header);
        PpImportSheetPrep.prepareDataSheet(sheet, 0, 1, layout);
        this.mergeResolver = null;
        List<PpPeriodHeader> periods = PpPeriodHeader.listImportWeeks(sheet, 1, layout.itemCol + 1);
        if (periods.isEmpty()) {
            throw new IllegalArgumentException(projectType + "：Item 后未识别到日期或年度 Total 列");
        }
        BnBulkInserter bulk = BnImportBatch.bulk(jdbcTemplate, "PP_BetaRamp",
                new String[]{"VersionNo", "UploadUser", "UploadTime", "ProjectType", "RowNo", "Item", "ItemSort",
                        "PC", "ProductFamily", "PM", "ProjectName", "ProjectCode", "BatchQty", "LineType",
                        "ProcessStage", "ProcessSub", "PeriodColNo", "PeriodKind", "PeriodLabel", "PeriodDate",
                        "QtyValue"},
                BnBulkInserter.mix(NV, NV, TS, NV, INT, NV, TINY, NV, NV, NV, NV, NV, NV, NV, NV, NV, INT, NV, NV,
                        DT, DEC),
                batchId);

        int written = 0;
        int rowNo = 0;
        int lastRow = effectiveLastRow(sheet, layout);
        for (int r = 1; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            if (row.getZeroHeight()) {
                row.setZeroHeight(false);
            }
            String item = text(row, layout.itemCol, ev);
            if (item.isEmpty() && isRowBlank(row, layout.blankScanFromCol0(), layout.blankScanToCol0(), ev)) {
                continue;
            }
            rowNo++;
            int itemSort = itemSort(item);
            String pc = text(row, layout.pcCol, ev);
            String productFamily = text(row, layout.productFamilyCol, ev);
            String pm = text(row, layout.pmCol, ev);
            String projectName = text(row, layout.projectNameCol, ev);
            String projectCode = text(row, layout.projectCodeCol, ev);
            String batchQty = text(row, layout.batchQtyCol, ev);
            String lineType = text(row, layout.lineTypeCol, ev);
            String processStage = text(row, layout.processStageCol, ev);
            String processSub = text(row, layout.processSubCol, ev);

            int rowCells = 0;
            for (PpPeriodHeader ph : periods) {
                if (isFormulaCell(row, ph.colNo - 1)) {
                    continue;
                }
                BigDecimal qty = decimal(row, ph.colNo - 1, ev);
                if (!shouldPersistPeriod(qty)) {
                    continue;
                }
                bulk.add(versionNo, user, uploadTime, projectType, rowNo, item, itemSort, pc, productFamily, pm,
                        projectName, projectCode, batchQty, lineType, processStage, processSub, ph.colNo, ph.kind,
                        ph.label, ph.periodDate == null ? null : java.sql.Date.valueOf(ph.periodDate), qty);
                written++;
                rowCells++;
            }
            // 全空行也要保留一条记录，保证导出时行不丢
            if (rowCells == 0 && !periods.isEmpty()) {
                PpPeriodHeader ph0 = periods.get(0);
                bulk.add(versionNo, user, uploadTime, projectType, rowNo, item, itemSort, pc, productFamily, pm,
                        projectName, projectCode, batchQty, lineType, processStage, processSub, ph0.colNo, ph0.kind,
                        ph0.label, ph0.periodDate == null ? null : java.sql.Date.valueOf(ph0.periodDate), null);
                written++;
            }
        }
        bulk.finish();
        return written;
    }

    private int importYield(Sheet sheet, String user, String versionNo, Timestamp uploadTime, long batchId,
                            FormulaEvaluator ev) {
        int headerRow1 = PpSheetHeaderProbe.findYieldHeaderRow1(sheet);
        Row header = sheet.getRow(headerRow1 - 1);
        if (header == null) {
            throw new IllegalArgumentException("良率：第 " + headerRow1 + " 行表头为空");
        }
        int dataStartRow0 = headerRow1;
        PpSheetLayout layout = PpSheetLayout.forYieldOrDetailHeader(header);
        PpImportSheetPrep.prepareDataSheet(sheet, headerRow1 - 1, dataStartRow0, layout);
        this.mergeResolver = null;
        List<PpPeriodHeader> periods = PpPeriodHeader.listImportWeeks(sheet, headerRow1, layout.itemCol + 2);
        if (periods.isEmpty()) {
            throw new IllegalArgumentException("良率：第 " + headerRow1 + " 行 Item/AVG 后未识别到周日期列");
        }
        BnBulkInserter bulk = BnImportBatch.bulk(jdbcTemplate, "PP_Yield",
                new String[]{"VersionNo", "UploadUser", "UploadTime", "RowNo", "JoinColA", "JoinColB", "JoinColC",
                        "JoinColD", "PC", "ProductFamily", "PM", "ProjectName", "ProjectCode", "BatchQty", "LineType",
                        "ProcessStage", "ProcessSub", "Item", "PeriodColNo", "PeriodKind", "PeriodLabel", "PeriodDate",
                        "YieldValue"},
                BnBulkInserter.mix(NV, NV, TS, INT, NV, NV, NV, NV, NV, NV, NV, NV, NV, NV, NV, NV, NV, NV, INT, NV,
                        NV, DT, DEC),
                batchId);

        int written = 0;
        int rowNo = 0;
        int lastRow = effectiveLastRow(sheet, layout);
        for (int r = dataStartRow0; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            if (row.getZeroHeight()) {
                row.setZeroHeight(false);
            }
            String item = text(row, layout.itemCol, ev);
            if (item.isEmpty() && isRowBlank(row, layout.blankScanFromCol0(), layout.blankScanToCol0(), ev)) {
                continue;
            }
            rowNo++;
            written += bulkRowYield(bulk, row, rowNo, user, versionNo, uploadTime, layout, periods, ev);
        }
        bulk.finish();
        return written;
    }

    private int bulkRowYield(BnBulkInserter bulk, Row row, int rowNo, String user, String versionNo,
                             Timestamp uploadTime, PpSheetLayout layout, List<PpPeriodHeader> periods,
                             FormulaEvaluator ev) {
        String joinA = joinCol(row, layout, 0, ev);
        String joinB = joinCol(row, layout, 1, ev);
        String joinC = joinCol(row, layout, 2, ev);
        String joinD = joinCol(row, layout, 3, ev);
        String pc = text(row, layout.pcCol, ev);
        String productFamily = text(row, layout.productFamilyCol, ev);
        String pm = text(row, layout.pmCol, ev);
        String projectName = text(row, layout.projectNameCol, ev);
        String projectCode = text(row, layout.projectCodeCol, ev);
        String batchQty = text(row, layout.batchQtyCol, ev);
        String lineType = text(row, layout.lineTypeCol, ev);
        String processStage = text(row, layout.processStageCol, ev);
        String processSub = text(row, layout.processSubCol, ev);
        String item = text(row, layout.itemCol, ev);
        int n = 0;
        PpVersionPeriodLayout.Context periodLayout = PpVersionPeriodLayout.fromVersion(versionNo);
        for (PpPeriodHeader ph : periods) {
            if (isFormulaCell(row, ph.colNo - 1)) {
                continue;
            }
            BigDecimal y = decimal(row, ph.colNo - 1, ev);
            if (!shouldPersistPeriod(y)) {
                continue;
            }
            int storeCol = periodLayout.resolveStoredCol(ph);
            bulk.add(versionNo, user, uploadTime, rowNo, joinA, joinB, joinC, joinD, pc, productFamily, pm,
                    projectName, projectCode, batchQty, lineType, processStage, processSub, item, storeCol, ph.kind,
                    ph.label, ph.periodDate == null ? null : java.sql.Date.valueOf(ph.periodDate), y);
            n++;
        }
        if (n == 0 && !periods.isEmpty()) {
            PpPeriodHeader ph0 = periods.get(0);
            bulk.add(versionNo, user, uploadTime, rowNo, joinA, joinB, joinC, joinD, pc, productFamily, pm,
                    projectName, projectCode, batchQty, lineType, processStage, processSub, item, ph0.colNo, ph0.kind,
                    ph0.label, ph0.periodDate == null ? null : java.sql.Date.valueOf(ph0.periodDate), null);
            n++;
        }
        return n;
    }

    private int importDetail(Sheet sheet, String user, String versionNo, Timestamp uploadTime, long batchId,
                             FormulaEvaluator ev) {
        int headerRow1 = PpSheetHeaderProbe.findDetailHeaderRow1(sheet);
        Row header = sheet.getRow(headerRow1 - 1);
        if (header == null) {
            throw new IllegalArgumentException("投产明细（填写）：第 " + headerRow1 + " 行表头为空");
        }
        int dataStartRow0 = headerRow1;
        PpSheetLayout layout = PpSheetLayout.forYieldOrDetailHeader(header);
        PpImportSheetPrep.prepareDataSheet(sheet, headerRow1 - 1, dataStartRow0, layout);
        this.mergeResolver = new MergeResolver(sheet);
        this.mergeMetaColEnd0 = layout.metaMergeColEnd0();
        List<PpPeriodHeader> periods = PpPeriodHeader.listImportWeeks(sheet, headerRow1, layout.itemCol + 1);
        if (periods.isEmpty()) {
            throw new IllegalArgumentException("投产明细（填写）：第 " + headerRow1 + " 行 Item 后未识别到周日期列");
        }
        PpDetailNotes.ensureColumn(jdbcTemplate);
        BnBulkInserter bulk = BnImportBatch.bulk(jdbcTemplate, "PP_ProdDetail",
                new String[]{"VersionNo", "UploadUser", "UploadTime", "RowNo", "JoinColA", "JoinColB", "JoinColC",
                        "JoinColD", "PC", "ProductFamily", "PM", "ProjectName", "ProjectCode", "BatchQty", "LineType",
                        "ProcessStage", "ProcessSub", "PriorityLevel", "Item", "PeriodColNo", "PeriodKind",
                        "PeriodLabel", "PeriodDate", "QtyValue", "NoteText"},
                BnBulkInserter.mix(NV, NV, TS, INT, NV, NV, NV, NV, NV, NV, NV, NV, NV, NV, NV, NV, NV, NV, NV, INT,
                        NV, NV, DT, DEC, NV),
                batchId);

        int written = 0;
        int rowNo = 0;
        Map<String, Object> metaCarry = PpDetailMetaCarry.newCarryState();
        int lastRow = Math.min(effectiveLastRow(sheet, layout),
                PpDetailImportBounds.lastImportableRow0(sheet, layout, dataStartRow0));
        for (int r = dataStartRow0; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            if (row.getZeroHeight()) {
                row.setZeroHeight(false);
            }
            if (PpDetailImportBounds.isFooterMarkerRow(row, layout)) {
                break;
            }
            if (PpDetailImportBounds.isPeriodOnlyFooterRow(row, layout, periods, this, ev)) {
                break;
            }
            String pc = PpDetailMetaCarry.fillField(metaCarry, "PC", text(row, layout.pcCol, ev));
            if (pc.isEmpty()) {
                break;
            }
            String item = text(row, layout.itemCol, ev);
            if (item.isEmpty() && isRowBlank(row, layout.blankScanFromCol0(), layout.blankScanToCol0(), ev)) {
                continue;
            }
            if (!PpDetailImportBounds.isKnownDetailItem(item)) {
                continue;
            }
            rowNo++;
            String joinA = joinCol(row, layout, 0, ev);
            String joinB = joinCol(row, layout, 1, ev);
            String joinC = joinCol(row, layout, 2, ev);
            String joinD = joinCol(row, layout, 3, ev);
            String productFamily = PpDetailMetaCarry.fillField(metaCarry, "ProductFamily",
                    text(row, layout.productFamilyCol, ev));
            String pm = PpDetailMetaCarry.fillField(metaCarry, "PM", text(row, layout.pmCol, ev));
            String projectName = PpDetailMetaCarry.fillField(metaCarry, "ProjectName",
                    text(row, layout.projectNameCol, ev));
            String projectCode = PpDetailMetaCarry.fillField(metaCarry, "ProjectCode",
                    text(row, layout.projectCodeCol, ev));
            String batchQty = textTrioScoped(row, layout.batchQtyCol, ev, layout);
            String lineType = textTrioScoped(row, layout.lineTypeCol, ev, layout);
            String processStage = textTrioScoped(row, layout.processStageCol, ev, layout);
            String processSub = PpDetailProcessSub.readImport(item, textOwnCell(row, layout.processSubCol, ev));
            String priority = layout.priorityCol >= 0
                    ? PpDetailMetaCarry.fillField(metaCarry, "PriorityLevel", text(row, layout.priorityCol, ev))
                    : "";
            int rowCells = 0;
            PpVersionPeriodLayout.Context periodLayout = PpVersionPeriodLayout.fromVersion(versionNo);
            for (PpPeriodHeader ph : periods) {
                String note = PpDetailImportWeekCells.readNote(row, ph.colNo);
                boolean formula = isFormulaCell(row, ph.colNo - 1);
                LocalDate wd = ph.periodDate;
                // 历史边界按版本算：上传周周一所在的 1/8/15/22 周锚点（含）之前都算历史
                boolean past = PpAchievementQuery.isHistoricalForVersion(wd, versionNo);
                BigDecimal qty;
                boolean shouldStore;
                boolean hasNote = note != null && !note.isBlank();
                if (past) {
                    // 规则：当前日期之前 —— 无论公式还是手填值，一律把「实际值」入库（公式取缓存结果）。
                    qty = PpDetailImportWeekCells.readPastWeekQty(row, ph.colNo);
                    // 过去周除非真的空，否则都存（含 0）。
                    shouldStore = qty != null || hasNote;
                } else if (hasNote) {
                    // 未来 + 有批注：按实际值入库
                    qty = PpDetailImportWeekCells.readPastWeekQty(row, ph.colNo);
                    shouldStore = qty != null || hasNote;
                } else if (formula) {
                    // 未来 + 公式 + 无批注：不入库，导出时按逻辑重新写公式
                    continue;
                } else if (isPlanOrRealInputItem(item)) {
                    // 未来 + 手填 + Plan/Real Input：入库
                    qty = PpDetailImportWeekCells.readPastWeekQty(row, ph.colNo);
                    if (qty == null) {
                        continue;
                    }
                    shouldStore = true;
                } else {
                    // 未来 Plan Output 等：交给导出公式
                    continue;
                }
                if (!shouldStore) {
                    continue;
                }
                int storeCol = PpDetailImportWeekCells.storedPeriodColNo(periodLayout, ph);
                bulk.add(versionNo, user, uploadTime, rowNo, joinA, joinB, joinC, joinD, pc, productFamily, pm,
                        projectName, projectCode, batchQty, lineType, processStage, processSub, priority, item,
                        storeCol, ph.kind, PpDetailImportWeekCells.periodLabel(ph),
                        ph.periodDate == null ? null : java.sql.Date.valueOf(ph.periodDate), qty, note);
                written++;
                rowCells++;
            }
            if (rowCells == 0 && !periods.isEmpty()) {
                PpPeriodHeader anchor = periods.get(0);
                int storeCol = PpDetailImportWeekCells.storedPeriodColNo(periodLayout, anchor);
                bulk.add(versionNo, user, uploadTime, rowNo, joinA, joinB, joinC, joinD, pc, productFamily, pm,
                        projectName, projectCode, batchQty, lineType, processStage, processSub, priority, item,
                        storeCol, anchor.kind, PpDetailImportWeekCells.periodLabel(anchor),
                        anchor.periodDate == null ? null : java.sql.Date.valueOf(anchor.periodDate), null, null);
                written++;
            }
        }
        bulk.finish();
        return written;
    }

    private static boolean shouldPersistPeriod(BigDecimal value) {
        return value != null;
    }

    /** 公式/SUM 算的 0、空格子 0 不入库；未来周 0 必须有批注；过去 Real Input 手填 0 仍保存。 */
    private static boolean shouldStoreQty(BigDecimal qty, String note, boolean formula, String item,
                                          String processStage, boolean futureWeek, boolean pastWeek) {
        if (note != null && !note.isBlank()) {
            return true;
        }
        if (qty == null) {
            return false;
        }
        if (qty.signum() == 0) {
            if (formula && pastWeek) {
                return true;
            }
            if (formula) {
                return false;
            }
            if (futureWeek) {
                return false;
            }
            return isFutureManualItem(item, processStage) || isRealInputItem(item);
        }
        return true;
    }

    /** 历史周数量：公式取文件内缓存结果，数值取格子值。 */
    private static BigDecimal pastWeekQtyFromCell(Row row, int col0) {
        return PpDetailImportWeekCells.readPastWeekQty(row, col0 + 1);
    }

    private static boolean isRealInputItem(String item) {
        String t = item == null ? "" : item.trim().toLowerCase(java.util.Locale.ROOT);
        return t.contains("real") && t.contains("input");
    }

    /** 周期格为公式时不落数量，导出再写回公式。批注单独保存。 */
    static boolean isFormulaCell(Row row, int col0) {
        if (row == null || col0 < 0) {
            return false;
        }
        Cell cell = row.getCell(col0);
        if (cell == null) {
            return false;
        }
        if (cell.getCellType() == CellType.FORMULA) {
            return true;
        }
        if (cell instanceof org.apache.poi.xssf.usermodel.XSSFCell) {
            org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCell ct =
                    ((org.apache.poi.xssf.usermodel.XSSFCell) cell).getCTCell();
            return ct != null && ct.isSetF();
        }
        return false;
    }

    /** Plan Input / Real Input（含 Module 手填 PI）；未来无批注时只这类非公式格入库。 */
    private static boolean isPlanOrRealInputItem(String item) {
        String t = item == null ? "" : item.trim().toLowerCase(java.util.Locale.ROOT);
        if (t.contains("plan") && t.contains("output")) {
            return false;
        }
        boolean isPI = t.contains("plan") && t.contains("input");
        boolean isRI = t.contains("real") && t.contains("input");
        return isPI || isRI;
    }

    /** 未来周可手填 0：光学 PI/RI、Module RI（历史 Real Input 手填 0 另见 {@link #isRealInputItem}）。 */
    private static boolean isFutureManualItem(String item, String processStage) {
        if (!isPlanOrRealInputItem(item)) {
            return false;
        }
        String t = item == null ? "" : item.trim().toLowerCase(java.util.Locale.ROOT);
        boolean isPI = t.contains("plan") && t.contains("input");
        boolean isRI = t.contains("real") && t.contains("input");
        String p = processStage == null ? "" : processStage.trim().toLowerCase(java.util.Locale.ROOT);
        boolean isOptical = p.contains("光学") || p.contains("opt");
        boolean isModule = p.contains("模块") || p.contains("mod");
        if (isOptical) {
            return isPI || isRI;
        }
        if (isModule) {
            return isRI;
        }
        return isPI || isRI;
    }

    /** 指定列范围内全空才算空行（Item 可空，但有 PC/项目名等就算有数据）。 */
    private boolean isRowBlank(Row row, int fromCol0, int toCol0, FormulaEvaluator ev) {
        for (int c = fromCol0; c <= toCol0; c++) {
            if (!text(row, c, ev).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /** 扫项目区任一非空即算有数据，避免漏掉筛选隐藏行。 */
    private int effectiveLastRow(Sheet sheet, PpSheetLayout layout) {
        int poiLast = sheet.getLastRowNum();
        int scan = Math.min(poiLast, 8000);
        int from = layout.blankScanFromCol0();
        int to = Math.max(layout.itemCol, layout.blankScanToCol0());
        for (int r = scan; r >= 0; r--) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = from; c <= to; c++) {
                if (!text(row, c, null).isEmpty()) {
                    return r;
                }
            }
        }
        return poiLast;
    }

    private static String joinCol(Row row, PpSheetLayout layout, int offsetInJoin, FormulaEvaluator ev) {
        int col = layout.joinColStart + offsetInJoin;
        if (col > layout.joinColEnd) {
            return "";
        }
        return textStatic(row, col, ev);
    }

    private static String textStatic(Row row, int col0, FormulaEvaluator ev) {
        if (row == null) {
            return "";
        }
        Cell cell = row.getCell(col0);
        if (cell == null) {
            return "";
        }
        if (ev != null && cell.getCellType() == CellType.FORMULA) {
            try {
                CellValue cv = ev.evaluate(cell);
                if (cv != null) {
                    if (cv.getCellType() == CellType.NUMERIC) {
                        return BigDecimal.valueOf(cv.getNumberValue()).stripTrailingZeros().toPlainString();
                    }
                    if (cv.getCellType() == CellType.STRING) {
                        return cv.getStringValue() == null ? "" : cv.getStringValue().trim();
                    }
                }
            } catch (RuntimeException ignored) {
                // fall through
            }
        }
        return CellValues.rawCellText(cell).trim();
    }

    private static int findColumn(Row header, String name, int fallback) {
        int limit = Math.min(header.getLastCellNum(), MAX_PERIOD_SCAN_COL);
        for (int c = 0; c < limit; c++) {
            Cell cell = header.getCell(c);
            String t = cell == null ? "" : CellValues.rawCellText(cell).trim();
            if (name.equalsIgnoreCase(t)) {
                return c;
            }
        }
        return fallback;
    }

    private static Sheet findSheet(Workbook wb, String mustContain, String alsoContain) {
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            String name = wb.getSheetName(i);
            if (name == null) {
                continue;
            }
            if (!name.contains(mustContain)) {
                continue;
            }
            if (alsoContain != null && !name.contains(alsoContain)) {
                continue;
            }
            return wb.getSheetAt(i);
        }
        return null;
    }

    private static int itemSort(String item) {
        if ("Plan Input".equalsIgnoreCase(item.trim())) {
            return 1;
        }
        if ("Real Input".equalsIgnoreCase(item.trim())) {
            return 2;
        }
        return 99;
    }

    /** 制程周期列不读合并回退，只读本行格（仅 Plan Output 行有值）。 */
    private String textOwnCell(Row row, int col0, FormulaEvaluator ev) {
        if (row == null) {
            return "";
        }
        Cell cell = row.getCell(col0);
        if (cell == null || cell.getCellType() == CellType.BLANK) {
            return "";
        }
        if (ev != null && cell.getCellType() == CellType.FORMULA) {
            try {
                CellValue cv = ev.evaluate(cell);
                if (cv != null && cv.getCellType() == CellType.NUMERIC) {
                    return BigDecimal.valueOf(cv.getNumberValue()).stripTrailingZeros().toPlainString();
                }
            } catch (RuntimeException ignored) {
                // fall through
            }
        }
        return CellValues.rawCellText(cell).trim();
    }

    /** 厂区/线别/制程：合并区不得超过 3 行，避免跨组继承 1000/5000。 */
    private String textTrioScoped(Row row, int col0, FormulaEvaluator ev, PpSheetLayout layout) {
        int maxRows = (col0 == layout.batchQtyCol || col0 == layout.lineTypeCol || col0 == layout.processStageCol)
                ? 3 : -1;
        return text(row, col0, ev, maxRows);
    }

    private String text(Row row, int col0, FormulaEvaluator ev) {
        return text(row, col0, ev, -1);
    }

    private String text(Row row, int col0, FormulaEvaluator ev, int maxMergeRows) {
        Cell cell = resolveCell(row, col0, maxMergeRows);
        if (cell == null) {
            return "";
        }
        if (ev != null && cell.getCellType() == CellType.FORMULA) {
            try {
                CellValue cv = ev.evaluate(cell);
                if (cv != null) {
                    if (cv.getCellType() == CellType.NUMERIC) {
                        return BigDecimal.valueOf(cv.getNumberValue()).stripTrailingZeros().toPlainString();
                    }
                    if (cv.getCellType() == CellType.STRING) {
                        return cv.getStringValue() == null ? "" : cv.getStringValue().trim();
                    }
                }
            } catch (RuntimeException ignored) {
                // fall through
            }
        }
        return CellValues.rawCellText(cell).trim();
    }

    private BigDecimal decimal(Row row, int col0, FormulaEvaluator ev) {
        Cell cell = resolveCell(row, col0);
        if (cell == null) {
            return null;
        }
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA) {
            return null;
        }
        if (type == CellType.NUMERIC) {
            double n = cell.getNumericCellValue();
            // 数量格若被套成日期格式，200 会显示成 1900/7/18。年份还在 1980 以前的按数量读。
            if (!DateUtil.isCellDateFormatted(cell) || n < 29220d) {
                return BigDecimal.valueOf(n);
            }
        }
        String t = CellValues.rawCellText(cell).trim();
        if (t.isEmpty() || "-".equals(t)) {
            return null;
        }
        try {
            return new BigDecimal(t.replace(",", ""));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /** 合并单元格：空格回退到合并区左上角取值（PC 提交回导等场景仍可用）。 */
    private Cell resolveCell(Row row, int col0) {
        return resolveCell(row, col0, -1);
    }

    private Cell resolveCell(Row row, int col0, int maxMergeRows) {
        if (row == null) {
            return null;
        }
        Cell cell = row.getCell(col0);
        if (cell != null && cell.getCellType() != CellType.BLANK) {
            if (cell.getCellType() == CellType.STRING && cell.getStringCellValue().trim().isEmpty()) {
                // 合并区非首行常为空串，继续回退到 merge 左上角
            } else {
                return cell;
            }
        }
        if (mergeResolver != null && col0 <= mergeMetaColEnd0) {
            Cell merged = mergeResolver.resolve(row, col0, maxMergeRows);
            if (merged != null) {
                return merged;
            }
        }
        return cell;
    }

    /** 缓存 Sheet 的合并区域，空格回退到左上角。 */
    private static final class MergeResolver {
        private final java.util.Map<Long, Cell> cache = new java.util.HashMap<>();
        private final java.util.Map<Long, Integer> mergeRows = new java.util.HashMap<>();

        MergeResolver(Sheet sheet) {
            for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
                org.apache.poi.ss.util.CellRangeAddress region = sheet.getMergedRegion(i);
                int topRow = region.getFirstRow();
                int topCol = region.getFirstColumn();
                Row topRowObj = sheet.getRow(topRow);
                Cell topCell = topRowObj == null ? null : topRowObj.getCell(topCol);
                if (topCell == null) {
                    continue;
                }
                int height = region.getLastRow() - region.getFirstRow() + 1;
                for (int r = region.getFirstRow(); r <= region.getLastRow(); r++) {
                    for (int c = region.getFirstColumn(); c <= region.getLastColumn(); c++) {
                        long k = key(r, c);
                        cache.put(k, topCell);
                        mergeRows.put(k, height);
                    }
                }
            }
        }

        Cell resolve(Row row, int col0) {
            return resolve(row, col0, -1);
        }

        Cell resolve(Row row, int col0, int maxMergeRows) {
            if (row == null) {
                return null;
            }
            long k = key(row.getRowNum(), col0);
            Integer h = mergeRows.get(k);
            if (maxMergeRows > 0 && h != null && h > maxMergeRows) {
                return row.getCell(col0);
            }
            return cache.get(k);
        }

        private static long key(int row, int col) {
            return ((long) row << 20) | col;
        }
    }

    /** 供 PC 提交回导：解析合并单元格。 */
    public void bindMergeResolver(Sheet sheet) {
        this.mergeResolver = sheet == null ? null : new MergeResolver(sheet);
    }

    public int findColumnPublic(Row header, String name, int fallback) {
        return findColumn(header, name, fallback);
    }

    public List<PpPeriodHeader> readPeriodsPublic(Sheet sheet, int headerRow1, int startCol0) {
        return PpPeriodHeader.listImportWeeks(sheet, headerRow1, startCol0);
    }

    public List<PpPeriodHeader> readPeriodsPublic(Row header, int startCol0) {
        return PpPeriodHeader.listImportWeeks(header, startCol0);
    }

    public String textPublic(Row row, int col0, FormulaEvaluator ev) {
        return text(row, col0, ev);
    }

    public BigDecimal decimalPublic(Row row, int col0, FormulaEvaluator ev) {
        return decimal(row, col0, ev);
    }

    public boolean isFormulaCellPublic(Row row, int col0) {
        return isFormulaCell(row, col0);
    }

    public boolean isRowBlankPublic(Row row, int fromCol0, int toCol0, FormulaEvaluator ev) {
        return isRowBlank(row, fromCol0, toCol0, ev);
    }
}
