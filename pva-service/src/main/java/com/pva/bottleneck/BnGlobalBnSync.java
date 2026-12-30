package com.pva.bottleneck;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 把 SAP 公共总表全量同步进瓶颈 BN 表（全局账号一份）。
 * 生成瓶颈时不再按人取库存/主数据，只按 BOM 料号筛选。
 */
public final class BnGlobalBnSync {

    private static final Logger log = LoggerFactory.getLogger(BnGlobalBnSync.class);

    private static final int NV = java.sql.Types.NVARCHAR;
    private static final int DEC = java.sql.Types.DECIMAL;
    private static final int INT = java.sql.Types.INTEGER;

    private BnGlobalBnSync() {
    }

    public static int syncInventoryFromSap(JdbcTemplate jdbc) {
        String latest = latestVersion(jdbc, "SAP_INVENTORY");
        if (latest == null || latest.trim().isEmpty()) {
            log.info("BN_Inventory 同步跳过：SAP_INVENTORY 无数据");
            return 0;
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT Plant, MaterialNo, MaterialRev, MaterialDesc, ModelName, StorageLocation, StorageDesc, "
                        + "MesQcStock, StockQty, ReservedQty, StockTotal, ExternalOrder, PrPoInReview, RdOpr, "
                        + "PoInExecution, UnitPrice, ShippedQty, InTransitQty, SoOpen "
                        + "FROM dbo.SAP_INVENTORY WITH (NOLOCK) "
                        + "WHERE VersionNo=? AND MaterialNo IS NOT NULL AND LTRIM(RTRIM(MaterialNo))<>''",
                latest);
        int valid = 0;
        for (Map<String, Object> row : rows) {
            if (!allStockNull(row)) {
                valid++;
            }
        }
        if (valid <= 0) {
            log.warn("BN_Inventory 同步跳过：最新版没有有效库存行，保留旧表 version={}", latest);
            return 0;
        }
        String user = BnInventoryScope.INVENTORY_UPLOAD_USER;
        long batchId = BnImportBatch.newBatchId();
        boolean batchImport = BnImportBatch.isEnabled(jdbc);
        if (!batchImport) {
            BnUploadUserCleaner.deleteByUploadUser(jdbc, "BN_Inventory", user);
        }
        BnBulkInserter bulk = BnImportBatch.bulk(jdbc, "BN_Inventory",
                new String[]{"Plant", "MaterialNo", "MaterialRev", "MaterialDesc", "ModelName", "StorageLocation",
                        "StorageDesc", "MesQcStock", "StockQty", "ReservedQty", "StockTotal", "ExternalOrder",
                        "PrPoInReview", "RdOpr", "PoInExecution", "UnitPrice", "ShippedQty", "InTransitQty", "SoOpen",
                        "LineSide", "Site", "OpoTotal", "AuxKey", "UploadUser"},
                BnBulkInserter.mix(NV, NV, NV, NV, NV, NV, NV, DEC, DEC, DEC, DEC, DEC, DEC, DEC, DEC, DEC, DEC, DEC,
                        DEC, NV, NV, DEC, NV, NV),
                batchId);
        int count = 0;
        List<Map<String, Object>> staged = new java.util.ArrayList<Map<String, Object>>();
        for (Map<String, Object> row : rows) {
            if (allStockNull(row)) {
                continue;
            }
            staged.add(row);
        }
        BnBomScopedGlobal.enrichInventoryRows(jdbc, staged);
        for (Map<String, Object> row : staged) {
            String plant = nv(row.get("Plant"));
            String storage = nv(row.get("StorageLocation"));
            bulk.add(plant, stripPn(row.get("MaterialNo")), nv(row.get("MaterialRev")), nv(row.get("MaterialDesc")),
                    nv(row.get("ModelName")), storage, nv(row.get("StorageDesc")),
                    dec(row.get("MesQcStock")), dec(row.get("StockQty")), dec(row.get("ReservedQty")),
                    dec(row.get("StockTotal")), dec(row.get("ExternalOrder")), dec(row.get("PrPoInReview")),
                    dec(row.get("RdOpr")), dec(row.get("PoInExecution")), dec(row.get("UnitPrice")),
                    dec(row.get("ShippedQty")), dec(row.get("InTransitQty")), dec(row.get("SoOpen")),
                    nv(row.get("LineSide")), nv(row.get("Site")), dec(row.get("OpoTotal")),
                    nv(row.get("AuxKey")), user);
            count++;
        }
        bulk.finish();
        if (batchImport) {
            BnImportBatch.activate(jdbc, user, batchId);
            BnImportBatch.purgeStaleAsync(jdbc, user, batchId);
        }
        jdbc.update(
                "INSERT INTO dbo.BN_UploadLog(UploadUser, SheetName, ImportedRows, UploadTime) VALUES (?,?,?,?)",
                user, BnSheetNames.INVENTORY, count, Timestamp.valueOf(LocalDateTime.now()));
        log.info("BN_Inventory 公共表已替换 version={} rows={}", latest, count);
        return count;
    }

    public static int syncMaterialMasterFromSap(JdbcTemplate jdbc) {
        String latest = latestVersion(jdbc, "SAP_MAINMATERIAL");
        if (latest == null || latest.trim().isEmpty()) {
            log.info("BN_MaterialMaster 同步跳过：SAP_MAINMATERIAL 无数据");
            return 0;
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT CreateDate, MaterialNo, MaterialRevision, MaterialDesc, PurchaseGroupDesc, "
                        + "MrpControllerName, Manufacturer, BaseUnit, ValuationArea, MinOrderQty, MinPackQty, "
                        + "DeliveryLeadTime, GrProcessingTime, MaterialGroup1, CategoryL1, CategoryL2, CategoryL3, "
                        + "MaterialAttrDesc, AssemblyScrapRate, InHouseProd, PlantStatus, PriceControl "
                        + "FROM dbo.SAP_MAINMATERIAL WITH (NOLOCK) "
                        + "WHERE VersionNo=? AND MaterialNo IS NOT NULL AND LTRIM(RTRIM(MaterialNo))<>''",
                latest);
        if (rows.isEmpty()) {
            log.warn("BN_MaterialMaster 同步跳过：最新版没有有效主数据，保留旧表 version={}", latest);
            return 0;
        }
        String user = BnMaterialMasterScope.MATERIAL_MASTER_UPLOAD_USER;
        long batchId = BnImportBatch.newBatchId();
        boolean batchImport = BnImportBatch.isEnabled(jdbc);
        if (!batchImport) {
            BnUploadUserCleaner.deleteByUploadUser(jdbc, "BN_MaterialMaster", user);
        }
        BnBulkInserter bulk = BnImportBatch.bulk(jdbc, "BN_MaterialMaster",
                new String[]{"CreateDate", "MaterialNo", "MaterialRev", "MaterialDesc", "PurchaseGroupDesc",
                        "MrpControllerName", "Manufacturer", "BaseUnit", "EvalScope", "MinOrderQty", "MinPackQty",
                        "DeliveryDays", "ReceiptProcessDays", "MaterialGroup", "CategoryL1", "CategoryL2",
                        "CategoryL3", "MaterialAttrDesc", "AssemblyScrapRate", "InHouseMake", "PlantStatus",
                        "PriceControl", "LeadTimeDays", "UploadUser"},
                BnBulkInserter.mix(NV, NV, NV, NV, NV, NV, NV, NV, NV, DEC, DEC, INT, INT, NV, NV, NV, NV, NV, DEC,
                        NV, NV, NV, INT, NV),
                batchId);
        int count = 0;
        java.util.LinkedHashSet<String> seen = new java.util.LinkedHashSet<String>();
        for (Map<String, Object> row : rows) {
            String pn = stripPn(row.get("MaterialNo"));
            if (pn == null || !seen.add(pn)) {
                continue;
            }
            Integer delivery = intVal(row.get("DeliveryLeadTime"));
            Integer receipt = intVal(row.get("GrProcessingTime"));
            Integer lead = delivery == null && receipt == null
                    ? null : Integer.valueOf((delivery == null ? 0 : delivery) + (receipt == null ? 0 : receipt));
            bulk.add(nv(row.get("CreateDate")), pn, nv(row.get("MaterialRevision")), nv(row.get("MaterialDesc")),
                    nv(row.get("PurchaseGroupDesc")), nv(row.get("MrpControllerName")), nv(row.get("Manufacturer")),
                    nv(row.get("BaseUnit")), nv(row.get("ValuationArea")), dec(row.get("MinOrderQty")),
                    dec(row.get("MinPackQty")), delivery, receipt, nv(row.get("MaterialGroup1")),
                    nv(row.get("CategoryL1")), nv(row.get("CategoryL2")), nv(row.get("CategoryL3")),
                    nv(row.get("MaterialAttrDesc")), dec(row.get("AssemblyScrapRate")), nv(row.get("InHouseProd")),
                    nv(row.get("PlantStatus")), nv(row.get("PriceControl")), lead, user);
            count++;
        }
        bulk.finish();
        if (batchImport) {
            BnImportBatch.activate(jdbc, user, batchId);
            BnImportBatch.purgeStaleAsync(jdbc, user, batchId);
        }
        jdbc.update(
                "INSERT INTO dbo.BN_UploadLog(UploadUser, SheetName, ImportedRows, UploadTime) VALUES (?,?,?,?)",
                user, BnSheetNames.MATERIAL_MASTER, count, Timestamp.valueOf(LocalDateTime.now()));
        log.info("BN_MaterialMaster 公共表已替换 version={} rows={}", latest, count);
        return count;
    }

    public static void ensureInventorySynced(JdbcTemplate jdbc) {
        if (globalCount(jdbc, "BN_Inventory", BnInventoryScope.INVENTORY_UPLOAD_USER) > 0) {
            return;
        }
        try {
            syncInventoryFromSap(jdbc);
        } catch (Exception ex) {
            log.warn("BN_Inventory 公共表补同步失败: {}", ex.getMessage());
        }
    }

    public static void ensureMaterialMasterSynced(JdbcTemplate jdbc) {
        if (globalCount(jdbc, "BN_MaterialMaster", BnMaterialMasterScope.MATERIAL_MASTER_UPLOAD_USER) > 0) {
            return;
        }
        try {
            syncMaterialMasterFromSap(jdbc);
        } catch (Exception ex) {
            log.warn("BN_MaterialMaster 公共表补同步失败: {}", ex.getMessage());
        }
    }

    private static int globalCount(JdbcTemplate jdbc, String table, String user) {
        try {
            Integer n = jdbc.queryForObject(
                    "SELECT COUNT(1) FROM dbo." + table + " WHERE " + BnUserDataScope.userWhere(jdbc),
                    Integer.class, BnUserDataScope.bindUser(jdbc, user));
            return n == null ? 0 : n;
        } catch (Exception ex) {
            return 0;
        }
    }

    private static String latestVersion(JdbcTemplate jdbc, String table) {
        try {
            return jdbc.queryForObject("SELECT MAX(VersionNo) FROM dbo." + table, String.class);
        } catch (Exception ex) {
            return null;
        }
    }

    private static boolean allStockNull(Map<String, Object> row) {
        String[] keys = {"StorageLocation", "MesQcStock", "StockQty", "ReservedQty", "StockTotal",
                "ExternalOrder", "PrPoInReview", "RdOpr", "PoInExecution", "ShippedQty", "InTransitQty", "SoOpen"};
        for (String key : keys) {
            Object v = row.get(key);
            if (v != null && !String.valueOf(v).trim().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static String nv(Object value) {
        if (value == null) {
            return null;
        }
        String s = String.valueOf(value).trim();
        return s.isEmpty() ? null : s;
    }

    /** 公盘 SAP 料号去掉 #A/#B 等后缀。 */
    private static String stripPn(Object value) {
        String s = nv(value);
        if (s == null) {
            return null;
        }
        int hash = s.indexOf('#');
        if (hash >= 0) {
            s = s.substring(0, hash).trim();
        }
        return s.isEmpty() ? null : s;
    }

    private static BigDecimal dec(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof BigDecimal) {
            return (BigDecimal) value;
        }
        if (value instanceof Number) {
            return BigDecimal.valueOf(((Number) value).doubleValue());
        }
        String s = String.valueOf(value).trim();
        if (s.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(s);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static Integer intVal(Object value) {
        BigDecimal d = dec(value);
        return d == null ? null : Integer.valueOf(d.intValue());
    }

    private static BigDecimal add(BigDecimal a, BigDecimal b) {
        if (a == null && b == null) {
            return null;
        }
        return (a == null ? BigDecimal.ZERO : a).add(b == null ? BigDecimal.ZERO : b);
    }
}
