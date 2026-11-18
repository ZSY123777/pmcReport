package com.pva.bottleneck;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class BnSheetNames {

    public static final String ALT_GROUP = "大替代组";
    public static final String PROD_PLAN = "投产计划";
    public static final String BOM_LIST = "BOM清单";
    public static final String MATERIAL_MASTER = "物料主数据";
    public static final String RD_DEMAND = "RD总需求";
    public static final String INVENTORY = "库存数据";
    public static final String INVENTORY_BLOCK = "库存禁用";
    public static final String ARRIVAL_PLAN = "到料计划";
    public static final String LOCATION_OWNER = "库位归属";
    public static final String RULES_DEFINITION = "规则定义";

    private static final List<String> RAW_SHEETS = Collections.unmodifiableList(Arrays.asList(
            ALT_GROUP, PROD_PLAN, BOM_LIST, MATERIAL_MASTER, RD_DEMAND,
            INVENTORY, INVENTORY_BLOCK, ARRIVAL_PLAN, LOCATION_OWNER));

    /** 瓶颈页上传可落库的源表（不含 RD总需求：周量走「RD需求汇总」页 BN_DemandSummary）。 */
    private static final List<String> IMPORT_SHEETS = Collections.unmodifiableList(Arrays.asList(
            ALT_GROUP, PROD_PLAN, BOM_LIST, MATERIAL_MASTER,
            INVENTORY, INVENTORY_BLOCK, ARRIVAL_PLAN, LOCATION_OWNER));

    private static final Map<String, String> TABLE_BY_SHEET = new LinkedHashMap<String, String>();

    static {
        TABLE_BY_SHEET.put(ALT_GROUP, "BN_AltGroup");
        TABLE_BY_SHEET.put(PROD_PLAN, "BN_ProdPlan");
        TABLE_BY_SHEET.put(BOM_LIST, "BN_BomList");
        TABLE_BY_SHEET.put(MATERIAL_MASTER, "BN_MaterialMaster");
        TABLE_BY_SHEET.put(RD_DEMAND, "BN_RdDemand");
        TABLE_BY_SHEET.put(INVENTORY, "BN_Inventory");
        TABLE_BY_SHEET.put(INVENTORY_BLOCK, "BN_InventoryBlock");
        TABLE_BY_SHEET.put(ARRIVAL_PLAN, "BN_ArrivalPlan");
        TABLE_BY_SHEET.put(LOCATION_OWNER, "BN_LocationOwner");
    }

    private BnSheetNames() {
    }

    public static List<String> rawSheets() {
        return RAW_SHEETS;
    }

    public static List<String> bottleneckImportSheets() {
        return IMPORT_SHEETS;
    }

    public static boolean isBottleneckImportSheet(String sheetName) {
        return IMPORT_SHEETS.contains(sheetName);
    }

    public static String tableForSheet(String sheetName) {
        return TABLE_BY_SHEET.get(sheetName);
    }
}
