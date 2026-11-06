package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class BottleneckDetailExporter {

    private final JdbcTemplate jdbcTemplate;

    public BottleneckDetailExporter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public byte[] export(String viewer, boolean viewAll) throws Exception {
        String userFilter = viewAll ? "" : " AND UploadUser = ? ";
        Object[] userArgs = viewAll ? new Object[0] : new Object[]{viewer};
        try (SXSSFWorkbook wb = new SXSSFWorkbook(200);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            exportAltGroup(wb, userFilter, userArgs);
            exportProdPlan(wb, userFilter, userArgs);
            exportBomList(wb, userFilter, userArgs);
            exportMaterialMaster(wb, userFilter, userArgs);
            exportRdDemand(wb, userFilter, userArgs);
            exportInventory(wb, userFilter, userArgs);
            exportInventoryBlock(wb, userFilter, userArgs);
            exportArrivalPlan(wb, userFilter, userArgs);
            exportLocationOwner(wb, userFilter, userArgs);
            wb.write(out);
            wb.dispose();
            return out.toByteArray();
        }
    }

    private void exportAltGroup(SXSSFWorkbook wb, String userFilter, Object[] userArgs) {
        Sheet sheet = wb.createSheet(BnSheetNames.ALT_GROUP);
        writeRow(sheet, 0, "BOM料号", "品类", "供应商", "大替代组", "备注", "提交人", "提交时间");
        String sql = "SELECT BomMaterialNo,Category,Supplier,AltGroup,Remark,UploadUser,UploadTime "
                + "FROM dbo.BN_AltGroup WHERE 1=1 " + userFilter + " ORDER BY Id";
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql, userArgs);
        int r = 1;
        for (Map<String, Object> row : rows) {
            writeRow(sheet, r++,
                    row.get("BomMaterialNo"), row.get("Category"), row.get("Supplier"),
                    row.get("AltGroup"), row.get("Remark"), row.get("UploadUser"), row.get("UploadTime"));
        }
    }

    private void exportProdPlan(SXSSFWorkbook wb, String userFilter, Object[] userArgs) {
        Sheet sheet = wb.createSheet(BnSheetNames.PROD_PLAN);
        List<Map<String, Object>> periods = jdbcTemplate.queryForList(
                "SELECT DISTINCT PeriodLabel, PeriodColNo FROM dbo.BN_ProdPlan "
                        + "WHERE 1=1 " + userFilter + " ORDER BY PeriodColNo", userArgs);
        List<String> headers = new ArrayList<String>();
        headers.add("生产工厂");
        headers.add("机种");
        headers.add("制程端");
        for (Map<String, Object> p : periods) {
            headers.add(String.valueOf(p.get("PeriodLabel")));
        }
        headers.add("提交人");
        headers.add("提交时间");
        writeRow(sheet, 0, headers.toArray());
        List<Map<String, Object>> baseRows = jdbcTemplate.queryForList(
                "SELECT DISTINCT RowNo, Factory, ModelName, ProcessStage, UploadUser, UploadTime "
                        + "FROM dbo.BN_ProdPlan WHERE 1=1 " + userFilter + " ORDER BY RowNo", userArgs);
        int r = 1;
        for (Map<String, Object> base : baseRows) {
            List<Object> line = new ArrayList<Object>();
            line.add(base.get("Factory"));
            line.add(base.get("ModelName"));
            line.add(base.get("ProcessStage"));
            for (Map<String, Object> p : periods) {
                List<BigDecimal> vals = jdbcTemplate.query(
                        "SELECT TOP 1 QtyValue FROM dbo.BN_ProdPlan WHERE RowNo=? AND PeriodLabel=? "
                                + "AND Factory=? AND ModelName=? AND ProcessStage=? "
                                + (userFilter.isEmpty() ? "" : "AND UploadUser=? "),
                        (rs, i) -> rs.getBigDecimal(1),
                        mergeArgs(new Object[]{
                                base.get("RowNo"), p.get("PeriodLabel"), base.get("Factory"),
                                base.get("ModelName"), base.get("ProcessStage")
                        }, userFilter.isEmpty() ? new Object[0] : new Object[]{base.get("UploadUser")}));
                line.add(vals.isEmpty() ? null : vals.get(0));
            }
            line.add(base.get("UploadUser"));
            line.add(base.get("UploadTime"));
            writeRow(sheet, r++, line.toArray());
        }
    }

    private void exportBomList(SXSSFWorkbook wb, String userFilter, Object[] userArgs) {
        Sheet sheet = wb.createSheet(BnSheetNames.BOM_LIST);
        writeRow(sheet, 0, "机种", "项目代码", "制程端/PCBA料号", "PCBA/EVB版本", "Top PN", "Parent PN", "BOM料号",
                "Rev.", "Owner", "Part Type", "Description", "Qty", "报废率", "Suppier", "Remark",
                "AlternateGroup", "Priority", "Material Phase", "COC Item", "BMType", "是否DO",
                "提交人", "提交时间");
        String sql = "SELECT ModelName,ProjectCode,ProcessOrPcba,PcbaEvbVer,TopPn,ParentPn,MaterialNo,MaterialRev,"
                + "OwnerName,PartType,Description,Qty,ScrapRate,Supplier,Remark,AlternateGroup,Priority,"
                + "MaterialPhase,CocItem,BmType,IsDo,UploadUser,UploadTime "
                + "FROM dbo.BN_BomList WHERE 1=1 " + userFilter + " ORDER BY Id";
        int r = 1;
        for (Map<String, Object> row : jdbcTemplate.queryForList(sql, userArgs)) {
            writeRow(sheet, r++, row.get("ModelName"), row.get("ProjectCode"), row.get("ProcessOrPcba"),
                    row.get("PcbaEvbVer"), row.get("TopPn"), row.get("ParentPn"), row.get("MaterialNo"),
                    row.get("MaterialRev"), row.get("OwnerName"), row.get("PartType"), row.get("Description"),
                    row.get("Qty"), row.get("ScrapRate"), row.get("Supplier"), row.get("Remark"),
                    row.get("AlternateGroup"), row.get("Priority"), row.get("MaterialPhase"), row.get("CocItem"),
                    row.get("BmType"), row.get("IsDo"), row.get("UploadUser"), row.get("UploadTime"));
        }
    }

    private void exportMaterialMaster(SXSSFWorkbook wb, String userFilter, Object[] userArgs) {
        Sheet sheet = wb.createSheet(BnSheetNames.MATERIAL_MASTER);
        writeRow(sheet, 0, "创建日期", "物料号", "版次", "物料描述（短文本）", "采购组描述", "MRP控制者名称", "制造商",
                "基本单位", "评估范围", "最小起订量", "最小包装量", "交货时间", "收货处理时间", "物料组", "一级品类",
                "二级品类", "三级品类", "物料属性描述", "装配报废率", "厂内自制", "工厂状态", "价格控制", "L/T",
                "提交人", "提交时间");
        String sql = "SELECT CreateDate,MaterialNo,MaterialRev,MaterialDesc,PurchaseGroupDesc,MrpControllerName,"
                + "Manufacturer,BaseUnit,EvalScope,MinOrderQty,MinPackQty,DeliveryDays,ReceiptProcessDays,"
                + "MaterialGroup,CategoryL1,CategoryL2,CategoryL3,MaterialAttrDesc,AssemblyScrapRate,InHouseMake,"
                + "PlantStatus,PriceControl,LeadTimeDays,UploadUser,UploadTime "
                + "FROM dbo.BN_MaterialMaster WHERE 1=1 " + userFilter + " ORDER BY Id";
        int r = 1;
        for (Map<String, Object> row : jdbcTemplate.queryForList(sql, userArgs)) {
            writeRow(sheet, r++, row.values().toArray());
        }
    }

    private void exportRdDemand(SXSSFWorkbook wb, String userFilter, Object[] userArgs) {
        Sheet sheet = wb.createSheet(BnSheetNames.RD_DEMAND);
        List<Map<String, Object>> periods = jdbcTemplate.queryForList(
                "SELECT DISTINCT PeriodLabel, PeriodColNo FROM dbo.BN_RdDemand "
                        + "WHERE 1=1 " + userFilter + " ORDER BY PeriodColNo", userArgs);
        List<String> headers = new ArrayList<String>();
        headers.add("机种");
        headers.add("项目代码");
        headers.add("制程端/PCBA料号");
        headers.add("PCBA/EVB版本");
        headers.add("Top PN");
        headers.add("Parent PN");
        headers.add("BOM料号");
        headers.add("版本version");
        headers.add("Owner");
        headers.add("Part Type");
        headers.add("描述");
        headers.add("Qty-BOM");
        headers.add("报废率");
        headers.add("Suppier");
        headers.add("Remark");
        headers.add("替代组");
        headers.add("优先级");
        headers.add("材料阶段");
        headers.add("大替代组");
        for (Map<String, Object> p : periods) {
            headers.add(String.valueOf(p.get("PeriodLabel")));
        }
        headers.add("提交人");
        headers.add("提交时间");
        writeRow(sheet, 0, headers.toArray());
        List<Map<String, Object>> baseRows = jdbcTemplate.queryForList(
                "SELECT DISTINCT RowNo, ModelName, ProjectCode, ProcessOrPcba, PcbaEvbVer, TopPn, ParentPn, "
                        + "BomMaterialNo, VersionRev, OwnerName, PartType, Description, QtyBom, ScrapRate, "
                        + "Supplier, Remark, AltGroup, Priority, MaterialPhase, AltGroupLarge, UploadUser, UploadTime "
                        + "FROM dbo.BN_RdDemand WHERE 1=1 " + userFilter + " ORDER BY RowNo", userArgs);
        int r = 1;
        for (Map<String, Object> base : baseRows) {
            List<Object> line = new ArrayList<Object>();
            line.add(base.get("ModelName"));
            line.add(base.get("ProjectCode"));
            line.add(base.get("ProcessOrPcba"));
            line.add(base.get("PcbaEvbVer"));
            line.add(base.get("TopPn"));
            line.add(base.get("ParentPn"));
            line.add(base.get("BomMaterialNo"));
            line.add(base.get("VersionRev"));
            line.add(base.get("OwnerName"));
            line.add(base.get("PartType"));
            line.add(base.get("Description"));
            line.add(base.get("QtyBom"));
            line.add(base.get("ScrapRate"));
            line.add(base.get("Supplier"));
            line.add(base.get("Remark"));
            line.add(base.get("AltGroup"));
            line.add(base.get("Priority"));
            line.add(base.get("MaterialPhase"));
            line.add(base.get("AltGroupLarge"));
            for (Map<String, Object> p : periods) {
                List<BigDecimal> vals = jdbcTemplate.query(
                        "SELECT QtyValue FROM dbo.BN_RdDemand WHERE RowNo=? AND PeriodLabel=? "
                                + (userFilter.isEmpty() ? "" : "AND UploadUser=? "),
                        (rs, i) -> rs.getBigDecimal(1),
                        mergeArgs(new Object[]{base.get("RowNo"), p.get("PeriodLabel")},
                                userFilter.isEmpty() ? new Object[0] : new Object[]{base.get("UploadUser")}));
                line.add(vals.isEmpty() ? null : vals.get(0));
            }
            line.add(base.get("UploadUser"));
            line.add(base.get("UploadTime"));
            writeRow(sheet, r++, line.toArray());
        }
    }

    private void exportInventory(SXSSFWorkbook wb, String userFilter, Object[] userArgs) {
        Sheet sheet = wb.createSheet(BnSheetNames.INVENTORY);
        writeRow(sheet, 0, "工厂", "物料号", "版次", "物料描述", "机种", "库位", "库位描述", "MES质检库存",
                "库存数量", "预留数量", "库存汇总", "在外订单-公司间", "审核中的PRPO", "RD OPR", "执行中的PO",
                "单价", "已发货数量", "在途数量", "SO未清", "线边", "地点", "OPO汇总", "辅助列", "提交人", "提交时间");
        String sql = "SELECT Plant,MaterialNo,MaterialRev,MaterialDesc,ModelName,StorageLocation,StorageDesc,"
                + "MesQcStock,StockQty,ReservedQty,StockTotal,ExternalOrder,PrPoInReview,RdOpr,PoInExecution,"
                + "UnitPrice,ShippedQty,InTransitQty,SoOpen,LineSide,Site,OpoTotal,AuxKey,UploadUser,UploadTime "
                + "FROM dbo.BN_Inventory WHERE 1=1 " + userFilter + " ORDER BY Id";
        int r = 1;
        for (Map<String, Object> row : jdbcTemplate.queryForList(sql, userArgs)) {
            writeRow(sheet, r++, row.values().toArray());
        }
    }

    private void exportInventoryBlock(SXSSFWorkbook wb, String userFilter, Object[] userArgs) {
        Sheet sheet = wb.createSheet(BnSheetNames.INVENTORY_BLOCK);
        writeRow(sheet, 0, "工厂", "入库时间", "料号", "版本", "条码", "库位", "短描述", "数量", "供应商代码",
                "供应商名称", "批次", "来料日期", "strLocation", "dt_Validity", "原厂", "原厂名称", "MFRPN",
                "料号MPN", "是否禁用", "提交人", "提交时间");
        String sql = "SELECT Plant,StockInTime,MaterialNo,MaterialRev,Barcode,StorageLocation,ShortDesc,Qty,"
                + "VendorCode,VendorName,BatchNo,IncomingDate,StrLocation,ValidityDate,OriginalFactory,"
                + "OriginalFactoryName,MfrPn,MaterialMpn,IsBlocked,UploadUser,UploadTime "
                + "FROM dbo.BN_InventoryBlock WHERE 1=1 " + userFilter + " ORDER BY Id";
        int r = 1;
        for (Map<String, Object> row : jdbcTemplate.queryForList(sql, userArgs)) {
            writeRow(sheet, r++, row.values().toArray());
        }
    }

    private void exportArrivalPlan(SXSSFWorkbook wb, String userFilter, Object[] userArgs) {
        Sheet sheet = wb.createSheet(BnSheetNames.ARRIVAL_PLAN);
        List<Map<String, Object>> periods = jdbcTemplate.queryForList(
                "SELECT DISTINCT PeriodLabel, PeriodColNo FROM dbo.BN_ArrivalPlan "
                        + "WHERE 1=1 " + userFilter + " ORDER BY PeriodColNo", userArgs);
        List<String> headers = new ArrayList<String>();
        headers.add("料号");
        for (Map<String, Object> p : periods) {
            headers.add(String.valueOf(p.get("PeriodLabel")));
        }
        headers.add("提交人");
        headers.add("提交时间");
        writeRow(sheet, 0, headers.toArray());
        List<Map<String, Object>> baseRows = jdbcTemplate.queryForList(
                "SELECT DISTINCT RowNo, MaterialNo, UploadUser, UploadTime FROM dbo.BN_ArrivalPlan "
                        + "WHERE 1=1 " + userFilter + " ORDER BY RowNo", userArgs);
        int r = 1;
        for (Map<String, Object> base : baseRows) {
            List<Object> line = new ArrayList<Object>();
            line.add(base.get("MaterialNo"));
            for (Map<String, Object> p : periods) {
                List<BigDecimal> vals = jdbcTemplate.query(
                        "SELECT QtyValue FROM dbo.BN_ArrivalPlan WHERE RowNo=? AND PeriodLabel=? "
                                + (userFilter.isEmpty() ? "" : "AND UploadUser=? "),
                        (rs, i) -> rs.getBigDecimal(1),
                        mergeArgs(new Object[]{base.get("RowNo"), p.get("PeriodLabel")},
                                userFilter.isEmpty() ? new Object[0] : new Object[]{base.get("UploadUser")}));
                line.add(vals.isEmpty() ? null : vals.get(0));
            }
            line.add(base.get("UploadUser"));
            line.add(base.get("UploadTime"));
            writeRow(sheet, r++, line.toArray());
        }
    }

    private void exportLocationOwner(SXSSFWorkbook wb, String userFilter, Object[] userArgs) {
        Sheet sheet = wb.createSheet(BnSheetNames.LOCATION_OWNER);
        writeRow(sheet, 0, "工厂", "库位", "仓储地点描述", "辅助列", "部门", "仓别归属厂区", "提交人", "提交时间");
        String sql = "SELECT Plant,StorageLocation,StorageDesc,AuxKey,Department,CampusOwnership,UploadUser,UploadTime "
                + "FROM dbo.BN_LocationOwner WHERE 1=1 " + userFilter + " ORDER BY Id";
        int r = 1;
        for (Map<String, Object> row : jdbcTemplate.queryForList(sql, userArgs)) {
            writeRow(sheet, r++, row.values().toArray());
        }
    }

    private static Object[] mergeArgs(Object[] a, Object[] b) {
        Object[] out = new Object[a.length + b.length];
        System.arraycopy(a, 0, out, 0, a.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    private static void writeRow(Sheet sheet, int rowIdx, Object... values) {
        Row row = sheet.createRow(rowIdx);
        for (int i = 0; i < values.length; i++) {
            setCell(row, i, values[i]);
        }
    }

    private static void setCell(Row row, int col, Object value) {
        Cell cell = row.createCell(col);
        if (value == null) {
            return;
        }
        if (value instanceof BigDecimal) {
            cell.setCellValue(((BigDecimal) value).doubleValue());
        } else if (value instanceof Number) {
            cell.setCellValue(((Number) value).doubleValue());
        } else if (value instanceof Date) {
            cell.setCellValue((Date) value);
        } else if (value instanceof Timestamp) {
            cell.setCellValue(new java.util.Date(((Timestamp) value).getTime()));
        } else if (value instanceof LocalDate) {
            cell.setCellValue(((LocalDate) value).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli());
        } else {
            cell.setCellValue(String.valueOf(value));
        }
    }
}
