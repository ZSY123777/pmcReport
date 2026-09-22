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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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
            // 不全局 evaluate 公式：大表极慢且会把日期表头读成序列值；用 DataFormatter 读缓存显示值即可。
            for (String sheetName : BnSheetNames.rawSheets()) {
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
        if (BnSheetNames.RD_DEMAND.equals(sheetName)) {
            return importRdDemand(sheet, uploadUser, now, evaluator, batchId);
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
        int headerRow = findHeaderRow(sheet, "制程端", 4, 1, 10);
        Row header = sheet.getRow(headerRow - 1);
        List<PeriodCol> periods = readPeriodHeaders(header, 5, 80, ev);
        BnBulkInserter bulk = BnImportBatch.bulk(jdbcTemplate, "BN_ProdPlan",
                new String[]{"Factory", "ModelName", "ProcessStage", "PeriodLabel", "PeriodColNo",
                        "QtyValue", "RowNo", "UploadUser"},
                BnBulkInserter.mix(NV, NV, NV, NV, INT, DEC, INT, NV), batchId);
        int count = 0;
        int rowNo = 0;
        for (int r = headerRow + 1; r <= sheet.getLastRowNum() + 1; r++) {
            Row row = sheet.getRow(r - 1);
            if (isEmptyRow(row, 2, 4)) {
                continue;
            }
            rowNo++;
            String factory = text(row, 2, ev);
            String model = text(row, 3, ev);
            String process = text(row, 4, ev);
            for (PeriodCol pc : periods) {
                BigDecimal val = decimal(row, pc.col, ev);
                if (val == null) {
                    continue;
                }
                bulk.add(factory, model, process, pc.label, pc.col, val, rowNo, user);
                count++;
            }
        }
        bulk.finish();
        return count;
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
        BnBulkInserter bulk = BnImportBatch.bulk(jdbcTemplate, "BN_Inventory",
                new String[]{"Plant", "MaterialNo", "MaterialRev", "MaterialDesc", "ModelName", "StorageLocation",
                        "StorageDesc", "MesQcStock", "StockQty", "ReservedQty", "StockTotal", "ExternalOrder",
                        "PrPoInReview", "RdOpr", "PoInExecution", "UnitPrice", "ShippedQty", "InTransitQty", "SoOpen",
                        "LineSide", "Site", "OpoTotal", "AuxKey", "UploadUser"},
                BnBulkInserter.mix(NV, NV, NV, NV, NV, NV, NV, DEC, DEC, DEC, DEC, DEC, DEC, DEC, DEC, DEC, DEC, DEC, DEC, NV, NV, DEC, NV, NV), batchId);
        int count = 0;
        for (int r = 2; r <= sheet.getLastRowNum() + 1; r++) {
            Row row = sheet.getRow(r - 1);
            if (isEmptyRow(row, 2, 2)) {
                continue;
            }
            bulk.add(text(row, 1, ev), text(row, 2, ev), text(row, 3, ev), text(row, 4, ev), text(row, 5, ev),
                    text(row, 6, ev), text(row, 7, ev), decimal(row, 8, ev), decimal(row, 9, ev), decimal(row, 10, ev),
                    decimal(row, 11, ev), decimal(row, 12, ev), decimal(row, 13, ev), decimal(row, 14, ev),
                    decimal(row, 15, ev), decimal(row, 16, ev), decimal(row, 17, ev), decimal(row, 18, ev),
                    decimal(row, 19, ev), text(row, 20, ev), text(row, 21, ev), decimal(row, 22, ev),
                    text(row, 23, ev), user);
            count++;
        }
        bulk.finish();
        return count;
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
        List<PeriodCol> list = new ArrayList<PeriodCol>();
        if (header == null) {
            return list;
        }
        int colNo = 0;
        for (int c = fromCol; c <= toCol; c++) {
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
