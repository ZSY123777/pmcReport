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

import java.io.File;
import java.io.InputStream;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.sql.Types;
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

    public PpProdDemandImporter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Map<String, Object> importWorkbook(InputStream in, String uploadUser) throws Exception {
        return importWorkbook(WorkbookFactory.create(in), uploadUser);
    }

    public Map<String, Object> importWorkbook(File file, String uploadUser) throws Exception {
        return importWorkbook(WorkbookFactory.create(file), uploadUser);
    }

    private Map<String, Object> importWorkbook(Workbook wb, String uploadUser) throws Exception {
        long t0 = System.currentTimeMillis();
        try {
            FormulaEvaluator ev = wb.getCreationHelper().createFormulaEvaluator();
            ev.setIgnoreMissingWorkbooks(true);

            List<Sheet> projectSheets = detectProjectSheets(wb);
            Sheet yield = findSheet(wb, "良率", null);
            Sheet detail = findSheet(wb, "投产明细", "填写");
            if (projectSheets.isEmpty()) {
                throw new IllegalArgumentException("未识别到任何项目类型 Sheet（表头第 1 行 N 列需为 Item）");
            }
            if (yield == null) {
                throw new IllegalArgumentException("未找到 Sheet「良率」");
            }
            if (detail == null) {
                throw new IllegalArgumentException("未找到 Sheet「投产明细（填写）」");
            }

            LocalDateTime now = LocalDateTime.now(java.time.ZoneId.of("Asia/Shanghai"));
            String versionNo = PpUploadVersion.from(now);
            // 截断到秒，避免 SQL Server DATETIME 纳秒精度被 BulkCopy 拒绝
            Timestamp uploadTime = new Timestamp(now.toEpochSecond(
                    java.time.ZoneOffset.ofHours(8)) * 1000L);
            long batchId = BnImportBatch.newBatchId();

            purgeVersion(uploadUser, versionNo);
            long tParseStart = System.currentTimeMillis();

            int totalProjectRows = 0;
            List<Map<String, Object>> projectBreakdown = new ArrayList<>();
            for (Sheet ps : projectSheets) {
                String projectType = cleanProjectType(ps.getSheetName());
                int n = importProjectSheet(ps, projectType, uploadUser, versionNo, uploadTime, batchId, ev);
                totalProjectRows += n;
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("projectType", projectType);
                item.put("sheetName", ps.getSheetName());
                item.put("cells", n);
                projectBreakdown.add(item);
            }
            int yieldRows = importYield(yield, uploadUser, versionNo, uploadTime, batchId, ev);
            int detailRows = importDetail(detail, uploadUser, versionNo, uploadTime, batchId, ev);

            long elapsedMs = System.currentTimeMillis() - t0;
            long writeMs = System.currentTimeMillis() - tParseStart;

            Map<String, Object> out = new LinkedHashMap<>();
            out.put("versionNo", versionNo);
            out.put("uploadTime", uploadTime.toString());
            out.put("PP_BetaRamp", totalProjectRows);
            out.put("projectTypes", projectBreakdown);
            out.put("PP_Yield", yieldRows);
            out.put("PP_ProdDetail", detailRows);
            out.put("elapsedMs", elapsedMs);
            out.put("writeMs", writeMs);
            return out;
        } finally {
            wb.close();
        }
    }

    /** 全量上传：整版替换，清掉该 VersionNo 下三表数据后再导入。 */
    private void purgeVersion(String user, String versionNo) {
        if (versionNo == null || versionNo.trim().isEmpty()) {
            return;
        }
        String ver = versionNo.trim();
        jdbcTemplate.update("DELETE FROM dbo.PP_BetaRamp WHERE VersionNo=?", ver);
        jdbcTemplate.update("DELETE FROM dbo.PP_Yield WHERE VersionNo=?", ver);
        jdbcTemplate.update("DELETE FROM dbo.PP_ProdDetail WHERE VersionNo=?", ver);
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

    private int importProjectSheet(Sheet sheet, String projectType, String user, String versionNo,
                                    Timestamp uploadTime, long batchId, FormulaEvaluator ev) {
        this.mergeResolver = new MergeResolver(sheet);
        Row header = sheet.getRow(0);
        if (header == null) {
            throw new IllegalArgumentException(projectType + "：第 1 行表头为空");
        }
        int itemCol = findColumn(header, "Item", COL_ITEM_BETA);
        List<PpPeriodHeader> periods = readPeriods(header, itemCol + 1);
        if (periods.isEmpty()) {
            throw new IllegalArgumentException(projectType + "：Item 后未识别到日期或年度 Total 列");
        }
        BnBulkInserter bulk = BnImportBatch.bulk(jdbcTemplate, "PP_BetaRamp",
                new String[]{"VersionNo", "UploadUser", "UploadTime", "ProjectType", "RowNo", "Item", "ItemSort",
                        "PC", "ProductFamily", "PM", "ProjectName", "ProjectCode", "BatchQty", "LineType",
                        "ProcessStage", "ProcessSub", "PeriodColNo", "PeriodKind", "PeriodLabel", "PeriodDate",
                        "QtyValue"},
                BnBulkInserter.mix(NV, NV, TS, NV, INT, NV, TINY, NV, NV, NV, NV, NV, DEC, NV, NV, NV, INT, NV, NV,
                        DT, DEC),
                batchId);

        int written = 0;
        int rowNo = 0;
        int lastRow = effectiveLastRow(sheet, itemCol);
        for (int r = 1; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            String item = text(row, itemCol, ev);
            if (item.isEmpty() && isRowBlank(row, COL_PC, COL_PC + 8, ev)) {
                continue;
            }
            rowNo++;
            int itemSort = itemSort(item);
            String pc = text(row, COL_PC, ev);
            String productFamily = text(row, COL_PC + 1, ev);
            String pm = text(row, COL_PC + 2, ev);
            String projectName = text(row, COL_PC + 3, ev);
            String projectCode = text(row, COL_PC + 4, ev);
            BigDecimal batchQty = decimal(row, COL_PC + 5, ev);
            String lineType = text(row, COL_PC + 6, ev);
            String processStage = text(row, COL_PC + 7, ev);
            String processSub = text(row, COL_PC + 8, ev);

            int rowCells = 0;
            for (PpPeriodHeader ph : periods) {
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
        this.mergeResolver = new MergeResolver(sheet);
        Row header = sheet.getRow(2);
        if (header == null) {
            throw new IllegalArgumentException("良率：第 3 行表头为空");
        }
        int itemCol = findColumn(header, "Item", COL_ITEM_YIELD);
        List<PpPeriodHeader> periods = readPeriods(header, itemCol + 2);
        if (periods.isEmpty()) {
            throw new IllegalArgumentException("良率：Item/AVG 后未识别到日期列");
        }
        BnBulkInserter bulk = BnImportBatch.bulk(jdbcTemplate, "PP_Yield",
                new String[]{"VersionNo", "UploadUser", "UploadTime", "RowNo", "JoinColA", "JoinColB", "JoinColC",
                        "JoinColD", "PC", "ProductFamily", "PM", "ProjectName", "ProjectCode", "BatchQty", "LineType",
                        "ProcessStage", "ProcessSub", "Item", "PeriodColNo", "PeriodKind", "PeriodLabel", "PeriodDate",
                        "YieldValue"},
                BnBulkInserter.mix(NV, NV, TS, INT, NV, NV, NV, NV, NV, NV, NV, NV, NV, DEC, NV, NV, NV, NV, INT, NV,
                        NV, DT, DEC),
                batchId);

        int written = 0;
        int rowNo = 0;
        int lastRow = effectiveLastRow(sheet, itemCol);
        for (int r = 3; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            String item = text(row, itemCol, ev);
            if (item.isEmpty() && isRowBlank(row, COL_JOIN_A, COL_PC + 8, ev)) {
                continue;
            }
            rowNo++;
            written += bulkRowYield(bulk, row, rowNo, user, versionNo, uploadTime, itemCol, periods, ev);
        }
        bulk.finish();
        return written;
    }

    private int bulkRowYield(BnBulkInserter bulk, Row row, int rowNo, String user, String versionNo,
                             Timestamp uploadTime, int itemCol, List<PpPeriodHeader> periods, FormulaEvaluator ev) {
        String joinA = text(row, COL_JOIN_A, ev);
        String joinB = text(row, COL_JOIN_A + 1, ev);
        String joinC = text(row, COL_JOIN_A + 2, ev);
        String joinD = text(row, COL_JOIN_A + 3, ev);
        String pc = text(row, COL_PC, ev);
        String productFamily = text(row, COL_PC + 1, ev);
        String pm = text(row, COL_PC + 2, ev);
        String projectName = text(row, COL_PC + 3, ev);
        String projectCode = text(row, COL_PC + 4, ev);
        BigDecimal batchQty = decimal(row, COL_PC + 5, ev);
        String lineType = text(row, COL_PC + 6, ev);
        String processStage = text(row, COL_PC + 7, ev);
        String processSub = text(row, COL_PC + 8, ev);
        String item = text(row, itemCol, ev);
        int n = 0;
        for (PpPeriodHeader ph : periods) {
            BigDecimal y = decimal(row, ph.colNo - 1, ev);
            if (!shouldPersistPeriod(y)) {
                continue;
            }
            bulk.add(versionNo, user, uploadTime, rowNo, joinA, joinB, joinC, joinD, pc, productFamily, pm,
                    projectName, projectCode, batchQty, lineType, processStage, processSub, item, ph.colNo, ph.kind,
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
        this.mergeResolver = new MergeResolver(sheet);
        Row header = sheet.getRow(2);
        if (header == null) {
            throw new IllegalArgumentException("投产明细（填写）：第 3 行表头为空");
        }
        int itemCol = findColumn(header, "Item", COL_ITEM_DETAIL);
        List<PpPeriodHeader> periods = readPeriods(header, itemCol + 1);
        if (periods.isEmpty()) {
            throw new IllegalArgumentException("投产明细（填写）：Item 后未识别到年度 Total 或日期列");
        }
        BnBulkInserter bulk = BnImportBatch.bulk(jdbcTemplate, "PP_ProdDetail",
                new String[]{"VersionNo", "UploadUser", "UploadTime", "RowNo", "JoinColA", "JoinColB", "JoinColC",
                        "JoinColD", "PC", "ProductFamily", "PM", "ProjectName", "ProjectCode", "BatchQty", "LineType",
                        "ProcessStage", "ProcessSub", "PriorityLevel", "Item", "PeriodColNo", "PeriodKind",
                        "PeriodLabel", "PeriodDate", "QtyValue"},
                BnBulkInserter.mix(NV, NV, TS, INT, NV, NV, NV, NV, NV, NV, NV, NV, NV, DEC, NV, NV, NV, NV, NV, INT,
                        NV, NV, DT, DEC),
                batchId);

        int written = 0;
        int rowNo = 0;
        int lastRow = effectiveLastRow(sheet, itemCol);
        String carryPc = "";
        String carryProductFamily = "";
        String carryPm = "";
        String carryProjectName = "";
        String carryProjectCode = "";
        BigDecimal carryBatchQty = null;
        String carryLineType = "";
        String carryProcessStage = "";
        String carryProcessSub = "";
        String carryPriority = "";
        for (int r = 3; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            String item = text(row, itemCol, ev);
            if (item.isEmpty() && isRowBlank(row, COL_JOIN_A, COL_PC + 8, ev)) {
                continue;
            }
            rowNo++;
            String joinA = text(row, COL_JOIN_A, ev);
            String joinB = text(row, COL_JOIN_A + 1, ev);
            String joinC = text(row, COL_JOIN_A + 2, ev);
            String joinD = text(row, COL_JOIN_A + 3, ev);
            String rawCode = text(row, COL_PC + 4, ev);
            String rawName = text(row, COL_PC + 3, ev);
            if (!rawCode.isEmpty() && !rawCode.equals(carryProjectCode)) {
                carryProjectCode = rawCode;
                carryPc = text(row, COL_PC, ev);
                carryProductFamily = text(row, COL_PC + 1, ev);
                carryPm = text(row, COL_PC + 2, ev);
                carryProjectName = rawName;
                carryBatchQty = decimal(row, COL_PC + 5, ev);
                carryLineType = text(row, COL_PC + 6, ev);
                carryProcessStage = text(row, COL_PC + 7, ev);
                carryProcessSub = text(row, COL_PC + 8, ev);
                carryPriority = text(row, COL_PRIORITY_DETAIL, ev);
            } else if (carryProjectCode.isEmpty() && !rawName.isEmpty() && !rawName.equals(carryProjectName)) {
                carryProjectName = rawName;
                carryPc = text(row, COL_PC, ev);
                carryProductFamily = text(row, COL_PC + 1, ev);
                carryPm = text(row, COL_PC + 2, ev);
                carryBatchQty = decimal(row, COL_PC + 5, ev);
                carryLineType = text(row, COL_PC + 6, ev);
                carryProcessStage = text(row, COL_PC + 7, ev);
                carryProcessSub = text(row, COL_PC + 8, ev);
                carryPriority = text(row, COL_PRIORITY_DETAIL, ev);
            }
            String pc = carryIfBlank(text(row, COL_PC, ev), carryPc);
            String productFamily = carryIfBlank(text(row, COL_PC + 1, ev), carryProductFamily);
            String pm = carryIfBlank(text(row, COL_PC + 2, ev), carryPm);
            String projectName = carryIfBlank(rawName, carryProjectName);
            String projectCode = carryIfBlank(rawCode, carryProjectCode);
            BigDecimal batchQty = decimal(row, COL_PC + 5, ev);
            if (batchQty == null) {
                batchQty = carryBatchQty;
            }
            String lineType = carryIfBlank(text(row, COL_PC + 6, ev), carryLineType);
            String processStage = carryIfBlank(text(row, COL_PC + 7, ev), carryProcessStage);
            String processSub = carryIfBlank(text(row, COL_PC + 8, ev), carryProcessSub);
            String priority = carryIfBlank(text(row, COL_PRIORITY_DETAIL, ev), carryPriority);
            carryPc = pc;
            carryProductFamily = productFamily;
            carryPm = pm;
            carryProjectName = projectName;
            carryProjectCode = projectCode;
            carryBatchQty = batchQty;
            carryLineType = lineType;
            carryProcessStage = processStage;
            carryProcessSub = processSub;
            carryPriority = priority;
            int rowCells = 0;
            for (PpPeriodHeader ph : periods) {
                BigDecimal qty = decimal(row, ph.colNo - 1, ev);
                if (!shouldPersistPeriod(qty)) {
                    continue;
                }
                bulk.add(versionNo, user, uploadTime, rowNo, joinA, joinB, joinC, joinD, pc, productFamily, pm,
                        projectName, projectCode, batchQty, lineType, processStage, processSub, priority, item,
                        ph.colNo, ph.kind, ph.label,
                        ph.periodDate == null ? null : java.sql.Date.valueOf(ph.periodDate), qty);
                written++;
                rowCells++;
            }
            if (rowCells == 0 && !periods.isEmpty()) {
                PpPeriodHeader ph0 = periods.get(0);
                bulk.add(versionNo, user, uploadTime, rowNo, joinA, joinB, joinC, joinD, pc, productFamily, pm,
                        projectName, projectCode, batchQty, lineType, processStage, processSub, priority, item,
                        ph0.colNo, ph0.kind, ph0.label,
                        ph0.periodDate == null ? null : java.sql.Date.valueOf(ph0.periodDate), null);
                written++;
            }
        }
        bulk.finish();
        return written;
    }

    private static boolean shouldPersistPeriod(BigDecimal value) {
        return value != null;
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

    /** 扫固定列(E~N)任一非空即算有数据（含合并单元格展开），避免漏掉隐藏行。 */
    private int effectiveLastRow(Sheet sheet, int keyCol0) {
        this.mergeResolver = new MergeResolver(sheet);
        int poiLast = sheet.getLastRowNum();
        int scan = Math.min(poiLast, 8000);
        for (int r = scan; r >= 0; r--) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            // 检查 E~N 任一列有值（含合并展开）
            for (int c = COL_PC; c <= Math.min(keyCol0, COL_PC + 10); c++) {
                if (!text(row, c, null).isEmpty()) {
                    return r;
                }
            }
        }
        return poiLast;
    }

    private static List<PpPeriodHeader> readPeriods(Row header, int startCol0) {
        List<PpPeriodHeader> list = new ArrayList<>();
        int limit = Math.min(header.getLastCellNum(), MAX_PERIOD_SCAN_COL);
        int blankStreak = 0;
        for (int c = startCol0; c < limit; c++) {
            PpPeriodHeader ph = PpPeriodHeader.parse(header.getCell(c), c + 1);
            if (ph == null || !ph.importable()) {
                blankStreak++;
                if (blankStreak >= 16 && !list.isEmpty()) {
                    break;
                }
                continue;
            }
            blankStreak = 0;
            list.add(ph);
        }
        return list;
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

    private String text(Row row, int col0, FormulaEvaluator ev) {
        Cell cell = resolveCell(row, col0);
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
        if (type == CellType.FORMULA && ev != null) {
            try {
                CellValue cv = ev.evaluate(cell);
                if (cv != null && cv.getCellType() == CellType.NUMERIC) {
                    return BigDecimal.valueOf(cv.getNumberValue());
                }
            } catch (RuntimeException ignored) {
                // fall through
            }
        }
        if (type == CellType.NUMERIC && !DateUtil.isCellDateFormatted(cell)) {
            return BigDecimal.valueOf(cell.getNumericCellValue());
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

    private static String carryIfBlank(String value, String carried) {
        return value == null || value.isEmpty() ? carried : value;
    }

    /** 合并单元格：空格回退到合并区左上角取值。 */
    private Cell resolveCell(Row row, int col0) {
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
        if (mergeResolver != null) {
            Cell merged = mergeResolver.resolve(row, col0);
            if (merged != null) {
                return merged;
            }
        }
        return cell;
    }

    /** 缓存 Sheet 的合并区域，空格回退到左上角。 */
    private static final class MergeResolver {
        private final Sheet sheet;
        private final java.util.Map<Long, Cell> cache = new java.util.HashMap<>();

        MergeResolver(Sheet sheet) {
            this.sheet = sheet;
            for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
                org.apache.poi.ss.util.CellRangeAddress region = sheet.getMergedRegion(i);
                int topRow = region.getFirstRow();
                int topCol = region.getFirstColumn();
                Row topRowObj = sheet.getRow(topRow);
                Cell topCell = topRowObj == null ? null : topRowObj.getCell(topCol);
                if (topCell == null) {
                    continue;
                }
                for (int r = region.getFirstRow(); r <= region.getLastRow(); r++) {
                    for (int c = region.getFirstColumn(); c <= region.getLastColumn(); c++) {
                        cache.put(key(r, c), topCell);
                    }
                }
            }
        }

        Cell resolve(Row row, int col0) {
            if (row == null) {
                return null;
            }
            return cache.get(key(row.getRowNum(), col0));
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

    public List<PpPeriodHeader> readPeriodsPublic(Row header, int startCol0) {
        return readPeriods(header, startCol0);
    }

    public String textPublic(Row row, int col0, FormulaEvaluator ev) {
        return text(row, col0, ev);
    }

    public BigDecimal decimalPublic(Row row, int col0, FormulaEvaluator ev) {
        return decimal(row, col0, ev);
    }

    public boolean isRowBlankPublic(Row row, int fromCol0, int toCol0, FormulaEvaluator ev) {
        return isRowBlank(row, fromCol0, toCol0, ev);
    }
}
