package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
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
 * 按导入布局新建工作簿导出：时间列从库内 PeriodLabel + PeriodColNo 动态生成，不加载大模板。
 */
public class BottleneckLayoutExporter {

    private final JdbcTemplate jdbcTemplate;

    public BottleneckLayoutExporter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public byte[] export(String uploadUser) throws Exception {
        try (SXSSFWorkbook wb = new SXSSFWorkbook(200);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            exportAltGroup(wb, uploadUser);
            exportProdPlan(wb, uploadUser);
            exportBomList(wb, uploadUser);
            exportMaterialMaster(wb, uploadUser);
            exportRdDemand(wb, uploadUser);
            exportInventory(wb, uploadUser);
            exportInventoryBlock(wb, uploadUser);
            exportArrivalPlan(wb, uploadUser);
            exportLocationOwner(wb, uploadUser);
            wb.write(out);
            wb.dispose();
            return out.toByteArray();
        }
    }

    private void exportAltGroup(SXSSFWorkbook wb, String user) {
        Sheet sheet = wb.createSheet(BnSheetNames.ALT_GROUP);
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbcTemplate,
                "SELECT BomMaterialNo,Category,Supplier,AltGroup,Remark FROM dbo.BN_AltGroup "
                        + "WHERE UploadUser=? ORDER BY Id", user);
        int r = 2;
        for (Map<String, Object> row : rows) {
            writeRow(sheet, r++, row.get("BomMaterialNo"), row.get("Category"), row.get("Supplier"),
                    row.get("AltGroup"), row.get("Remark"));
        }
    }

    private void exportProdPlan(SXSSFWorkbook wb, String user) {
        Sheet sheet = wb.createSheet(BnSheetNames.PROD_PLAN);
        int headerRow = 2;
        int firstPeriodCol = 5;
        List<String> periods = loadPeriodLabels("BN_ProdPlan", user);
        writeRow(sheet, headerRow, null, "生产工厂", "机种", "制程端");
        for (int i = 0; i < periods.size(); i++) {
            setCell(sheet, headerRow, firstPeriodCol + i, periods.get(i));
        }
        Map<String, BigDecimal> qtyMap = loadQtyMap(
                "SELECT RowNo, PeriodLabel, QtyValue FROM dbo.BN_ProdPlan WHERE UploadUser=?", user);
        List<Map<String, Object>> baseRows = BnUserDataScope.queryForList(jdbcTemplate,
                "SELECT DISTINCT RowNo, Factory, ModelName, ProcessStage FROM dbo.BN_ProdPlan "
                        + "WHERE UploadUser=? ORDER BY RowNo", user);
        int dataStart = headerRow + 1;
        for (Map<String, Object> base : baseRows) {
            int rowNo = ((Number) base.get("RowNo")).intValue();
            int r = dataStart + rowNo - 1;
            writeRow(sheet, r, null, base.get("Factory"), base.get("ModelName"), base.get("ProcessStage"));
            for (int i = 0; i < periods.size(); i++) {
                setCell(sheet, r, firstPeriodCol + i, qtyMap.get(rowNo + "\t" + periods.get(i)));
            }
        }
    }

    private void exportBomList(SXSSFWorkbook wb, String user) {
        Sheet sheet = wb.createSheet(BnSheetNames.BOM_LIST);
        int headerRow = 1;
        writeRow(sheet, headerRow, "机种", "项目代码", "制程端/PCBA料号", "PCBA/EVB版本", "Top PN", "Parent PN", "BOM料号",
                "Rev.", "Owner", "Part Type", "Description", "Qty", "报废率", "Suppier", "Remark",
                "AlternateGroup", "Priority", "Material Phase", "COC Item", "BMType", "是否DO");
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbcTemplate,
                "SELECT ModelName,ProjectCode,ProcessOrPcba,PcbaEvbVer,TopPn,ParentPn,MaterialNo,MaterialRev,"
                        + "OwnerName,PartType,Description,Qty,ScrapRate,Supplier,Remark,AlternateGroup,Priority,"
                        + "MaterialPhase,CocItem,BmType,IsDo FROM dbo.BN_BomList WHERE UploadUser=? ORDER BY Id",
                user);
        int r = headerRow + 1;
        for (Map<String, Object> row : rows) {
            writeRow(sheet, r++, row.get("ModelName"), row.get("ProjectCode"), row.get("ProcessOrPcba"),
                    row.get("PcbaEvbVer"), row.get("TopPn"), row.get("ParentPn"), row.get("MaterialNo"),
                    row.get("MaterialRev"), row.get("OwnerName"), row.get("PartType"), row.get("Description"),
                    row.get("Qty"), row.get("ScrapRate"), row.get("Supplier"), row.get("Remark"),
                    row.get("AlternateGroup"), row.get("Priority"), row.get("MaterialPhase"), row.get("CocItem"),
                    row.get("BmType"), row.get("IsDo"));
        }
    }

    private void exportMaterialMaster(SXSSFWorkbook wb, String user) {
        Sheet sheet = wb.createSheet(BnSheetNames.MATERIAL_MASTER);
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbcTemplate,
                "SELECT CreateDate,MaterialNo,MaterialRev,MaterialDesc,PurchaseGroupDesc,MrpControllerName,"
                        + "Manufacturer,BaseUnit,EvalScope,MinOrderQty,MinPackQty,DeliveryDays,ReceiptProcessDays,"
                        + "MaterialGroup,CategoryL1,CategoryL2,CategoryL3,MaterialAttrDesc,AssemblyScrapRate,"
                        + "InHouseMake,PlantStatus,PriceControl,LeadTimeDays FROM dbo.BN_MaterialMaster "
                        + "WHERE UploadUser=? ORDER BY Id", user);
        int r = 2;
        for (Map<String, Object> row : rows) {
            writeRow(sheet, r++, null, row.get("CreateDate"), row.get("MaterialNo"), row.get("MaterialRev"),
                    row.get("MaterialDesc"), row.get("PurchaseGroupDesc"), row.get("MrpControllerName"),
                    row.get("Manufacturer"), row.get("BaseUnit"), row.get("EvalScope"), row.get("MinOrderQty"),
                    row.get("MinPackQty"), row.get("DeliveryDays"), row.get("ReceiptProcessDays"),
                    row.get("MaterialGroup"), row.get("CategoryL1"), row.get("CategoryL2"), row.get("CategoryL3"),
                    row.get("MaterialAttrDesc"), row.get("AssemblyScrapRate"), row.get("InHouseMake"),
                    row.get("PlantStatus"), row.get("PriceControl"), row.get("LeadTimeDays"));
        }
    }

    private void exportRdDemand(SXSSFWorkbook wb, String user) {
        Sheet sheet = wb.createSheet(BnSheetNames.RD_DEMAND);
        int headerRow = 2;
        int firstPeriodCol = 22;
        List<String> periods = loadPeriodLabels("BN_RdDemand", user);
        writeRow(sheet, headerRow, null, "机种", "项目代码", "制程端/PCBA料号", "PCBA/EVB版本", "Top PN", "Parent PN",
                "BOM料号", "版本version", "Owner", "Part Type", "描述", "Qty-BOM", "报废率", "Suppier", "Remark",
                "替代组", "优先级", "材料阶段", "大替代组");
        for (int i = 0; i < periods.size(); i++) {
            setCell(sheet, headerRow, firstPeriodCol + i, periods.get(i));
        }
        Map<String, BigDecimal> qtyMap = loadQtyMap(
                "SELECT RowNo, PeriodLabel, QtyValue FROM dbo.BN_RdDemand WHERE UploadUser=?", user);
        List<Map<String, Object>> baseRows = BnUserDataScope.queryForList(jdbcTemplate,
                "SELECT DISTINCT RowNo, ModelName, ProjectCode, ProcessOrPcba, PcbaEvbVer, TopPn, ParentPn, "
                        + "BomMaterialNo, VersionRev, OwnerName, PartType, Description, QtyBom, ScrapRate, Supplier, "
                        + "Remark, AltGroup, Priority, MaterialPhase, AltGroupLarge "
                        + "FROM dbo.BN_RdDemand WHERE UploadUser=? ORDER BY RowNo", user);
        int dataStart = headerRow + 1;
        for (Map<String, Object> base : baseRows) {
            int rowNo = ((Number) base.get("RowNo")).intValue();
            int r = dataStart + rowNo - 1;
            writeRow(sheet, r, null, base.get("ModelName"), base.get("ProjectCode"), base.get("ProcessOrPcba"),
                    base.get("PcbaEvbVer"), base.get("TopPn"), base.get("ParentPn"), base.get("BomMaterialNo"),
                    base.get("VersionRev"), base.get("OwnerName"), base.get("PartType"), base.get("Description"),
                    base.get("QtyBom"), base.get("ScrapRate"), base.get("Supplier"), base.get("Remark"),
                    base.get("AltGroup"), base.get("Priority"), base.get("MaterialPhase"), base.get("AltGroupLarge"));
            for (int i = 0; i < periods.size(); i++) {
                setCell(sheet, r, firstPeriodCol + i, qtyMap.get(rowNo + "\t" + periods.get(i)));
            }
        }
    }

    private void exportInventory(SXSSFWorkbook wb, String user) {
        Sheet sheet = wb.createSheet(BnSheetNames.INVENTORY);
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbcTemplate,
                "SELECT Plant,MaterialNo,MaterialRev,MaterialDesc,ModelName,StorageLocation,StorageDesc,"
                        + "MesQcStock,StockQty,ReservedQty,StockTotal,ExternalOrder,PrPoInReview,RdOpr,"
                        + "PoInExecution,UnitPrice,ShippedQty,InTransitQty,SoOpen,LineSide,Site,OpoTotal,AuxKey "
                        + "FROM dbo.BN_Inventory WHERE UploadUser=? ORDER BY Id", user);
        int r = 2;
        for (Map<String, Object> row : rows) {
            writeRow(sheet, r++, row.get("Plant"), row.get("MaterialNo"), row.get("MaterialRev"),
                    row.get("MaterialDesc"), row.get("ModelName"), row.get("StorageLocation"), row.get("StorageDesc"),
                    row.get("MesQcStock"), row.get("StockQty"), row.get("ReservedQty"), row.get("StockTotal"),
                    row.get("ExternalOrder"), row.get("PrPoInReview"), row.get("RdOpr"), row.get("PoInExecution"),
                    row.get("UnitPrice"), row.get("ShippedQty"), row.get("InTransitQty"), row.get("SoOpen"),
                    row.get("LineSide"), row.get("Site"), row.get("OpoTotal"), row.get("AuxKey"));
        }
    }

    private void exportInventoryBlock(SXSSFWorkbook wb, String user) {
        Sheet sheet = wb.createSheet(BnSheetNames.INVENTORY_BLOCK);
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbcTemplate,
                "SELECT Plant,StockInTime,MaterialNo,MaterialRev,Barcode,StorageLocation,ShortDesc,Qty,"
                        + "VendorCode,VendorName,BatchNo,IncomingDate,StrLocation,ValidityDate,OriginalFactory,"
                        + "OriginalFactoryName,MfrPn,MaterialMpn,IsBlocked FROM dbo.BN_InventoryBlock "
                        + "WHERE UploadUser=? ORDER BY Id", user);
        int r = 2;
        for (Map<String, Object> row : rows) {
            writeRow(sheet, r++, row.get("Plant"), row.get("StockInTime"), row.get("MaterialNo"), row.get("MaterialRev"),
                    row.get("Barcode"), row.get("StorageLocation"), row.get("ShortDesc"), row.get("Qty"),
                    row.get("VendorCode"), row.get("VendorName"), row.get("BatchNo"), row.get("IncomingDate"),
                    row.get("StrLocation"), row.get("ValidityDate"), row.get("OriginalFactory"),
                    row.get("OriginalFactoryName"), row.get("MfrPn"), row.get("MaterialMpn"), row.get("IsBlocked"));
        }
    }

    private void exportArrivalPlan(SXSSFWorkbook wb, String user) {
        Sheet sheet = wb.createSheet(BnSheetNames.ARRIVAL_PLAN);
        int headerRow = 1;
        int firstPeriodCol = 2;
        List<String> periods = loadPeriodLabels("BN_ArrivalPlan", user);
        setCell(sheet, headerRow, 1, "料号");
        for (int i = 0; i < periods.size(); i++) {
            setCell(sheet, headerRow, firstPeriodCol + i, periods.get(i));
        }
        Map<String, BigDecimal> qtyMap = loadQtyMap(
                "SELECT RowNo, PeriodLabel, QtyValue FROM dbo.BN_ArrivalPlan WHERE UploadUser=?", user);
        List<Map<String, Object>> baseRows = BnUserDataScope.queryForList(jdbcTemplate,
                "SELECT DISTINCT RowNo, MaterialNo FROM dbo.BN_ArrivalPlan WHERE UploadUser=? ORDER BY RowNo", user);
        int dataStart = 2;
        int lastDataRow = 1;
        for (Map<String, Object> base : baseRows) {
            int rowNo = ((Number) base.get("RowNo")).intValue();
            int r = dataStart + rowNo - 1;
            lastDataRow = Math.max(lastDataRow, r);
            Object mat = base.get("MaterialNo");
            if (BnArrivalPlan.isCapMarker(String.valueOf(mat))) {
                continue;
            }
            setCell(sheet, r, 1, mat);
            for (int i = 0; i < periods.size(); i++) {
                setCell(sheet, r, firstPeriodCol + i, qtyMap.get(rowNo + "\t" + periods.get(i)));
            }
        }
        int lastCol = periods.isEmpty() ? 1 : firstPeriodCol + periods.size() - 1;
        BnArrivalPlan.appendCapMarkerAndHelper(sheet, BnArrivalPlan.markerRowAfterData(lastDataRow), lastCol);
    }

    private void exportLocationOwner(SXSSFWorkbook wb, String user) {
        Sheet sheet = wb.createSheet(BnSheetNames.LOCATION_OWNER);
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbcTemplate,
                "SELECT Plant,StorageLocation,StorageDesc,AuxKey,Department,CampusOwnership "
                        + "FROM dbo.BN_LocationOwner WHERE UploadUser=? ORDER BY Id", user);
        int r = 2;
        for (Map<String, Object> row : rows) {
            writeRow(sheet, r++, row.get("Plant"), row.get("StorageLocation"), row.get("StorageDesc"),
                    row.get("AuxKey"), row.get("Department"), row.get("CampusOwnership"));
        }
    }

    private List<String> loadPeriodLabels(String table, String user) {
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbcTemplate,
                "SELECT DISTINCT PeriodLabel, PeriodColNo FROM dbo." + table
                        + " WHERE UploadUser=? AND PeriodLabel IS NOT NULL AND LTRIM(RTRIM(PeriodLabel))<>'' "
                        + "ORDER BY PeriodColNo, PeriodLabel", user);
        List<String> labels = new ArrayList<String>();
        for (Map<String, Object> row : rows) {
            labels.add(String.valueOf(row.get("PeriodLabel")));
        }
        return labels;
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

    private static void writeRow(Sheet sheet, int row1, Object... values) {
        Row row = sheet.getRow(row1 - 1);
        if (row == null) {
            row = sheet.createRow(row1 - 1);
        }
        for (int i = 0; i < values.length; i++) {
            setCell(row, i + 1, values[i]);
        }
    }

    private static void setCell(Sheet sheet, int row1, int col1, Object value) {
        Row row = sheet.getRow(row1 - 1);
        if (row == null) {
            row = sheet.createRow(row1 - 1);
        }
        setCell(row, col1, value);
    }

    private static void setCell(Row row, int col1, Object value) {
        Cell cell = row.getCell(col1 - 1);
        if (cell == null) {
            cell = row.createCell(col1 - 1);
        }
        if (value == null) {
            cell.setBlank();
            return;
        }
        if (value instanceof BigDecimal) {
            cell.setCellValue(((BigDecimal) value).doubleValue());
        } else if (value instanceof Number) {
            cell.setCellValue(((Number) value).doubleValue());
        } else {
            cell.setCellValue(String.valueOf(value));
        }
    }
}
