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

                                List<Map<String, Object>> locationRows) {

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

    }



    static BnStyledRawPrefetch load(JdbcTemplate jdbc, String user) {

        CompletableFuture<List<Map<String, Object>>> altFuture = CompletableFuture.supplyAsync(() ->

                BnUserDataScope.queryForList(jdbc,

                        "SELECT BomMaterialNo,Category,Supplier,AltGroup,Remark FROM dbo.BN_AltGroup "

                                + "WHERE UploadUser=? ORDER BY Id", user));

        CompletableFuture<List<BnPeriodCol>> prodPeriodFuture = CompletableFuture.supplyAsync(() ->

                BnPeriodCol.load(jdbc, "BN_ProdPlan", user, BnSheetLayout.ProdPlan.FIRST_PERIOD_COL));

        CompletableFuture<Map<String, BigDecimal>> prodQtyFuture = CompletableFuture.supplyAsync(() ->

                loadQtyMap(jdbc, "SELECT RowNo, PeriodLabel, QtyValue FROM dbo.BN_ProdPlan WHERE UploadUser=?", user));

        CompletableFuture<List<Map<String, Object>>> prodBaseFuture = CompletableFuture.supplyAsync(() ->

                BnUserDataScope.queryForList(jdbc,

                        "SELECT DISTINCT RowNo, Factory, ModelName, ProcessStage FROM dbo.BN_ProdPlan "

                                + "WHERE UploadUser=? ORDER BY RowNo", user));

        CompletableFuture<List<Map<String, Object>>> bomFuture = CompletableFuture.supplyAsync(() ->

                BnUserDataScope.queryForList(jdbc,

                        "SELECT ModelName,ProjectCode,ProcessOrPcba,PcbaEvbVer,TopPn,ParentPn,MaterialNo,MaterialRev,"

                                + "OwnerName,PartType,Description,Qty,ScrapRate,Supplier,Remark,AlternateGroup,Priority,"

                                + "MaterialPhase,CocItem,BmType,IsDo,GroupNo FROM dbo.BN_BomList "

                                + "WHERE UploadUser=? ORDER BY Id", user));

        CompletableFuture<List<Map<String, Object>>> matFuture = CompletableFuture.supplyAsync(() ->

                BnUserDataScope.queryForList(jdbc,

                        "SELECT CreateDate,MaterialNo,MaterialRev,MaterialDesc,PurchaseGroupDesc,MrpControllerName,"

                                + "Manufacturer,BaseUnit,EvalScope,MinOrderQty,MinPackQty,DeliveryDays,ReceiptProcessDays,"

                                + "MaterialGroup,CategoryL1,CategoryL2,CategoryL3,MaterialAttrDesc,AssemblyScrapRate,"

                                + "InHouseMake,PlantStatus,PriceControl,LeadTimeDays FROM dbo.BN_MaterialMaster "

                                + "WHERE UploadUser=? ORDER BY Id", user));

        CompletableFuture<List<BnPeriodCol>> rdPeriodFuture = CompletableFuture.supplyAsync(() ->

                BnPeriodCol.load(jdbc, "BN_RdDemand", user, BnSheetLayout.RdDemand.FIRST_PERIOD_COL));

        CompletableFuture<Map<String, BigDecimal>> rdQtyFuture = CompletableFuture.supplyAsync(() ->

                loadQtyMap(jdbc, "SELECT RowNo, PeriodLabel, QtyValue FROM dbo.BN_RdDemand WHERE UploadUser=?", user));

        CompletableFuture<List<Map<String, Object>>> rdBaseFuture = CompletableFuture.supplyAsync(() ->

                BnUserDataScope.queryForList(jdbc,

                        "SELECT DISTINCT RowNo, ModelName, ProjectCode, ProcessOrPcba, PcbaEvbVer, TopPn, ParentPn, "

                                + "BomMaterialNo, VersionRev, OwnerName, PartType, Description, QtyBom, ScrapRate, Supplier, "

                                + "Remark, AltGroup, Priority, MaterialPhase, AltGroupLarge "

                                + "FROM dbo.BN_RdDemand WHERE UploadUser=? ORDER BY RowNo", user));

        CompletableFuture<List<Map<String, Object>>> invFuture = CompletableFuture.supplyAsync(() ->

                BnUserDataScope.queryForList(jdbc,

                        "SELECT Plant,MaterialNo,MaterialRev,MaterialDesc,ModelName,StorageLocation,StorageDesc,"

                                + "MesQcStock,StockQty,ReservedQty,StockTotal,ExternalOrder,PrPoInReview,RdOpr,"

                                + "PoInExecution,UnitPrice,ShippedQty,InTransitQty,SoOpen,LineSide,Site,OpoTotal,AuxKey "

                                + "FROM dbo.BN_Inventory WHERE UploadUser=? ORDER BY Id", user));

        CompletableFuture<List<Map<String, Object>>> invBlockFuture = CompletableFuture.supplyAsync(() ->

                BnUserDataScope.queryForList(jdbc,

                        "SELECT Plant,StockInTime,MaterialNo,MaterialRev,Barcode,StorageLocation,ShortDesc,Qty,"

                                + "VendorCode,VendorName,BatchNo,IncomingDate,StrLocation,ValidityDate,OriginalFactory,"

                                + "OriginalFactoryName,MfrPn,MaterialMpn,IsBlocked FROM dbo.BN_InventoryBlock "

                                + "WHERE UploadUser=? ORDER BY Id", user));

        CompletableFuture<List<BnPeriodCol>> arrPeriodFuture = CompletableFuture.supplyAsync(() ->

                BnPeriodCol.load(jdbc, "BN_ArrivalPlan", user, BnSheetLayout.ArrivalPlan.FIRST_PERIOD_COL));

        CompletableFuture<Map<String, BigDecimal>> arrQtyFuture = CompletableFuture.supplyAsync(() ->

                loadQtyMap(jdbc, "SELECT RowNo, PeriodLabel, QtyValue FROM dbo.BN_ArrivalPlan WHERE UploadUser=?", user));

        CompletableFuture<List<Map<String, Object>>> arrBaseFuture = CompletableFuture.supplyAsync(() ->

                BnUserDataScope.queryForList(jdbc,

                        "SELECT DISTINCT RowNo, MaterialNo FROM dbo.BN_ArrivalPlan WHERE UploadUser=? "

                                + "ORDER BY MaterialNo, RowNo", user));

        CompletableFuture<List<Map<String, Object>>> locFuture = CompletableFuture.supplyAsync(() ->

                BnUserDataScope.queryForList(jdbc,

                        "SELECT Plant,StorageLocation,StorageDesc,AuxKey,Department,CampusOwnership "

                                + "FROM dbo.BN_LocationOwner WHERE UploadUser=? ORDER BY Id", user));

        CompletableFuture.allOf(altFuture, prodPeriodFuture, prodQtyFuture, prodBaseFuture, bomFuture, matFuture,

                rdPeriodFuture, rdQtyFuture, rdBaseFuture, invFuture, invBlockFuture, arrPeriodFuture, arrQtyFuture,

                arrBaseFuture, locFuture).join();

        return new BnStyledRawPrefetch(

                altFuture.join(), prodPeriodFuture.join(), prodQtyFuture.join(), prodBaseFuture.join(),

                bomFuture.join(), matFuture.join(), rdPeriodFuture.join(), rdQtyFuture.join(), rdBaseFuture.join(),

                invFuture.join(), invBlockFuture.join(), arrPeriodFuture.join(), arrQtyFuture.join(),

                arrBaseFuture.join(), locFuture.join());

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


