package com.pva.bottleneck;

import com.pva.excel.CellValues;
import com.pva.excel.PvaExcelBytes;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.file.Path;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 在内置标准模板（{@link BnSheetLayout} + classpath 模板）上回填数据，保留标题/表头样式与数字格式。
 */
public class BottleneckTemplateExporter {

    private final JdbcTemplate jdbcTemplate;

    public BottleneckTemplateExporter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public byte[] export(Path templatePath, String uploadUser) throws Exception {
        if (!java.nio.file.Files.isRegularFile(templatePath)) {
            throw new IllegalStateException("导出模板不存在: " + templatePath);
        }
        try (InputStream in = PvaExcelBytes.openExcelStream(templatePath);
             Workbook wb = WorkbookFactory.create(in);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            patchAltGroup(wb, uploadUser);
            patchProdPlan(wb, uploadUser);
            patchBomList(wb, uploadUser);
            patchMaterialMaster(wb, uploadUser);
            patchRdDemand(wb, uploadUser);
            patchInventory(wb, uploadUser);
            patchInventoryBlock(wb, uploadUser);
            patchArrivalPlan(wb, uploadUser);
            patchLocationOwner(wb, uploadUser);
            wb.write(out);
            return out.toByteArray();
        }
    }

    private void patchAltGroup(Workbook wb, String user) {
        Sheet sheet = wb.getSheet(BnSheetNames.ALT_GROUP);
        if (sheet == null) {
            return;
        }
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbcTemplate,
                "SELECT BomMaterialNo,Category,Supplier,AltGroup,Remark FROM dbo.BN_AltGroup "
                        + "WHERE UploadUser=? ORDER BY Id", user);
        int dataStart = BnSheetLayout.AltGroup.DATA_START_ROW;
        for (int i = 0; i < rows.size(); i++) {
            int r = dataStart + i;
            Map<String, Object> row = rows.get(i);
            BnCellWriter.set(sheet, r, 1, row.get("BomMaterialNo"));
            BnCellWriter.set(sheet, r, 2, row.get("Category"));
            BnCellWriter.set(sheet, r, 3, row.get("Supplier"));
            BnCellWriter.set(sheet, r, 4, row.get("AltGroup"));
            BnCellWriter.set(sheet, r, 5, row.get("Remark"));
        }
        clearDataTail(sheet, dataStart + rows.size(), 1, BnSheetLayout.AltGroup.LAST_COL);
    }

    private void patchProdPlan(Workbook wb, String user) {
        Sheet sheet = wb.getSheet(BnSheetNames.PROD_PLAN);
        if (sheet == null) {
            return;
        }
        int headerRow = BnSheetLayout.ProdPlan.HEADER_ROW;
        int firstPeriodCol = BnSheetLayout.ProdPlan.FIRST_PERIOD_COL;
        List<PeriodCol> periods = loadPeriodCols(sheet, headerRow, firstPeriodCol,
                BnSheetLayout.ProdPlan.MAX_PERIOD_COL, "BN_ProdPlan", user);
        List<Map<String, Object>> baseRows = BnUserDataScope.queryForList(jdbcTemplate,
                "SELECT DISTINCT RowNo, Factory, ModelName, ProcessStage FROM dbo.BN_ProdPlan "
                        + "WHERE UploadUser=? ORDER BY RowNo", user);
        Map<String, BigDecimal> qtyMap = loadQtyMap(
                "SELECT RowNo, PeriodLabel, QtyValue FROM dbo.BN_ProdPlan WHERE UploadUser=?", user);
        int dataStart = BnSheetLayout.ProdPlan.DATA_START_ROW;
        int maxRowNo = 0;
        for (Map<String, Object> base : baseRows) {
            int rowNo = ((Number) base.get("RowNo")).intValue();
            maxRowNo = Math.max(maxRowNo, rowNo);
            int r = dataStart + rowNo - 1;
            BnCellWriter.set(sheet, r, BnSheetLayout.ProdPlan.COL_FACTORY, base.get("Factory"));
            BnCellWriter.set(sheet, r, BnSheetLayout.ProdPlan.COL_MODEL, base.get("ModelName"));
            BnCellWriter.set(sheet, r, BnSheetLayout.ProdPlan.COL_PROCESS, base.get("ProcessStage"));
            for (PeriodCol pc : periods) {
                BnCellWriter.set(sheet, r, pc.col, qtyMap.get(rowNo + "\t" + pc.label));
            }
        }
        int lastPeriodCol = periods.isEmpty() ? firstPeriodCol : periods.get(periods.size() - 1).col;
        clearDataTail(sheet, dataStart + maxRowNo + 1, BnSheetLayout.ProdPlan.COL_FACTORY, lastPeriodCol);
    }

    private void patchBomList(Workbook wb, String user) {
        Sheet sheet = wb.getSheet(BnSheetNames.BOM_LIST);
        if (sheet == null) {
            return;
        }
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbcTemplate,
                "SELECT ModelName,ProjectCode,ProcessOrPcba,PcbaEvbVer,TopPn,ParentPn,MaterialNo,MaterialRev,"
                        + "OwnerName,PartType,Description,Qty,ScrapRate,Supplier,Remark,AlternateGroup,Priority,"
                        + "MaterialPhase,CocItem,BmType,IsDo FROM dbo.BN_BomList WHERE UploadUser=? ORDER BY Id",
                user);
        int dataStart = BnSheetLayout.BomList.DATA_START_ROW;
        String[] keys = {"ModelName", "ProjectCode", "ProcessOrPcba", "PcbaEvbVer", "TopPn", "ParentPn", "MaterialNo",
                "MaterialRev", "OwnerName", "PartType", "Description", "Qty", "ScrapRate", "Supplier", "Remark",
                "AlternateGroup", "Priority", "MaterialPhase", "CocItem", "BmType", "IsDo"};
        writeFixedCols(sheet, dataStart, rows, keys);
        clearDataTail(sheet, dataStart + rows.size(), 1, BnSheetLayout.BomList.LAST_COL);
    }

    private void patchMaterialMaster(Workbook wb, String user) {
        Sheet sheet = wb.getSheet(BnSheetNames.MATERIAL_MASTER);
        if (sheet == null) {
            return;
        }
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbcTemplate,
                "SELECT CreateDate,MaterialNo,MaterialRev,MaterialDesc,PurchaseGroupDesc,MrpControllerName,"
                        + "Manufacturer,BaseUnit,EvalScope,MinOrderQty,MinPackQty,DeliveryDays,ReceiptProcessDays,"
                        + "MaterialGroup,CategoryL1,CategoryL2,CategoryL3,MaterialAttrDesc,AssemblyScrapRate,"
                        + "InHouseMake,PlantStatus,PriceControl,LeadTimeDays FROM dbo.BN_MaterialMaster "
                        + "WHERE UploadUser=? ORDER BY Id", user);
        int dataStart = BnSheetLayout.MaterialMaster.DATA_START_ROW;
        String[] keys = {"CreateDate", "MaterialNo", "MaterialRev", "MaterialDesc", "PurchaseGroupDesc",
                "MrpControllerName", "Manufacturer", "BaseUnit", "EvalScope", "MinOrderQty", "MinPackQty",
                "DeliveryDays", "ReceiptProcessDays", "MaterialGroup", "CategoryL1", "CategoryL2", "CategoryL3",
                "MaterialAttrDesc", "AssemblyScrapRate", "InHouseMake", "PlantStatus", "PriceControl", "LeadTimeDays"};
        for (int i = 0; i < rows.size(); i++) {
            int r = dataStart + i;
            Map<String, Object> row = rows.get(i);
            for (int c = 0; c < keys.length; c++) {
                BnCellWriter.set(sheet, r, c + 2, row.get(keys[c]));
            }
        }
        clearDataTail(sheet, dataStart + rows.size(), BnSheetLayout.MaterialMaster.FIRST_COL,
                BnSheetLayout.MaterialMaster.LAST_COL);
    }

    private void patchRdDemand(Workbook wb, String user) {
        Sheet sheet = wb.getSheet(BnSheetNames.RD_DEMAND);
        if (sheet == null) {
            return;
        }
        int headerRow = BnSheetLayout.RdDemand.HEADER_ROW;
        int firstPeriodCol = BnSheetLayout.RdDemand.FIRST_PERIOD_COL;
        List<PeriodCol> periods = loadPeriodCols(sheet, headerRow, firstPeriodCol,
                BnSheetLayout.RdDemand.MAX_PERIOD_COL, "BN_RdDemand", user);
        List<Map<String, Object>> baseRows = BnUserDataScope.queryForList(jdbcTemplate,
                "SELECT DISTINCT RowNo, ModelName, ProjectCode, ProcessOrPcba, PcbaEvbVer, TopPn, ParentPn, "
                        + "BomMaterialNo, VersionRev, OwnerName, PartType, Description, QtyBom, ScrapRate, Supplier, "
                        + "Remark, AltGroup, Priority, MaterialPhase, AltGroupLarge "
                        + "FROM dbo.BN_RdDemand WHERE UploadUser=? ORDER BY RowNo", user);
        Map<String, BigDecimal> qtyMap = loadQtyMap(
                "SELECT RowNo, PeriodLabel, QtyValue FROM dbo.BN_RdDemand WHERE UploadUser=?", user);
        String[] keys = {"ModelName", "ProjectCode", "ProcessOrPcba", "PcbaEvbVer", "TopPn", "ParentPn",
                "BomMaterialNo", "VersionRev", "OwnerName", "PartType", "Description", "QtyBom", "ScrapRate",
                "Supplier", "Remark", "AltGroup", "Priority", "MaterialPhase", "AltGroupLarge"};
        int dataStart = BnSheetLayout.RdDemand.DATA_START_ROW;
        int maxRowNo = 0;
        for (Map<String, Object> base : baseRows) {
            int rowNo = ((Number) base.get("RowNo")).intValue();
            maxRowNo = Math.max(maxRowNo, rowNo);
            int r = dataStart + rowNo - 1;
            for (int c = 0; c < keys.length; c++) {
                BnCellWriter.set(sheet, r, c + BnSheetLayout.RdDemand.FIRST_FIXED_COL, base.get(keys[c]));
            }
            for (PeriodCol pc : periods) {
                BnCellWriter.set(sheet, r, pc.col, qtyMap.get(rowNo + "\t" + pc.label));
            }
        }
        int lastPeriodCol = periods.isEmpty() ? firstPeriodCol : periods.get(periods.size() - 1).col;
        clearDataTail(sheet, dataStart + maxRowNo + 1, BnSheetLayout.RdDemand.FIRST_FIXED_COL, lastPeriodCol);
    }

    private void patchInventory(Workbook wb, String user) {
        Sheet sheet = wb.getSheet(BnSheetNames.INVENTORY);
        if (sheet == null) {
            return;
        }
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbcTemplate,
                "SELECT Plant,MaterialNo,MaterialRev,MaterialDesc,ModelName,StorageLocation,StorageDesc,"
                        + "MesQcStock,StockQty,ReservedQty,StockTotal,ExternalOrder,PrPoInReview,RdOpr,"
                        + "PoInExecution,UnitPrice,ShippedQty,InTransitQty,SoOpen,LineSide,Site,OpoTotal,AuxKey "
                        + "FROM dbo.BN_Inventory WHERE UploadUser=? ORDER BY Id", user);
        int dataStart = BnSheetLayout.Inventory.DATA_START_ROW;
        String[] keys = {"Plant", "MaterialNo", "MaterialRev", "MaterialDesc", "ModelName", "StorageLocation",
                "StorageDesc", "MesQcStock", "StockQty", "ReservedQty", "StockTotal", "ExternalOrder",
                "PrPoInReview", "RdOpr", "PoInExecution", "UnitPrice", "ShippedQty", "InTransitQty", "SoOpen",
                "LineSide", "Site", "OpoTotal", "AuxKey"};
        writeFixedCols(sheet, dataStart, rows, keys);
        clearDataTail(sheet, dataStart + rows.size(), 1, BnSheetLayout.Inventory.LAST_COL);
    }

    private void patchInventoryBlock(Workbook wb, String user) {
        Sheet sheet = wb.getSheet(BnSheetNames.INVENTORY_BLOCK);
        if (sheet == null) {
            return;
        }
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbcTemplate,
                "SELECT Plant,StockInTime,MaterialNo,MaterialRev,Barcode,StorageLocation,ShortDesc,Qty,"
                        + "VendorCode,VendorName,BatchNo,IncomingDate,StrLocation,ValidityDate,OriginalFactory,"
                        + "OriginalFactoryName,MfrPn,MaterialMpn,IsBlocked FROM dbo.BN_InventoryBlock "
                        + "WHERE UploadUser=? ORDER BY Id", user);
        int dataStart = BnSheetLayout.InventoryBlock.DATA_START_ROW;
        String[] keys = {"Plant", "StockInTime", "MaterialNo", "MaterialRev", "Barcode", "StorageLocation",
                "ShortDesc", "Qty", "VendorCode", "VendorName", "BatchNo", "IncomingDate", "StrLocation",
                "ValidityDate", "OriginalFactory", "OriginalFactoryName", "MfrPn", "MaterialMpn", "IsBlocked"};
        writeFixedCols(sheet, dataStart, rows, keys);
        clearDataTail(sheet, dataStart + rows.size(), 1, BnSheetLayout.InventoryBlock.LAST_COL);
    }

    private void patchArrivalPlan(Workbook wb, String user) {
        Sheet sheet = wb.getSheet(BnSheetNames.ARRIVAL_PLAN);
        if (sheet == null) {
            return;
        }
        int headerRow = BnSheetLayout.ArrivalPlan.HEADER_ROW;
        int firstPeriodCol = BnSheetLayout.ArrivalPlan.FIRST_PERIOD_COL;
        List<PeriodCol> periods = loadPeriodCols(sheet, headerRow, firstPeriodCol,
                BnSheetLayout.ArrivalPlan.MAX_PERIOD_COL, "BN_ArrivalPlan", user);
        List<Map<String, Object>> baseRows = BnUserDataScope.queryForList(jdbcTemplate,
                "SELECT DISTINCT RowNo, MaterialNo FROM dbo.BN_ArrivalPlan WHERE UploadUser=? ORDER BY RowNo", user);
        Map<String, BigDecimal> qtyMap = loadQtyMap(
                "SELECT RowNo, PeriodLabel, QtyValue FROM dbo.BN_ArrivalPlan WHERE UploadUser=?", user);
        int dataStart = BnSheetLayout.ArrivalPlan.DATA_START_ROW;
        int maxRowNo = 0;
        for (Map<String, Object> base : baseRows) {
            Object mat = base.get("MaterialNo");
            if (BnArrivalPlan.isCapMarker(String.valueOf(mat))) {
                continue;
            }
            int rowNo = ((Number) base.get("RowNo")).intValue();
            maxRowNo = Math.max(maxRowNo, rowNo);
            int r = dataStart + rowNo - 1;
            BnCellWriter.set(sheet, r, BnSheetLayout.ArrivalPlan.COL_MATERIAL, mat);
            for (PeriodCol pc : periods) {
                BnCellWriter.set(sheet, r, pc.col, qtyMap.get(rowNo + "\t" + pc.label));
            }
        }
        int lastPeriodCol = periods.isEmpty() ? firstPeriodCol : periods.get(periods.size() - 1).col;
        int lastDataExcelRow = maxRowNo <= 0 ? headerRow : dataStart + maxRowNo - 1;
        clearDataTail(sheet, BnArrivalPlan.markerRowAfterData(lastDataExcelRow) + 1,
                BnSheetLayout.ArrivalPlan.COL_MATERIAL, lastPeriodCol);
        BnArrivalPlan.appendCapMarkerAndHelper(sheet, BnArrivalPlan.markerRowAfterData(lastDataExcelRow), lastPeriodCol);
    }

    private void patchLocationOwner(Workbook wb, String user) {
        Sheet sheet = wb.getSheet(BnSheetNames.LOCATION_OWNER);
        if (sheet == null) {
            return;
        }
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbcTemplate,
                "SELECT Plant,StorageLocation,StorageDesc,AuxKey,Department,CampusOwnership "
                        + "FROM dbo.BN_LocationOwner WHERE UploadUser=? ORDER BY Id", user);
        int dataStart = BnSheetLayout.LocationOwner.DATA_START_ROW;
        String[] keys = {"Plant", "StorageLocation", "StorageDesc", "AuxKey", "Department", "CampusOwnership"};
        writeFixedCols(sheet, dataStart, rows, keys);
        clearDataTail(sheet, dataStart + rows.size(), 1, BnSheetLayout.LocationOwner.LAST_COL);
    }

    /** 从库内按 Excel 列号 PeriodColNo 定位时间列；表头保留模板原样式，不覆盖。 */
    private List<PeriodCol> loadPeriodCols(Sheet sheet, int headerRow1, int firstCol1, int maxCol1, String table,
                                           String user) {
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbcTemplate,
                "SELECT DISTINCT PeriodLabel, PeriodColNo FROM dbo." + table
                        + " WHERE UploadUser=? AND PeriodLabel IS NOT NULL AND LTRIM(RTRIM(PeriodLabel))<>'' "
                        + " AND PeriodColNo IS NOT NULL AND PeriodColNo > 0 "
                        + "ORDER BY PeriodColNo, PeriodLabel", user);
        List<PeriodCol> periods = new ArrayList<PeriodCol>();
        for (Map<String, Object> row : rows) {
            int excelCol = ((Number) row.get("PeriodColNo")).intValue();
            String label = String.valueOf(row.get("PeriodLabel"));
            periods.add(new PeriodCol(excelCol, label));
        }
        if (periods.isEmpty()) {
            Row header = sheet.getRow(headerRow1 - 1);
            if (header != null) {
                int colNo = 0;
                for (int c = firstCol1; c <= maxCol1; c++) {
                    String label = BnPeriodUtil.headerText(header.getCell(c - 1));
                    if (label.isEmpty()) {
                        if (colNo > 0) {
                            break;
                        }
                        continue;
                    }
                    colNo++;
                    periods.add(new PeriodCol(c, label));
                }
            }
        }
        return periods;
    }

    private static void writeFixedCols(Sheet sheet, int dataStart, List<Map<String, Object>> rows, String[] keys) {
        for (int i = 0; i < rows.size(); i++) {
            int r = dataStart + i;
            Map<String, Object> row = rows.get(i);
            for (int c = 0; c < keys.length; c++) {
                BnCellWriter.set(sheet, r, c + 1, row.get(keys[c]));
            }
        }
    }

    private Map<String, BigDecimal> loadQtyMap(String sql, String user) {
        List<Map<String, Object>> list = BnUserDataScope.queryForList(jdbcTemplate,sql, user);
        Map<String, BigDecimal> map = new LinkedHashMap<String, BigDecimal>();
        for (Map<String, Object> row : list) {
            String key = row.get("RowNo") + "\t" + row.get("PeriodLabel");
            Object val = row.get("QtyValue");
            if (val instanceof BigDecimal) {
                map.put(key, (BigDecimal) val);
            } else if (val != null) {
                map.put(key, new BigDecimal(String.valueOf(val)));
            }
        }
        return map;
    }

    /** 只清理数据区尾部有限行，禁止扫到 sheet.getLastRowNum()（大模板会卡死）。 */
    private static void clearDataTail(Sheet sheet, int fromRow1, int fromCol1, int toCol1) {
        if (fromRow1 < 1) {
            return;
        }
        BnCellWriter.clearRange(sheet, fromRow1, fromRow1 + 499, fromCol1, toCol1);
    }

    private static final class PeriodCol {
        final int col;
        final String label;

        PeriodCol(int col, String label) {
            this.col = col;
            this.label = label;
        }
    }
}
