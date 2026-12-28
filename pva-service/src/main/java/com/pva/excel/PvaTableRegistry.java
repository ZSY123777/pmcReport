package com.pva.excel;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static com.pva.excel.ColumnType.DATE;
import static com.pva.excel.ColumnType.DECIMAL;
import static com.pva.excel.ColumnType.INT;
import static com.pva.excel.ColumnType.STRING;

public final class PvaTableRegistry {

    private static final Map<String, TableSpec> SPECS;

    static {
        Map<String, TableSpec> map = new LinkedHashMap<String, TableSpec>();
        map.put("doWip", doWip());
        map.put("opo", opo());
        map.put("rdInventory", rdInventory());
        map.put("rdConsume", rdConsume());
        map.put("rdWorkOrder", rdWorkOrder());
        map.put("wip", wip());
        map.put("pr", pr());
        map.put("doWipProject", doWipProject());
        map.put("projectList", projectList());
        map.put("projectBudget", projectBudget());
        map.put("bomCatalog", bomCatalog());
        map.put("evbBom", evbBom());
        map.put("materialMaster", materialMaster());
        map.put("sapInventory", sapInventory());
        map.put("materialProject", materialProject());
        map.put("opoProject", opoProject());
        map.put("materialCategory", materialCategory());
        map.put("plantWarehouse", plantWarehouse());
        SPECS = Collections.unmodifiableMap(map);
    }

    private PvaTableRegistry() {
    }

    public static TableSpec require(String key) {
        TableSpec spec = SPECS.get(key);
        if (spec == null) {
            throw new IllegalArgumentException("未知表类型: " + key);
        }
        return spec;
    }

    public static Map<String, TableSpec> all() {
        return SPECS;
    }

    public static int headerHitThreshold(TableSpec spec) {
        if ("materialProject".equals(spec.getKey()) || "opoProject".equals(spec.getKey())) {
            return 2;
        }
        if ("wip".equals(spec.getKey()) || "bomCatalog".equals(spec.getKey())
                || "rdInventory".equals(spec.getKey())) {
            return 8;
        }
        return Math.min(5, spec.getColumns().size());
    }

    public static boolean matchesHeader(TableSpec spec, ColumnDef column, String header) {
        String expected = CellValues.normalizeHeader(column.getExcelHeader());
        String normalized = CellValues.normalizeHeader(header);
        if (normalized.isEmpty()) {
            return false;
        }
        if (expected.equals(normalized)) {
            return true;
        }
        String db = column.getDbColumn();
        if ("rdInventory".equals(spec.getKey()) || "opo".equals(spec.getKey())) {
            if ("ProjectName".equals(db)) {
                return "项目".equals(normalized) || "项目名称".equals(normalized);
            }
            if ("ProjectNo".equals(db)) {
                return "项目号".equals(normalized) || "项目编号".equals(normalized);
            }
        }
        if ("materialMaster".equals(spec.getKey())) {
            return matchesMaterialMasterHeader(db, normalized);
        }
        if ("rdInventory".equals(spec.getKey())) {
            return matchesInventoryHeader(db, normalized);
        }
        if ("wip".equals(spec.getKey())) {
            return matchesWipHeader(db, normalized);
        }
        if ("bomCatalog".equals(spec.getKey())) {
            return matchesBomHeader(db, normalized);
        }
        if ("opoProject".equals(spec.getKey())) {
            if ("MaterialNo".equals(db)) {
                return "物料".equals(normalized) || "物料编码".equals(normalized)
                        || "料号".equals(normalized) || "SAP料号".equals(normalized);
            }
            if ("ProjectName".equals(db)) {
                return "项目".equals(normalized) || "项目名称".equals(normalized);
            }
            if ("ProjectNo".equals(db)) {
                return "项目号".equals(normalized) || "项目编号".equals(normalized)
                        || "项目代码".equals(normalized);
            }
            return false;
        }
        if (!"materialProject".equals(spec.getKey())) {
            return false;
        }
        if ("MaterialNo".equals(db)) {
            return "物料".equals(normalized) || "物料编码".equals(normalized)
                    || "料号".equals(normalized) || "SAP料号".equals(normalized);
        }
        if ("ProjectNo".equals(db)) {
            return "项目".equals(normalized) || "项目名称".equals(normalized)
                    || "项目编号".equals(normalized) || "项目代码".equals(normalized)
                    || "项目描述".equals(normalized) || "维护项目号".equals(normalized)
                    || "维护项目名称".equals(normalized);
        }
        if ("MatchType".equals(db)) {
            String upper = normalized.toUpperCase();
            return "匹配".equals(normalized) || "用途".equals(normalized)
                    || "抓取".equals(normalized) || "类型".equals(normalized)
                    || "库存".equals(normalized) || "OPO".equals(upper)
                    || upper.contains("OPO") || normalized.contains("库存");
        }
        return false;
    }

    private static boolean matchesMaterialMasterHeader(String db, String n) {
        if ("MaterialNo".equals(db)) {
            return "物料".equals(n) || "物料号".equals(n) || "料号".equals(n)
                    || "物料编号".equals(n) || "SAP料号".equals(n);
        }
        if ("CategoryL3".equals(db)) {
            return "三级品类".equals(n) || "3级品类".equals(n) || "品类三".equals(n)
                    || "三级分类".equals(n);
        }
        if ("CategoryL1".equals(db)) {
            return "一级品类".equals(n) || "1级品类".equals(n);
        }
        if ("CategoryL2".equals(db)) {
            return "二级品类".equals(n) || "2级品类".equals(n);
        }
        return false;
    }

    private static boolean matchesInventoryHeader(String db, String n) {
        if ("MaterialField".equals(db)) {
            return "类".equals(n) || "物料字段".equals(n);
        }
        if ("MaterialNo".equals(db)) {
            return "物料".equals(n) || "物料号".equals(n) || "料号".equals(n);
        }
        if ("StorageLocation".equals(db)) {
            return "库位".equals(n) || "仓库".equals(n);
        }
        if ("StorageLocationDesc".equals(db)) {
            return "库位描述".equals(n) || "描述".equals(n);
        }
        if ("StockQty".equals(db)) {
            return "库存数量".equals(n) || "数量".equals(n);
        }
        if ("Qty0To30Days".equals(db)) {
            return n.equals("0~30天") || n.equals("30天内");
        }
        if ("Qty31To60Days".equals(db)) {
            return n.equals("31~60天") || n.equals("31-60天");
        }
        if ("Qty61To90Days".equals(db)) {
            return n.contains("61") && n.contains("90") && !n.contains("金额");
        }
        if ("Qty91To180Days".equals(db)) {
            return (n.contains("91") && n.contains("180") && !n.contains("金额"))
                    || n.equals("180天内");
        }
        if ("Qty181To360Days".equals(db)) {
            return n.contains("181") && n.contains("360") && !n.contains("金额");
        }
        if ("Qty361To540Days".equals(db)) {
            return n.contains("361") && n.contains("540") && !n.contains("金额");
        }
        if ("QtyOver541Days".equals(db)) {
            return n.contains("541") && !n.contains("金额");
        }
        if ("GroupTotalAmt".equals(db)) {
            return "集团总金额".equals(n) || "价值".equals(n);
        }
        if ("Amt61To90Days".equals(db)) {
            return n.contains("61") && n.contains("90") && n.contains("金额")
                    || n.equals("90天内金额");
        }
        if ("ConsumeRule".equals(db)) {
            return "消耗规则".equals(n) || "消耗逻辑".equals(n);
        }
        if ("MaterialBelong".equals(db)) {
            return "物料归属".equals(n);
        }
        if ("Advice".equals(db)) {
            return "处理建议".equals(n);
        }
        if ("PrevConsumeRule".equals(db)) {
            return "上期消耗规则".equals(n) || "上月消耗规则".equals(n);
        }
        if ("SharedType".equals(db)) {
            return n.startsWith("公用");
        }
        if ("Remark".equals(db)) {
            return "备注".equals(n);
        }
        if ("ConsumeRemark".equals(db)) {
            return "消耗原因备注".equals(n) || "消耗备注".equals(n);
        }
        return false;
    }

    private static boolean matchesWipHeader(String db, String n) {
        if ("ProjectCode".equals(db)) {
            return "项目代码".equals(n) || "项目号".equals(n) || "项目编号".equals(n);
        }
        if ("WipTotalAmt".equals(db)) {
            return n.contains("WIP总金额") && !n.contains("上周");
        }
        if ("Plant".equals(db)) {
            return "工厂".equals(n) || "工厂代码".equals(n);
        }
        if ("MaterialNo".equals(db)) {
            return "料号".equals(n) || "物料号".equals(n) || "物料编号".equals(n);
        }
        if ("WoNo".equals(db)) {
            return "工单编号".equals(n) || "工单号".equals(n);
        }
        if ("StdCostMovingAvg".equals(db)) {
            return n.contains("移动均价");
        }
        if ("StdCostLatestPo".equals(db)) {
            return n.contains("最新采购价");
        }
        return false;
    }

    private static boolean matchesBomHeader(String db, String n) {
        if ("Model".equals(db)) {
            return "机种".equals(n) || "使用机种".equals(n);
        }
        if ("ProcessPcbaPn".equals(db)) {
            return n.contains("制程端") || n.contains("PCBA料号");
        }
        if ("PcbaEvbVersion".equals(db)) {
            return n.contains("PCBA") && n.contains("版本")
                    || n.contains("EVB") && n.contains("版本")
                    || "PCBA/EVB版本".equals(n);
        }
        if ("MaterialNo".equals(db)) {
            return "BOM料号".equals(n) || "物料号".equals(n) || "料号".equals(n);
        }
        if ("BomVersion".equals(db)) {
            return "版本ver".equals(n) || "版本version".equals(n)
                    || (n.contains("版本") && n.toLowerCase().contains("version"));
        }
        if ("PartType".equals(db)) {
            return "PartType".equalsIgnoreCase(n) || "Part_Type".equalsIgnoreCase(n)
                    || "PartType".equals(n);
        }
        if ("QtyBom".equals(db)) {
            return n.contains("Qty") && n.toUpperCase().contains("BOM");
        }
        if ("Supplier".equals(db)) {
            return "Suppier".equalsIgnoreCase(n) || "Supplier".equalsIgnoreCase(n);
        }
        if ("AlternateGroup".equals(db)) {
            return (n.contains("替代组") && !n.contains("大替代"))
                    || n.equalsIgnoreCase("AlternateGroup");
        }
        if ("Priority".equals(db)) {
            return n.contains("优先级") || n.equalsIgnoreCase("Priority");
        }
        if ("MaterialPhase".equals(db)) {
            return n.contains("材料阶段") || n.equalsIgnoreCase("MaterialPhase");
        }
        if ("TopPn".equals(db)) {
            return "TopPN".equalsIgnoreCase(n) || "TopPn".equalsIgnoreCase(n);
        }
        if ("ParentPn".equals(db)) {
            return "ParentPN".equalsIgnoreCase(n) || "ParentPn".equalsIgnoreCase(n);
        }
        if ("Description".equals(db)) {
            return "描述".equals(n) || "描述Description".equalsIgnoreCase(n)
                    || "Description".equalsIgnoreCase(n);
        }
        if ("MainAlternateGroup".equals(db)) {
            return "大替代".equals(n) || "大替代组".equals(n);
        }
        if ("DemandQty".equals(db)) {
            return "需求用量".equals(n);
        }
        if ("SixMonthDemand".equals(db) || "VersionNo".equals(db)) {
            return false;
        }
        return false;
    }

    /** Excel 实际表头是「6个月总需求」，中间有「总」，不能用 contains(六个月需求) 去对。 */
    static boolean isSixMonthDemandHeader(String n) {
        if (n == null || n.isEmpty()) {
            return false;
        }
        return n.contains("6个月总需求") || n.contains("六个月总需求")
                || n.contains("6月总需求") || n.contains("六月总需求")
                || n.contains("6个月需求") || n.contains("六个月需求")
                || n.contains("六月需求");
    }

    public static void fillPositionalMatchType(TableSpec spec, int[] result) {
        if (!"materialProject".equals(spec.getKey()) || result == null) {
            return;
        }
        int matchIdx = -1;
        int materialIdx = -1;
        for (int i = 0; i < spec.getColumns().size(); i++) {
            String db = spec.getColumns().get(i).getDbColumn();
            if ("MatchType".equals(db)) {
                matchIdx = i;
            } else if ("MaterialNo".equals(db)) {
                materialIdx = i;
            }
        }
        if (matchIdx < 0 || result[matchIdx] >= 0) {
            return;
        }
        if (materialIdx >= 0 && result[materialIdx] >= 0) {
            result[matchIdx] = result[materialIdx] + 1;
        }
    }

    private static ColumnDef col(String header, String db, ColumnType type) {
        return new ColumnDef(header, db, type);
    }

    private static TableSpec doWip() {
        return TableSpec.of("doWip", "PVA_DoWip", "DO工单明细", false,
                col("订单", "OrderNo", STRING),
                col("项目编号", "ProjectNo", STRING),
                col("月", "PeriodMonth", STRING),
                col("评估视图", "ValuationView", STRING),
                col("订单类型", "OrderType", STRING),
                col("订单类别", "OrderCategory", STRING),
                col("公司代码", "CompanyCode", STRING),
                col("工厂", "Plant", STRING),
                col("物料编号", "MaterialNo", STRING),
                col("物料组1", "MaterialGroup1", STRING),
                col("描述", "Description", STRING),
                col("类型", "TypeCode", STRING),
                col("类型描述", "TypeDesc", STRING),
                col("系统状态", "SystemStatus", STRING),
                col("系统状态", "SystemStatus2", STRING),
                col("创建日期", "CreateDate", DATE),
                col("总实际成本", "TotalActualCost", DECIMAL),
                col("实际成本借方", "ActualCostDebit", DECIMAL),
                col("实际成本贷方", "ActualCostCredit", DECIMAL),
                col("计划的输出数量", "PlannedOutputQty", DECIMAL),
                col("实际输出数量", "ActualOutputQty", DECIMAL),
                col("实际下达日期", "ActualReleaseDate", DATE)
        );
    }

    private static TableSpec opo() {
        return TableSpec.of("opo", "PVA_Opo", "OPO明细", true,
                col("公司代码", "CompanyCode", STRING),
                col("年", "Year", INT),
                col("月", "Month", STRING),
                col("采购订单", "PurchaseOrder", STRING),
                col("供应商名称", "VendorName", STRING),
                col("本位币材料总额", "LocalCurrencyMaterialAmt", DECIMAL),
                col("物料组", "MaterialGroup", STRING),
                col("采购组", "PurchasingGroup", STRING),
                col("类别", "Category", STRING),
                col("物料号", "MaterialNo", STRING),
                col("版本号", "MaterialVersion", STRING),
                col("供应商代码", "VendorCode", STRING),
                col("物料描述", "MaterialDesc", STRING),
                col("采购订单数量", "PoQty", DECIMAL),
                col("计量单位", "Uom", STRING),
                col("已交货数量", "DeliveredQty", DECIMAL),
                col("已交货金额", "DeliveredAmt", DECIMAL),
                col("未清数量", "OpenQty", DECIMAL),
                col("净价", "NetPrice", DECIMAL),
                col("货币", "Currency", STRING),
                col("本位币汇率", "LocalCurrencyRate", DECIMAL),
                col("USD汇率", "UsdRate", DECIMAL),
                col("材料总额", "MaterialAmt", DECIMAL),
                col("工程费等总额", "EngineeringFeeAmt", DECIMAL),
                col("USD材料总额", "UsdMaterialAmt", DECIMAL),
                col("本位币工程费等总额", "LocalCurrencyEngineeringFeeAmt", DECIMAL),
                col("USD工程费等总额", "UsdEngineeringFeeAmt", DECIMAL),
                col("本位币总额", "LocalCurrencyTotalAmt", DECIMAL),
                col("USD总额", "UsdTotalAmt", DECIMAL),
                col("创建人员名称", "CreatorName", STRING),
                col("采购申请单号", "PrNo", STRING),
                col("PR行项目号", "PrItemNo", STRING),
                col("PR科目分配类别", "PrAcctAssignmentCat", STRING),
                col("PR项目类别", "PrItemCategory", STRING),
                col("PR凭证类型", "PrDocType", STRING),
                col("PR凭证日期", "PrDocDate", DATE),
                col("PR审批日期", "PrApprovalDate", DATE),
                col("PO审批日期", "PoApprovalDate", DATE),
                col("PR审批转PO审批时间差", "PrToPoApprovalDays", INT),
                col("PO重复审批状态", "PoReApprovalStatus", STRING),
                col("PO创建日期", "PoCreateDate", DATE),
                col("交货日期", "DeliveryDate", DATE),
                col("行项目号", "ItemNo", STRING),
                col("订单类型", "OrderType", STRING),
                col("审批状态", "ApprovalStatus", STRING),
                col("科目分配类别", "AcctAssignmentCat", STRING),
                col("项目类别", "ItemCategory", STRING),
                col("PR申请人", "PrRequester", STRING),
                col("PR创建人", "PrCreator", STRING),
                col("总账科目", "GlAccount", STRING),
                col("成本中心", "CostCenter", STRING),
                col("项目", "ProjectName", STRING),
                col("项目号", "ProjectNo", STRING)
        );
    }

    private static TableSpec rdInventory() {
        return TableSpec.of("rdInventory", "PVA_RdInventory", "SAP库存值明细", false,
                col("工厂", "Plant", STRING),
                col("物料字段", "MaterialField", STRING),
                col("物料", "MaterialNo", STRING),
                col("物料描述", "MaterialDesc", STRING),
                col("库位", "StorageLocation", STRING),
                col("库位描述", "StorageLocationDesc", STRING),
                col("描述2", "Desc2", STRING),
                col("特殊库存", "SpecialStock", STRING),
                col("特殊库存标识符", "SpecialStockIndicator", STRING),
                col("预留数量", "ReservedQty", DECIMAL),
                col("库存数量", "StockQty", DECIMAL),
                col("0~30天", "Qty0To30Days", DECIMAL),
                col("31~60天", "Qty31To60Days", DECIMAL),
                col("61~90天", "Qty61To90Days", DECIMAL),
                col("91~180天", "Qty91To180Days", DECIMAL),
                col("181~360天", "Qty181To360Days", DECIMAL),
                col("361~540天", "Qty361To540Days", DECIMAL),
                col("541天以上", "QtyOver541Days", DECIMAL),
                col("集团总金额", "GroupTotalAmt", DECIMAL),
                col("30天内金额", "AmtWithin30Days", DECIMAL),
                col("31-60天金额", "Amt31To60Days", DECIMAL),
                col("61-90天金额", "Amt61To90Days", DECIMAL),
                col("180天内金额", "AmtWithin180Days", DECIMAL),
                col("181-360天金额", "Amt181To360Days", DECIMAL),
                col("361-540天金额", "Amt361To540Days", DECIMAL),
                col("541天以上金额", "AmtOver541Days", DECIMAL),
                col("check", "CheckAmt", DECIMAL),
                col("物料分类", "MaterialCategory", STRING),
                col("物料分类描述", "MaterialCategoryDesc", STRING),
                col("物料组编号", "MaterialGroupCode", STRING),
                col("物料组描述", "MaterialGroupDesc", STRING),
                col("MRP控制者", "MrpController", STRING),
                col("转移前库存地点", "PrevStorageLocation", STRING),
                col("产线", "ProductionLine", STRING),
                col("制造部", "ManufacturingDept", STRING),
                col("机种", "Model", STRING),
                col("正常仓位", "NormalBin", STRING),
                col("RD", "Rd", STRING),
                col("法人总金额", "LegalEntityTotalAmt", DECIMAL),
                col("仓位维度", "WarehouseDimension", STRING),
                col("对内品名", "InternalProductName", STRING),
                col("一级品类", "CategoryL1", STRING),
                col("二级品类", "CategoryL2", STRING),
                col("三级品类", "CategoryL3", STRING),
                col("中间", "Intermediate", STRING),
                col("物料属性描述", "MaterialAttrDesc", STRING),
                col("产线", "ProductionLine2", STRING),
                col("物料分类2", "MaterialCategory2", STRING),
                col("部门维度2", "DeptDimension2", STRING),
                col("责任部门", "ResponsibleDept", STRING),
                col("项目", "ProjectName", STRING),
                col("项目号", "ProjectNo", STRING),
                col("物料归属", "MaterialBelong", STRING),
                col("处理建议", "Advice", STRING),
                col("公用/专用", "SharedType", STRING),
                col("备注", "Remark", STRING),
                col("消耗规则", "ConsumeRule", STRING),
                col("消耗原因备注", "ConsumeRemark", STRING),
                col("上期消耗规则", "PrevConsumeRule", STRING),
                col("提交人", "LastSubmitUser", STRING),
                col("提交时间", "LastSubmitTime", DATE),
                col("是否已完成更新", "UpdatedFlag", STRING)
        );
    }

    private static TableSpec wip() {
        return TableSpec.of("wip", "PVA_Wip", "WIP明细", false,
                col("Seq", "Seq", INT),
                col("工厂", "Plant", STRING),
                col("项目组", "ProjectGroup", STRING),
                col("投产年份", "ProductionYear", INT),
                col("投料季度", "IssueQuarter", STRING),
                col("投料月份", "IssueMonth", STRING),
                col("项目代码", "ProjectCode", STRING),
                col("项目名称", "ProjectName", STRING),
                col("工单类型", "WoType", STRING),
                col("工单编号", "WoNo", STRING),
                col("工单状态", "WoStatus", STRING),
                col("生产线别", "ProductionLine", STRING),
                col("料号", "MaterialNo", STRING),
                col("版本", "Version", STRING),
                col("工单目的", "WoPurpose", STRING),
                col("创建时间", "CreateTime", DATE),
                col("投料时间", "IssueTime", DATE),
                col("结案时间", "CloseTime", DATE),
                col("投料数量", "IssueQty", DECIMAL),
                col("产出良品数量", "GoodOutputQty", DECIMAL),
                col("产出不良品数量", "DefectOutputQty", DECIMAL),
                col("报废数量", "ScrapQty", DECIMAL),
                col("WIP数量", "WipQty", DECIMAL),
                col("产出良品金额", "GoodOutputAmt", DECIMAL),
                col("产出不良品金额", "DefectOutputAmt", DECIMAL),
                col("标准成本（移动均价）", "StdCostMovingAvg", DECIMAL),
                col("标准成本（最新采购价）", "StdCostLatestPo", DECIMAL),
                col("投料总金额", "IssueTotalAmt", DECIMAL),
                col("产出总金额", "OutputTotalAmt", DECIMAL),
                col("WIP总金额", "WipTotalAmt", DECIMAL),
                col("需求人", "Requester", STRING),
                col("创建人", "Creator", STRING),
                col("工单数量", "WoQty", DECIMAL),
                col("制程端", "ProcessEnd", STRING),
                col("预估良率", "EstimatedYield", STRING),
                col("待产出良品数量", "PendingGoodQty", DECIMAL),
                col("待产出良品金额", "PendingGoodAmt", DECIMAL)
        );
    }

    private static TableSpec pr() {
        return TableSpec.of("pr", "PVA_Pr", "PR", false,
                col("厂区", "PlantArea", STRING),
                col("下单时间", "OrderTime", DATE),
                col("TargetTime", "TargetTime", DATE),
                col("下单类型", "OrderType", STRING),
                col("mainMtrCode", "MainMtrCode", STRING),
                col("料号", "MaterialNo", STRING),
                col("版本", "MaterialVersion", STRING),
                col("描述", "Description", STRING),
                col("MtrPhase", "MtrPhase", STRING),
                col("下单数量", "OrderQty", DECIMAL),
                col("PRIES", "Pries", STRING),
                col("使用目的", "Purpose", STRING),
                col("项目名称", "ProjectName", STRING),
                col("项目阶段", "ProjectPhase", STRING),
                col("供应商", "VendorCode", STRING),
                col("需求人", "Requester", STRING),
                col("提单人", "Submitter", STRING),
                col("PR号", "PrNo", STRING),
                col("FormName", "FormName", STRING),
                col("SAPPRFormName", "SapPrFormName", STRING)
        );
    }

    private static TableSpec rdConsume() {
        return TableSpec.ofSheetNamePrefix("rdConsume", "PVA_RdConsume", "研发物料消耗", "base", true,
                col("工厂", "Plant", STRING),
                col("期间", "PeriodMonth", STRING),
                col("物料号", "MaterialNo", STRING),
                col("物料描述", "MaterialDesc", STRING),
                col("全部数量", "Qty", DECIMAL),
                col("报表货币值", "ReportCurrencyAmt", DECIMAL),
                col("凭证抬头文本", "HeaderText", STRING),
                col("物料凭证", "MaterialDoc", STRING),
                col("CO凭证编号", "CoDocNo", STRING),
                col("移动类型", "MoveType", STRING),
                col("移动类型描述", "MoveTypeDesc", STRING),
                col("名称", "NameText", STRING),
                col("申请工单料号", "ApplyWoMaterial", STRING),
                col("申请工单数量", "ApplyWoQty", DECIMAL),
                col("订单号", "OrderNo", STRING),
                col("订单描述", "OrderDesc", STRING),
                col("项目号", "ProjectNo", STRING),
                col("项目描述", "ProjectDesc", STRING),
                col("总账科目", "GlAccount", STRING),
                col("总帐科目描述", "GlAccountDesc", STRING),
                col("成本中心", "CostCenter", STRING),
                col("成本中心描述", "CostCenterDesc", STRING),
                col("采购凭证", "PurchaseDoc", STRING),
                col("过账日期", "PostingDate", DATE),
                col("凭证编号", "VoucherNo", STRING),
                col("行项目", "LineItem", STRING),
                col("分配", "Assignment", STRING),
                col("物料类型", "MaterialType", STRING),
                col("评估类", "ValuationClass", STRING),
                col("费用类型1", "FeeType1", STRING),
                col("品类三", "CategoryL3", STRING),
                col("折算汇率", "FxRate", DECIMAL),
                col("报表货币值￥", "ReportCnyAmt", DECIMAL),
                col("项目描述（维护）", "MaintProjectName", STRING),
                col("维护项目号", "MaintProjectNo", STRING),
                col("项目团队", "ProjectTeam", STRING),
                col("费用类型1", "FeeType12", STRING),
                col("费用类型2", "FeeType2", STRING),
                col("费用类型-最终", "FeeTypeFinal", STRING),
                col("费用大类", "FeeCategory", STRING),
                col("25年工单", "WoYear2025", STRING),
                col("特殊调整", "SpecialAdj", STRING),
                col("费用类型-入库拆分", "FeeTypeInboundSplit", STRING),
                col("费用类型3", "FeeType3", STRING),
                col("费用类型细化", "FeeTypeDetail", STRING),
                col("备注", "Remark", STRING),
                col("ECX报废-细化", "EcxScrapDetail", STRING),
                col("报废原因", "ScrapReason", STRING)
        );
    }

    private static TableSpec rdWorkOrder() {
        return TableSpec.ofExcludingSheets("rdWorkOrder", "PVA_RdWorkOrder", "新研发工单明细", true,
                Collections.singletonList("已结工单"),
                col("工厂", "Plant", STRING),
                col("生产订单", "ProductionOrder", STRING),
                col("项目号", "ProjectNo", STRING),
                col("成本中心", "CostCenter", STRING),
                col("线体", "LineBody", STRING),
                col("订单状态", "OrderStatus", STRING),
                col("计划产出", "PlannedOutput", DECIMAL),
                col("料号", "MaterialNo", STRING),
                col("预估良率%", "YieldRate", DECIMAL),
                col("移动类型", "MoveType", STRING),
                col("数量", "Qty", DECIMAL),
                col("单位", "Unit", STRING),
                col("金额", "Amount", DECIMAL),
                col("币种", "Currency", STRING),
                col("过账日期", "PostingDate", DATE)
        );
    }

    private static TableSpec doWipProject() {
        return TableSpec.ofNoVersion("doWipProject", "PVA_DoWipProject", "DO工单对应项目", false,
                col("物料组1", "MaterialGroup1", STRING),
                col("描述", "Description", STRING),
                col("项目", "ProjectName", STRING)
        );
    }

    private static TableSpec projectList() {
        return TableSpec.ofNoVersion("projectList", "PVA_ProjectList", "项目清单", false,
                col("代码", "ProjectCode", STRING),
                col("名称", "ProjectName", STRING),
                col("阶段", "Phase", STRING),
                col("说明", "Remark", STRING),
                col("PM", "Pm", STRING),
                col("TL", "Tl", STRING),
                col("PDM", "Pdm", STRING),
                col("PLM", "Plm", STRING),
                col("状态", "Status", STRING),
                col("述职", "ReportDuty", INT),
                col("类型", "ProjectType", STRING),
                col("产品组", "ProductGroup", STRING),
                col("生产工单类型", "ProductionWoType", STRING),
                col("项目行标", "ProjectRowMark", STRING),
                col("创建时间", "CreateTime", STRING),
                col("项目简码", "ProjectShortCode", STRING),
                col("平台", "Platform", STRING),
                col("项目代号", "ProjectAlias", STRING),
                col("制造部项目名称", "MfgProjectName", STRING),
                col("项目组简称", "ProjectGroupShortName", STRING),
                col("项目保密等级", "SecurityLevel", STRING),
                col("项目团队", "ProjectTeam", STRING),
                col("Gen", "Gen", STRING),
                col("MC", "Mc", STRING),
                col("PC", "Pc", STRING),
                col("PDM2", "Pdm2", STRING),
                col("PM2", "Pm2", STRING),
                col("转产状态", "TransferStatus", STRING),
                col("状态2", "Status2", STRING),
                col("清单内/外", "ListInOut", STRING),
                col("产品组4", "ProductGroup4", STRING),
                col("项目名称合并", "ProjectNameMerged", STRING),
                col("已更新", "UpdatedFlag", STRING),
                col("最后更新", "LastUpdateUser", STRING)
        );
    }

    private static TableSpec projectBudget() {
        return TableSpec.ofNoVersion("projectBudget", "PVA_ProjectBudget", "项目预算", false,
                col("年份", "BudgetYear", INT),
                col("产品组", "ProductGroup", STRING),
                col("项目", "ProjectName", STRING),
                col("预算", "BudgetAmt", DECIMAL)
        );
    }

    private static TableSpec evbBom() {
        return TableSpec.of("evbBom", "PVA_EvbBom", "EVB BOM", true,
                col("源行号", "SourceRowNo", INT),
                col("项目号", "ProjectNo", STRING),
                col("PCBA", "Pcba", STRING),
                col("PCBA 版本", "PcbaVersion", STRING),
                col("Top PN", "TopPn", STRING),
                col("Parent PN", "ParentPn", STRING),
                col("Innolight P/N", "MaterialNo", STRING),
                col("Rev.", "Rev", STRING),
                col("Owner", "OwnerName", STRING),
                col("Part Type", "PartType", STRING),
                col("Description", "Description", STRING),
                col("Qty", "QtyBom", DECIMAL),
                col("报废率", "ScrapRate", DECIMAL),
                col("Suppier", "Supplier", STRING),
                col("Remark", "Remark", STRING),
                col("AlternateGroup", "AlternateGroup", STRING),
                col("Priority", "Priority", STRING),
                col("Material Phase", "MaterialPhase", STRING),
                col("需求用量", "DemandQty", DECIMAL),
                col("月份序", "MonthSort", INT),
                col("月份", "MonthLabel", STRING),
                col("月需求", "MonthQty", DECIMAL),
                col("Total", "SixMonthDemand", DECIMAL),
                col("项目名称", "UploadProjectName", STRING),
                col("MC", "UploadMc", STRING),
                col("项目名称(清单)", "ProjectName", STRING),
                col("MC(清单)", "Mc", STRING)
        );
    }

    private static TableSpec bomCatalog() {
        return TableSpec.ofNamedSheetNoVersion("bomCatalog", "PVA_BomCatalog", "BOM清册", "物料需求",
                col("机种", "Model", STRING),
                col("项目代码", "ProjectCode", STRING),
                col("制程端/PCBA料号", "ProcessPcbaPn", STRING),
                col("PCBA/EVB版本", "PcbaEvbVersion", STRING),
                col("Top PN", "TopPn", STRING),
                col("Parent PN", "ParentPn", STRING),
                col("BOM料号", "MaterialNo", STRING),
                col("版本version", "BomVersion", STRING),
                col("Owner", "OwnerName", STRING),
                col("Part Type", "PartType", STRING),
                col("描述\nDescription", "Description", STRING),
                col("Qty-BOM", "QtyBom", DECIMAL),
                col("报废率", "ScrapRate", DECIMAL),
                col("Suppier", "Supplier", STRING),
                col("Remark", "Remark", STRING),
                col("替代组\nAlternateGroup", "AlternateGroup", STRING),
                col("优先级\nPriority", "Priority", STRING),
                col("材料阶段Material Phase", "MaterialPhase", STRING),
                col("大替代组", "MainAlternateGroup", STRING),
                col("需求用量", "DemandQty", DECIMAL),
                col("6个月总需求", "SixMonthDemand", DECIMAL),
                col("版本", "VersionNo", STRING)
        );
    }

    private static TableSpec materialMaster() {
        return TableSpec.of("materialMaster", "SAP_MAINMATERIAL", "物料主数据", true,
                col("创建日期", "CreateDate", DATE),
                col("物料号", "MaterialNo", STRING),
                col("版次", "MaterialRevision", STRING),
                col("物料描述（长文本）", "MaterialDesc", STRING),
                col("采购组描述", "PurchaseGroupDesc", STRING),
                col("MRP控制者名称", "MrpControllerName", STRING),
                col("制造商", "Manufacturer", STRING),
                col("基本单位", "BaseUnit", STRING),
                col("评估范围", "ValuationArea", STRING),
                col("最小起订量", "MinOrderQty", DECIMAL),
                col("最小包装量", "MinPackQty", DECIMAL),
                col("交货时间", "DeliveryLeadTime", INT),
                col("收货处理时间", "GrProcessingTime", INT),
                col("一级品类", "CategoryL1", STRING),
                col("二级品类", "CategoryL2", STRING),
                col("三级品类", "CategoryL3", STRING),
                col("物料属性描述", "MaterialAttrDesc", STRING),
                col("装配报废率", "AssemblyScrapRate", DECIMAL),
                col("厂内自制", "InHouseProd", STRING),
                col("自制时间", "InHouseTime", DECIMAL),
                col("价格控制", "PriceControl", STRING),
                col("物料类型", "MaterialType", STRING),
                col("制程", "ProcessName", STRING),
                col("采购组", "PurchaseGroup", STRING),
                col("计划类型", "PlanningType", STRING),
                col("最后更改时间", "LastChangeTime", DATE),
                col("工厂状态", "PlantStatus", STRING),
                col("物料组1", "MaterialGroup1", STRING),
                col("机种", "ModelName", STRING));
    }

    private static TableSpec sapInventory() {
        return TableSpec.of("sapInventory", "SAP_INVENTORY", "SAP库存", true,
                col("工厂", "Plant", STRING),
                col("物料号", "MaterialNo", STRING),
                col("物料描述", "MaterialDesc", STRING),
                col("版次", "MaterialRev", STRING),
                col("库位", "StorageLocation", STRING),
                col("库位描述", "StorageDesc", STRING),
                col("机种", "ModelName", STRING),
                col("库存数量", "StockQty", DECIMAL),
                col("预留数量", "ReservedQty", DECIMAL),
                col("库存汇总", "StockTotal", DECIMAL),
                col("在外订单-公司间", "ExternalOrder", DECIMAL),
                col("审核中的PRPO", "PrPoInReview", DECIMAL),
                col("执行中的PO", "PoInExecution", DECIMAL),
                col("MES质检库存", "MesQcStock", DECIMAL),
                col("单价", "UnitPrice", DECIMAL),
                col("已发货数量", "ShippedQty", DECIMAL),
                col("在途数量", "InTransitQty", DECIMAL),
                col("SO未清", "SoOpen", DECIMAL),
                col("SO未清1", "SoOpenAlt", DECIMAL),
                col("RD OPR", "RdOpr", DECIMAL),
                col("非预留投料数量", "NonReservedIssue", DECIMAL),
                col("库存汇总（考虑非预留投料）", "StockTotalInclNonReserved", DECIMAL));
    }

    private static TableSpec materialProject() {
        return TableSpec.ofNoVersion("materialProject", "PVA_MaterialProject", "物料号项目", true,
                col("项目号", "ProjectNo", STRING),
                col("物料号", "MaterialNo", STRING),
                col("匹配类型", "MatchType", STRING));
    }

    private static TableSpec opoProject() {
        return TableSpec.ofNoVersion("opoProject", "PVA_OpoProject", "OPO项目", true,
                col("物料号", "MaterialNo", STRING),
                col("项目", "ProjectName", STRING),
                col("项目号", "ProjectNo", STRING));
    }

    private static TableSpec materialCategory() {
        return TableSpec.ofNoVersion("materialCategory", "PVA_MaterialCategory", "品类表", true,
                col("物料字段", "MaterialField", STRING),
                col("物料分类", "MaterialCategory", STRING),
                col("物料分类描述", "MaterialCategoryDesc", STRING),
                col("物料组编号", "MaterialGroupCode", STRING),
                col("物料组描述", "MaterialGroupDesc", STRING),
                col("品类", "CategoryName", STRING));
    }

    private static TableSpec plantWarehouse() {
        return TableSpec.ofNoVersion("plantWarehouse", "PVA_PlantWarehouse", "工厂仓库归属", true,
                col("工厂", "Plant", STRING),
                col("仓库", "StorageLocation", STRING),
                col("描述", "Description", STRING),
                col("归属", "Ownership", STRING));
    }
}
