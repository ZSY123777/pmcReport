package com.pva.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Service;

import com.microsoft.sqlserver.jdbc.SQLServerBulkCopy;
import com.microsoft.sqlserver.jdbc.SQLServerBulkCopyOptions;
import com.microsoft.sqlserver.jdbc.SQLServerConnection;
import com.pva.excel.CellValues;
import com.pva.excel.PvaBulkData;
import com.pva.excel.PvaStockKind;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Types;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 库存消耗 / 归属 / 处理建议。判定口径不变，只是先对当月 BOM 清册和 EVB BOM，没有再查上月。
 * 归属：①BOM 清册→BOM内；②EVB BOM→EVB；③上月；④清册已加载仍没有→BOM外。成品/半成品不按 BOM 改归属。
 * 处理建议：①已在当月 BOM/EVB→继续使用；②否则上月；③仍没有则空着。
 * 消耗规则：
 * ①半成品/成品仍只依上月，对不上不处理；
 * ②原材料在当月 BOM 清册：BOM 6 个月总需求 + EVB Total vs 库存加和，≥ 正常，否则缓慢；
 * ③原材料只在 EVB：只比 EVB Total vs 库存加和；
 * ④原材料两边都没有：用上月消耗规则；上月也没有→无法消耗。
 * 上期消耗规则落在最后一列，仅供对照。手工改过（ConsumeManual）的不覆盖。
 */
@Service
public class PvaInventoryRuleService {

    private static final Logger log = LoggerFactory.getLogger(PvaInventoryRuleService.class);
    private static final DateTimeFormatter VERSION_FMT = DateTimeFormatter.ofPattern("yyyyMM");
    private static final int MATERIAL_IN_BATCH = 400;
    static final String BELONG_BOM = "BOM内";
    static final String BELONG_EVB = "EVB";
    static final String BELONG_OUT = "BOM外";
    static final String RULE_NORMAL = "正常消耗";
    static final String RULE_SLOW = "缓慢消耗";
    static final String RULE_NONE = "无法消耗";
    static final String ADVICE_KEEP = "继续使用";

    private final JdbcTemplate jdbcTemplate;

    public PvaInventoryRuleService(@Qualifier("jdbcTemplate") JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void apply(List<Map<String, Object>> rows, String versionNo, boolean persist) {
        apply(rows, versionNo, persist, false);
    }

    /**
     * 导出核对：与 {@link #apply} 同一套空值填充规则，额外标注消耗规则来源，不回写库。
     */
    public void applyForExport(List<Map<String, Object>> rows, String versionNo) {
        apply(rows, versionNo, false, true);
    }

    private final Object contextLock = new Object();
    private String cachedContextVersion;
    private Context cachedContext;

    public void clearContextCache() {
        synchronized (contextLock) {
            cachedContextVersion = null;
            cachedContext = null;
        }
    }

    private void apply(List<Map<String, Object>> rows, String versionNo,
                       boolean persist, boolean trackConsumeSource) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        if (persist) {
            ensureRuleTable();
        }
        Context ctx = loadContext(versionNo, rows);
        Map<String, Object[]> saved = new HashMap<String, Object[]>();
        for (Map<String, Object> row : rows) {
            String part = text(row.get("MaterialNo"));
            if (part.isEmpty()) {
                part = text(row.get("物料号"));
            }
            String category = PvaStockKind.of(row);
            putBoth(row, "物料分类", category);

            boolean consumeManual = isManual(row.get("ConsumeManual"));
            String storedBelong = text(firstNonEmpty(row.get("MaterialBelong"), row.get("物料归属")));
            String storedConsume = text(firstNonEmpty(row.get("ConsumeRule"), row.get("消耗规则")));
            String storedAdvice = text(firstNonEmpty(row.get("Advice"), row.get("处理建议")));

            boolean raw = "原材料".equals(category);
            String belong = storedBelong;
            if (consumeManual && !isBlankOrNa(storedBelong)) {
                belong = storedBelong;
            } else if (raw || isBlankOrNa(storedBelong)) {
                belong = belongOf(ctx, part, category);
            }

            Prev hist = historyOf(ctx, part);
            String prevConsume = firstNonEmpty(row.get("PrevConsumeRule"), row.get("上期消耗规则"));
            if (isBlankOrNa(prevConsume)) {
                prevConsume = hist == null ? "" : nvl(hist.consume);
            }
            putBoth(row, "PrevConsumeRule", "上期消耗规则", prevConsume);

            String consume = storedConsume;
            if (consumeManual && !isBlankOrNa(storedConsume)) {
                if (trackConsumeSource) {
                    row.put("消耗规则来源", "库内");
                }
            } else if (raw || isBlankOrNa(consume)) {
                consume = consumeRule(ctx, part, category, belong);
                if (trackConsumeSource) {
                    row.put("消耗规则来源", consume.isEmpty() ? "规则未判定" : "规则计算");
                }
            } else if (trackConsumeSource) {
                row.put("消耗规则来源", "库内");
            }
            putBoth(row, "ConsumeRule", "消耗规则", consume);

            String advice = storedAdvice;
            if (consumeManual && !isBlankOrNa(storedAdvice)) {
                advice = storedAdvice;
            } else if (raw || isBlankOrNa(advice)) {
                advice = adviceOf(ctx, part, belong);
            }
            if (isBlankOrNa(belong)) {
                belong = BELONG_BOM;
            }
            if (isBlankOrNa(advice)) {
                advice = ADVICE_KEEP;
            }
            putBoth(row, "MaterialBelong", "物料归属", belong);
            putBoth(row, "Advice", "处理建议", advice);

            if (!part.isEmpty()) {
                saved.put(part, new Object[]{belong, advice, consume});
            }
        }
        if (persist && ctx.catalogReady) {
            saveRules(versionNo, saved);
        }
    }

    static boolean isKnownConsume(String rule) {
        return RULE_NORMAL.equals(rule) || RULE_SLOW.equals(rule) || RULE_NONE.equals(rule);
    }

    private Context loadContext(String versionNo, List<Map<String, Object>> rows) {
        String key = versionNo == null ? "" : versionNo.trim();
        synchronized (contextLock) {
            if (!key.isEmpty() && key.equals(cachedContextVersion) && cachedContext != null) {
                return cachedContext;
            }
        }
        Context ctx = loadContextUncached(versionNo, rows);
        synchronized (contextLock) {
            cachedContextVersion = key;
            cachedContext = ctx;
        }
        return ctx;
    }

    private Context loadContextUncached(String versionNo, List<Map<String, Object>> rows) {
        Context ctx = new Context();
        ctx.prev = loadPrevRules(previousVersion(versionNo));
        if (ctx.prev.isEmpty()) {
            String latestRule = latestTableVersion("PVA_InventoryRule");
            if (latestRule != null && !latestRule.equals(versionNo)) {
                ctx.prev = loadPrevRules(latestRule);
            }
        }
        ctx.saved = loadPrevRules(versionNo);
        loadBomDemand(ctx.bomDemand, ctx.inBom, versionNo);
        if (ctx.inBom.isEmpty()) {
            String fallback = latestTableVersion("PVA_BomCatalog");
            if (fallback != null && !fallback.equals(versionNo)) {
                loadBomDemand(ctx.bomDemand, ctx.inBom, fallback);
            }
        }
        loadDemand(ctx.evbDemand, ctx.inEvb, "PVA_EvbBom", versionNo);
        if (ctx.inEvb.isEmpty()) {
            String fallback = latestTableVersion("PVA_EvbBom");
            if (fallback != null && !fallback.equals(versionNo)) {
                loadDemand(ctx.evbDemand, ctx.inEvb, "PVA_EvbBom", fallback);
            }
        }
        ctx.catalogReady = !ctx.inBom.isEmpty() || !ctx.inEvb.isEmpty();
        ctx.stockByPart = loadStockByPart(versionNo, rows);
        int matched = 0;
        for (String part : ctx.stockByPart.keySet()) {
            if (ctx.inBom.contains(part) || ctx.inEvb.contains(part)) {
                matched++;
            }
        }
        log.info("inventory rules version={} bom={} evb={} stockParts={} matched={} catalogReady={}",
                versionNo, Integer.valueOf(ctx.inBom.size()), Integer.valueOf(ctx.inEvb.size()),
                Integer.valueOf(ctx.stockByPart.size()), Integer.valueOf(matched),
                Boolean.valueOf(ctx.catalogReady));
        if (ctx.catalogReady && !ctx.stockByPart.isEmpty() && matched == 0) {
            log.warn("BOM/EVB material numbers did not match inventory; skip BOM-out consume rule");
            ctx.catalogReady = false;
        }
        return ctx;
    }

    private Map<String, BigDecimal> loadStockByPart(String versionNo, List<Map<String, Object>> rows) {
        Map<String, BigDecimal> stock = new HashMap<String, BigDecimal>();
        if (versionNo != null && tableExists("PVA_RdInventory")) {
            jdbcTemplate.query(
                    "SELECT MaterialNo, SUM(ISNULL(StockQty, 0)) AS Qty "
                            + "FROM dbo.PVA_RdInventory WHERE VersionNo = ? GROUP BY MaterialNo",
                    new Object[]{versionNo},
                    (RowCallbackHandler) rs -> {
                        String part = partKey(rs.getString("MaterialNo"));
                        if (!part.isEmpty()) {
                            BigDecimal qty = rs.getBigDecimal("Qty");
                            BigDecimal cur = stock.get(part);
                            stock.put(part, cur == null ? nvlAmt(qty) : cur.add(nvlAmt(qty)));
                        }
                    });
        }
        if (stock.isEmpty()) {
            for (Map<String, Object> row : rows) {
                String part = partKey(text(row.get("MaterialNo")));
                if (part.isEmpty()) {
                    continue;
                }
                BigDecimal qty = decimal(row.get("StockQty"));
                BigDecimal cur = stock.get(part);
                stock.put(part, cur == null ? qty : cur.add(qty));
            }
        }
        return stock;
    }

    private void loadBomDemand(Map<String, BigDecimal> demand, Set<String> present, String versionNo) {
        if (versionNo == null || !tableExists("PVA_BomCatalog")) {
            return;
        }
        jdbcTemplate.query(
                "SELECT MaterialNo, ROUND(SUM(ISNULL(SixMonthDemand, 0)), 0) AS Qty "
                        + "FROM dbo.PVA_BomCatalog WHERE VersionNo = ? GROUP BY MaterialNo",
                new Object[]{versionNo},
                (RowCallbackHandler) rs -> addDemand(demand, present, rs.getString("MaterialNo"), rs.getBigDecimal("Qty")));
    }

    private void loadDemand(Map<String, BigDecimal> demand, Set<String> present,
                            String tableName, String versionNo) {
        if (versionNo == null || !tableExists(tableName)) {
            return;
        }
        if ("PVA_EvbBom".equals(tableName)) {
            loadEvbBomDemand(demand, present, versionNo);
            return;
        }
        jdbcTemplate.query(
                "SELECT MaterialNo, SUM(ISNULL(DemandQty, 0)) AS Qty "
                        + "FROM dbo." + tableName + " WHERE VersionNo = ? GROUP BY MaterialNo",
                new Object[]{versionNo},
                (RowCallbackHandler) rs -> addDemand(demand, present, rs.getString("MaterialNo"), rs.getBigDecimal("Qty")));
    }

    /** EVB BOM 竖存：Total 列（SixMonthDemand，当月六个月需求）同一 SourceRowNo 只计一次，再按料号汇总。 */
    private void loadEvbBomDemand(Map<String, BigDecimal> demand, Set<String> present, String versionNo) {
        jdbcTemplate.query(
                "SELECT MaterialNo, ROUND(SUM(PartTotal), 0) AS Qty FROM ("
                        + "  SELECT MaterialNo, SourceRowNo, "
                        + "         MAX(ISNULL(SixMonthDemand, 0)) AS PartTotal "
                        + "  FROM dbo.PVA_EvbBom WHERE VersionNo = ? "
                        + "  GROUP BY MaterialNo, SourceRowNo"
                        + ") x GROUP BY MaterialNo",
                new Object[]{versionNo},
                (RowCallbackHandler) rs -> addDemand(demand, present, rs.getString("MaterialNo"), rs.getBigDecimal("Qty")));
        jdbcTemplate.query(
                "SELECT DISTINCT MaterialNo FROM dbo.PVA_EvbBom WHERE VersionNo = ?",
                new Object[]{versionNo},
                (RowCallbackHandler) rs -> {
                    String part = partKey(rs.getString("MaterialNo"));
                    if (!part.isEmpty()) {
                        present.add(part);
                    }
                });
    }

    private static void addDemand(Map<String, BigDecimal> demand, Set<String> present,
                                  String materialNo, BigDecimal qty) {
        String part = partKey(materialNo);
        if (part.isEmpty()) {
            return;
        }
        present.add(part);
        BigDecimal cur = demand.get(part);
        demand.put(part, cur == null ? nvlAmt(qty) : cur.add(nvlAmt(qty)));
    }

    static String belongOf(Context ctx, String part) {
        return belongOf(ctx, part, null);
    }

    static String belongOf(Context ctx, String part, String category) {
        String key = partKey(part);
        if (key.isEmpty()) {
            return "";
        }
        String kind = stockKind(category);
        if ("半成品".equals(kind) || "成品".equals(kind)) {
            Prev hist = historyOf(ctx, key);
            return hist == null || isBlankOrNa(hist.belong) ? "" : hist.belong;
        }
        if (ctx.inBom.contains(key) || ctx.bomDemand.containsKey(key)) {
            return BELONG_BOM;
        }
        if (ctx.inEvb.contains(key) || ctx.evbDemand.containsKey(key)) {
            return BELONG_EVB;
        }
        Prev hist = historyOf(ctx, key);
        if (hist != null && !isBlankOrNa(hist.belong)) {
            return hist.belong;
        }
        if (ctx.catalogReady) {
            return BELONG_OUT;
        }
        return "";
    }

    static String consumeRule(Context ctx, String part, String category) {
        return consumeRule(ctx, part, category, belongOf(ctx, part, category));
    }

    static String consumeRule(Context ctx, String part, String category, String belong) {
        String kind = stockKind(category);
        String key = partKey(part);
        if ("半成品".equals(kind) || "成品".equals(kind)) {
            Prev hist = historyOf(ctx, key);
            return hist == null ? "" : nvl(hist.consume);
        }
        if (inCurrentBom(ctx, key)) {
            return compareDemand(ctx, key, nvlAmt(ctx.bomDemand.get(key)).add(nvlAmt(ctx.evbDemand.get(key))));
        }
        if (inCurrentEvb(ctx, key)) {
            return compareDemand(ctx, key, nvlAmt(ctx.evbDemand.get(key)));
        }
        Prev hist = historyOf(ctx, key);
        if (hist != null && !isBlankOrNa(hist.consume)) {
            return hist.consume;
        }
        if (isBlankOrNa(belong)) {
            belong = belongOf(ctx, part, category);
        }
        if (BELONG_OUT.equals(belong) || ctx.catalogReady) {
            return RULE_NONE;
        }
        return "";
    }

    static String adviceOf(Context ctx, String part, String belong) {
        String key = partKey(part);
        if (inCurrentBom(ctx, key) || inCurrentEvb(ctx, key)) {
            return ADVICE_KEEP;
        }
        Prev hist = historyOf(ctx, part);
        if (hist != null && !isBlankOrNa(hist.advice)) {
            return hist.advice;
        }
        if (BELONG_BOM.equals(belong) || BELONG_EVB.equals(belong)) {
            return ADVICE_KEEP;
        }
        return "";
    }

    private static boolean inCurrentBom(Context ctx, String key) {
        return ctx.inBom.contains(key) || ctx.bomDemand.containsKey(key);
    }

    private static boolean inCurrentEvb(Context ctx, String key) {
        return ctx.inEvb.contains(key) || ctx.evbDemand.containsKey(key);
    }

    private static String compareDemand(Context ctx, String key, BigDecimal demand) {
        BigDecimal stock = nvlAmt(ctx.stockByPart.get(key));
        return nvlAmt(demand).compareTo(stock) >= 0 ? RULE_NORMAL : RULE_SLOW;
    }

    static String adviceOf(Context ctx, String part, String project, String belong) {
        return adviceOf(ctx, part, belong);
    }

    static String stockKind(String category) {
        return PvaStockKind.ofCategory(category);
    }

    public void fillMissingOnImport(String versionNo) {
        fillMissingOnImport(versionNo, null);
    }

    /** @param onlyMaterials 非空时仅处理这些料号（多人并行提交时缩小范围） */
    public void fillMissingOnImport(String versionNo, Set<String> onlyMaterials) {
        if (versionNo == null || versionNo.trim().isEmpty() || !tableExists("PVA_RdInventory")) {
            return;
        }
        long t0 = System.currentTimeMillis();
        List<Map<String, Object>> rows = loadInventoryRowsForRules(versionNo, onlyMaterials);
        if (rows.isEmpty()) {
            return;
        }
        apply(rows, versionNo, true);
        Map<String, Object[]> byMaterial = new HashMap<String, Object[]>();
        for (Map<String, Object> row : rows) {
            String material = text(row.get("MaterialNo"));
            if (material.isEmpty()) {
                continue;
            }
            byMaterial.put(material, new Object[]{
                    text(row.get("物料归属")),
                    text(row.get("处理建议")),
                    text(row.get("消耗规则")),
                    text(row.get("上期消耗规则"))
            });
        }
        if (byMaterial.isEmpty()) {
            return;
        }
        ensureRuleStageTable();
        Set<String> stagedMaterials = byMaterial.keySet();
        deleteRuleStageMaterials(versionNo, stagedMaterials);
        List<String> names = Arrays.asList(
                "VersionNo", "MaterialNo", "MaterialBelong", "Advice", "ConsumeRule", "PrevConsumeRule");
        List<Object[]> payload = new ArrayList<Object[]>(byMaterial.size());
        for (Map.Entry<String, Object[]> entry : byMaterial.entrySet()) {
            Object[] v = entry.getValue();
            payload.add(new Object[]{versionNo, entry.getKey(), v[0], v[1], v[2], v[3]});
        }
        bulkWrite("PVA_ImportRuleStage", names, payload);
        jdbcTemplate.update(
                "UPDATE t SET "
                        + "t.MaterialBelong = CASE WHEN t.ConsumeManual = 1 "
                        + "OR NULLIF(LTRIM(RTRIM(t.MaterialBelong)), N'') IS NOT NULL "
                        + "THEN t.MaterialBelong ELSE s.MaterialBelong END, "
                        + "t.Advice = CASE WHEN t.ConsumeManual = 1 "
                        + "OR NULLIF(LTRIM(RTRIM(t.Advice)), N'') IS NOT NULL "
                        + "THEN t.Advice ELSE s.Advice END, "
                        + "t.ConsumeRule = CASE WHEN t.ConsumeManual = 1 "
                        + "THEN t.ConsumeRule ELSE s.ConsumeRule END, "
                        + "t.PrevConsumeRule = CASE WHEN NULLIF(LTRIM(RTRIM(t.PrevConsumeRule)), N'') IS NOT NULL "
                        + "THEN t.PrevConsumeRule ELSE s.PrevConsumeRule END "
                        + "FROM dbo.PVA_RdInventory t "
                        + "INNER JOIN dbo.PVA_ImportRuleStage s "
                        + "  ON t.VersionNo = s.VersionNo "
                        + " AND LTRIM(RTRIM(ISNULL(t.MaterialNo, N''))) = s.MaterialNo "
                        + "WHERE t.VersionNo = ?",
                versionNo);
        deleteRuleStageMaterials(versionNo, stagedMaterials);
        log.info("fill inventory rules persist version={} parts={} {}ms",
                versionNo, Integer.valueOf(byMaterial.size()), Long.valueOf(System.currentTimeMillis() - t0));
    }

    private List<Map<String, Object>> loadInventoryRowsForRules(String versionNo, Set<String> onlyMaterials) {
        if (onlyMaterials == null || onlyMaterials.isEmpty()) {
            return jdbcTemplate.queryForList(
                    "SELECT * FROM dbo.PVA_RdInventory WHERE VersionNo = ?", versionNo);
        }
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        List<String> materials = new ArrayList<String>(onlyMaterials);
        for (int offset = 0; offset < materials.size(); offset += MATERIAL_IN_BATCH) {
            int end = Math.min(offset + MATERIAL_IN_BATCH, materials.size());
            List<String> batch = materials.subList(offset, end);
            StringBuilder sql = new StringBuilder("SELECT * FROM dbo.PVA_RdInventory WHERE VersionNo = ? AND MaterialNo IN (");
            List<Object> args = new ArrayList<Object>();
            args.add(versionNo);
            for (int i = 0; i < batch.size(); i++) {
                if (i > 0) {
                    sql.append(", ");
                }
                sql.append("?");
                args.add(batch.get(i));
            }
            sql.append(")");
            rows.addAll(jdbcTemplate.queryForList(sql.toString(), args.toArray()));
        }
        return rows;
    }

    /** 仅清理本批料号，避免多人并行导入时互相清空暂存表。 */
    private void deleteRuleStageMaterials(String versionNo, Set<String> materials) {
        if (materials == null || materials.isEmpty()) {
            return;
        }
        List<String> materialList = new ArrayList<String>(materials);
        for (int offset = 0; offset < materialList.size(); offset += MATERIAL_IN_BATCH) {
            int end = Math.min(offset + MATERIAL_IN_BATCH, materialList.size());
            List<String> batch = materialList.subList(offset, end);
            StringBuilder sql = new StringBuilder(
                    "DELETE FROM dbo.PVA_ImportRuleStage WHERE VersionNo = ? AND MaterialNo IN (");
            List<Object> args = new ArrayList<Object>();
            args.add(versionNo);
            for (int i = 0; i < batch.size(); i++) {
                if (i > 0) {
                    sql.append(", ");
                }
                sql.append("?");
                args.add(batch.get(i));
            }
            sql.append(")");
            jdbcTemplate.update(sql.toString(), args.toArray());
        }
    }

    private Map<String, Prev> loadPrevRules(String prevVersion) {
        Map<String, Prev> result = new HashMap<String, Prev>();
        if (prevVersion == null) {
            return result;
        }
        if (tableExists("PVA_InventoryRule")) {
            jdbcTemplate.query(
                    "SELECT MaterialNo, MaterialBelong, Advice, ConsumeRule "
                            + "FROM dbo.PVA_InventoryRule WHERE VersionNo = ?",
                    new Object[]{prevVersion},
                    (RowCallbackHandler) rs -> putPrev(result, rs.getString("MaterialNo"),
                            rs.getString("MaterialBelong"), rs.getString("Advice"),
                            rs.getString("ConsumeRule")));
        }
        if (tableExists("PVA_RdInventory")) {
            try {
                jdbcTemplate.query(
                        "SELECT MaterialNo, MaterialBelong, Advice, ConsumeRule "
                                + "FROM dbo.PVA_RdInventory WHERE VersionNo = ? "
                                + "AND NULLIF(LTRIM(RTRIM(ConsumeRule)), N'') IS NOT NULL",
                        new Object[]{prevVersion},
                        (RowCallbackHandler) rs -> putPrev(result, rs.getString("MaterialNo"),
                                rs.getString("MaterialBelong"), rs.getString("Advice"),
                                rs.getString("ConsumeRule")));
            } catch (Exception ignored) {
                // ConsumeRule 列尚未加时跳过
            }
        }
        return result;
    }

    private static void putPrev(Map<String, Prev> result, String materialNo,
                                String belong, String advice, String consume) {
        String part = partKey(materialNo);
        if (part.isEmpty()) {
            return;
        }
        Prev prev = new Prev();
        prev.belong = text(belong);
        prev.advice = text(advice);
        prev.consume = text(consume);
        result.put(part, prev);
    }

    private String latestTableVersion(String tableName) {
        if (!tableExists(tableName)) {
            return null;
        }
        try {
            return jdbcTemplate.queryForObject(
                    "SELECT MAX(VersionNo) FROM dbo." + tableName,
                    String.class);
        } catch (Exception e) {
            return null;
        }
    }

    private void saveRules(String versionNo, Map<String, Object[]> byPart) {
        if (versionNo == null || versionNo.trim().isEmpty() || byPart == null || byPart.isEmpty()) {
            return;
        }
        try {
            ensureRuleTable();
            jdbcTemplate.update("DELETE FROM dbo.PVA_InventoryRule WHERE VersionNo = ?", versionNo);
            List<String> names = Arrays.asList(
                    "VersionNo", "MaterialNo", "MaterialBelong", "Advice", "ConsumeRule");
            List<Object[]> payload = new ArrayList<Object[]>(byPart.size());
            for (Map.Entry<String, Object[]> entry : byPart.entrySet()) {
                Object[] v = entry.getValue();
                payload.add(new Object[]{versionNo, entry.getKey(), v[0], v[1], v[2]});
            }
            bulkWrite("PVA_InventoryRule", names, payload);
        } catch (Exception e) {
            log.warn("save inventory rules failed: {}", e.getMessage());
        }
    }

    private void ensureRuleStageTable() {
        jdbcTemplate.execute(
                "IF OBJECT_ID(N'dbo.PVA_ImportRuleStage', N'U') IS NULL "
                        + "CREATE TABLE dbo.PVA_ImportRuleStage ("
                        + "VersionNo CHAR(6) NOT NULL, "
                        + "MaterialNo NVARCHAR(50) NOT NULL, "
                        + "MaterialBelong NVARCHAR(50) NULL, "
                        + "Advice NVARCHAR(50) NULL, "
                        + "ConsumeRule NVARCHAR(50) NULL, "
                        + "PrevConsumeRule NVARCHAR(50) NULL)");
    }

    private void bulkWrite(String table, List<String> names, List<Object[]> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        int n = names.size();
        int[] types = new int[n];
        int[] precision = new int[n];
        int[] scale = new int[n];
        for (int i = 0; i < n; i++) {
            if ("VersionNo".equals(names.get(i))) {
                types[i] = Types.CHAR;
                precision[i] = 6;
            } else {
                types[i] = Types.NVARCHAR;
                precision[i] = 255;
            }
            scale[i] = 0;
        }
        final PvaBulkData bulkData = new PvaBulkData(names, types, precision, scale, rows);
        jdbcTemplate.execute((ConnectionCallback<Void>) conn -> {
            Connection nativeConn = conn;
            if (conn.isWrapperFor(SQLServerConnection.class)) {
                nativeConn = conn.unwrap(SQLServerConnection.class);
            }
            SQLServerBulkCopyOptions options = new SQLServerBulkCopyOptions();
            options.setBulkCopyTimeout(600);
            options.setBatchSize(4000);
            options.setKeepNulls(true);
            options.setUseInternalTransaction(false);
            try (SQLServerBulkCopy bulk = new SQLServerBulkCopy(nativeConn)) {
                bulk.setBulkCopyOptions(options);
                bulk.setDestinationTableName("dbo." + table);
                for (int i = 0; i < names.size(); i++) {
                    bulk.addColumnMapping(i + 1, names.get(i));
                }
                bulk.writeToServer(bulkData);
            }
            return null;
        });
    }

    private void ensureRuleTable() {
        jdbcTemplate.execute(
                "IF OBJECT_ID(N'dbo.PVA_InventoryRule', N'U') IS NULL "
                        + "CREATE TABLE dbo.PVA_InventoryRule ("
                        + "VersionNo CHAR(6) NOT NULL, "
                        + "MaterialNo NVARCHAR(50) NOT NULL, "
                        + "MaterialBelong NVARCHAR(20) NULL, "
                        + "Advice NVARCHAR(50) NULL, "
                        + "ConsumeRule NVARCHAR(50) NULL, "
                        + "CONSTRAINT PK_PVA_InventoryRule PRIMARY KEY (VersionNo, MaterialNo))");
    }

    private boolean tableExists(String tableName) {
        Integer n = jdbcTemplate.queryForObject(
                "SELECT CASE WHEN OBJECT_ID(N'dbo." + tableName + "', N'U') IS NULL THEN 0 ELSE 1 END",
                Integer.class);
        return n != null && n.intValue() == 1;
    }

    static String previousVersion(String versionNo) {
        if (versionNo == null || versionNo.length() != 6) {
            return null;
        }
        try {
            return YearMonth.parse(versionNo, VERSION_FMT).minusMonths(1).format(VERSION_FMT);
        } catch (Exception e) {
            return null;
        }
    }

    private static void putBoth(Map<String, Object> row, String key, String value) {
        putText(row, key, value);
    }

    private static void putBoth(Map<String, Object> row, String enKey, String cnKey, String value) {
        putText(row, enKey, value);
        putText(row, cnKey, value);
    }

    private static void putText(Map<String, Object> row, String key, String value) {
        if (value == null || value.isEmpty()) {
            row.remove(key);
            return;
        }
        row.put(key, value);
    }

    static String partKey(String part) {
        return CellValues.partMatchKey(part);
    }

    private static boolean isBlankOrNa(String value) {
        return value == null || value.trim().isEmpty() || "NA".equalsIgnoreCase(value.trim());
    }

    private static boolean isManual(Object value) {
        if (value instanceof Boolean) {
            return ((Boolean) value).booleanValue();
        }
        if (value instanceof Number) {
            return ((Number) value).intValue() != 0;
        }
        String text = text(value);
        return "1".equals(text) || "true".equalsIgnoreCase(text);
    }

    private static String firstNonEmpty(Object... values) {
        if (values == null) {
            return "";
        }
        for (Object value : values) {
            String text = text(value);
            if (!text.isEmpty()) {
                return text;
            }
        }
        return "";
    }

    private static Object firstNonEmptyNumber(Object... values) {
        if (values == null) {
            return null;
        }
        for (Object value : values) {
            if (value instanceof BigDecimal || value instanceof Number) {
                return value;
            }
            if (value != null && !String.valueOf(value).trim().isEmpty()) {
                return value;
            }
        }
        return null;
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static String nvl(String value) {
        return value == null ? "" : value;
    }

    private static BigDecimal nvlAmt(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static BigDecimal decimal(Object value) {
        if (value instanceof BigDecimal) {
            return (BigDecimal) value;
        }
        if (value instanceof Number) {
            return BigDecimal.valueOf(((Number) value).doubleValue());
        }
        if (value != null) {
            String text = String.valueOf(value).trim().replace(",", "");
            if (!text.isEmpty()) {
                try {
                    return new BigDecimal(text);
                } catch (NumberFormatException ignored) {
                    return BigDecimal.ZERO;
                }
            }
        }
        return BigDecimal.ZERO;
    }

    static final class Context {
        Map<String, BigDecimal> stockByPart = new HashMap<String, BigDecimal>();
        Map<String, BigDecimal> bomDemand = new HashMap<String, BigDecimal>();
        Map<String, BigDecimal> evbDemand = new HashMap<String, BigDecimal>();
        Set<String> inBom = new HashSet<String>();
        Set<String> inEvb = new HashSet<String>();
        Map<String, Prev> prev = new HashMap<String, Prev>();
        Map<String, Prev> saved = new HashMap<String, Prev>();
        boolean catalogReady = false;
    }

    static Prev historyOf(Context ctx, String part) {
        String key = partKey(part);
        if (key.isEmpty()) {
            return null;
        }
        Prev saved = ctx.saved == null ? null : ctx.saved.get(key);
        if (saved != null) {
            return saved;
        }
        return ctx.prev == null ? null : ctx.prev.get(key);
    }

    static final class Prev {
        String belong = "";
        String advice = "";
        String consume = "";
    }
}
