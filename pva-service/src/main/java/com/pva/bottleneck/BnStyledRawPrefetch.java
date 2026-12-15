package com.pva.bottleneck;



import org.springframework.jdbc.core.JdbcTemplate;



import java.math.BigDecimal;

import java.util.HashMap;

import java.util.List;

import java.util.Map;

import java.util.concurrent.CompletableFuture;



/** 9 张源表导出数据（按 UploadUser 并行预取，避免串行 round-trip）。 */

final class BnStyledRawPrefetch {



    final List<Map<String, Object>> altGroupRows;

    final List<BnPeriodCol> prodPeriods;

    final Map<String, BigDecimal> prodQty;

    final List<Map<String, Object>> prodBaseRows;

    final List<Map<String, Object>> bomRows;

    final List<Map<String, Object>> materialRows;

    final List<BnPeriodCol> rdPeriods;

    final Map<String, BigDecimal> rdQty;

    final List<Map<String, Object>> rdBaseRows;

    final List<Map<String, Object>> inventoryRows;

    final List<Map<String, Object>> inventoryBlockRows;

    final List<BnPeriodCol> arrivalPeriods;

    final Map<String, BigDecimal> arrivalQty;

    final List<Map<String, Object>> arrivalBaseRows;

    final List<Map<String, Object>> locationRows;

    final Map<Integer, BnProdPlanPeriodCaption> prodPeriodCaptions;

    /** 到料已换成飞书共享数据（BnArrivalFromBitable 生效）时为 true。 */
    final boolean arrivalShared;



    private BnStyledRawPrefetch(List<Map<String, Object>> altGroupRows,

                                List<BnPeriodCol> prodPeriods, Map<String, BigDecimal> prodQty,

                                List<Map<String, Object>> prodBaseRows,

                                List<Map<String, Object>> bomRows, List<Map<String, Object>> materialRows,

                                List<BnPeriodCol> rdPeriods, Map<String, BigDecimal> rdQty,

                                List<Map<String, Object>> rdBaseRows,

                                List<Map<String, Object>> inventoryRows,

                                List<Map<String, Object>> inventoryBlockRows,

                                List<BnPeriodCol> arrivalPeriods, Map<String, BigDecimal> arrivalQty,

                                List<Map<String, Object>> arrivalBaseRows,

                                List<Map<String, Object>> locationRows,

                                Map<Integer, BnProdPlanPeriodCaption> prodPeriodCaptions,

                                boolean arrivalShared) {

        this.altGroupRows = altGroupRows;

        this.prodPeriods = prodPeriods;

        this.prodQty = prodQty;

        this.prodBaseRows = prodBaseRows;

        this.bomRows = bomRows;

        this.materialRows = materialRows;

        this.rdPeriods = rdPeriods;

        this.rdQty = rdQty;

        this.rdBaseRows = rdBaseRows;

        this.inventoryRows = inventoryRows;

        this.inventoryBlockRows = inventoryBlockRows;

        this.arrivalPeriods = arrivalPeriods;

        this.arrivalQty = arrivalQty;

        this.arrivalBaseRows = arrivalBaseRows;

        this.locationRows = locationRows;

        this.prodPeriodCaptions = prodPeriodCaptions;

        this.arrivalShared = arrivalShared;

    }

    /**
     * Java 侧缺口/风险计算与表内「到料计划」Sheet 必须同源。
     * 飞书共享到料生效时，把同一份数据灌进 {@code periodQty}；
     * 否则会出现「进了瓶颈汇总但备注公式算不出风险」（两边到料口径不一致）。
     */
    void applySharedArrivalTo(BnPeriodQtyValues periodQty) {
        if (arrivalShared) {
            periodQty.overrideArrival(arrivalBaseRows, arrivalQty);
        }
    }



    static BnStyledRawPrefetch load(JdbcTemplate jdbc, String user) {

        CompletableFuture<List<Map<String, Object>>> altFuture = BnExportPrefetch.supplyAsync(() ->

                BnUserDataScope.queryForList(jdbc,

                        "SELECT BomMaterialNo,Category,Supplier,AltGroup,Remark FROM dbo.BN_AltGroup "

                                + "WHERE UploadUser=? ORDER BY Id", user));

        CompletableFuture<List<BnPeriodCol>> prodPeriodFuture = BnExportPrefetch.supplyAsync(() ->

                BnPeriodCol.load(jdbc, "BN_ProdPlan", user, BnSheetLayout.ProdPlan.FIRST_PERIOD_COL));

        CompletableFuture<Map<String, BigDecimal>> prodQtyFuture = BnExportPrefetch.supplyAsync(() ->

                loadQtyMap(jdbc, "SELECT RowNo, PeriodLabel, QtyValue FROM dbo.BN_ProdPlan WHERE UploadUser=?", user));

        CompletableFuture<List<Map<String, Object>>> prodBaseFuture = BnExportPrefetch.supplyAsync(() ->

                BnUserDataScope.queryForList(jdbc,

                        "SELECT RowNo, Factory, ModelName, ProcessStage, MAX(Remark) AS Remark, "
                                + "MAX(ProjectAux) AS ProjectAux, MAX(SheetTitle) AS SheetTitle "
                                + "FROM dbo.BN_ProdPlan WHERE UploadUser=? "
                                + "GROUP BY RowNo, Factory, ModelName, ProcessStage ORDER BY RowNo", user));

        CompletableFuture<Map<Integer, BnProdPlanPeriodCaption>> prodCapFuture = BnExportPrefetch.supplyAsync(

                () -> loadProdPeriodCaptions(jdbc, user));

        CompletableFuture<List<Map<String, Object>>> bomFuture = BnExportPrefetch.supplyAsync(() ->

                BnUserDataScope.queryForList(jdbc,

                        "SELECT ModelName,ProjectCode,ProcessOrPcba,PcbaEvbVer,TopPn,ParentPn,MaterialNo,MaterialRev,"

                                + "OwnerName,PartType,Description,Qty,ScrapRate,Supplier,Remark,AlternateGroup,Priority,"

                                + "MaterialPhase,CocItem,BmType,IsDo,GroupNo FROM dbo.BN_BomList "

                                + "WHERE UploadUser=? ORDER BY Id", user));

        CompletableFuture<List<Map<String, Object>>> matFuture = BnExportPrefetch.supplyAsync(() ->

                BnUserDataScope.queryForList(jdbc,

                        "SELECT CreateDate,MaterialNo,MaterialRev,MaterialDesc,PurchaseGroupDesc,MrpControllerName,"

                                + "Manufacturer,BaseUnit,EvalScope,MinOrderQty,MinPackQty,DeliveryDays,ReceiptProcessDays,"

                                + "MaterialGroup,CategoryL1,CategoryL2,CategoryL3,MaterialAttrDesc,AssemblyScrapRate,"

                                + "InHouseMake,PlantStatus,PriceControl,LeadTimeDays FROM dbo.BN_MaterialMaster "

                                + "WHERE UploadUser=? ORDER BY Id", user));

        CompletableFuture<List<BnPeriodCol>> rdPeriodFuture = BnExportPrefetch.supplyAsync(() ->

                BnPeriodCol.load(jdbc, "BN_RdDemand", user, BnSheetLayout.RdDemand.FIRST_PERIOD_COL));

        CompletableFuture<Map<String, BigDecimal>> rdQtyFuture = BnExportPrefetch.supplyAsync(() ->

                loadQtyMap(jdbc, "SELECT RowNo, PeriodLabel, QtyValue FROM dbo.BN_RdDemand WHERE UploadUser=?", user));

        CompletableFuture<List<Map<String, Object>>> rdBaseFuture = BnExportPrefetch.supplyAsync(() ->

                BnUserDataScope.queryForList(jdbc,

                        "SELECT DISTINCT RowNo, ModelName, ProjectCode, ProcessOrPcba, PcbaEvbVer, TopPn, ParentPn, "

                                + "BomMaterialNo, VersionRev, OwnerName, PartType, Description, QtyBom, ScrapRate, Supplier, "

                                + "Remark, AltGroup, Priority, MaterialPhase, AltGroupLarge "

                                + "FROM dbo.BN_RdDemand WHERE UploadUser=? ORDER BY RowNo", user));

        CompletableFuture<List<Map<String, Object>>> invFuture = BnExportPrefetch.supplyAsync(() ->

                BnUserDataScope.queryForList(jdbc,

                        "SELECT Plant,MaterialNo,MaterialRev,MaterialDesc,ModelName,StorageLocation,StorageDesc,"

                                + "MesQcStock,StockQty,ReservedQty,StockTotal,ExternalOrder,PrPoInReview,RdOpr,"

                                + "PoInExecution,UnitPrice,ShippedQty,InTransitQty,SoOpen,LineSide,Site,OpoTotal,AuxKey "

                                + "FROM dbo.BN_Inventory WHERE UploadUser=? ORDER BY Id", user));

        CompletableFuture<List<Map<String, Object>>> invBlockFuture = BnExportPrefetch.supplyAsync(() ->

                BnUserDataScope.queryForList(jdbc,

                        "SELECT Plant,StockInTime,MaterialNo,MaterialRev,Barcode,StorageLocation,ShortDesc,Qty,"

                                + "VendorCode,VendorName,BatchNo,IncomingDate,StrLocation,ValidityDate,OriginalFactory,"

                                + "OriginalFactoryName,MfrPn,MaterialMpn,IsBlocked FROM dbo.BN_InventoryBlock "

                                + "WHERE UploadUser=? ORDER BY Id", user));

        CompletableFuture<List<BnPeriodCol>> arrPeriodFuture = BnExportPrefetch.supplyAsync(() ->

                BnPeriodCol.load(jdbc, "BN_ArrivalPlan", user, BnSheetLayout.ArrivalPlan.FIRST_PERIOD_COL));

        CompletableFuture<List<BnPeriodCol>> arrOrphanLabelFuture = BnExportPrefetch.supplyAsync(() ->

                BnPeriodCol.loadLabelsWithoutColNo(jdbc, "BN_ArrivalPlan", user));

        CompletableFuture<Map<String, BigDecimal>> arrQtyFuture = BnExportPrefetch.supplyAsync(() ->

                loadQtyMap(jdbc, "SELECT RowNo, PeriodLabel, QtyValue FROM dbo.BN_ArrivalPlan WHERE UploadUser=?", user));

        CompletableFuture<List<Map<String, Object>>> arrBaseFuture = BnExportPrefetch.supplyAsync(() ->

                BnUserDataScope.queryForList(jdbc,

                        "SELECT DISTINCT RowNo, MaterialNo FROM dbo.BN_ArrivalPlan WHERE UploadUser=? "

                                + "ORDER BY MaterialNo, RowNo", user));

        CompletableFuture<List<Map<String, Object>>> locFuture = BnExportPrefetch.supplyAsync(() ->

                BnUserDataScope.queryForList(jdbc,

                        "SELECT Plant,StorageLocation,StorageDesc,AuxKey,Department,CampusOwnership "

                                + "FROM dbo.BN_LocationOwner WHERE UploadUser=? ORDER BY Id", user));

        CompletableFuture.allOf(altFuture, prodPeriodFuture, prodQtyFuture, prodBaseFuture, prodCapFuture, bomFuture,
                matFuture, rdPeriodFuture, rdQtyFuture, rdBaseFuture, invFuture, invBlockFuture, arrPeriodFuture,
                arrOrphanLabelFuture, arrQtyFuture, arrBaseFuture, locFuture).join();

        List<BnPeriodCol> prodPeriods = prodPeriodFuture.join();
        List<BnPeriodCol> rdPeriods = rdPeriodFuture.join();
        List<BnPeriodCol> arrivalPeriods = BnPeriodCol.arrivalExportPeriods(
                arrPeriodFuture.join(), prodPeriods, rdPeriods, arrOrphanLabelFuture.join());
        Map<String, BigDecimal> arrivalQty = arrQtyFuture.join();
        List<Map<String, Object>> arrivalBaseRows = arrBaseFuture.join();
        BnArrivalFromBitable.Filled fromBitable = BnArrivalFromBitable.tryFill(jdbc, prodPeriods);
        if (fromBitable != null) {
            arrivalPeriods = fromBitable.periods;
            arrivalQty = fromBitable.qty;
            arrivalBaseRows = fromBitable.rows;
        }

        return new BnStyledRawPrefetch(

                altFuture.join(), prodPeriods, prodQtyFuture.join(), prodBaseFuture.join(),

                bomFuture.join(), matFuture.join(), rdPeriods, rdQtyFuture.join(), rdBaseFuture.join(),

                invFuture.join(), invBlockFuture.join(), arrivalPeriods, arrivalQty,

                arrivalBaseRows, locFuture.join(), prodCapFuture.join(), fromBitable != null);

    }



    private static Map<Integer, BnProdPlanPeriodCaption> loadProdPeriodCaptions(JdbcTemplate jdbc, String user) {
        List<Map<String, Object>> list = BnUserDataScope.queryForList(jdbc,
                "SELECT PeriodColNo, MAX(PeriodRow1Caption) AS Row1, MAX(PeriodRow2Caption) AS Row2, "
                        + "MAX(PeriodRow3Caption) AS Row3 FROM dbo.BN_ProdPlan WHERE UploadUser=? "
                        + "AND PeriodColNo IS NOT NULL GROUP BY PeriodColNo", user);
        Map<Integer, BnProdPlanPeriodCaption> map = new HashMap<>();
        for (Map<String, Object> row : list) {
            Object col = row.get("PeriodColNo");
            if (col == null) {
                continue;
            }
            int periodCol = ((Number) col).intValue();
            map.put(periodCol, new BnProdPlanPeriodCaption(str(row.get("Row1")), str(row.get("Row2")),
                    str(row.get("Row3"))));
        }
        return map;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static Map<String, BigDecimal> loadQtyMap(JdbcTemplate jdbc, String sql, String user) {

        List<Map<String, Object>> list = BnUserDataScope.queryForList(jdbc, sql, user);

        Map<String, BigDecimal> map = new HashMap<String, BigDecimal>((int) (list.size() / 0.75f) + 1);

        for (Map<String, Object> row : list) {

            String key = row.get("RowNo") + "\t"

                    + BnPeriodUtil.canonicalPeriodLabel(String.valueOf(row.get("PeriodLabel")));

            Object val = row.get("QtyValue");

            if (val instanceof BigDecimal) {

                map.put(key, (BigDecimal) val);

            } else if (val != null) {

                map.put(key, new BigDecimal(String.valueOf(val)));

            }

        }

        return map;

    }

}


