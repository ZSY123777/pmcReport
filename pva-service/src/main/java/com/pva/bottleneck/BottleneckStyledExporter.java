package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 纯代码生成 9 张原始表导出：表头/列宽/行高/颜色与标准瓶颈表一致（写死在 {@link BnSheetTheme} / {@link BnExportStyles}）。
 */
public class BottleneckStyledExporter {

    /**
     * 预取等待上限：正常 2 分钟内完成导出，留足余量。
     * <p>一旦超过即判定线程池/DB 异常，直接失败返回，避免前端无限转圈。</p>
     */
    private static final long PREFETCH_TIMEOUT_SECONDS = 600L;

    private final JdbcTemplate jdbcTemplate;

    public BottleneckStyledExporter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public byte[] export(String uploadUser) throws Exception {
        BnProdPlanFormulaStore.ensureColumns(jdbcTemplate);
        CompletableFuture<java.util.Set<String>> splitWeeksFuture = BnExportPrefetch.supplyAsync(
                () -> BnSplitMonthMeta.weekLabels(jdbcTemplate, uploadUser));
        CompletableFuture<BnStyledRawPrefetch> rawFuture =
                BnExportPrefetch.supplyAsync(() -> BnStyledRawPrefetch.load(jdbcTemplate, uploadUser));
        CompletableFuture<BnExportContext> ctxFuture =
                BnExportPrefetch.supplyAsync(() -> BnExportContext.load(jdbcTemplate, uploadUser));
        CompletableFuture<BnDemandSummaryValues> demandFuture =
                BnExportPrefetch.supplyAsync(() -> BnDemandSummaryValues.load(jdbcTemplate, uploadUser));
        CompletableFuture<BnPeriodQtyValues> periodFuture =
                BnExportPrefetch.supplyAsync(() -> BnPeriodQtyValues.load(jdbcTemplate, uploadUser));
        CompletableFuture<BnSheetExtraStore> extrasFuture =
                BnExportPrefetch.supplyAsync(() -> BnSheetExtraStore.load(jdbcTemplate, uploadUser));
        CompletableFuture<DemandSummaryExporter.ExportPayload> demandRdFuture =
                BnExportPrefetch.supplyAsync(() -> new DemandSummaryExporter(jdbcTemplate).tryLoadRdPayload(uploadUser));
        java.util.Set<String> splitWeeks = splitWeeksFuture.join();
        BnExportSession.open(splitWeeks);
        long tFill = System.currentTimeMillis();
        try (SXSSFWorkbook wb = new SXSSFWorkbook(5000)) {
            // 不压缩临时文件：生成更快（落盘体积略大，最终 zip 仍压缩）
            wb.setCompressTempFiles(false);
            BnExportStyles styles = BnExportStyles.create(wb);
            long tRawWait = System.currentTimeMillis();
            BnStyledRawPrefetch raw = await(rawFuture, "rawPrefetch");
            BnExportSession.recordRawPrefetchWaitMs(System.currentTimeMillis() - tRawWait);
            // 整合段的内存加工（mat/bom/stock/altGroup 归一化）与「写 9 张原始表」重叠执行，
            // 不占用请求线程，也不改变任何取值/公式逻辑。
            CompletableFuture<BnIntegrateValues> valuesFuture = BnExportPrefetch.supplyAsync(
                    () -> BnIntegrateValues.load(jdbcTemplate, uploadUser, raw));
            long tRawWrite = System.currentTimeMillis();
            exportAltGroup(wb, styles, raw.altGroupRows);
            exportProdPlan(wb, styles, raw, uploadUser);
            exportBomList(wb, styles, raw.bomRows);
            exportMaterialMaster(wb, styles, raw.materialRows);
            exportRdFromDemandSummary(wb, styles, raw, awaitRdPayload(demandRdFuture));
            exportInventory(wb, styles, raw.inventoryRows, raw.locationRows.size());
            exportInventoryBlock(wb, styles, raw.inventoryBlockRows);
            exportArrivalPlan(wb, styles, raw);
            exportLocationOwner(wb, styles, raw.locationRows);
            BnExportSession.recordRawSheetsMs(System.currentTimeMillis() - tRawWrite);
            long tIntegrateWait = System.currentTimeMillis();
            BnIntegrateValues values = await(valuesFuture, "integrateValues");
            BnPeriodQtyValues periodQty = await(periodFuture, "periodQty");
            // 表内「到料计划」Sheet 已换成飞书共享数据时，Java 的缺口/风险计算必须用同一份
            //（已按投产计划表头逐列对齐：每个时间段只在周列或月列取一次，不会重复累加），
            // 否则「进了瓶颈汇总但备注公式算不出风险」。
            raw.applySharedArrivalTo(periodQty);
            BnIntegrateExportData integrateData = BnIntegrateExportData.assemble(
                    await(ctxFuture, "exportContext"),
                    values,
                    await(demandFuture, "demandSummary"),
                    periodQty,
                    await(extrasFuture, "sheetExtras"));
            BnExportSession.recordIntegratePrefetchWaitMs(System.currentTimeMillis() - tIntegrateWait);
            long tIntegrateWrite = System.currentTimeMillis();
            int weekCount = new BnIntegrateExporter(jdbcTemplate).export(wb, styles, integrateData);
            BnExportSession.recordIntegrateWriteMs(System.currentTimeMillis() - tIntegrateWrite);
            BnExportSession.recordFillMs(System.currentTimeMillis() - tFill);
            // 用户导入的投产计划/BOM清单按原件保留公式；其余 Sheet 与计算仍按库生成
            BnPreservedSheetCopier.copyPreservedSheets(wb, uploadUser);
            BnProdPlanExtraSheetCopier.copyExtraSheets(wb, uploadUser);
            byte[] bytes = BnWorkbookFinish.finishExport(wb, weekCount, BnExportSession.registry());
            wb.dispose();
            return BnExternalLinksPreserver.preserve(bytes, BnProdPlanOriginalStore.file(uploadUser));
        } finally {
            BnExportSession.publishFinishTimings();
            BnExportSession.close();
        }
    }

    private void exportAltGroup(SXSSFWorkbook wb, BnExportStyles styles, List<Map<String, Object>> rows) {
        Sheet sheet = wb.createSheet(BnSheetNames.ALT_GROUP);
        BnSheetTheme.setRowHeight(sheet, 1, BnSheetTheme.AltGroup.HEADER_HEIGHT);
        for (int i = 0; i < BnSheetTheme.AltGroup.COL_WIDTHS.length; i++) {
            BnSheetTheme.setColWidth(sheet, i + 1, BnSheetTheme.AltGroup.COL_WIDTHS[i]);
        }
        BnExportCells.headers(sheet, 1, 1, BnSheetHeaders.ALT_GROUP, styles.altGroupHeader);
        int r = BnSheetLayout.AltGroup.DATA_START_ROW;
        for (Map<String, Object> row : rows) {
            BnExportCells.values(sheet, r++, 1,
                    new Object[]{row.get("BomMaterialNo"), row.get("Category"), row.get("Supplier"),
                            row.get("AltGroup"), row.get("Remark")}, styles.dengxianData, styles.qty);
        }
        int lastRow = rows.isEmpty() ? 1 : r - 1;
        BnExportAutoFilter.apply(sheet, 1, lastRow, 1, 5);
        BnExportFreeze.belowHeaderRow(sheet, 1);
    }

    private void exportProdPlan(SXSSFWorkbook wb, BnExportStyles styles, BnStyledRawPrefetch raw, String uploadUser) {
        Sheet sheet = wb.createSheet(BnSheetNames.PROD_PLAN);
        int headerRow = BnSheetLayout.ProdPlan.HEADER_ROW;
        BnSheetTheme.setRowHeight(sheet, headerRow, BnSheetTheme.ProdPlan.HEADER_HEIGHT);
        BnSheetTheme.applyColWidths(sheet, BnSheetTheme.ProdPlan.COLS, BnSheetTheme.ProdPlan.WIDTHS);
        List<BnPeriodCol> periods = raw.prodPeriods;
        List<BnPeriodLayout.ClassifiedPeriod> classified = BnPeriodLayout.classify(periods);
        BnExportCells.header(sheet, 2, BnSheetLayout.ProdPlan.COL_PROCESS, "PCBA", styles.groupLabelPlain);
        BnExportCells.header(sheet, 3, BnSheetLayout.ProdPlan.COL_PROCESS, "光学", styles.groupLabelPlain);
        for (BnPeriodLayout.ClassifiedPeriod cp : classified) {
            BnProdPlanPeriodCaption cap = raw.prodPeriodCaptions.getOrDefault(cp.col,
                    BnProdPlanPeriodCaption.EMPTY);
            String row1 = cap.row1.isEmpty() ? BnPeriodLayout.groupLabel(cp.band) : cap.row1;
            BnExportCells.header(sheet, 1, cp.col, row1, styles.groupLabelPlain);
            if (!cap.row2.isEmpty()) {
                BnExportCells.header(sheet, 2, cp.col, cap.row2, styles.groupLabelPlain);
            }
            if (!cap.row3.isEmpty()) {
                BnExportCells.header(sheet, 3, cp.col, cap.row3, styles.groupLabelPlain);
            }
        }
        BnExportCells.headers(sheet, headerRow, 1, BnSheetHeaders.PROD_PLAN_FIXED, styles.prodFixedHeader);
        for (BnPeriodLayout.ClassifiedPeriod pc : classified) {
            writeProdPeriodHeader(sheet, headerRow, pc, styles);
            if (!hasWidth(sheet, pc.col)) {
                BnSheetTheme.setColWidth(sheet, pc.col, BnSheetTheme.ProdPlan.DEFAULT_PERIOD_WIDTH);
            }
        }
        BnProdPlanFormulaStore.ensureColumns(jdbcTemplate);
        Map<String, BigDecimal> qtyMap = raw.prodQty;
        Map<String, String> qtyFormulaMap = loadProdPlanQtyFormulas(uploadUser);
        List<Map<String, Object>> baseRows = raw.prodBaseRows;
        int dataStart = BnSheetLayout.ProdPlan.DATA_START_ROW;
        int r = dataStart;
        String prevModel = null;
        String sheetTitleForModel = "";
        for (int i = 0; i < baseRows.size(); i++) {
            Map<String, Object> base = baseRows.get(i);
            int rowNo = ((Number) base.get("RowNo")).intValue();
            CellStyle textStyle = styles.dengxianData;
            CellStyle qtyStyle = styles.qty;
            BnSheetTheme.setRowHeight(sheet, r, BnSheetTheme.ProdPlan.DATA_HEIGHT);
            int groupIndex = rowIndexInModelGroup(baseRows, i);
            CellStyle formulaStyle = styles.formula;
            String model = str(base.get("ModelName"));
            if (!model.equals(prevModel)) {
                prevModel = model;
                sheetTitleForModel = str(base.get("SheetTitle"));
            }
            if (sheetTitleForModel.isEmpty()) {
                sheetTitleForModel = str(base.get("SheetTitle"));
            }
            if (groupIndex > 1) {
                BnExportCells.value(sheet, r, 1, null, textStyle, qtyStyle);
            } else {
                String projectAuxSuffix = normalizeProjectAuxLabel(str(base.get("ProjectAux")));
                if (projectAuxSuffix.isEmpty()) {
                    projectAuxSuffix = defaultProjectAuxSuffix(groupIndex);
                }
                if (projectAuxSuffix.isEmpty()) {
                    BnExportCells.value(sheet, r, 1, null, textStyle, qtyStyle);
                } else {
                    BnExportCells.formula(sheet, r, BnSheetLayout.ProdPlan.COL_PROJECT_AUX,
                            projectAuxConcatFormula(r, projectAuxSuffix), formulaStyle);
                }
            }
            String remark = str(base.get("Remark"));
            BnExportCells.textValue(sheet, r, BnSheetLayout.ProdPlan.COL_REMARK,
                    remark.isEmpty() ? null : remark, styles, textStyle);
            if (!sheetTitleForModel.isEmpty()) {
                BnExportCells.textValue(sheet, r, BnSheetLayout.ProdPlan.COL_SHEET_TITLE, sheetTitleForModel,
                        styles, textStyle);
            }
            BnExportCells.textValue(sheet, r, BnSheetLayout.ProdPlan.COL_FACTORY, base.get("Factory"),
                    styles, textStyle);
            BnExportCells.value(sheet, r, BnSheetLayout.ProdPlan.COL_MODEL, base.get("ModelName"),
                    textStyle, qtyStyle);
            BnExportCells.value(sheet, r, BnSheetLayout.ProdPlan.COL_PROCESS, base.get("ProcessStage"),
                    textStyle, qtyStyle);
            for (BnPeriodCol pc : periods) {
                String key = rowNo + "\t" + pc.label;
                BigDecimal qty = qtyMap.get(key);
                String qtyFormula = qtyFormulaMap.get(key);
                if (qtyFormula != null && !qtyFormula.isEmpty()) {
                    if (qty != null) {
                        BnExportCells.value(sheet, r, pc.col, qty, textStyle, qtyStyle);
                    }
                    BnExportCells.formulaKeepValue(sheet, r, pc.col, qtyFormula, formulaStyle);
                } else {
                    BnExportCells.value(sheet, r, pc.col, qty, textStyle, qtyStyle);
                }
            }
            r++;
        }
        int lastCol = periods.isEmpty()
                ? BnSheetLayout.ProdPlan.COL_PROCESS
                : periods.get(periods.size() - 1).col;
        int lastDataRow = baseRows.isEmpty() ? headerRow : r - 1;
        BnExportAutoFilter.apply(sheet, headerRow, lastDataRow, 1, lastCol);
        BnExportFreeze.belowHeaderRow(sheet, headerRow);
        BnSummaryOutlineHelper.expandAllRows(sheet);
    }

    private Map<String, String> loadProdPlanQtyFormulas(String uploadUser) {
        Map<String, String> map = new java.util.HashMap<>();
        try {
            List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbcTemplate,
                    "SELECT RowNo, PeriodLabel, QtyFormula FROM dbo.BN_ProdPlan WHERE UploadUser=?", uploadUser);
            for (Map<String, Object> row : rows) {
                String formula = str(row.get("QtyFormula"));
                if (formula.isEmpty()) {
                    continue;
                }
                String label = String.valueOf(row.get("PeriodLabel"));
                map.put(row.get("RowNo") + "\t" + label, formula);
                map.put(row.get("RowNo") + "\t" + BnPeriodUtil.canonicalPeriodLabel(label), formula);
            }
        } catch (RuntimeException ignored) {
            // 旧库尚未加公式列时按纯值导出
        }
        return map;
    }

    private void exportBomList(SXSSFWorkbook wb, BnExportStyles styles, List<Map<String, Object>> rows) {
        Sheet sheet = wb.createSheet(BnSheetNames.BOM_LIST);
        BnSheetTheme.setRowHeight(sheet, BnSheetLayout.BomList.HEADER_ROW, BnSheetTheme.BomList.HEADER_HEIGHT);
        BnSheetTheme.applyColWidths(sheet, BnSheetTheme.BomList.COLS, BnSheetTheme.BomList.WIDTHS);
        BnSheetTheme.applyColWidthRange(sheet, 1, BnSheetLayout.BomList.LAST_COL, BnSheetTheme.BomList.DEFAULT_COL_WIDTH);
        for (int c = 1; c <= 4; c++) {
            BnExportCells.header(sheet, BnSheetLayout.BomList.HEADER_ROW, c, BnSheetHeaders.BOM_LIST[c - 1],
                    styles.bomTealHeaderWhite);
        }
        for (int c = 5; c <= 20; c++) {
            BnExportCells.header(sheet, BnSheetLayout.BomList.HEADER_ROW, c, BnSheetHeaders.BOM_LIST[c - 1],
                    styles.bomCyanHeader);
        }
        for (int c = 21; c <= BnSheetHeaders.BOM_LIST.length; c++) {
            BnExportCells.header(sheet, BnSheetLayout.BomList.HEADER_ROW, c, BnSheetHeaders.BOM_LIST[c - 1],
                    styles.bomPlainHeader);
        }
        String[] keys = {"ModelName", "ProjectCode", "ProcessOrPcba", "PcbaEvbVer", "TopPn", "ParentPn", "MaterialNo",
                "MaterialRev", "OwnerName", "PartType", "Description", "Qty", "ScrapRate", "Supplier", "Remark",
                "AlternateGroup", "Priority", "MaterialPhase", "CocItem", "BmType", "IsDo"};
        int r = BnSheetLayout.BomList.DATA_START_ROW;
        for (Map<String, Object> row : rows) {
            BnSheetTheme.setRowHeight(sheet, r, BnSheetTheme.BomList.DATA_HEIGHT);
            writeKeyedRow(sheet, r++, 1, keys, row, styles, styles.dengxianData, styles.qty,
                    "ProjectCode", "MaterialNo", "MaterialRev", "TopPn", "ParentPn", "ScrapRate");
        }
        int bomLastRow = rows.isEmpty() ? BnSheetLayout.BomList.HEADER_ROW : r - 1;
        BnExportAutoFilter.apply(sheet, BnSheetLayout.BomList.HEADER_ROW, bomLastRow, 1, BnSheetLayout.BomList.LAST_COL);
        BnExportFreeze.belowHeaderRow(sheet, BnSheetLayout.BomList.HEADER_ROW);
    }

    private void exportMaterialMaster(SXSSFWorkbook wb, BnExportStyles styles, List<Map<String, Object>> rows) {
        Sheet sheet = wb.createSheet(BnSheetNames.MATERIAL_MASTER);
        BnSheetTheme.applyColWidths(sheet, BnSheetTheme.MaterialMaster.COLS, BnSheetTheme.MaterialMaster.WIDTHS);
        BnSheetTheme.applyColWidthRange(sheet, BnSheetLayout.MaterialMaster.FIRST_COL,
                BnSheetLayout.MaterialMaster.LAST_COL, BnSheetTheme.MaterialMaster.DEFAULT_COL_WIDTH);
        BnExportCells.headers(sheet, 1, BnSheetLayout.MaterialMaster.FIRST_COL, BnSheetHeaders.MATERIAL_MASTER,
                styles.materialGrayHeader);
        String[] keys = {"CreateDate", "MaterialNo", "MaterialRev", "MaterialDesc", "PurchaseGroupDesc",
                "MrpControllerName", "Manufacturer", "BaseUnit", "EvalScope", "MinOrderQty", "MinPackQty",
                "DeliveryDays", "ReceiptProcessDays", "MaterialGroup", "CategoryL1", "CategoryL2", "CategoryL3",
                "MaterialAttrDesc", "AssemblyScrapRate", "InHouseMake", "PlantStatus", "PriceControl", "LeadTimeDays"};
        int deliveryCol = BnSheetLayout.MaterialMaster.FIRST_COL + 11;
        int receiptCol = BnSheetLayout.MaterialMaster.FIRST_COL + 12;
        int ltCol = BnSheetLayout.MaterialMaster.FIRST_COL + 22;
        int r = BnSheetLayout.MaterialMaster.DATA_START_ROW;
        for (Map<String, Object> row : rows) {
            writeKeyedRow(sheet, r, BnSheetLayout.MaterialMaster.FIRST_COL, keys, row,
                    styles, styles.dengxianData, styles.qty, "MaterialNo", "MaterialRev", "EvalScope");
            BnExportCells.formula(sheet, r, ltCol,
                    BnExcelRef.addr(deliveryCol, r) + "+" + BnExcelRef.addr(receiptCol, r),
                    styles.dengxianData);
            r++;
        }
        int mmLastRow = rows.isEmpty() ? 1 : r - 1;
        BnExportAutoFilter.apply(sheet, 1, mmLastRow, BnSheetLayout.MaterialMaster.FIRST_COL,
                BnSheetLayout.MaterialMaster.LAST_COL);
        BnExportFreeze.belowHeaderRow(sheet, 1);
    }

    /**
     * 等待预取结果：带超时兜底，避免线程池异常时页面无限转圈。
     * <p>超时即取消任务并抛错，由控制器返回明确失败，而不是让前端干等。</p>
     */
    private static <T> T await(CompletableFuture<T> future, String stage) throws Exception {
        try {
            return future.get(PREFETCH_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (TimeoutException ex) {
            future.cancel(true);
            throw new IllegalStateException("瓶颈导出预取超时（" + stage + "，" + PREFETCH_TIMEOUT_SECONDS
                    + "s），请重试", ex);
        } catch (java.util.concurrent.ExecutionException ex) {
            Throwable cause = ex.getCause() == null ? ex : ex.getCause();
            if (cause instanceof Exception) {
                throw (Exception) cause;
            }
            throw new IllegalStateException("瓶颈导出预取失败（" + stage + "）：" + cause, cause);
        }
    }

    private static DemandSummaryExporter.ExportPayload awaitRdPayload(
            CompletableFuture<DemandSummaryExporter.ExportPayload> future) {
        try {
            return future.get(90, TimeUnit.SECONDS);
        } catch (TimeoutException ex) {
            future.cancel(true);
            return null;
        } catch (Exception ex) {
            return null;
        }
    }

    private void exportRdFromDemandSummary(SXSSFWorkbook wb, BnExportStyles styles, BnStyledRawPrefetch raw,
                                           DemandSummaryExporter.ExportPayload rdPayload) {
        try {
            if (rdPayload != null
                    && new DemandSummaryExporter(jdbcTemplate).writeRdSheetForBottleneck(wb, styles, rdPayload)) {
                return;
            }
        } catch (Exception ex) {
            throw new IllegalStateException("RD总需求写入失败: " + ex.getMessage(), ex);
        }
        exportRdDemandLegacy(wb, styles, raw, null);
    }

    private void exportRdDemandLegacy(SXSSFWorkbook wb, BnExportStyles styles, BnStyledRawPrefetch raw,
                                      String uploadUser) {
        Sheet sheet = wb.createSheet(BnSheetNames.RD_DEMAND);
        int headerRow = BnSheetLayout.RdDemand.HEADER_ROW;
        BnSheetTheme.setRowHeight(sheet, headerRow, BnSheetTheme.RdDemand.HEADER_HEIGHT);
        BnSheetTheme.applyColWidths(sheet, BnSheetTheme.RdDemand.COLS, BnSheetTheme.RdDemand.WIDTHS);
        List<BnPeriodCol> periods = raw.rdPeriods;
        List<BnPeriodLayout.ClassifiedPeriod> classified = BnPeriodLayout.classify(periods);
        writePeriodGroupRow(sheet, 1, classified, styles.groupLabelPlain, BnSheetLayout.RdDemand.COL_SIX_MONTH,
                BnSheetLayout.RdDemand.COL_TOTAL_DEMAND);
        BnExportCells.headers(sheet, headerRow, BnSheetLayout.RdDemand.FIRST_FIXED_COL, BnSheetHeaders.RD_DEMAND_FIXED,
                styles.rdFixedHeader);
        BnExportCells.header(sheet, headerRow, BnSheetLayout.RdDemand.COL_SIX_MONTH, BnSheetHeaders.RD_SIX_MONTH,
                styles.rdFixedHeader);
        BnExportCells.header(sheet, headerRow, BnSheetLayout.RdDemand.COL_TOTAL_DEMAND, BnSheetHeaders.RD_TOTAL_DEMAND,
                styles.rdFixedHeader);
        for (BnPeriodLayout.ClassifiedPeriod pc : classified) {
            writeRdPeriodHeader(sheet, headerRow, pc, styles);
            if (!hasWidth(sheet, pc.col)) {
                BnSheetTheme.setColWidth(sheet, pc.col, BnSheetTheme.RdDemand.DEFAULT_PERIOD_WIDTH);
            }
        }
        Map<String, BigDecimal> qtyMap = raw.rdQty;
        List<Map<String, Object>> baseRows = raw.rdBaseRows;
        String[] keys = {"ModelName", "ProjectCode", "ProcessOrPcba", "PcbaEvbVer", "TopPn", "ParentPn",
                "BomMaterialNo", "VersionRev", "OwnerName", "PartType", "Description", "QtyBom", "ScrapRate",
                "Supplier", "Remark", "AltGroup", "Priority", "MaterialPhase", "AltGroupLarge"};
        LocalDate today = LocalDate.now();
        int sixStartCol = BnRdDemandSum.sixMonthStartCol(periods, today);
        int sixEndCol = BnRdDemandSum.sixMonthEndCol(periods, today);
        int totalFirstCol = periods.isEmpty() ? -1 : periods.get(0).col;
        int totalLastCol = periods.isEmpty() ? -1 : periods.get(periods.size() - 1).col;
        int dataStart = BnSheetLayout.RdDemand.DATA_START_ROW;
        for (Map<String, Object> base : baseRows) {
            int rowNo = ((Number) base.get("RowNo")).intValue();
            int r = dataStart + rowNo - 1;
            writeKeyedRow(sheet, r, BnSheetLayout.RdDemand.FIRST_FIXED_COL, keys, base,
                    styles, styles.dengxianData, styles.qty, "ProjectCode", "BomMaterialNo", "ScrapRate");
            BnExportCells.formula(sheet, r, BnSheetLayout.RdDemand.COL_SIX_MONTH,
                    BnRdDemandSum.sixMonthFormula(r, sixStartCol, sixEndCol), styles.dengxianData);
            BnExportCells.formula(sheet, r, BnSheetLayout.RdDemand.COL_TOTAL_DEMAND,
                    BnRdDemandSum.totalFormula(r, totalFirstCol, totalLastCol), styles.dengxianData);
            for (BnPeriodCol pc : periods) {
                BnExportCells.value(sheet, r, pc.col, qtyMap.get(rowNo + "\t" + pc.label),
                        styles.dengxianData, styles.qty);
            }
        }
        int rdLastCol = periods.isEmpty()
                ? BnSheetLayout.RdDemand.COL_TOTAL_DEMAND
                : periods.get(periods.size() - 1).col;
        int rdLastRow = baseRows.isEmpty()
                ? headerRow
                : dataStart + ((Number) baseRows.get(baseRows.size() - 1).get("RowNo")).intValue() - 1;
        BnExportAutoFilter.apply(sheet, headerRow, rdLastRow, BnSheetLayout.RdDemand.FIRST_FIXED_COL, rdLastCol);
        BnExportFreeze.belowHeaderRow(sheet, headerRow);
    }

    private void exportInventory(SXSSFWorkbook wb, BnExportStyles styles, List<Map<String, Object>> rows,
                                 int locationRowCount) {
        Sheet sheet = wb.createSheet(BnSheetNames.INVENTORY);
        BnSheetTheme.applyColWidths(sheet, BnSheetTheme.Inventory.COLS, BnSheetTheme.Inventory.WIDTHS);
        BnSheetTheme.applyColWidthRange(sheet, 1, BnSheetLayout.Inventory.LAST_COL, BnSheetTheme.Inventory.DEFAULT_COL_WIDTH);
        String[] headers = BnSheetHeaders.INVENTORY;
        for (int i = 0; i < headers.length; i++) {
            int col = i + 1;
            CellStyle hs = (col == 14 || col >= 20) ? styles.inventoryGreenHeader : styles.materialGrayHeader;
            BnExportCells.header(sheet, 1, col, headers[i], hs);
        }
        String[] keys = {"Plant", "MaterialNo", "MaterialRev", "MaterialDesc", "ModelName", "StorageLocation",
                "StorageDesc", "MesQcStock", "StockQty", "ReservedQty", "StockTotal", "ExternalOrder",
                "PrPoInReview", "RdOpr", "PoInExecution", "UnitPrice", "ShippedQty", "InTransitQty", "SoOpen"};
        int r = BnSheetLayout.Inventory.DATA_START_ROW;
        // 库位归属数据末行：用于把 VLOOKUP 区域限成有界（整列 $D:$F 会扫 104 万行，打开文件卡死）
        int locationEnd = BnSheetLayout.LocationOwner.DATA_START_ROW + Math.max(0, locationRowCount) - 1;
        for (Map<String, Object> row : rows) {
            writeKeyedRow(sheet, r, 1, keys, row, styles, styles.dengxianData, styles.qty,
                    "Plant", "MaterialNo", "StorageLocation");
            writeInventoryDerivedFormulas(sheet, r, locationEnd, styles.dengxianData, styles.qty);
            r++;
        }
        int invLastRow = rows.isEmpty() ? 1 : r - 1;
        BnExportAutoFilter.apply(sheet, 1, invLastRow, 1, BnSheetLayout.Inventory.LAST_COL);
        BnExportFreeze.belowHeaderRow(sheet, 1);
    }

    private void exportInventoryBlock(SXSSFWorkbook wb, BnExportStyles styles, List<Map<String, Object>> rows) {
        Sheet sheet = wb.createSheet(BnSheetNames.INVENTORY_BLOCK);
        BnSheetTheme.setRowHeight(sheet, 1, BnSheetTheme.InventoryBlock.HEADER_HEIGHT);
        BnSheetTheme.applyColWidths(sheet, BnSheetTheme.InventoryBlock.COLS, BnSheetTheme.InventoryBlock.WIDTHS);
        BnSheetTheme.applyColWidthRange(sheet, 1, BnSheetLayout.InventoryBlock.LAST_COL,
                BnSheetTheme.InventoryBlock.DEFAULT_COL_WIDTH);
        BnExportCells.headers(sheet, 1, 1, BnSheetHeaders.INVENTORY_BLOCK, styles.inventoryBlockGrayHeader);
        BnExportCells.header(sheet, 1, BnInventoryBlockFormulas.COL_LINE, "线边", styles.inventoryBlockGrayHeader);
        String[] keys = {"Plant", "StockInTime", "MaterialNo", "MaterialRev", "Barcode", "StorageLocation",
                "ShortDesc", "Qty", "VendorCode", "VendorName", "BatchNo", "IncomingDate", "StrLocation",
                "ValidityDate", "OriginalFactory", "OriginalFactoryName", "MfrPn", "MaterialMpn", "IsBlocked"};
        int r = BnSheetLayout.InventoryBlock.DATA_START_ROW;
        for (Map<String, Object> row : rows) {
            writeKeyedRow(sheet, r, 1, keys, row, styles, styles.yaheiData10, styles.yaheiData10,
                    "Plant", "StockInTime", "MaterialNo", "MaterialRev", "Barcode", "StorageLocation",
                    "VendorCode", "BatchNo", "IncomingDate", "StrLocation", "ValidityDate",
                    "OriginalFactory", "OriginalFactoryName", "MfrPn", "MaterialMpn", "IsBlocked");
            BnExportCells.formula(sheet, r, BnInventoryBlockFormulas.COL_LINE,
                    BnInventoryBlockFormulas.lineSide(r), styles.yaheiData10);
            r++;
        }
        int blockLastRow = rows.isEmpty() ? 1 : r - 1;
        BnExportAutoFilter.apply(sheet, 1, blockLastRow, 1, BnSheetLayout.InventoryBlock.LAST_COL);
        BnExportFreeze.belowHeaderRow(sheet, 1);
    }

    private void exportArrivalPlan(SXSSFWorkbook wb, BnExportStyles styles, BnStyledRawPrefetch raw) {
        Sheet sheet = wb.createSheet(BnSheetNames.ARRIVAL_PLAN);
        int headerRow = BnSheetLayout.ArrivalPlan.HEADER_ROW;
        BnSheetTheme.applyColWidths(sheet, BnSheetTheme.ArrivalPlan.COLS, BnSheetTheme.ArrivalPlan.WIDTHS);
        List<BnPeriodCol> periods = raw.arrivalPeriods;
        BnExportCells.header(sheet, headerRow, BnSheetLayout.ArrivalPlan.COL_MATERIAL, BnSheetHeaders.ARRIVAL_MATERIAL,
                styles.arrivalMaterialGrayHeader);
        for (BnPeriodCol pc : periods) {
            if (!hasWidth(sheet, pc.col)) {
                BnSheetTheme.setColWidth(sheet, pc.col, BnSheetTheme.ArrivalPlan.DEFAULT_PERIOD_WIDTH);
            }
            BnExportCells.periodHeader(sheet, headerRow, pc.col, pc.label, styles,
                    styles.arrivalGrayHeader, styles.arrivalGrayMonthHeader);
        }
        Map<String, BigDecimal> qtyMap = raw.arrivalQty;
        List<Map<String, Object>> baseRows = raw.arrivalBaseRows;
        int dataStart = BnSheetLayout.ArrivalPlan.DATA_START_ROW;
        int outRow = dataStart;
        for (Map<String, Object> base : baseRows) {
            Object mat = base.get("MaterialNo");
            if (BnArrivalPlan.isCapMarker(String.valueOf(mat))) {
                continue;
            }
            int rowNo = ((Number) base.get("RowNo")).intValue();
            int r = outRow++;
            BnSheetTheme.setRowHeight(sheet, r, BnSheetTheme.ArrivalPlan.DATA_HEIGHT);
            BnExportCells.textValue(sheet, r, BnSheetLayout.ArrivalPlan.COL_MATERIAL, mat,
                    styles, styles.yaheiData9);
            for (BnPeriodCol pc : periods) {
                Object qty = qtyMap.get(rowNo + "\t" + pc.label);
                if (qty instanceof BigDecimal || qty instanceof Number) {
                    BnExportCells.qty(sheet, r, pc.col,
                            qty instanceof BigDecimal ? (BigDecimal) qty : BigDecimal.valueOf(((Number) qty).doubleValue()),
                            styles.qty);
                } else if (qty != null && !String.valueOf(qty).trim().isEmpty()) {
                    BnExportCells.value(sheet, r, pc.col, qty, styles.dengxianData, styles.qty);
                } else {
                    BnExportCells.qty(sheet, r, pc.col, null, styles.qty);
                }
                if (qty != null) {
                    BnExportCells.autoSizePeriodColumn(sheet, pc.col, pc.label);
                }
            }
        }
        int lastDataRow = baseRows.isEmpty() ? headerRow : outRow - 1;
        fitArrivalMaterialColumn(sheet, dataStart, lastDataRow);
        int arrLastCol = periods.isEmpty()
                ? BnSheetLayout.ArrivalPlan.COL_MATERIAL
                : periods.get(periods.size() - 1).col;
        BnArrivalPlan.appendCapMarkerAndHelper(sheet, BnArrivalPlan.markerRowAfterData(lastDataRow), arrLastCol);
        BnExportAutoFilter.apply(sheet, headerRow, lastDataRow, BnSheetLayout.ArrivalPlan.COL_MATERIAL, arrLastCol);
        BnExportFreeze.belowHeaderRow(sheet, headerRow);
    }

    private static void fitArrivalMaterialColumn(Sheet sheet, int firstRow, int lastRow) {
        int col0 = BnSheetLayout.ArrivalPlan.COL_MATERIAL - 1;
        int maxChars = 8;
        for (int r = firstRow - 1; r <= lastRow - 1; r++) {
            org.apache.poi.ss.usermodel.Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            org.apache.poi.ss.usermodel.Cell cell = row.getCell(col0);
            if (cell == null) {
                continue;
            }
            String text = cell.getStringCellValue();
            if (text != null && !text.isEmpty()) {
                maxChars = Math.max(maxChars, text.length());
            }
        }
        sheet.setColumnWidth(col0, Math.min(255 * 256, Math.max(9 * 256, maxChars * 256 + 512)));
    }

    private void exportLocationOwner(SXSSFWorkbook wb, BnExportStyles styles, List<Map<String, Object>> rows) {
        Sheet sheet = wb.createSheet(BnSheetNames.LOCATION_OWNER);
        BnSheetTheme.setRowHeight(sheet, 1, BnSheetTheme.LocationOwner.HEADER_HEIGHT);
        BnSheetTheme.applyColWidths(sheet, BnSheetTheme.LocationOwner.COLS, BnSheetTheme.LocationOwner.WIDTHS);
        BnSheetTheme.applyColWidthRange(sheet, 1, BnSheetLayout.LocationOwner.LAST_COL,
                BnSheetTheme.LocationOwner.DEFAULT_COL_WIDTH);
        BnExportCells.headers(sheet, 1, 1, BnSheetHeaders.LOCATION_OWNER, styles.yaheiHeader10);
        int r = BnSheetLayout.LocationOwner.DATA_START_ROW;
        for (Map<String, Object> row : rows) {
            BnSheetTheme.setRowHeight(sheet, r, BnSheetTheme.LocationOwner.DATA_HEIGHT);
            BnExportCells.textValue(sheet, r, 1, row.get("Plant"), styles, styles.yaheiData10);
            BnExportCells.textValue(sheet, r, 2, row.get("StorageLocation"), styles, styles.yaheiData10);
            BnExportCells.textValue(sheet, r, 3, row.get("StorageDesc"), styles, styles.yaheiData10);
            BnExportCells.formula(sheet, r, BnLocationOwnerFormulas.COL_AUX,
                    BnLocationOwnerFormulas.auxKey(r), styles.yaheiData10);
            BnExportCells.textValue(sheet, r, 5, row.get("Department"), styles, styles.yaheiData10);
            BnExportCells.textValue(sheet, r, 6, row.get("CampusOwnership"), styles, styles.yaheiData10);
            r++;
        }
        int locLastRow = rows.isEmpty() ? 1 : r - 1;
        BnExportAutoFilter.apply(sheet, 1, locLastRow, 1, BnSheetLayout.LocationOwner.LAST_COL);
        BnExportFreeze.belowHeaderRow(sheet, 1);
    }

    private static boolean hasWidth(Sheet sheet, int col1) {
        return sheet.getColumnWidth(col1 - 1) > 0;
    }

    private static void writePeriodGroupRow(Sheet sheet, int row1,
                                            List<BnPeriodLayout.ClassifiedPeriod> classified,
                                            CellStyle style) {
        writePeriodGroupRow(sheet, row1, classified, style, new int[0]);
    }

    /**
     * 第 1 行分配类型：按分类结果写静态文字（RD 总需求表自身保持文案，不改公式）。
     * 下游汇总/分机种的公式才会按这段文字 + 日期动态匹配列，所以这里必须保留可读文字。
     */
    private static void writePeriodGroupRow(Sheet sheet, int row1,
                                            List<BnPeriodLayout.ClassifiedPeriod> classified,
                                            CellStyle style, int... skipCols) {
        java.util.Set<Integer> skip = new java.util.HashSet<Integer>();
        for (int c : skipCols) {
            skip.add(c);
        }
        for (BnPeriodLayout.ClassifiedPeriod pc : classified) {
            if (skip.contains(pc.col)) {
                continue;
            }
            BnPeriodLayout.PeriodBand band = pc.band;
            if (band == BnPeriodLayout.PeriodBand.DP_LATE) {
                band = BnPeriodLayout.PeriodBand.DP_EARLY;
            }
            BnExportCells.header(sheet, row1, pc.col, BnPeriodLayout.groupLabel(band), style);
        }
    }

    /**
     * 库存数据衍生列：辅助列 / 线边 / 地点 / OPO 汇总。
     *
     * <p>线边与地点的 VLOOKUP 必须用<b>有界区域</b>（{@code 库位归属!$D$2:$F$N}）。
     * 原来写的是整列 {@code $D:$F}，Excel 每次查找都要扫 104 万行；
     * 库存表 3 万行 × 2 次查找 = 6 万次整列扫描，这是打开文件卡死的直接原因。</p>
     *
     * @param locationEndRow 库位归属表的数据末行（用于界定查找区域）
     */
    private static void writeInventoryDerivedFormulas(Sheet sheet, int row, int locationEndRow,
                                                      CellStyle textStyle, CellStyle qtyStyle) {
        BnExportCells.formula(sheet, row, BnInventoryExportFormulas.COL_AUX,
                BnInventoryExportFormulas.auxKey(row), textStyle);
        BnExportCells.formula(sheet, row, BnInventoryExportFormulas.COL_LINE_SIDE,
                BnInventoryExportFormulas.lineSide(row, locationEndRow), textStyle);
        BnExportCells.formula(sheet, row, BnInventoryExportFormulas.COL_SITE,
                BnInventoryExportFormulas.site(row, locationEndRow), textStyle);
        BnExportCells.formula(sheet, row, BnInventoryExportFormulas.COL_OPO,
                BnInventoryExportFormulas.opoTotal(row), qtyStyle);
    }

    private static void writeKeyedRow(Sheet sheet, int row1, int startCol1, String[] keys,
                                      Map<String, Object> row, BnExportStyles styles,
                                      CellStyle textStyle, CellStyle qtyStyle,
                                      String... forceTextKeys) {
        java.util.Set<String> textKeys = new java.util.HashSet<String>(java.util.Arrays.asList(forceTextKeys));
        for (int i = 0; i < keys.length; i++) {
            int col = startCol1 + i;
            Object val = row.get(keys[i]);
            if (textKeys.contains(keys[i])) {
                BnExportCells.textValue(sheet, row1, col, val, styles, textStyle);
            } else {
                BnExportCells.value(sheet, row1, col, val, textStyle, qtyStyle);
            }
        }
    }

    private static void writeProdPeriodHeader(Sheet sheet, int row1, BnPeriodLayout.ClassifiedPeriod pc,
                                              BnExportStyles styles) {
        if (BnPeriodUtil.isMonthLabel(pc.label)) {
            CellStyle monthStyle;
            switch (pc.band) {
                case PRE_ALLOC:
                    monthStyle = styles.prodPeriodPreAllocHeader;
                    break;
                case DP_EARLY:
                    monthStyle = styles.prodPeriodDpYellowHeader;
                    break;
                case DP_LATE:
                    monthStyle = styles.prodPeriodDpBlueHeader;
                    break;
                default:
                    monthStyle = styles.prodPeriodPreAllocHeader;
                    break;
            }
            BnExportCells.periodHeader(sheet, row1, pc.col, pc.label, styles, monthStyle, monthStyle);
            return;
        }
        BnExportCells.periodHeader(sheet, row1, pc.col, pc.label, styles,
                styles.prodPeriodRangeHeader, styles.prodPeriodRangeHeader);
        BnExportCells.autoSizePeriodColumn(sheet, pc.col, pc.label);
    }

    private static void writeRdPeriodHeader(Sheet sheet, int row1, BnPeriodLayout.ClassifiedPeriod pc,
                                            BnExportStyles styles) {
        if (BnPeriodUtil.isMonthLabel(pc.label)) {
            CellStyle monthStyle;
            switch (pc.band) {
                case PRE_ALLOC:
                    monthStyle = styles.rdPeriodPreAllocHeader;
                    break;
                case DP_EARLY:
                case DP_LATE:
                    monthStyle = styles.rdPeriodDpHeader;
                    break;
                default:
                    monthStyle = styles.rdPeriodPreAllocHeader;
                    break;
            }
            BnExportCells.periodHeader(sheet, row1, pc.col, pc.label, styles, monthStyle, monthStyle);
            return;
        }
        BnExportCells.periodHeader(sheet, row1, pc.col, pc.label, styles,
                styles.rdPeriodRangeHeader, styles.rdPeriodRangeHeader);
        BnExportCells.autoSizePeriodColumn(sheet, pc.col, pc.label);
    }

    private static boolean isLastRowInModelGroup(List<Map<String, Object>> rows, int index) {
        if (index >= rows.size() - 1) {
            return true;
        }
        String model = String.valueOf(rows.get(index).get("ModelName"));
        String next = String.valueOf(rows.get(index + 1).get("ModelName"));
        return !model.equals(next);
    }

    /** 库内只存后缀；Excel 显示 {@code =E5&"光学投产-DP"}（机种列 E 同行拼接）。 */
    static String normalizeProjectAuxLabel(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String s = raw.trim();
        if (s.startsWith("=")) {
            s = s.substring(1).trim();
        }
        int amp = s.indexOf('&');
        if (amp >= 0) {
            int q1 = s.indexOf('"', amp);
            int q2 = q1 >= 0 ? s.indexOf('"', q1 + 1) : -1;
            if (q1 >= 0 && q2 > q1) {
                return knownSuffixOrEmpty(s.substring(q1 + 1, q2));
            }
        }
        if (s.contains("&") || s.matches("(?i)[A-Z]+\\d+.*")) {
            return "";
        }
        if (s.contains(BnDemandSummaryValues.GROUP_BN_ALLOC)) {
            return BnDemandSummaryValues.GROUP_BN_ALLOC;
        }
        if (s.contains(BnDemandSummaryValues.GROUP_OPTICAL_DP)) {
            return BnDemandSummaryValues.GROUP_OPTICAL_DP;
        }
        if (s.contains("瓶颈分配")) {
            return BnDemandSummaryValues.GROUP_BN_ALLOC;
        }
        if (s.contains("光学投产")) {
            return BnDemandSummaryValues.GROUP_OPTICAL_DP;
        }
        return knownSuffixOrEmpty(s);
    }

    static String projectAuxConcatFormula(int excelRow1, String suffix) {
        if (suffix == null || suffix.isEmpty()) {
            return "";
        }
        String esc = suffix.replace("\"", "\"\"");
        return "E" + excelRow1 + "&\"" + esc + "\"";
    }

    private static String knownSuffixOrEmpty(String s) {
        if (s == null) {
            return "";
        }
        String t = s.trim();
        if (BnDemandSummaryValues.GROUP_OPTICAL_DP.equals(t)
                || BnDemandSummaryValues.GROUP_BN_ALLOC.equals(t)) {
            return t;
        }
        return "";
    }

    /** 同一机种多行制程：第 1 行光学投产-DP，第 2 行瓶颈分配-物料。 */
    static String defaultProjectAuxSuffix(int groupIndex) {
        if (groupIndex == 0) {
            return BnDemandSummaryValues.GROUP_OPTICAL_DP;
        }
        if (groupIndex == 1) {
            return BnDemandSummaryValues.GROUP_BN_ALLOC;
        }
        return "";
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static int rowIndexInModelGroup(List<Map<String, Object>> rows, int index) {
        String model = String.valueOf(rows.get(index).get("ModelName"));
        int pos = 0;
        for (int i = index - 1; i >= 0; i--) {
            if (!model.equals(String.valueOf(rows.get(i).get("ModelName")))) {
                break;
            }
            pos++;
        }
        return pos;
    }

}
