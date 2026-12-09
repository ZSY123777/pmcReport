package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesProdSalesDataSupport;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * 以「投产厂区」为主构建数据集；无投产厂区时回退为各 Sheet 四键并集。
 */
public final class ModelProdSalesDatasetBuilder {

    private static final int MAX_CONSECUTIVE_EMPTY_ROWS =
            ModelProdSalesSheetDataBounds.MAX_CONSECUTIVE_EMPTY_ROWS;

    private ModelProdSalesDatasetBuilder() {
    }

    public static class BuildResult {
        private final List<ModelProdSalesRecord> records;
        private final Map<String, ModelProdSalesSheetLayout> layoutsBySheet;
        private final List<ModelProdSalesSheetScanStats> sheetStats;
        private final List<String> skipLog;
        private final ModelProdSalesSalesForecastIndex salesForecastIndex;
        private final ModelProdSalesPlantMasterLayout plantMasterLayout;
        private final ModelProdSalesPlantMasterIndex plantMasterIndex;
        private final ModelProdSalesYieldCycleLayout yieldCycleLayout;
        private final ModelProdSalesYieldCycleIndex yieldCycleIndex;
        private final ModelProdSalesYieldCycleProcessIndex yieldProcessIndex;
        private final List<String> plantIds;

        BuildResult(List<ModelProdSalesRecord> records,
                    Map<String, ModelProdSalesSheetLayout> layoutsBySheet,
                    List<ModelProdSalesSheetScanStats> sheetStats,
                    List<String> skipLog,
                    ModelProdSalesSalesForecastIndex salesForecastIndex,
                    ModelProdSalesPlantMasterLayout plantMasterLayout,
                    ModelProdSalesPlantMasterIndex plantMasterIndex,
                    ModelProdSalesYieldCycleLayout yieldCycleLayout,
                    ModelProdSalesYieldCycleIndex yieldCycleIndex,
                    ModelProdSalesYieldCycleProcessIndex yieldProcessIndex,
                    List<String> plantIds) {
            this.records = records;
            this.layoutsBySheet = layoutsBySheet;
            this.sheetStats = sheetStats;
            this.skipLog = skipLog;
            this.salesForecastIndex = salesForecastIndex;
            this.plantMasterLayout = plantMasterLayout;
            this.plantMasterIndex = plantMasterIndex;
            this.yieldCycleLayout = yieldCycleLayout;
            this.yieldCycleIndex = yieldCycleIndex;
            this.yieldProcessIndex = yieldProcessIndex;
            this.plantIds = plantIds;
        }

        public List<ModelProdSalesRecord> getRecords() {
            return records;
        }

        public List<ModelProdSalesRecord> recordsForPlant(String plantId) {
            List<ModelProdSalesRecord> out = new ArrayList<>();
            for (ModelProdSalesRecord r : records) {
                if (plantId.equals(r.getRatio())) {
                    out.add(r);
                }
            }
            return out;
        }

        public Map<String, ModelProdSalesSheetLayout> getLayoutsBySheet() {
            return layoutsBySheet;
        }

        public List<ModelProdSalesSheetScanStats> getSheetStats() {
            return sheetStats;
        }

        public List<String> getSkipLog() {
            return skipLog;
        }

        public ModelProdSalesSheetLayout salesForecastLayout() {
            return layoutsBySheet.get(ModelProdSalesConstants.SHEET_SALES_FORECAST);
        }

        public ModelProdSalesSalesForecastIndex getSalesForecastIndex() {
            return salesForecastIndex;
        }

        public ModelProdSalesPlantMasterLayout getPlantMasterLayout() {
            return plantMasterLayout;
        }

        public ModelProdSalesPlantMasterIndex getPlantMasterIndex() {
            return plantMasterIndex;
        }

        public ModelProdSalesYieldCycleLayout getYieldCycleLayout() {
            return yieldCycleLayout;
        }

        public ModelProdSalesYieldCycleIndex getYieldCycleIndex() {
            return yieldCycleIndex;
        }

        public ModelProdSalesYieldCycleProcessIndex getYieldProcessIndex() {
            return yieldProcessIndex;
        }

        public List<String> getPlantIds() {
            return plantIds;
        }

        public boolean isPlantDriven() {
            return plantMasterLayout != null && !plantIds.isEmpty();
        }

        public int totalRowsScanned() {
            int sum = 0;
            for (ModelProdSalesSheetScanStats st : sheetStats) {
                if (!st.isSkipped()) {
                    sum += st.getRowsScanned();
                }
            }
            return sum;
        }

        public int totalDuplicatesSkipped() {
            return sheetStats.stream().mapToInt(ModelProdSalesSheetScanStats::getRowsDuplicate).sum();
        }
    }

    public static BuildResult build(Workbook wb, List<Integer> years, ModelProdSalesIntegrateLog log) {
        List<String> skipLog = new ArrayList<>();
        Map<String, ModelProdSalesSheetLayout> layouts = new LinkedHashMap<>();
        List<ModelProdSalesSheetScanStats> allStats = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        List<ModelProdSalesRecord> records = new ArrayList<>();
        Set<String> plantIdSet = new TreeSet<>();
        ModelProdSalesSalesForecastIndex.Builder salesForecastIndexBuilder =
                ModelProdSalesSalesForecastIndex.builder();
        ModelProdSalesPlantMasterIndex.Builder plantMasterIndexBuilder =
                ModelProdSalesPlantMasterIndex.builder();
        ModelProdSalesPlantMasterLayout plantMasterLayout = null;
        ModelProdSalesYieldCycleLayout yieldCycleLayout = null;
        ModelProdSalesYieldCycleIndex yieldCycleIndex = ModelProdSalesYieldCycleIndex.empty();
        ModelProdSalesYieldCycleProcessIndex yieldProcessIndex =
                ModelProdSalesYieldCycleProcessIndex.empty();

        Sheet plantSheet = wb.getSheet(ModelProdSalesConstants.SHEET_PLANT_MASTER);
        if (plantSheet != null) {
            ModelProdSalesSheetScanStats stats = new ModelProdSalesSheetScanStats(
                    ModelProdSalesConstants.SHEET_PLANT_MASTER);
            allStats.add(stats);
            try {
                plantMasterLayout = ModelProdSalesPlantMasterScanner.scan(plantSheet, years);
                layouts.put(plantMasterLayout.getSheetName(), plantMasterLayout.getBase());
                stats.setHeaderRow0(plantMasterLayout.getHeaderRow0());
                stats.setDataStartRow0(plantMasterLayout.getDataStartRow0());
                stats.setMonthHeadersMatched(plantMasterLayout.getMonthColByLabel().size());
                stats.setMonthHeadersExpected(years.size() * ModelProdSalesLayout.MONTHS_PER_YEAR);
                appendPlantMasterRows(plantSheet, plantMasterLayout, seen, records, plantIdSet,
                        stats, log, plantMasterIndexBuilder);
                if (stats.getLastRowWithKey0() >= plantMasterLayout.getDataStartRow0()) {
                    plantMasterLayout = plantMasterLayout.withLastDataRow0(stats.getLastRowWithKey0());
                }
                stats.toLogLines(log);
                skipLog.add("主 Sheet「投产厂区」表头第 " + (plantMasterLayout.getHeaderRow0() + 1)
                        + " 行，厂区 " + plantIdSet.size() + " 个，数据套 " + records.size() + " 套");
                if (log != null) {
                    log.info("投产厂区：厂区 " + plantIdSet.size() + " 个，数据套 " + records.size() + " 套");
                }
            } catch (IllegalArgumentException ex) {
                stats.setSkipped(true);
                stats.setSkipReason(ex.getMessage());
                stats.toLogLines(log);
                skipLog.add("主 Sheet「投产厂区」跳过：" + ex.getMessage());
                plantMasterLayout = null;
            }
        }

        Sheet yieldSheet = wb.getSheet(ModelProdSalesConstants.SHEET_YIELD_CYCLE);
        if (yieldSheet != null) {
            ModelProdSalesSheetScanStats stats = new ModelProdSalesSheetScanStats(
                    ModelProdSalesConstants.SHEET_YIELD_CYCLE);
            allStats.add(stats);
            try {
                yieldCycleLayout = ModelProdSalesYieldCycleScanner.scan(yieldSheet, years);
                int lastRow0 = ModelProdSalesSheetDataBounds.computeLastDataRow0(
                        yieldSheet, yieldCycleLayout.getHeaderRow0(),
                        yieldCycleLayout.getKeyColByHeader());
                yieldCycleLayout = yieldCycleLayout.withLastDataRow0(lastRow0);
                yieldCycleIndex = ModelProdSalesYieldCycleIndex.build(yieldSheet, yieldCycleLayout);
                yieldProcessIndex = ModelProdSalesYieldCycleProcessIndex.build(
                        yieldSheet, yieldCycleLayout);
                stats.setHeaderRow0(yieldCycleLayout.getHeaderRow0());
                stats.setMonthHeadersMatched(yieldCycleLayout.getWeekColByLabel().size());
                String processNote = yieldCycleLayout.processCol() == null
                        ? "，未找到「制程」列（模块投入将回退 Item=良率 行）"
                        : (yieldProcessIndex.isEmpty()
                        ? "，制程行索引为空（模块投入将回退 Item=良率 行）" : "");
                skipLog.add("Sheet「" + ModelProdSalesConstants.SHEET_YIELD_CYCLE + "」表头第 "
                        + (yieldCycleLayout.getHeaderRow0() + 1) + " 行，周列 "
                        + yieldCycleLayout.getWeekColByLabel().size() + " 个" + processNote);
                if (log != null) {
                    log.info("良率+生产周期：周列 " + yieldCycleLayout.getWeekColByLabel().size() + " 个"
                            + processNote);
                }
            } catch (IllegalArgumentException ex) {
                stats.setSkipped(true);
                stats.setSkipReason(ex.getMessage());
                skipLog.add("Sheet「" + ModelProdSalesConstants.SHEET_YIELD_CYCLE + "」跳过："
                        + ex.getMessage());
            }
        }

        boolean plantDriven = plantMasterLayout != null && !records.isEmpty();
        int sheetCount = 0;

        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            String name = sheet.getSheetName();
            if (ModelProdSalesConstants.isGeneratedOutputSheet(name)) {
                continue;
            }
            if (ModelProdSalesConstants.isPublicTailSheet(name)
                    || ModelProdSalesConstants.isPublicSheetSlot(name)) {
                skipLog.add("Sheet「" + name + "」透传公共坑位，不参与厂别生成");
                continue;
            }
            if (ModelProdSalesConstants.SHEET_PLANT_MASTER.equals(name)) {
                continue;
            }
            if (ModelProdSalesConstants.SHEET_YIELD_CYCLE.equals(name)) {
                continue;
            }
            if (ModelProdSalesConstants.SHEET_PROD_SALES_DATA.equals(name)
                    || (name != null && name.contains(ModelProdSalesConstants.SHEET_PROD_SALES_DATA))
                    || ModelProdSalesConstants.isProjectSummarySheetName(name)) {
                if (plantDriven) {
                    // 数据套由「投产厂区」（厂别 1000/2000…）驱动；产销数据 Sheet 仅保留在簿内供最终输出
                    skipLog.add("Sheet「" + name + "」保留作最终输出源，数据套由投产厂别驱动");
                    if (log != null) {
                        log.info("产销数据：厂别驱动模式下不重复抽套");
                    }
                    continue;
                }
                List<ModelProdSalesRecord> fromBundle =
                        ModelProdSalesProdSalesDataSupport.extractRecords(sheet);
                int added = 0;
                for (ModelProdSalesRecord record : fromBundle) {
                    // 不按唯一键去重：同键多套全部进入生成产销表
                    records.add(record);
                    added++;
                }
                skipLog.add("Sheet「" + name + "」按月集成/产销数据抽取数据套 " + added
                        + " 套（源 " + fromBundle.size() + "）");
                if (log != null) {
                    log.info("产销数据：抽取数据套 " + added + " 套");
                }
                continue;
            }
            if (plantDriven && !ModelProdSalesConstants.SHEET_SALES_FORECAST.equals(name)) {
                skipLog.add("Sheet「" + name + "」跳过：数据集已由投产厂区驱动");
                continue;
            }
            sheetCount++;
            if (log != null) {
                log.info("扫描 Sheet: 「" + name + "」");
            }
            ModelProdSalesSheetScanStats stats = new ModelProdSalesSheetScanStats(name);
            allStats.add(stats);
            try {
                ModelProdSalesSheetLayout layout = ModelProdSalesSheetHeaderScanner.scan(sheet, years);
                layouts.put(name, layout);
                stats.setHeaderRow0(layout.getHeaderRow0());
                stats.setDataStartRow0(layout.getDataStartRow0());
                stats.setMonthHeadersMatched(layout.getMonthColByLabel().size());
                stats.setMonthHeadersExpected(years.size() * ModelProdSalesLayout.MONTHS_PER_YEAR);
                appendLegacyRows(sheet, layout, seen, records, stats, log, salesForecastIndexBuilder);
                if (stats.getLastRowWithKey0() >= layout.getDataStartRow0()) {
                    layout = layout.withLastDataRow0(stats.getLastRowWithKey0());
                    layouts.put(name, layout);
                }
                stats.toLogLines(log);
                skipLog.add("Sheet「" + name + "」表头第 " + (layout.getHeaderRow0() + 1)
                        + " 行，扫描 " + stats.getRowsScanned() + " 行，新增 " + stats.getRowsAdded()
                        + " 套，重复跳过 " + stats.getRowsDuplicate() + " 行");
            } catch (IllegalArgumentException ex) {
                stats.setSkipped(true);
                stats.setSkipReason(ex.getMessage());
                stats.toLogLines(log);
                skipLog.add("Sheet「" + name + "」跳过：" + ex.getMessage());
            }
        }

        int totalDup = allStats.stream().mapToInt(ModelProdSalesSheetScanStats::getRowsDuplicate).sum();
        log.stat("source_sheet_count", sheetCount);
        log.stat("dataset_a_size", records.size());
        log.stat("plant_count", plantIdSet.size());
        log.stat("total_duplicates_skipped", totalDup);
        log.stat("total_rows_scanned", allStats.stream()
                .filter(s -> !s.isSkipped())
                .mapToInt(ModelProdSalesSheetScanStats::getRowsScanned)
                .sum());
        if (plantDriven) {
            log.info("投产厂区驱动：厂区 " + plantIdSet + "，共 " + records.size() + " 套（四键+比例去重）");
            records = applyCrossPlantFlags(records);
        } else {
            log.info("大数据集 A：四键并集去重后 " + records.size() + " 套");
        }
        ModelProdSalesSalesForecastIndex salesForecastIndex = salesForecastIndexBuilder.build();
        ModelProdSalesPlantMasterIndex plantMasterIndex = plantMasterIndexBuilder.build();
        return new BuildResult(records, layouts, allStats, skipLog, salesForecastIndex,
                plantMasterLayout, plantMasterIndex, yieldCycleLayout, yieldCycleIndex,
                yieldProcessIndex, new ArrayList<>(plantIdSet));
    }

    private static void appendPlantMasterRows(Sheet sheet, ModelProdSalesPlantMasterLayout layout,
                                              Set<String> seen, List<ModelProdSalesRecord> records,
                                              Set<String> plantIdSet, ModelProdSalesSheetScanStats stats,
                                              ModelProdSalesIntegrateLog log,
                                              ModelProdSalesPlantMasterIndex.Builder indexBuilder) {
        int majorCol = layout.keyCol(ModelProdSalesSheetLayout.KEY_MAJOR_MODEL);
        int modelCol = layout.keyCol(ModelProdSalesSheetLayout.KEY_MODEL_DP_MRP);
        int customerCol = layout.keyCol(ModelProdSalesSheetLayout.KEY_CUSTOMER);
        int configCol = layout.keyCol(ModelProdSalesSheetLayout.KEY_CONFIG);
        int ratioCol = layout.ratioCol();

        int lastRow = sheet.getLastRowNum();
        stats.setLastRow0(lastRow);
        int dataStart = layout.getDataStartRow0();
        int added = 0;
        int duplicate = 0;
        int empty = 0;
        int withKey = 0;
        int consecutiveEmpty = 0;
        int rowsVisited = 0;
        int lastRowWithKey0 = dataStart - 1;
        boolean earlyStopped = false;

        for (int r = dataStart; r <= lastRow; r++) {
            rowsVisited++;
            String major = ModelProdSalesCellReader.read(sheet, r, majorCol);
            String model = ModelProdSalesCellReader.read(sheet, r, modelCol);
            String customer = ModelProdSalesCellReader.read(sheet, r, customerCol);
            String config = ModelProdSalesCellReader.read(sheet, r, configCol);
            String ratio = ModelProdSalesCellReader.read(sheet, r, ratioCol);
            Integer processCycle = readOptionalInt(sheet, r, layout.optionalCol(
                    ModelProdSalesConstants.COL_PROCESS_CYCLE));

            ModelProdSalesRecord record = new ModelProdSalesRecord(
                    major, model, customer, config, ratio, null, r, processCycle, false);

            if (!record.hasAnyKey()) {
                empty++;
                consecutiveEmpty++;
                if (consecutiveEmpty >= MAX_CONSECUTIVE_EMPTY_ROWS) {
                    earlyStopped = true;
                    break;
                }
                continue;
            }
            consecutiveEmpty = 0;
            if (!isPlantRatio(ratio)) {
                continue;
            }
            withKey++;
            lastRowWithKey0 = r;
            // 不按厂别+唯一键去重：同键多套并存
            records.add(record);
            plantIdSet.add(ratio);
            indexBuilder.addRow(record, r);
            added++;
        }
        stats.setRowsScanned(rowsVisited);
        stats.setEarlyStopped(earlyStopped);
        stats.setLastRowWithKey0(lastRowWithKey0);
        stats.setRowsAdded(added);
        stats.setRowsDuplicate(duplicate);
        stats.setRowsEmpty(empty);
        stats.setRowsWithAnyKey(withKey);
    }

    static List<ModelProdSalesRecord> applyCrossPlantFlags(List<ModelProdSalesRecord> records) {
        if (records == null || records.isEmpty()) {
            return records;
        }
        Map<String, String> plantBySuite = new LinkedHashMap<>();
        Set<String> crossPlantSuites = new LinkedHashSet<>();
        for (ModelProdSalesRecord r : records) {
            String sid = r.suiteInstanceId();
            String ratio = r.getRatio();
            if (ratio == null || ratio.isEmpty()) {
                continue;
            }
            String existing = plantBySuite.get(sid);
            if (existing != null && !existing.equals(ratio)) {
                crossPlantSuites.add(sid);
            } else if (existing == null) {
                plantBySuite.put(sid, ratio);
            }
        }
        if (crossPlantSuites.isEmpty()) {
            return records;
        }
        List<ModelProdSalesRecord> out = new ArrayList<>(records.size());
        for (ModelProdSalesRecord r : records) {
            if (crossPlantSuites.contains(r.suiteInstanceId())) {
                out.add(new ModelProdSalesRecord(r.getMajorModel(), r.getModelDpMrp(), r.getCustomer(),
                        r.getConfig(), r.getRatio(), r.getSalesForecastSourceRow0(),
                        r.getPlantMasterSourceRow0(), r.getProcessCycleWeeks(), true,
                        r.getFixedFields(), r.getSalesPlantId()));
            } else {
                out.add(r);
            }
        }
        return out;
    }

    private static Integer readOptionalInt(Sheet sheet, int row0, Integer col) {
        if (col == null) {
            return null;
        }
        String text = ModelProdSalesCellReader.read(sheet, row0, col);
        if (text == null || text.isEmpty() || "-".equals(text.trim())) {
            return null;
        }
        try {
            int v = (int) Math.round(Double.parseDouble(text.trim().replace(",", "")));
            return v != 0 ? v : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static boolean isPlantRatio(String ratio) {
        if (ratio == null || ratio.isEmpty()) {
            return false;
        }
        return !ModelProdSalesConstants.RATIO_TOTAL_DEMAND.equals(ratio);
    }

    private static void appendLegacyRows(Sheet sheet, ModelProdSalesSheetLayout layout,
                                         Set<String> seen, List<ModelProdSalesRecord> records,
                                         ModelProdSalesSheetScanStats stats,
                                         ModelProdSalesIntegrateLog log,
                                         ModelProdSalesSalesForecastIndex.Builder salesForecastIndexBuilder) {
        boolean isSalesForecast = ModelProdSalesConstants.SHEET_SALES_FORECAST.equals(sheet.getSheetName());
        int majorCol = layout.keyCol(ModelProdSalesSheetLayout.KEY_MAJOR_MODEL);
        int modelCol = layout.keyCol(ModelProdSalesSheetLayout.KEY_MODEL_DP_MRP);
        int customerCol = layout.keyCol(ModelProdSalesSheetLayout.KEY_CUSTOMER);
        int configCol = layout.keyCol(ModelProdSalesSheetLayout.KEY_CONFIG);

        int lastRow = sheet.getLastRowNum();
        stats.setLastRow0(lastRow);
        int dataStart = layout.getDataStartRow0();
        int added = 0;
        int duplicate = 0;
        int empty = 0;
        int withKey = 0;
        int consecutiveEmpty = 0;
        int rowsVisited = 0;
        int lastRowWithKey0 = dataStart - 1;
        boolean earlyStopped = false;

        for (int r = dataStart; r <= lastRow; r++) {
            rowsVisited++;
            String major = ModelProdSalesCellReader.read(sheet, r, majorCol);
            String model = ModelProdSalesCellReader.read(sheet, r, modelCol);
            String customer = ModelProdSalesCellReader.read(sheet, r, customerCol);
            String config = ModelProdSalesCellReader.read(sheet, r, configCol);
            Integer sfRow = isSalesForecast ? r : null;
            ModelProdSalesRecord record = new ModelProdSalesRecord(major, model, customer, config, sfRow);
            if (!record.hasAnyKey()) {
                empty++;
                consecutiveEmpty++;
                if (consecutiveEmpty >= MAX_CONSECUTIVE_EMPTY_ROWS) {
                    earlyStopped = true;
                    break;
                }
                continue;
            }
            consecutiveEmpty = 0;
            withKey++;
            lastRowWithKey0 = r;
            if (isSalesForecast) {
                salesForecastIndexBuilder.addRow(record, r);
            }
            // 不按唯一键去重：同键多套并存
            records.add(record);
            added++;
        }
        stats.setRowsScanned(rowsVisited);
        stats.setEarlyStopped(earlyStopped);
        stats.setLastRowWithKey0(lastRowWithKey0);
        stats.setRowsAdded(added);
        stats.setRowsDuplicate(duplicate);
        stats.setRowsEmpty(empty);
        stats.setRowsWithAnyKey(withKey);
    }
}
