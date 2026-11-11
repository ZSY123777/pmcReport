package com.pva.proddemand;

import com.pva.excel.CellValues;
import com.pva.excel.PvaExcelBytes;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.SheetVisibility;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.RegionUtil;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTMergeCells;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTPane;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTRow;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTSheetData;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTSheetView;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTWorksheet;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCellFormula;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.STCellFormulaType;
import org.springframework.jdbc.core.JdbcTemplate;

import java.awt.Color;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Date;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 在用户上传模版（或内置模版）上回填 DB 数据，保留表头颜色、框线、合并单元格与数字格式。
 */
public class PpTemplateExporter {

    private static final Logger log = LoggerFactory.getLogger(PpTemplateExporter.class);

    private static final String DIFF_SHEET_NAME = "较上一版变动差异";

    private static final int BETA_HEADER_ROW = 1;
    private static final int BETA_DATA_START = 2;
    private static final int YIELD_HEADER_ROW = 3;
    private static final int YIELD_DATA_START = 4;
    private static final int DETAIL_DATA_START = 4;

    private static final int COL_PC = 5;
    private static final int COL_ITEM_BETA = 14;
    private static final int COL_ITEM_YIELD = 14;
    private static final int COL_PRIORITY_DETAIL = 15;
    private static final int COL_ITEM_DETAIL = 16;

    private static final Pattern CN_MONTH = Pattern.compile("^(\\d{1,2})\\s*月\\s*$");

    private final JdbcTemplate jdbc;

    public PpTemplateExporter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public byte[] fill(Path templateFile, String uploadUser, String versionNo) throws Exception {
        return fill(templateFile, uploadUser, versionNo, null);
    }

    /** 提交按钮锚点列（0-based），与 {@link com.pva.service.PpProdDemandXlsmExporter} 一致。 */
    public static final int SUBMIT_BUTTON_COL0 = COL_PC + 3;

    /** PC 导出结果：xlsx 字节 + 投产明细 Sheet 名（供 xlsm 按钮挂载）。 */
    public static final class PcExportWorkbook {
        public final byte[] bytes;
        public final String detailSheetName;
        public final int lastDetailRow;

        public PcExportWorkbook(byte[] bytes, String detailSheetName, int lastDetailRow) {
            this.bytes = bytes;
            this.detailSheetName = detailSheetName;
            this.lastDetailRow = lastDetailRow;
        }
    }

    /** PC 维护：Beta/良率沿用版本上传模版，投产明细按 DB 刷本人行；附 _PVA（回导 / 宏 JSON 提交）。 */
    public PcExportWorkbook fillPcDetailWorkbook(Path templateFile, String uploadUser, String versionNo,
                                                 String restrictPc, String exportStamp, String apiBase, String mc)
            throws Exception {
        return fillPcDetailWorkbook(PvaExcelBytes.loadExcelBytes(templateFile), uploadUser, versionNo, restrictPc,
                exportStamp, apiBase, mc, null);
    }

    public PcExportWorkbook fillPcDetailWorkbook(byte[] tplBytes, String uploadUser, String versionNo,
                                                 String restrictPc, String exportStamp, String apiBase, String mc)
            throws Exception {
        return fillPcDetailWorkbook(tplBytes, uploadUser, versionNo, restrictPc, exportStamp, apiBase, mc, null);
    }

    public PcExportWorkbook fillPcDetailWorkbook(Path templateFile, String uploadUser, String versionNo,
                                                 String restrictPc, String exportStamp, String apiBase, String mc,
                                                 java.time.LocalDate openFrom)
            throws Exception {
        return fillPcDetailWorkbook(PvaExcelBytes.loadExcelBytes(templateFile), uploadUser, versionNo, restrictPc,
                exportStamp, apiBase, mc, openFrom);
    }

    public PcExportWorkbook fillPcDetailWorkbook(byte[] tplBytes, String uploadUser, String versionNo,
                                                 String restrictPc, String exportStamp, String apiBase, String mc,
                                                 java.time.LocalDate openFrom)
            throws Exception {
        PpDetailNotes.beginExport();
        long t0 = System.currentTimeMillis();
        long loadMs = 0;
        long tTrim = System.currentTimeMillis();
        tplBytes = PpExportTemplateTrim.trimDataSheets(tplBytes, jdbc, uploadUser, versionNo);
        int detailRows = countPcRows("PP_ProdDetail", uploadUser, versionNo, restrictPc);
        int yieldLines = countYieldExportLines(uploadUser, versionNo, restrictPc);
        tplBytes = PpExportTemplateTrim.keepPcSheets(tplBytes);
        tplBytes = PpExportTemplateTrim.shrinkPcSheets(tplBytes,
                DETAIL_DATA_START + Math.max(detailRows, 1) + 8,
                YIELD_DATA_START + Math.max(yieldLines, 1) + 8);
        long trimMs = System.currentTimeMillis() - tTrim;
        long tOpen = System.currentTimeMillis();
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(tplBytes));
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet yield = findSheet(wb, "良率", null);
            Sheet detail = findSheet(wb, "投产明细", "填写");
            long openMs = System.currentTimeMillis() - tOpen;
            if (detail == null) {
                throw new IllegalArgumentException("模版中未找到「投产明细（填写）」");
            }
            long tPatch = System.currentTimeMillis();
            DetailPatchResult patched = patchDetailPc(detail, uploadUser, versionNo, restrictPc, exportStamp);
            int hiddenRowNoCol1 = patched.hiddenBase;
            int lastDetailRow = patched.lastExcelRow;
            int lastYieldRow = YIELD_DATA_START - 1;
            if (yield != null) {
                lastYieldRow = patchYieldPc(yield, uploadUser, versionNo, restrictPc);
            }
            long patchMs = System.currentTimeMillis() - tPatch;
            trimWorkbookForPcExport(wb, java.util.List.of(), yield, detail);
            wb.setSheetOrder(detail.getSheetName(), 0);
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                String sheetName = wb.getSheetName(i);
                boolean show = sheetName.equals(detail.getSheetName())
                        || (yield != null && sheetName.equals(yield.getSheetName()));
                wb.setSheetVisibility(i, show ? SheetVisibility.VISIBLE : SheetVisibility.VERY_HIDDEN);
            }
            int detailIdx = wb.getSheetIndex(detail);
            String detailSheetName = detail.getSheetName();
            writePvaConfig(wb, versionNo, exportStamp, apiBase, mc, detailSheetName,
                    hiddenRowNoCol1, DETAIL_DATA_START, YIELD_HEADER_ROW);
            int metaIdx = wb.getSheetIndex(PpPlanScope.META_SHEET);
            if (metaIdx >= 0) {
                wb.setSheetVisibility(metaIdx, SheetVisibility.VERY_HIDDEN);
            }
            wb.setActiveSheet(detailIdx);
            wb.setFirstVisibleTab(detailIdx);
            removeAllAutoFilters(wb);
            long tStyle = System.currentTimeMillis();
            java.time.LocalDate foldFrom = openFrom != null
                    ? openFrom
                    : PpWeekWindow.editableFrom(PpWeekWindow.today());
            PpSheetLayout detailLayout = layoutFromSheet(detail, YIELD_HEADER_ROW);
            if (lastDetailRow >= DETAIL_DATA_START) {
                applyPcDetailAndYieldStyles(detail, yield, detailLayout, versionNo, foldFrom, lastDetailRow,
                        lastYieldRow, patched);
            } else if (yield != null && lastYieldRow >= YIELD_DATA_START) {
                PpSheetLayout yLayout = layoutFromSheet(yield, YIELD_HEADER_ROW);
                int yieldWeekEnd = lastWeekCol1(yield, YIELD_HEADER_ROW, yLayout.itemCol + 1);
                applyPcYieldStylesOnly(yield, foldFrom, lastYieldRow, yieldWeekEnd);
            }
            applyPersonalExportChrome(detail, yield, detailLayout,
                    yield != null ? layoutFromSheet(yield, YIELD_HEADER_ROW) : null);
            long styleMs = System.currentTimeMillis() - tStyle;
            if (lastDetailRow >= DETAIL_DATA_START) {
                PpDetailNotes.apply(detail, jdbc, uploadUser, versionNo, restrictPc, lastDetailRow);
            }
            wb.setForceFormulaRecalculation(false);
            long tWrite0 = System.currentTimeMillis();
            wb.write(out);
            long writeMs = System.currentTimeMillis() - tWrite0;
            byte[] bytes = dropRowsAfterInZip(out.toByteArray(), detailSheetName, lastDetailRow);
            if (yield != null && lastYieldRow >= YIELD_DATA_START) {
                bytes = dropRowsAfterInZip(bytes, yield.getSheetName(), lastYieldRow);
            }
            bytes = PpExportTemplateTrim.finalizePcExport(bytes);
            long tZip0 = System.currentTimeMillis();
            bytes = PpExportZipPost.finish(bytes, versionNo);
            long zipMs = System.currentTimeMillis() - tZip0;
            log.info("pp export pc-detail loadMs={} trimMs={} openMs={} patchMs={} styleMs={} writeMs={} zipPostMs={} totalMs={}",
                    loadMs, trimMs, openMs, patchMs, styleMs, writeMs, zipMs, System.currentTimeMillis() - t0);
            return new PcExportWorkbook(bytes, detailSheetName, lastDetailRow);
        }
    }

    public byte[] fillPcDetail(Path templateFile, String uploadUser, String versionNo, String restrictPc,
                               String exportStamp, String apiBase, String mc) throws Exception {
        return fillPcDetailWorkbook(templateFile, uploadUser, versionNo, restrictPc, exportStamp, apiBase, mc).bytes;
    }

    public byte[] fill(Path templateFile, String uploadUser, String versionNo, String projectType)
            throws Exception {
        return fill(templateFile, uploadUser, versionNo, projectType, null);
    }

    public byte[] fill(Path templateFile, String uploadUser, String versionNo, String projectType,
                     String compareVersionNo) throws Exception {
        PpDetailNotes.beginExport();
        long t0 = System.currentTimeMillis();
        byte[] tplBytes = PvaExcelBytes.loadExcelBytes(templateFile);
        long loadMs = System.currentTimeMillis() - t0;
        long tTrim0 = System.currentTimeMillis();
        int bytesBeforeTrim = tplBytes.length;
        tplBytes = PpExportTemplateTrim.trimDataSheets(tplBytes, jdbc, uploadUser, versionNo);
        long trimMs = System.currentTimeMillis() - tTrim0;
        log.info("pp export trimmed bytes {} -> {} trimMs={}", bytesBeforeTrim, tplBytes.length, trimMs);
        // 不把裁剪结果写回上传模版，避免表头/公式区被多次导出逐渐破坏。
        boolean full = projectType == null || projectType.isEmpty();
        long tPatch0 = System.currentTimeMillis();
        byte[] bytes = PpExportXmlFill.fill(tplBytes, jdbc, uploadUser, versionNo, projectType);
        if (full) {
            bytes = finishFullExportWithPoi(bytes, uploadUser, versionNo, compareVersionNo);
        }
        long patchMs = System.currentTimeMillis() - tPatch0;
        long tZip0 = System.currentTimeMillis();
        bytes = PpExportZipPost.finish(bytes, versionNo);
        long zipMs = System.currentTimeMillis() - tZip0;
        log.info("pp export loadMs={} trimMs={} patchMs={} zipPostMs={} totalMs={}",
                loadMs, trimMs, patchMs, zipMs, System.currentTimeMillis() - t0);
        return bytes;
    }

    /**
     * 全量导出收尾：XML 回填投产明细和良率。POI 写表头样式、达成率、总结、较上一版。
     * 周列折叠由 ZipPost 按「上周起点之前」写出 OOXML outline（今天 10/23 则折到 10/15 前）。
     */
    private byte[] finishFullExportWithPoi(byte[] xlsxBytes, String uploadUser, String versionNo,
                                           String compareVersionNo) throws Exception {
        long open0 = System.currentTimeMillis();
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(xlsxBytes));
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            log.info("pp export full poiOpenMs={}", System.currentTimeMillis() - open0);
            removeBetaRampSheets(wb);
            removeLabOutputSheets(wb);
            patchSummaryExportBanner(wb, versionNo);
            removeAllAutoFilters(wb);
            Sheet detail = findSheet(wb, "投产明细", "填写");
            Sheet yield = findSheet(wb, "良率", null);
            long style0 = System.currentTimeMillis();
            if (detail != null) {
                PpSheetLayout layout = layoutFromSheet(detail, YIELD_HEADER_ROW);
                int lastRow = detail.getLastRowNum() + 1;
                if (lastRow >= DETAIL_DATA_START) {
                    int lastCol1 = detailExportLastCol(detail, YIELD_HEADER_ROW, versionNo);
                    long t = System.currentTimeMillis();
                    PpExportSheetStyles.applyDetailSheet(detail, layout, YIELD_HEADER_ROW, DETAIL_DATA_START,
                            lastRow, lastCol1, versionNo);
                    log.info("pp perf detailStyle rows={} cols={} ms={}", lastRow, lastCol1,
                            System.currentTimeMillis() - t);
                    t = System.currentTimeMillis();
                    PpDetailExportFormulas.applyFromSheet(detail, layout, YIELD_HEADER_ROW, DETAIL_DATA_START,
                            lastRow, PpModulePlanInputCalc.yields(jdbc, uploadUser, versionNo));
                    log.info("pp perf detailFormulas ms={}", System.currentTimeMillis() - t);
                    t = System.currentTimeMillis();
                    PpDetailHistoryPlain.coerceWeekCells(detail, layout, YIELD_HEADER_ROW, DETAIL_DATA_START,
                            lastRow);
                    log.info("pp perf coerceWeeks ms={}", System.currentTimeMillis() - t);
                    t = System.currentTimeMillis();
                    PpExportSheetStyles.applyPeriodQtyIntegerFormat(detail, layout, DETAIL_DATA_START, lastRow,
                            lastCol1);
                    log.info("pp perf qtyFormat ms={}", System.currentTimeMillis() - t);
                    t = System.currentTimeMillis();
                    PpExportSheetStyles.scrubDetailColumnsAfterRollup(detail, YIELD_HEADER_ROW, DETAIL_DATA_START,
                            lastRow, versionNo);
                    log.info("pp perf scrubRollup ms={}", System.currentTimeMillis() - t);
                    t = System.currentTimeMillis();
                    PpExportSheetStyles.collapseWeeksBefore(detail, YIELD_HEADER_ROW, layout.itemCol + 1,
                            PpWeekWindow.editableFrom(PpWeekWindow.today()));
                    log.info("pp perf collapseWeeks ms={}", System.currentTimeMillis() - t);
                }
            }
            if (yield != null) {
                PpSheetLayout yLayout = layoutFromSheet(yield, YIELD_HEADER_ROW);
                PpExportSheetStyles.scrubYieldRow2IndexCells(yield, yLayout.itemCol + 1);
                int lastRow = Math.max(yield.getLastRowNum() + 1, YIELD_DATA_START);
                PpExportSheetStyles.applyYieldSheet(yield, YIELD_HEADER_ROW, YIELD_DATA_START, lastRow,
                        lastUsedCol(yield, YIELD_HEADER_ROW));
            }
            if (detail != null) {
                applyPersonalExportChrome(detail, yield,
                        layoutFromSheet(detail, YIELD_HEADER_ROW),
                        yield != null ? layoutFromSheet(yield, YIELD_HEADER_ROW) : null);
            }
            log.info("pp export full styleMs={}", System.currentTimeMillis() - style0);
            long note0 = System.currentTimeMillis();
            if (detail != null) {
                int detailLast = Math.max(detail.getLastRowNum() + 1, DETAIL_DATA_START);
                PpDetailNotes.apply(detail, jdbc, uploadUser, versionNo, null, detailLast);
            }
            if (detail != null) {
                PpAchievementSheet.write(wb, detail, layoutFromSheet(detail, YIELD_HEADER_ROW), versionNo);
            } else {
                PpAchievementSheet.write(wb, jdbc, uploadUser, versionNo, null);
            }
            log.info("pp export full notesMs={}", System.currentTimeMillis() - note0);
            Sheet summary = findSheet(wb, "总结", null);
            if (summary != null && detail != null) {
                PpSheetLayout detailLayout = layoutFromSheet(detail, YIELD_HEADER_ROW);
                int detailLast = Math.max(detail.getLastRowNum() + 1, DETAIL_DATA_START);
                PpExportSummarySheets.syncWeekHeadersFromDetail(summary, detail, YIELD_HEADER_ROW, YIELD_HEADER_ROW);
                PpExportSummarySheets.applySummarySheet(summary);
                PpSummaryFormulas.apply(summary, detail, detailLayout, YIELD_HEADER_ROW, DETAIL_DATA_START,
                        detailLast);
            }
            long diff0 = System.currentTimeMillis();
            String prevVer = PpVersionCompare.resolve(jdbc, uploadUser, versionNo, compareVersionNo);
            LocalDate versionDay = PpUploadVersion.weekPeriodStart(versionNo);
            if (versionDay == null) {
                versionDay = PpWeekWindow.today();
            }
            LocalDate from = PpWeekWindow.diffWeekWindowStart();
            LocalDate to = PpWeekWindow.diffWeekWindowEnd();
            Map<String, Object> diff = new PpProdDetailDiff(jdbc).compute(
                    uploadUser, versionNo, prevVer, null,
                    PpProdDetailDiff.WeekColumns.ROW_WEEKS, from, to);
            log.info("pp export full diffComputeMs={} compareVer={}", System.currentTimeMillis() - diff0, prevVer);
            long sheet0 = System.currentTimeMillis();
            addDiffSheet(wb, diff, null);
            log.info("pp export full diffSheetMs={}", System.currentTimeMillis() - sheet0);
            moveDiffSheetToEnd(wb);
            PpAchievementSheet.placeSecondToLast(wb);
            moveSummarySheetToFirst(wb);
            wb.setForceFormulaRecalculation(false);
            long write0 = System.currentTimeMillis();
            wb.write(out);
            log.info("pp export full writeMs={}", System.currentTimeMillis() - write0);
            return out.toByteArray();
        }
    }

    /** @deprecated 整本 POI 回填过慢，改用 XML + {@link #finishFullExportWithPoi}。 */
    private byte[] fillFullWorkbook(byte[] tplBytes, String uploadUser, String versionNo) throws Exception {
        long t0 = System.currentTimeMillis();
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(tplBytes));
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            log.info("pp export full poi loadMs={}", System.currentTimeMillis() - t0);
            List<Sheet> projectSheets = detectProjectSheets(wb);
            Sheet yield = findSheet(wb, "良率", null);
            Sheet detail = findSheet(wb, "投产明细", "填写");
            long t1 = System.currentTimeMillis();
            if (detail != null) {
                int lastRow = patchDetailFull(detail, uploadUser, versionNo);
                if (lastRow > 0) {
                    PpSheetLayout layout = layoutFromSheet(detail, YIELD_HEADER_ROW);
                    PpExportSheetStyles.applyDetailSheet(detail, layout, YIELD_HEADER_ROW, DETAIL_DATA_START,
                            lastRow, detailExportLastCol(detail, YIELD_HEADER_ROW, versionNo), versionNo);
                }
            }
            log.info("pp export full detailMs={}", System.currentTimeMillis() - t1);
            t1 = System.currentTimeMillis();
            if (yield != null) {
                patchYield(yield, uploadUser, versionNo);
                PpSheetLayout yLayout = layoutFromSheet(yield, YIELD_HEADER_ROW);
                PpExportSheetStyles.scrubYieldRow2IndexCells(yield, yLayout.itemCol + 1);
                int maxRow = Math.max(yield.getLastRowNum() + 1, YIELD_DATA_START);
                PpExportSheetStyles.applyYieldSheet(yield, YIELD_HEADER_ROW, YIELD_DATA_START, maxRow,
                        lastUsedCol(yield, YIELD_HEADER_ROW));
            }
            log.info("pp export full yieldMs={}", System.currentTimeMillis() - t1);
            t1 = System.currentTimeMillis();
            for (Sheet ps : projectSheets) {
                patchProjectSheet(ps, cleanProjectType(ps.getSheetName()), uploadUser, versionNo);
                int last = ps.getLastRowNum() + 1;
                if (last >= BETA_DATA_START) {
                    PpExportSheetStyles.applyBetaSheet(ps, BETA_HEADER_ROW, BETA_DATA_START, last,
                            lastUsedCol(ps, BETA_HEADER_ROW));
                }
            }
            log.info("pp export full projectSheetsMs={} count={}", System.currentTimeMillis() - t1,
                    projectSheets.size());
            patchSummaryExportBanner(wb, versionNo);
            t1 = System.currentTimeMillis();
            String prevVer = PpVersionCompare.resolve(jdbc, uploadUser, versionNo, null);
            LocalDate minWeek = PpUploadVersion.weekPeriodStart(versionNo);
            Map<String, Object> diff = new PpProdDetailDiff(jdbc).compute(
                    uploadUser, versionNo, prevVer, null,
                    PpProdDetailDiff.WeekColumns.ROW_WEEKS, minWeek);
            log.info("pp export full diffComputeMs={} prevVer={}", System.currentTimeMillis() - t1, prevVer);
            t1 = System.currentTimeMillis();
            addDiffSheet(wb, diff, null);
            log.info("pp export full diffSheetMs={}", System.currentTimeMillis() - t1);
            moveDiffSheetToEnd(wb);
            removeAllAutoFilters(wb);
            wb.setForceFormulaRecalculation(false);
            t1 = System.currentTimeMillis();
            wb.write(out);
            log.info("pp export full writeMs={} totalPoiMs={}", System.currentTimeMillis() - t1,
                    System.currentTimeMillis() - t0);
            return out.toByteArray();
        }
    }

    private static void moveDiffSheetToEnd(Workbook wb) {
        int idx = -1;
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            String n = wb.getSheetName(i);
            if (n != null && (n.contains("较上一版") || n.contains("变动差异"))) {
                idx = i;
                break;
            }
        }
        if (idx >= 0 && idx < wb.getNumberOfSheets() - 1) {
            wb.setSheetOrder(wb.getSheetName(idx), wb.getNumberOfSheets() - 1);
        }
    }

    private static void patchSummaryExportBanner(Workbook wb, String versionNo) {
        Sheet summary = findSheet(wb, "总结", null);
        if (summary == null) {
            return;
        }
        String stamp = java.time.LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
        String title = "版本 " + versionNo + "  ·  导出 " + stamp
                + "  ·  周列 " + PpSummaryReportWindow.rangeLabel();
        Row r1 = summary.getRow(0);
        if (r1 == null) {
            r1 = summary.createRow(0);
        }
        Cell c = r1.getCell(1);
        if (c == null) {
            c = r1.getCell(0);
        }
        if (c == null) {
            c = r1.createCell(1);
        }
        c.setCellValue(title);
    }

    /** 汇总导出：总结为第一个 sheet。 */
    private static void moveSummarySheetToFirst(Workbook wb) {
        Sheet summary = findSheet(wb, "总结", null);
        if (summary != null) {
            wb.setSheetOrder(summary.getSheetName(), 0);
        }
    }

    /** 良率「填写规则」E1:N2 横合并（与 2026 模版一致）。 */
    private static void ensureYieldInstructionMerge(Sheet sheet) {
        if (!(sheet instanceof XSSFSheet)) {
            return;
        }
        int r0 = 0;
        int r1 = 1;
        int c0 = 4;
        int c1 = 13;
        CellRangeAddress want = new CellRangeAddress(r0, r1, c0, c1);
        for (int i = sheet.getNumMergedRegions() - 1; i >= 0; i--) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (region.getFirstColumn() == c0 && region.getLastColumn() == c1
                    && region.getFirstRow() <= r1 && region.getLastRow() >= r0) {
                return;
            }
        }
        sheet.addMergedRegion(want);
        applyRegionBorder(sheet, want);
    }

    /** 全量投产明细：按 PC 排序重写数据区，保留模版单元格样式。 */
    private int patchDetailFull(Sheet sheet, String user, String versionNo) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT RowNo, JoinColA, JoinColB, JoinColC, JoinColD, PC, ProductFamily, PM, ProjectName, "
                        + "ProjectCode, BatchQty, LineType, ProcessStage, ProcessSub, PriorityLevel, Item, PeriodColNo, "
                        + "PeriodKind, PeriodDate, QtyValue FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=? "
                        + "ORDER BY RowNo, PeriodColNo", user, versionNo);
        if (rows.isEmpty()) {
            return 0;
        }
        Map<Integer, Map<String, Object>> meta = new LinkedHashMap<>();
        Map<Integer, Map<Integer, BigDecimal>> byCol = new LinkedHashMap<>();
        Map<Integer, Map<LocalDate, BigDecimal>> weeks = new LinkedHashMap<>();
        for (Map<String, Object> r : rows) {
            int rowNo = intVal(r.get("RowNo"));
            meta.putIfAbsent(rowNo, r);
            BigDecimal qty = dec(r.get("QtyValue"));
            if (qty == null) {
                continue;
            }
            byCol.computeIfAbsent(rowNo, k -> new HashMap<>()).put(intVal(r.get("PeriodColNo")), qty);
            if (PpPeriodHeader.KIND_WEEK.equals(str(r.get("PeriodKind")))) {
                LocalDate d = toLocalDate(r.get("PeriodDate"));
                if (d != null) {
                    weeks.computeIfAbsent(rowNo, k -> new HashMap<>()).put(d, qty);
                }
            }
        }
        PpSheetLayout layout = layoutFromSheet(sheet, YIELD_HEADER_ROW);
        Map<String, Integer> headerCols = scanHeaderColumns(sheet, YIELD_HEADER_ROW, layout.itemCol + 1);
        List<Integer> weekCols = weekColumns(sheet, YIELD_HEADER_ROW, layout.itemCol + 1);
        int lastCol = lastUsedCol(sheet, YIELD_HEADER_ROW);
        Map<String, Map<String, Object>> lineCanon = PpProjectLineCanon.index(meta.values());
        int seq = 0;
        List<Map<String, Object>> mergeMeta = new ArrayList<>();
        List<Integer> orderedRowNos = PpDetailExportOrder.sortRowNosByPcThenRowNo(meta);
        Map<LocalDate, Integer> dateToCol = weekDateToCol(sheet, YIELD_HEADER_ROW, weekCols);
        for (int rowNo : orderedRowNos) {
            Map<String, Object> m = meta.get(rowNo);
            if (m == null || str(m.get("PC")).isEmpty()) {
                continue;
            }
            Map<String, Object> exportM = PpProjectLineCanon.exportMeta(m, lineCanon);
            seq++;
            int excelRow = DETAIL_DATA_START + seq - 1;
            writeProjectFields(sheet, excelRow, layout, exportM, true);
            mergeMeta.add(PpExportProjectMerge.metaFromDbRow(exportM));
            Map<LocalDate, BigDecimal> qtyByDate = weeks.getOrDefault(rowNo, Collections.emptyMap());
            java.util.Set<Integer> manualCols = new java.util.HashSet<>();
            for (Map.Entry<LocalDate, BigDecimal> pe : qtyByDate.entrySet()) {
                Integer colNo = dateToCol.get(pe.getKey());
                if (pe.getValue() == null || colNo == null || !weekCols.contains(colNo)) {
                    continue;
                }
                manualCols.add(colNo);
                PpCellWriter.set(sheet, excelRow, colNo, pe.getValue());
            }
            PpDetailPeriodFormulas.writeMissingFormulas(sheet, layout, excelRow, exportM, weekCols, manualCols);
            for (int col : weekCols) {
                if (!manualCols.contains(col)) {
                    Row rowObj = sheet.getRow(excelRow - 1);
                    Cell cell = rowObj == null ? null : rowObj.getCell(col - 1);
                    if (cell == null || cell.getCellType() != org.apache.poi.ss.usermodel.CellType.FORMULA) {
                        PpCellWriter.set(sheet, excelRow, col, null);
                    }
                }
            }
            writeMonthAndYearTotals(sheet, excelRow, weeks.get(rowNo), headerCols, true);
        }
        int lastExcelRow = DETAIL_DATA_START + seq - 1;
        PpExportProjectMerge.applyDetail(sheet, DETAIL_DATA_START, lastExcelRow, layout, mergeMeta);
        clearTrailingRows(sheet, lastExcelRow, layout.joinColStart + 1, lastCol);
        return lastExcelRow;
    }

    /**
     * 旧的 POI 对比摘要。全量导出已改由 {@link PpExportXmlFill} 写入真实周差异。
     */
    private void addDiffSheetExportSummary(Workbook wb, Map<String, Object> diff, String restrictPc) {
        if (diff == null) {
            return;
        }
        String curVersion = String.valueOf(diff.getOrDefault("currentVersion", ""));
        String prevVersion = diff.get("compareVersion") == null ? null : String.valueOf(diff.get("compareVersion"));
        removeExistingDiffSheets(wb);
        Sheet sheet = wb.createSheet(DIFF_SHEET_NAME);
        org.apache.poi.ss.usermodel.CellStyle titleStyle = borderedHeaderStyle(wb);
        titleStyle.setWrapText(true);
        Row r0 = sheet.createRow(0);
        org.apache.poi.ss.usermodel.Cell c0 = r0.createCell(0);
        String compareVer = prevVersion == null || prevVersion.isEmpty() ? "—" : prevVersion;
        c0.setCellValue("投产明细变动摘要：现版 " + curVersion + "  vs  上一版 " + compareVer
                + "  ·  变动行 " + diff.get("totalChanged") + "  ·  净增减 " + diff.get("totalNet"));
        c0.setCellStyle(titleStyle);
        Row r1 = sheet.createRow(1);
        r1.createCell(0).setCellValue(PpProdDetailDiff.DIFF_RULE);
        Row r2 = sheet.createRow(2);
        Object msg = diff.get("message");
        if (prevVersion == null || prevVersion.isEmpty()) {
            r2.createCell(0).setCellValue(msg == null ? "库内暂无可对比的上一版" : String.valueOf(msg));
        } else {
            r2.createCell(0).setCellValue("完整变动明细（全周列）请在网页「投产明细 · 周次差异」查看；导出文件不再展开大表以缩短生成时间。");
        }
        sheet.setColumnWidth(0, 24000);
    }

    private static void removeExistingDiffSheets(Workbook wb) {
        for (int i = wb.getNumberOfSheets() - 1; i >= 0; i--) {
            String n = wb.getSheetName(i);
            if (n == null) {
                continue;
            }
            if (n.contains("较上一版") || n.contains("变动对比") || n.contains("变动差异")) {
                wb.removeSheetAt(i);
            }
        }
    }

    /** 网页/API 用：完整对比 sheet（restrictPc=null 为全部 PC）。 */
    private void addDiffSheet(Workbook wb, Map<String, Object> diff, String restrictPc) {
        if (diff == null) {
            return;
        }
        String curVersion = String.valueOf(diff.getOrDefault("currentVersion", ""));
        String prevVersion = diff.get("compareVersion") == null ? null : String.valueOf(diff.get("compareVersion"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) diff.get("rows");
        @SuppressWarnings("unchecked")
        List<String> weeks = (List<String>) diff.get("weeks");
        @SuppressWarnings("unchecked")
        List<String> weekKeys = (List<String>) diff.get("weekKeys");
        java.time.LocalDate winStart = PpWeekWindow.diffWeekWindowStart();
        java.time.LocalDate winEnd = PpWeekWindow.diffWeekWindowEnd();
        PpExportDiffWeekFilter.Filtered filtered = PpExportDiffWeekFilter.filter(weekKeys, weeks, rows, winStart, winEnd);
        weekKeys = filtered.weekKeys;
        weeks = filtered.weekLabels;

        String sheetName = DIFF_SHEET_NAME;
        removeExistingDiffSheets(wb);
        Sheet sheet = wb.createSheet(sheetName);

        org.apache.poi.ss.usermodel.CellStyle headerStyle = diffBandHeaderStyle(wb);
        org.apache.poi.ss.usermodel.CellStyle headerWrapStyle = diffBandHeaderStyle(wb);
        headerWrapStyle.setWrapText(true);

        org.apache.poi.ss.usermodel.CellStyle prevDataStyle = thinBorderStyle(wb);
        org.apache.poi.ss.usermodel.CellStyle curDataStyle = thinBorderStyle(wb);
        org.apache.poi.ss.usermodel.CellStyle diffBaseStyle = thinBorderStyle(wb);
        org.apache.poi.ss.usermodel.CellStyle diffUpStyle = thinBorderStyle(wb);
        org.apache.poi.ss.usermodel.Font upFont = wb.createFont();
        upFont.setColor(org.apache.poi.ss.usermodel.IndexedColors.GREEN.getIndex());
        upFont.setBold(true);
        diffUpStyle.setFont(upFont);
        org.apache.poi.ss.usermodel.CellStyle diffDownStyle = thinBorderStyle(wb);
        org.apache.poi.ss.usermodel.Font downFont = wb.createFont();
        downFont.setColor(org.apache.poi.ss.usermodel.IndexedColors.RED.getIndex());
        downFont.setBold(true);
        diffDownStyle.setFont(downFont);
        org.apache.poi.ss.usermodel.CellStyle netUpStyle = diffUpStyle;
        org.apache.poi.ss.usermodel.CellStyle netDownStyle = diffDownStyle;

        int metaGroups = PpProdDetailDiffMeta.FIELDS.size();
        int weekGroups = weeks == null ? 0 : weeks.size();
        int fixedCols = metaGroups;
        int totalCols = fixedCols + weekGroups * 3 + 1;
        org.apache.poi.ss.usermodel.CellStyle fixedDataStyle = thinBorderStyle(wb);
        org.apache.poi.ss.usermodel.CellStyle titleStyle = diffTableHeaderStyle(wb);
        titleStyle.setAlignment(HorizontalAlignment.LEFT);
        titleStyle.setWrapText(true);

        Row titleRow = sheet.createRow(0);
        org.apache.poi.ss.usermodel.Cell titleCell = titleRow.createCell(0);
        String compareVer = prevVersion == null ? "—" : prevVersion;
        String scopeNote = (restrictPc == null || restrictPc.isEmpty())
                ? "全部 PC"
                : ("PC「" + restrictPc + "」");
        String weekCut = "  ·  周列 " + winStart + "～" + winEnd;
        titleCell.setCellValue("投产明细变动：现版 " + curVersion + "  vs  上一版 " + compareVer
                + weekCut
                + "  ·  " + scopeNote
                + "  ·  " + PpProdDetailDiff.DIFF_RULE
                + "  ·  变动行 " + diff.get("totalChanged") + "  ·  净增减 " + diff.get("totalNet"));
        titleCell.setCellStyle(titleStyle);
        mergeRegionWithBorder(sheet, 0, 0, 0, totalCols - 1, titleStyle);
        titleRow.setHeightInPoints(24f);

        if (prevVersion == null || prevVersion.isEmpty()) {
            Row hint = sheet.createRow(2);
            hint.createCell(0).setCellValue(String.valueOf(diff.getOrDefault("message", "库内暂无可对比的上一版投产明细")));
            hideDiffBannerRow(sheet, 0);
            hideDiffBannerRow(sheet, 1);
            return;
        }
        if (rows == null || rows.isEmpty()) {
            Row hint = sheet.createRow(2);
            hint.createCell(0).setCellValue("已对比现版 " + curVersion + " 与上一版 " + prevVersion + "，周数量没有差异。");
            hideDiffBannerRow(sheet, 0);
            hideDiffBannerRow(sheet, 1);
            return;
        }

        Row groupRow = sheet.createRow(1);
        Row fieldRow = sheet.createRow(2);
        Row subRow = sheet.createRow(3);
        mergeRegionWithBorder(sheet, 1, 1, 0, fixedCols - 1, headerStyle);
        groupRow.getCell(0).setCellValue("项目信息（固定列，不参与对比）");
        if (weekGroups > 0) {
            mergeRegionWithBorder(sheet, 1, 1, fixedCols, totalCols - 1, headerWrapStyle);
            groupRow.getCell(fixedCols).setCellValue("有数量变动的日期（" + PpProdDetailDiff.DIFF_RULE + "）");
        }
        String prevTag = prevVersion;
        String curTag = curVersion;
        org.apache.poi.ss.usermodel.CellStyle subHeader = diffBandHeaderStyle(wb);
        org.apache.poi.ss.usermodel.CellStyle[] subStyles = {subHeader, subHeader, subHeader};
        String[] subs = {"上一版(" + prevTag + ")", "现版(" + curTag + ")", "差值(现−上)"};
        DateTimeFormatter weekFmt = DateTimeFormatter.ofPattern("yyyy/MM/dd");
        for (int f = 0; f < metaGroups; f++) {
            PpProdDetailDiffMeta.Field mf = PpProdDetailDiffMeta.FIELDS.get(f);
            fieldRow.createCell(f).setCellStyle(headerStyle);
            org.apache.poi.ss.usermodel.Cell label = subRow.createCell(f);
            label.setCellValue(mf.label());
            label.setCellStyle(headerStyle);
        }
        for (int i = 0; i < weekGroups; i++) {
            int base = fixedCols + i * 3;
            String weekLabel = formatDiffWeekLabel(weekKeys.get(i), weeks.get(i), weekFmt);
            fieldRow.createCell(base).setCellValue(weekLabel);
            mergeRegionWithBorder(sheet, 2, 2, base, base + 2, headerStyle);
            for (int j = 0; j < 3; j++) {
                subRow.createCell(base + j).setCellValue(subs[j]);
                subRow.getCell(base + j).setCellStyle(subStyles[j]);
            }
        }
        int netCol = fixedCols + weekGroups * 3;
        fieldRow.createCell(netCol).setCellStyle(headerStyle);
        org.apache.poi.ss.usermodel.Cell netLabel = subRow.createCell(netCol);
        netLabel.setCellValue("净差值(现−上)");
        netLabel.setCellStyle(headerStyle);

        final int filterHeaderRow = 3;
        int dataStartRow = 4;
        int rowIdx = dataStartRow;
        for (Map<String, Object> r : rows) {
            Row row = sheet.createRow(rowIdx++);
            @SuppressWarnings("unchecked")
            Map<String, Object> meta = (Map<String, Object>) r.get("meta");
            for (int f = 0; f < metaGroups; f++) {
                PpProdDetailDiffMeta.Field mf = PpProdDetailDiffMeta.FIELDS.get(f);
                Object val = meta == null ? null : meta.get(mf.key());
                setMetaValue(row, f, val, mf.numeric(), fixedDataStyle);
            }
            @SuppressWarnings("unchecked")
            Map<String, Map<String, BigDecimal>> weekCells =
                    (Map<String, Map<String, BigDecimal>>) r.get("weekCells");
            for (int i = 0; i < weekGroups; i++) {
                int base = fixedCols + i * 3;
                Map<String, BigDecimal> cell = weekCells == null ? null : weekCells.get(weekKeys.get(i));
                BigDecimal d = cell == null ? null : cell.get("diff");
                boolean changed = d != null && d.compareTo(BigDecimal.ZERO) != 0;
                setBorderNum(row, base, changed ? cell.get("prev") : null, prevDataStyle);
                setBorderNum(row, base + 1, changed ? cell.get("cur") : null, curDataStyle);
                org.apache.poi.ss.usermodel.CellStyle ds = !changed ? diffBaseStyle
                        : (d.compareTo(BigDecimal.ZERO) > 0 ? diffUpStyle : diffDownStyle);
                setBorderNum(row, base + 2, changed ? d : null, ds);
            }
            BigDecimal net = (BigDecimal) r.get("netDiff");
            org.apache.poi.ss.usermodel.CellStyle ns = diffBaseStyle;
            if (net != null && net.compareTo(BigDecimal.ZERO) != 0) {
                ns = net.compareTo(BigDecimal.ZERO) > 0 ? netUpStyle : netDownStyle;
            }
            setBorderNum(row, netCol, net, ns);
        }
        mergeDiffMetaBlocks(sheet, dataStartRow, rowIdx - 1, rows);
        groupRow.setHeightInPoints(22f);
        fieldRow.setHeightInPoints(20f);
        subRow.setHeightInPoints(28f);
        for (int f = 0; f < metaGroups; f++) {
            int w = f == 3 ? 6000 : f <= 4 ? 3200 : 2800;
            sheet.setColumnWidth(f, w);
        }
        for (int i = 0; i < weekGroups; i++) {
            int base = fixedCols + i * 3;
            sheet.setColumnWidth(base, 3600);
            sheet.setColumnWidth(base + 1, 3600);
            sheet.setColumnWidth(base + 2, 3200);
        }
        if (weekGroups > 0) {
            sheet.setColumnWidth(netCol, 3600);
        }
        if (rowIdx > dataStartRow) {
            sheet.setAutoFilter(new CellRangeAddress(filterHeaderRow, rowIdx - 1, 0, netCol));
        }
        hideDiffBannerRow(sheet, 0);
        hideDiffBannerRow(sheet, 1);
    }

    private static void hideDiffBannerRow(Sheet sheet, int row0) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            return;
        }
        row.setZeroHeight(true);
        if (row instanceof org.apache.poi.xssf.usermodel.XSSFRow) {
            org.openxmlformats.schemas.spreadsheetml.x2006.main.CTRow ctr =
                    ((org.apache.poi.xssf.usermodel.XSSFRow) row).getCTRow();
            ctr.setHidden(true);
        }
    }

    private static String formatDiffWeekLabel(String weekKey, String fallback, DateTimeFormatter fmt) {
        if (weekKey != null && weekKey.startsWith("W")) {
            try {
                return LocalDate.parse(weekKey.substring(1)).format(fmt);
            } catch (Exception ignored) {
                // use fallback label
            }
        }
        return fallback == null ? "" : fallback;
    }

    private static void mergeRegionWithBorder(Sheet sheet, int r0, int r1, int c0, int c1,
                                              org.apache.poi.ss.usermodel.CellStyle style) {
        for (int r = r0; r <= r1; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                row = sheet.createRow(r);
            }
            for (int c = c0; c <= c1; c++) {
                org.apache.poi.ss.usermodel.Cell cell = row.getCell(c);
                if (cell == null) {
                    cell = row.createCell(c);
                }
                cell.setCellStyle(style);
            }
        }
        if (r0 == r1 && c0 == c1) {
            return;
        }
        sheet.addMergedRegion(new CellRangeAddress(r0, r1, c0, c1));
    }

    private static void applyRegionBorder(Sheet sheet, CellRangeAddress region) {
        RegionUtil.setBorderTop(BorderStyle.THIN, region, sheet);
        RegionUtil.setBorderBottom(BorderStyle.THIN, region, sheet);
        RegionUtil.setBorderLeft(BorderStyle.THIN, region, sheet);
        RegionUtil.setBorderRight(BorderStyle.THIN, region, sheet);
    }

    private static void setMetaValue(Row row, int col, Object val, boolean numeric,
                                     org.apache.poi.ss.usermodel.CellStyle style) {
        org.apache.poi.ss.usermodel.Cell c = row.createCell(col);
        c.setCellStyle(style);
        if (val == null) {
            return;
        }
        if (numeric && val instanceof BigDecimal) {
            c.setCellValue(((BigDecimal) val).doubleValue());
        } else if (val instanceof BigDecimal) {
            c.setCellValue(((BigDecimal) val).doubleValue());
        } else {
            c.setCellValue(String.valueOf(val));
        }
    }

    /** 连续相同制程块合并项目信息列（不含 Item），与投产明细 sheet 一致。 */
    private static void mergeDiffMetaBlocks(Sheet sheet, int dataStartRow, int dataEndRow,
                                            List<Map<String, Object>> rows) {
        if (rows == null || rows.isEmpty() || dataEndRow <= dataStartRow) {
            return;
        }
        int metaGroups = PpProdDetailDiffMeta.FIELDS.size();
        int itemCol = -1;
        for (int i = 0; i < metaGroups; i++) {
            if ("Item".equals(PpProdDetailDiffMeta.FIELDS.get(i).key())) {
                itemCol = i;
                break;
            }
        }
        int blockStart = 0;
        while (blockStart < rows.size()) {
            String key = mergeBlockKey(rows.get(blockStart));
            int blockEnd = blockStart + 1;
            while (blockEnd < rows.size() && key.equals(mergeBlockKey(rows.get(blockEnd)))) {
                blockEnd++;
            }
            if (blockEnd - blockStart > 1) {
                int r0 = dataStartRow + blockStart;
                int r1 = dataStartRow + blockEnd - 1;
                for (int f = 0; f < metaGroups; f++) {
                    if (f == itemCol) {
                        continue;
                    }
                    sheet.addMergedRegion(new CellRangeAddress(r0, r1, f, f));
                }
            }
            blockStart = blockEnd;
        }
    }

    private static String mergeBlockKey(Map<String, Object> row) {
        @SuppressWarnings("unchecked")
        Map<String, Object> meta = (Map<String, Object>) row.get("meta");
        if (meta == null) {
            return "";
        }
        return PpProdDetailDiffMeta.excelMergeBlockKey(meta);
    }

    private static org.apache.poi.ss.usermodel.CellStyle borderedHeaderStyle(Workbook wb) {
        org.apache.poi.ss.usermodel.CellStyle headerStyle = thinBorderStyle(wb);
        org.apache.poi.ss.usermodel.Font headerFont = wb.createFont();
        headerFont.setBold(true);
        headerStyle.setFont(headerFont);
        headerStyle.setFillForegroundColor(org.apache.poi.ss.usermodel.IndexedColors.GREY_25_PERCENT.getIndex());
        headerStyle.setFillPattern(org.apache.poi.ss.usermodel.FillPatternType.SOLID_FOREGROUND);
        return headerStyle;
    }

    /** 较上一版变动差异：表头微软雅黑、居中、无底色。 */
    private static org.apache.poi.ss.usermodel.CellStyle diffTableHeaderStyle(Workbook wb) {
        org.apache.poi.ss.usermodel.CellStyle s = thinBorderStyle(wb);
        org.apache.poi.ss.usermodel.Font f = wb.createFont();
        f.setFontName("\u5fae\u8f6f\u96c5\u9ed1");
        f.setBold(true);
        f.setFontHeightInPoints((short) 9);
        s.setFont(f);
        s.setAlignment(HorizontalAlignment.CENTER);
        s.setVerticalAlignment(VerticalAlignment.CENTER);
        return s;
    }

    /** 变动差异第 3、4 行表头：与 PVA 汇总表一致的深蓝底、白字。 */
    private static org.apache.poi.ss.usermodel.CellStyle diffBandHeaderStyle(Workbook wb) {
        org.apache.poi.ss.usermodel.CellStyle s = thinBorderStyle(wb);
        org.apache.poi.ss.usermodel.Font f = wb.createFont();
        f.setFontName("\u5fae\u8f6f\u96c5\u9ed1");
        f.setBold(true);
        f.setFontHeightInPoints((short) 9);
        f.setColor(org.apache.poi.ss.usermodel.IndexedColors.WHITE.getIndex());
        s.setFont(f);
        s.setAlignment(HorizontalAlignment.CENTER);
        s.setVerticalAlignment(VerticalAlignment.CENTER);
        s.setFillPattern(org.apache.poi.ss.usermodel.FillPatternType.SOLID_FOREGROUND);
        applyFillColor(wb, s, new Color(47, 82, 113));
        return s;
    }

    private static org.apache.poi.ss.usermodel.CellStyle thinBorderStyle(Workbook wb) {
        org.apache.poi.ss.usermodel.CellStyle s = wb.createCellStyle();
        s.setBorderTop(org.apache.poi.ss.usermodel.BorderStyle.THIN);
        s.setBorderBottom(org.apache.poi.ss.usermodel.BorderStyle.THIN);
        s.setBorderLeft(org.apache.poi.ss.usermodel.BorderStyle.THIN);
        s.setBorderRight(org.apache.poi.ss.usermodel.BorderStyle.THIN);
        return s;
    }

    private static org.apache.poi.ss.usermodel.CellStyle fillBorderStyle(Workbook wb, Color bg) {
        org.apache.poi.ss.usermodel.CellStyle s = thinBorderStyle(wb);
        s.setFillPattern(org.apache.poi.ss.usermodel.FillPatternType.SOLID_FOREGROUND);
        applyFillColor(wb, s, bg);
        return s;
    }

    private static org.apache.poi.ss.usermodel.CellStyle fillBorderHeaderStyle(Workbook wb, Color bg) {
        org.apache.poi.ss.usermodel.CellStyle s = fillBorderStyle(wb, bg);
        org.apache.poi.ss.usermodel.Font f = wb.createFont();
        f.setBold(true);
        f.setFontHeightInPoints((short) 9);
        s.setFont(f);
        return s;
    }

    private static void applyFillColor(Workbook wb, org.apache.poi.ss.usermodel.CellStyle s, Color bg) {
        if (bg == null) {
            return;
        }
        if (s instanceof XSSFCellStyle && wb instanceof org.apache.poi.xssf.usermodel.XSSFWorkbook) {
            ((XSSFCellStyle) s).setFillForegroundColor(new XSSFColor(bg, null));
        } else {
            s.setFillForegroundColor(org.apache.poi.ss.usermodel.IndexedColors.GREY_25_PERCENT.getIndex());
        }
    }

    private static void setBorderText(Row row, int col, String text, org.apache.poi.ss.usermodel.CellStyle style) {
        org.apache.poi.ss.usermodel.Cell c = row.createCell(col);
        c.setCellValue(text);
        c.setCellStyle(style);
    }

    private static void setBorderNum(Row row, int col, BigDecimal v, org.apache.poi.ss.usermodel.CellStyle style) {
        org.apache.poi.ss.usermodel.Cell c = row.createCell(col);
        c.setCellStyle(style);
        if (v != null) {
            c.setCellValue(v.doubleValue());
        }
    }

    /** ZIP 后处理：直接从 sheet XML 删 <autoFilter> 元素，确保导出文件无筛选。 */
    private static byte[] stripAutoFilterFromZip(byte[] xlsxBytes) throws java.io.IOException {
        return stripAutoFilterFromZip(xlsxBytes, -1);
    }

    private static byte[] stripAutoFilterFromZip(byte[] xlsxBytes, int preserveSheetXmlNo) throws java.io.IOException {
        java.io.ByteArrayInputStream bin = new java.io.ByteArrayInputStream(xlsxBytes);
        java.io.ByteArrayOutputStream result = new java.io.ByteArrayOutputStream(xlsxBytes.length);
        try (java.util.zip.ZipInputStream zin = new java.util.zip.ZipInputStream(bin);
             java.util.zip.ZipOutputStream zout = new java.util.zip.ZipOutputStream(result)) {
            java.util.zip.ZipEntry entry;
            while ((entry = zin.getNextEntry()) != null) {
                zout.putNextEntry(new java.util.zip.ZipEntry(entry.getName()));
                if (entry.getName().startsWith("xl/worksheets/sheet") && entry.getName().endsWith(".xml")) {
                    String xml = readAll(zin);
                    if (!shouldPreserveAutoFilter(entry.getName(), preserveSheetXmlNo)) {
                        xml = xml.replaceAll("<autoFilter[^>]*/>", "");
                        xml = xml.replaceAll("<autoFilter[^>]*>.*?</autoFilter>", "");
                    }
                    zout.write(xml.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                } else {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = zin.read(buf)) > 0) {
                        zout.write(buf, 0, n);
                    }
                }
                zout.closeEntry();
            }
        }
        return result.toByteArray();
    }

    private static String readAll(java.io.InputStream in) throws java.io.IOException {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            bos.write(buf, 0, n);
        }
        return bos.toString("UTF-8");
    }

    private static boolean shouldPreserveAutoFilter(String entryName, int preserveSheetXmlNo) {
        if (preserveSheetXmlNo <= 0) {
            return false;
        }
        String suffix = "sheet" + preserveSheetXmlNo + ".xml";
        return entryName.endsWith(suffix);
    }

    /** 总结/透视 sheet 保留模版筛选与透视；只清数据 sheet 的 autofilter。 */
    private static void removeAllAutoFilters(Workbook wb) {
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet s = wb.getSheetAt(i);
            String name = s.getSheetName();
            if (DIFF_SHEET_NAME.equals(name) || isPivotOrSummarySheet(name)) {
                continue;
            }
            if (s instanceof org.apache.poi.xssf.usermodel.XSSFSheet) {
                try {
                    ((org.apache.poi.xssf.usermodel.XSSFSheet) s).getCTWorksheet().unsetAutoFilter();
                } catch (Exception ignored) {
                    // 没有 autoFilter 时忽略
                }
            }
        }
    }

    private static void removeBetaRampSheets(Workbook wb) {
        for (int i = wb.getNumberOfSheets() - 1; i >= 0; i--) {
            String name = wb.getSheetName(i);
            if (name == null) {
                continue;
            }
            String s = name.toLowerCase(java.util.Locale.ROOT);
            if (s.contains("beta") && s.contains("ramp")) {
                wb.removeSheetAt(i);
            }
        }
    }

    private static void removeLabOutputSheets(Workbook wb) {
        for (int i = wb.getNumberOfSheets() - 1; i >= 0; i--) {
            String name = wb.getSheetName(i);
            if (name != null && name.toUpperCase(java.util.Locale.ROOT).contains("LAB") && name.contains("投产")) {
                wb.removeSheetAt(i);
            }
        }
    }

    /** PC 导出只保留良率、投产明细与 _PVA。 */
    private static void trimWorkbookForPcExport(Workbook wb, List<Sheet> projectSheets, Sheet yield, Sheet detail) {
        java.util.Set<String> keep = new java.util.LinkedHashSet<>();
        if (projectSheets != null) {
            for (Sheet s : projectSheets) {
                if (s != null) {
                    keep.add(s.getSheetName());
                }
            }
        }
        if (yield != null) {
            keep.add(yield.getSheetName());
        }
        if (detail != null) {
            keep.add(detail.getSheetName());
        }
        keep.add(PpPlanScope.META_SHEET);
        for (int i = wb.getNumberOfSheets() - 1; i >= 0; i--) {
            String name = wb.getSheetName(i);
            if (!keep.contains(name)) {
                wb.removeSheetAt(i);
            }
        }
    }

    /** 识别项目类型 Sheet（与导入一致）。 */
    private static List<Sheet> detectProjectSheets(Workbook wb) {
        List<Sheet> list = new java.util.ArrayList<>();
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

    private static boolean isPivotOrSummarySheet(String name) {
        if (name == null) {
            return false;
        }
        return name.contains("总结") || name.contains("投产汇总") || name.contains("项目投产汇总");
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
        String n = sheetName.trim().replace("项目", "").replaceAll("\\s+", "");
        return n.isEmpty() ? sheetName.trim() : n;
    }

    private void patchProjectSheet(Sheet sheet, String projectType, String user, String versionNo) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT RowNo, Item, ItemSort, PC, ProductFamily, PM, ProjectName, ProjectCode, BatchQty, LineType, "
                        + "ProcessStage, ProcessSub, PeriodColNo, PeriodKind, PeriodLabel, PeriodDate, QtyValue "
                        + "FROM dbo.PP_BetaRamp WHERE UploadUser=? AND VersionNo=? AND ProjectType=? "
                        + "ORDER BY RowNo, ItemSort, PeriodColNo", user, versionNo, projectType);
        if (rows.isEmpty()) {
            return;
        }
        Map<Integer, Map<String, Object>> meta = new LinkedHashMap<>();
        Map<Integer, Map<Integer, BigDecimal>> byCol = new LinkedHashMap<>();
        Map<Integer, Map<LocalDate, BigDecimal>> weeks = new LinkedHashMap<>();
        int maxRowNo = 0;
        for (Map<String, Object> r : rows) {
            int rowNo = intVal(r.get("RowNo"));
            maxRowNo = Math.max(maxRowNo, rowNo);
            meta.putIfAbsent(rowNo, r);
            BigDecimal qty = dec(r.get("QtyValue"));
            if (qty == null) {
                continue;
            }
            int colNo = intVal(r.get("PeriodColNo"));
            byCol.computeIfAbsent(rowNo, k -> new HashMap<>()).put(colNo, qty);
            if (PpPeriodHeader.KIND_WEEK.equals(str(r.get("PeriodKind")))) {
                LocalDate d = toLocalDate(r.get("PeriodDate"));
                if (d != null) {
                    weeks.computeIfAbsent(rowNo, k -> new HashMap<>()).put(d, qty);
                }
            }
        }
        PpSheetLayout layout = layoutFromSheet(sheet, BETA_HEADER_ROW);
        Map<String, Integer> headerCols = scanHeaderColumns(sheet, BETA_HEADER_ROW, layout.itemCol + 1);
        for (Map.Entry<Integer, Map<String, Object>> e : meta.entrySet()) {
            int rowNo = e.getKey();
            int excelRow = BETA_DATA_START + rowNo - 1;
            Map<String, Object> m = e.getValue();
            writeProjectFields(sheet, excelRow, layout, m, false);
            Map<Integer, BigDecimal> cols = byCol.getOrDefault(rowNo, Collections.<Integer, BigDecimal>emptyMap());
            for (Map.Entry<Integer, BigDecimal> pe : cols.entrySet()) {
                PpCellWriter.set(sheet, excelRow, pe.getKey(), pe.getValue());
            }
            writeMonthAndYearTotals(sheet, excelRow, weeks.get(rowNo), headerCols, false);
        }
        int lastExcelRow = BETA_DATA_START + maxRowNo - 1;
        int lastCol = lastUsedCol(sheet, BETA_HEADER_ROW);
        clearTrailingRows(sheet, lastExcelRow, layout.pcCol + 1, lastCol);
        PpExportProjectMerge.apply(sheet, BETA_DATA_START, lastExcelRow, layout,
                orderedMetaRows(meta, maxRowNo));
    }

    private int patchYield(Sheet sheet, String user, String versionNo) {
        return patchYieldFiltered(sheet, user, versionNo, null);
    }

    private int patchYieldPc(Sheet sheet, String user, String versionNo, String restrictPc) {
        return patchYieldFiltered(sheet, user, versionNo, restrictPc);
    }

    /** 个人导出良率行数（按项目+制程去重，与 patchYieldFiltered 一致）。 */
    private int countYieldExportLines(String user, String versionNo, String restrictPc) {
        StringBuilder yieldSql = new StringBuilder(
                "SELECT DISTINCT RowNo, PC, ProjectName, ProjectCode, BatchQty, LineType, ProcessStage, ProcessSub "
                        + "FROM dbo.PP_Yield WHERE UploadUser=? AND VersionNo=? ");
        List<Object> yieldArgs = new ArrayList<>();
        yieldArgs.add(user);
        yieldArgs.add(versionNo);
        if (restrictPc != null && !restrictPc.isEmpty()) {
            PpPlanScope.appendYieldPcScope(yieldSql, yieldArgs, jdbc, user, versionNo, restrictPc);
        }
        List<Map<String, Object>> rows = jdbc.queryForList(yieldSql.toString(), yieldArgs.toArray());
        if (rows.isEmpty()) {
            return 0;
        }
        java.util.Set<String> detailProjects = restrictPc == null ? null
                : PpPlanScope.detailProjectNamesForPc(jdbc, user, versionNo, restrictPc);
        java.util.Set<String> detailCodes = restrictPc == null ? null
                : PpPlanScope.detailProjectCodesForPc(jdbc, user, versionNo, restrictPc);
        Map<Integer, Map<String, Object>> meta = new LinkedHashMap<>();
        for (Map<String, Object> r : rows) {
            if (restrictPc != null && !PpPlanScope.yieldRowVisible(restrictPc, r.get("PC"), r.get("ProjectName"),
                    r.get("ProjectCode"), detailProjects, detailCodes)) {
                continue;
            }
            meta.putIfAbsent(intVal(r.get("RowNo")), r);
        }
        return PpProjectLineCanon.index(meta.values()).size();
    }

    private int patchYieldFiltered(Sheet sheet, String user, String versionNo, String restrictPc) {
        StringBuilder yieldSql = new StringBuilder(
                "SELECT RowNo, JoinColA, JoinColB, JoinColC, JoinColD, PC, ProductFamily, PM, ProjectName, "
                        + "ProjectCode, BatchQty, LineType, ProcessStage, ProcessSub, Item, PeriodColNo, PeriodKind, "
                        + "PeriodDate, YieldValue FROM dbo.PP_Yield WHERE UploadUser=? AND VersionNo=? ");
        List<Object> yieldArgs = new ArrayList<>();
        yieldArgs.add(user);
        yieldArgs.add(versionNo);
        if (restrictPc != null && !restrictPc.isEmpty()) {
            PpPlanScope.appendYieldPcScope(yieldSql, yieldArgs, jdbc, user, versionNo, restrictPc);
        }
        yieldSql.append(" ORDER BY RowNo, PeriodColNo");
        List<Map<String, Object>> rows = jdbc.queryForList(yieldSql.toString(), yieldArgs.toArray());
        if (rows.isEmpty()) {
            return YIELD_DATA_START - 1;
        }
        java.util.Set<String> detailProjects = restrictPc == null ? null
                : PpPlanScope.detailProjectNamesForPc(jdbc, user, versionNo, restrictPc);
        java.util.Set<String> detailCodes = restrictPc == null ? null
                : PpPlanScope.detailProjectCodesForPc(jdbc, user, versionNo, restrictPc);
        Map<Integer, Map<String, Object>> meta = new LinkedHashMap<>();
        Map<String, Map<LocalDate, BigDecimal>> weeksByProject = new LinkedHashMap<>();
        Map<String, Integer> projectLineRank = new HashMap<>();
        int maxRowNo = 0;
        for (Map<String, Object> r : rows) {
            if (restrictPc != null && !PpPlanScope.yieldRowVisible(restrictPc, r.get("PC"), r.get("ProjectName"),
                    r.get("ProjectCode"), detailProjects, detailCodes)) {
                continue;
            }
            int rowNo = intVal(r.get("RowNo"));
            maxRowNo = Math.max(maxRowNo, rowNo);
            meta.putIfAbsent(rowNo, r);
            BigDecimal y = dec(r.get("YieldValue"));
            LocalDate d = toLocalDate(r.get("PeriodDate"));
            if (y == null || d == null) {
                continue;
            }
            String projectKey = PpProjectLineCanon.projectProcessKey(r);
            int rank = PpProjectLineCanon.lineRank(r.get("LineType"));
            Integer prevRank = projectLineRank.get(projectKey);
            Map<LocalDate, BigDecimal> byDate = weeksByProject.computeIfAbsent(projectKey, k -> new HashMap<>());
            if (prevRank == null || rank < prevRank) {
                projectLineRank.put(projectKey, rank);
                byDate.clear();
                byDate.put(d, y);
            } else if (prevRank != null && rank == prevRank) {
                byDate.putIfAbsent(d, y);
            }
        }
        PpSheetLayout layout = layoutFromSheet(sheet, YIELD_HEADER_ROW);
        List<Integer> weekCols = weekColumns(sheet, YIELD_HEADER_ROW, layout.itemCol + 1);
        Map<LocalDate, Integer> dateToCol = weekDateToCol(sheet, YIELD_HEADER_ROW, weekCols);
        Map<String, Map<String, Object>> lineCanon = PpProjectLineCanon.index(meta.values());
        List<Map<String, Object>> yieldRows = new ArrayList<>(lineCanon.values());
        yieldRows.sort(java.util.Comparator.comparing(PpProjectLineCanon::projectProcessKey));
        int seq = 0;
        for (Map<String, Object> m : yieldRows) {
            seq++;
            int excelRow = YIELD_DATA_START + seq - 1;
            Map<String, Object> exportM = PpProjectLineCanon.exportMeta(m, lineCanon);
            writeProjectFields(sheet, excelRow, layout, exportM, false);
            Map<LocalDate, BigDecimal> qtyByDate = weeksByProject.getOrDefault(
                    PpProjectLineCanon.projectProcessKey(m), Collections.emptyMap());
            for (Map.Entry<LocalDate, BigDecimal> pe : qtyByDate.entrySet()) {
                Integer col = dateToCol.get(pe.getKey());
                if (col != null && pe.getValue() != null && weekCols.contains(col)) {
                    PpCellWriter.set(sheet, excelRow, col, pe.getValue());
                }
            }
        }
        int lastExcelRow = seq == 0 ? YIELD_DATA_START - 1 : YIELD_DATA_START + seq - 1;
        clearTrailingRows(sheet, lastExcelRow, layout.joinColStart + 1, lastUsedCol(sheet, YIELD_HEADER_ROW));
        PpExportProjectMerge.clearMetaMerges(sheet, YIELD_DATA_START, lastExcelRow, layout);
        return lastExcelRow;
    }

    private int countPcRows(String table, String user, String versionNo, String restrictPc) {
        StringBuilder sql = new StringBuilder(
                "SELECT COUNT(DISTINCT RowNo) FROM dbo." + table + " WHERE UploadUser=? AND VersionNo=? ");
        List<Object> args = new ArrayList<>();
        args.add(user);
        args.add(versionNo);
        if (restrictPc != null && !restrictPc.isEmpty()) {
            if ("PP_Yield".equals(table)) {
                PpPlanScope.appendYieldPcScope(sql, args, jdbc, user, versionNo, restrictPc);
            } else {
                sql.append(" AND ").append(PpPlanScope.PC_MATCH_SQL);
                PpPlanScope.addPcMatchArgs(args, restrictPc);
            }
        }
        Integer n = jdbc.queryForObject(sql.toString(), Integer.class, args.toArray());
        return n == null ? 0 : n;
    }

    static final class DetailPatchResult {
        final int hiddenBase;
        /** 样式/裁剪：最后一周列（1-based），个人导出不含月 Total。 */
        final int paintLastCol1;
        final int lastExcelRow;
        final List<PpModuleInputFormulas.RowRef> placed;
        final List<Map<String, Object>> placedMeta;
        final List<Integer> weekCols;

        DetailPatchResult(int hiddenBase, int paintLastCol1, int lastExcelRow,
                          List<PpModuleInputFormulas.RowRef> placed,
                          List<Map<String, Object>> placedMeta, List<Integer> weekCols) {
            this.hiddenBase = hiddenBase;
            this.paintLastCol1 = paintLastCol1;
            this.lastExcelRow = lastExcelRow;
            this.placed = placed;
            this.placedMeta = placedMeta;
            this.weekCols = weekCols;
        }
    }

    private DetailPatchResult patchDetailPc(Sheet sheet, String user, String versionNo, String restrictPc,
                                            String exportStamp) {
        StringBuilder detailSql = new StringBuilder(
                "SELECT RowNo, JoinColA, JoinColB, JoinColC, JoinColD, PC, ProductFamily, PM, ProjectName, "
                        + "ProjectCode, BatchQty, LineType, ProcessStage, ProcessSub, PriorityLevel, Item, PeriodColNo, "
                        + "PeriodKind, PeriodDate, QtyValue, NoteText FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=? ");
        List<Object> detailArgs = new ArrayList<>();
        detailArgs.add(user);
        detailArgs.add(versionNo);
        if (restrictPc != null && !restrictPc.isEmpty()) {
            detailSql.append(" AND ").append(PpPlanScope.PC_MATCH_SQL);
            PpPlanScope.addPcMatchArgs(detailArgs, restrictPc);
        }
        detailSql.append(" ORDER BY RowNo, PeriodColNo");
        List<Map<String, Object>> rows = jdbc.queryForList(detailSql.toString(), detailArgs.toArray());
        if (rows.isEmpty()) {
            return new DetailPatchResult(0, 0, DETAIL_DATA_START, List.of(), List.of(), List.of());
        }
        Map<Integer, Map<String, Object>> meta = new LinkedHashMap<>();
        Map<Integer, Map<LocalDate, BigDecimal>> weeks = new LinkedHashMap<>();
        Map<Integer, Map<LocalDate, String>> notesByDate = new LinkedHashMap<>();
        for (Map<String, Object> r : rows) {
            if (!PpPlanScope.pcMatches(restrictPc, r.get("PC"))) {
                continue;
            }
            int rowNo = intVal(r.get("RowNo"));
            meta.putIfAbsent(rowNo, r);
            LocalDate d = toLocalDate(r.get("PeriodDate"));
            if (d == null) {
                d = PpPeriodHeader.parseWeekLabel(str(r.get("PeriodLabel")));
            }
            String note = str(r.get("NoteText"));
            if (!note.isEmpty() && d != null) {
                notesByDate.computeIfAbsent(rowNo, k -> new HashMap<>()).put(d, note);
            }
            if (!PpPeriodHeader.KIND_WEEK.equals(str(r.get("PeriodKind"))) || d == null) {
                continue;
            }
            BigDecimal qty = dec(r.get("QtyValue"));
            if (qty != null) {
                weeks.computeIfAbsent(rowNo, k -> new HashMap<>()).put(d, qty);
            }
        }
        if (meta.isEmpty()) {
            throw new IllegalArgumentException("当前版本下没有 PC「" + restrictPc + "」的投产明细行");
        }
        PpSheetLayout layout = layoutFromSheet(sheet, YIELD_HEADER_ROW);
        List<Integer> weekCols = weekColumns(sheet, YIELD_HEADER_ROW, layout.itemCol + 1);
        Map<LocalDate, Integer> dateToCol = weekDateToCol(sheet, YIELD_HEADER_ROW, weekCols);
        int lastWeekCol1 = weekCols.isEmpty() ? detailExportLastCol(sheet, YIELD_HEADER_ROW, versionNo)
                : weekCols.get(weekCols.size() - 1);
        int rollupEnd0 = PpExportSheetStyles.detailRollupEndCol0(sheet, YIELD_HEADER_ROW);
        int paintLastCol1 = rollupEnd0 >= 0 ? rollupEnd0 + 1 : lastWeekCol1;
        int hiddenBase = rollupEnd0 >= 0 ? rollupEnd0 + 2 : lastWeekCol1 + 1;
        Row header = sheet.getRow(YIELD_HEADER_ROW - 1);
        if (header != null) {
            PpCellWriter.set(sheet, YIELD_HEADER_ROW, hiddenBase, PpPlanScope.HIDDEN_ROW_NO);
            PpCellWriter.set(sheet, YIELD_HEADER_ROW, hiddenBase + 1, PpPlanScope.HIDDEN_VERSION);
            PpCellWriter.set(sheet, YIELD_HEADER_ROW, hiddenBase + 2, PpPlanScope.HIDDEN_STAMP);
        }
        int lastCol = hiddenBase + 2;
        int clearEnd = Math.min(DETAIL_DATA_START + meta.size() + 120, DETAIL_DATA_START + 4000);
        PpCellWriter.clearRange(sheet, DETAIL_DATA_START, clearEnd, 1, lastCol);
        Map<String, Map<String, Object>> lineCanon = PpProjectLineCanon.index(meta.values());
        int seq = 0;
        List<Map<String, Object>> mergeMeta = new ArrayList<>();
        List<PpModuleInputFormulas.RowRef> placed = new ArrayList<>();
        List<Map<String, Object>> placedMeta = new ArrayList<>();
        List<Integer> orderedRowNos = PpDetailExportOrder.sortRowNosByPcThenRowNo(meta);
        List<Map<String, Object>> scopeMeta = new ArrayList<>();
        for (int rn : orderedRowNos) {
            Map<String, Object> m0 = meta.get(rn);
            if (m0 != null && !str(m0.get("PC")).isEmpty()) {
                scopeMeta.add(PpProjectLineCanon.exportMeta(m0, lineCanon));
            }
        }
        CellStyle hiddenText = null;
        for (int rowNo : orderedRowNos) {
            Map<String, Object> m = meta.get(rowNo);
            if (m == null || str(m.get("PC")).isEmpty()) {
                continue;
            }
            Map<String, Object> exportM = PpProjectLineCanon.exportMeta(m, lineCanon);
            seq++;
            int excelRow = DETAIL_DATA_START + seq - 1;
            writeProjectFields(sheet, excelRow, layout, exportM, true);
            mergeMeta.add(PpExportProjectMerge.metaFromDbRow(exportM));
            Map<LocalDate, BigDecimal> qtyByDate = weeks.getOrDefault(rowNo, Collections.emptyMap());
            Map<LocalDate, String> rowNotes = notesByDate.getOrDefault(rowNo, Collections.emptyMap());
            PpDetailNotes.markWeekNotes(excelRow, dateToCol, rowNotes);
            java.util.Set<Integer> manual = new java.util.HashSet<>();
            for (Map.Entry<LocalDate, BigDecimal> pe : qtyByDate.entrySet()) {
                Integer colNo = dateToCol.get(pe.getKey());
                if (pe.getValue() == null || colNo == null || colNo >= hiddenBase || !weekCols.contains(colNo)) {
                    continue;
                }
                String note = rowNotes.getOrDefault(pe.getKey(), "");
                LocalDate wd = pe.getKey();
                boolean past = PpWeekWindow.isHistoricalWeek(wd);
                if (!past && !PpDetailExportFormulas.writeDbWeekQty(exportM, scopeMeta, note, true)) {
                    continue;
                }
                manual.add(colNo);
                PpCellWriter.set(sheet, excelRow, colNo, pe.getValue());
            }
            placed.add(new PpModuleInputFormulas.RowRef(excelRow, exportM, manual, layout.processSubCol + 1));
            placedMeta.add(exportM);
            if (hiddenText == null) {
                hiddenText = sheet.getWorkbook().createCellStyle();
                hiddenText.setDataFormat(sheet.getWorkbook().createDataFormat().getFormat("@"));
            }
            setHiddenText(sheet, excelRow, hiddenBase, rowNo, hiddenText);
            setHiddenText(sheet, excelRow, hiddenBase + 1, versionNo, hiddenText);
            setHiddenText(sheet, excelRow, hiddenBase + 2, exportStamp == null ? "" : exportStamp, hiddenText);
        }
        PpDetailExportFormulas.applyWeekFormulas(sheet, layout, placed, placedMeta, weekCols);
        int lastExcelRow = DETAIL_DATA_START + seq - 1;
        if (seq > 0) {
            PpExportProjectMerge.applyDetail(sheet, DETAIL_DATA_START, lastExcelRow, layout, mergeMeta);
        }
        Row banner = sheet.getRow(0);
        if (banner == null) {
            banner = sheet.createRow(0);
        }
        banner.setHeightInPoints(22f);
        Row headerBand = sheet.getRow(1);
        if (headerBand == null) {
            headerBand = sheet.createRow(1);
        }
        if (headerBand.getHeightInPoints() < 22f) {
            headerBand.setHeightInPoints(22f);
        }
        focusDetailTop(sheet, layout.itemCol);
        return new DetailPatchResult(hiddenBase, paintLastCol1, lastExcelRow, placed, placedMeta, weekCols);
    }

    /** POI 按行删除会极慢。写出后从明细 sheet XML 去掉数据区之后的行。 */
    static byte[] dropRowsAfterInZip(byte[] xlsx, String detailSheetName, int lastExcelRow1) throws java.io.IOException {
        if (xlsx == null || lastExcelRow1 <= 0) {
            return xlsx;
        }
        java.util.Map<String, byte[]> zip = new java.util.LinkedHashMap<>();
        try (java.util.zip.ZipInputStream zis = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(xlsx))) {
            java.util.zip.ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                zip.put(entry.getName(), zis.readAllBytes());
            }
        }
        String part = com.pva.service.PvaInventoryXlsmExporter.resolveWorksheetPartPath(zip, detailSheetName);
        byte[] sheetXml = zip.get(part);
        if (sheetXml == null) {
            return xlsx;
        }
        String xml = new String(sheetXml, java.nio.charset.StandardCharsets.UTF_8);
        xml = dropRowElementsAfter(xml, lastExcelRow1);
        xml = trimMergeRefs(xml, lastExcelRow1);
        xml = xml.replaceAll("<dimension ref=\"[^\"]+\"", "<dimension ref=\"A1:DX" + lastExcelRow1 + "\"");
        zip.put(part, xml.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream(xlsx.length);
        try (java.util.zip.ZipOutputStream zos = new java.util.zip.ZipOutputStream(bos)) {
            for (java.util.Map.Entry<String, byte[]> e : zip.entrySet()) {
                zos.putNextEntry(new java.util.zip.ZipEntry(e.getKey()));
                zos.write(e.getValue());
                zos.closeEntry();
            }
        }
        return bos.toByteArray();
    }

    static String dropRowElementsAfter(String xml, int lastExcelRow1) {
        StringBuilder out = new StringBuilder(xml.length());
        int i = 0;
        while (i < xml.length()) {
            int rowAt = xml.indexOf("<row", i);
            if (rowAt < 0) {
                out.append(xml.substring(i));
                break;
            }
            out.append(xml.substring(i, rowAt));
            int tagEnd = xml.indexOf('>', rowAt);
            if (tagEnd < 0) {
                out.append(xml.substring(rowAt));
                break;
            }
            String open = xml.substring(rowAt, tagEnd + 1);
            int rowNo = rowNumberAttr(open);
            int end;
            if (open.endsWith("/>")) {
                end = tagEnd + 1;
            } else {
                int close = xml.indexOf("</row>", tagEnd);
                if (close < 0) {
                    out.append(xml.substring(rowAt));
                    break;
                }
                end = close + "</row>".length();
            }
            if (rowNo <= 0 || rowNo <= lastExcelRow1) {
                out.append(xml.substring(rowAt, end));
            }
            i = end;
        }
        return out.toString();
    }

    static String trimMergeRefs(String xml, int lastExcelRow1) {
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("<mergeCell ref=\"([A-Z]+)(\\d+):([A-Z]+)(\\d+)\"/>").matcher(xml);
        StringBuffer sb = new StringBuffer();
        while (matcher.find()) {
            int r1 = Integer.parseInt(matcher.group(2));
            int r2 = Integer.parseInt(matcher.group(4));
            if (r1 > lastExcelRow1) {
                matcher.appendReplacement(sb, "");
            } else if (r2 > lastExcelRow1) {
                matcher.appendReplacement(sb, "<mergeCell ref=\"" + matcher.group(1) + r1 + ":"
                        + matcher.group(3) + lastExcelRow1 + "\"/>");
            } else {
                matcher.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(matcher.group(0)));
            }
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    private static int rowNumberAttr(String openTag) {
        int at = openTag.indexOf(" r=\"");
        if (at < 0) {
            return -1;
        }
        int start = at + 4;
        int end = start;
        while (end < openTag.length() && Character.isDigit(openTag.charAt(end))) {
            end++;
        }
        if (end == start) {
            return -1;
        }
        return Integer.parseInt(openTag.substring(start, end));
    }

    /**
     * 导出默认冻结：日期表头行 + 至 Item 列（含）。
     * 上传模版若把冻结停在很靠后的列/行，打开时按钮在视野外，这里改回表头。
     */
    private static void focusDetailTop(Sheet sheet, int itemCol1Based) {
        if (!(sheet instanceof XSSFSheet)) {
            return;
        }
        CTWorksheet ct = ((XSSFSheet) sheet).getCTWorksheet();
        if (ct.getSheetViews() == null || ct.getSheetViews().sizeOfSheetViewArray() == 0) {
            return;
        }
        CTSheetView view = ct.getSheetViews().getSheetViewArray(0);
        view.setTopLeftCell("A1");
        CTPane pane = view.isSetPane() ? view.getPane() : view.addNewPane();
        int x = Math.max(itemCol1Based, 1);
        int y = 3;
        pane.setXSplit(x);
        pane.setYSplit(y);
        pane.setActivePane(org.openxmlformats.schemas.spreadsheetml.x2006.main.STPane.BOTTOM_RIGHT);
        pane.setState(org.openxmlformats.schemas.spreadsheetml.x2006.main.STPaneState.FROZEN);
        String col = org.apache.poi.ss.util.CellReference.convertNumToColString(Math.max(x, 0));
        pane.setTopLeftCell(col + (y + 1));
        view.setTopLeftCell("A1");
    }

    /** 清空/改值会拆散共享公式组，Excel 打开就会删公式。落盘前改成普通公式或去掉失效公式。 */
    private static void flattenSharedFormulas(Sheet sheet) {
        java.util.List<XSSFCell> slaves = new java.util.ArrayList<>();
        java.util.List<XSSFCell> masters = new java.util.ArrayList<>();
        for (Row row : sheet) {
            if (row == null) {
                continue;
            }
            for (Cell cell : row) {
                if (cell == null || cell.getCellType() != CellType.FORMULA || !(cell instanceof XSSFCell)) {
                    continue;
                }
                XSSFCell xc = (XSSFCell) cell;
                CTCellFormula f = xc.getCTCell().getF();
                if (f == null || f.getT() != STCellFormulaType.SHARED) {
                    continue;
                }
                String body = f.getStringValue();
                if (body != null && !body.trim().isEmpty()) {
                    masters.add(xc);
                } else {
                    slaves.add(xc);
                }
            }
        }
        for (XSSFCell xc : slaves) {
            rewriteSharedAsNormal(xc);
        }
        for (XSSFCell xc : masters) {
            rewriteSharedAsNormal(xc);
        }
    }

    private static void rewriteSharedAsNormal(XSSFCell xc) {
        String formula = null;
        try {
            formula = xc.getCellFormula();
        } catch (Exception ignored) {
            formula = null;
        }
        if (formula == null || formula.trim().isEmpty()) {
            xc.setBlank();
            return;
        }
        try {
            xc.setCellFormula(formula);
        } catch (Exception ignored) {
            xc.setBlank();
        }
    }

    /** 与 {@link com.pva.proddemand.PpProdDetailSubmitImporter} 数据起始行（POI 0-based 行号 3 = Excel 第 4 行）一致。 */
    private static final int DATA_START_ROW_FOR_IMPORT = DETAIL_DATA_START - 1;

    /** 勿用 sheet.getLastRowNum() 扫尾：模版常有大量空行，会卡死导出。 */
    private static void clearTrailingRows(Sheet sheet, int lastExcelRow1, int fromCol1, int toCol1) {
        int end = lastExcelRow1 + 50;
        PpCellWriter.clearRange(sheet, lastExcelRow1 + 1, end, fromCol1, toCol1);
    }

    private static void writePvaConfig(Workbook wb, String versionNo, String exportStamp, String apiBase, String mc,
                                       String detailSheetName, int hiddenRowNoCol1, int dataStartRow1,
                                       int headerRow1) {
        Sheet cfg = wb.getSheet(PpPlanScope.META_SHEET);
        if (cfg == null) {
            cfg = wb.createSheet(PpPlanScope.META_SHEET);
        }
        // PpCellWriter 为 1-based 行列（与 Excel 一致）
        PpCellWriter.set(cfg, 1, 1, "VersionNo");
        PpCellWriter.set(cfg, 1, 2, versionNo);
        PpCellWriter.set(cfg, 2, 1, "ExportStamp");
        PpCellWriter.set(cfg, 2, 2, exportStamp == null ? "" : exportStamp);
        PpCellWriter.set(cfg, 3, 1, "ApiBase");
        PpCellWriter.set(cfg, 3, 2, apiBase == null ? "" : apiBase);
        PpCellWriter.set(cfg, 4, 1, "Mc");
        PpCellWriter.set(cfg, 4, 2, mc == null ? "" : mc);
        PpCellWriter.set(cfg, 5, 1, "MacroVersion");
        PpCellWriter.set(cfg, 5, 2, PpPlanScope.PP_SUBMIT_MACRO_VERSION);
        PpCellWriter.set(cfg, 6, 1, "DetailSheet");
        PpCellWriter.set(cfg, 6, 2, detailSheetName == null ? "" : detailSheetName);
        PpCellWriter.set(cfg, 7, 1, "DataStartRow");
        PpCellWriter.set(cfg, 7, 2, dataStartRow1);
        PpCellWriter.set(cfg, 8, 1, "HeaderRow");
        PpCellWriter.set(cfg, 8, 2, headerRow1);
        PpCellWriter.set(cfg, 9, 1, "HiddenRowNoCol");
        PpCellWriter.set(cfg, 9, 2, hiddenRowNoCol1);
        PpCellWriter.set(cfg, 10, 1, "SubmitPath");
        PpCellWriter.set(cfg, 10, 2, "prod-demand-plan/submit-json");
        wb.setSheetHidden(wb.getSheetIndex(cfg), true);
    }

    /** @return 最后数据行 Excel 1-based，无数据时 0 */
    private int patchDetail(Sheet sheet, String user, String versionNo) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT RowNo, JoinColA, JoinColB, JoinColC, JoinColD, PC, ProductFamily, PM, ProjectName, "
                        + "ProjectCode, BatchQty, LineType, ProcessStage, ProcessSub, PriorityLevel, Item, PeriodColNo, "
                        + "PeriodKind, PeriodDate, QtyValue FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=? "
                        + "ORDER BY RowNo, PeriodColNo", user, versionNo);
        if (rows.isEmpty()) {
            return 0;
        }
        Map<Integer, Map<String, Object>> meta = new LinkedHashMap<>();
        Map<Integer, Map<Integer, BigDecimal>> byCol = new LinkedHashMap<>();
        Map<Integer, Map<LocalDate, BigDecimal>> weeks = new LinkedHashMap<>();
        int maxRowNo = 0;
        for (Map<String, Object> r : rows) {
            int rowNo = intVal(r.get("RowNo"));
            maxRowNo = Math.max(maxRowNo, rowNo);
            meta.putIfAbsent(rowNo, r);
            BigDecimal qty = dec(r.get("QtyValue"));
            if (qty == null) {
                continue;
            }
            byCol.computeIfAbsent(rowNo, k -> new HashMap<>()).put(intVal(r.get("PeriodColNo")), qty);
            if (PpPeriodHeader.KIND_WEEK.equals(str(r.get("PeriodKind")))) {
                LocalDate d = toLocalDate(r.get("PeriodDate"));
                if (d != null) {
                    weeks.computeIfAbsent(rowNo, k -> new HashMap<>()).put(d, qty);
                }
            }
        }
        PpSheetLayout layout = layoutFromSheet(sheet, YIELD_HEADER_ROW);
        List<Integer> weekCols = weekColumns(sheet, YIELD_HEADER_ROW, layout.itemCol + 1);
        Map<LocalDate, Integer> dateToCol = weekDateToCol(sheet, YIELD_HEADER_ROW, weekCols);
        Map<String, Integer> headerCols = scanHeaderColumns(sheet, YIELD_HEADER_ROW, layout.itemCol + 1);
        for (Map.Entry<Integer, Map<String, Object>> e : meta.entrySet()) {
            int rowNo = e.getKey();
            int excelRow = DETAIL_DATA_START + rowNo - 1;
            Map<String, Object> m = e.getValue();
            writeProjectFields(sheet, excelRow, layout, m, true);
            Map<LocalDate, BigDecimal> qtyByDate = weeks.getOrDefault(rowNo, Collections.emptyMap());
            for (Map.Entry<LocalDate, BigDecimal> pe : qtyByDate.entrySet()) {
                Integer colNo = dateToCol.get(pe.getKey());
                if (pe.getValue() == null || colNo == null || !weekCols.contains(colNo)) {
                    continue;
                }
                PpCellWriter.set(sheet, excelRow, colNo, pe.getValue());
            }
            writeMonthAndYearTotals(sheet, excelRow, weeks.get(rowNo), headerCols, false);
        }
        int lastExcelRow = DETAIL_DATA_START + maxRowNo - 1;
        clearTrailingRows(sheet, lastExcelRow, layout.joinColStart + 1, lastUsedCol(sheet, YIELD_HEADER_ROW));
        PpExportProjectMerge.applyDetail(sheet, DETAIL_DATA_START, lastExcelRow, layout,
                orderedMetaRows(meta, maxRowNo));
        return lastExcelRow;
    }

    /** 行号列若沿用旁边月份列的日期格式，Excel 宏会把行号读成日期，整表提交为空。 */
    private static void setHiddenText(Sheet sheet, int row1, int col1, Object value, CellStyle textStyle) {
        PpCellWriter.set(sheet, row1, col1, value == null ? "" : String.valueOf(value));
        Row row = sheet.getRow(row1 - 1);
        if (row == null) {
            return;
        }
        Cell cell = row.getCell(col1 - 1);
        if (cell == null) {
            return;
        }
        cell.setCellStyle(textStyle);
    }

    /** 与汇总导出一致：RowNo/Version/Stamp 三列紧挨年度 Total 右侧并隐藏。 */
    private static void hideHiddenMetaColumns(Sheet sheet, int hiddenBaseCol1) {
        if (sheet == null || hiddenBaseCol1 <= 0) {
            return;
        }
        for (int i = 0; i < 3; i++) {
            sheet.setColumnHidden(hiddenBaseCol1 - 1 + i, true);
        }
    }

    /** 个人导出投产明细 + 良率样式，顺序与 {@link #finishFullExportWithPoi} 一致。 */
    private static void applyPcDetailAndYieldStyles(Sheet detail, Sheet yield, PpSheetLayout detailLayout,
                                                    String versionNo, java.time.LocalDate foldFrom,
                                                    int lastDetailRow, int lastYieldRow, DetailPatchResult patched) {
        int paintLastCol1 = patched.paintLastCol1 > 0 ? patched.paintLastCol1 : detailExportLastCol(detail,
                YIELD_HEADER_ROW, versionNo);
        PpExportSheetStyles.applyDetailSheet(detail, detailLayout, YIELD_HEADER_ROW, DETAIL_DATA_START, lastDetailRow,
                paintLastCol1, versionNo, true);
        PpDetailExportFormulas.applyWeekFormulas(detail, detailLayout, patched.placed, patched.placedMeta,
                patched.weekCols);
        PpExportSheetStyles.applyPeriodQtyIntegerFormat(detail, detailLayout, DETAIL_DATA_START, lastDetailRow);
        PpExportSheetStyles.collapseWeeksBefore(detail, YIELD_HEADER_ROW, detailLayout.itemCol + 1, foldFrom);
        hideHiddenMetaColumns(detail, patched.hiddenBase);
        if (yield != null && lastYieldRow >= YIELD_DATA_START) {
            int yieldWeekEnd = lastWeekCol1(yield, YIELD_HEADER_ROW, detailLayout.itemCol + 1);
            applyPcYieldStylesOnly(yield, foldFrom, lastYieldRow, yieldWeekEnd);
        }
    }

    private static int lastWeekCol1(Sheet sheet, int headerRow1, int fromCol1) {
        List<Integer> weeks = weekColumns(sheet, headerRow1, fromCol1);
        if (weeks.isEmpty()) {
            return detailExportLastCol(sheet, headerRow1, null);
        }
        return weeks.get(weeks.size() - 1);
    }

    /** 个人导出：Join 列、说明行与汇总导出一致隐藏。 */
    private static void applyPersonalExportChrome(Sheet detail, Sheet yield, PpSheetLayout detailLayout,
                                                  PpSheetLayout yieldLayout) {
        if (detail != null && detailLayout != null) {
            hideJoinColumns(detail, detailLayout);
            hideInstructionRow(detail);
        }
        if (yield != null && yieldLayout != null) {
            hideJoinColumns(yield, yieldLayout);
            hideInstructionRow(yield);
        }
    }

    private static void hideJoinColumns(Sheet sheet, PpSheetLayout layout) {
        for (int c = layout.joinColStart; c <= layout.joinColEnd; c++) {
            sheet.setColumnHidden(c, true);
        }
    }

    private static void hideInstructionRow(Sheet sheet) {
        hideSheetRow(sheet, 0);
        hideSheetRow(sheet, 1);
    }

    private static void hideSheetRow(Sheet sheet, int row0) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            return;
        }
        row.setZeroHeight(true);
        if (row instanceof org.apache.poi.xssf.usermodel.XSSFRow) {
            org.openxmlformats.schemas.spreadsheetml.x2006.main.CTRow ctr =
                    ((org.apache.poi.xssf.usermodel.XSSFRow) row).getCTRow();
            ctr.setHidden(true);
        }
    }

    private static void applyPcYieldStylesOnly(Sheet yield, java.time.LocalDate foldFrom, int lastYieldRow,
                                               int paintLastCol1) {
        PpSheetLayout yLayout = layoutFromSheet(yield, YIELD_HEADER_ROW);
        PpExportSheetStyles.scrubYieldRow2IndexCells(yield, yLayout.itemCol + 1);
        int yieldCol1 = Math.min(lastUsedCol(yield, YIELD_HEADER_ROW), paintLastCol1);
        PpExportSheetStyles.applyYieldSheet(yield, YIELD_HEADER_ROW, YIELD_DATA_START, lastYieldRow, yieldCol1,
                foldFrom, true);
    }

    /** 最新版个人导出：本周起始日之前的周列隐藏，宏提交仍会按日期拒绝。 */
    private static void hideClosedWeeks(Sheet sheet, int headerRow1, java.time.LocalDate openFrom) {
        if (sheet == null || openFrom == null) {
            return;
        }
        Row header = sheet.getRow(headerRow1 - 1);
        if (header == null) {
            return;
        }
        short last = header.getLastCellNum();
        for (int c = 0; c < last; c++) {
            PpPeriodHeader h = PpPeriodHeader.parse(header.getCell(c), c + 1);
            if (h != null && PpPeriodHeader.KIND_WEEK.equals(h.kind) && h.periodDate != null
                    && h.periodDate.isBefore(openFrom)) {
                sheet.setColumnHidden(c, true);
            }
        }
    }

    private static PpSheetLayout layoutFromSheet(Sheet sheet, int headerRow1) {
        Row header = sheet.getRow(headerRow1 - 1);
        if (headerRow1 == BETA_HEADER_ROW) {
            return PpSheetLayout.forBetaHeader(header);
        }
        return PpSheetLayout.forYieldOrDetailHeader(header);
    }

    private static void writeProjectFields(Sheet sheet, int excelRow1, PpSheetLayout layout, Map<String, Object> m,
                                           boolean withPriority) {
        if (layout.joinColEnd >= layout.joinColStart) {
            String[] joins = {str(m.get("JoinColA")), str(m.get("JoinColB")), str(m.get("JoinColC")),
                    str(m.get("JoinColD"))};
            for (int c = layout.joinColStart; c <= layout.joinColEnd; c++) {
                int off = c - layout.joinColStart;
                String v = off < joins.length ? joins[off] : "";
                PpCellWriter.set(sheet, excelRow1, c + 1, v);
            }
        }
        PpCellWriter.set(sheet, excelRow1, layout.pcCol + 1, m.get("PC"));
        PpCellWriter.set(sheet, excelRow1, layout.productFamilyCol + 1, m.get("ProductFamily"));
        PpCellWriter.set(sheet, excelRow1, layout.pmCol + 1, m.get("PM"));
        PpCellWriter.set(sheet, excelRow1, layout.projectNameCol + 1, m.get("ProjectName"));
        PpCellWriter.set(sheet, excelRow1, layout.projectCodeCol + 1, m.get("ProjectCode"));
        PpCellWriter.set(sheet, excelRow1, layout.batchQtyCol + 1, PpFactoryField.excelText(m.get("BatchQty")));
        PpCellWriter.set(sheet, excelRow1, layout.lineTypeCol + 1, m.get("LineType"));
        PpCellWriter.set(sheet, excelRow1, layout.processStageCol + 1, m.get("ProcessStage"));
        PpCellWriter.set(sheet, excelRow1, layout.processSubCol + 1, PpDetailProcessSub.forDisplay(m));
        if (withPriority && layout.priorityCol >= 0) {
            PpCellWriter.set(sheet, excelRow1, layout.priorityCol + 1, m.get("PriorityLevel"));
        }
        PpCellWriter.set(sheet, excelRow1, layout.itemCol + 1, m.get("Item"));
    }

    private static List<Map<String, Object>> orderedMetaRows(Map<Integer, Map<String, Object>> meta, int maxRowNo) {
        List<Map<String, Object>> list = new ArrayList<>();
        for (int rowNo = 1; rowNo <= maxRowNo; rowNo++) {
            Map<String, Object> m = meta.get(rowNo);
            if (m != null) {
                list.add(PpExportProjectMerge.metaFromDbRow(m));
            }
        }
        return list;
    }

    @SuppressWarnings("unused")
    private static void writeMonthAndYearTotals(Sheet sheet, int excelRow, Map<LocalDate, BigDecimal> weekMap,
                                                Map<String, Integer> headerCols, boolean blankWhenEmpty) {
        // 月份和年度合计在 PpExportSheetStyles.writeYearTotalFormulas 里写成周列 SUM。
    }

    /** 表头上的周次列（日期）。每个 Item 行都写自己的数量，没有数的周清空，不留模版里的「-」。 */
    private static List<Integer> weekColumns(Sheet sheet, int headerRow1, int fromCol1) {
        List<Integer> cols = new ArrayList<>();
        Row header = sheet.getRow(headerRow1 - 1);
        if (header == null) {
            return cols;
        }
        int last = Math.min(header.getLastCellNum(), 220);
        for (int c = fromCol1 - 1; c < last; c++) {
            PpPeriodHeader ph = PpPeriodHeader.parse(header.getCell(c), c + 1);
            if (ph != null && PpPeriodHeader.KIND_WEEK.equals(ph.kind)) {
                cols.add(ph.colNo);
            }
        }
        return cols;
    }

    /** 模版周列表头日期 → Excel 列号（1-based），与全量 XML 导出一致按日期落格。 */
    private static Map<LocalDate, Integer> weekDateToCol(Sheet sheet, int headerRow1, List<Integer> weekCols) {
        Map<LocalDate, Integer> out = new LinkedHashMap<>();
        Row header = sheet.getRow(headerRow1 - 1);
        if (header == null || weekCols == null) {
            return out;
        }
        for (int col : weekCols) {
            PpPeriodHeader ph = PpPeriodHeader.parse(header.getCell(col - 1), col);
            if (ph != null && ph.periodDate != null) {
                out.putIfAbsent(ph.periodDate, col);
            }
        }
        return out;
    }

    private static Map<String, Integer> scanHeaderColumns(Sheet sheet, int headerRow1, int fromCol1) {
        Map<String, Integer> map = new LinkedHashMap<>();
        Row row = sheet.getRow(headerRow1 - 1);
        if (row == null) {
            return map;
        }
        int last = Math.min(row.getLastCellNum(), 160);
        for (int c = fromCol1 - 1; c < last; c++) {
            Cell cell = row.getCell(c);
            if (cell == null) {
                continue;
            }
            String text = headerText(cell);
            if (!text.isEmpty()) {
                map.put(text, c + 1);
            }
        }
        return map;
    }

    private static String headerText(Cell cell) {
        if (cell.getCellType() == CellType.NUMERIC
                && org.apache.poi.ss.usermodel.DateUtil.isCellDateFormatted(cell)) {
            java.util.Date d = cell.getDateCellValue();
            if (d != null) {
                LocalDate ld = d.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
                return PpPeriodHeader.formatWeekLabel(ld);
            }
        }
        return CellValues.rawCellText(cell).trim();
    }

    private static int lastUsedCol(Sheet sheet, int headerRow1) {
        Row row = sheet.getRow(headerRow1 - 1);
        if (row == null) {
            return 120;
        }
        return Math.max(row.getLastCellNum(), 80);
    }

    private static int detailExportLastCol(Sheet sheet, int headerRow1, String versionNo) {
        int fallback = lastUsedCol(sheet, headerRow1);
        return PpExportSheetStyles.capDetailExportLastCol1(sheet, headerRow1, versionNo, fallback);
    }

    private static BigDecimal sumMonth(Map<LocalDate, BigDecimal> weeks, int month) {
        BigDecimal sum = BigDecimal.ZERO;
        boolean any = false;
        for (Map.Entry<LocalDate, BigDecimal> e : weeks.entrySet()) {
            if (e.getKey().getMonthValue() == month && e.getValue() != null) {
                sum = sum.add(e.getValue());
                any = true;
            }
        }
        return any ? sum : null;
    }

    private static BigDecimal sumYear(Map<LocalDate, BigDecimal> weeks, int year) {
        BigDecimal sum = BigDecimal.ZERO;
        boolean any = false;
        for (Map.Entry<LocalDate, BigDecimal> e : weeks.entrySet()) {
            if (e.getKey().getYear() == year && e.getValue() != null) {
                sum = sum.add(e.getValue());
                any = true;
            }
        }
        return any ? sum : null;
    }

    private static Integer parseYearLabel(String label) {
        String t = label.toLowerCase();
        if (t.contains("y26") || t.contains("2026")) {
            return 2026;
        }
        if (t.contains("y27") || t.contains("2027")) {
            return 2027;
        }
        for (int i = 0; i + 3 < label.length(); i++) {
            if (Character.isDigit(label.charAt(i))) {
                try {
                    return Integer.parseInt(label.substring(i, i + 4));
                } catch (NumberFormatException ignored) {
                    // continue
                }
            }
        }
        return null;
    }

    private static int findColumn(Row header, String name, int fallback) {
        if (header == null) {
            return fallback;
        }
        int limit = Math.min(header.getLastCellNum(), 160);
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
            if (name == null || !name.contains(mustContain)) {
                continue;
            }
            if (alsoContain != null && !name.contains(alsoContain)) {
                continue;
            }
            return wb.getSheetAt(i);
        }
        return null;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static int intVal(Object o) {
        if (o instanceof Number) {
            return ((Number) o).intValue();
        }
        try {
            return Integer.parseInt(str(o));
        } catch (NumberFormatException ex) {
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
        if (o instanceof Number) {
            return BigDecimal.valueOf(((Number) o).doubleValue());
        }
        try {
            return new BigDecimal(str(o));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static LocalDate toLocalDate(Object o) {
        if (o instanceof Date) {
            return ((Date) o).toLocalDate();
        }
        if (o instanceof java.util.Date) {
            return ((java.util.Date) o).toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
        }
        if (o instanceof LocalDate) {
            return (LocalDate) o;
        }
        return null;
    }
}
