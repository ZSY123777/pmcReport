package com.pva.mrp;

import com.pva.bottleneck.BnInventoryBlockScope;
import com.pva.bottleneck.BnLocationOwnerScope;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 按 RD物料库存数据模板 合并 SAP / MES禁用 / 库位归属 / 临时料号库存 / 临时料号PO / PIC OPO。
 */
@Service
public class MrpInvMergeService {

    private final JdbcTemplate jdbc;
    private final MrpInvSchema schema;

    private volatile Snapshot cache;
    private volatile long cacheAt;

    public MrpInvMergeService(JdbcTemplate jdbc, MrpInvSchema schema) {
        this.jdbc = jdbc;
        this.schema = schema;
    }

    public void invalidate() {
        cache = null;
        cacheAt = 0L;
    }

    public Map<String, Object> query(String materialNo, int page, int size) {
        Snapshot snap = snapshot();
        List<Map<String, Object>> filtered = filter(snap.rows, materialNo);
        int p = Math.max(page, 1);
        int s = Math.min(Math.max(size, 1), 20000);
        int from = Math.min((p - 1) * s, filtered.size());
        int to = Math.min(from + s, filtered.size());
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("total", Integer.valueOf(filtered.size()));
        out.put("page", Integer.valueOf(p));
        out.put("size", Integer.valueOf(s));
        out.put("sapVersion", snap.sapVersion);
        out.put("columns", MrpInvColumns.toMaps());
        out.put("rows", filtered.subList(from, to));
        out.put("source", snap.source);
        return out;
    }

    public List<Map<String, Object>> listForExport(String materialNo) {
        return filter(snapshot().rows, materialNo);
    }

    public Map<String, Object> sourceStatus() {
        return snapshot().source;
    }

    private List<Map<String, Object>> filter(List<Map<String, Object>> rows, String materialNo) {
        if (!StringUtils.hasText(materialNo)) {
            return rows;
        }
        String kw = materialNo.trim().toUpperCase();
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> row : rows) {
            String pn = String.valueOf(row.get("materialNo"));
            if (pn != null && pn.toUpperCase().contains(kw)) {
                out.add(row);
            }
        }
        return out;
    }

    private Snapshot snapshot() {
        long now = System.currentTimeMillis();
        Snapshot hit = cache;
        if (hit != null && now - cacheAt < 120000L) {
            return hit;
        }
        synchronized (this) {
            if (cache != null && System.currentTimeMillis() - cacheAt < 120000L) {
                return cache;
            }
            Snapshot built = build();
            cache = built;
            cacheAt = System.currentTimeMillis();
            return built;
        }
    }

    private Snapshot build() {
        schema.ensureTables();
        Map<String, Loc> loc = loadLocation();
        String sapVer = latestSapVersion();
        List<SapRow> sap = loadSap(sapVer, loc);
        List<MesRow> mes = loadMes(loc);
        Map<String, BigDecimal> tempStock = loadTempStock();
        Map<String, BigDecimal> tempPo = loadTempPo();
        Map<String, BigDecimal> pic = loadPic();

        Map<String, Agg> byPn = new LinkedHashMap<String, Agg>();
        Set<String> sapPns = new LinkedHashSet<String>();
        for (SapRow r : sap) {
            sapPns.add(r.pn);
            Agg a = agg(byPn, r.pn);
            a.addSap(r);
        }
        for (MesRow r : mes) {
            Agg a = agg(byPn, r.pn);
            a.addMes(r);
        }
        for (Map.Entry<String, BigDecimal> e : tempStock.entrySet()) {
            agg(byPn, e.getKey()).tempStock = e.getValue();
        }
        for (Map.Entry<String, BigDecimal> e : tempPo.entrySet()) {
            agg(byPn, e.getKey()).tempOpo = e.getValue();
        }
        for (Map.Entry<String, BigDecimal> e : pic.entrySet()) {
            agg(byPn, e.getKey()).picOpo = e.getValue();
        }

        List<String> keys = new ArrayList<String>(byPn.keySet());
        Collections.sort(keys, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                return a.compareToIgnoreCase(b);
            }
        });

        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (String pn : keys) {
            Agg a = byPn.get(pn);
            if (!keepRow(a)) {
                continue;
            }
            rows.add(a.toRow(pn, sapPns.contains(pn)));
        }

        Map<String, Object> source = new LinkedHashMap<String, Object>();
        source.put("sapVersion", sapVer);
        source.put("sapRows", Integer.valueOf(sap.size()));
        source.put("mesRows", Integer.valueOf(mes.size()));
        source.put("locationRows", Integer.valueOf(loc.size()));
        source.put("tempStockParts", Integer.valueOf(tempStock.size()));
        source.put("tempPoParts", Integer.valueOf(tempPo.size()));
        source.put("picParts", Integer.valueOf(pic.size()));
        source.put("resultRows", Integer.valueOf(rows.size()));

        Snapshot snap = new Snapshot();
        snap.rows = rows;
        snap.sapVersion = sapVer;
        snap.source = source;
        return snap;
    }

    /** 保留 RD / 湃矽 相关料，以及临时料、PIC、禁用出现过的料。 */
    private static boolean keepRow(Agg a) {
        if (a.tempStock.signum() != 0 || a.tempOpo.signum() != 0 || a.picOpo.signum() != 0) {
            return true;
        }
        if (a.rdBlocked.signum() != 0 || a.pixBlocked.signum() != 0) {
            return true;
        }
        if (a.rdStockBase.signum() != 0 || a.pixStock.signum() != 0 || a.rdPoBase.signum() != 0
                || a.rdPrpo.signum() != 0 || a.rdShipped.signum() != 0 || a.rdOpr.signum() != 0) {
            return true;
        }
        return false;
    }

    private static Agg agg(Map<String, Agg> byPn, String pn) {
        Agg a = byPn.get(pn);
        if (a == null) {
            a = new Agg();
            byPn.put(pn, a);
        }
        return a;
    }

    private Map<String, Loc> loadLocation() {
        Map<String, Loc> out = new LinkedHashMap<String, Loc>();
        List<Map<String, Object>> rows;
        try {
            rows = jdbc.queryForList(
                    "SELECT Plant, StorageLocation, Department, CampusOwnership FROM dbo.BN_LocationOwner WHERE UploadUser=?",
                    BnLocationOwnerScope.LOCATION_OWNER_UPLOAD_USER);
            if (rows.isEmpty()) {
                rows = jdbc.queryForList(
                        "SELECT Plant, StorageLocation, Department, CampusOwnership FROM dbo.BN_LocationOwner");
            }
        } catch (Exception e) {
            return out;
        }
        for (Map<String, Object> r : rows) {
            String plant = str(r.get("Plant"));
            String loc = str(r.get("StorageLocation"));
            if (!StringUtils.hasText(plant) || !StringUtils.hasText(loc)) {
                continue;
            }
            Loc v = new Loc();
            v.line = str(r.get("Department"));
            v.site = str(r.get("CampusOwnership"));
            out.put(plant + loc, v);
        }
        return out;
    }

    private String latestSapVersion() {
        try {
            return jdbc.queryForObject("SELECT MAX(VersionNo) FROM dbo.SAP_INVENTORY", String.class);
        } catch (Exception e) {
            return "";
        }
    }

    private List<SapRow> loadSap(String version, Map<String, Loc> loc) {
        List<SapRow> out = new ArrayList<SapRow>();
        if (!StringUtils.hasText(version)) {
            return out;
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT Plant, MaterialNo, StorageLocation, StockTotal, PrPoInReview, PoInExecution, "
                        + "MesQcStock, ShippedQty, RdOpr FROM dbo.SAP_INVENTORY WITH (NOLOCK) WHERE VersionNo=?",
                version);
        for (Map<String, Object> r : rows) {
            String mat = str(r.get("MaterialNo"));
            if (!StringUtils.hasText(mat)) {
                continue;
            }
            SapRow s = new SapRow();
            s.pn = MrpInvPartNo.strip(mat);
            s.plant = str(r.get("Plant"));
            s.storage = str(r.get("StorageLocation"));
            Loc L = loc.get(s.plant + s.storage);
            s.line = L == null ? "" : L.line;
            s.site = L == null ? "" : L.site;
            s.stock = dec(r.get("StockTotal"));
            s.prpo = dec(r.get("PrPoInReview"));
            s.po = dec(r.get("PoInExecution"));
            s.qc = dec(r.get("MesQcStock"));
            s.shipped = dec(r.get("ShippedQty"));
            s.opr = dec(r.get("RdOpr"));
            out.add(s);
        }
        return out;
    }

    private List<MesRow> loadMes(Map<String, Loc> loc) {
        List<MesRow> out = new ArrayList<MesRow>();
        List<Map<String, Object>> rows;
        try {
            rows = jdbc.queryForList(
                    "SELECT Plant, MaterialNo, StorageLocation, Qty FROM dbo.BN_InventoryBlock WHERE UploadUser=?",
                    BnInventoryBlockScope.INVENTORY_BLOCK_UPLOAD_USER);
            if (rows.isEmpty()) {
                rows = jdbc.queryForList(
                        "SELECT Plant, MaterialNo, StorageLocation, Qty FROM dbo.BN_InventoryBlock");
            }
        } catch (Exception e) {
            return out;
        }
        for (Map<String, Object> r : rows) {
            String mat = str(r.get("MaterialNo"));
            if (!StringUtils.hasText(mat)) {
                continue;
            }
            MesRow m = new MesRow();
            m.pn = MrpInvPartNo.strip(mat);
            String plant = str(r.get("Plant"));
            String storage = str(r.get("StorageLocation"));
            Loc L = loc.get(plant + storage);
            m.line = L == null ? "" : L.line;
            m.site = L == null ? "" : L.site;
            m.qty = dec(r.get("Qty"));
            out.add(m);
        }
        return out;
    }

    private Map<String, BigDecimal> loadTempStock() {
        Map<String, BigDecimal> out = new LinkedHashMap<String, BigDecimal>();
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT part_no, SUM(qty) qty FROM dbo.mrp_temp_part_stock GROUP BY part_no");
            for (Map<String, Object> r : rows) {
                String pn = str(r.get("part_no"));
                if (MrpInvPartNo.usable(pn)) {
                    out.put(pn, dec(r.get("qty")));
                }
            }
        } catch (Exception ignored) {
            // empty
        }
        return out;
    }

    private Map<String, BigDecimal> loadTempPo() {
        Map<String, BigDecimal> out = new LinkedHashMap<String, BigDecimal>();
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT material_no, SUM(open_qty) qty FROM dbo.mrp_temp_part_po GROUP BY material_no");
            for (Map<String, Object> r : rows) {
                String pn = str(r.get("material_no"));
                if (MrpInvPartNo.usable(pn)) {
                    out.put(pn, dec(r.get("qty")));
                }
            }
        } catch (Exception ignored) {
            // empty
        }
        return out;
    }

    private Map<String, BigDecimal> loadPic() {
        Map<String, BigDecimal> out = new LinkedHashMap<String, BigDecimal>();
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT material_no, SUM(open_qty) qty FROM dbo.mrp_pic_opo GROUP BY material_no");
            for (Map<String, Object> r : rows) {
                String pn = str(r.get("material_no"));
                if (MrpInvPartNo.usable(pn)) {
                    out.put(pn, dec(r.get("qty")));
                }
            }
        } catch (Exception ignored) {
            // empty
        }
        return out;
    }

    private static String str(Object v) {
        return v == null ? "" : String.valueOf(v).trim();
    }

    private static BigDecimal dec(Object v) {
        if (v == null) {
            return BigDecimal.ZERO;
        }
        if (v instanceof BigDecimal) {
            return (BigDecimal) v;
        }
        try {
            return new BigDecimal(String.valueOf(v).trim());
        } catch (Exception e) {
            return BigDecimal.ZERO;
        }
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static final class Snapshot {
        List<Map<String, Object>> rows;
        String sapVersion;
        Map<String, Object> source;
    }

    private static final class Loc {
        String line;
        String site;
    }

    private static final class SapRow {
        String pn;
        String plant;
        String storage;
        String line;
        String site;
        BigDecimal stock;
        BigDecimal prpo;
        BigDecimal po;
        BigDecimal qc;
        BigDecimal shipped;
        BigDecimal opr;
    }

    private static final class MesRow {
        String pn;
        String line;
        String site;
        BigDecimal qty;
    }

    private static final class Agg {
        BigDecimal mfgStockBase = BigDecimal.ZERO;
        BigDecimal mfgPrpo = BigDecimal.ZERO;
        BigDecimal mfgPo = BigDecimal.ZERO;
        BigDecimal rdStockBase = BigDecimal.ZERO;
        BigDecimal rdPrpo = BigDecimal.ZERO;
        BigDecimal rdPoBase = BigDecimal.ZERO;
        BigDecimal rdOpr = BigDecimal.ZERO;
        BigDecimal pixStock = BigDecimal.ZERO;
        BigDecimal pixPrpo = BigDecimal.ZERO;
        BigDecimal pixPo = BigDecimal.ZERO;
        BigDecimal rdShipped = BigDecimal.ZERO;
        BigDecimal rdBlocked = BigDecimal.ZERO;
        BigDecimal pixBlocked = BigDecimal.ZERO;
        BigDecimal mfgBlocked = BigDecimal.ZERO;
        BigDecimal tempStock = BigDecimal.ZERO;
        BigDecimal picOpo = BigDecimal.ZERO;
        BigDecimal tempOpo = BigDecimal.ZERO;
        BigDecimal suzhouQc = BigDecimal.ZERO;
        BigDecimal rdBlkSuzhou = BigDecimal.ZERO;
        BigDecimal rdBlkTongling = BigDecimal.ZERO;
        BigDecimal rdBlkThailand = BigDecimal.ZERO;
        BigDecimal rdBlkHuaian = BigDecimal.ZERO;
        BigDecimal rdBlkSingapore = BigDecimal.ZERO;
        BigDecimal rdBlkTaiwan = BigDecimal.ZERO;
        BigDecimal suzhouShipped = BigDecimal.ZERO;
        BigDecimal rdSuzhouBase = BigDecimal.ZERO;
        BigDecimal rdTonglingBase = BigDecimal.ZERO;
        BigDecimal rdHuaianBase = BigDecimal.ZERO;
        BigDecimal rdThailandBase = BigDecimal.ZERO;
        BigDecimal rdSingaporeBase = BigDecimal.ZERO;
        BigDecimal rdTaiwanBase = BigDecimal.ZERO;
        BigDecimal mfgSuzhou = BigDecimal.ZERO;
        BigDecimal mfgTongling = BigDecimal.ZERO;
        BigDecimal mfgThailand = BigDecimal.ZERO;
        BigDecimal mfgTaiwan = BigDecimal.ZERO;
        BigDecimal mfgSingapore = BigDecimal.ZERO;
        BigDecimal chengdu = BigDecimal.ZERO;
        Map<String, BigDecimal> warehouse = new LinkedHashMap<String, BigDecimal>();

        void addSap(SapRow r) {
            if ("MFG".equals(r.line)) {
                mfgStockBase = mfgStockBase.add(r.stock);
                mfgPrpo = mfgPrpo.add(r.prpo);
                mfgPo = mfgPo.add(r.po);
                if ("苏州".equals(r.site) && "1000".equals(r.plant)) {
                    mfgSuzhou = mfgSuzhou.add(r.stock);
                } else if ("铜陵".equals(r.site)) {
                    mfgTongling = mfgTongling.add(r.stock);
                } else if ("泰国".equals(r.site)) {
                    mfgThailand = mfgThailand.add(r.stock);
                } else if ("台湾".equals(r.site)) {
                    mfgTaiwan = mfgTaiwan.add(r.stock);
                } else if ("新加坡".equals(r.site)) {
                    mfgSingapore = mfgSingapore.add(r.stock);
                }
            } else if ("RD".equals(r.line)) {
                rdStockBase = rdStockBase.add(r.stock);
                rdPrpo = rdPrpo.add(r.prpo);
                rdPoBase = rdPoBase.add(r.po);
                rdOpr = rdOpr.add(r.opr);
                rdShipped = rdShipped.add(r.shipped);
                if ("苏州".equals(r.site)) {
                    rdSuzhouBase = rdSuzhouBase.add(r.stock);
                    suzhouQc = suzhouQc.add(r.qc);
                    suzhouShipped = suzhouShipped.add(r.shipped);
                } else if ("铜陵".equals(r.site)) {
                    rdTonglingBase = rdTonglingBase.add(r.stock);
                } else if ("淮安".equals(r.site)) {
                    rdHuaianBase = rdHuaianBase.add(r.stock);
                } else if ("泰国".equals(r.site)) {
                    rdThailandBase = rdThailandBase.add(r.stock);
                } else if ("新加坡".equals(r.site)) {
                    rdSingaporeBase = rdSingaporeBase.add(r.stock);
                } else if ("台湾".equals(r.site)) {
                    rdTaiwanBase = rdTaiwanBase.add(r.stock);
                }
            } else if ("湃矽".equals(r.line)) {
                pixStock = pixStock.add(r.stock);
                pixPrpo = pixPrpo.add(r.prpo);
                pixPo = pixPo.add(r.po);
            }
            if ("成都".equals(r.site)) {
                chengdu = chengdu.add(r.stock);
            }
            for (MrpInvColumns.Col c : MrpInvColumns.warehouses()) {
                if (c.plant.equals(r.plant) && c.storage.equals(r.storage)) {
                    BigDecimal cur = warehouse.get(c.key);
                    warehouse.put(c.key, nz(cur).add(r.stock));
                }
            }
        }

        void addMes(MesRow r) {
            if ("RD".equals(r.line)) {
                rdBlocked = rdBlocked.add(r.qty);
                if ("苏州".equals(r.site)) {
                    rdBlkSuzhou = rdBlkSuzhou.add(r.qty);
                } else if ("铜陵".equals(r.site)) {
                    rdBlkTongling = rdBlkTongling.add(r.qty);
                } else if ("泰国".equals(r.site)) {
                    rdBlkThailand = rdBlkThailand.add(r.qty);
                } else if ("淮安".equals(r.site)) {
                    rdBlkHuaian = rdBlkHuaian.add(r.qty);
                } else if ("新加坡".equals(r.site)) {
                    rdBlkSingapore = rdBlkSingapore.add(r.qty);
                } else if ("台湾".equals(r.site)) {
                    rdBlkTaiwan = rdBlkTaiwan.add(r.qty);
                }
            } else if ("湃矽".equals(r.line)) {
                pixBlocked = pixBlocked.add(r.qty);
            } else if ("MFG".equals(r.line)) {
                mfgBlocked = mfgBlocked.add(r.qty);
            }
        }

        Map<String, Object> toRow(String pn, boolean inSap) {
            BigDecimal mfgStock = mfgStockBase.subtract(mfgBlocked);
            BigDecimal rdStock = rdStockBase.subtract(rdBlocked).add(rdShipped).add(tempStock);
            BigDecimal rdPo = rdPoBase.add(picOpo).add(tempOpo);
            BigDecimal rdSuzhou = rdSuzhouBase.subtract(rdBlkSuzhou).add(tempStock);
            BigDecimal rdTongling = rdTonglingBase.subtract(rdBlkTongling);
            BigDecimal rdHuaian = rdHuaianBase.subtract(rdBlkHuaian);
            BigDecimal rdThailand = rdThailandBase.subtract(rdBlkThailand);
            BigDecimal rdSingapore = rdSingaporeBase.subtract(rdBlkSingapore);
            BigDecimal rdTaiwan = rdTaiwanBase.subtract(rdBlkTaiwan);
            BigDecimal warehouseSum = BigDecimal.ZERO;
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("materialNo", pn);
            row.put("mfgStock", mfgStock);
            row.put("mfgPrpo", mfgPrpo);
            row.put("mfgPo", mfgPo);
            row.put("rdStock", rdStock);
            row.put("rdPrpo", rdPrpo);
            row.put("rdPo", rdPo);
            row.put("rdOpr", rdOpr);
            row.put("pixStock", pixStock);
            row.put("pixPrpo", pixPrpo);
            row.put("pixPo", pixPo);
            row.put("rdShipped", rdShipped);
            row.put("rdBlocked", rdBlocked);
            row.put("pixBlocked", pixBlocked);
            row.put("mfgBlocked", mfgBlocked);
            row.put("rdBlockedOpo", BigDecimal.ZERO);
            row.put("tempStock", tempStock);
            row.put("picOpo", picOpo);
            row.put("tempOpo", tempOpo);
            row.put("rdPnCheck", inSap ? pn : "");
            row.put("rdSuzhou", rdSuzhou);
            row.put("suzhouQc", suzhouQc);
            row.put("rdBlkSuzhou", rdBlkSuzhou);
            row.put("rdBlkTongling", rdBlkTongling);
            row.put("rdBlkThailand", rdBlkThailand);
            row.put("suzhouShipped", suzhouShipped);
            row.put("rdTongling", rdTongling);
            row.put("rdHuaian", rdHuaian);
            row.put("rdThailand", rdThailand);
            row.put("rdSingapore", rdSingapore);
            row.put("rdTaiwan", rdTaiwan);
            row.put("mfgSuzhou", mfgSuzhou);
            row.put("mfgTongling", mfgTongling);
            row.put("mfgThailand", mfgThailand);
            row.put("mfgTaiwan", mfgTaiwan);
            row.put("mfgSingapore", mfgSingapore);
            row.put("chengdu", chengdu);
            for (MrpInvColumns.Col c : MrpInvColumns.warehouses()) {
                BigDecimal v = nz(warehouse.get(c.key));
                warehouseSum = warehouseSum.add(v);
                row.put(c.key, v);
            }
            row.put("warehouseSum", warehouseSum);
            BigDecimal stockDiff = warehouseSum.subtract(rdStock).subtract(rdBlocked)
                    .add(suzhouQc).add(suzhouShipped).add(tempStock);
            row.put("stockDiff", stockDiff);
            row.put("lastDiff", stockDiff.subtract(suzhouQc));
            return row;
        }
    }
}
