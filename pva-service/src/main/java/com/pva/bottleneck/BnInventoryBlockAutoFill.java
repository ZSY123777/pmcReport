package com.pva.bottleneck;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 瓶颈导入后自动补齐库存禁用：用户不上传「库存禁用」Sheet 时，
 * 用全局统一表（{@link BnAltGroupScope#GLOBAL_UPLOAD_USER} 下的 BN_InventoryBlock）
 * 按本人 BOM 料号补齐到自己名下。
 */
public final class BnInventoryBlockAutoFill {

    private static final Logger log = LoggerFactory.getLogger(BnInventoryBlockAutoFill.class);

    private static final String SELECT_COLS =
            "Plant,StockInTime,MaterialNo,MaterialRev,Barcode,StorageLocation,ShortDesc,Qty,"
                    + "VendorCode,VendorName,BatchNo,IncomingDate,StrLocation,ValidityDate,OriginalFactory,"
                    + "OriginalFactoryName,MfrPn,MaterialMpn,IsBlocked";

    /** 缺失料号提示上限，避免日志刷屏。 */
    private static final int MAX_MISSING_LOG = 30;

    private BnInventoryBlockAutoFill() {
    }

    public static int fillMissing(JdbcTemplate jdbc, String user, long batchId, boolean batchImport) {
        Set<String> bomPns = bomPns(jdbc, user);
        if (bomPns.isEmpty()) {
            return 0;
        }
        Set<String> owned = batchImport ? new LinkedHashSet<String>() : ownedPns(jdbc, user);
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbc,
                "SELECT " + SELECT_COLS + " FROM dbo.BN_InventoryBlock WHERE UploadUser=? ORDER BY Id",
                BnInventoryBlockScope.INVENTORY_BLOCK_UPLOAD_USER);
        if (rows.isEmpty()) {
            log.info("库存禁用自动补齐：全局表为空 user={} bomPns={}", user, bomPns.size());
            return 0;
        }
        boolean batchImportEnabled = BnImportBatch.isEnabled(jdbc);
        String[] columns = (SELECT_COLS + ",UploadUser").split(",");
        BnBulkInserter bulk = batchImportEnabled
                ? BnImportBatch.bulk(jdbc, "BN_InventoryBlock", columns,
                        types(columns.length), batchId)
                : new BnBulkInserter(jdbc, "BN_InventoryBlock", columns, types(columns.length));
        Set<String> filled = new LinkedHashSet<String>();
        int count = 0;
        for (Map<String, Object> row : rows) {
            String pn = pnKey(row.get("MaterialNo"));
            // 只带本人 BOM 里的料号；其余（含历史遗留）由 pruneNonBom 清掉
            if (pn.isEmpty() || owned.contains(pn) || !bomPns.contains(pn)) {
                continue;
            }
            bulk.add(row.get("Plant"), row.get("StockInTime"), row.get("MaterialNo"), row.get("MaterialRev"),
                    row.get("Barcode"), row.get("StorageLocation"), row.get("ShortDesc"), row.get("Qty"),
                    row.get("VendorCode"), row.get("VendorName"), row.get("BatchNo"), row.get("IncomingDate"),
                    row.get("StrLocation"), row.get("ValidityDate"), row.get("OriginalFactory"),
                    row.get("OriginalFactoryName"), row.get("MfrPn"), row.get("MaterialMpn"),
                    row.get("IsBlocked"), user);
            filled.add(pn);
            count++;
        }
        bulk.finish();
        int pruned = pruneNonBom(jdbc, user);
        if (pruned > 0) {
            log.info("库存禁用自动补齐：清理非 BOM 料号旧行 {} 条 user={}", pruned, user);
        }
        Set<String> missing = new LinkedHashSet<String>(bomPns);
        missing.removeAll(filled);
        missing.removeAll(owned);
        if (!missing.isEmpty()) {
            log.warn("库存禁用自动补齐后仍缺失 {} 个料号（全局表无此料号）：{}", missing.size(), head(missing));
        }
        log.info("库存禁用自动补齐 user={} rows={} pns={} missing={}", user, count, bomPns.size(), missing.size());
        return count;
    }

    private static int[] types(int withUser) {
        int[] t = new int[withUser];
        for (int i = 0; i < withUser; i++) {
            // Qty（第 8 列，0 基下标 7）为 DECIMAL，其余 NVARCHAR
            t[i] = i == 7 ? java.sql.Types.DECIMAL : java.sql.Types.NVARCHAR;
        }
        return t;
    }

    /** 删除本人名下不在 BOM 里的旧行（历史遗留），返回删除行数。 */
    private static int pruneNonBom(JdbcTemplate jdbc, String user) {
        return jdbc.update(
                "DELETE FROM dbo.BN_InventoryBlock WHERE UploadUser=? AND NOT EXISTS ("
                        + "SELECT 1 FROM dbo.BN_BomList b WHERE b.UploadUser=? "
                        + "AND LTRIM(RTRIM(b.MaterialNo))=LTRIM(RTRIM(dbo.BN_InventoryBlock.MaterialNo)))", user, user);
    }

    private static Set<String> bomPns(JdbcTemplate jdbc, String user) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT DISTINCT LTRIM(RTRIM(MaterialNo)) AS Pn FROM dbo.BN_BomList "
                        + "WHERE UploadUser=? AND MaterialNo IS NOT NULL AND LTRIM(RTRIM(MaterialNo))<>''",
                user);
        Set<String> out = new LinkedHashSet<String>();
        for (Map<String, Object> row : rows) {
            String pn = pnKey(row.get("Pn"));
            if (!pn.isEmpty()) {
                out.add(pn);
            }
        }
        return out;
    }

    private static Set<String> ownedPns(JdbcTemplate jdbc, String user) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT LTRIM(RTRIM(MaterialNo)) AS Pn FROM dbo.BN_InventoryBlock WHERE UploadUser=?", user);
        Set<String> out = new LinkedHashSet<String>();
        for (Map<String, Object> row : rows) {
            String pn = pnKey(row.get("Pn"));
            if (!pn.isEmpty()) {
                out.add(pn);
            }
        }
        return out;
    }

    private static String pnKey(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static List<String> head(Set<String> values) {
        List<String> out = new ArrayList<String>();
        for (String v : values) {
            out.add(v);
            if (out.size() >= MAX_MISSING_LOG) {
                out.add("…");
                break;
            }
        }
        return out;
    }
}
