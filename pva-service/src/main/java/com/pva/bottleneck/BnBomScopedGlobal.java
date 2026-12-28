package com.pva.bottleneck;

import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 瓶颈生成时从公共 BN 表按本人 BOM 料号取数（不按 MC 个人筛）：
 * 物料主数据 ← {@code @主数据统一} 的 BN_MaterialMaster、
 * 库存数据 ← {@code @库存统一} 的 BN_Inventory、
 * 库存禁用 ← {@code @库存禁用统一} 的 BN_InventoryBlock。
 * 公共表为空时回退本人历史行，兼容迁移期。单测无 DataSource 时仍读本人桩数据。
 */
public final class BnBomScopedGlobal {

    private static final String MAT_SELECT =
            "SELECT CreateDate,MaterialNo,MaterialRev,MaterialDesc,PurchaseGroupDesc,MrpControllerName,"
                    + "Manufacturer,BaseUnit,EvalScope,MinOrderQty,MinPackQty,DeliveryDays,ReceiptProcessDays,"
                    + "MaterialGroup,CategoryL1,CategoryL2,CategoryL3,MaterialAttrDesc,AssemblyScrapRate,"
                    + "InHouseMake,PlantStatus,PriceControl,LeadTimeDays FROM dbo.BN_MaterialMaster "
                    + "WHERE UploadUser=? ORDER BY Id";

    private static final String INV_SELECT =
            "SELECT Plant,MaterialNo,MaterialRev,MaterialDesc,ModelName,StorageLocation,StorageDesc,"
                    + "MesQcStock,StockQty,ReservedQty,StockTotal,ExternalOrder,PrPoInReview,RdOpr,"
                    + "PoInExecution,UnitPrice,ShippedQty,InTransitQty,SoOpen,LineSide,Site,OpoTotal,AuxKey "
                    + "FROM dbo.BN_Inventory WHERE UploadUser=? ORDER BY Id";

    private static final String BLOCK_SELECT =
            "SELECT Plant,StockInTime,MaterialNo,MaterialRev,Barcode,StorageLocation,ShortDesc,Qty,"
                    + "VendorCode,VendorName,BatchNo,IncomingDate,StrLocation,ValidityDate,OriginalFactory,"
                    + "OriginalFactoryName,MfrPn,MaterialMpn,IsBlocked FROM dbo.BN_InventoryBlock "
                    + "WHERE UploadUser=? ORDER BY Id";

    private BnBomScopedGlobal() {
    }

    public static List<Map<String, Object>> materialMaster(JdbcTemplate jdbc, String user) {
        if (legacy(jdbc)) {
            return BnUserDataScope.queryForList(jdbc, MAT_SELECT, user);
        }
        BnGlobalBnSync.ensureMaterialMasterSynced(jdbc);
        List<Map<String, Object>> global = queryGlobalByBom(jdbc, MAT_SELECT.replace(
                "FROM dbo.BN_MaterialMaster WHERE UploadUser=? ORDER BY Id",
                "FROM dbo.BN_MaterialMaster WHERE UploadUser=? AND " + bomExists(jdbc, "BN_MaterialMaster.MaterialNo")
                        + " ORDER BY Id"),
                BnMaterialMasterScope.MATERIAL_MASTER_UPLOAD_USER, user);
        if (!global.isEmpty() || globalCount(jdbc, "BN_MaterialMaster",
                BnMaterialMasterScope.MATERIAL_MASTER_UPLOAD_USER) > 0) {
            return global;
        }
        return BnUserDataScope.queryForList(jdbc, MAT_SELECT, user);
    }

    public static List<Map<String, Object>> inventory(JdbcTemplate jdbc, String user) {
        if (legacy(jdbc)) {
            return BnUserDataScope.queryForList(jdbc, INV_SELECT, user);
        }
        BnGlobalBnSync.ensureInventorySynced(jdbc);
        List<Map<String, Object>> global = queryGlobalByBom(jdbc, INV_SELECT.replace(
                "FROM dbo.BN_Inventory WHERE UploadUser=? ORDER BY Id",
                "FROM dbo.BN_Inventory WHERE UploadUser=? AND " + bomExists(jdbc, "BN_Inventory.MaterialNo")
                        + " ORDER BY Id"),
                BnInventoryScope.INVENTORY_UPLOAD_USER, user);
        if (!global.isEmpty() || globalCount(jdbc, "BN_Inventory", BnInventoryScope.INVENTORY_UPLOAD_USER) > 0) {
            enrichInventory(jdbc, user, global);
            return global;
        }
        return BnUserDataScope.queryForList(jdbc, INV_SELECT, user);
    }

    public static List<Map<String, Object>> inventoryBlock(JdbcTemplate jdbc, String user) {
        if (legacy(jdbc)) {
            return BnInventoryBlockScope.queryForListUnfiltered(jdbc, BLOCK_SELECT, user);
        }
        List<Map<String, Object>> global = BnUserDataScope.queryForList(
                jdbc, BLOCK_SELECT, BnInventoryBlockScope.INVENTORY_BLOCK_UPLOAD_USER);
        if (global.isEmpty()) {
            global = latestGlobalRows(jdbc, BLOCK_SELECT, BnInventoryBlockScope.INVENTORY_BLOCK_UPLOAD_USER);
        }
        if (global.isEmpty()) {
            return filterByBom(jdbc, user, BnUserDataScope.queryForList(jdbc, BLOCK_SELECT, user));
        }
        return filterByBom(jdbc, user, global);
    }

    public static int materialMasterCount(JdbcTemplate jdbc, String user) {
        return materialMaster(jdbc, user).size();
    }

    public static int inventoryCount(JdbcTemplate jdbc, String user) {
        return inventory(jdbc, user).size();
    }

    public static int inventoryBlockCount(JdbcTemplate jdbc, String user) {
        return inventoryBlock(jdbc, user).size();
    }

    private static boolean legacy(JdbcTemplate jdbc) {
        return jdbc == null || jdbc.getDataSource() == null;
    }

    private static List<Map<String, Object>> queryGlobalByBom(JdbcTemplate jdbc, String sql,
                                                             String globalUser, String bomUser) {
        if (BnImportBatch.isEnabled(jdbc)) {
            String scoped = sql.replaceFirst("WHERE UploadUser=\\?",
                    "WHERE UploadUser=? AND ImportBatchId = COALESCE((SELECT ActiveBatchId FROM dbo.BN_ImportActive "
                            + "WHERE UploadUser=?), 0)");
            return jdbc.queryForList(scoped, globalUser, globalUser, bomUser, bomUser);
        }
        return jdbc.queryForList(sql, globalUser, bomUser);
    }

    /** 全局账号尚未写入 BN_ImportActive 时，按该账号最新批次读，避免误回退到个人旧全量。 */
    private static List<Map<String, Object>> latestGlobalRows(JdbcTemplate jdbc, String sql, String globalUser) {
        if (!BnImportBatch.isEnabled(jdbc)) {
            return jdbc.queryForList(sql, globalUser);
        }
        Long batch = jdbc.queryForObject(
                "SELECT MAX(ImportBatchId) FROM dbo.BN_InventoryBlock WHERE UploadUser=?",
                Long.class, globalUser);
        if (batch == null) {
            return jdbc.queryForList(sql.replace("WHERE UploadUser=?", "WHERE UploadUser=? AND ImportBatchId=0"),
                    globalUser);
        }
        BnImportBatch.activate(jdbc, globalUser, batch);
        return jdbc.queryForList(
                sql.replace("WHERE UploadUser=?", "WHERE UploadUser=? AND ImportBatchId=?"),
                globalUser, batch);
    }

    private static int globalCount(JdbcTemplate jdbc, String table, String user) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(1) FROM dbo." + table + " WHERE " + BnUserDataScope.userWhere(jdbc),
                Integer.class, BnUserDataScope.bindUser(jdbc, user));
        return n == null ? 0 : n;
    }

    /** 查询页 / 导出：按库位归属补线边、地点，并计算辅助列与 OPO 汇总。 */
    public static void enrichInventoryRows(JdbcTemplate jdbc, List<Map<String, Object>> rows) {
        enrichInventory(jdbc, BnLocationOwnerScope.LOCATION_OWNER_UPLOAD_USER, rows);
    }

    private static void enrichInventory(JdbcTemplate jdbc, String user, List<Map<String, Object>> rows) {
        Map<String, String[]> loc = locationIndex(jdbc, user);
        for (Map<String, Object> row : rows) {
            String plant = pnKey(row.get("Plant"));
            String storage = pnKey(row.get("StorageLocation"));
            String aux = plant + storage;
            row.put("AuxKey", aux.isEmpty() ? null : aux);
            String[] hit = loc.get(aux);
            if (hit == null) {
                hit = loc.get(plant + "\t" + storage);
            }
            row.put("LineSide", hit == null ? null : hit[0]);
            row.put("Site", hit == null ? null : hit[1]);
            row.put("OpoTotal", add(dec(row.get("PrPoInReview")), dec(row.get("PoInExecution"))));
        }
    }

    private static Map<String, String[]> locationIndex(JdbcTemplate jdbc, String user) {
        List<Map<String, Object>> locRows = BnLocationOwnerScope.queryForList(jdbc,
                "SELECT Plant,StorageLocation,AuxKey,Department,CampusOwnership "
                        + "FROM dbo.BN_LocationOwner WHERE UploadUser=? ORDER BY Id", user);
        Map<String, String[]> out = new LinkedHashMap<String, String[]>();
        for (Map<String, Object> row : locRows) {
            String[] val = new String[]{nv(row.get("Department")), nv(row.get("CampusOwnership"))};
            String aux = pnKey(row.get("AuxKey"));
            if (!aux.isEmpty()) {
                out.putIfAbsent(aux, val);
            }
            String plant = pnKey(row.get("Plant"));
            String storage = pnKey(row.get("StorageLocation"));
            if (!plant.isEmpty() || !storage.isEmpty()) {
                out.putIfAbsent(plant + storage, val);
                out.putIfAbsent(plant + "\t" + storage, val);
            }
        }
        return out;
    }

    private static List<Map<String, Object>> filterByBom(JdbcTemplate jdbc, String user,
                                                         List<Map<String, Object>> rows) {
        Set<String> bom = bomPns(jdbc, user);
        if (bom.isEmpty()) {
            return new ArrayList<Map<String, Object>>();
        }
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> row : rows) {
            if (bom.contains(BnProdPlanDemandScope.pnKey(pnKey(row.get("MaterialNo"))))) {
                out.add(row);
            }
        }
        return out;
    }

    static Set<String> bomPns(JdbcTemplate jdbc, String user) {
        String sql = "SELECT DISTINCT LTRIM(RTRIM(MaterialNo)) AS Pn FROM dbo.BN_BomList "
                + "WHERE UploadUser=? AND MaterialNo IS NOT NULL AND LTRIM(RTRIM(MaterialNo))<>''";
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbc, sql, user);
        Set<String> out = new LinkedHashSet<String>();
        for (Map<String, Object> row : rows) {
            String pn = BnProdPlanDemandScope.pnKey(pnKey(row.get("Pn")));
            if (!pn.isEmpty()) {
                out.add(pn);
            }
        }
        return out;
    }

    private static String bomExists(JdbcTemplate jdbc, String materialExpr) {
        String batch = BnImportBatch.isEnabled(jdbc)
                ? " AND b.ImportBatchId = COALESCE((SELECT ActiveBatchId FROM dbo.BN_ImportActive "
                + "WHERE UploadUser=?), 0)"
                : "";
        return "EXISTS (SELECT 1 FROM dbo.BN_BomList b WHERE b.UploadUser=? " + batch
                + " AND UPPER(LTRIM(RTRIM(b.MaterialNo)))=UPPER(LTRIM(RTRIM(" + materialExpr + "))))";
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

    private static BigDecimal add(BigDecimal a, BigDecimal b) {
        if (a == null && b == null) {
            return null;
        }
        return (a == null ? BigDecimal.ZERO : a).add(b == null ? BigDecimal.ZERO : b);
    }

    private static String pnKey(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static String nv(Object value) {
        String s = pnKey(value);
        return s.isEmpty() ? null : s;
    }
}
