package com.pva.bottleneck;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 物料主数据查询：只读公共 BN_MaterialMaster（@主数据统一），不按人筛。 */
@Service
public class BnMaterialMasterQueryService {

    private static final int MAX_SIZE = 200;

    private final JdbcTemplate jdbc;

    public BnMaterialMasterQueryService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Map<String, Object> status() {
        BnGlobalBnSync.ensureMaterialMasterSynced(jdbc);
        String user = BnMaterialMasterScope.MATERIAL_MASTER_UPLOAD_USER;
        Integer rows = jdbc.queryForObject(
                "SELECT COUNT(1) FROM dbo.BN_MaterialMaster WHERE " + BnUserDataScope.userWhere(jdbc),
                Integer.class, BnUserDataScope.bindUser(jdbc, user));
        List<Map<String, Object>> groups = jdbc.queryForList(
                "SELECT DISTINCT MaterialGroup FROM dbo.BN_MaterialMaster WHERE " + BnUserDataScope.userWhere(jdbc)
                        + " AND MaterialGroup IS NOT NULL AND LTRIM(RTRIM(MaterialGroup))<>'' ORDER BY MaterialGroup",
                BnUserDataScope.bindUser(jdbc, user));
        List<String> groupList = new ArrayList<String>();
        for (Map<String, Object> row : groups) {
            groupList.add(String.valueOf(row.get("MaterialGroup")).trim());
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("rows", rows == null ? 0 : rows);
        out.put("groups", groupList);
        out.put("lastSync", lastSync());
        return out;
    }

    public Map<String, Object> query(String materialNo, String materialGroup, String purchaseGroup,
                                     String keyword, int page, int size) {
        BnGlobalBnSync.ensureMaterialMasterSynced(jdbc);
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), MAX_SIZE);
        FilterSql filter = buildFilter(materialNo, materialGroup, purchaseGroup, keyword);
        Integer total = jdbc.queryForObject(
                "SELECT COUNT(1) FROM dbo.BN_MaterialMaster WHERE " + filter.where,
                Integer.class, filter.args.toArray());
        int offset = (safePage - 1) * safeSize;
        List<Object> pageArgs = new ArrayList<Object>(filter.args);
        pageArgs.add(offset);
        pageArgs.add(safeSize);
        List<Map<String, Object>> rows = jdbc.queryForList(
                MAT_SELECT + " FROM dbo.BN_MaterialMaster WHERE " + filter.where
                        + " ORDER BY MaterialNo OFFSET ? ROWS FETCH NEXT ? ROWS ONLY",
                pageArgs.toArray());
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("total", total == null ? 0 : total);
        out.put("page", safePage);
        out.put("size", safeSize);
        out.put("rows", rows);
        return out;
    }

    public List<Map<String, Object>> listForExport(String materialNo, String materialGroup, String purchaseGroup,
                                                   String keyword) {
        BnGlobalBnSync.ensureMaterialMasterSynced(jdbc);
        FilterSql filter = buildFilter(materialNo, materialGroup, purchaseGroup, keyword);
        return jdbc.queryForList(
                MAT_SELECT + " FROM dbo.BN_MaterialMaster WHERE " + filter.where + " ORDER BY MaterialNo",
                filter.args.toArray());
    }

    private FilterSql buildFilter(String materialNo, String materialGroup, String purchaseGroup, String keyword) {
        String user = BnMaterialMasterScope.MATERIAL_MASTER_UPLOAD_USER;
        StringBuilder where = new StringBuilder(BnUserDataScope.userWhere(jdbc));
        List<Object> args = new ArrayList<Object>();
        for (Object a : BnUserDataScope.bindUser(jdbc, user)) {
            args.add(a);
        }
        BnMaterialNoFilter.apply(where, args, materialNo);
        addEq(where, args, "MaterialGroup", materialGroup);
        addLike(where, args, "PurchaseGroupDesc", purchaseGroup);
        if (keyword != null && !keyword.trim().isEmpty()) {
            where.append(" AND (MaterialDesc LIKE ? OR Manufacturer LIKE ? OR CategoryL1 LIKE ?"
                    + " OR CategoryL2 LIKE ? OR CategoryL3 LIKE ? OR MrpControllerName LIKE ?)");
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

    private static final String MAT_SELECT =
            "SELECT CreateDate, MaterialNo, MaterialRev, MaterialDesc, PurchaseGroupDesc, MrpControllerName, "
                    + "Manufacturer, BaseUnit, EvalScope, MinOrderQty, MinPackQty, DeliveryDays, ReceiptProcessDays, "
                    + "MaterialGroup, CategoryL1, CategoryL2, CategoryL3, MaterialAttrDesc, AssemblyScrapRate, "
                    + "InHouseMake, PlantStatus, PriceControl, LeadTimeDays";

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
                BnMaterialMasterScope.MATERIAL_MASTER_UPLOAD_USER, BnSheetNames.MATERIAL_MASTER);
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
