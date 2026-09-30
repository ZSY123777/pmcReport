package com.pva.bottleneck;

import java.util.HashMap;
import java.util.Map;

/** BulkCopy 列元数据须与 dbo.BN_* 表定义一致。 */
final class BnColumnMeta {

    private static final Map<String, Integer> NVARCHAR_LEN = new HashMap<String, Integer>();

    static {
        put("Factory", 50);
        put("ModelName", 300);
        put("ProcessStage", 100);
        put("PeriodLabel", 80);
        put("UploadUser", 80);
        put("SheetName", 50);
        put("BomMaterialNo", 80);
        put("Category", 100);
        put("Supplier", 500);
        put("AltGroup", 80);
        put("Remark", 500);
        put("SheetTitle", 31);
        put("ProjectAux", 500);
        put("PeriodRow1Caption", 80);
        put("PeriodRow2Caption", 80);
        put("PeriodRow3Caption", 80);
        put("ProjectCode", 80);
        put("ProcessOrPcba", 120);
        put("PcbaEvbVer", 80);
        put("TopPn", 80);
        put("ParentPn", 80);
        put("MaterialNo", 80);
        put("MaterialRev", 40);
        put("OwnerName", 80);
        put("PartType", 120);
        put("Description", 500);
        put("ScrapRate", 500);
        put("AlternateGroup", 80);
        put("Priority", 40);
        put("MaterialPhase", 80);
        put("CocItem", 80);
        put("BmType", 80);
        put("IsDo", 20);
        put("GroupNo", 40);
        put("CreateDate", 40);
        put("MaterialDesc", 500);
        put("PurchaseGroupDesc", 80);
        put("MrpControllerName", 80);
        put("Manufacturer", 120);
        put("BaseUnit", 20);
        put("EvalScope", 40);
        put("MaterialGroup", 40);
        put("CategoryL1", 80);
        put("CategoryL2", 80);
        put("CategoryL3", 80);
        put("MaterialAttrDesc", 120);
        put("InHouseMake", 20);
        put("PlantStatus", 40);
        put("PriceControl", 20);
        put("VersionRev", 40);
        put("AltGroupLarge", 120);
        put("AltGroupLargePriority", 40);
        put("Plant", 20);
        put("StorageLocation", 40);
        put("StorageDesc", 200);
        put("LineSide", 40);
        put("Site", 80);
        put("AuxKey", 80);
        put("StockInTime", 40);
        put("Barcode", 80);
        put("ShortDesc", 200);
        put("VendorCode", 40);
        put("VendorName", 200);
        put("BatchNo", 80);
        put("IncomingDate", 40);
        put("StrLocation", 40);
        put("ValidityDate", 40);
        put("OriginalFactory", 80);
        put("OriginalFactoryName", 200);
        put("MfrPn", 80);
        put("MaterialMpn", 80);
        put("IsBlocked", 10);
        put("Department", 80);
        put("CampusOwnership", 80);
        put("AuxFormula", 80);
        put("ProjectListName", 300);
        put("ProjectGroup", 80);
        put("MaterialType", 80);
        put("PeriodGroup", 80);
        put("Mc", 80);
        put("QtyBom", 40);
        put("DemandUsage", 40);
        put("QtyValue", 40);
        put("VersionNo", 20);
        put("Item", 40);
        put("PeriodKind", 20);
        put("ProjectType", 80);
        put("PC", 80);
        put("ProductFamily", 120);
        put("PM", 80);
        put("ProjectName", 300);
        put("BatchQty", 40);
        put("LineType", 80);
        put("ProcessSub", 80);
        put("JoinColA", 500);
        put("JoinColB", 500);
        put("JoinColC", 500);
        put("JoinColD", 500);
        put("PriorityLevel", 40);
        put("YieldValue", 40);
    }

    private BnColumnMeta() {
    }

    static int nvarcharLength(String column) {
        Integer len = NVARCHAR_LEN.get(column);
        return len == null ? 200 : len;
    }

    static int decimalScale(String column) {
        if ("Qty".equals(column) || "QtyBom".equals(column) || "DemandUsage".equals(column)
                || "UnitPrice".equals(column) || "AssemblyScrapRate".equals(column)) {
            return 6;
        }
        if ("YieldValue".equals(column)) {
            return 6;
        }
        if ("QtyValue".equals(column)) {
            return 4;
        }
        return 4;
    }

    private static void put(String column, int length) {
        NVARCHAR_LEN.put(column, length);
    }
}
