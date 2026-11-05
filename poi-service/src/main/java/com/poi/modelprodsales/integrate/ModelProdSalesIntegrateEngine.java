package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import com.poi.modelprodsales.ModelProdSalesIntegrateResult;
import com.poi.modelprodsales.ModelProdSalesPoiBootstrap;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 有「项目汇总」（月集成）时：
 * <ul>
 *   <li>「产销xxxx」= 厂别套公式直链「项目汇总」（含厂别匹配/比例；跨厂缺厂模块投入可再延 1 周）</li>
 *   <li>「产销汇总」= 各项 = SUM(各产销xxxx)；手改厂别表后汇总公式联动</li>
 * </ul>
 * 无项目套则仅保留「项目汇总」。
 */
@Slf4j
@Component
public class ModelProdSalesIntegrateEngine {

    public ModelProdSalesIntegrateResult integrate(byte[] input, boolean formulaMode,
                                                 List<Integer> years, boolean includeSampleBlock) throws Exception {
        try {
            return integrateInternal(input, null, formulaMode, years, includeSampleBlock);
        } finally {
            ModelProdSalesCellReader.clearCaches();
            ModelProdSalesBundleWeekFactIndex.clearCache();
            ModelProdSalesLayout.clearPlantColumnBind();
        }
    }

    /**
     * 直接消费已打开的工作簿（接管所有权并关闭），跳过再解析一遍 xlsx。
     */
    public ModelProdSalesIntegrateResult integrate(XSSFWorkbook inputWorkbook, boolean formulaMode,
                                                   List<Integer> years, boolean includeSampleBlock)
            throws Exception {
        try {
            return integrateInternal(null, inputWorkbook, formulaMode, years, includeSampleBlock);
        } finally {
            ModelProdSalesCellReader.clearCaches();
            ModelProdSalesBundleWeekFactIndex.clearCache();
            ModelProdSalesLayout.clearPlantColumnBind();
        }
    }

    private ModelProdSalesIntegrateResult integrateInternal(byte[] input, XSSFWorkbook preloaded,
                                                            boolean formulaMode,
                                                            List<Integer> years,
                                                            boolean includeSampleBlock) throws Exception {
        String modeLabel = formulaMode ? "公式版" : "数据版";
        ModelProdSalesIntegrateFileLog.beginSession("机种产销集成(" + modeLabel + ")");
        ModelProdSalesIntegrateLog integrateLog = new ModelProdSalesIntegrateLog();
        List<String> skipLog = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        List<String> sourceSheets = new ArrayList<>();
        XSSFWorkbook wb;
        List<ModelProdSalesRecord> records = null;
        List<ModelProdSalesRecord> projectRecords = Collections.emptyList();
        ModelProdSalesDatasetBuilder.BuildResult dataset = null;
        ModelProdSalesSheetLayout salesForecastLayout = null;
        Sheet salesForecastSheet = null;
        ModelProdSalesSalesForecastIndex salesForecastIndex = ModelProdSalesSalesForecastIndex.empty();
        ModelProdSalesPlantMasterLayout plantMasterLayout = null;
        ModelProdSalesPlantMasterIndex plantMasterIndex = ModelProdSalesPlantMasterIndex.empty();
        Sheet plantMasterSheet = null;
        ModelProdSalesYieldCycleLayout yieldCycleLayout = null;
        ModelProdSalesYieldCycleIndex yieldCycleIndex = ModelProdSalesYieldCycleIndex.empty();
        ModelProdSalesYieldCycleProcessIndex yieldProcessIndex =
                ModelProdSalesYieldCycleProcessIndex.empty();
        Sheet yieldCycleSheet = null;
        List<String> plantIds = Collections.emptyList();
        ModelProdSalesBundleSheetIndex bundleIndex = ModelProdSalesBundleSheetIndex.empty();
        Sheet bundleSheet = null;

        integrateLog.section("集成开始");
        integrateLog.stat("formula_mode", formulaMode);
        integrateLog.stat("years", years);
        integrateLog.info("模式：" + modeLabel + "，年份：" + years);

        try {
        // 生成用列下标：从库表头自动绑定（改库无需手改 Layout 常量）
        ModelProdSalesPlantColBind.Bound cols =
                ModelProdSalesHeaderCatalog.syncPlantColumnsFromCatalog();
        integrateLog.info("厂别固定列已自动绑定：" + cols.describe());

        if (preloaded != null) {
            wb = preloaded;
            integrateLog.info("使用内存工作簿（跳过二次打开 xlsx）");
            integrateLog.stat("workbook_sheet_count", wb.getNumberOfSheets());
            collectSourceSheets(wb, sourceSheets);
            integrateLog.info("源 Sheet 数：" + sourceSheets.size() + " → " + sourceSheets);
            removeGeneratedOutputSheets(wb);

            integrateLog.section("扫描源 Sheet 并构建数据集");
            integrateLog.beginStep("构建数据集");
            dataset = ModelProdSalesDatasetBuilder.build(wb, years, integrateLog);
            integrateLog.endStep("构建数据集");
            ModelProdSalesIntegrateDiagnostic.logDataset(dataset,
                    wb.getSheet(ModelProdSalesConstants.SHEET_YIELD_CYCLE),
                    wb.getSheet(ModelProdSalesConstants.SHEET_PLANT_MASTER),
                    wb.getSheet(ModelProdSalesConstants.SHEET_SALES_FORECAST),
                    years);

            skipLog.addAll(dataset.getSkipLog());
            records = dataset.getRecords();
            salesForecastLayout = dataset.salesForecastLayout();
            salesForecastIndex = dataset.getSalesForecastIndex();
            plantMasterLayout = dataset.getPlantMasterLayout();
            plantMasterIndex = dataset.getPlantMasterIndex();
            yieldCycleLayout = dataset.getYieldCycleLayout();
            yieldCycleIndex = dataset.getYieldCycleIndex();
            yieldProcessIndex = dataset.getYieldProcessIndex();
            plantIds = dataset.getPlantIds();
            if (plantMasterLayout != null) {
                plantMasterSheet = wb.getSheet(ModelProdSalesConstants.SHEET_PLANT_MASTER);
                integrateLog.info("主 Sheet「投产厂区」：厂区 " + plantIds + "，数据套 " + records.size());
            }
            if (salesForecastLayout != null) {
                salesForecastSheet = wb.getSheet(ModelProdSalesConstants.SHEET_SALES_FORECAST);
                integrateLog.info("已定位「销售预测」Sheet，月表头匹配 "
                        + salesForecastLayout.getMonthColByLabel().size() + " 列");
                integrateLog.info("销售预测月列公式：按四键在 Java 侧定位源行，单格引用（无 SUMIFS）");
                if (!salesForecastIndex.isEmpty()) {
                    integrateLog.info("已预建销售预测四键索引，块内月列不再重复扫表");
                }
            } else {
                integrateLog.info("未找到「销售预测」Sheet 或表头无效，销售预测月列将留空/-");
            }
            if (yieldCycleLayout != null) {
                yieldCycleSheet = wb.getSheet(ModelProdSalesConstants.SHEET_YIELD_CYCLE);
                integrateLog.info("已定位「良率+生产周期」Sheet，周列 "
                        + yieldCycleLayout.getWeekColByLabel().size() + " 个");
            } else {
                integrateLog.info("未找到「良率+生产周期」Sheet，投产计划-DP 周将无法用源良率除");
            }
            if (records.isEmpty()) {
                skipLog.add("无有效数据套，数据区留空");
                integrateLog.info("警告：数据集为空");
            }
            if (dataset.totalRowsScanned() > 50_000) {
                integrateLog.info("警告：累计扫描行数 " + dataset.totalRowsScanned()
                        + " 较大，可能影响性能；请检查源 Sheet 是否含大量空行或冗余数据");
            }
            renameMonthlyBundleSheet(wb, integrateLog);
            bundleSheet = ModelProdSalesConstants.findProjectSummarySheet(wb);
            if (bundleSheet != null) {
                ModelProdSalesFilledBundleValidateSupport.validate(bundleSheet);
                ModelProdSalesProjectSummaryNumericCoerce.apply(bundleSheet);
                integrateLog.info("项目动态列已数值化（文本数字→数值，\"-\"→空）");
                bundleIndex = ModelProdSalesBundleSheetIndex.build(bundleSheet, years);
                integrateLog.info("已建月集成「项目」索引，套数键 "
                        + (bundleIndex.isEmpty() ? 0 : "已就绪") + "，公式将直链此 Sheet");
                ModelProdSalesBundleDrivenSupport.Result driven =
                        ModelProdSalesBundleDrivenSupport.build(bundleSheet, years);
                projectRecords = driven.getProjectRecords();
                if (driven.hasPlants()) {
                    plantIds = driven.getPlantIds();
                    records = driven.getRecords();
                    integrateLog.info("产销xxxx 按「项目」驱动：厂别 " + plantIds
                            + "，厂别套 " + records.size()
                            + "；产销汇总项目套 " + projectRecords.size());
                } else {
                    integrateLog.info("项目无投产厂别有数行，不生成产销xxxx；项目套 "
                            + projectRecords.size());
                    plantIds = Collections.emptyList();
                    if (records == null) {
                        records = Collections.emptyList();
                    }
                }
            } else {
                integrateLog.info("未找到月集成 Sheet，公式无法直链项目");
            }
        } else if (input != null && input.length > 0) {
            integrateLog.stat("input_bytes", input.length);
            integrateLog.info("上传文件大小：" + ModelProdSalesIntegrateLog.formatBytes(input.length));

            integrateLog.beginStep("读取 Excel 工作簿");
            Workbook loaded;
            try {
                loaded = ModelProdSalesPoiBootstrap.openWorkbook(input, "上传文件");
            } catch (Exception ex) {
                integrateLog.info("读取 Excel 失败：" + ex.getMessage());
                log.error("[机种产销] 读取 Excel 失败", ex);
                throw friendlyExcelError(ex);
            }
            integrateLog.endStep("读取 Excel 工作簿");
            integrateLog.stat("workbook_sheet_count", loaded.getNumberOfSheets());

            collectSourceSheets(loaded, sourceSheets);
            integrateLog.info("源 Sheet 数：" + sourceSheets.size() + " → " + sourceSheets);

            if (loaded instanceof XSSFWorkbook) {
                wb = (XSSFWorkbook) loaded;
                removeGeneratedOutputSheets(wb);

                integrateLog.section("扫描源 Sheet 并构建数据集");
                integrateLog.beginStep("构建数据集");
                dataset = ModelProdSalesDatasetBuilder.build(wb, years, integrateLog);
                integrateLog.endStep("构建数据集");
                ModelProdSalesIntegrateDiagnostic.logDataset(dataset,
                        wb.getSheet(ModelProdSalesConstants.SHEET_YIELD_CYCLE),
                        wb.getSheet(ModelProdSalesConstants.SHEET_PLANT_MASTER),
                        wb.getSheet(ModelProdSalesConstants.SHEET_SALES_FORECAST),
                        years);

                skipLog.addAll(dataset.getSkipLog());
                records = dataset.getRecords();
                salesForecastLayout = dataset.salesForecastLayout();
                salesForecastIndex = dataset.getSalesForecastIndex();
                plantMasterLayout = dataset.getPlantMasterLayout();
                plantMasterIndex = dataset.getPlantMasterIndex();
                yieldCycleLayout = dataset.getYieldCycleLayout();
                yieldCycleIndex = dataset.getYieldCycleIndex();
                yieldProcessIndex = dataset.getYieldProcessIndex();
                plantIds = dataset.getPlantIds();
                if (plantMasterLayout != null) {
                    plantMasterSheet = wb.getSheet(ModelProdSalesConstants.SHEET_PLANT_MASTER);
                    integrateLog.info("主 Sheet「投产厂区」：厂区 " + plantIds + "，数据套 " + records.size());
                }
                if (salesForecastLayout != null) {
                    salesForecastSheet = wb.getSheet(ModelProdSalesConstants.SHEET_SALES_FORECAST);
                    integrateLog.info("已定位「销售预测」Sheet，月表头匹配 "
                            + salesForecastLayout.getMonthColByLabel().size() + " 列");
                    integrateLog.info("销售预测月列公式：按四键在 Java 侧定位源行，单格引用（无 SUMIFS）");
                    if (!salesForecastIndex.isEmpty()) {
                        integrateLog.info("已预建销售预测四键索引，块内月列不再重复扫表");
                    }
                } else {
                    integrateLog.info("未找到「销售预测」Sheet 或表头无效，销售预测月列将留空/-");
                }
                if (yieldCycleLayout != null) {
                    yieldCycleSheet = wb.getSheet(ModelProdSalesConstants.SHEET_YIELD_CYCLE);
                    integrateLog.info("已定位「良率+生产周期」Sheet，周列 "
                            + yieldCycleLayout.getWeekColByLabel().size() + " 个");
                } else {
                    integrateLog.info("未找到「良率+生产周期」Sheet，投产计划-DP 周将无法用源良率除");
                }
                if (records.isEmpty()) {
                    skipLog.add("无有效数据套，数据区留空");
                    integrateLog.info("警告：数据集为空");
                }
                if (dataset.totalRowsScanned() > 50_000) {
                    integrateLog.info("警告：累计扫描行数 " + dataset.totalRowsScanned()
                            + " 较大，可能影响性能；请检查源 Sheet 是否含大量空行或冗余数据");
                }
                // 月集成「产销数据」提前更名为「项目汇总」，供产销xxxx 公式直链，并驱动厂别套数
            renameMonthlyBundleSheet(wb, integrateLog);
            bundleSheet = ModelProdSalesConstants.findProjectSummarySheet(wb);
            if (bundleSheet != null) {
                ModelProdSalesFilledBundleValidateSupport.validate(bundleSheet);
                ModelProdSalesProjectSummaryNumericCoerce.apply(bundleSheet);
                integrateLog.info("项目动态列已数值化（文本数字→数值，\"-\"→空）");
                bundleIndex = ModelProdSalesBundleSheetIndex.build(bundleSheet, years);
                integrateLog.info("已建月集成「项目」索引，套数键 "
                        + (bundleIndex.isEmpty() ? 0 : "已就绪") + "，公式将直链此 Sheet");
                ModelProdSalesBundleDrivenSupport.Result driven =
                        ModelProdSalesBundleDrivenSupport.build(bundleSheet, years);
                projectRecords = driven.getProjectRecords();
                if (driven.hasPlants()) {
                    plantIds = driven.getPlantIds();
                    records = driven.getRecords();
                    integrateLog.info("产销xxxx 按「项目」驱动：厂别 " + plantIds
                            + "，厂别套 " + records.size()
                            + "；产销汇总项目套 " + projectRecords.size());
                } else {
                    integrateLog.info("项目无投产厂别有数行，不生成产销xxxx；项目套 "
                            + projectRecords.size());
                    plantIds = Collections.emptyList();
                    if (records == null) {
                        records = Collections.emptyList();
                    }
                }
            } else {
                integrateLog.info("未找到月集成 Sheet，公式无法直链项目");
            }
        } else {
            loaded.close();
            wb = new XSSFWorkbook();
            skipLog.add("源文件为 .xls 格式，无法保留原 Sheet，已新建 xlsx 并仅生成汇总 Sheet");
            integrateLog.info("源文件为 .xls，无法保留原 Sheet");
        }
        } else {
            wb = new XSSFWorkbook();
            skipLog.add("未上传源文件，已生成空白工作簿");
            integrateLog.info("无上传文件，仅生成表头/样例");
        }

        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        List<String> outputSheets = new ArrayList<>();
        try {
            boolean writeSample = includeSampleBlock
                    && (records == null || records.isEmpty())
                    && (projectRecords == null || projectRecords.isEmpty());
            int totalBlocks = 0;

            // 产销汇总：先直链项目汇总写骨架；厂别写完后各项改为 SUM(产销xxxx)
            // DP 厂别加周：汇总与厂别同周判定依赖厂别套列表，须在写汇总前 install
            boolean dpPlantContextInstalled = false;
            if (records != null && !records.isEmpty()
                    && plantIds != null && !plantIds.isEmpty()) {
                ModelProdSalesBundleSheetIndex.installDpMultiPlantProducts(records);
                dpPlantContextInstalled = true;
            }
            try {
            ModelProdSalesStyles sharedStyles = new ModelProdSalesStyles(wb);
            if (projectRecords != null && !projectRecords.isEmpty()
                    && bundleIndex != null && !bundleIndex.isEmpty()) {
                integrateLog.section("生成产销汇总（直链项目汇总）");
                integrateLog.beginStep("写入产销汇总");
                String summaryName = ModelProdSalesConstants.SUMMARY_SHEET_NAME;
                int existing = wb.getSheetIndex(summaryName);
                if (existing >= 0) {
                    wb.removeSheetAt(existing);
                }
                // 产销汇总先写临时公式（直链项目汇总）；厂别写完后各项再改为 SUM(产销xxxx)
                ModelProdSalesSheetBuilder.buildOutputSheet(wb, summaryName, years, false, true,
                        projectRecords, salesForecastLayout, salesForecastSheet, salesForecastIndex,
                        plantMasterLayout, plantMasterSheet, plantMasterIndex,
                        yieldCycleLayout, yieldCycleSheet, yieldCycleIndex, yieldProcessIndex,
                        bundleIndex, bundleSheet, null, sharedStyles);
                ModelProdSalesIntegrateDiagnostic.logOutputSheet(
                        wb.getSheet(summaryName), summaryName, years, true, projectRecords);
                outputSheets.add(summaryName);
                totalBlocks += projectRecords.size();
                integrateLog.info("「" + summaryName + "」项目套 " + projectRecords.size()
                        + "（临时直链「项目汇总」；稍后各项改为 SUM 厂别表）");
                integrateLog.endStep("写入产销汇总");
            }

            if (plantIds != null && !plantIds.isEmpty()) {
                integrateLog.section("按厂别写出产销xxxx");
                integrateLog.beginStep("写入各厂别产销 Sheet");
                ModelProdSalesWeekAxis weekAxis = ModelProdSalesWeekAxis.of(
                        ModelProdSalesLayout.columnMap(years));
                ModelProdSalesCrossPlantModuleInputPlan delayPlan =
                        ModelProdSalesCrossPlantModuleInputPlan.build(
                                records, weekAxis, bundleIndex, bundleSheet);
                if (!delayPlan.isEmpty()) {
                    integrateLog.info("跨厂模块投入延周：已生成判定计划");
                }
                try {
                    ModelProdSalesCrossPlantModuleInputPlan.install(delayPlan);
                    for (String plantId : plantIds) {
                        if (ModelProdSalesConstants.isPublicTailSheet(plantId)
                                || ModelProdSalesConstants.isPublicSheetSlot(plantId)) {
                            integrateLog.info("厂别 " + plantId + " 为透传公共 Sheet，跳过生成");
                            continue;
                        }
                        List<ModelProdSalesRecord> plantRecords = filterRecordsByPlant(records, plantId);
                        if (plantRecords.isEmpty()) {
                            integrateLog.info("厂别 " + plantId + " 无数据套，跳过");
                            continue;
                        }
                        String outName = ModelProdSalesConstants.plantOutputSheetName(plantId);
                        totalBlocks += plantRecords.size();
                        integrateLog.info("Sheet「" + outName + "」数据套数：" + plantRecords.size());
                        // 数据版也先写公式，再固化为数值，保证与公式版打开所见一致
                        // 产销xxxx：直链「项目汇总」（含投产计划-DP 销售，不经产销汇总，避免环引用）
                        ModelProdSalesSheetBuilder.buildOutputSheet(wb, outName, years, false, true,
                                plantRecords, salesForecastLayout, salesForecastSheet, salesForecastIndex,
                                plantMasterLayout, plantMasterSheet, plantMasterIndex,
                                yieldCycleLayout, yieldCycleSheet, yieldCycleIndex, yieldProcessIndex,
                                bundleIndex, bundleSheet, null, sharedStyles);
                        ModelProdSalesIntegrateDiagnostic.logOutputSheet(
                                wb.getSheet(outName), outName, years, true, plantRecords);
                        outputSheets.add(outName);
                    }
                } finally {
                    ModelProdSalesCrossPlantModuleInputPlan.clear();
                }
                integrateLog.endStep("写入各厂别产销 Sheet");
                integrateLog.beginStep("产销汇总各项改为 SUM 厂别表");
                ModelProdSalesSummaryModuleRollupSupport.rewriteAllItemRowsFromPlants(
                        wb, years, projectRecords, records, plantIds, true, integrateLog);
                integrateLog.endStep("产销汇总各项改为 SUM 厂别表");
                integrateLog.beginStep("生成集团汇总");
                ModelProdSalesGroupSummarySupport.buildFromSummary(wb, integrateLog);
                integrateLog.endStep("生成集团汇总");
                int plantSheetCount = 0;
                for (String n : outputSheets) {
                    if (ModelProdSalesConstants.isPlantOutputSheetName(n)) {
                        plantSheetCount++;
                    }
                }
                integrateLog.stat("plant_sheet_count", plantSheetCount);
            } else if (projectRecords == null || projectRecords.isEmpty()) {
                integrateLog.section("无项目/厂别数据");
                integrateLog.info("不生成「产销汇总」「产销xxxx」；裁剪时将月集成保留为「项目汇总」");
                if (writeSample) {
                    integrateLog.info("无上传数据且需样例：仍不生成独立汇总表（样例场景请带源文件）");
                }
            } else if (plantIds == null || plantIds.isEmpty()) {
                integrateLog.section("无厂别数据");
                integrateLog.info("已生成「产销汇总」；不生成「产销xxxx」");
                integrateLog.beginStep("生成集团汇总");
                ModelProdSalesGroupSummarySupport.buildFromSummary(wb, integrateLog);
                integrateLog.endStep("生成集团汇总");
            }
            } finally {
                if (dpPlantContextInstalled) {
                    ModelProdSalesBundleSheetIndex.clearDpMultiPlantProducts();
                }
            }

            integrateLog.stat("summary_blocks", totalBlocks);
            integrateLog.stat("summary_total_columns", ModelProdSalesLayout.totalColCount(years));

            integrateLog.beginStep("补齐厂别表 1000/2000/5000/6000");
            ensureStandardPlantSheets(wb, years, integrateLog);
            integrateLog.endStep("补齐厂别表 1000/2000/5000/6000");
            integrateLog.beginStep("项目瓶颈物料改为 SUM 分厂");
            ModelProdSalesProjectBottleneckRollupSupport.rewriteFromPlants(
                    wb, bundleSheet, bundleIndex, projectRecords,
                    java.util.Arrays.asList(ModelProdSalesConstants.SALES_FORECAST_PLANT_IDS),
                    integrateLog);
            integrateLog.endStep("项目瓶颈物料改为 SUM 分厂");

            integrateLog.beginStep("裁剪最终工作簿 Sheet");
            List<String> finalSheets = ModelProdSalesFinalWorkbookTrimSupport.trimToProdSalesAndOutputs(
                    wb, formulaMode, integrateLog);
            integrateLog.endStep("裁剪最终工作簿 Sheet");
            integrateLog.beginStep("项目/汇总标签色 + 项目隐藏1-12行并冻结表头");
            ModelProdSalesSheetTabColors.applyProjectAndSummary(wb);
            ModelProdSalesProjectSheetViewSupport.applyHideAndFreeze(wb);
            integrateLog.endStep("项目/汇总标签色 + 项目隐藏1-12行并冻结表头");
            integrateLog.beginStep("项目瓶颈物料当月及之后周置灰锁定");
            int lockedBottleneck = ModelProdSalesProjectBottleneckRollupSupport.grayLockCurrentAndLaterWeeks(
                    ModelProdSalesConstants.findProjectSummarySheet(wb),
                    ModelProdSalesLayout.periodAnchor());
            integrateLog.info("「项目」瓶颈物料置灰锁定 " + lockedBottleneck + " 格（当月及之后周，公式仍计算）");
            integrateLog.endStep("项目瓶颈物料当月及之后周置灰锁定");
            integrateLog.stat("final_sheet_count", wb.getNumberOfSheets());
            // 结果名以裁剪后为准（含「项目」「汇总」「集团汇总」）
            outputSheets.clear();
            for (String name : finalSheets) {
                if (ModelProdSalesConstants.isProjectSummarySheetName(name)
                        || ModelProdSalesConstants.isSummarySheetName(name)
                        || ModelProdSalesConstants.isGroupSummarySheetName(name)
                        || ModelProdSalesConstants.isPlantOutputSheetName(name)) {
                    outputSheets.add(name);
                }
            }

            integrateLog.beginStep("检查厂别/汇总：瓶颈投产-物料 ≤ 投产计划-DP（超限标红）");
            List<String> bnDpWarnings =
                    ModelProdSalesPlantBottleneckDpValidateSupport.validateAfterEvaluate(wb, integrateLog);
            if (bnDpWarnings != null && !bnDpWarnings.isEmpty()) {
                warnings.addAll(bnDpWarnings);
            }
            integrateLog.endStep("检查厂别/汇总：瓶颈投产-物料 ≤ 投产计划-DP（超限标红）");

            if (!formulaMode) {
                integrateLog.beginStep("数据版：厂别表公式算值并固化为数值（汇总与集团汇总保留公式）");
                ModelProdSalesFormulaValueFlattener.flattenOutputSheets(wb, integrateLog);
                integrateLog.endStep("数据版：厂别表公式算值并固化为数值（汇总与集团汇总保留公式）");
            }

            integrateLog.beginStep("输出 xlsx 文件");
            wb.write(bos);
            integrateLog.endStep("输出 xlsx 文件");
            integrateLog.stat("output_bytes", bos.size());
            integrateLog.info("输出文件大小：" + ModelProdSalesIntegrateLog.formatBytes(bos.size()));
        } finally {
            wb.close();
        }

        integrateLog.section("集成完成");
        int blockCount = records == null ? 0 : records.size();
        if (blockCount == 0 && includeSampleBlock && input == null) {
            blockCount = ModelProdSalesLayout.SAMPLE_BLOCK_COUNT;
        }

        ModelProdSalesIntegrateResult result = new ModelProdSalesIntegrateResult();
        result.setWorkbookBytes(bos.toByteArray());
        result.setSourceSheetNames(sourceSheets);
        result.setOutputSheetNames(outputSheets);
        result.setSkipLog(skipLog);
        result.setWarnings(warnings);
        result.setIntegrateLog(integrateLog.getLines());
        result.setIntegrateStats(integrateLog.getStats());
        String summaryDetail = !outputSheets.isEmpty()
                ? "输出 Sheet：" + outputSheets
                : "无输出 Sheet";
        result.setSummary(modeLabel + "已生成（年份 " + years + "，" + summaryDetail + ")");

        ModelProdSalesIntegrateFileLog.line("完成",
                "诊断日志=" + ModelProdSalesIntegrateFileLog.latestPath().toAbsolutePath());
        ModelProdSalesIntegrateFileLog.endSession("OK", result.getSummary());
        return result;
        } catch (Exception ex) {
            ModelProdSalesIntegrateFileLog.line("异常", ex.getClass().getSimpleName() + ": " + ex.getMessage());
            ModelProdSalesIntegrateFileLog.endSession("失败", ex.getMessage());
            throw ex;
        }
    }

    private static void renameMonthlyBundleSheet(XSSFWorkbook wb, ModelProdSalesIntegrateLog log) {
        int prodIdx = wb.getSheetIndex(ModelProdSalesConstants.SHEET_PROD_SALES_DATA);
        if (prodIdx < 0) {
            // 已是「项目汇总」等旧名：统一为「项目」
            int legacyIdx = wb.getSheetIndex(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME_LEGACY);
            if (legacyIdx >= 0
                    && wb.getSheetIndex(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME) < 0) {
                wb.setSheetName(legacyIdx, ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
                if (log != null) {
                    log.info("月集成「"
                            + ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME_LEGACY + "」→「"
                            + ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME + "」（供公式直链）");
                }
            }
            return;
        }
        int projectIdx = ModelProdSalesConstants.findProjectSummarySheetIndex(wb);
        if (projectIdx >= 0 && projectIdx != prodIdx) {
            wb.removeSheetAt(projectIdx);
            prodIdx = wb.getSheetIndex(ModelProdSalesConstants.SHEET_PROD_SALES_DATA);
            if (prodIdx < 0) {
                return;
            }
        }
        String current = wb.getSheetName(prodIdx);
        if (!ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME.equals(current)) {
            wb.setSheetName(prodIdx, ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            if (log != null) {
                log.info("月集成「" + current + "」→「"
                        + ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME + "」（供公式直链）");
            }
        }
    }

    private static Exception friendlyExcelError(Exception ex) {
        String msg = ex.getMessage();
        if (msg != null && msg.contains("Zip bomb")) {
            return new IllegalStateException(
                    "Excel 解压被 POI 安全策略拦截（styles 压缩比过高）。已自动放宽阈值，若仍失败请用 Excel 重新保存源文件后再上传。原始信息："
                            + msg, ex);
        }
        return ex;
    }

    public ModelProdSalesIntegrateResult generateTemplate(boolean formulaMode, List<Integer> years,
                                                          boolean includeSampleBlock) throws Exception {
        return integrate((byte[]) null, formulaMode, years, includeSampleBlock);
    }

    private static void removeGeneratedOutputSheets(Workbook wb) {
        for (int i = wb.getNumberOfSheets() - 1; i >= 0; i--) {
            if (ModelProdSalesConstants.isGeneratedOutputSheet(wb.getSheetName(i))) {
                wb.removeSheetAt(i);
            }
        }
    }

    /** 四个标准厂别都出表；没有数据套时只保留表头和顶部 Total。 */
    private static void ensureStandardPlantSheets(XSSFWorkbook wb, List<Integer> years,
                                                  ModelProdSalesIntegrateLog log) {
        if (wb == null) {
            return;
        }
        ModelProdSalesStyles styles = new ModelProdSalesStyles(wb);
        for (String plantId : ModelProdSalesConstants.SALES_FORECAST_PLANT_IDS) {
            String name = ModelProdSalesConstants.plantOutputSheetName(plantId);
            if (wb.getSheet(name) != null) {
                continue;
            }
            ModelProdSalesSheetBuilder.buildOutputSheet(
                    wb, name, years, false, true, java.util.Collections.<ModelProdSalesRecord>emptyList(),
                    null, null, null,
                    null, null, null,
                    null, null, null, null,
                    null, null, null, styles);
            if (log != null) {
                log.info("厂别 " + name + " 无数据套，已生成空表（表头）");
            }
        }
    }

    private static List<ModelProdSalesRecord> filterRecordsByPlant(List<ModelProdSalesRecord> records,
                                                                   String plantId) {
        List<ModelProdSalesRecord> out = new ArrayList<>();
        if (records == null) {
            return out;
        }
        for (ModelProdSalesRecord r : records) {
            if (plantId.equals(r.getRatio())) {
                out.add(r);
            }
        }
        return out;
    }

    private static void collectSourceSheets(Workbook wb, List<String> sourceSheets) {
        sourceSheets.clear();
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            String name = wb.getSheetName(i);
            if (!ModelProdSalesConstants.isGeneratedOutputSheet(name)) {
                sourceSheets.add(name);
            }
        }
    }
}
