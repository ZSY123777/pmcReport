package com.pva.bottleneck;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 库存禁用查询：只读公共 BN_InventoryBlock（@库存禁用统一），不按人筛。 */
@Service
public class BnInventoryBlockQueryService {

    private static final int MAX_SIZE = 200;
    private static final String BLOCK_SELECT =
            "SELECT Plant, StockInTime, MaterialNo, MaterialRev, Barcode, StorageLocation, ShortDesc, Qty, "
                    + "VendorCode, VendorName, BatchNo, IncomingDate, StrLocation, ValidityDate, OriginalFactory, "
                    + "OriginalFactoryName, MfrPn, MaterialMpn, IsBlocked";

    private final JdbcTemplate jdbc;

    public BnInventoryBlockQueryService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Map<String, Object> query(String materialNo, String plant, String storageLocation,
                                     String keyword, int page, int size) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), MAX_SIZE);
        FilterSql filter = buildFilter(materialNo, plant, storageLocation, keyword);
        Integer total = jdbc.queryForObject(
                "SELECT COUNT(1) FROM dbo.BN_InventoryBlock WHERE " + filter.where,
                Integer.class, filter.args.toArray());
        int offset = (safePage - 1) * safeSize;
        List<Object> pageArgs = new ArrayList<Object>(filter.args);
        pageArgs.add(offset);
        pageArgs.add(safeSize);
        List<Map<String, Object>> rows = jdbc.queryForList(
                BLOCK_SELECT + " FROM dbo.BN_InventoryBlock WHERE " + filter.where
                        + " ORDER BY MaterialNo, Plant, StorageLocation OFFSET ? ROWS FETCH NEXT ? ROWS ONLY",
                pageArgs.toArray());
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("total", total == null ? 0 : total);
        out.put("page", safePage);
        out.put("size", safeSize);
        out.put("rows", rows);
        out.put("plants", plants());
        return out;
    }

    public List<Map<String, Object>> listForExport(String materialNo, String plant, String storageLocation,
                                                   String keyword) {
        FilterSql filter = buildFilter(materialNo, plant, storageLocation, keyword);
        return jdbc.queryForList(
                BLOCK_SELECT + " FROM dbo.BN_InventoryBlock WHERE " + filter.where
                        + " ORDER BY MaterialNo, Plant, StorageLocation",
                filter.args.toArray());
    }

    public List<String> plants() {
        FilterSql scope = scopeFilter();
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT DISTINCT Plant FROM dbo.BN_InventoryBlock WHERE " + scope.where
                        + " AND Plant IS NOT NULL AND LTRIM(RTRIM(Plant))<>'' ORDER BY Plant",
                scope.args.toArray());
        List<String> plants = new ArrayList<String>();
        for (Map<String, Object> row : rows) {
            plants.add(String.valueOf(row.get("Plant")).trim());
        }
        return plants;
    }

    private FilterSql buildFilter(String materialNo, String plant, String storageLocation, String keyword) {
        FilterSql scope = scopeFilter();
        StringBuilder where = new StringBuilder(scope.where);
        List<Object> args = new ArrayList<Object>(scope.args);
        BnMaterialNoFilter.apply(where, args, materialNo);
        addEq(where, args, "Plant", plant);
        addLike(where, args, "StorageLocation", storageLocation);
        if (keyword != null && !keyword.trim().isEmpty()) {
            where.append(" AND (ShortDesc LIKE ? OR VendorName LIKE ? OR Barcode LIKE ? OR BatchNo LIKE ?"
                    + " OR OriginalFactoryName LIKE ? OR MfrPn LIKE ?)");
            String like = "%" + keyword.trim() + "%";
            args.add(like);
            args.add(like);
            args.add(like);
            args.add(like);
            args.add(like);
            args.add(like);
        }
        return new FilterSql(where.toString(), args);
    }

    private FilterSql scopeFilter() {
        String user = BnInventoryBlockScope.INVENTORY_BLOCK_UPLOAD_USER;
        String where = BnUserDataScope.userWhere(jdbc);
        List<Object> args = new ArrayList<Object>();
        for (Object a : BnUserDataScope.bindUser(jdbc, user)) {
            args.add(a);
        }
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(1) FROM dbo.BN_InventoryBlock WHERE " + where,
                Integer.class, args.toArray());
        if (n != null && n > 0) {
            return new FilterSql(where, args);
        }
        if (!BnImportBatch.isEnabled(jdbc)) {
            return new FilterSql("UploadUser=?", singleton(user));
        }
        Long batch = jdbc.queryForObject(
                "SELECT MAX(ImportBatchId) FROM dbo.BN_InventoryBlock WHERE UploadUser=?",
                Long.class, user);
        List<Object> fallback = new ArrayList<Object>();
        fallback.add(user);
        fallback.add(batch == null ? 0L : batch);
        return new FilterSql("UploadUser=? AND ImportBatchId=?", fallback);
    }

    private static List<Object> singleton(String user) {
        List<Object> args = new ArrayList<Object>();
        args.add(user);
        return args;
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

    private static final class FilterSql {
        final String where;
        final List<Object> args;

        FilterSql(String where, List<Object> args) {
            this.where = where;
            this.args = args;
        }
    }
}
