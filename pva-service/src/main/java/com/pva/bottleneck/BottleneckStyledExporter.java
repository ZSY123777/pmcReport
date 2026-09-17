package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 纯代码生成 9 张原始表导出：表头文案、颜色、数字格式均写死在 {@link BnSheetHeaders} / {@link BnExportStyles}，
 * 不加载用户上传文件或内置 xlsx 模板。
 */
public class BottleneckStyledExporter {

    private final JdbcTemplate jdbcTemplate;

    public BottleneckStyledExporter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public byte[] export(String uploadUser) throws Exception {
        try (SXSSFWorkbook wb = new SXSSFWorkbook(200);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            BnExportStyles styles = BnExportStyles.create(wb);
            exportAltGroup(wb, styles, uploadUser);
            exportProdPlan(wb, styles, uploadUser);
            exportBomList(wb, styles, uploadUser);
            exportMaterialMaster(wb, styles, uploadUser);
            exportRdDemand(wb, styles, uploadUser);
            exportInventory(wb, styles, uploadUser);
            exportInventoryBlock(wb, styles, uploadUser);
            exportArrivalPlan(wb, styles, uploadUser);
            exportLocationOwner(wb, styles, uploadUser);
            wb.write(out);
            wb.dispose();
            return out.toByteArray();
        }
    }

    private void exportAltGroup(SXSSFWorkbook wb, BnExportStyles styles, String user) {
        Sheet sheet = wb.createSheet(BnSheetNames.ALT_GROUP);
        BnExportCells.headers(sheet, 1, 1, BnSheetHeaders.ALT_GROUP, styles.fixedHeader);
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT BomMaterialNo,Category,Supplier,AltGroup,Remark FROM dbo.BN_AltGroup "
                        + "WHERE UploadUser=? ORDER BY Id", user);
        int r = BnSheetLayout.AltGroup.DATA_START_ROW;
        for (Map<String, Object> row : rows) {
            BnExportCells.values(sheet, r++, 1,
                    new Object[]{row.get("BomMaterialNo"), row.get("Category"), row.get("Supplier"),
                            row.get("AltGroup"), row.get("Remark")}, styles);
        }
    }

    private void exportProdPlan(SXSSFWorkbook wb, BnExportStyles styles, String user) {
        Sheet sheet = wb.createSheet(BnSheetNames.PROD_PLAN);
        int headerRow = BnSheetLayout.ProdPlan.HEADER_ROW;
        List<PeriodCol> periods = loadPeriodCols("BN_ProdPlan", user);
        for (PeriodCol pc : periods) {
            BnExportCells.header(sheet, 1, pc.col, BnSheetHeaders.PROD_PLAN_GROUP, styles.groupHeader);
        }
        BnExportCells.headers(sheet, headerRow, 1, BnSheetHeaders.PROD_PLAN_FIXED, styles.fixedHeader);
        for (PeriodCol pc : periods) {
            BnExportCells.periodHeader(sheet, headerRow, pc.col, pc.label, styles);
        }
        Map<String, BigDecimal> qtyMap = loadQtyMap(
                "SELECT RowNo, PeriodLabel, QtyValue FROM dbo.BN_ProdPlan WHERE UploadUser=?", user);
        List<Map<String, Object>> baseRows = jdbcTemplate.queryForList(
                "SELECT DISTINCT RowNo, Factory, ModelName, ProcessStage FROM dbo.BN_ProdPlan "
                        + "WHERE UploadUser=? ORDER BY RowNo", user);
        int dataStart = BnSheetLayout.ProdPlan.DATA_START_ROW;
        for (Map<String, Object> base : baseRows) {
            int rowNo = ((Number) base.get("RowNo")).intValue();
            int r = dataStart + rowNo - 1;
            BnExportCells.value(sheet, r, BnSheetLayout.ProdPlan.COL_FACTORY, base.get("Factory"), styles);
            BnExportCells.value(sheet, r, BnSheetLayout.ProdPlan.COL_MODEL, base.get("ModelName"), styles);
            BnExportCells.value(sheet, r, BnSheetLayout.ProdPlan.COL_PROCESS, base.get("ProcessStage"), styles);
            for (PeriodCol pc : periods) {
                BnExportCells.value(sheet, r, pc.col, qtyMap.get(rowNo + "\t" + pc.label), styles);
            }
        }
    }

    private void exportBomList(SXSSFWorkbook wb, BnExportStyles styles, String user) {
        Sheet sheet = wb.createSheet(BnSheetNames.BOM_LIST);
        BnExportCells.header(sheet, 3, 7, BnSheetHeaders.BOM_SUB_HEADER, styles.subHeader);
        BnExportCells.headers(sheet, BnSheetLayout.BomList.HEADER_ROW, 1, BnSheetHeaders.BOM_LIST, styles.fixedHeader);
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT ModelName,ProjectCode,ProcessOrPcba,PcbaEvbVer,TopPn,ParentPn,MaterialNo,MaterialRev,"
                        + "OwnerName,PartType,Description,Qty,ScrapRate,Supplier,Remark,AlternateGroup,Priority,"
                        + "MaterialPhase,CocItem,BmType,IsDo,GroupNo FROM dbo.BN_BomList WHERE UploadUser=? ORDER BY Id",
                user);
        String[] keys = {"ModelName", "ProjectCode", "ProcessOrPcba", "PcbaEvbVer", "TopPn", "ParentPn", "MaterialNo",
                "MaterialRev", "OwnerName", "PartType", "Description", "Qty", "ScrapRate", "Supplier", "Remark",
                "AlternateGroup", "Priority", "MaterialPhase", "CocItem", "BmType", "IsDo", "GroupNo"};
        int r = BnSheetLayout.BomList.DATA_START_ROW;
        for (Map<String, Object> row : rows) {
            Object[] values = new Object[keys.length];
            for (int i = 0; i < keys.length; i++) {
                values[i] = row.get(keys[i]);
            }
            BnExportCells.values(sheet, r++, 1, values, styles);
        }
    }

    private void exportMaterialMaster(SXSSFWorkbook wb, BnExportStyles styles, String user) {
        Sheet sheet = wb.createSheet(BnSheetNames.MATERIAL_MASTER);
        BnExportCells.headers(sheet, 1, BnSheetLayout.MaterialMaster.FIRST_COL, BnSheetHeaders.MATERIAL_MASTER,
                styles.fixedHeader);
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT CreateDate,MaterialNo,MaterialRev,MaterialDesc,PurchaseGroupDesc,MrpControllerName,"
                        + "Manufacturer,BaseUnit,EvalScope,MinOrderQty,MinPackQty,DeliveryDays,ReceiptProcessDays,"
                        + "MaterialGroup,CategoryL1,CategoryL2,CategoryL3,MaterialAttrDesc,AssemblyScrapRate,"
                        + "InHouseMake,PlantStatus,PriceControl,LeadTimeDays FROM dbo.BN_MaterialMaster "
                        + "WHERE UploadUser=? ORDER BY Id", user);
        String[] keys = {"CreateDate", "MaterialNo", "MaterialRev", "MaterialDesc", "PurchaseGroupDesc",
                "MrpControllerName", "Manufacturer", "BaseUnit", "EvalScope", "MinOrderQty", "MinPackQty",
                "DeliveryDays", "ReceiptProcessDays", "MaterialGroup", "CategoryL1", "CategoryL2", "CategoryL3",
                "MaterialAttrDesc", "AssemblyScrapRate", "InHouseMake", "PlantStatus", "PriceControl", "LeadTimeDays"};
        int r = BnSheetLayout.MaterialMaster.DATA_START_ROW;
        for (Map<String, Object> row : rows) {
            Object[] values = new Object[keys.length];
            for (int i = 0; i < keys.length; i++) {
                values[i] = row.get(keys[i]);
            }
            BnExportCells.values(sheet, r++, BnSheetLayout.MaterialMaster.FIRST_COL, values, styles);
        }
    }

    private void exportRdDemand(SXSSFWorkbook wb, BnExportStyles styles, String user) {
        Sheet sheet = wb.createSheet(BnSheetNames.RD_DEMAND);
        int headerRow = BnSheetLayout.RdDemand.HEADER_ROW;
        List<PeriodCol> periods = loadPeriodCols("BN_RdDemand", user);
        for (PeriodCol pc : periods) {
            BnExportCells.header(sheet, 1, pc.col, BnSheetHeaders.RD_GROUP, styles.groupHeader);
        }
        BnExportCells.headers(sheet, headerRow, BnSheetLayout.RdDemand.FIRST_FIXED_COL, BnSheetHeaders.RD_DEMAND_FIXED,
                styles.fixedHeader);
        for (PeriodCol pc : periods) {
            BnExportCells.periodHeader(sheet, headerRow, pc.col, pc.label, styles);
        }
        Map<String, BigDecimal> qtyMap = loadQtyMap(
                "SELECT RowNo, PeriodLabel, QtyValue FROM dbo.BN_RdDemand WHERE UploadUser=?", user);
        List<Map<String, Object>> baseRows = jdbcTemplate.queryForList(
                "SELECT DISTINCT RowNo, ModelName, ProjectCode, ProcessOrPcba, PcbaEvbVer, TopPn, ParentPn, "
                        + "BomMaterialNo, VersionRev, OwnerName, PartType, Description, QtyBom, ScrapRate, Supplier, "
                        + "Remark, AltGroup, Priority, MaterialPhase, AltGroupLarge "
                        + "FROM dbo.BN_RdDemand WHERE UploadUser=? ORDER BY RowNo", user);
        String[] keys = {"ModelName", "ProjectCode", "ProcessOrPcba", "PcbaEvbVer", "TopPn", "ParentPn",
                "BomMaterialNo", "VersionRev", "OwnerName", "PartType", "Description", "QtyBom", "ScrapRate",
                "Supplier", "Remark", "AltGroup", "Priority", "MaterialPhase", "AltGroupLarge"};
        int dataStart = BnSheetLayout.RdDemand.DATA_START_ROW;
        for (Map<String, Object> base : baseRows) {
            int rowNo = ((Number) base.get("RowNo")).intValue();
            int r = dataStart + rowNo - 1;
            Object[] values = new Object[keys.length];
            for (int i = 0; i < keys.length; i++) {
                values[i] = base.get(keys[i]);
            }
            BnExportCells.values(sheet, r, BnSheetLayout.RdDemand.FIRST_FIXED_COL, values, styles);
            for (PeriodCol pc : periods) {
                BnExportCells.value(sheet, r, pc.col, qtyMap.get(rowNo + "\t" + pc.label), styles);
            }
        }
    }

    private void exportInventory(SXSSFWorkbook wb, BnExportStyles styles, String user) {
        Sheet sheet = wb.createSheet(BnSheetNames.INVENTORY);
        BnExportCells.headers(sheet, 1, 1, BnSheetHeaders.INVENTORY, styles.fixedHeader);
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT Plant,MaterialNo,MaterialRev,MaterialDesc,ModelName,StorageLocation,StorageDesc,"
                        + "MesQcStock,StockQty,ReservedQty,StockTotal,ExternalOrder,PrPoInReview,RdOpr,"
                        + "PoInExecution,UnitPrice,ShippedQty,InTransitQty,SoOpen,LineSide,Site,OpoTotal,AuxKey "
                        + "FROM dbo.BN_Inventory WHERE UploadUser=? ORDER BY Id", user);
        String[] keys = {"Plant", "MaterialNo", "MaterialRev", "MaterialDesc", "ModelName", "StorageLocation",
                "StorageDesc", "MesQcStock", "StockQty", "ReservedQty", "StockTotal", "ExternalOrder",
                "PrPoInReview", "RdOpr", "PoInExecution", "UnitPrice", "ShippedQty", "InTransitQty", "SoOpen",
                "LineSide", "Site", "OpoTotal", "AuxKey"};
        int r = BnSheetLayout.Inventory.DATA_START_ROW;
        for (Map<String, Object> row : rows) {
            Object[] values = new Object[keys.length];
            for (int i = 0; i < keys.length; i++) {
                values[i] = row.get(keys[i]);
            }
            BnExportCells.values(sheet, r++, 1, values, styles);
        }
    }

    private void exportInventoryBlock(SXSSFWorkbook wb, BnExportStyles styles, String user) {
        Sheet sheet = wb.createSheet(BnSheetNames.INVENTORY_BLOCK);
        BnExportCells.headers(sheet, 1, 1, BnSheetHeaders.INVENTORY_BLOCK, styles.fixedHeader);
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT Plant,StockInTime,MaterialNo,MaterialRev,Barcode,StorageLocation,ShortDesc,Qty,"
                        + "VendorCode,VendorName,BatchNo,IncomingDate,StrLocation,ValidityDate,OriginalFactory,"
                        + "OriginalFactoryName,MfrPn,MaterialMpn,IsBlocked FROM dbo.BN_InventoryBlock "
                        + "WHERE UploadUser=? ORDER BY Id", user);
        String[] keys = {"Plant", "StockInTime", "MaterialNo", "MaterialRev", "Barcode", "StorageLocation",
                "ShortDesc", "Qty", "VendorCode", "VendorName", "BatchNo", "IncomingDate", "StrLocation",
                "ValidityDate", "OriginalFactory", "OriginalFactoryName", "MfrPn", "MaterialMpn", "IsBlocked"};
        int r = BnSheetLayout.InventoryBlock.DATA_START_ROW;
        for (Map<String, Object> row : rows) {
            Object[] values = new Object[keys.length];
            for (int i = 0; i < keys.length; i++) {
                values[i] = row.get(keys[i]);
            }
            BnExportCells.values(sheet, r++, 1, values, styles);
        }
    }

    private void exportArrivalPlan(SXSSFWorkbook wb, BnExportStyles styles, String user) {
        Sheet sheet = wb.createSheet(BnSheetNames.ARRIVAL_PLAN);
        int headerRow = BnSheetLayout.ArrivalPlan.HEADER_ROW;
        List<PeriodCol> periods = loadPeriodCols("BN_ArrivalPlan", user);
        BnExportCells.header(sheet, headerRow, BnSheetLayout.ArrivalPlan.COL_MATERIAL, BnSheetHeaders.ARRIVAL_MATERIAL,
                styles.fixedHeader);
        for (PeriodCol pc : periods) {
            BnExportCells.periodHeader(sheet, headerRow, pc.col, pc.label, styles);
        }
        Map<String, BigDecimal> qtyMap = loadQtyMap(
                "SELECT RowNo, PeriodLabel, QtyValue FROM dbo.BN_ArrivalPlan WHERE UploadUser=?", user);
        List<Map<String, Object>> baseRows = jdbcTemplate.queryForList(
                "SELECT DISTINCT RowNo, MaterialNo FROM dbo.BN_ArrivalPlan WHERE UploadUser=? ORDER BY RowNo", user);
        int dataStart = BnSheetLayout.ArrivalPlan.DATA_START_ROW;
        for (Map<String, Object> base : baseRows) {
            int rowNo = ((Number) base.get("RowNo")).intValue();
            int r = dataStart + rowNo - 1;
            BnExportCells.value(sheet, r, BnSheetLayout.ArrivalPlan.COL_MATERIAL, base.get("MaterialNo"), styles);
            for (PeriodCol pc : periods) {
                BnExportCells.value(sheet, r, pc.col, qtyMap.get(rowNo + "\t" + pc.label), styles);
            }
        }
    }

    private void exportLocationOwner(SXSSFWorkbook wb, BnExportStyles styles, String user) {
        Sheet sheet = wb.createSheet(BnSheetNames.LOCATION_OWNER);
        BnExportCells.headers(sheet, 1, 1, BnSheetHeaders.LOCATION_OWNER, styles.fixedHeader);
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT Plant,StorageLocation,StorageDesc,AuxKey,Department,CampusOwnership "
                        + "FROM dbo.BN_LocationOwner WHERE UploadUser=? ORDER BY Id", user);
        String[] keys = {"Plant", "StorageLocation", "StorageDesc", "AuxKey", "Department", "CampusOwnership"};
        int r = BnSheetLayout.LocationOwner.DATA_START_ROW;
        for (Map<String, Object> row : rows) {
            Object[] values = new Object[keys.length];
            for (int i = 0; i < keys.length; i++) {
                values[i] = row.get(keys[i]);
            }
            BnExportCells.values(sheet, r++, 1, values, styles);
        }
    }

    private List<PeriodCol> loadPeriodCols(String table, String user) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT DISTINCT PeriodLabel, PeriodColNo FROM dbo." + table
                        + " WHERE UploadUser=? AND PeriodLabel IS NOT NULL AND LTRIM(RTRIM(PeriodLabel))<>'' "
                        + " AND PeriodColNo IS NOT NULL AND PeriodColNo > 0 "
                        + "ORDER BY PeriodColNo, PeriodLabel", user);
        List<PeriodCol> periods = new ArrayList<PeriodCol>();
        for (Map<String, Object> row : rows) {
            int excelCol = ((Number) row.get("PeriodColNo")).intValue();
            String label = BnPeriodUtil.normalizeStoredLabel(String.valueOf(row.get("PeriodLabel")));
            periods.add(new PeriodCol(excelCol, label));
        }
        return periods;
    }

    private Map<String, BigDecimal> loadQtyMap(String sql, String user) {
        List<Map<String, Object>> list = jdbcTemplate.queryForList(sql, user);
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

    private static final class PeriodCol {
        final int col;
        final String label;

        PeriodCol(int col, String label) {
            this.col = col;
            this.label = label;
        }
    }
}
