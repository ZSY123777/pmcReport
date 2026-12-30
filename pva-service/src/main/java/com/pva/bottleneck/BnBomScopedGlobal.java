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
 * 瓶颈生成时从公共 BN 表取数（不按 MC 个人筛）：
 * 物料主数据 ← {@code @主数据统一} 的 BN_MaterialMaster、
 * 库存数据 ← {@code @库存统一} 的 BN_Inventory、
 * 库存禁用 ← {@code @库存禁用统一} 的 BN_InventoryBlock。
 *
 * <p>取数范围 = 本人 BOM 料号 + 这些料号所在大替代组的全部成员。
 * 公共表为空时回退本人历史行，兼容迁移期。单测无 DataSource 时仍读本人桩数据。</p>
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

    /** 单次 IN 查询的料号数，避开 SQL Server 2100 参数上限。 */
    private static final int PN_CHUNK = 500;

    private BnBomScopedGlobal() {
    }

    public static List<Map<String, Object>> materialMaster(JdbcTemplate jdbc, String user) {
        if (legacy(jdbc)) {
            return BnUserDataScope.queryForList(jdbc, MAT_SELECT, user);
        }
        BnGlobalBnSync.ensureMaterialMasterSynced(jdbc);
        Set<String> scope = scopedPns(jdbc, user);
        List<Map<String, Object>> global = queryGlobalByPns(jdbc, MAT_SELECT,
                BnMaterialMasterScope.MATERIAL_MASTER_UPLOAD_USER, scope);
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
        Set<String> scope = scopedPns(jdbc, user);
        List<Map<String, Object>> global = queryGlobalByPns(jdbc, INV_SELECT,
                BnInventoryScope.INVENTORY_UPLOAD_USER, scope);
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
            return filterByScope(jdbc, user, BnUserDataScope.queryForList(jdbc, BLOCK_SELECT, user));
        }
        return filterByScope(jdbc, user, global);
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

    /**
     * 按扩展料号集合查公共表。
     *
     * <p>料号列保持原样参与 {@code IN}，让 SQL Server 走索引；不要在列上包
     * UPPER/REPLACE 函数，否则 16 万行主数据会逐行扫描。</p>
     */
    private static List<Map<String, Object>> queryGlobalByPns(JdbcTemplate jdbc, String baseSql,
                                                              String globalUser, Set<String> pns) {
        if (pns == null || pns.isEmpty()) {
            return new ArrayList<Map<String, Object>>();
        }
        List<String> all = new ArrayList<String>(pns);
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        boolean batch = BnImportBatch.isEnabled(jdbc);
        for (int from = 0; from < all.size(); from += PN_CHUNK) {
            List<String> chunk = all.subList(from, Math.min(from + PN_CHUNK, all.size()));
            StringBuilder marks = new StringBuilder();
            for (int i = 0; i < chunk.size(); i++) {
                if (i > 0) {
                    marks.append(',');
                }
                marks.append('?');
            }
            String sql = baseSql.replace("WHERE UploadUser=? ORDER BY Id",
                    "WHERE UploadUser=? AND MaterialNo IN (" + marks + ") ORDER BY Id");
            List<Object> args = new ArrayList<Object>();
            args.add(globalUser);
            if (batch) {
                sql = sql.replaceFirst("WHERE UploadUser=\\?",
                        "WHERE UploadUser=? AND ImportBatchId = COALESCE("
                                + "(SELECT ActiveBatchId FROM dbo.BN_ImportActive WHERE UploadUser=?), 0)");
                args.add(globalUser);
            }
            args.addAll(chunk);
            out.addAll(jdbc.queryForList(sql, args.toArray()));
        }
        return out;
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

    private static List<Map<String, Object>> filterByScope(JdbcTemplate jdbc, String user,
                                                           List<Map<String, Object>> rows) {
        Set<String> scope = scopedPns(jdbc, user);
        if (scope.isEmpty()) {
            return new ArrayList<Map<String, Object>>();
        }
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> row : rows) {
            if (scope.contains(BnProdPlanDemandScope.pnKey(pnKey(row.get("MaterialNo"))))) {
                out.add(row);
            }
        }
        return out;
    }

    /** 本人 BOM 料号（只含直接 BOM，不含替代组扩展）。 */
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

    /**
     * 取数范围：BOM 直接料号 + 这些料号所在大替代组的全部成员。
     * 大替代组以全库统一 {@code @RD清洗统一} 为准。
     */
    static Set<String> scopedPns(JdbcTemplate jdbc, String user) {
        Set<String> bom = bomPns(jdbc, user);
        if (bom.isEmpty()) {
            return bom;
        }
        List<Map<String, Object>> rows;
        try {
            rows = BnAltGroupScope.queryForList(jdbc,
                    "SELECT BomMaterialNo, AltGroup FROM dbo.BN_AltGroup WHERE UploadUser=? "
                            + "AND BomMaterialNo IS NOT NULL AND AltGroup IS NOT NULL "
                            + "AND LTRIM(RTRIM(AltGroup))<>''");
        } catch (RuntimeException ex) {
            return bom;
        }
        Map<String, Set<String>> membersByGroup = new LinkedHashMap<String, Set<String>>();
        Set<String> hitGroups = new LinkedHashSet<String>();
        for (Map<String, Object> row : rows) {
            String pn = BnProdPlanDemandScope.pnKey(pnKey(row.get("BomMaterialNo")));
            String group = BnProdPlanDemandScope.pnKey(pnKey(row.get("AltGroup")));
            if (pn.isEmpty() || group.isEmpty()) {
                continue;
            }
            Set<String> members = membersByGroup.get(group);
            if (members == null) {
                members = new LinkedHashSet<String>();
                membersByGroup.put(group, members);
            }
            members.add(pn);
            if (bom.contains(pn)) {
                hitGroups.add(group);
            }
        }
        Set<String> out = new LinkedHashSet<String>(bom);
        for (String group : hitGroups) {
            Set<String> members = membersByGroup.get(group);
            if (members != null) {
                out.addAll(members);
            }
        }
        return out;
    }

    /** 按扩展料号集合查询，SQL 中用 {@code {PN_SCOPE}} 占位。 */
    static List<Map<String, Object>> queryByPns(JdbcTemplate jdbc, String sql, String pnColumn,
                                                Set<String> pns, Object... leadingArgs) {
        if (pns == null || pns.isEmpty()) {
            return new ArrayList<Map<String, Object>>();
        }
        List<String> all = new ArrayList<String>(pns);
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (int from = 0; from < all.size(); from += PN_CHUNK) {
            List<String> chunk = all.subList(from, Math.min(from + PN_CHUNK, all.size()));
            StringBuilder marks = new StringBuilder();
            for (int i = 0; i < chunk.size(); i++) {
                if (i > 0) {
                    marks.append(',');
                }
                marks.append('?');
            }
            String actual = sql.replace("{PN_SCOPE}", pnColumn + " IN (" + marks + ")");
            List<Object> args = new ArrayList<Object>();
            for (Object arg : leadingArgs) {
                args.add(arg);
            }
            args.addAll(chunk);
            out.addAll(jdbc.queryForList(actual, args.toArray()));
        }
        return out;
    }

    /** 删除本人名下不在扩展范围里的行，返回删除行数。 */
    static int deleteOutsideScope(JdbcTemplate jdbc, String table, String user, Set<String> scope) {
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbc,
                "SELECT Id, MaterialNo FROM dbo." + table + " WHERE UploadUser=?", user);
        List<Long> ids = new ArrayList<Long>();
        for (Map<String, Object> row : rows) {
            String pn = BnProdPlanDemandScope.pnKey(pnKey(row.get("MaterialNo")));
            if (!scope.contains(pn) && row.get("Id") instanceof Number) {
                ids.add(Long.valueOf(((Number) row.get("Id")).longValue()));
            }
        }
        int deleted = 0;
        for (int from = 0; from < ids.size(); from += PN_CHUNK) {
            List<Long> chunk = ids.subList(from, Math.min(from + PN_CHUNK, ids.size()));
            StringBuilder marks = new StringBuilder();
            for (int i = 0; i < chunk.size(); i++) {
                if (i > 0) {
                    marks.append(',');
                }
                marks.append('?');
            }
            List<Object> args = new ArrayList<Object>();
            args.add(user);
            args.addAll(chunk);
            deleted += jdbc.update("DELETE FROM dbo." + table + " WHERE UploadUser=? AND Id IN ("
                    + marks + ")", args.toArray());
        }
        return deleted;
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
