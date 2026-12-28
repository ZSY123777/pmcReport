package com.pva.bottleneck;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.sql.Types;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 瓶颈导入后自动补齐物料主数据：用户不上传「物料主数据」Sheet 时，
 * 用主数据总表 {@code SAP_MAINMATERIAL} 最新版本，按本人 BOM 料号补齐 {@code BN_MaterialMaster}。
 * 总表由「原始表上传/共享目录自动抓取」统一维护一份；各人只带自己 BOM 用到的料号。
 */
public final class BnMaterialMasterAutoFill {

    private static final Logger log = LoggerFactory.getLogger(BnMaterialMasterAutoFill.class);

    private static final String[] COLUMNS = {
            "CreateDate", "MaterialNo", "MaterialRev", "MaterialDesc", "PurchaseGroupDesc",
            "MrpControllerName", "Manufacturer", "BaseUnit", "EvalScope", "MinOrderQty", "MinPackQty",
            "DeliveryDays", "ReceiptProcessDays", "MaterialGroup", "CategoryL1", "CategoryL2", "CategoryL3",
            "MaterialAttrDesc", "AssemblyScrapRate", "InHouseMake", "PlantStatus", "PriceControl",
            "LeadTimeDays", "UploadUser"};

    /** 与 BottleneckDetailImporter#importMaterialMaster 同一列型。 */
    private static final int[] TYPES = BnBulkInserter.mix(
            Types.NVARCHAR, Types.NVARCHAR, Types.NVARCHAR, Types.NVARCHAR, Types.NVARCHAR,
            Types.NVARCHAR, Types.NVARCHAR, Types.NVARCHAR, Types.NVARCHAR, Types.DECIMAL, Types.DECIMAL,
            Types.INTEGER, Types.INTEGER, Types.NVARCHAR, Types.NVARCHAR, Types.NVARCHAR, Types.NVARCHAR,
            Types.NVARCHAR, Types.DECIMAL, Types.NVARCHAR, Types.NVARCHAR, Types.NVARCHAR,
            Types.INTEGER, Types.NVARCHAR);

    /** 总表缺失料号提示上限，避免日志刷屏。 */
    private static final int MAX_MISSING_LOG = 30;

    private BnMaterialMasterAutoFill() {
    }

    /**
     * 按本人 BOM 料号从主数据总表补齐 BN_MaterialMaster。
     *
     * @param batchImport 批次导入开启时旧批次会被清理，须补全全部 BOM 料号；
     *                    非批次模式旧数据保留，只补缺失料号。
     * @return 补齐行数；0 表示无需补齐（无总表 / 无 BOM / 无缺失）
     */
    public static int fillMissing(JdbcTemplate jdbc, String user, long batchId, boolean batchImport) {
        String latest = latestVersion(jdbc);
        if (latest == null || latest.trim().isEmpty()) {
            log.info("物料主数据自动补齐跳过：SAP_MAINMATERIAL 无数据 user={}", user);
            return 0;
        }
        Set<String> bomPns = bomPns(jdbc, user);
        if (bomPns.isEmpty()) {
            return 0;
        }
        Set<String> owned = batchImport ? new LinkedHashSet<String>() : ownedPns(jdbc, user);
        int pruned = pruneNonBom(jdbc, user);
        if (pruned > 0) {
            log.info("物料主数据自动补齐：清理非 BOM 料号旧行 {} 条 user={}", pruned, user);
            owned = batchImport ? owned : ownedPns(jdbc, user);
        }
        List<Map<String, Object>> rows = globalRows(jdbc, latest, user);
        if (rows.isEmpty()) {
            log.info("物料主数据自动补齐：总表 {} 版无本人 BOM 命中行 user={} bomPns={}", latest, user, bomPns.size());
            return 0;
        }
        BnBulkInserter bulk = BnImportBatch.bulk(jdbc, "BN_MaterialMaster", COLUMNS, TYPES, batchId);
        Set<String> filled = new LinkedHashSet<String>();
        for (Map<String, Object> row : rows) {
            String pn = pnKey(row.get("MaterialNo"));
            if (pn.isEmpty() || filled.contains(pn) || owned.contains(pn)) {
                continue;
            }
            BigDecimal delivery = dec(row.get("DeliveryLeadTime"));
            BigDecimal receipt = dec(row.get("GrProcessingTime"));
            Integer leadTime = delivery == null && receipt == null
                    ? null : Integer.valueOf((delivery == null ? BigDecimal.ZERO : delivery)
                        .add(receipt == null ? BigDecimal.ZERO : receipt).intValue());
            bulk.add(
                    nv(row.get("CreateDate")),
                    nv(row.get("MaterialNo")),
                    nv(row.get("MaterialRevision")),
                    nv(row.get("MaterialDesc")),
                    nv(row.get("PurchaseGroupDesc")),
                    nv(row.get("MrpControllerName")),
                    nv(row.get("Manufacturer")),
                    nv(row.get("BaseUnit")),
                    nv(row.get("ValuationArea")),
                    dec(row.get("MinOrderQty")),
                    dec(row.get("MinPackQty")),
                    intVal(delivery),
                    intVal(receipt),
                    nv(row.get("MaterialGroup1")),
                    nv(row.get("CategoryL1")),
                    nv(row.get("CategoryL2")),
                    nv(row.get("CategoryL3")),
                    nv(row.get("MaterialAttrDesc")),
                    dec(row.get("AssemblyScrapRate")),
                    nv(row.get("InHouseProd")),
                    nv(row.get("PlantStatus")),
                    nv(row.get("PriceControl")),
                    leadTime,
                    user);
            filled.add(pn);
        }
        bulk.finish();
        Set<String> missing = new LinkedHashSet<String>(bomPns);
        missing.removeAll(filled);
        missing.removeAll(owned);
        if (!missing.isEmpty()) {
            log.warn("物料主数据自动补齐后仍缺失 {} 个料号（总表 {} 版无此料号）：{}",
                    missing.size(), latest, head(missing));
        }
        log.info("物料主数据自动补齐 user={} version={} filled={} bomPns={} missing={}",
                user, latest, filled.size(), bomPns.size(), missing.size());
        return filled.size();
    }

    /** 删除本人名下不在 BOM 里的旧行（历史全量上传遗留），返回删除行数。 */
    private static int pruneNonBom(JdbcTemplate jdbc, String user) {
        return jdbc.update(
                "DELETE FROM dbo.BN_MaterialMaster WHERE UploadUser=? AND NOT EXISTS ("
                        + "SELECT 1 FROM dbo.BN_BomList b WHERE b.UploadUser=? "
                        + "AND LTRIM(RTRIM(b.MaterialNo))=LTRIM(RTRIM(dbo.BN_MaterialMaster.MaterialNo)))", user, user);
    }

    private static String latestVersion(JdbcTemplate jdbc) {
        try {
            return jdbc.queryForObject(
                    "SELECT MAX(VersionNo) FROM dbo.SAP_MAINMATERIAL", String.class);
        } catch (Exception ex) {
            log.warn("物料主数据自动补齐：SAP_MAINMATERIAL 不可用：{}", ex.getMessage());
            return null;
        }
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
                "SELECT LTRIM(RTRIM(MaterialNo)) AS Pn FROM dbo.BN_MaterialMaster WHERE UploadUser=?",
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

    /** 总表中命中本人 BOM 的行（总表只存 1000 工厂，每料号一行）。 */
    private static List<Map<String, Object>> globalRows(JdbcTemplate jdbc, String version, String user) {
        return jdbc.queryForList(
                "SELECT m.CreateDate, m.MaterialNo, m.MaterialRevision, m.MaterialDesc, m.PurchaseGroupDesc, "
                        + "m.MrpControllerName, m.Manufacturer, m.BaseUnit, m.ValuationArea, m.MinOrderQty, "
                        + "m.MinPackQty, m.DeliveryLeadTime, m.GrProcessingTime, m.MaterialGroup1, "
                        + "m.CategoryL1, m.CategoryL2, m.CategoryL3, m.MaterialAttrDesc, m.AssemblyScrapRate, "
                        + "m.InHouseProd, m.PlantStatus, m.PriceControl "
                        + "FROM dbo.SAP_MAINMATERIAL m WITH (NOLOCK) "
                        + "WHERE m.VersionNo=? AND m.MaterialNo IS NOT NULL AND LTRIM(RTRIM(m.MaterialNo))<>'' "
                        + "AND EXISTS (SELECT 1 FROM dbo.BN_BomList b WHERE b.UploadUser=? "
                        + "AND LTRIM(RTRIM(b.MaterialNo))=LTRIM(RTRIM(m.MaterialNo)))",
                version, user);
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

    private static Integer intVal(Object value) {
        BigDecimal d = dec(value);
        return d == null ? null : Integer.valueOf(d.intValue());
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
