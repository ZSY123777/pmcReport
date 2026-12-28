package com.pva.bottleneck;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.sql.Types;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 瓶颈导入后自动补齐库存数据：用户不上传「库存数据」Sheet 时，
 * 用 SAP 库存总表 {@code SAP_INVENTORY} 最新版本，按本人 BOM 料号补齐 {@code BN_Inventory}。
 * 保留全部工厂（瓶颈 M2000/M1000/M5000 分厂列按工厂取数）。
 */
public final class BnInventoryAutoFill {

    private static final Logger log = LoggerFactory.getLogger(BnInventoryAutoFill.class);

    private static final int NV = java.sql.Types.NVARCHAR;
    private static final int DEC = java.sql.Types.DECIMAL;

    private static final String[] COLUMNS = {
            "Plant", "MaterialNo", "MaterialRev", "MaterialDesc", "ModelName", "StorageLocation",
            "StorageDesc", "MesQcStock", "StockQty", "ReservedQty", "StockTotal", "ExternalOrder",
            "PrPoInReview", "RdOpr", "PoInExecution", "UnitPrice", "ShippedQty", "InTransitQty", "SoOpen",
            "UploadUser"};

    private static final int[] TYPES = BnBulkInserter.mix(
            NV, NV, NV, NV, NV, NV, NV,
            DEC, DEC, DEC, DEC, DEC, DEC, DEC, DEC, DEC, DEC, DEC, DEC, NV);

    /** 缺失料号提示上限，避免日志刷屏。 */
    private static final int MAX_MISSING_LOG = 30;

    private BnInventoryAutoFill() {
    }

    /**
     * 按本人 BOM 料号从库存总表补齐 BN_Inventory。
     *
     * @param batchImport 批次导入开启时旧批次会被清理，须补全全部 BOM 料号；
     *                    非批次模式旧数据保留，只补缺失料号。
     * @return 补齐行数；0 表示无需补齐（无总表 / 无 BOM / 无缺失）
     */
    public static int fillMissing(JdbcTemplate jdbc, String user, long batchId, boolean batchImport) {
        String latest = latestVersion(jdbc);
        if (latest == null || latest.trim().isEmpty()) {
            log.info("库存自动补齐跳过：SAP_INVENTORY 无数据 user={}", user);
            return 0;
        }
        Set<String> bomPns = bomPns(jdbc, user);
        if (bomPns.isEmpty()) {
            return 0;
        }
        Set<String> owned = batchImport ? new LinkedHashSet<String>() : ownedPns(jdbc, user);
        int pruned = pruneNonBom(jdbc, user);
        if (pruned > 0) {
            log.info("库存自动补齐：清理非 BOM 料号旧行 {} 条 user={}", pruned, user);
            owned = batchImport ? owned : ownedPns(jdbc, user);
        }
        List<Map<String, Object>> rows = globalRows(jdbc, latest, user);
        if (rows.isEmpty()) {
            log.info("库存自动补齐：总表 {} 版无本人 BOM 命中行 user={} bomPns={}", latest, user, bomPns.size());
            return 0;
        }
        BnBulkInserter bulk = BnImportBatch.bulk(jdbc, "BN_Inventory", COLUMNS, TYPES, batchId);
        Set<String> filled = new LinkedHashSet<String>();
        for (Map<String, Object> row : rows) {
            String pn = pnKey(row.get("MaterialNo"));
            if (pn.isEmpty() || owned.contains(pn)) {
                continue;
            }
            // SAP 导出里无任何库存数据的行不落库（空白行没有信息量，缺料按无行=0 处理）
            if (allStockNull(row)) {
                continue;
            }
            bulk.add(
                    nv(row.get("Plant")),
                    nv(row.get("MaterialNo")),
                    nv(row.get("MaterialRev")),
                    nv(row.get("MaterialDesc")),
                    nv(row.get("ModelName")),
                    nv(row.get("StorageLocation")),
                    nv(row.get("StorageDesc")),
                    dec(row.get("MesQcStock")),
                    dec(row.get("StockQty")),
                    dec(row.get("ReservedQty")),
                    dec(row.get("StockTotal")),
                    dec(row.get("ExternalOrder")),
                    dec(row.get("PrPoInReview")),
                    dec(row.get("RdOpr")),
                    dec(row.get("PoInExecution")),
                    dec(row.get("UnitPrice")),
                    dec(row.get("ShippedQty")),
                    dec(row.get("InTransitQty")),
                    dec(row.get("SoOpen")),
                    user);
            filled.add(pn);
        }
        bulk.finish();
        Set<String> missing = new LinkedHashSet<String>(bomPns);
        missing.removeAll(filled);
        missing.removeAll(owned);
        if (!missing.isEmpty()) {
            log.warn("库存自动补齐后仍缺失 {} 个料号（总表 {} 版无此料号）：{}",
                    missing.size(), latest, head(missing));
        }
        log.info("库存自动补齐 user={} version={} rows={} pns={} missing={}",
                user, latest, filled.size(), bomPns.size(), missing.size());
        return filled.size();
    }

    private static String latestVersion(JdbcTemplate jdbc) {
        try {
            return jdbc.queryForObject(
                    "SELECT MAX(VersionNo) FROM dbo.SAP_INVENTORY", String.class);
        } catch (Exception ex) {
            log.warn("库存自动补齐：SAP_INVENTORY 不可用：{}", ex.getMessage());
            return null;
        }
    }

    /** 删除本人名下不在 BOM 里的旧行（历史全量上传遗留），返回删除行数。 */
    private static int pruneNonBom(JdbcTemplate jdbc, String user) {
        return jdbc.update(
                "DELETE FROM dbo.BN_Inventory WHERE UploadUser=? AND NOT EXISTS ("
                        + "SELECT 1 FROM dbo.BN_BomList b WHERE b.UploadUser=? "
                        + "AND LTRIM(RTRIM(b.MaterialNo))=LTRIM(RTRIM(dbo.BN_Inventory.MaterialNo)))", user, user);
    }

    private static Set<String> bomPns(JdbcTemplate jdbc, String user) {        List<Map<String, Object>> rows = jdbc.queryForList(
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
                "SELECT LTRIM(RTRIM(MaterialNo)) AS Pn FROM dbo.BN_Inventory WHERE UploadUser=?",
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

    /** 总表中命中本人 BOM 的行（含全部工厂、全部库位行）。 */
    private static List<Map<String, Object>> globalRows(JdbcTemplate jdbc, String version, String user) {
        return jdbc.queryForList(
                "SELECT i.Plant, i.MaterialNo, i.MaterialRev, i.MaterialDesc, i.ModelName, i.StorageLocation, "
                        + "i.StorageDesc, i.MesQcStock, i.StockQty, i.ReservedQty, i.StockTotal, i.ExternalOrder, "
                        + "i.PrPoInReview, i.RdOpr, i.PoInExecution, i.UnitPrice, i.ShippedQty, i.InTransitQty, "
                        + "i.SoOpen "
                        + "FROM dbo.SAP_INVENTORY i WITH (NOLOCK) "
                        + "WHERE i.VersionNo=? AND i.MaterialNo IS NOT NULL AND LTRIM(RTRIM(i.MaterialNo))<>'' "
                        + "AND EXISTS (SELECT 1 FROM dbo.BN_BomList b WHERE b.UploadUser=? "
                        + "AND LTRIM(RTRIM(b.MaterialNo))=LTRIM(RTRIM(i.MaterialNo)))",
                version, user);
    }

    /** 该行是否所有库存/需求列都为空（SAP 导出常见：料号在但完全无库存）。 */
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

    private static String pnKey(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static String nv(Object value) {
        String s = pnKey(value);
        return s.isEmpty() ? null : s;
    }

    private static BigDecimal dec(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof BigDecimal) {
            return (BigDecimal) value;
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
