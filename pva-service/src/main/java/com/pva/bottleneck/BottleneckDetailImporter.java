package com.pva.bottleneck;

import com.pva.excel.CellValues;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.CellValue;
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
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class BottleneckDetailImporter {

    private static final int NV = java.sql.Types.NVARCHAR;
    private static final int DEC = java.sql.Types.DECIMAL;
    private static final int INT = java.sql.Types.INTEGER;

    private final JdbcTemplate jdbcTemplate;

    public BottleneckDetailImporter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Map<String, Object> importWorkbook(byte[] bytes, String uploadUser) throws Exception {
        return importWorkbook(new ByteArrayInputStream(bytes), uploadUser);
    }

    public Map<String, Object> importWorkbook(InputStream in, String uploadUser) throws Exception {
        Map<String, Object> summary = new LinkedHashMap<String, Object>();
        Timestamp now = Timestamp.valueOf(LocalDateTime.now());
        long batchId = BnImportBatch.newBatchId();
        boolean batchImport = BnImportBatch.isEnabled(jdbcTemplate);
        try (Workbook wb = WorkbookFactory.create(in)) {
            requireProdPlanSheet(wb);
            // 不全局 evaluate 公式：大表极慢且会把日期表头读成序列值；用 DataFormatter 读缓存显示值即可。
            for (String sheetName : BnSheetNames.rawSheets()) {
                if (!BnSheetNames.isBottleneckImportSheet(sheetName)) {
                    summary.put(sheetName, 0);
                    continue;
                }
                Sheet sheet = wb.getSheet(sheetName);
                if (sheet == null) {
                    summary.put(sheetName, 0);
                    continue;
                }
                int rows = importSheet(sheet, sheetName, uploadUser, now, null, batchId, batchImport);
                summary.put(sheetName, rows);
                jdbcTemplate.update(
                        "INSERT INTO dbo.BN_UploadLog(UploadUser, SheetName, ImportedRows, UploadTime) VALUES (?,?,?,?)",
                        uploadUser, sheetName, rows, now);
            }
            BnSheetExtraStore.replaceFromWorkbook(jdbcTemplate, wb, uploadUser, batchId, batchImport);
            if (batchImport) {
                BnImportBatch.activate(jdbcTemplate, uploadUser, batchId);
                BnImportBatch.purgeStaleAsync(jdbcTemplate, uploadUser, batchId);
            }
        } catch (Exception ex) {
            if (batchImport) {
                BnImportBatch.discardFailedBatch(jdbcTemplate, uploadUser, batchId);
            }
            throw ex;
        }
        return summary;
    }

    private static void requireProdPlanSheet(Workbook wb) {
        if (wb.getSheet(BnSheetNames.PROD_PLAN) == null) {
            throw new IllegalArgumentException(
                    "缺少标准模板工作表「" + BnSheetNames.PROD_PLAN + "」，请使用系统导出的瓶颈明细 Excel 再导入");
        }
    }

    private int importSheet(Sheet sheet, String sheetName, String uploadUser, Timestamp now,
                            FormulaEvaluator evaluator, long batchId, boolean batchImport) {
        String table = BnSheetNames.tableForSheet(sheetName);
        if (!batchImport) {
            BnUploadUserCleaner.deleteByUploadUser(jdbcTemplate, table, uploadUser);
        }
        try {
            return importSheetData(sheet, sheetName, uploadUser, now, evaluator, batchId);
        } catch (RuntimeException ex) {
            throw new IllegalStateException("导入 " + sheetName + " (" + table + ") 失败: " + ex.getMessage(), ex);
        }
    }

    private int importSheetData(Sheet sheet, String sheetName, String uploadUser, Timestamp now,
                                FormulaEvaluator evaluator, long batchId) {
        if (BnSheetNames.ALT_GROUP.equals(sheetName)) {
            return importAltGroup(sheet, uploadUser, now, evaluator, batchId);
        }
        if (BnSheetNames.PROD_PLAN.equals(sheetName)) {
            return importProdPlan(sheet, uploadUser, now, evaluator, batchId);
        }
        if (BnSheetNames.BOM_LIST.equals(sheetName)) {
            return importBomList(sheet, uploadUser, now, evaluator, batchId);
        }
        if (BnSheetNames.MATERIAL_MASTER.equals(sheetName)) {
            return importMaterialMaster(sheet, uploadUser, now, evaluator, batchId);
        }
        if (BnSheetNames.INVENTORY.equals(sheetName)) {
            return importInventory(sheet, uploadUser, now, evaluator, batchId);
        }
        if (BnSheetNames.INVENTORY_BLOCK.equals(sheetName)) {
            return importInventoryBlock(sheet, uploadUser, now, evaluator, batchId);
        }
        if (BnSheetNames.ARRIVAL_PLAN.equals(sheetName)) {
            return importArrivalPlan(sheet, uploadUser, now, evaluator, batchId);
        }
        if (BnSheetNames.LOCATION_OWNER.equals(sheetName)) {
            return importLocationOwner(sheet, uploadUser, now, evaluator, batchId);
        }
        return 0;
    }

    private int importAltGroup(Sheet sheet, String user, Timestamp now, FormulaEvaluator ev, long batchId) {
        BnBulkInserter bulk = BnImportBatch.bulk(jdbcTemplate, "BN_AltGroup",
                new String[]{"BomMaterialNo", "Category", "Supplier", "AltGroup", "Remark", "UploadUser"},
                BnBulkInserter.mix(NV, NV, NV, NV, NV, NV), batchId);
        int count = 0;
        for (int r = 2; r <= sheet.getLastRowNum() + 1; r++) {
            Row row = sheet.getRow(r - 1);
            if (isEmptyRow(row, 1, 5)) {
                continue;
            }
            bulk.add(text(row, 1, ev), text(row, 2, ev), text(row, 3, ev), text(row, 4, ev), text(row, 5, ev), user);
            count++;
        }
        bulk.finish();
        return count;
    }

    private int importProdPlan(Sheet sheet, String user, Timestamp now, FormulaEvaluator ev, long batchId) {
        int headerRow = findProdPlanHeaderRow(sheet);
        Row header = sheet.getRow(headerRow - 1);
        ProdPlanCols cols = resolveProdPlanCols(header);
        List<PeriodCol> periods = readPeriodHeaders(header, cols.firstPeriodCol, 80, ev,
                skipPeriodCol(cols.remarkCol), skipPeriodCol(cols.sheetTitleCol));
        Map<Integer, BnProdPlanPeriodCaption> periodCaptions = captureProdPlanPeriodCaptions(sheet, periods, ev);
        BnBulkInserter bulk = BnImportBatch.bulk(jdbcTemplate, "BN_ProdPlan",
                new String[]{"Factory", "ModelName", "ProcessStage", "PeriodLabel", "PeriodColNo",
                        "QtyValue", "RowNo", "UploadUser", "SheetTitle", "Remark", "ProjectAux",
                        "PeriodRow1Caption", "PeriodRow2Caption", "PeriodRow3Caption"},
                BnBulkInserter.mix(NV, NV, NV, NV, INT, DEC, INT, NV, NV, NV, NV, NV, NV, NV), batchId);
        int count = 0;
        int rowNo = 0;
        String prevModel = null;
        Map<String, String> sheetTitleByModel = new LinkedHashMap<>();
        Set<String> writtenPeriodLabels = new HashSet<>();
        String padFactory = null;
        String padModel = null;
        String padProcess = null;
        String padSheetTitle = "";
        String padRemark = null;
        String padProjectAux = null;
        String auxGroupModel = null;
        int auxGroupIndex = 0;
        for (int r = headerRow + 1; r <= sheet.getLastRowNum() + 1; r++) {
            Row row = sheet.getRow(r - 1);
            if (isEmptyRow(row, cols.factoryCol, cols.processCol)) {
                continue;
            }
            rowNo++;
            String factory = text(row, cols.factoryCol, ev);
            String model = text(row, cols.modelCol, ev);
            String process = text(row, cols.processCol, ev);
            if (!model.equals(auxGroupModel)) {
                auxGroupModel = model;
                auxGroupIndex = 0;
            } else {
                auxGroupIndex++;
            }
            String projectAuxFormula = auxGroupIndex <= 1
                    ? cellProjectAux(row, BnSheetLayout.ProdPlan.COL_PROJECT_AUX, ev, auxGroupIndex)
                    : "";
            if (padFactory == null && (!factory.isEmpty() || !model.isEmpty() || !process.isEmpty())) {
                padFactory = factory;
                padModel = model;
                padProcess = process;
            }
            String remark = cols.remarkCol > 0 ? text(row, cols.remarkCol, ev) : "";
            if (!model.equals(prevModel)) {
                prevModel = model;
            }
            if (cols.sheetTitleCol > 0) {
                String st = truncateSheetTitle(text(row, cols.sheetTitleCol, ev));
                if (!st.isEmpty()) {
                    sheetTitleByModel.put(model, st);
                }
            }
            String sheetTitle = sheetTitleByModel.getOrDefault(model, "");
            boolean wrote = false;
            for (PeriodCol pc : periods) {
                BigDecimal val = decimal(row, pc.col, ev);
                if (val == null) {
                    continue;
                }
                BnProdPlanPeriodCaption cap = periodCaptions.getOrDefault(pc.col, BnProdPlanPeriodCaption.EMPTY);
                bulk.add(factory, model, process, pc.label, pc.col, val, rowNo, user,
                        emptyToNull(sheetTitle), emptyToNull(remark), emptyToNull(projectAuxFormula),
                        emptyToNull(cap.row1), emptyToNull(cap.row2), emptyToNull(cap.row3));
                writtenPeriodLabels.add(pc.label);
                wrote = true;
                count++;
            }
            if (!wrote && hasProdPlanRowMeta(sheetTitle, remark, projectAuxFormula) && !periods.isEmpty()) {
                PeriodCol pc = periods.get(0);
                BnProdPlanPeriodCaption cap = periodCaptions.getOrDefault(pc.col, BnProdPlanPeriodCaption.EMPTY);
                bulk.add(factory, model, process, pc.label, pc.col, null, rowNo, user,
                        emptyToNull(sheetTitle), emptyToNull(remark), emptyToNull(projectAuxFormula),
                        emptyToNull(cap.row1), emptyToNull(cap.row2), emptyToNull(cap.row3));
                writtenPeriodLabels.add(pc.label);
                count++;
            }
            if (rowNo == 1) {
                padSheetTitle = sheetTitle;
                padRemark = emptyToNull(remark);
                padProjectAux = emptyToNull(projectAuxFormula);
            }
        }
        if (padFactory != null) {
            for (PeriodCol pc : periods) {
                if (writtenPeriodLabels.contains(pc.label)) {
                    continue;
                }
                BnProdPlanPeriodCaption cap = periodCaptions.getOrDefault(pc.col, BnProdPlanPeriodCaption.EMPTY);
                bulk.add(padFactory, padModel, padProcess, pc.label, pc.col, null, 1, user,
                        emptyToNull(padSheetTitle), padRemark, padProjectAux,
                        emptyToNull(cap.row1), emptyToNull(cap.row2), emptyToNull(cap.row3));
                count++;
            }
        }
        bulk.finish();
        return count;
    }

    private static boolean hasProdPlanRowMeta(String sheetTitle, String remark, String projectAux) {
        return !sheetTitle.isEmpty() || !remark.isEmpty() || !projectAux.isEmpty();
    }

    private static String emptyToNull(String s) {
        return s == null || s.isEmpty() ? null : s;
    }

    private static Map<Integer, BnProdPlanPeriodCaption> captureProdPlanPeriodCaptions(Sheet sheet,
                                                                                       List<PeriodCol> periods,
                                                                                       FormulaEvaluator ev) {
        Map<Integer, BnProdPlanPeriodCaption> map = new LinkedHashMap<>();
        Row row1 = sheet.getRow(0);
        Row row2 = sheet.getRow(1);
        Row row3 = sheet.getRow(2);
        for (PeriodCol pc : periods) {
            String r1 = text(row1, pc.col, ev);
            String r2 = text(row2, pc.col, ev);
            String r3 = text(row3, pc.col, ev);
            if (r1.isEmpty() && r2.isEmpty() && r3.isEmpty()) {
                continue;
            }
            map.put(pc.col, new BnProdPlanPeriodCaption(r1, r2, r3));
        }
        return map;
    }

    private static String truncateSheetTitle(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String s = raw.trim();
        if (s.length() > 31) {
            s = s.substring(0, 31);
        }
        return s;
    }

    /** 项目辅助：库内只存分配类型后缀（光学投产-DP / 瓶颈分配-物料），导出再拼 {@code =E行&"后缀"}。 */
    private static String cellProjectAux(Row row, int col, FormulaEvaluator ev, int modelGroupIndex) {
        String fromFormula = BottleneckStyledExporter.normalizeProjectAuxLabel(cellFormula(row, col));
        if (!fromFormula.isEmpty()) {
            return fromFormula;
        }
        String fromDisplay = BottleneckStyledExporter.normalizeProjectAuxLabel(text(row, col, ev));
        if (!fromDisplay.isEmpty()) {
            return fromDisplay;
        }
        return BottleneckStyledExporter.defaultProjectAuxSuffix(modelGroupIndex);
    }

    private static String cellFormula(Row row, int col) {
        if (row == null) {
            return "";
        }
        Cell cell = row.getCell(col - 1);
        if (cell == null || cell.getCellType() != CellType.FORMULA) {
            return "";
        }
        try {
            String f = cell.getCellFormula();
            return f == null ? "" : f.trim();
        } catch (RuntimeException ex) {
            return "";
        }
    }

    private static int findHeaderColumn(Row header, String keyword) {
        if (header == null || keyword == null || keyword.isEmpty()) {
            return 0;
        }
        short last = header.getLastCellNum();
        if (last < 0) {
            return 0;
        }
        for (int c = 1; c <= last; c++) {
            String t = text(header, c, null);
            if (keyword.equals(t) || t.contains(keyword)) {
                return c;
            }
        }
        return 0;
    }

    private int importBomList(Sheet sheet, String user, Timestamp now, FormulaEvaluator ev, long batchId) {
        int headerRow = findHeaderRow(sheet, "机种", 1, 1, 8);
        BnBulkInserter bulk = BnImportBatch.bulk(jdbcTemplate, "BN_BomList",
                new String[]{"ModelName", "ProjectCode", "ProcessOrPcba", "PcbaEvbVer", "TopPn", "ParentPn",
                        "MaterialNo", "MaterialRev", "OwnerName", "PartType", "Description", "Qty", "ScrapRate",
                        "Supplier", "Remark", "AlternateGroup", "Priority", "MaterialPhase", "CocItem", "BmType",
                        "IsDo", "GroupNo", "UploadUser"},
                BnBulkInserter.mix(NV, NV, NV, NV, NV, NV, NV, NV, NV, NV, NV, DEC, NV, NV, NV, NV, NV, NV, NV, NV, NV, NV, NV), batchId);
        int count = 0;
        for (int r = headerRow + 1; r <= sheet.getLastRowNum() + 1; r++) {
            Row row = sheet.getRow(r - 1);
            if (isEmptyRow(row, 1, 7)) {
                continue;
            }
            bulk.add(text(row, 1, ev), text(row, 2, ev), text(row, 3, ev), text(row, 4, ev), text(row, 5, ev),
                    text(row, 6, ev), text(row, 7, ev), text(row, 8, ev), text(row, 9, ev), text(row, 10, ev),
                    text(row, 11, ev), decimal(row, 12, ev), scrapText(row, 13, ev), text(row, 14, ev),
                    text(row, 15, ev),
                    text(row, 16, ev), text(row, 17, ev), text(row, 18, ev), text(row, 19, ev), text(row, 20, ev),
                    text(row, 21, ev), text(row, 22, ev), user);
            count++;
        }
        bulk.finish();
        return count;
    }

    private int importMaterialMaster(Sheet sheet, String user, Timestamp now, FormulaEvaluator ev, long batchId) {
        BnBulkInserter bulk = BnImportBatch.bulk(jdbcTemplate, "BN_MaterialMaster",
                new String[]{"CreateDate", "MaterialNo", "MaterialRev", "MaterialDesc", "PurchaseGroupDesc",
                        "MrpControllerName", "Manufacturer", "BaseUnit", "EvalScope", "MinOrderQty", "MinPackQty",
                        "DeliveryDays", "ReceiptProcessDays", "MaterialGroup", "CategoryL1", "CategoryL2", "CategoryL3",
                        "MaterialAttrDesc", "AssemblyScrapRate", "InHouseMake", "PlantStatus", "PriceControl",
                        "LeadTimeDays", "UploadUser"},
                BnBulkInserter.mix(NV, NV, NV, NV, NV, NV, NV, NV, NV, DEC, DEC, INT, INT, NV, NV, NV, NV, NV, DEC, NV, NV, NV, INT, NV), batchId);
        int count = 0;
        for (int r = 2; r <= sheet.getLastRowNum() + 1; r++) {
            Row row = sheet.getRow(r - 1);
            if (isEmptyRow(row, 3, 3)) {
                continue;
            }
            bulk.add(text(row, 2, ev), text(row, 3, ev), text(row, 4, ev), text(row, 5, ev), text(row, 6, ev),
                    text(row, 7, ev), text(row, 8, ev), text(row, 9, ev), text(row, 10, ev), decimal(row, 11, ev),
                    decimal(row, 12, ev), intVal(row, 13, ev), intVal(row, 14, ev), text(row, 15, ev),
                    text(row, 16, ev), text(row, 17, ev), text(row, 18, ev), text(row, 19, ev), decimal(row, 20, ev),
                    text(row, 21, ev), text(row, 22, ev), text(row, 23, ev), intVal(row, 24, ev), user);
            count++;
        }
        bulk.finish();
        return count;
    }

    private int importRdDemand(Sheet sheet, String user, Timestamp now, FormulaEvaluator ev, long batchId) {
        int headerRow = findHeaderRow(sheet, "BOM料号", 8, 1, 5);
        Row header = sheet.getRow(headerRow - 1);
        List<PeriodCol> periods = readPeriodHeaders(header, BnSheetLayout.RdDemand.FIRST_PERIOD_COL, 120, ev);
        BnBulkInserter bulk = BnImportBatch.bulk(jdbcTemplate, "BN_RdDemand",
                new String[]{"ModelName", "ProjectCode", "ProcessOrPcba", "PcbaEvbVer", "TopPn", "ParentPn",
                        "BomMaterialNo", "VersionRev", "OwnerName", "PartType", "Description", "QtyBom", "ScrapRate",
                        "Supplier", "Remark", "AltGroup", "Priority", "MaterialPhase", "AltGroupLarge",
                        "PeriodLabel", "PeriodColNo", "QtyValue", "RowNo", "UploadUser"},
                BnBulkInserter.mix(NV, NV, NV, NV, NV, NV, NV, NV, NV, NV, NV, DEC, NV, NV, NV, NV, NV, NV, NV, NV,
                        INT, DEC, INT, NV), batchId);
        int count = 0;
        int rowNo = 0;
        for (int r = headerRow + 1; r <= sheet.getLastRowNum() + 1; r++) {
            Row row = sheet.getRow(r - 1);
            if (isEmptyRow(row, 8, 8)) {
                continue;
            }
            rowNo++;
            Object[] fixed = new Object[]{
                    text(row, 2, ev), text(row, 3, ev), text(row, 4, ev), text(row, 5, ev), text(row, 6, ev),
                    text(row, 7, ev), text(row, 8, ev), text(row, 9, ev), text(row, 10, ev), text(row, 11, ev),
                    text(row, 12, ev), decimal(row, 13, ev), scrapText(row, 14, ev), text(row, 15, ev),
                    text(row, 16, ev),
                    text(row, 17, ev), text(row, 18, ev), text(row, 19, ev), text(row, 20, ev)
            };
            for (PeriodCol pc : periods) {
                BigDecimal val = decimal(row, pc.col, ev);
                if (val == null) {
                    continue;
                }
                bulk.add(fixed[0], fixed[1], fixed[2], fixed[3], fixed[4], fixed[5], fixed[6], fixed[7], fixed[8],
                        fixed[9], fixed[10], fixed[11], fixed[12], fixed[13], fixed[14], fixed[15], fixed[16],
                        fixed[17], fixed[18], pc.label, pc.col, val, rowNo, user);
                count++;
            }
        }
        bulk.finish();
        return count;
    }

    private int importInventory(Sheet sheet, String user, Timestamp now, FormulaEvaluator ev, long batchId) {
        int headerRow = findInventoryHeaderRow(sheet);
        Row header = sheet.getRow(headerRow - 1);
        InventoryCols cols = resolveInventoryCols(header);
        BnBulkInserter bulk = BnImportBatch.bulk(jdbcTemplate, "BN_Inventory",
                new String[]{"Plant", "MaterialNo", "MaterialRev", "MaterialDesc", "ModelName", "StorageLocation",
                        "StorageDesc", "MesQcStock", "StockQty", "ReservedQty", "StockTotal", "ExternalOrder",
                        "PrPoInReview", "RdOpr", "PoInExecution", "UnitPrice", "ShippedQty", "InTransitQty", "SoOpen",
                        "LineSide", "Site", "OpoTotal", "AuxKey", "UploadUser"},
                BnBulkInserter.mix(NV, NV, NV, NV, NV, NV, NV, DEC, DEC, DEC, DEC, DEC, DEC, DEC, DEC, DEC, DEC, DEC, DEC, NV, NV, DEC, NV, NV), batchId);
        int count = 0;
        for (int r = headerRow + 1; r <= sheet.getLastRowNum() + 1; r++) {
            Row row = sheet.getRow(r - 1);
            if (isEmptyRow(row, cols.materialCol, cols.materialCol)) {
                continue;
            }
            bulk.add(text(row, cols.plantCol, ev), text(row, cols.materialCol, ev), text(row, cols.materialRevCol, ev),
                    text(row, cols.materialDescCol, ev), text(row, cols.modelCol, ev),
                    text(row, cols.storageLocationCol, ev), text(row, cols.storageDescCol, ev),
                    decimal(row, cols.mesQcStockCol, ev), decimal(row, cols.stockQtyCol, ev),
                    decimal(row, cols.reservedQtyCol, ev), decimal(row, cols.stockTotalCol, ev),
                    decimal(row, cols.externalOrderCol, ev), decimal(row, cols.prPoCol, ev),
                    decimal(row, cols.rdOprCol, ev), decimal(row, cols.poExecCol, ev),
                    decimal(row, cols.unitPriceCol, ev), decimal(row, cols.shippedCol, ev),
                    decimal(row, cols.inTransitCol, ev), decimal(row, cols.soOpenCol, ev),
                    text(row, cols.lineSideCol, ev), text(row, cols.siteCol, ev),
                    decimal(row, cols.opoTotalCol, ev), text(row, cols.auxKeyCol, ev), user);
            count++;
        }
        bulk.finish();
        return count;
    }

    private static int findInventoryHeaderRow(Sheet sheet) {
        for (int r = 1; r <= 15; r++) {
            Row row = sheet.getRow(r - 1);
            if (row == null) {
                continue;
            }
            if (findHeaderColumn(row, "物料号") > 0) {
                return r;
            }
        }
        return BnSheetLayout.Inventory.DATA_START_ROW - 1;
    }

    private static InventoryCols resolveInventoryCols(Row header) {
        InventoryCols c = new InventoryCols();
        c.plantCol = colOrDefault(header, "工厂", 1);
        c.materialCol = colOrDefault(header, "物料号", 2);
        c.materialRevCol = colOrDefault(header, "版次", 3);
        c.materialDescCol = colOrDefault(header, "物料描述", 4);
        c.modelCol = colOrDefault(header, "机种", 5);
        c.storageLocationCol = colOrDefault(header, "库位", 6);
        c.storageDescCol = colOrDefault(header, "库位描述", 7);
        c.mesQcStockCol = colOrDefault(header, "MES质检库存", 8);
        c.stockQtyCol = colOrDefault(header, "库存数量", 9);
        c.reservedQtyCol = colOrDefault(header, "预留数量", 10);
        c.stockTotalCol = colOrDefault(header, "库存汇总", 11);
        c.externalOrderCol = colOrDefault(header, "在外订单", 12);
        c.prPoCol = colOrDefault(header, "审核中的PRPO", 13);
        c.rdOprCol = colOrDefault(header, "RD OPR", 14);
        c.poExecCol = colOrDefault(header, "执行中的PO", 15);
        c.unitPriceCol = colOrDefault(header, "单价", 16);
        c.shippedCol = colOrDefault(header, "已发货数量", 17);
        c.inTransitCol = colOrDefault(header, "在途数量", 18);
        c.soOpenCol = colOrDefault(header, "SO未清", 19);
        c.lineSideCol = colOrDefault(header, "线边", 20);
        c.siteCol = colOrDefault(header, "地点", 21);
        int opo = findHeaderColumn(header, "OPO汇总");
        if (opo <= 0) {
            opo = findHeaderColumn(header, "OPO");
        }
        c.opoTotalCol = opo > 0 ? opo : 22;
        c.auxKeyCol = colOrDefault(header, "辅助列", 23);
        return c;
    }

    private static int colOrDefault(Row header, String keyword, int defaultCol) {
        int col = findHeaderColumn(header, keyword);
        return col > 0 ? col : defaultCol;
    }

    private static final class InventoryCols {
        int plantCol;
        int materialCol;
        int materialRevCol;
        int materialDescCol;
        int modelCol;
        int storageLocationCol;
        int storageDescCol;
        int mesQcStockCol;
        int stockQtyCol;
        int reservedQtyCol;
        int stockTotalCol;
        int externalOrderCol;
        int prPoCol;
        int rdOprCol;
        int poExecCol;
        int unitPriceCol;
        int shippedCol;
        int inTransitCol;
        int soOpenCol;
        int lineSideCol;
        int siteCol;
        int opoTotalCol;
        int auxKeyCol;
    }

    private int importInventoryBlock(Sheet sheet, String user, Timestamp now, FormulaEvaluator ev, long batchId) {
        BnBulkInserter bulk = BnImportBatch.bulk(jdbcTemplate, "BN_InventoryBlock",
                new String[]{"Plant", "StockInTime", "MaterialNo", "MaterialRev", "Barcode", "StorageLocation",
                        "ShortDesc", "Qty", "VendorCode", "VendorName", "BatchNo", "IncomingDate", "StrLocation",
                        "ValidityDate", "OriginalFactory", "OriginalFactoryName", "MfrPn", "MaterialMpn", "IsBlocked",
                        "UploadUser"},
                BnBulkInserter.mix(NV, NV, NV, NV, NV, NV, NV, DEC, NV, NV, NV, NV, NV, NV, NV, NV, NV, NV, NV, NV), batchId);
        int count = 0;
        for (int r = 2; r <= sheet.getLastRowNum() + 1; r++) {
            Row row = sheet.getRow(r - 1);
            if (isEmptyRow(row, 3, 3)) {
                continue;
            }
            bulk.add(text(row, 1, ev), text(row, 2, ev), text(row, 3, ev), text(row, 4, ev), text(row, 5, ev),
                    text(row, 6, ev), text(row, 7, ev), decimal(row, 8, ev), text(row, 9, ev), text(row, 10, ev),
                    text(row, 11, ev), text(row, 12, ev), text(row, 13, ev), text(row, 14, ev),
                    text(row, 15, ev), text(row, 16, ev), text(row, 17, ev), text(row, 18, ev), text(row, 19, ev),
                    user);
            count++;
        }
        bulk.finish();
        return count;
    }

    private int importArrivalPlan(Sheet sheet, String user, Timestamp now, FormulaEvaluator ev, long batchId) {
        Row header = sheet.getRow(0);
        List<PeriodCol> periods = readPeriodHeaders(header, 2, 80, ev);
        BnBulkInserter bulk = BnImportBatch.bulk(jdbcTemplate, "BN_ArrivalPlan",
                new String[]{"MaterialNo", "PeriodLabel", "PeriodColNo", "QtyValue", "RowNo", "UploadUser"},
                BnBulkInserter.mix(NV, NV, INT, DEC, INT, NV), batchId);
        int count = 0;
        int rowNo = 0;
        for (int r = 2; r <= sheet.getLastRowNum() + 1; r++) {
            Row row = sheet.getRow(r - 1);
            if (isEmptyRow(row, 1, 1)) {
                continue;
            }
            rowNo++;
            String material = text(row, 1, ev);
            for (PeriodCol pc : periods) {
                BigDecimal val = decimal(row, pc.col, ev);
                if (val == null) {
                    continue;
                }
                bulk.add(material, pc.label, pc.col, val, rowNo, user);
                count++;
            }
        }
        bulk.finish();
        return count;
    }

    private int importLocationOwner(Sheet sheet, String user, Timestamp now, FormulaEvaluator ev, long batchId) {
        BnBulkInserter bulk = BnImportBatch.bulk(jdbcTemplate, "BN_LocationOwner",
                new String[]{"Plant", "StorageLocation", "StorageDesc", "AuxKey", "Department",
                        "CampusOwnership", "UploadUser"},
                BnBulkInserter.mix(NV, NV, NV, NV, NV, NV, NV), batchId);
        int count = 0;
        for (int r = 2; r <= sheet.getLastRowNum() + 1; r++) {
            Row row = sheet.getRow(r - 1);
            if (isEmptyRow(row, 1, 2)) {
                continue;
            }
            bulk.add(text(row, 1, ev), text(row, 2, ev), text(row, 3, ev), text(row, 4, ev),
                    text(row, 5, ev), text(row, 6, ev), user);
            count++;
        }
        bulk.finish();
        return count;
    }

    private List<PeriodCol> readPeriodHeaders(Row header, int fromCol, int toCol, FormulaEvaluator ev) {
        return readPeriodHeaders(header, fromCol, toCol, ev, 0, 0);
    }

    private List<PeriodCol> readPeriodHeaders(Row header, int fromCol, int toCol, FormulaEvaluator ev,
                                              int skipCol) {
        return readPeriodHeaders(header, fromCol, toCol, ev, skipCol, 0);
    }

    private List<PeriodCol> readPeriodHeaders(Row header, int fromCol, int toCol, FormulaEvaluator ev,
                                              int skipCol, int skipCol2) {
        List<PeriodCol> list = new ArrayList<PeriodCol>();
        if (header == null) {
            return list;
        }
        int colNo = 0;
        for (int c = fromCol; c <= toCol; c++) {
            if (skipCol > 0 && c == skipCol) {
                continue;
            }
            if (skipCol2 > 0 && c == skipCol2) {
                continue;
            }
            Cell cell = header.getCell(c - 1);
            String label = BnPeriodUtil.importPeriodHeaderLabel(cell);
            if (label.isEmpty()) {
                label = BnPeriodUtil.importRangeLabel(text(header, c, ev));
            }
            if (!label.isEmpty()) {
                colNo++;
                list.add(new PeriodCol(c, colNo, label));
            }
        }
        return list;
    }

    private static int findProdPlanHeaderRow(Sheet sheet) {
        for (int r = 1; r <= 10; r++) {
            Row row = sheet.getRow(r - 1);
            if (row != null && findHeaderColumn(row, "制程端") > 0) {
                return r;
            }
        }
        return BnSheetLayout.ProdPlan.HEADER_ROW;
    }

    private static ProdPlanCols resolveProdPlanCols(Row header) {
        int processCol = findHeaderColumn(header, "制程端");
        if (processCol == BnSheetLayout.ProdPlan.COL_PROCESS) {
            return new ProdPlanCols(
                    BnSheetLayout.ProdPlan.COL_FACTORY,
                    BnSheetLayout.ProdPlan.COL_MODEL,
                    BnSheetLayout.ProdPlan.COL_PROCESS,
                    BnSheetLayout.ProdPlan.COL_REMARK,
                    BnSheetLayout.ProdPlan.COL_SHEET_TITLE,
                    BnSheetLayout.ProdPlan.FIRST_PERIOD_COL);
        }
        int remark = findHeaderColumn(header, "备注");
        int sheetTitle = findHeaderColumn(header, "Sheet名称");
        if (sheetTitle == 0) {
            sheetTitle = findHeaderColumn(header, "SHEET");
        }
        return new ProdPlanCols(2, 3, 4, remark, sheetTitle, 5);
    }

    private static int skipPeriodCol(int col) {
        return col > 0 ? col : 0;
    }

    private static final class ProdPlanCols {
        final int factoryCol;
        final int modelCol;
        final int processCol;
        final int remarkCol;
        final int sheetTitleCol;
        final int firstPeriodCol;

        ProdPlanCols(int factoryCol, int modelCol, int processCol, int remarkCol, int sheetTitleCol,
                     int firstPeriodCol) {
            this.factoryCol = factoryCol;
            this.modelCol = modelCol;
            this.processCol = processCol;
            this.remarkCol = remarkCol;
            this.sheetTitleCol = sheetTitleCol;
            this.firstPeriodCol = firstPeriodCol;
        }
    }

    private int findHeaderRow(Sheet sheet, String keyword, int col, int fromRow, int toRow) {
        for (int r = fromRow; r <= toRow; r++) {
            Row row = sheet.getRow(r - 1);
            if (row == null) {
                continue;
            }
            String text = CellValues.rawCellText(row.getCell(col - 1));
            if (text != null && text.contains(keyword)) {
                return r;
            }
        }
        return fromRow;
    }

    private static boolean isEmptyRow(Row row, int fromCol, int toCol) {
        if (row == null) {
            return true;
        }
        for (int c = fromCol; c <= toCol; c++) {
            if (!text(row, c, null).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static String text(Row row, int col, FormulaEvaluator ev) {
        if (row == null) {
            return "";
        }
        Cell cell = row.getCell(col - 1);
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
                    if (cv.getCellType() == CellType.BOOLEAN) {
                        return String.valueOf(cv.getBooleanValue());
                    }
                }
            } catch (RuntimeException ignored) {
                // fall through
            }
        }
        return CellValues.rawCellText(cell).trim();
    }

    /** 报废率：保留 Excel 显示值（0.05 / 5% 等），不按数量格式四舍五入成 0.00。 */
    private static String scrapText(Row row, int col, FormulaEvaluator ev) {
        if (row == null) {
            return "";
        }
        Cell cell = row.getCell(col - 1);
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
        String display = CellValues.displayCellText(cell);
        if (!display.isEmpty()) {
            return display;
        }
        return CellValues.rawCellText(cell).trim();
    }

    private static BigDecimal decimal(Row row, int col, FormulaEvaluator ev) {
        String t = text(row, col, ev);
        if (t.isEmpty() || "-".equals(t)) {
            return null;
        }
        try {
            return new BigDecimal(t.replace(",", ""));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static Integer intVal(Row row, int col, FormulaEvaluator ev) {
        BigDecimal d = decimal(row, col, ev);
        return d == null ? null : d.intValue();
    }

    private static final class PeriodCol {
        final int col;
        final int colNo;
        final String label;

        PeriodCol(int col, int colNo, String label) {
            this.col = col;
            this.colNo = colNo;
            this.label = label;
        }
    }
}
