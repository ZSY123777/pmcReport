package com.pva.mrp;

import com.pva.mrp.mps.MpsExcelCells;
import com.pva.mrp.mps.MpsProjectSheetExtractBundle;
import com.pva.mrp.mps.MpsProjectSheetLongExtract;
import com.pva.mrp.mps.MpsProjectSheetMeta;
import com.pva.mrp.mps.MpsProjectSuiteMetricOrder;
import com.pva.mrp.mps.MpsPlanCellValueNorm;
import com.pva.mrp.mps.MpsWeekLabelParse;
import com.pva.mrp.mps.MpsWorkbookOpen;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 机种产销「项目」Sheet → mrp_production_plan 原始长表（解析在 {@link com.pva.mrp.mps}，与 poi 同口径）。
 */
@Service
public class MrpProductionPlanIngestService {

    private static final Logger log = LoggerFactory.getLogger(MrpProductionPlanIngestService.class);

    public static final String SOURCE_KIND_MPS = "mps_project_long";
    public static final String ITEM_TYPE_RAW = "Raw";

    private final JdbcTemplate jdbc;

    public MrpProductionPlanIngestService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public int ingestMpsProjectSheet(byte[] workbookBytes, int fileId, String periodKey,
            String sourceFile, String operator) throws Exception {
        long t0 = System.currentTimeMillis();
        log.info("mrp_production_plan MPS ingest start fileId={} bytes={}", fileId,
                workbookBytes != null ? workbookBytes.length : 0);
        MpsProjectSheetExtractBundle bundle;
        String sheetName = "";
        int sheetLastRow = -1;
        try (Workbook wb = MpsWorkbookOpen.open(workbookBytes)) {
            MpsExcelCells.prepareWorkbook(wb);
            Sheet sheet = com.pva.mrp.mps.MpsProjectSheetMeta.locateProjectSheet(wb);
            if (sheet == null) {
                throw new IllegalArgumentException("工作簿里没有名为「项目」的 Sheet，其它 Sheet 不导入");
            }
            sheetName = sheet.getSheetName();
            sheetLastRow = sheet.getLastRowNum();
            bundle = MpsProjectSheetLongExtract.extractBundle(sheet);
        } finally {
            MpsProjectSheetLongExtract.finishExtract();
        }
        List<MpsProjectSheetLongExtract.LongRow> rows = bundle.getRows();
        long parseMs = System.currentTimeMillis() - t0;
        log.info(
                "mrp_production_plan MPS parse fileId={} sheet={} lastRow={} longRows={} periods={} timingMs={}",
                fileId, sheetName, sheetLastRow, rows.size(), bundle.getPeriods().size(), parseMs);
        MrpProductionPlanSchema.ensure(jdbc);
        MrpMpsPlanPeriodSchema.ensure(jdbc);

        jdbc.update("DELETE FROM dbo.mrp_mps_plan_period WHERE file_id = ?", fileId);
        jdbc.update(
                "DELETE FROM dbo.mrp_production_plan WHERE FileId = ? AND SourceKind = ?",
                fileId, SOURCE_KIND_MPS);

        if (rows.isEmpty()) {
            return 0;
        }

        String batchNo = "MPS" + fileId;
        LocalDateTime now = LocalDateTime.now().withNano(0);
        insertPeriods(bundle.getPeriods(), fileId, batchNo, now);

        List<String> plantIds = discoverPlantIdsFromRows(rows);
        List<MpsProjectSheetLongExtract.LongRow> ordered = new ArrayList<>(rows);
        ordered.sort((a, b) -> compareIngestRow(a, b, plantIds));

        LocalDate today = LocalDate.now();
        List<Object[]> batch = new ArrayList<>(Math.max(16, rows.size()));
        for (MpsProjectSheetLongExtract.LongRow row : ordered) {
            boolean suiteAnchor = !StringUtils.hasText(row.getTime())
                    && MpsProjectSheetMeta.isSalesForecastBizCategory(row.getMetric());
            if (!suiteAnchor) {
                if (!MpsWeekLabelParse.importWithinHorizon(row.getTime(), today, 2)) {
                    continue;
                }
            }
            int metricSlot = MpsProjectSuiteMetricOrder.metricSlot(row.getMetric(), plantIds);
            // 每个类别一行 → 写进自己那一列；Metric 仍保留，便于回溯原始类别名。
            BigDecimal metricValue = StringUtils.hasText(row.getTime())
                    ? MpsPlanCellValueNorm.metricColumnValue(row.getMetric(), row.getValue())
                    : null;
            batch.add(toInsertArgs(row, batchNo, fileId, periodKey, sourceFile, operator, now,
                    metricSlot, metricValue));
        }
        long tDb = System.currentTimeMillis();
        try {
            MrpProductionPlanBulkCopy.writeAll(jdbc, batch);
        } catch (IllegalStateException bulkEx) {
            log.warn("mrp_production_plan BulkCopy failed fileId={}, fallback jdbc batch: {}",
                    fileId, bulkEx.getMessage());
            insertPlanBatchFallback(batch);
        }
        long dbMs = System.currentTimeMillis() - tDb;
        pruneOldFiles(fileId, 5);
        log.info(
                "mrp_production_plan MPS ingest fileId={} inserted={} periods={} timingMs=parse:{} db:{} total:{}",
                fileId,
                batch.size(),
                bundle.getPeriods().size(),
                parseMs,
                dbMs,
                System.currentTimeMillis() - t0);
        return batch.size();
    }

    /**
     * 五轮循环：同一 source_kind 只保留最近 N 个 fileId（按上传时间倒序），更早的整套删除。
     */
    private void pruneOldFiles(int currentFileId, int keep) {
        List<Integer> ids = jdbc.query(
                "SELECT FileId, MAX(UploadTime) AS t FROM dbo.mrp_production_plan"
                        + " WHERE SourceKind = ? AND FileId IS NOT NULL"
                        + " GROUP BY FileId ORDER BY MAX(UploadTime) DESC",
                (rs, rowNum) -> Integer.valueOf(rs.getInt(1)),
                SOURCE_KIND_MPS);
        if (ids.size() <= keep) {
            return;
        }
        int removed = 0;
        for (int i = keep; i < ids.size(); i++) {
            Integer old = ids.get(i);
            removed += jdbc.update("DELETE FROM dbo.mrp_production_plan WHERE FileId = ?", old);
            jdbc.update("DELETE FROM dbo.mrp_mps_plan_period WHERE file_id = ?", old);
        }
        log.info("mrp_production_plan prune keptFiles={} removedRows={} currentFileId={}",
                keep, removed, currentFileId);
    }

    private void insertPlanBatchFallback(List<Object[]> batch) {
        if (batch.isEmpty()) {
            return;
        }
        String sql = "INSERT INTO dbo.mrp_production_plan ("
                + "Id, UploadBatch, SourceKind, FileId, PeriodKey, SourceFile,"
                + "SuiteSeq, MetricSlot, SuiteAnchorExcelRow, PeriodColOrd, ExcelRow,"
                + "Dept, Rate, Pc, ProjectCode, RdZhPc, SmMm, Platform, MajorModel, ModelDpMrp,"
                + "Customer, Config, LastMonthOpenWo, WipModuleOutput, ModuleStock, VimStock,"
                + "OpenSalesPo, TotalYield, TotalCycle, PicVersion, Multiplier, SalesForecastPlant,"
                + "SalesForecastQty, BottleneckQty, OpticsYield, ModuleYield, OpticsCycle, ModuleCycle,"
                + "OpticsPlant1000, OpticsPlant2000, OpticsPlant5000, OpticsPlant6000,"
                + "OpticsPlantHuaiAn, OpticsPlantVietnam,"
                + "ModulePlant1000, ModulePlant2000, ModulePlant5000, ModulePlant6000,"
                + "ModulePlantHuaiAn, ModulePlantVietnam,"
                + "Metric, TimeLabel, BucketStart, BucketType, PlanQty, ValueRaw, ItemType,"
                + "UploadTime, UpdatedBy, UpdatedAt"
                + ") VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";
        int chunk = 2500;
        for (int i = 0; i < batch.size(); i += chunk) {
            int end = Math.min(batch.size(), i + chunk);
            jdbc.batchUpdate(sql, batch.subList(i, end));
            log.info("mrp_production_plan jdbc fallback progress {}/{}", end, batch.size());
        }
    }

    private void insertPeriods(List<MpsProjectSheetExtractBundle.PeriodColumn> periods, int fileId,
            String batchNo, LocalDateTime now) {
        if (periods == null || periods.isEmpty()) {
            return;
        }
        String sql = "INSERT INTO dbo.mrp_mps_plan_period ("
                + "id, file_id, upload_batch, col_ord, time_label, bucket_start, bucket_end, month_key, upload_time"
                + ") VALUES (?,?,?,?,?,?,?,?,?)";
        List<Object[]> batch = new ArrayList<>();
        for (MpsProjectSheetExtractBundle.PeriodColumn p : periods) {
            LocalDate bs = p.getBucketStart();
            LocalDate end = bs != null ? MpsWeekLabelParse.bucketEnd(bs) : null;
            String monthKey = bs != null ? bs.getYear() + "-" + bs.getMonthValue() : null;
            batch.add(new Object[] {
                    UUID.randomUUID().toString(),
                    fileId,
                    batchNo,
                    p.getColOrd(),
                    clip(p.getTimeLabel(), 80),
                    bs == null ? null : Date.valueOf(bs),
                    end == null ? null : Date.valueOf(end),
                    monthKey,
                    java.sql.Timestamp.valueOf(now)
            });
        }
        jdbc.batchUpdate(sql, batch);
    }

    private static int compareIngestRow(MpsProjectSheetLongExtract.LongRow a,
            MpsProjectSheetLongExtract.LongRow b, List<String> plantIds) {
        int c = Integer.compare(a.getSuiteSeq(), b.getSuiteSeq());
        if (c != 0) {
            return c;
        }
        int sa = MpsProjectSuiteMetricOrder.metricSlot(a.getMetric(), plantIds);
        int sb = MpsProjectSuiteMetricOrder.metricSlot(b.getMetric(), plantIds);
        c = Integer.compare(sa, sb);
        if (c != 0) {
            return c;
        }
        Integer pa = a.getPeriodColOrd();
        Integer pb = b.getPeriodColOrd();
        if (pa == null && pb == null) {
            return 0;
        }
        if (pa == null) {
            return -1;
        }
        if (pb == null) {
            return 1;
        }
        return Integer.compare(pa.intValue(), pb.intValue());
    }

    /** 套号 → (列名 → 占比)。投产厂别一行一个厂别，合并成 12 个列。 */
    private static Object[] toInsertArgs(MpsProjectSheetLongExtract.LongRow row, String batchNo,
            int fileId, String periodKey, String sourceFile, String operator, LocalDateTime now,
            int metricSlot, BigDecimal metricValue) {
        Map<String, String> f = row.getProjectFields();
        String projectCode = MpsProjectSheetMeta.fixedFieldValue(f, "项目号");
        if (!StringUtils.hasText(projectCode)) {
            projectCode = "-";
        }
        String modelDp = MpsProjectSheetMeta.fixedFieldValue(f, "机种-DP/MRP");
        String major = MpsProjectSheetMeta.fixedFieldValue(f, "大机种");
        String rdPc = MpsProjectSheetMeta.fixedFieldValue(f, "RD/智禾 PC");
        String timeLabel = row.getTime();
        LocalDate bucket = MpsWeekLabelParse.parseBucketStart(timeLabel);
        String raw = row.getValue() == null ? "" : row.getValue();
        MpsPlanCellValueNorm.Stored cell = MpsPlanCellValueNorm.normalizeCell(row.getMetric(), raw);

        return new Object[] {
                UUID.randomUUID().toString(),
                clip(batchNo, 30),
                SOURCE_KIND_MPS,
                fileId,
                clip(periodKey, 20),
                clip(sourceFile, 200),
                row.getSuiteSeq(),
                Integer.valueOf(metricSlot),
                row.getSuiteAnchorExcelRow(),
                row.getPeriodColOrd(),
                row.getExcelRow1(),
                clip(MpsProjectSheetMeta.fixedFieldValue(f, "部门"), 80),
                clip(MpsProjectSheetMeta.fixedFieldValue(f, "速率"), 200),
                clip(MpsProjectSheetMeta.fixedFieldValue(f, "量产PC"), 50),
                clip(projectCode, 50),
                clip(rdPc, 50),
                clip(MpsProjectSheetMeta.fixedFieldValue(f, "SM/MM"), 50),
                clip(MpsProjectSheetMeta.fixedFieldValue(f, "平台"), 50),
                clip(major, 50),
                clip(modelDp, 80),
                clip(MpsProjectSheetMeta.fixedFieldValue(f, "客户"), 100),
                clip(MpsProjectSheetMeta.fixedFieldValue(f, "配置"), 500),
                clip(MpsProjectSheetMeta.fixedFieldValue(f, "上月未开工单"), 50),
                clip(MpsProjectSheetMeta.fixedFieldValue(f, "WIP(换算成模块产出)"), 50),
                clip(MpsProjectSheetMeta.fixedFieldValue(f, "Module 库存"), 50),
                clip(MpsProjectSheetMeta.fixedFieldValue(f, "VIM库存"), 50),
                clip(MpsProjectSheetMeta.fixedFieldValue(f, "未清销售PO"), 50),
                clip(MpsPlanCellValueNorm.normalizeFixedYield(
                        MpsProjectSheetMeta.fixedFieldValue(f, "Total良率")), 500),
                parseCycle(MpsProjectSheetMeta.fixedFieldValue(f, "总生产周期")),
                clip(MpsProjectSheetMeta.fixedFieldValue(f, "PIC版本"), 50),
                clip(MpsProjectSheetMeta.fixedFieldValue(f, "倍数"), 50),
                clip(row.getSalesForecastPlant(), 20),
                metricValue(row.getMetric(), "SalesForecastQty", metricValue),
                metricValue(row.getMetric(), "BottleneckQty", metricValue),
                metricValue(row.getMetric(), "OpticsYield", metricValue),
                metricValue(row.getMetric(), "ModuleYield", metricValue),
                metricValue(row.getMetric(), "OpticsCycle", metricValue),
                metricValue(row.getMetric(), "ModuleCycle", metricValue),
                metricValue(row.getMetric(), "OpticsPlant1000", metricValue),
                metricValue(row.getMetric(), "OpticsPlant2000", metricValue),
                metricValue(row.getMetric(), "OpticsPlant5000", metricValue),
                metricValue(row.getMetric(), "OpticsPlant6000", metricValue),
                metricValue(row.getMetric(), "OpticsPlantHuaiAn", metricValue),
                metricValue(row.getMetric(), "OpticsPlantVietnam", metricValue),
                metricValue(row.getMetric(), "ModulePlant1000", metricValue),
                metricValue(row.getMetric(), "ModulePlant2000", metricValue),
                metricValue(row.getMetric(), "ModulePlant5000", metricValue),
                metricValue(row.getMetric(), "ModulePlant6000", metricValue),
                metricValue(row.getMetric(), "ModulePlantHuaiAn", metricValue),
                metricValue(row.getMetric(), "ModulePlantVietnam", metricValue),
                clip(row.getMetric(), 120),
                clip(timeLabel, 80),
                bucket == null ? null : Date.valueOf(bucket),
                bucket != null ? "week" : null,
                cell.planQty,
                clip(cell.valueRaw, 500),
                ITEM_TYPE_RAW,
                java.sql.Timestamp.valueOf(now),
                clip(operator, 80),
                java.sql.Timestamp.valueOf(now)
        };
    }

    private static BigDecimal share(Map<String, BigDecimal> shares, String column) {
        return shares == null ? null : shares.get(column);
    }

    /** 只有本行指标对应的列才写值，其余列留空。 */
    private static BigDecimal metricValue(String metric, String column, BigDecimal value) {
        if (value == null) {
            return null;
        }
        String mapped = MpsPlanCellValueNorm.metricValueColumn(metric);
        return column.equals(mapped) ? value : null;
    }

    private static List<String> discoverPlantIdsFromRows(List<MpsProjectSheetLongExtract.LongRow> rows) {
        List<Map<String, Object>> probe = new ArrayList<>();
        for (MpsProjectSheetLongExtract.LongRow row : rows) {
            if (probe.size() > 4000) {
                break;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("metric", row.getMetric());
            probe.add(m);
        }
        return MpsProjectSuiteMetricOrder.discoverPlantIds(probe);
    }

    private static BigDecimal parseCycle(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        try {
            return new BigDecimal(raw.trim().replace(",", ""));
        } catch (Exception e) {
            return null;
        }
    }

    private static String clip(String s, int max) {
        if (s == null || s.isEmpty()) {
            return s;
        }
        String t = s.trim();
        if (t.length() <= max) {
            return t;
        }
        return t.substring(0, max);
    }
}