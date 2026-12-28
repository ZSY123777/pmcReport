package com.pva.bottleneck;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 库存/OPO 查询：只读公共 BN_Inventory（@库存统一），不按人筛。 */
@Service
public class BnInventoryQueryService {

    private static final int MAX_SIZE = 200;

    private final JdbcTemplate jdbc;

    public BnInventoryQueryService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Map<String, Object> status() {
        BnGlobalBnSync.ensureInventorySynced(jdbc);
        String user = BnInventoryScope.INVENTORY_UPLOAD_USER;
        Integer rows = jdbc.queryForObject(
                "SELECT COUNT(1) FROM dbo.BN_Inventory WHERE " + BnUserDataScope.userWhere(jdbc),
                Integer.class, BnUserDataScope.bindUser(jdbc, user));
        List<Map<String, Object>> plants = jdbc.queryForList(
                "SELECT DISTINCT Plant FROM dbo.BN_Inventory WHERE " + BnUserDataScope.userWhere(jdbc)
                        + " AND Plant IS NOT NULL AND LTRIM(RTRIM(Plant))<>'' ORDER BY Plant",
                BnUserDataScope.bindUser(jdbc, user));
        List<String> plantList = new ArrayList<String>();
        for (Map<String, Object> row : plants) {
            plantList.add(String.valueOf(row.get("Plant")).trim());
        }
        Map<String, Object> last = lastSync();
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("rows", rows == null ? 0 : rows);
        out.put("plants", plantList);
        out.put("lastSync", last);
        return out;
    }

    public Map<String, Object> query(String materialNo, String plant, String storageLocation,
                                     String keyword, int page, int size) {
        BnGlobalBnSync.ensureInventorySynced(jdbc);
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), MAX_SIZE);
        FilterSql filter = buildFilter(materialNo, plant, storageLocation, keyword);
        Integer total = jdbc.queryForObject(
                "SELECT COUNT(1) FROM dbo.BN_Inventory WHERE " + filter.where,
                Integer.class, filter.args.toArray());
        int offset = (safePage - 1) * safeSize;
        List<Object> pageArgs = new ArrayList<Object>(filter.args);
        pageArgs.add(offset);
        pageArgs.add(safeSize);
        List<Map<String, Object>> rows = jdbc.queryForList(
                INV_SELECT + " FROM dbo.BN_Inventory WHERE " + filter.where
                        + " ORDER BY MaterialNo, Plant, StorageLocation OFFSET ? ROWS FETCH NEXT ? ROWS ONLY",
                pageArgs.toArray());
        BnBomScopedGlobal.enrichInventoryRows(jdbc, rows);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("total", total == null ? 0 : total);
        out.put("page", safePage);
        out.put("size", safeSize);
        out.put("rows", rows);
        return out;
    }

    public List<Map<String, Object>> listForExport(String materialNo, String plant, String storageLocation,
                                                   String keyword) {
        BnGlobalBnSync.ensureInventorySynced(jdbc);
        FilterSql filter = buildFilter(materialNo, plant, storageLocation, keyword);
        List<Map<String, Object>> rows = jdbc.queryForList(
                INV_SELECT + " FROM dbo.BN_Inventory WHERE " + filter.where
                        + " ORDER BY MaterialNo, Plant, StorageLocation",
                filter.args.toArray());
        BnBomScopedGlobal.enrichInventoryRows(jdbc, rows);
        return rows;
    }

    private FilterSql buildFilter(String materialNo, String plant, String storageLocation, String keyword) {
        String user = BnInventoryScope.INVENTORY_UPLOAD_USER;
        StringBuilder where = new StringBuilder(BnUserDataScope.userWhere(jdbc));
        List<Object> args = new ArrayList<Object>();
        for (Object a : BnUserDataScope.bindUser(jdbc, user)) {
            args.add(a);
        }
        BnMaterialNoFilter.apply(where, args, materialNo);
        addEq(where, args, "Plant", plant);
        addLike(where, args, "StorageLocation", storageLocation);
        if (keyword != null && !keyword.trim().isEmpty()) {
            where.append(" AND (MaterialDesc LIKE ? OR ModelName LIKE ? OR StorageDesc LIKE ?)");
            String like = "%" + keyword.trim() + "%";
            args.add(like);
            args.add(like);
            args.add(like);
        }
        return new FilterSql(where.toString(), args);
    }

    private static final String INV_SELECT =
            "SELECT Plant, MaterialNo, MaterialRev, MaterialDesc, ModelName, StorageLocation, StorageDesc, "
                    + "MesQcStock, StockQty, ReservedQty, StockTotal, ExternalOrder, PrPoInReview, RdOpr, "
                    + "PoInExecution, UnitPrice, ShippedQty, InTransitQty, SoOpen, LineSide, Site, OpoTotal, AuxKey";

    private static final class FilterSql {
        final String where;
        final List<Object> args;

        FilterSql(String where, List<Object> args) {
            this.where = where;
            this.args = args;
        }
    }

    private Map<String, Object> lastSync() {
        List<Map<String, Object>> logs = jdbc.queryForList(
                "SELECT TOP 1 UploadTime, ImportedRows FROM dbo.BN_UploadLog "
                        + "WHERE UploadUser=? AND SheetName=? ORDER BY UploadTime DESC",
                BnInventoryScope.INVENTORY_UPLOAD_USER, BnSheetNames.INVENTORY);
        return logs.isEmpty() ? new LinkedHashMap<String, Object>() : logs.get(0);
    }

    private static void addLike(StringBuilder where, List<Object> args, String col, String value) {
        if (value == null || value.trim().isEmpty()) {
            return;
        }
        where.append(" AND ").append(col).append(" LIKE ?");
        args.add("%" + value.trim() + "%");
    }

    private static void addEq(StringBuilder where, List<Object> args, String col, String value) {
        if (value == null || value.trim().isEmpty()) {
            return;
        }
        where.append(" AND ").append(col).append("=?");
        args.add(value.trim());
    }
}
